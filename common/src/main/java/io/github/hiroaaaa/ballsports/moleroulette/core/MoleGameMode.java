package io.github.hiroaaaa.ballsports.moleroulette.core;

public enum MoleGameMode {
    PVP(0, "gui.ballsports.mole_roulette.mode.pvp"),
    PVM(1, "gui.ballsports.mole_roulette.mode.pvm");

    private final int id;
    private final String translationKey;

    MoleGameMode(int id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public int getId() {
        return id;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public MoleGameMode next() {
        return this == PVP ? PVM : PVP;
    }

    public static MoleGameMode byId(int id) {
        return id == 1 ? PVM : PVP;
    }
}
