package io.github.hiroaaaa.ballsports.moleroulette.core;

/** Ticks measured from phase entry. The final blow uses the same clock as any other round. */
public final class MoleAnimationTimeline {
    private MoleAnimationTimeline() {}

    public static final int WINDUP = 16, IMPACT = 22, RELEASE = 28, SINK = 74, HIT_END = 90;
    public static final int HIT_HOLD = WINDUP - 1, HIT_SNAP = IMPACT - 3, RELEASE_HEAVY = RELEASE + 2;
    public static final int GRAB = 16, TUG_ONE = 24, TUG_TWO = 38, POP = 44, SPIN = 50,
            FLING = 78, FOX_LAND = 96, PULL_END = 126;
    public static final int EMERGE = 30, COUNTER = 44, LAUNCH = 50, LAND = 68, SPLAT_HOLD = 14,
            MISS_END = 110, FINALE = 115;
    public static final int KICK_CROUCH_END = EMERGE + 3, KICK_SNAP = COUNTER - 3;
    public static final int BONK_HOLD = COUNTER - 6, BONK_SNAP = COUNTER - 3, BONK_STAGGER_END = COUNTER + 3;
    public static final int WHIP_WINDUP = EMERGE, WHIP_HOLD = COUNTER - 7, WHIP_SNAP = COUNTER - 4,
            WHIP_ARC_END = COUNTER + 12;

    /** Total clockwise turns during the accelerated windmill spin (1.25 turns = 450 deg). */
    public static final float SPIN_TOTAL_DEGREES = 450.0F;

    /** Hold end tick for hammer impact (heavy mallet freezes 2 ticks longer). */
    public static int hitstopEnd(boolean heavy) {
        return heavy ? RELEASE_HEAVY : RELEASE;
    }

    /** Crisp high-frequency hitstop micro-vibration bounded within +/-0.055 blocks. */
    public static float[] hitstopJitter(double t, int start, int holdTicks, boolean heavy) {
        if (holdTicks <= 0 || t < start || t >= start + holdTicks) {
            return new float[]{0.0F, 0.0F, 0.0F};
        }
        float u = (float)((t - start) / holdTicks);
        float decay = 1.0F - u * 0.55F;
        float amp = (heavy ? 0.052F : 0.040F) * decay;
        float jx = (float)Math.sin(t * 7.8) * amp;
        float jy = (float)Math.cos(t * 9.4) * amp * 0.72F;
        float jz = (float)Math.sin(t * 6.9 + 1.1) * amp;
        return new float[]{jx, jy, jz};
    }

    /** Short directional camera punch pulse in [0, 1] lasting 4..6 ticks with sharp exponential decay. */
    public static float cameraPunch(double t, int beat, boolean heavy) {
        int span = heavy ? 6 : 4;
        if (t < beat || t >= beat + span) return 0.0F;
        float u = (float)((t - beat) / span);
        return (float)(Math.sin(Math.min(1.0, u * 3.5) * Math.PI * 0.5) * Math.exp(-3.2 * u));
    }

    /** Translucent 3D slash arc opacity for WINE_FOX_TAIL_WHIP during [COUNTER - 2, WHIP_ARC_END]. */
    public static float tailWhipArcAlpha(double t) {
        int start = COUNTER - 2;
        if (t < start || t > WHIP_ARC_END) return 0.0F;
        if (t <= COUNTER) {
            return progress(t, start, COUNTER);
        }
        float u = progress(t, COUNTER, WHIP_ARC_END);
        return (1.0F - u) * (1.0F - u);
    }

    /**
     * Per-segment delayed whip yaw angle (radians) for the real multi-segment tail chain.
     * Negative values coil back opposite the strike; positive values crack across >160 deg.
     */
    public static float tailWhipSegmentAngle(int depth, double t) {
        double lag = depth * 1.4;
        double td = t - lag;
        if (td < WHIP_WINDUP) return 0.0F;
        float coil = depth == 0 ? -1.18F : -0.34F;
        float crack = depth == 0 ? 1.82F : 0.42F;
        if (td < WHIP_HOLD) {
            float u = progress(td, WHIP_WINDUP, WHIP_HOLD);
            float ease = u * u * (3.0F - 2.0F * u);
            return coil * ease;
        }
        if (td < WHIP_SNAP) {
            return coil;
        }
        if (td < COUNTER) {
            float u = progress(td, WHIP_SNAP, COUNTER);
            float snap = 1.0F - (float)Math.pow(1.0F - u, 3.0);
            return coil + (crack - coil) * snap;
        }
        if (td < COUNTER + 4) {
            float u = progress(td, COUNTER, COUNTER + 4);
            float overshoot = depth == 0 ? 0.28F : 0.09F;
            return crack + overshoot * (float)Math.sin(Math.PI * u);
        }
        float relax = 1.0F - progress(td, COUNTER + 4, LAUNCH + 12);
        return crack * relax * relax;
    }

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
