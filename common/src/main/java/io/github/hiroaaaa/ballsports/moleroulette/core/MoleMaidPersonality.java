package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.UUID;

/**
 * Stable per-maid personality assigned deterministically from the maid's UUID.
 */
public enum MoleMaidPersonality {
    AIRHEAD(0, "gui.ballsports.mole_roulette.personality.airhead", 0.25, 0.35, 0.20, 0.40),
    CAUTIOUS(1, "gui.ballsports.mole_roulette.personality.cautious", 0.90, 0.85, 0.15, 0.80),
    RECKLESS(2, "gui.ballsports.mole_roulette.personality.reckless", 0.30, 0.95, 0.85, 0.20),
    CUNNING(3, "gui.ballsports.mole_roulette.personality.cunning", 0.70, 0.65, 0.35, 0.95),
    CLEVER(4, "gui.ballsports.mole_roulette.personality.clever", 0.95, 0.75, 0.20, 0.90);

    private final int id;
    private final String translationKey;
    public final double infoDiscipline;
    public final double defenseBias;
    public final double blindMalletRate;
    public final double historyWeight;

    MoleMaidPersonality(int id, String translationKey,
                        double infoDiscipline, double defenseBias,
                        double blindMalletRate, double historyWeight) {
        this.id = id;
        this.translationKey = translationKey;
        this.infoDiscipline = infoDiscipline;
        this.defenseBias = defenseBias;
        this.blindMalletRate = blindMalletRate;
        this.historyWeight = historyWeight;
    }

    double value(MoleItemType item) {
        switch (item) {
            case MAGNIFYING_GLASS: return 1 + infoDiscipline;
            case HEAVY_MALLET: return 1 + blindMalletRate;
            case DECOY_BELL: return historyWeight;
            case HOLE_BOARD: return infoDiscipline;
            case SAFETY_HELMET: return defenseBias;
            case SUBSTITUTE_DOLL: return 1 + defenseBias;
            case STEAL_GLOVE: return 0.9 + infoDiscipline * 0.6;
            case TREMOR_DRUM: return 0.8 + blindMalletRate * 0.7;
            case THORN_VEST: return 0.9 + defenseBias * 0.9;
            case FORTUNE_DICE: return 0.8 + blindMalletRate * 0.5;
            default: return 1;
        }
    }

    public int getId() {
        return id;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public static MoleMaidPersonality fromUuid(UUID uuid) {
        if (uuid == null) {
            return CLEVER;
        }
        long h = uuid.getMostSignificantBits() ^ Long.rotateLeft(uuid.getLeastSignificantBits(), 17);
        h ^= (h >>> 33);
        h *= 0xff51afd7ed558ccdL;
        h ^= (h >>> 33);
        int idx = Math.floorMod((int) (h ^ (h >>> 32)), values().length);
        return values()[idx];
    }
}
