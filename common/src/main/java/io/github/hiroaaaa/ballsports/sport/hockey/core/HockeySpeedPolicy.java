package io.github.hiroaaaa.ballsports.sport.hockey.core;

/**
 * Pure Java 8 skating speed policy for Ice Hockey:
 * - Grants non-intrusive Speed I (amp = 0, 40 tick soft refresh) inside the rink without overwriting
 *   stronger/longer/particle-bearing player potions.
 * - Differentiates forward W glide (~6.75 m/s) from lateral A/D strafe (~4.50 m/s) and S backskate (~4.35 m/s),
 *   and elevates Burst Sprint + W (~8.55 m/s) when stamina permits.
 */
public final class HockeySpeedPolicy {
    public static final int SPEED_AMPLIFIER = 0; // Speed I baseline (+20%)
    public static final int SPEED_DURATION_TICKS = 40;
    public static final int REFRESH_REMAINING_THRESHOLD = 24;

    public static final byte SKATE_MODE_OFF = 0;
    public static final byte SKATE_MODE_FWD = 1;
    public static final byte SKATE_MODE_BURST = 2;

    /** Target steady-state horizontal speeds in m/s (1 block = 1 m; MC tick velocity = m/s * 0.05). */
    public static final double NORMAL_FWD_MS = 6.75;
    public static final double BURST_FWD_MS = 8.55;
    public static final double STRAFE_MS = 4.50;
    public static final double BACK_MS = 4.35;

    /** Synced server movement attribute bonus keeping server validation aligned with client skate speed. */
    public static final double ATTR_BONUS_FWD = 0.30;
    public static final double ATTR_BONUS_BURST = 0.65;

    public static final double FWD_ACCEL_BLEND = 0.24;
    public static final double BURST_ACCEL_BLEND = 0.28;
    public static final double LATERAL_CAP_BLEND = 0.42;

    private HockeySpeedPolicy() {
    }

    public static boolean shouldApplySpeed(boolean inRink,
                                           boolean hasExistingSpeed,
                                           int existingAmplifier,
                                           int existingDuration,
                                           boolean existingShowParticles) {
        if (!inRink) {
            return false;
        }
        if (!hasExistingSpeed) {
            return true;
        }
        if (existingAmplifier > SPEED_AMPLIFIER) {
            return false;
        }
        if (existingShowParticles && existingAmplifier >= SPEED_AMPLIFIER) {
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

    public static boolean shouldClearManagedSpeed(boolean inRink,
                                                  boolean managedByHockey,
                                                  boolean hasExistingSpeed,
                                                  int existingAmplifier,
                                                  int existingDuration,
                                                  boolean existingShowParticles) {
        if (inRink || !managedByHockey || !hasExistingSpeed || existingShowParticles) {
            return false;
        }
        return existingAmplifier == SPEED_AMPLIFIER && existingDuration <= SPEED_DURATION_TICKS;
    }

    public static double attributeBonusForMode(byte mode) {
        if (mode == SKATE_MODE_BURST) {
            return ATTR_BONUS_BURST;
        }
        if (mode == SKATE_MODE_FWD) {
            return ATTR_BONUS_FWD;
        }
        return 0.0;
    }

    /**
     * Pure directional skate velocity solver (inputs & outputs in blocks/tick).
     * {@code forwardInput}: +1 W, -1 S; {@code rightInput}: +1 D, -1 A.
     * Forward W accelerates smoothly toward 6.75 m/s (or 8.55 m/s when bursting);
     * pure or diagonal A/D lateral component stays strictly capped at 4.50 m/s;
     * S backskating stays controlled at 4.35 m/s.
     */
    public static void computeDirectionalSkateVelocity(double vx, double vz,
                                                       double faceX, double faceZ,
                                                       float forwardInput, float rightInput,
                                                       boolean burstActive,
                                                       double[] outVxVz) {
        double fLen = Math.hypot(faceX, faceZ);
        if (fLen <= 1.0e-5) {
            outVxVz[0] = vx;
            outVxVz[1] = vz;
            return;
        }
        double fx = faceX / fLen;
        double fz = faceZ / fLen;
        // Right vector in MC horizontal plane (forward = (-sin(yaw), cos(yaw)), right = (-cos(yaw), -sin(yaw)))
        double rx = -fz;
        double rz = fx;

        double vFwd = vx * fx + vz * fz;
        double vRight = vx * rx + vz * rz;

        if (forwardInput > 0.05F) {
            double targetFwd = (burstActive ? BURST_FWD_MS : NORMAL_FWD_MS) * 0.05;
            double blend = burstActive ? BURST_ACCEL_BLEND : FWD_ACCEL_BLEND;
            vFwd += (targetFwd - vFwd) * blend;
            if (vFwd > targetFwd) {
                vFwd = targetFwd;
            }
        } else if (forwardInput < -0.05F) {
            double maxBack = BACK_MS * 0.05;
            if (vFwd < -maxBack) {
                vFwd += (-maxBack - vFwd) * LATERAL_CAP_BLEND;
            }
        }

        double maxLat = STRAFE_MS * 0.05;
        if (Math.abs(rightInput) > 0.05F) {
            double targetLat = Math.signum(rightInput) * maxLat;
            if (Math.abs(vRight) > maxLat) {
                vRight += (targetLat - vRight) * LATERAL_CAP_BLEND;
            }
        } else if (forwardInput > 0.05F && Math.abs(vRight) > maxLat) {
            vRight *= 0.85;
        }

        outVxVz[0] = fx * vFwd + rx * vRight;
        outVxVz[1] = fz * vFwd + rz * vRight;
    }
}
