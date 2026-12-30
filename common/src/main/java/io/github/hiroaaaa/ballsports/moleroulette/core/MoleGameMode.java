package io.github.hiroaaaa.ballsports.moleroulette.core;

public enum MoleGameMode {
    PVP(0, "gui.ballsports.mole_roulette.mode.pvp"),
    PVM(1, "gui.ballsports.mole_roulette.mode.pvm"),
    MVM(2, "gui.ballsports.mole_roulette.mode.mvm");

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
        MoleGameMode[] values = values();
        return values[(id + 1) % values.length];
    }

    public static MoleGameMode byId(int id) {
        if (id == 1) return PVM;
        if (id == 2) return MVM;
        return PVP;
    }
}
