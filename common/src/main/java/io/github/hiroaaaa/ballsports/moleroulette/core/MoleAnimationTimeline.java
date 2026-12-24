package io.github.hiroaaaa.ballsports.moleroulette.core;

/** Ticks measured from phase entry. The final blow uses the same clock as any other round. */
public final class MoleAnimationTimeline {
    private MoleAnimationTimeline() {}

    public static final int WINDUP = 16, IMPACT = 22, RELEASE = 28, SINK = 124, HIT_END = 140;
    public static final int HIT_HOLD = WINDUP - 1, HIT_SNAP = IMPACT - 3, RELEASE_HEAVY = RELEASE + 2;
    public static final int HIT_CELEBRATE_START = RELEASE + 6, HIT_CELEBRATE_END = HIT_END - 8;
    public static final int GRAB = 16, TUG_ONE = 30, TUG_TWO = 62, POP = 78, SPIN = 94,
            FLING = 190, FOX_LAND = 208, PULL_END = 328;
    public static final int EMERGE = 30, COUNTER = 44, LAUNCH = 50, LAND = 68, SPLAT_HOLD = 14,
            FOX_SPLAT_HOLD = 20, MISS_END = 140, FINALE = 126;
    public static final int KICK_CROUCH_END = 37, KICK_SNAP = 37, KICK_CONTACT = 47,
            KICK_LAUNCH = 55, KICK_LAND = 73, KICK_END = 140;
    public static final int BONK_HOLD = COUNTER - 6, BONK_SNAP = COUNTER - 3, BONK_STAGGER_END = COUNTER + 3;
    public static final int WHIP_EMERGE = IMPACT, WHIP_PLANT = WHIP_EMERGE + 12,
            WHIP_PROUD = WHIP_PLANT + 3, WHIP_COIL = WHIP_PLANT + 50, WHIP_WINDUP = WHIP_COIL + 6,
            WHIP_HOLD = WHIP_WINDUP + 13, WHIP_SNAP = WHIP_HOLD, WHIP_CONTACT = WHIP_SNAP + 9,
            WHIP_LAUNCH = WHIP_CONTACT + 8, WHIP_LAND = WHIP_LAUNCH + 18,
            WHIP_ARC_END = WHIP_LAUNCH + 2, WHIP_END = WHIP_LAND + 42;
    public static final int SLAM_RISE_END = 16, SLAM_APEX_END = 18, SLAM_RELEASE = 27,
            SLAM_RELEASE_HEAVY = 28, SLAM_ARC_END = 29;

    public static float pride(double t) {
        return progress(t, WHIP_PLANT, WHIP_PROUD) * (1 - progress(t, WHIP_COIL, WHIP_WINDUP));
    }

    public static int counterBeat(AnimationVariant variant) {
        if (variant == AnimationVariant.WINE_FOX_TAIL_WHIP) return WHIP_CONTACT;
        if (variant == AnimationVariant.DODGE_TAUNT) return KICK_CONTACT;
        return COUNTER;
    }

    public static int launchTick(AnimationVariant variant) {
        if (variant == AnimationVariant.WINE_FOX_TAIL_WHIP) return WHIP_LAUNCH;
        if (variant == AnimationVariant.DODGE_TAUNT) return KICK_LAUNCH;
        return LAUNCH;
    }

    public static int landTick(AnimationVariant variant) {
        if (variant == AnimationVariant.WINE_FOX_TAIL_WHIP) return WHIP_LAND;
        if (variant == AnimationVariant.DODGE_TAUNT) return KICK_LAND;
        return LAND;
    }

    /** Total clockwise turns during the accelerated windmill spin (6.25 turns = 2250 deg, congruent to 90 deg mod 360). */
    public static final float SPIN_TOTAL_DEGREES = 2250.0F;
    private static final float SPIN_LINEAR_WEIGHT = 0.08F;
    private static final float SPIN_POWER_WEIGHT = 0.92F;
    private static final double SPIN_POWER_EXP = 2.15;

    /** Hold end tick for hammer impact (heavy mallet freezes 2 ticks longer). */
    public static int hitstopEnd(boolean heavy) {
        return heavy ? RELEASE_HEAVY : RELEASE;
    }

    /** First tick where the attacker transitions from follow-through into the held-mallet hit celebration. */
    public static int hitCelebrateStart(boolean heavy) {
        return hitstopEnd(heavy) + 6;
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

    /** Subtle translucent trailing wind-ribbon opacity behind the real fox tail (peaks <= 0.45). */
    public static float tailWhipArcAlpha(double t) {
        int start = WHIP_SNAP + 1;
        if (t < start || t > WHIP_ARC_END) return 0.0F;
        if (t <= WHIP_CONTACT) {
            return 0.44F * progress(t, start, WHIP_CONTACT);
        }
        float u = progress(t, WHIP_CONTACT, WHIP_ARC_END);
        return 0.44F * (1.0F - u) * (1.0F - u);
    }

    /**
     * Per-segment delayed whip yaw angle (radians) for the real multi-segment tail chain:
     * 1) [WHIP_WINDUP..WHIP_HOLD] (13t): fully extended horizontal showcase coiled to the clear side with slow sway.
     * 2) [WHIP_SNAP..WHIP_CONTACT] (9t): readable slow-in-fast-out >160 deg sweep with whip-lag cascade.
     * 3) [WHIP_CONTACT..WHIP_LAUNCH] (8t): frozen pressed against attacker torso with high-frequency micro-tremor.
     */
    public static float tailWhipSegmentAngle(int depth, double t) {
        // Absolute yaw relative to hips. Each child receives only the difference to its parent.
        float lift = progress(t, WHIP_COIL, WHIP_WINDUP);
        float coil = -1.83F - .045F * depth;
        float contact = (float)Math.toRadians(63) + .004F * depth;
        if (t < WHIP_SNAP) {
            float sway = .085F * (float)Math.sin((t - WHIP_SNAP) * .52 - depth * .35);
            return .22F * pride(t) * (float)Math.sin((t-WHIP_PLANT)*.48-depth*.25)
                    + (coil + sway * (1 - progress(t, WHIP_HOLD - 3, WHIP_HOLD))) * lift;
        }
        if (t < WHIP_CONTACT) {
            float u = progress(t, WHIP_SNAP, WHIP_CONTACT);
            u = Math.max(0, u - depth * .035F * 4 * u * (1 - u));
            return coil + (contact - coil) * u * u * (3 - 2 * u);
        }
        float relax = 1 - progress(t, WHIP_LAUNCH, WHIP_LAUNCH + 16);
        return (contact + .023F * (float)Math.sin((t - WHIP_CONTACT) * 5.2 - depth * .12)) * relax;
    }

    public static float tailWhipLocalYaw(int depth, double t) {
        return tailWhipSegmentAngle(depth, t) - (depth == 0 ? 0 : tailWhipSegmentAngle(depth - 1, t));
    }

    public static float tailWhipSweepProgress(double t) {
        float u = progress(t, WHIP_SNAP, WHIP_CONTACT);
        return u * u * (3 - 2 * u);
    }

    public static float whipBodyYaw(double t) {
        return (-75 + 192 * tailWhipSweepProgress(t)) * progress(t, WHIP_COIL, WHIP_WINDUP)
                * (1 - progress(t, WHIP_LAUNCH, WHIP_LAND));
    }

    /** Vertical slash arc progress in [0, 1] across [SLAM_APEX_END..IMPACT] for WINE_FOX_TAIL_SLAM. */
    public static float tailSlamSweepProgress(double t) {
        if (t <= SLAM_APEX_END) return 0.0F;
        if (t >= IMPACT) return 1.0F;
        float u = progress(t, SLAM_APEX_END, IMPACT);
        return u * u * (2.6F - 1.6F * u);
    }

    /** Translucent golden-orange vertical motion ribbon alpha for WINE_FOX_TAIL_SLAM. */
    public static float tailSlamArcAlpha(double t) {
        if (t < SLAM_APEX_END || t > SLAM_ARC_END) return 0.0F;
        if (t <= IMPACT) {
            return 0.62F * progress(t, SLAM_APEX_END, IMPACT);
        }
        float u = progress(t, IMPACT, SLAM_ARC_END);
        return 0.62F * (1.0F - u) * (1.0F - u);
    }

    /**
     * Per-segment pitch angle (radians) for the real multi-segment tail chain during WINE_FOX_TAIL_SLAM:
     * 1) [0..16t]: coils high overhead (>100 deg backward hammer arc).
     * 2) [16..18t]: taut apex hang-time freeze.
     * 3) [18..22t]: explosive >160 deg vertical overhead chop down onto the target hole.
     * 4) [22..28t]: compressed impact tremor.
     * 5) [28..44t]: springy rebound back to rest.
     */
    public static float tailSlamSegmentPitch(int depth, double t) {
        float coil = -1.65F - 0.10F * depth;
        float smash = 1.25F + 0.06F * depth;
        if (t < SLAM_RISE_END) {
            float u = progress(t, 0, SLAM_RISE_END);
            float ease = u * u * (3.0F - 2.0F * u);
            float lag = Math.max(0.0F, ease - depth * 0.03F * (1.0F - ease));
            return coil * lag;
        }
        if (t < SLAM_APEX_END) {
            float tremble = 0.035F * (float) Math.sin((t - SLAM_RISE_END) * 4.2 - depth * 0.25);
            return coil + tremble;
        }
        if (t < IMPACT) {
            float u = tailSlamSweepProgress(t);
            float delayed = Math.max(0.0F, u - depth * 0.025F * 4.0F * u * (1.0F - u));
            return coil + (smash - coil) * delayed;
        }
        if (t < SLAM_RELEASE_HEAVY) {
            float vib = 0.03F * (float) Math.sin((t - IMPACT) * 6.5 - depth * 0.18);
            return smash + vib;
        }
        float relax = 1.0F - progress(t, SLAM_RELEASE_HEAVY, SLAM_RELEASE_HEAVY + 16);
        float bounce = (float) Math.sin(Math.PI * Math.min(1.0F, progress(t, SLAM_RELEASE_HEAVY, SLAM_RELEASE_HEAVY + 8))) * 0.22F;
        return (smash - bounce) * relax;
    }

    public static float tailSlamLocalPitch(int depth, double t) {
        return tailSlamSegmentPitch(depth, t) - (depth == 0 ? 0.0F : tailSlamSegmentPitch(depth - 1, t));
    }

    /** End tick of slam impact hitstop hold. */
    public static int slamHitstopEnd(boolean heavy) {
        return heavy ? SLAM_RELEASE_HEAVY : SLAM_RELEASE;
    }

    public static int duration(boolean hit, AnimationVariant variant) {
        if (hit) return variant.isTailPull() ? PULL_END : HIT_END;
        if (variant == AnimationVariant.WINE_FOX_TAIL_WHIP) return WHIP_END;
        if (variant == AnimationVariant.DODGE_TAUNT) return KICK_END;
        return MISS_END;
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
        return .025F * progress(t, GRAB, TUG_ONE) + .055F * tug(t);
    }

    public static float spinProgress(double t) {
        return progress(t, SPIN, FLING);
    }

    /** Strongly accelerating progress curve in [0, 1] for the 6.25-turn tail-pull windmill spin. */
    public static float spinCurve(float u) {
        float c = Math.max(0.0F, Math.min(1.0F, u));
        return SPIN_LINEAR_WEIGHT * c + SPIN_POWER_WEIGHT * (float)Math.pow(c, SPIN_POWER_EXP);
    }

    /** Derivative d(spinCurve)/du at normalized spin progress u in [0, 1]. */
    public static float spinCurveSlope(float u) {
        float c = Math.max(0.0F, Math.min(1.0F, u));
        return SPIN_LINEAR_WEIGHT + (float)(SPIN_POWER_WEIGHT * SPIN_POWER_EXP * Math.pow(c, SPIN_POWER_EXP - 1.0));
    }

    /** Inverse of {@link #spinCurve(float)} in [0, 1] via monotone bisection. */
    public static float spinCurveInverse(float fraction) {
        if (fraction <= 0.0F) return 0.0F;
        if (fraction >= 1.0F) return 1.0F;
        float lo = 0.0F, hi = 1.0F;
        for (int i = 0; i < 20; i++) {
            float mid = (lo + hi) * 0.5F;
            if (spinCurve(mid) < fraction) lo = mid;
            else hi = mid;
        }
        return (lo + hi) * 0.5F;
    }

    /** Instantaneous windmill spin speed in revolutions per second at tick t in [SPIN, FLING]. */
    public static float spinAngularSpeedTurnsPerSec(double t) {
        float u = spinProgress(t);
        float turns = SPIN_TOTAL_DEGREES / 360.0F;
        float seconds = (FLING - SPIN) / 20.0F;
        return (turns / seconds) * spinCurveSlope(u);
    }

    /** Monotonically accelerating limb-flail phase (radians) synchronized with the windmill spin. */
    public static float spinStrugglePhase(double t) {
        if (t <= SPIN) return 0.0F;
        float clamped = (float)Math.min(t, FLING);
        float u = spinProgress(clamped);
        return 0.35F * (clamped - SPIN) + (float)(14.0 * Math.PI) * spinCurve(u);
    }

    /** Accelerated cumulative spin angle in degrees across [SPIN, FLING], holding at 2250 deg after release. */
    public static float spinAngle(double t) {
        return SPIN_TOTAL_DEGREES * spinCurve(spinProgress(t));
    }

    /**
     * Entity pitch around hip pivot (+X in entity-facing frame: +90 tilts head forward/outward horizontal,
     * +116 tilts head down into the shaft so only the real tail stands straight up through the hole).
     */
    public static float foxPitch(double t) {
        if (t < POP) return 116.0F;
        if (t < SPIN) {
            float u = progress(t, POP, SPIN);
            float ease = u * u * (3.0F - 2.0F * u);
            return 116.0F + (82.0F - 116.0F) * ease;
        }
        if (t < FLING) return 82.0F;
        return 82.0F + 8.0F * progress(t, FLING, FLING + 6);
    }

    public static String reaction(boolean hit, int originalAttacker, int maid) {
        if (hit) return maid == originalAttacker ? "hit_landed" : "hit_taken";
        return maid == originalAttacker ? "miss" : "counter";
    }
}
