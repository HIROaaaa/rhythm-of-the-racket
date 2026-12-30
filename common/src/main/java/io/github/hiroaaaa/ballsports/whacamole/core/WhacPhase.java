package io.github.hiroaaaa.ballsports.whacamole.core;

/**
 * 60-second arcade pacing curve:
 * WARMUP (60s-40s), ADVANCED (40s-15s), FEVER (15s-0s).
 */
public enum WhacPhase {
    WARMUP(0, 1, 2, 1.0F, false),
    ADVANCED(1, 2, 3, 1.0F, true),
    FEVER(2, 2, 3, 1.5F, true);

    public static final int ROUND_DURATION_TICKS = 1200; // 60 seconds
    public static final int ADVANCED_START_REMAINING = 800; // 40 seconds left
    public static final int FEVER_START_REMAINING = 300; // 15 seconds left

    private final int id;
    private final int minConcurrent;
    private final int maxConcurrent;
    private final float scoreMultiplier;
    private final boolean bombsAllowed;

    WhacPhase(int id, int minConcurrent, int maxConcurrent, float scoreMultiplier, boolean bombsAllowed) {
        this.id = id;
        this.minConcurrent = minConcurrent;
        this.maxConcurrent = maxConcurrent;
        this.scoreMultiplier = scoreMultiplier;
        this.bombsAllowed = bombsAllowed;
    }

    public int getId() {
        return id;
    }

    public int getMinConcurrent() {
        return minConcurrent;
    }

    public int getMaxConcurrent() {
        return maxConcurrent;
    }

    public float getScoreMultiplier() {
        return scoreMultiplier;
    }

    public boolean areBombsAllowed() {
        return bombsAllowed;
    }

    public static WhacPhase fromRemainingTicks(int remainingTicks) {
        if (remainingTicks <= FEVER_START_REMAINING) {
            return FEVER;
        }
        if (remainingTicks <= ADVANCED_START_REMAINING) {
            return ADVANCED;
        }
        return WARMUP;
    }

    public static WhacPhase byId(int id) {
        WhacPhase[] vals = values();
        if (id >= 0 && id < vals.length) {
            return vals[id];
        }
        return WARMUP;
    }
}
