package io.github.hiroaaaa.ballsports.moleroulette.core;

/** Ticks measured from phase entry. The final blow uses the same clock as any other round. */
public final class MoleAnimationTimeline {
    private MoleAnimationTimeline() {}

    public static final int WINDUP = 16, IMPACT = 22, RELEASE = 28, SINK = 74, HIT_END = 90;
    public static final int GRAB = 16, TUG_ONE = 24, TUG_TWO = 38, POP = 44, SPIN = 50,
            FLING = 78, FOX_LAND = 96, PULL_END = 126;
    public static final int EMERGE = 30, COUNTER = 44, LAUNCH = 50, LAND = 68, SPLAT_HOLD = 14,
            MISS_END = 110, FINALE = 115;

    /** Total clockwise turns during the accelerated windmill spin (1.25 turns = 450 deg). */
    public static final float SPIN_TOTAL_DEGREES = 450.0F;

    public static int duration(boolean hit, AnimationVariant variant) {
        return !hit ? MISS_END : variant.isWineFoxSpecial() ? PULL_END : HIT_END;
    }

    public static float progress(double t, int from, int to) {
        return (float)Math.max(0, Math.min(1, (t-from)/(to-from)));
    }

    /** Two crisp tug pulses centered around TUG_ONE and TUG_TWO inside [GRAB, POP). */
    public static float tug(double t) {
        if (t < GRAB || t >= POP) return 0;
        float first = pulse(t, TUG_ONE, 6.0);
        float second = pulse(t, TUG_TWO, 6.0);
        return Math.max(first, second);
    }

    private static float pulse(double t, int peak, double halfWidth) {
        double d = Math.abs(t - peak) / halfWidth;
        if (d >= 1.0) return 0.0F;
        double c = Math.cos(d * Math.PI * 0.5);
        return (float)(c * c);
    }

    /** Vertical lift (blocks) while the fox is tugged upward out of the hole before POP. */
    public static float tugLift(double t) {
        if (t < GRAB || t >= POP) return 0.0F;
        float baseline = 0.08F * progress(t, GRAB, TUG_ONE);
        if (t >= TUG_ONE + 6 && t < POP) {
            baseline = 0.08F;
        }
        return Math.min(0.24F, baseline + 0.16F * tug(t));
    }

    public static float spinProgress(double t) {
        return progress(t, SPIN, FLING);
    }

    /** Ease-In cumulative spin angle in degrees across [SPIN, FLING], holding at 450 deg after release. */
    public static float spinAngle(double t) {
        float u = spinProgress(t);
        return SPIN_TOTAL_DEGREES * u * u;
    }

    /**
     * Entity pitch around hip pivot (+X in entity-facing frame: +90 tilts head forward/outward horizontal,
     * +125 tilts head down into the shaft so only the real tail stands straight up through the hole).
     */
    public static float foxPitch(double t) {
        if (t < POP) return 125.0F;
        if (t < SPIN) {
            float u = progress(t, POP, SPIN);
            float ease = u * u * (3.0F - 2.0F * u);
            return 125.0F + (82.0F - 125.0F) * ease;
        }
        if (t < FLING) return 82.0F;
        return 82.0F + 8.0F * progress(t, FLING, FLING + 6);
    }

    public static String reaction(boolean hit, int originalAttacker, int maid) {
        if (hit) return maid == originalAttacker ? "hit_landed" : "hit_taken";
        return maid == originalAttacker ? "miss" : "counter";
    }
}
