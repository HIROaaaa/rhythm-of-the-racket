package io.github.hiroaaaa.ballsports.moleroulette.core;

/** Ticks measured from phase entry. The final blow uses the same clock as any other round. */
public final class MoleAnimationTimeline {
    private MoleAnimationTimeline() {}

    public static final int WINDUP = 16, IMPACT = 22, RELEASE = 28, SINK = 74, HIT_END = 90;
    public static final int GRAB = 18, TUG_ONE = 27, TUG_TWO = 45, POP = 54, HANG = 62,
            DROP = 92, FOX_SINK = 102, PULL_END = 112;
    public static final int EMERGE = 30, COUNTER = 44, LAUNCH = 50, LAND = 68, SPLAT_HOLD = 14,
            MISS_END = 110, FINALE = 115;

    public static int duration(boolean hit, AnimationVariant variant) {
        return !hit ? MISS_END : variant.isWineFoxSpecial() ? PULL_END : HIT_END;
    }

    public static float progress(double t, int from, int to) {
        return (float)Math.max(0, Math.min(1, (t-from)/(to-from)));
    }

    public static float tug(double t) {
        if (t < GRAB || t >= POP) return 0;
        double pull = Math.sin(Math.PI*(t-GRAB)/(TUG_TWO-TUG_ONE));
        return (float)(pull*pull);
    }

    public static float inversion(double t) {
        float lift = progress(t,POP,HANG);
        return (165 + 5*(float)Math.sin((t-HANG)*.32))*lift*lift*(1-progress(t,DROP,FOX_SINK));
    }

    public static String reaction(boolean hit, int originalAttacker, int maid) {
        if (hit) return maid == originalAttacker ? "hit_landed" : "hit_taken";
        return maid == originalAttacker ? "miss" : "counter";
    }
}
