package io.github.hiroaaaa.ballsports.core.match.volleyball;

import io.github.hiroaaaa.ballsports.core.match.NetPlane;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;

public final class VolleyballRuleConfig {
    public static final VolleyballRuleConfig INDOOR = new VolleyballRuleConfig(
            VolleyballCourtVariant.INDOOR, 18, 9, 3, 1.4, 2.4, 25, 3, "volleyball", "birch_planks", 0);
    public static final VolleyballRuleConfig BEACH = new VolleyballRuleConfig(
            VolleyballCourtVariant.BEACH, 16, 8, 0, 1.4, 2.4, 21, 2, "beach_volleyball", "sand", 0.001);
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

    public int halfDeckLength() { return length / 2 + 4; }
    public int halfDeckWidth() { return width / 2 + 3; }

    // Local texture axes: the model is rotated clockwise for courts running east-west.
    public int panel(int u, int w) {
        int d = Math.abs(u), side = width / 2;
        if (u == 0 && w == 0) return 6;
        if (Math.abs(w) > side) return 7;
        if (d > length / 2) {
            if (d == length / 2 + 1 && Math.abs(w) == side)
                return (u < 0 ? 12 : 14) + (w > 0 ? 1 : 0);
            return 7;
        }
        if (d == length/2) return (u < 0 ? 8 : 11) + (w == side ? (u < 0 ? 1 : 5) : w == -side ? (u < 0 ? 2 : 6) : 0);
        int line = u == 0 || attackLine > 0 && d == attackLine || d == length / 2 ? 1 : 0;
        return line + (w == -side ? 4 : w == side ? 2 : 0);
    }

    public int approachDistance() {
        return attackLine == 0 ? 3 : attackLine;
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
