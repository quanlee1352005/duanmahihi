package nro.liveops;

import nro.utils.Log;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import nro.jdbc.DBService;
import nro.models.item.Item;
import nro.models.item.ItemOption;
import nro.models.player.Player;
import nro.server.Client;
import nro.server.Manager;
import nro.services.InventoryService;
import nro.services.ItemService;
import nro.services.Service;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Internal admin API for the LiveOps dashboard. Listens on 127.0.0.1 only.
 *
 * Every request is a POST with a JSON body carrying request_id, plus X-Timestamp (epoch ms) and
 * X-Signature = hex(HMAC-SHA256(secret, timestamp + "." + body)). Requests outside a 60 s window are refused.
 * For writes, a repeated request_id returns the first successful result without running again.
 */
public final class AdminApi {

    private static final long MAX_SKEW_MS = 60_000;
    private static final int MAX_BODY = 16 * 1024;
    private static final int MAIL_MAX_ITEMS = 20;
    private static HttpServer server;

    /** Result of one route: HTTP status, JSON body, and whether a repeat of the request_id should get it back. */
    private record Result(int status, JSONObject body, boolean remember) {

        static Result ok(JSONObject body) {
            return new Result(200, body, true);
        }

        static Result okNoCache(JSONObject body) {
            return new Result(200, body, false);
        }

        static Result error(int status, String message) {
            return new Result(status, new JSONObject().put("error", message), false);
        }
    }

    @FunctionalInterface
    private interface Route {
        Result handle(JSONObject req) throws Exception;
    }

    /** request_id -> response body, oldest evicted first. */
    private static final Map<String, String> done = new LinkedHashMap<>(256, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 10_000;
        }
    };

    private AdminApi() {
    }

    static synchronized void start() {
        if (server != null || LiveOps.adminPort <= 0) {
            return;
        }
        if (LiveOps.adminSecret.length() < 32) {
            System.err.println("[liveops] liveops.admin_secret must be at least 32 characters; admin API stays off");
            return;
        }
        LiveOps.baseExpRate = Manager.RATE_EXP_SERVER;
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), LiveOps.adminPort), 0);
            server.setExecutor(Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "liveops-admin");
                t.setDaemon(true);
                return t;
            }));
            route("/admin/account/ban", AdminApi::ban);
            route("/admin/online", AdminApi::online);
            route("/admin/mail/deliver", AdminApi::deliverMail);
            route("/admin/config", AdminApi::config);
            route("/admin/broadcast", AdminApi::broadcast);
            server.start();
            System.out.println("[liveops] admin API on 127.0.0.1:" + LiveOps.adminPort);
        } catch (IOException e) {
            System.err.println("[liveops] admin API failed to start: " + e);
            server = null;
        }
    }

    static synchronized void stop() {
        if (server != null) {
            server.stop(1);
            server = null;
        }
    }

    private static void route(String path, Route r) {
        server.createContext(path, ex -> {
            try {
                String body = authenticate(ex);
                if (body == null) {
                    return;
                }
                JSONObject req = new JSONObject(body);
                String requestId = req.optString("request_id", "");
                if (requestId.isEmpty() || requestId.length() > 80) {
                    send(ex, 400, new JSONObject().put("error", "request_id is required").toString());
                    return;
                }
                // One request at a time: routes touch shared game state, and the replay map must not race.
                synchronized (done) {
                    String previous = done.get(requestId);
                    if (previous != null) {
                        send(ex, 200, previous);
                        return;
                    }
                    Result res = r.handle(req);
                    String json = res.body().toString();
                    if (res.status() == 200 && res.remember()) {
                        done.put(requestId, json);
                    }
                    send(ex, res.status(), json);
                }
            } catch (Exception e) {
                Log.error(AdminApi.class, e, "admin request " + path + " failed"); // also reaches the dashboard as SERVER_ERROR
                send(ex, 500, new JSONObject().put("error", "internal error").toString());
            }
        });
    }

    // ---- POST /admin/account/ban {"request_id","account_id","ban","reason"} ----

    private static Result ban(JSONObject req) throws Exception {
        int accountId = req.optInt("account_id", 0);
        if (accountId <= 0 || !req.has("ban")) {
            return Result.error(400, "account_id and ban are required");
        }
        boolean ban = req.getBoolean("ban");
        int rows;
        try (Connection con = DBService.gI().getConnectionForGetPlayer();
                PreparedStatement ps = con.prepareStatement("UPDATE account SET ban = ? WHERE id = ?")) {
            ps.setInt(1, ban ? 1 : 0);
            ps.setInt(2, accountId);
            rows = ps.executeUpdate();
        }
        if (rows == 0) {
            return Result.error(404, "account not found");
        }
        // The Login server checks `ban` at the next login; an online player is kicked now.
        boolean kicked = false;
        if (ban) {
            Player p = Client.gI().getPlayerByUser(accountId);
            if (p != null && p.getSession() != null) {
                Client.gI().kickSession(p.getSession());
                kicked = true;
            }
        }
        System.out.println("[liveops] account " + accountId + (ban ? " banned" : " unbanned")
                + (kicked ? " (kicked)" : "") + ", request " + req.getString("request_id") + ", reason: " + req.optString("reason", ""));
        return Result.ok(new JSONObject().put("ok", true).put("account_id", accountId).put("ban", ban).put("kicked", kicked));
    }

    // ---- POST /admin/online {"request_id"} -> {"accounts":[...],"ccu"} ----

    private static Result online(JSONObject req) {
        JSONArray ids = new JSONArray();
        List<Player> players = Client.gI().getPlayers();
        for (Player p : players) {
            if (p != null && p.getSession() != null) {
                ids.put(p.getSession().userId);
            }
        }
        return Result.okNoCache(new JSONObject().put("accounts", ids).put("ccu", players.size()));
    }

    // ---- POST /admin/mail/deliver {"request_id","account_id","message","gold","gem","ruby","items":[{"id","quantity","options":[{"id","param"}]}]} ----

    /**
     * Gives the rewards to the account's character if it is online and has room.
     * Offline or full bag is not an error: the dashboard keeps the mail and retries, so those results are not remembered.
     */
    private static Result deliverMail(JSONObject req) {
        int accountId = req.optInt("account_id", 0);
        long gold = req.optLong("gold", 0);
        long gem = req.optLong("gem", 0);
        long ruby = req.optLong("ruby", 0);
        JSONArray items = req.optJSONArray("items");
        if (items == null) {
            items = new JSONArray();
        }
        if (accountId <= 0 || gold < 0 || gem < 0 || ruby < 0 || gem > Integer.MAX_VALUE || ruby > Integer.MAX_VALUE
                || items.length() > MAIL_MAX_ITEMS) {
            return Result.error(400, "bad account_id, amounts or too many items");
        }
        // Validate every item before giving anything, so a bad id cannot leave a half-delivered mail.
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) {
                return Result.error(400, "item " + i + " is not an object");
            }
            int id = it.optInt("id", -1);
            int qty = it.optInt("quantity", 0);
            if (id < 0 || id >= Manager.ITEM_TEMPLATES.size() || qty < 1 || qty > 99_999) {
                return Result.error(400, "item " + i + ": bad template id or quantity");
            }
            JSONArray opts = it.optJSONArray("options");
            for (int j = 0; opts != null && j < opts.length(); j++) {
                int oid = opts.getJSONObject(j).optInt("id", -1);
                if (oid < 0 || oid >= Manager.ITEM_OPTION_TEMPLATES.size()) {
                    return Result.error(400, "item " + i + ": bad option id " + oid);
                }
            }
        }

        Player p = Client.gI().getPlayerByUser(accountId);
        if (p == null || p.getSession() == null || !p.loaded) {
            return Result.okNoCache(new JSONObject().put("delivered", false).put("reason", "offline"));
        }
        if (InventoryService.gI().getCountEmptyBag(p) < items.length()) {
            Service.getInstance().sendThongBao(p, "Bạn có quà đền bù nhưng hành trang không đủ chỗ. Hãy dọn hành trang.");
            return Result.okNoCache(new JSONObject().put("delivered", false).put("reason", "bag_full"));
        }

        // shortcut: runs on the admin thread, like the game's own network threads do for gift codes; a game-thread queue would be safer.
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            Item item = ItemService.gI().createNewItem((short) it.getInt("id"), it.getInt("quantity"));
            JSONArray opts = it.optJSONArray("options");
            for (int j = 0; opts != null && j < opts.length(); j++) {
                JSONObject o = opts.getJSONObject(j);
                item.itemOptions.add(new ItemOption(o.getInt("id"), o.optInt("param", 0)));
            }
            InventoryService.gI().addItemBag(p, item, 0);
        }
        if (gold > 0) {
            Telemetry.money(p, "admin_mail");
            p.inventory.addGold(gold);
        }
        Telemetry.money(p, "admin_mail");
        p.inventory.gem += (int) gem;
        p.inventory.ruby += (int) ruby;
        Service.getInstance().sendMoney(p);
        InventoryService.gI().sendItemBags(p);
        String message = req.optString("message", "").trim();
        Service.getInstance().sendThongBaoOK(p, message.isEmpty() ? "Bạn đã nhận được quà từ ban quản trị." : message);
        System.out.println("[liveops] mail " + req.getString("request_id") + " delivered to account " + accountId);
        return Result.ok(new JSONObject().put("delivered", true).put("player_id", p.id));
    }

    // ---- POST /admin/config {"request_id","exp_rate"?} -> {"exp_rate","base_exp_rate"} ----

    private static Result config(JSONObject req) {
        if (req.has("exp_rate")) {
            int rate = req.optInt("exp_rate", -1);
            if (rate < 1 || rate > Byte.MAX_VALUE) {
                return Result.error(400, "exp_rate must be 1..127");
            }
            if (rate != Manager.RATE_EXP_SERVER) {
                System.out.println("[liveops] exp rate " + Manager.RATE_EXP_SERVER + " -> " + rate
                        + ", request " + req.getString("request_id"));
            }
            Manager.RATE_EXP_SERVER = (byte) rate;
        }
        // Reads and idempotent sets: no need to remember.
        return Result.okNoCache(new JSONObject()
                .put("exp_rate", Manager.RATE_EXP_SERVER)
                .put("base_exp_rate", LiveOps.baseExpRate));
    }

    // ---- POST /admin/broadcast {"request_id","text"} ----

    private static Result broadcast(JSONObject req) {
        String text = req.optString("text", "").trim();
        if (text.isEmpty() || text.length() > 500) {
            return Result.error(400, "text must be 1..500 characters");
        }
        Service.getInstance().sendBigMessAllPlayer(1139, text);
        return Result.ok(new JSONObject().put("sent", Client.gI().getPlayers().size()));
    }

    // ---- auth ----

    /** Returns the body when method, size, timestamp and signature are valid; otherwise replies and returns null. */
    private static String authenticate(HttpExchange ex) throws Exception {
        if (!"POST".equals(ex.getRequestMethod())) {
            send(ex, 405, "{\"error\":\"POST only\"}");
            return null;
        }
        byte[] raw;
        try (InputStream in = ex.getRequestBody()) {
            raw = in.readNBytes(MAX_BODY + 1);
        }
        if (raw.length > MAX_BODY) {
            send(ex, 413, "{\"error\":\"body too large\"}");
            return null;
        }
        String body = new String(raw, StandardCharsets.UTF_8);
        String ts = ex.getRequestHeaders().getFirst("X-Timestamp");
        String sig = ex.getRequestHeaders().getFirst("X-Signature");
        long t;
        try {
            t = Long.parseLong(ts == null ? "" : ts);
        } catch (NumberFormatException e) {
            send(ex, 401, "{\"error\":\"bad signature\"}");
            return null;
        }
        if (Math.abs(System.currentTimeMillis() - t) > MAX_SKEW_MS || sig == null
                || !MessageDigest.isEqual(hmac(ts + "." + body).getBytes(StandardCharsets.US_ASCII),
                        sig.toLowerCase().getBytes(StandardCharsets.US_ASCII))) {
            send(ex, 401, "{\"error\":\"bad signature\"}");
            return null;
        }
        return body;
    }

    static String hmac(String message) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(LiveOps.adminSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] h = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(h.length * 2);
        for (byte b : h) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static void send(HttpExchange ex, int status, String json) throws IOException {
        byte[] out = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, out.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(out);
        }
    }
}
