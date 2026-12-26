package io.github.hiroaaaa.ballsports.sport.soccer.core;

/**
 * Pure Java 8 decision policy for Speed II movement boost during active soccer play.
 * Never overwrites higher-amplifier Speed effects (Speed III+) or longer player-owned potions,
 * and cleanly revokes only short soccer-managed Speed II instances when leaving play.
 */
public final class SoccerSpeedPolicy {
    public static final int SPEED_AMPLIFIER = 1; // Speed II (~6.0 m/s walk, ~7.86 m/s sprint)
    public static final int SPEED_DURATION_TICKS = 40; // ~2.0s soft refresh window (35..45 ticks)
    public static final int REFRESH_REMAINING_THRESHOLD = 24;
    public static final int DRIBBLE_ACTIVE_GRACE_TICKS = 28;
    public static final int MATCH_ACTIVE_GRACE_TICKS = 20;

    private SoccerSpeedPolicy() {
    }

    /**
     * Returns true when the server should apply/refresh the soccer-managed Speed II effect.
     * Preserves any existing Speed III+ effect or any Speed II effect with duration longer than ours.
     */
    public static boolean shouldApplySpeed(boolean soccerActive,
                                           boolean hasExistingSpeed,
                                           int existingAmplifier,
                                           int existingDuration) {
        if (!soccerActive) {
            return false;
        }
        if (!hasExistingSpeed) {
            return true;
        }
        if (existingAmplifier > SPEED_AMPLIFIER) {
            return false;
        }
        if (existingAmplifier == SPEED_AMPLIFIER && existingDuration > SPEED_DURATION_TICKS) {
            return false;
        }
        if (existingAmplifier < SPEED_AMPLIFIER) {
            return true;
        }
        return existingDuration <= REFRESH_REMAINING_THRESHOLD;
    }

    /**
     * Returns true when the server should remove our short soccer-managed Speed II effect
     * (after match stop, leaving the pitch, or disconnecting) without disturbing player potions.
     */
    public static boolean shouldClearManagedSpeed(boolean soccerActive,
                                                  boolean managedBySoccer,
                                                  boolean hasExistingSpeed,
                                                  int existingAmplifier,
                                                  int existingDuration) {
        if (soccerActive || !managedBySoccer || !hasExistingSpeed) {
            return false;
        }
        return existingAmplifier == SPEED_AMPLIFIER && existingDuration <= SPEED_DURATION_TICKS;
    }
}
