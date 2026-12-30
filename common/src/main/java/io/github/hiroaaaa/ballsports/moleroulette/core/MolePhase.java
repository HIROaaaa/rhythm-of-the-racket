package io.github.hiroaaaa.ballsports.moleroulette.core;

public enum MolePhase {
    WAITING(0, "hud.ballsports.mole_roulette.phase.waiting"),
    SUPPLY(1, "hud.ballsports.mole_roulette.phase.supply"),
    HIDE_PHASE(2, "hud.ballsports.mole_roulette.phase.hide"),
    ATTACK_PHASE(3, "hud.ballsports.mole_roulette.phase.attack"),
    RESOLVE_HIT(4, "hud.ballsports.mole_roulette.phase.resolve_hit"),
    RESOLVE_MISS(5, "hud.ballsports.mole_roulette.phase.resolve_miss"),
    DISCARD_OVERFLOW(7, "hud.ballsports.mole_roulette.phase.discard"),
    MATCH_END(6, "hud.ballsports.mole_roulette.phase.match_end");

    private final int id;
    private final String translationKey;

    MolePhase(int id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public int getId() {
        return id;
    }

    public String getTranslationKey() {
        return translationKey;
    }

    public boolean isRunning() {
        return this != WAITING;
    }

    public boolean isHiderConcealed() {
        return this == DISCARD_OVERFLOW || this == SUPPLY || this == HIDE_PHASE || this == ATTACK_PHASE;
    }

    public boolean usesCinematicCamera() {
        return isResolve() || this == MATCH_END;
    }

    public boolean isResolve() {
        return this == RESOLVE_HIT || this == RESOLVE_MISS;
    }

    public static MolePhase byId(int id) {
        MolePhase[] values = values();
        for (int i = 0; i < values.length; i++) {
            if (values[i].id == id) {
                return values[i];
            }
        }
        return WAITING;
    }

    public boolean shouldSyncTimer(int before, int after, long elapsed) {
        return usesCinematicCamera() ? elapsed >= 4 : (before + 19) / 20 != (after + 19) / 20;
    }
}
