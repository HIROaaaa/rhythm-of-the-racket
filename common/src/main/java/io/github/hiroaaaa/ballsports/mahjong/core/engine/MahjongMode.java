package io.github.hiroaaaa.ballsports.mahjong.core.engine;

public enum MahjongMode {
    SICHUAN, RIICHI, GUOBIAO, HK, SPIRIT_RIICHI;

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static boolean isRiichi(String id) {
        return "riichi".equals(id) || "spirit_riichi".equals(id);
    }
}
