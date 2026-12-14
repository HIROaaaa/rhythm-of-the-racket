package io.github.hiroaaaa.ballsports.core.util;

/**
 * Pure-Java smoothing and deadband controller for seated table maids so pitch
 * converges cleanly toward the board surface without brain/LookControl nodding jitter.
 */
public final class TableMaidLook {

    public static final float MIN_TABLE_PITCH_DEG = 16.0F;
    public static final float MAX_TABLE_PITCH_DEG = 24.0F;
    public static final float DEFAULT_TABLE_PITCH_DEG = 19.0F;
    public static final float ACTIVE_TABLE_PITCH_DEG = 21.5F;
    public static final float PITCH_DEADBAND_DEG = 0.35F;
    public static final float PITCH_MAX_STEP_DEG = 3.0F;
    public static final float YAW_DEADBAND_DEG = 0.5F;
    public static final float YAW_MAX_STEP_DEG = 6.0F;

    private TableMaidLook() {
    }

    public static float stepPitch(float currentPitch, float targetPitch) {
        float clampedTarget = clamp(targetPitch, MIN_TABLE_PITCH_DEG, MAX_TABLE_PITCH_DEG);
        float diff = clampedTarget - currentPitch;
        if (Math.abs(diff) <= PITCH_DEADBAND_DEG) {
            return clampedTarget;
        }
        float step = Math.signum(diff) * Math.min(PITCH_MAX_STEP_DEG, Math.abs(diff));
        float next = currentPitch + step;
        if ((diff > 0.0F && next > clampedTarget) || (diff < 0.0F && next < clampedTarget)) {
            return clampedTarget;
        }
        return clamp(next, -89.0F, 89.0F);
    }

    public static float stepYaw(float currentYaw, float targetYaw) {
        float diff = wrapDegrees(targetYaw - currentYaw);
        if (Math.abs(diff) <= YAW_DEADBAND_DEG) {
            return wrapDegrees(targetYaw);
        }
        float step = Math.signum(diff) * Math.min(YAW_MAX_STEP_DEG, Math.abs(diff));
        return wrapDegrees(currentYaw + step);
    }

    public static float clampSeatRelativeYaw(float seatYaw, float desiredYaw, float maxOffsetDeg) {
        float limit = Math.max(0.0F, maxOffsetDeg);
        float delta = clamp(wrapDegrees(desiredYaw - seatYaw), -limit, limit);
        return wrapDegrees(seatYaw + delta);
    }

    public static float wrapDegrees(float deg) {
        float d = deg % 360.0F;
        if (d >= 180.0F) {
            d -= 360.0F;
        }
        if (d < -180.0F) {
            d += 360.0F;
        }
        return d;
    }

    private static float clamp(float val, float min, float max) {
        return val < min ? min : (val > max ? max : val);
    }
}
