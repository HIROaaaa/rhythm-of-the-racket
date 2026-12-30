package io.github.hiroaaaa.ballsports.moleroulette.core;

/**
 * Fair selectable AI difficulty tiers for Mole Roulette PvM matches.
 * Every tier consumes strictly the public/self {@link MoleViewSnapshot} with zero secret-hole access.
 */
public enum MoleAiDifficulty {
    EASY(0, "gui.ballsports.mole_roulette.difficulty.easy"),
    NORMAL(1, "gui.ballsports.mole_roulette.difficulty.normal"),
    HARD(2, "gui.ballsports.mole_roulette.difficulty.hard");

    private final int id;
    private final String translationKey;

    MoleAiDifficulty(int id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public int getId() {
        return id;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public MoleAiDifficulty next() {
        MoleAiDifficulty[] values = values();
        return values[(id + 1) % values.length];
    }

    public static MoleAiDifficulty byId(int id) {
        MoleAiDifficulty[] values = values();
        for (int i = 0; i < values.length; i++) {
            if (values[i].id == id) {
                return values[i];
            }
        }
        return NORMAL;
    }
}
