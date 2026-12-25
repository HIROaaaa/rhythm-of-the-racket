package io.github.hiroaaaa.ballsports.core.util;

public final class SeatGeometry {
    private SeatGeometry() {}

    // YSM player-format rigs bypass TLM Bedrock/GeckoLib chair offsets and expect MC Player's 0.60 riding anchor.
    public static final double YSM_SEAT_DROP = 0.60D;
    public static final double YSM_MIN_SCALE = 0.25D;
    public static final double YSM_MAX_SCALE = 2.50D;

    // The rider origin sits below the hip by the scaled TLM riding distance.
    public static double origin(double cushion, double scale) {
        return origin(cushion, scale, false);
    }

    public static double origin(double cushion, double scale, boolean ysmModel) {
        double clamped = Math.min(1.0, Math.max(0.0, scale));
        return cushion - (ysmModel ? YSM_SEAT_DROP : 0.125) * clamped;
    }

    public static double clampYsmScale(double scale) {
        if (!Double.isFinite(scale) || scale <= 0.0D) {
            return 1.0D;
        }
        return Math.max(YSM_MIN_SCALE, Math.min(YSM_MAX_SCALE, scale));
    }

    /**
     * Computes dynamic Y offset for a YSM-rendered maid across small, standard, and tall models,
     * plus an optional per-model client override for non-standard baked Root offsets.
     */
    public static double ysmMaidOrigin(double cushion, double scale, double customYOffset) {
        double custom = YsmSeatOffsetConfig.clampOffset(customYOffset);
        if (!Double.isFinite(scale) || scale <= 0.0D) {
            return cushion + custom;
        }
        double clamped = Math.max(YSM_MIN_SCALE, Math.min(YSM_MAX_SCALE, scale));
        return cushion - YSM_SEAT_DROP * clamped + custom;
    }

    /**
     * Computes seat attachment compensation for a player rider when YSM is installed.
     *
     * <p>When MC already scaled {@code actualVehicleAttachmentY} (e.g. via {@code Attributes.SCALE}),
     * {@code actualVehicleAttachmentY - 0.60 * scale} cancels cleanly to {@code 0.0}. When an external
     * model changes standing height without updating vehicle attachment height, this restores hip contact.
     */
    public static double playerSeatYOffset(double entityScale, double actualVehicleAttachmentY,
                                           boolean ysmActive, double customYOffset) {
        if (!ysmActive) {
            return 0.0D;
        }
        double clampedScale = clampYsmScale(entityScale);
        double compensation = 0.0D;
        if (Double.isFinite(actualVehicleAttachmentY) && actualVehicleAttachmentY > 0.0D) {
            compensation = actualVehicleAttachmentY - YSM_SEAT_DROP * clampedScale;
        }
        return YsmSeatOffsetConfig.clampOffset(compensation + YsmSeatOffsetConfig.clampOffset(customYOffset));
    }

    // Winefox mini has no chair clip. With horizontal thighs the lower hip pivot
    // is 5.02952 px and the rear face is 1.06403 - 0.03619 px from that pivot.
    public static final float MINI_CONTACT_PX = 5.02952F - (1.06403F - 0.03619F);

    public static double miniRootPixels(double scale) {
        if (!(scale > 0)) return 0;
        return -origin(0, scale) * 16.0 / scale - MINI_CONTACT_PX;
    }

    public static boolean canSeat(boolean intersectsSeat, boolean mounted) {
        return !intersectsSeat && mounted;
    }
}
