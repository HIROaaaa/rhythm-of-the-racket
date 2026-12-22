package io.github.hiroaaaa.ballsports.moleroulette.core;

/**
 * Resolve animation variant selector. Phase 1 uses STANDARD / DOLL_SWAP / MAID_BONK;
 * Wine Fox variants are reserved for Phase 2 skeletal choreography hooks.
 */
public enum AnimationVariant {
    STANDARD(0, false),
    MAID_BONK(1, false),
    DOLL_SWAP(2, false),
    DODGE_TAUNT(3, false),
    WINE_FOX_TAIL_WHIP(4, true),
    WINE_FOX_FLY_KICK(5, true);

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
