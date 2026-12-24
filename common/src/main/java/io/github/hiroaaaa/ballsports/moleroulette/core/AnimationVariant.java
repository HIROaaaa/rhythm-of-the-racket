package io.github.hiroaaaa.ballsports.moleroulette.core;

public enum AnimationVariant {
    STANDARD(0, false),
    MAID_BONK(1, false),
    DOLL_SWAP(2, false),
    DODGE_TAUNT(3, false),
    WINE_FOX_TAIL_PULL(4, true),
    WINE_FOX_TAIL_WHIP(5, true),
    WINE_FOX_TAIL_SLAM(6, true);

    private final int id;
    private final boolean wineFoxSpecial;

    AnimationVariant(int id, boolean wineFoxSpecial) {
        this.id = id;
        this.wineFoxSpecial = wineFoxSpecial;
    }

    public int getId() {
        return id;
    }

    public boolean isWineFoxSpecial() {
        return wineFoxSpecial;
    }

    public boolean isTailPull() {
        return this == WINE_FOX_TAIL_PULL;
    }

    public boolean isTailWhip() {
        return this == WINE_FOX_TAIL_WHIP;
    }

    public boolean isTailSlam() {
        return this == WINE_FOX_TAIL_SLAM;
    }

    public static AnimationVariant byId(int id) {
        AnimationVariant[] values = values();
        for (int i = 0; i < values.length; i++) {
            if (values[i].id == id) {
                return values[i];
            }
        }
        return STANDARD;
    }
}
