package io.github.hiroaaaa.ballsports.mahjong.core.skill;

public enum MahjongSkill {
    RANDOM, WEATHERCALLER, ANVIL_REFORGE, ECHO_STEP, ORBIT_SHIFT, EMBER_COMEBACK,
    SEAL_RECLAIM, RIVER_EXCHANGE, RANK_ASCEND, SPIRIT_TALLY, TWIN_PATROL,
    RINSHAN_BLOOM, LUNAR_NOCTURNE, CRIMSON_HOARD, CLEAR_MIRROR,
    SPIRIT_SAFEGUARD, CELESTIAL_GLIMPSE;

    public String key() {
        return "skill.ballsports.mahjong." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
