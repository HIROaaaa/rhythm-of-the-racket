package io.github.hiroaaaa.ballsports.whacamole.core;

/**
 * State of a single hole in the 3x3 Whac-A-Mole grid.
 */
public final class WhacHoleState {
    public enum Stage {
        EMPTY(0),
        RISING(1),
        UP(2),
        RETRACTING(3),
        BONKED(4);

        private final int id;

        Stage(int id) {
            this.id = id;
        }

        public int getId() {
            return id;
        }

        public static Stage byId(int id) {
            Stage[] vals = values();
            if (id >= 0 && id < vals.length) {
                return vals[id];
            }
            return EMPTY;
        }
    }

    public static final int RISE_TICKS = 4;
    public static final int RETRACT_TICKS = 5;
    public static final int RETRACT_GRACE_TICKS = 3;
    public static final int BONK_SQUASH_TICKS = 8;

    public Stage stage = Stage.EMPTY;
    public MoleType type = MoleType.NORMAL;
    public int cycleId = 0;
    public int stateTicks = 0;
    public int stayDuration = 30;
    public boolean helmetOn = false;
    public boolean cycleHitConsumed = false;
    public boolean maidIgnoredBomb = false;
    public boolean helmetKnockedFx = false;
    public int helmetFlyTicks = 0;
    public long poppedAtTick = -1L;
    public long helmetHitTick = -100L;

    public boolean isOccupied() {
        return stage != Stage.EMPTY;
    }

    /**
     * Returns true when a whack packet is allowed to score against this hole,
     * including the forgiving retract grace window (first 3 ticks of retract).
     */
    public boolean isHittable() {
        if (cycleHitConsumed) {
            return false;
        }
        if (stage == Stage.RISING || stage == Stage.UP) {
            return true;
        }
        return stage == Stage.RETRACTING && stateTicks < RETRACT_GRACE_TICKS;
    }

    /**
     * Normalized vertical extension in [0.0, 1.0] for smooth BER interpolation.
     */
    public float heightFactor(float partialTicks) {
        float t = stateTicks + partialTicks;
        switch (stage) {
            case RISING: {
                float p = clamp01(t / RISE_TICKS);
                return 1.0F - (1.0F - p) * (1.0F - p);
            }
            case UP:
                return 1.0F;
            case RETRACTING: {
                float p = clamp01(t / RETRACT_TICKS);
                return 1.0F - p * p;
            }
            case BONKED: {
                if (t < 3.0F) {
                    return 0.92F;
                }
                float p = clamp01((t - 3.0F) / (BONK_SQUASH_TICKS - 3.0F));
                return 0.92F * (1.0F - p);
            }
            default:
                return 0.0F;
        }
    }

    /**
     * Y-axis squash factor: 1.0 normal -> 0.25 at the instant of bonk impact.
     */
    public float squashScaleY(float partialTicks) {
        if (stage != Stage.BONKED) {
            return 1.0F;
        }
        float t = stateTicks + partialTicks;
        if (t <= 1.2F) {
            float p = clamp01(t / 1.2F);
            return 1.0F - 0.75F * p;
        }
        float p = clamp01((t - 1.2F) / (BONK_SQUASH_TICKS - 1.2F));
        return 0.25F + 0.55F * p;
    }

    public void spawn(MoleType moleType, int newCycleId, int stayTicks, long nowTick) {
        this.stage = Stage.RISING;
        this.type = moleType;
        this.cycleId = newCycleId;
        this.stateTicks = 0;
        this.stayDuration = Math.max(10, stayTicks);
        this.helmetOn = (moleType == MoleType.HELMET);
        this.cycleHitConsumed = false;
        this.maidIgnoredBomb = false;
        this.helmetKnockedFx = false;
        this.helmetFlyTicks = 0;
        this.poppedAtTick = nowTick;
        this.helmetHitTick = -100L;
    }

    public void clear() {
        this.stage = Stage.EMPTY;
        this.type = MoleType.NORMAL;
        this.stateTicks = 0;
        this.helmetOn = false;
        this.cycleHitConsumed = false;
        this.maidIgnoredBomb = false;
        this.helmetKnockedFx = false;
        this.helmetFlyTicks = 0;
    }

    public void tick() {
        if (helmetFlyTicks > 0) {
            helmetFlyTicks--;
        }
        if (stage == Stage.EMPTY) {
            return;
        }
        stateTicks++;
        switch (stage) {
            case RISING:
                if (stateTicks >= RISE_TICKS) {
                    stage = Stage.UP;
                    stateTicks = 0;
                }
                break;
            case UP:
                if (stateTicks >= stayDuration) {
                    stage = Stage.RETRACTING;
                    stateTicks = 0;
                }
                break;
            case RETRACTING:
                if (stateTicks >= RETRACT_TICKS) {
                    clear();
                }
                break;
            case BONKED:
                if (stateTicks >= BONK_SQUASH_TICKS) {
                    clear();
                }
                break;
            default:
                break;
        }
    }

    private static float clamp01(float v) {
        if (v < 0.0F) {
            return 0.0F;
        }
        if (v > 1.0F) {
            return 1.0F;
        }
        return v;
    }
}
