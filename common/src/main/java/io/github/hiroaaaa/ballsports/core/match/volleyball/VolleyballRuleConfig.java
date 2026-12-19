package io.github.hiroaaaa.ballsports.core.match.volleyball;

import io.github.hiroaaaa.ballsports.core.match.NetPlane;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;

public final class VolleyballRuleConfig {
    public static final VolleyballRuleConfig INDOOR = new VolleyballRuleConfig(
            VolleyballCourtVariant.INDOOR, 18, 9, 3, 1.4, 2.4, 25, 3, "volleyball", "birch_planks", 0);
    public static final VolleyballRuleConfig BEACH = new VolleyballRuleConfig(
            VolleyballCourtVariant.BEACH, 16, 8, 0, 1.43, 2.43, 21, 2, "beach_volleyball", "sand", 0.001);
    public final VolleyballCourtVariant variant;
    public final int length, width, attackLine, points, maxTeamSize, decidingPoints = 15;
    public final double bottom, top, windAccel;
    public final String skin, floor;

    private VolleyballRuleConfig(VolleyballCourtVariant variant, int length, int width, int attackLine,
            double bottom, double top, int points, int maxTeamSize, String skin, String floor, double wind) {
        this.variant = variant;
        this.length = length;
        this.width = width;
        this.attackLine = attackLine;
        this.bottom = bottom;
        this.top = top;
        this.points = points;
        this.maxTeamSize = maxTeamSize;
        this.skin = skin;
        this.floor = floor;
        this.windAccel = wind;
    }

    public Result sweep(boolean x, double floorY, double x0, double y0, double z0, double x1, double y1, double z1) {
        return NetPlane.sweep(x, floorY, width * .5, bottom, top, x0, y0, z0, x1, y1, z1);
    }

    public boolean inside(double u, double w) {
        return Math.abs(u) <= length * .5 && Math.abs(w) <= width * .5;
    }

    public int nextTarget(int current) {
        return current == 11 ? decidingPoints : current == decidingPoints ? points : 11;
    }

    public int normalizeTarget(int current) {
        return current == 11 || current == decidingPoints ? current : points;
    }

    public int target(int points, int bestOf, int a, int b) {
        return a == bestOf / 2 && b == bestOf / 2 ? decidingPoints : normalizeTarget(points);
    }
}
