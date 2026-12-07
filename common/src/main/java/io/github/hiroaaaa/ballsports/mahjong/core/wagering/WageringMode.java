package io.github.hiroaaaa.ballsports.mahjong.core.wagering;

/**
 * 麻将下注模式（开局即锁定直至大局结束，防止中途变更为翻倍印钞）。
 */
public enum WageringMode {
    NONE,
    SOLO_VS_AI,
    MULTIPLAYER;

    public static WageringMode fromOrdinal(int ordinal) {
        WageringMode[] vals = values();
        if (ordinal < 0 || ordinal >= vals.length) {
            return NONE;
        }
        return vals[ordinal];
    }
}
