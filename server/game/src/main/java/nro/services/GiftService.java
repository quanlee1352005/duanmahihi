package nro.services;

import nro.liveops.Telemetry;

import nro.utils.Log;

import nro.jdbc.DBService;
import nro.models.item.Item;
import nro.models.item.ItemOption;
import nro.models.player.Player;
import nro.utils.Util;
import org.json.JSONArray;
import org.json.JSONObject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 *
 * @author 💖 YTB KhanhDTK 💖
 * 
 *
 */
public class GiftService {

    private static GiftService i;

    private GiftService() {

    }

    public static GiftService gI() {
        if (i == null) {
            i = new GiftService();
        }
        return i;
    }

    /** What a code gives, read while the code row is locked. */
    private static final class Gift {
        int gold, gem, ruby;
        JSONArray items;
    }

    public void use(Player player, String code) {
        int lent = code.length();
        if (code.equals("") || lent < 5 || lent > 30) {
            Service.getInstance().sendThongBaoOK(player, "Mã quà tặng có chiều dài từ 5 đến 30 ký tự.");
            return;
        }
        Pattern p = Pattern.compile("^[a-zA-Z0-9]+$");
        Matcher m1 = p.matcher(code);
        if (!m1.find()) {
            Service.getInstance().sendThongBaoOK(player, "Mã quà tặng chỉ gồm chữ và số.");
            return;
        }
        code = code.toLowerCase();
        Gift gift;
        try {
            gift = claim(player, code);
        } catch (Exception e) {
            Log.error(GiftService.class, e, "giftcode claim failed: " + code);
            Service.getInstance().sendThongBaoOK(player, "Không nhập được mã lúc này, thử lại sau.");
            return;
        }
        if (gift != null) {
            give(player, gift);
        }
    }

    /**
     * Checks and records one use inside a transaction that holds the code's row lock, so two players
     * (or two packets) cannot both pass the checks for a single-use code or the last use of a limited one.
     * Returns null after telling the player why not. Rewards are handed out after the commit.
     */
    private Gift claim(Player player, String code) throws Exception {
        try (Connection con = DBService.gI().getConnection()) {
            con.setAutoCommit(false);
            try {
                Gift gift = claim(con, player, code);
                if (gift == null) {
                    con.rollback();
                } else {
                    con.commit();
                }
                return gift;
            } catch (Exception e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    private Gift claim(Connection con, Player player, String code) throws SQLException {
        try (PreparedStatement stmt = con.prepareStatement(
                "SELECT * FROM `gift_codes` WHERE `code` = ? AND (expires_at IS NULL OR expires_at > now()) ORDER BY id LIMIT 1 FOR UPDATE")) {
            stmt.setString(1, code);
            try (ResultSet res = stmt.executeQuery()) {
                if (!res.next()) {
                    Service.getInstance().sendThongBaoOK(player, "Mã quà tặng không tồn tại hoặc đã hết hạn.");
                    return null;
                }
                int id = res.getInt("id");
                byte status = res.getByte("status");
                byte type = res.getByte("type");
                boolean active = res.getBoolean("active");
                int maxUses = maxUses(res);

                if (status == 1) {
                    Service.getInstance().sendThongBaoOK(player, "Mã quà tặng đã được sử dụng");
                    return null;
                } else if (type == 1 && isUsedGiftCode(con, (int) player.id, id)) {
                    Service.getInstance().sendThongBaoOK(player, "Mỗi người chỉ được sử dụng 1 lần.");
                    return null;
                } else if (active && !player.getSession().actived) {
                    Service.getInstance().sendThongBao(player, "Cần kích hoạt tài khoản để nhận mã quà tặng này");
                    return null;
                } else if (maxUses > 0 && countUses(con, id) >= maxUses) {
                    Service.getInstance().sendThongBaoOK(player, "Mã quà tặng đã hết lượt sử dụng.");
                    return null;
                }

                Gift gift = new Gift();
                gift.gold = res.getInt("gold");
                gift.gem = res.getInt("gem");
                gift.ruby = res.getInt("ruby");
                gift.items = new JSONArray(res.getString("items"));
                if (gift.items.length() > InventoryService.gI().getCountEmptyBag(player)) {
                    Service.getInstance().sendThongBaoOK(player, "Bạn không đủ chỗ trống trong hành trang.");
                    return null;
                }

                addUsedGiftCode(con, (int) player.id, id, code);
                if (type == 0) {
                    try (PreparedStatement up = con.prepareStatement("UPDATE `gift_codes` SET `status` = 1, `updated_at` = ? WHERE `id` = ?")) {
                        up.setTimestamp(1, new Timestamp(System.currentTimeMillis()));
                        up.setInt(2, id);
                        up.executeUpdate();
                    }
                }
                return gift;
            }
        }
    }

    /** gift_codes.max_uses (null or 0: no limit). Databases without the column have no limits. */
    private static int maxUses(ResultSet res) {
        try {
            return res.getInt("max_uses");
        } catch (SQLException e) {
            return 0;
        }
    }

    private void give(Player player, Gift gift) {
        JSONArray arrItem = gift.items;
        int size = arrItem.length();
        StringBuilder sb = new StringBuilder();
        sb.append("|7|Bạn nhận được").append("\b");
        for (int i = 0; i < size; i++) {
            JSONObject itemObj = (JSONObject) arrItem.get(i);
            int itemID = itemObj.getInt("id");
            int quantity = itemObj.getInt("quantity");
            JSONArray options = itemObj.getJSONArray("options");

            Item item = ItemService.gI().createNewItem((short) itemID, quantity);
            for (int j = 0; j < options.length(); j++) {
                JSONObject obj = options.getJSONObject(j);
                int optionID = obj.getInt("id");
                int param = obj.getInt("param");
                item.itemOptions.add(new ItemOption(optionID, param));
            }
            item.createTime = System.currentTimeMillis();
            InventoryService.gI().addItemBag(player, item, 0);
            sb.append(String.format("|2|%s %s", Util.numberToMoney(quantity), item.template.name)).append("\b");
        }

        if (gift.gold > 0) {
            Telemetry.money(player, "giftcode");
            player.inventory.addGold(gift.gold);
            sb.append(String.format("- %s vàng", Util.numberToMoney(gift.gold))).append("\b");
        }

        if (gift.gem > 0) {
            Telemetry.money(player, "giftcode");
            player.inventory.gem += gift.gem;
            sb.append(String.format("- %s ngọc xanh", Util.numberToMoney(gift.gem))).append("\b");
        }

        if (gift.ruby > 0) {
            Telemetry.money(player, "giftcode");
            player.inventory.ruby += gift.ruby;
            sb.append(String.format("- %s hồng ngọc", Util.numberToMoney(gift.ruby))).append("\b");
        }
        Service.getInstance().sendMoney(player);
        InventoryService.gI().sendItemBags(player);
        String text = sb.toString();
        String[] arr = text.split("\\\b");
        StringBuilder sb2 = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            sb2.append(arr[i]);
            if (i % 10 == 0 && i != 0 && i != arr.length - 1) {
                sb2.append("\n");
            } else {
                sb2.append("\b");
            }
        }
        NpcService.gI().createMenuConMeo(player, -1, -1, sb2.toString(), "OK");
    }

    private boolean isUsedGiftCode(Connection con, int playerID, int giftCodeId) throws SQLException {
        try (PreparedStatement stmt = con.prepareStatement(
                "SELECT 1 FROM `gift_code_histories` WHERE `gift_code_id` = ? AND `player_id` = ? LIMIT 1")) {
            stmt.setInt(1, giftCodeId);
            stmt.setInt(2, playerID);
            try (ResultSet res = stmt.executeQuery()) {
                return res.next();
            }
        }
    }

    private int countUses(Connection con, int giftCodeId) throws SQLException {
        try (PreparedStatement stmt = con.prepareStatement("SELECT COUNT(*) FROM `gift_code_histories` WHERE `gift_code_id` = ?")) {
            stmt.setInt(1, giftCodeId);
            try (ResultSet res = stmt.executeQuery()) {
                res.next();
                return res.getInt(1);
            }
        }
    }

    private void addUsedGiftCode(Connection con, int playerID, int giftCodeId, String code) throws SQLException {
        try (PreparedStatement stmt = con.prepareStatement(
                "INSERT INTO `gift_code_histories`(`player_id`, `gift_code_id`, `code`, `created_at`) VALUES (?, ?, ?, ?)")) {
            stmt.setInt(1, playerID);
            stmt.setInt(2, giftCodeId);
            stmt.setString(3, code);
            stmt.setTimestamp(4, new Timestamp(System.currentTimeMillis()));
            stmt.executeUpdate();
        }
    }

}
