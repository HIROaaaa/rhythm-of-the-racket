package io.github.hiroaaaa.ballsports.whacamole.core;

/**
 * Supported arcade play modes for single and paired Whac-A-Mole machines.
 */
public enum WhacGameMode {
    SOLO(0, true, false, "mode.ballsports.whac.solo"),
    COOP(1, true, false, "mode.ballsports.whac.coop"),
    PK_PVP(2, false, true, "mode.ballsports.whac.pk_pvp"),
    PK_PVM(3, false, true, "mode.ballsports.whac.pk_pvm");

    private final int id;
    private final boolean allowClockMole;
    private final boolean dualMachinePk;
    private final String translationKey;

    WhacGameMode(int id, boolean allowClockMole, boolean dualMachinePk, String translationKey) {
        this.id = id;
        this.allowClockMole = allowClockMole;
        this.dualMachinePk = dualMachinePk;
        this.translationKey = translationKey;
    }

    public int getId() {
        return id;
    }

    public boolean allowsClockMole() {
        return allowClockMole;
    }

    public boolean isDualMachinePk() {
        return dualMachinePk;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public WhacGameMode next() {
        WhacGameMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public static WhacGameMode byId(int id) {
        WhacGameMode[] vals = values();
        if (id >= 0 && id < vals.length) {
            return vals[id];
        }
        return SOLO;
    }
}
