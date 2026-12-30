package io.github.hiroaaaa.ballsports.sport.badminton.physics;

import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCourtBlock;

public final class BadmintonNetCrossing {
    private BadmintonNetCrossing() {}

    public enum Result { NONE, UNDER, MESH, OVER }

    // Horizontal coordinates are relative to the court center. Y stays in world space.
    public static Result sweep(boolean alongX, double floor, double x0, double y0, double z0,
                               double x1, double y1, double z1) {
        return Result.valueOf(io.github.hiroaaaa.ballsports.core.match.NetPlane.sweep(alongX, floor, BadmintonCourtBlock.WIDTH * 0.5, BadmintonCourtBlock.NET_BOTTOM,
                BadmintonCourtBlock.NET_HEIGHT, x0, y0, z0, x1, y1, z1).name());
    }

    public static int winner(int hitter, boolean under, boolean crossed, boolean legalLanding) {
        return !under && crossed && legalLanding ? hitter : -hitter;
    }
}
