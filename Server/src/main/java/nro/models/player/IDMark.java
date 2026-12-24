package nro.models.player;

import lombok.Getter;
import lombok.Setter;
import nro.consts.ConstNpc;
import nro.models.npc.Npc;

/**
 *
 * @author 💖 YTB KhanhDTK 💖
 *
 *
 */
public class IDMark {

    private int typeChangeMap; // capsule, ngọc rồng đen...
    // boss list last sent to this player; -91 may only pick from it
    private java.util.List<nro.models.boss.Boss> bossChoices = java.util.List.of();
    private int indexMenu; // menu npc
    private int typeInput; // input
    private int shopId; // shop ope
    private byte typeLuckyRound; // type lucky round
    @Getter
    @Setter
    private short idItemUpToTop;
    public boolean isUseTuiBaoVeNangCap;

    public java.util.List<nro.models.boss.Boss> getBossChoices() {
        return bossChoices;
    }

    public void setBossChoices(java.util.List<nro.models.boss.Boss> bossChoices) {
        this.bossChoices = bossChoices;
    }

    public void setTypeLuckyRound(byte type) {
        this.typeLuckyRound = type;
    }

    public byte getTypeLuckyRound() {
        return this.typeLuckyRound;
    }

    public int getIndexMenu() {
        return indexMenu;
    }

    public void setIndexMenu(int indexMenu) {
        this.indexMenu = indexMenu;
    }

    public boolean isBaseMenu() {
        return this.indexMenu == ConstNpc.BASE_MENU;
    }

    public void setTypeInput(int typeInput) {
        this.typeInput = typeInput;
    }

    public int getTypeInput() {
        return this.typeInput;
    }

    public void setShopId(int shopId) {
        this.shopId = shopId;
    }

    public int getShopId() {
        return this.shopId;
    }

    public int getTypeChangeMap() {
        return typeChangeMap;
    }

    public void setTypeChangeMap(int typeChangeMap) {
        this.typeChangeMap = typeChangeMap;
    }

    private Npc npcChose; //npc mở
    
    public Npc getNpcChose() {
        return this.npcChose;
    }

    public void setNpcChose(Npc npc) {
        this.npcChose = npc;
    }
}
