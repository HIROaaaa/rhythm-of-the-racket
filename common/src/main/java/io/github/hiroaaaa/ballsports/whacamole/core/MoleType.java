package io.github.hiroaaaa.ballsports.whacamole.core;

/**
 * Five Whac-A-Mole target archetypes and their base scoring rules.
 */
public enum MoleType {
    NORMAL(0, 10, 1, 36, 30, 24),
    GOLDEN(1, 30, 2, 24, 20, 16),
    HELMET(2, 20, 1, 44, 38, 30),
    BOMB(3, -20, 0, 32, 28, 24),
    CLOCK(4, 10, 1, 34, 28, 24);

    public static final int HELMET_FIRST_HIT_SCORE = 5;
    public static final int CLOCK_BONUS_TICKS = 60; // +3 seconds

    private final int id;
    private final int baseScore;
    private final int comboDelta;
    private final int warmupStayTicks;
    private final int advancedStayTicks;
    private final int feverStayTicks;

    MoleType(int id, int baseScore, int comboDelta,
             int warmupStayTicks, int advancedStayTicks, int feverStayTicks) {
        this.id = id;
        this.baseScore = baseScore;
        this.comboDelta = comboDelta;
        this.warmupStayTicks = warmupStayTicks;
        this.advancedStayTicks = advancedStayTicks;
        this.feverStayTicks = feverStayTicks;
    }

    public int getId() {
        return id;
    }

    public int getBaseScore() {
        return baseScore;
    }

    public int getComboDelta() {
        return comboDelta;
    }

    public int stayTicksFor(WhacPhase phase) {
        if (phase == WhacPhase.FEVER) {
            return feverStayTicks;
        }
        if (phase == WhacPhase.ADVANCED) {
            return advancedStayTicks;
        }
        return warmupStayTicks;
    }

    public static MoleType byId(int id) {
        MoleType[] vals = values();
        if (id >= 0 && id < vals.length) {
            return vals[id];
        }
        return NORMAL;
    }
}
