package io.github.hiroaaaa.ballsports.moleroulette.core;

public enum MoleRole {
    NONE(0, "hud.ballsports.mole_roulette.role.spectator"),
    ATTACKER(1, "hud.ballsports.mole_roulette.role.attacker"),
    HIDER(2, "hud.ballsports.mole_roulette.role.hider");

    private final int id;
    private final String translationKey;

    MoleRole(int id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public int getId() {
        return id;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public static MoleRole byId(int id) {
        if (id == 1) return ATTACKER;
        if (id == 2) return HIDER;
        return NONE;
    }
}
