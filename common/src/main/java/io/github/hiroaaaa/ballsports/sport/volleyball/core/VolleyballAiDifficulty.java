package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;

public final class VolleyballAiDifficulty {
    private static final VolleyballAiDifficulty[] LEVELS = profiles();

    private static VolleyballAiDifficulty[] profiles() {
        MaidPingPongDifficulty[] levels = MaidPingPongDifficulty.values();
        VolleyballAiDifficulty[] profiles = new VolleyballAiDifficulty[levels.length];
        for (MaidPingPongDifficulty d : levels) profiles[d.id] = new VolleyballAiDifficulty(d);
        return profiles;
    }

    public static VolleyballAiDifficulty of(MaidPingPongDifficulty difficulty) { return LEVELS[difficulty.id]; }

    private final int level;
    public final int reaction;
    public final double error, spike, combination, speed;

    /** Compare distance to the nearest defender at each wing and down the seam. */
    public double lane(double first, double second, double edge, double roll) {
        if (Double.isNaN(first)) first = second;
        double read = .21*level;
        double wing = edge*(.57+.09*level);
        if (roll >= read || Double.isNaN(first)) {
            double r = Double.isNaN(first) ? roll : (roll-read)/(1-read);
            return wing*(2*r-1);
        }
        if (Double.isNaN(second)) second = first;
        double left = Math.min(Math.abs(first+wing), Math.abs(second+wing));
        double right = Math.min(Math.abs(first-wing), Math.abs(second-wing));
        double center = Math.min(Math.abs(first), Math.abs(second));
        if (center > Math.max(left,right)+.1) return 0;
        if (Math.abs(left-right) < .1) return roll < read*.5 ? -wing : wing;
        return left > right ? -wing : wing;
    }

    // Decide once per incoming shot, so repeated ticks do not amplify the spike probability.
    public boolean attacks(int ballId, int hitTick, int actorId) {
        long seed = 31L*(31L*ballId+hitTick)+actorId;
        return new java.util.Random(seed * 0x9E3779B9L).nextDouble() < spike;
    }

    public int tier(long seed, double above, double net) {
        java.util.Random rng = new java.util.Random(seed * 0xD1342543DE82EF95L);
        int roll = rng.nextInt(100);
        int tier;
        if (level==0) tier = roll<96 ? 2+rng.nextInt(3) : 5;
        else if (level==1) tier = roll<10 ? 2 : roll<94 ? 3+rng.nextInt(4) : 7;
        else if (level==2) tier = roll<23 ? 2+rng.nextInt(3) : roll<85 ? 5+rng.nextInt(3) : 7+rng.nextInt(2);
        else if (roll<(level==3 ? 22 : 16)) tier = 2+rng.nextInt(3);
        else if (roll<(level==3 ? 77 : 68)) tier = 5+rng.nextInt(3);
        else tier = 8+rng.nextInt(2);
        return Math.min(tier,above<.65 || net>3 ? 5 : above<1.15 || net>2 ? 7 : 9);
    }

    // Integrate the same piecewise linear path as the server, including partial ticks at net and floor.
    public static VolleyballMatchLogic.Flight aim(int tier, double height, double top, double net,
                                                 double target, double limit) {
        if (net<=0 || !VolleyballMatchLogic.maidSpike(true,height-top)) return null;
        double speed = .305+.215*tier;
        double error = Double.MAX_VALUE;
        VolleyballMatchLogic.Flight best = null;
        for (int degrees=2; degrees<=48; degrees++) {
            double angle = Math.toRadians(degrees);
            double vx = speed*Math.cos(angle), vy = -speed*Math.sin(angle);
            double x = 0, y = height;
            while (y>.13 && x<limit) {
                if (x<net && x+vx>=net && y+vy*(net-x)/vx<top+.24) break;
                if (y+vy<=.13) {
                    double range = x+vx*(.13-y)/vy;
                    if (range>net && range<limit && Math.abs(range-target)<error) {
                        error = Math.abs(range-target);
                        best = new VolleyballMatchLogic.Flight(speed*Math.cos(angle),-speed*Math.sin(angle));
                    }
                    break;
                }
                x += vx;
                y += vy;
                vx *= VolleyballMatchLogic.DRAG;
                vy = vy*VolleyballMatchLogic.DRAG-VolleyballMatchLogic.GRAVITY;
            }
        }
        return best;
    }

    public VolleyballAiDifficulty(MaidPingPongDifficulty difficulty) {
        level = difficulty.id;
        reaction = 10 - level * 2;
        error = 1.5 - level * .36;
        spike = .04 + .23 * level;
        combination = .08 + .22 * level;
        speed = .17 + .042 * level;
    }
}
