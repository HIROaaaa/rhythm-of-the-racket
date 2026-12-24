package io.github.hiroaaaa.ballsports.core.util;

public final class SeatGeometry {
    private SeatGeometry() {}

    // YSM player-format rigs bypass TLM Bedrock/GeckoLib chair offsets and expect MC Player's 0.60 riding anchor.
    public static final double YSM_SEAT_DROP = 0.60D;

    // The rider origin sits below the hip by the scaled TLM riding distance.
    public static double origin(double cushion, double scale) {
        return origin(cushion, scale, false);
    }

    public static double origin(double cushion, double scale, boolean ysmModel) {
        double clamped = Math.min(1.0, Math.max(0.0, scale));
        return cushion - (ysmModel ? YSM_SEAT_DROP : 0.125) * clamped;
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
