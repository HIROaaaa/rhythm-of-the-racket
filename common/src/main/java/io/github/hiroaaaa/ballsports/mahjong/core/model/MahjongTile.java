package io.github.hiroaaaa.ballsports.mahjong.core.model;

/**
 * 麻将牌张定义：0..33 为基础牌（万/条/饼/风/箭），34..41 为花牌（春夏秋冬梅兰竹菊）。
 */
public enum MahjongTile {
    WAN_1(0, TileSuit.WAN, 1, "一万"),
    WAN_2(1, TileSuit.WAN, 2, "二万"),
    WAN_3(2, TileSuit.WAN, 3, "三万"),
    WAN_4(3, TileSuit.WAN, 4, "四万"),
    WAN_5(4, TileSuit.WAN, 5, "五万"),
    WAN_6(5, TileSuit.WAN, 6, "六万"),
    WAN_7(6, TileSuit.WAN, 7, "七万"),
    WAN_8(7, TileSuit.WAN, 8, "八万"),
    WAN_9(8, TileSuit.WAN, 9, "九万"),

    TIAO_1(9, TileSuit.TIAO, 1, "一条"),
    TIAO_2(10, TileSuit.TIAO, 2, "二条"),
    TIAO_3(11, TileSuit.TIAO, 3, "三条"),
    TIAO_4(12, TileSuit.TIAO, 4, "四条"),
    TIAO_5(13, TileSuit.TIAO, 5, "五条"),
    TIAO_6(14, TileSuit.TIAO, 6, "六条"),
    TIAO_7(15, TileSuit.TIAO, 7, "七条"),
    TIAO_8(16, TileSuit.TIAO, 8, "八条"),
    TIAO_9(17, TileSuit.TIAO, 9, "九条"),

    BING_1(18, TileSuit.BING, 1, "一饼"),
    BING_2(19, TileSuit.BING, 2, "二饼"),
    BING_3(20, TileSuit.BING, 3, "三饼"),
    BING_4(21, TileSuit.BING, 4, "四饼"),
    BING_5(22, TileSuit.BING, 5, "五饼"),
    BING_6(23, TileSuit.BING, 6, "六饼"),
    BING_7(24, TileSuit.BING, 7, "七饼"),
    BING_8(25, TileSuit.BING, 8, "八饼"),
    BING_9(26, TileSuit.BING, 9, "九饼"),

    EAST(27, TileSuit.WIND, 1, "东风"),
    SOUTH(28, TileSuit.WIND, 2, "南风"),
    WEST(29, TileSuit.WIND, 3, "西风"),
    NORTH(30, TileSuit.WIND, 4, "北风"),

    ZHONG(31, TileSuit.DRAGON, 1, "红中"),
    FA(32, TileSuit.DRAGON, 2, "发财"),
    BAI(33, TileSuit.DRAGON, 3, "白板"),

    SPRING(34, TileSuit.FLOWER, 1, "春"),
    SUMMER(35, TileSuit.FLOWER, 2, "夏"),
    AUTUMN(36, TileSuit.FLOWER, 3, "秋"),
    WINTER(37, TileSuit.FLOWER, 4, "冬"),
    PLUM(38, TileSuit.FLOWER, 5, "梅"),
    ORCHID(39, TileSuit.FLOWER, 6, "兰"),
    BAMBOO(40, TileSuit.FLOWER, 7, "竹"),
    CHRYSANTHEMUM(41, TileSuit.FLOWER, 8, "菊");

    public static final int BASIC_TILE_KIND_COUNT = 34;
    public static final int ALL_TILE_KIND_COUNT = 42;

    private static final MahjongTile[] BY_ID = new MahjongTile[ALL_TILE_KIND_COUNT];

    static {
        for (MahjongTile tile : values()) {
            BY_ID[tile.id] = tile;
        }
    }

    private final int id;
    private final TileSuit suit;
    private final int rank;
    private final String displayName;

    MahjongTile(int id, TileSuit suit, int rank, String displayName) {
        this.id = id;
        this.suit = suit;
        this.rank = rank;
        this.displayName = displayName;
    }

    public int getId() {
        return id;
    }

    public TileSuit getSuit() {
        return suit;
    }

    public int getRank() {
        return rank;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isNumbered() {
        return suit.isNumbered();
    }

    public boolean isHonor() {
        return suit == TileSuit.WIND || suit == TileSuit.DRAGON;
    }

    public boolean isTerminal() {
        return suit.isNumbered() && (rank == 1 || rank == 9);
    }

    public boolean isTerminalOrHonor() {
        return isHonor() || isTerminal();
    }

    public boolean isFlower() {
        return suit == TileSuit.FLOWER;
    }

    public boolean isBasic() {
        return id >= 0 && id < BASIC_TILE_KIND_COUNT;
    }

    public static boolean isValidBasicId(int id) {
        return id >= 0 && id < BASIC_TILE_KIND_COUNT;
    }

    public static boolean isValidAnyId(int id) {
        return id >= 0 && id < ALL_TILE_KIND_COUNT;
    }

    public static MahjongTile fromId(int id) {
        if (id < 0 || id >= ALL_TILE_KIND_COUNT) {
            throw new IllegalArgumentException("Tile id out of range [0..41]: " + id);
        }
        return BY_ID[id];
    }

    public static TileSuit suitOf(int id) {
        return fromId(id).getSuit();
    }

    public static int rankOf(int id) {
        return fromId(id).getRank();
    }

    public static boolean isTerminalOrHonor(int id) {
        return isValidBasicId(id) && BY_ID[id].isTerminalOrHonor();
    }

    public static boolean isHonor(int id) {
        return isValidBasicId(id) && BY_ID[id].isHonor();
    }
}
