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
    public static final int KICK_CROUCH_END = 37, KICK_SNAP = 37, KICK_CONTACT = 47,
            KICK_LAUNCH = 55, KICK_LAND = 73, KICK_END = 115;
    public static final int BONK_HOLD = COUNTER - 6, BONK_SNAP = COUNTER - 3, BONK_STAGGER_END = COUNTER + 3;
    public static final int WHIP_EMERGE = 28, WHIP_WINDUP = 34, WHIP_HOLD = 47, WHIP_SNAP = 47,
            WHIP_CONTACT = 56, WHIP_LAUNCH = 64, WHIP_LAND = 82, WHIP_ARC_END = 66, WHIP_END = 124;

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
        double lag = depth * 1.1;
        double td = t - lag;
        if (t < WHIP_EMERGE) return 0.0F;
        if (td < WHIP_WINDUP) {
            float u = progress(t, WHIP_EMERGE, WHIP_WINDUP);
            float ease = u * u * (3.0F - 2.0F * u);
            float coil = depth == 0 ? -1.16F : -0.16F;
            return coil * ease;
        }
        float coil = depth == 0 ? -1.16F : -0.16F;
        float crack = depth == 0 ? 1.72F : 0.14F;
        if (td < WHIP_HOLD) {
            float sway = (float)Math.sin((td - WHIP_WINDUP) * 0.52 - depth * 0.35) * (depth == 0 ? 0.10F : 0.06F);
            return coil + sway;
        }
        if (td < WHIP_CONTACT) {
            float u = progress(td, WHIP_SNAP, WHIP_CONTACT);
            // Smooth slow-in / explosive mid / clean contact so viewers track every frame of the sweep.
            float curve = u < 0.45F
                    ? 2.2F * u * u
                    : 1.0F - (float)Math.pow(1.0F - u, 2.2) * 1.45F;
            curve = Math.max(0.0F, Math.min(1.0F, curve));
            return coil + (crack - coil) * curve;
        }
        if (t < WHIP_LAUNCH) {
            // Hitstop freeze pressed right against attacker side with subtle taut vibration.
            float tremble = (float)Math.sin(t * 6.8 - depth * 0.4) * (depth == 0 ? 0.045F : 0.032F);
            return crack + tremble;
        }
        float relax = 1.0F - progress(t, WHIP_LAUNCH, WHIP_LAUNCH + 16);
        return crack * relax * relax;
    }

    /** Normalized [0..1] sweep angle progress of the real fox tail for aligning the trailing VFX behind the tail. */
    public static float tailWhipSweepProgress(double t) {
        if (t <= WHIP_SNAP) return 0.0F;
        if (t >= WHIP_CONTACT) return 1.0F;
        float u = progress(t, WHIP_SNAP, WHIP_CONTACT);
        float curve = u < 0.45F
                ? 2.2F * u * u
                : 1.0F - (float)Math.pow(1.0F - u, 2.2) * 1.45F;
        return Math.max(0.0F, Math.min(1.0F, curve));
    }

    public static int duration(boolean hit, AnimationVariant variant) {
        if (hit) return variant.isWineFoxSpecial() ? PULL_END : HIT_END;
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
