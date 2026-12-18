package io.github.hiroaaaa.ballsports.core.match;

public final class NetPlane {
    private NetPlane() {}
    public enum Result { NONE, UNDER, MESH, OVER }

    public static Result sweep(boolean alongX, double floor, double halfWidth, double bottom, double top,
                               double x0, double y0, double z0, double x1, double y1, double z1) {
        double u0 = alongX ? x0 : z0;
        double u1 = alongX ? x1 : z1;
        if (u0 == u1 || u0 * u1 > 0) return Result.NONE;
        double t = u0 / (u0 - u1);
        double w = alongX ? z0 + t * (z1 - z0) : x0 + t * (x1 - x0);
        if (Math.abs(w) > halfWidth) return Result.NONE;
        double y = y0 + t * (y1 - y0);
        if (y < floor + bottom) return Result.UNDER;
        return y < floor + top ? Result.MESH : Result.OVER;
    }

}
