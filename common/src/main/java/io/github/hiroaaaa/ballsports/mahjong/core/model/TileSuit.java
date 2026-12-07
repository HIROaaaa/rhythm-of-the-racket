package io.github.hiroaaaa.ballsports.mahjong.core.model;

/**
 * 麻将牌花色分类。
 */
public enum TileSuit {
    WAN("万", true, 0),
    TIAO("条", true, 9),
    BING("饼", true, 18),
    WIND("风", false, 27),
    DRAGON("箭", false, 31),
    FLOWER("花", false, 34);

    private final String displayName;
    private final boolean numbered;
    private final int startId;

    TileSuit(String displayName, boolean numbered, int startId) {
        this.displayName = displayName;
        this.numbered = numbered;
        this.startId = startId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isNumbered() {
        return numbered;
    }

    public int getStartId() {
        return startId;
    }

    public static TileSuit fromOrdinal(int ordinal) {
        TileSuit[] values = values();
        if (ordinal < 0 || ordinal >= values.length) {
            throw new IllegalArgumentException("Invalid suit ordinal: " + ordinal);
        }
        return values[ordinal];
    }
}
