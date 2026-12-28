package io.github.hiroaaaa.ballsports.sport.hockey.core;

/**
 * Pure Java 8 sprint burst stamina state machine (0..100).
 * - ~4.0s continuous burst sprint (1.25/tick drain).
 * - 0.70s recovery delay after releasing sprint, then smooth refill (~3.0s empty -> full).
 * - Exhaustion lock prevents micro-tap sprint exploits until stamina recovers >= 20%.
 * - Soft HUD fade-out after sitting full for 2.0s.
 */
public final class HockeyStaminaState {
    public static final double MAX_STAMINA = 100.0;
    public static final double DRAIN_PER_TICK = 1.25;
    public static final int RECOVER_DELAY_TICKS = 14;
    public static final double RECOVER_PER_TICK = 1.65;
    public static final double EXHAUSTED_UNLOCK_THRESHOLD = 20.0;
    public static final int FULL_FADE_DELAY_TICKS = 40;
    public static final int FULL_FADE_TICKS = 16;

    private double stamina = MAX_STAMINA;
    private int recoverDelayTicks;
    private boolean exhaustedLock;
    private int fullIdleTicks = FULL_FADE_DELAY_TICKS + FULL_FADE_TICKS;

    public double stamina() { return stamina; }
    public float ratio01() { return (float) (stamina / MAX_STAMINA); }
    public boolean isExhaustedLocked() { return exhaustedLock; }

    public void reset() {
        stamina = MAX_STAMINA;
        recoverDelayTicks = 0;
        exhaustedLock = false;
        fullIdleTicks = FULL_FADE_DELAY_TICKS + FULL_FADE_TICKS;
    }

    /**
     * Advances stamina by 1 client tick.
     *
     * @param wantBurst      true when holding Sprint + W on hockey ice
     * @param staminaLimited true when stamina consumption & lock are active (default ON in MVP)
     * @return true if burst skate sprint is actually allowed this tick
     */
    public boolean tick(boolean wantBurst, boolean staminaLimited) {
        if (!staminaLimited) {
            stamina = MAX_STAMINA;
            exhaustedLock = false;
            recoverDelayTicks = 0;
            fullIdleTicks = FULL_FADE_DELAY_TICKS + FULL_FADE_TICKS;
            return wantBurst;
        }
        if (wantBurst && !exhaustedLock && stamina > 0.0) {
            stamina = Math.max(0.0, stamina - DRAIN_PER_TICK);
            recoverDelayTicks = RECOVER_DELAY_TICKS;
            fullIdleTicks = 0;
            if (stamina <= 1.0e-4) {
                stamina = 0.0;
                exhaustedLock = true;
                return false;
            }
            return true;
        }
        if (recoverDelayTicks > 0) {
            recoverDelayTicks--;
        } else if (stamina < MAX_STAMINA) {
            stamina = Math.min(MAX_STAMINA, stamina + RECOVER_PER_TICK);
            if (exhaustedLock && stamina >= EXHAUSTED_UNLOCK_THRESHOLD) {
                exhaustedLock = false;
            }
        }
        if (stamina >= MAX_STAMINA - 1.0e-4) {
            fullIdleTicks = Math.min(FULL_FADE_DELAY_TICKS + FULL_FADE_TICKS + 10, fullIdleTicks + 1);
        } else {
            fullIdleTicks = 0;
        }
        return false;
    }

    /** Returns 0.0 (hidden) .. 1.0 (fully opaque) with soft fade-out after staying full for 2.0s. */
    public float hudAlpha() {
        if (stamina < MAX_STAMINA - 1.0e-4 || exhaustedLock) {
            return 1.0F;
        }
        if (fullIdleTicks <= FULL_FADE_DELAY_TICKS) {
            return 1.0F;
        }
        int over = fullIdleTicks - FULL_FADE_DELAY_TICKS;
        return Math.max(0.0F, 1.0F - (over / (float) FULL_FADE_TICKS));
    }
}
