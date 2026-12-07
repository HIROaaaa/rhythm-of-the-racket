package io.github.hiroaaaa.ballsports.mahjong.world;

/**
 * 自动麻将桌机械动画状态机阶段。
 */
public enum TableAnimState {
    IDLE,
    SHUFFLING,
    WALL_RISING,
    DICE_ROLLING,
    DEALING,
    PLAYING;

    public boolean isAnimatingStart() {
        return this == SHUFFLING || this == WALL_RISING || this == DICE_ROLLING || this == DEALING;
    }

    public static TableAnimState fromOrdinal(int ordinal) {
        TableAnimState[] vals = values();
        if (ordinal < 0 || ordinal >= vals.length) {
            return IDLE;
        }
        return vals[ordinal];
    }
}
