package io.github.hiroaaaa.ballsports.mahjong.core.wagering;

/**
 * 麻将下注大局中的四席位身份。
 */
public enum WageringSeatRole {
    AI,
    HUMAN_ACTIVE,
    HUMAN_FOLDED;

    public static WageringSeatRole fromOrdinal(int ordinal) {
        WageringSeatRole[] vals = values();
        if (ordinal < 0 || ordinal >= vals.length) {
            return AI;
        }
        return vals[ordinal];
    }
}
