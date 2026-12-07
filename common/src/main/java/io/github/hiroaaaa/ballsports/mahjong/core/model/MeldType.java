package io.github.hiroaaaa.ballsports.mahjong.core.model;

/**
 * 副露类型枚举。
 */
public enum MeldType {
    CHI(3, true, false),
    PENG(3, true, false),
    MIN_GANG(4, true, true),
    AN_GANG(4, false, true),
    JIA_GANG(4, true, true);

    private final int tileCount;
    private final boolean open;
    private final boolean gang;

    MeldType(int tileCount, boolean open, boolean gang) {
        this.tileCount = tileCount;
        this.open = open;
        this.gang = gang;
    }

    public int getTileCount() {
        return tileCount;
    }

    /**
     * 是否为明副露（破坏门前清）。暗杠 AN_GANG 不破坏门前清。
     */
    public boolean isOpen() {
        return open;
    }

    public boolean isGang() {
        return gang;
    }
}
