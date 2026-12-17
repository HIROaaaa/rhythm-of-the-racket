package io.github.hiroaaaa.ballsports.sport.badminton.physics;

import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCourtBlock;

public final class BadmintonNetCrossing {
    private BadmintonNetCrossing() {}

    public enum Result { NONE, UNDER, MESH, OVER }

    // Horizontal coordinates are relative to the court center. Y stays in world space.
    public static Result sweep(boolean alongX, double floor, double x0, double y0, double z0,
                               double x1, double y1, double z1) {
        double u0 = alongX ? x0 : z0;
        double u1 = alongX ? x1 : z1;
        if (u0 == u1 || u0 * u1 > 0) return Result.NONE;
        double t = u0 / (u0 - u1);
        double w = alongX ? z0 + t * (z1 - z0) : x0 + t * (x1 - x0);
        if (Math.abs(w) > BadmintonCourtBlock.WIDTH * 0.5) return Result.NONE;
        double y = y0 + t * (y1 - y0);
        if (y < floor + BadmintonCourtBlock.NET_BOTTOM) return Result.UNDER;
        return y < floor + BadmintonCourtBlock.NET_HEIGHT ? Result.MESH : Result.OVER;
    }

    public static int winner(int hitter, boolean under, boolean crossed, boolean legalLanding) {
        return !under && crossed && legalLanding ? hitter : -hitter;
    }
}
