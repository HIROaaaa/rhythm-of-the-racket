package io.github.hiroaaaa.ballsports.sport.hockey.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java 8 geometry specification for the compact 3v3 enclosed ice hockey rink.
 * Local coordinates are centered on the ice surface (y = 0.0):
 *   u in [-halfLength, +halfLength]  (-17 .. +17 for 34m interior)
 *   w in [-halfWidth,  +halfWidth]   (-10 .. +10 for 20m interior)
 * Goals sit flush against the end boards in MVP (behindGoalRunoffDepth = 0.0) and reserve
 * {@link #behindGoalRunoffDepth} for optional behind-goal corridor expansion in Phase 2.
 */
public final class HockeyRinkSpec {
    public static final int GOAL_NONE = 0;
    public static final int GOAL_RED_END = -1;
    public static final int GOAL_BLUE_END = 1;

    public static final double DEFAULT_LENGTH = 34.0;
    public static final double DEFAULT_WIDTH = 20.0;
    public static final double DEFAULT_GOAL_WIDTH = 3.8;
    public static final double DEFAULT_GOAL_HEIGHT = 1.9;
    public static final double DEFAULT_GOAL_DEPTH = 1.4;
    public static final double DEFAULT_POST_RADIUS = 0.06;
    public static final double DEFAULT_PUCK_RADIUS = 0.17;
    public static final double DEFAULT_PUCK_HEIGHT = 0.09;
    public static final double DEFAULT_WALL_HEIGHT = 3.6;
    public static final double GOAL_NET_WALL_THICKNESS = 0.16;

    public final double originX;
    public final double originY;
    public final double originZ;
    public final boolean alongX;

    public final double length;
    public final double width;
    public final double halfLength;
    public final double halfWidth;
    public final double goalWidth;
    public final double halfGoalWidth;
    public final double goalHeight;
    public final double goalDepth;
    public final double postRadius;
    public final double puckRadius;
    public final double puckHeight;
    public final double puckCenterY;
    public final double wallHeight;
    /** Reserved for Phase 2 behind-goal skating corridor (0.0 in Phase 1 flush-board MVP). */
    public final double behindGoalRunoffDepth;

    public HockeyRinkSpec(double originX, double originY, double originZ, boolean alongX) {
        this(originX, originY, originZ, alongX,
                DEFAULT_LENGTH, DEFAULT_WIDTH,
                DEFAULT_GOAL_WIDTH, DEFAULT_GOAL_HEIGHT, DEFAULT_GOAL_DEPTH,
                DEFAULT_POST_RADIUS, DEFAULT_PUCK_RADIUS, DEFAULT_PUCK_HEIGHT,
                DEFAULT_WALL_HEIGHT, 0.0);
    }

    public HockeyRinkSpec(double originX, double originY, double originZ, boolean alongX,
                          double length, double width, double goalWidth, double goalHeight,
                          double goalDepth, double postRadius, double puckRadius, double puckHeight,
                          double wallHeight, double behindGoalRunoffDepth) {
        if (length < 16.0 || width < 10.0) {
            throw new IllegalArgumentException("Rink too small: " + length + "x" + width);
        }
        if (goalWidth <= 1.2 || goalWidth >= width - 2.0) {
            throw new IllegalArgumentException("Invalid goal width: " + goalWidth);
        }
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.alongX = alongX;
        this.length = length;
        this.width = width;
        this.halfLength = length * 0.5;
        this.halfWidth = width * 0.5;
        this.goalWidth = goalWidth;
        this.halfGoalWidth = goalWidth * 0.5;
        this.goalHeight = goalHeight;
        this.goalDepth = goalDepth;
        this.postRadius = postRadius;
        this.puckRadius = puckRadius;
        this.puckHeight = puckHeight;
        this.puckCenterY = puckHeight * 0.5;
        this.wallHeight = wallHeight;
        this.behindGoalRunoffDepth = Math.max(0.0, behindGoalRunoffDepth);
    }

    public static HockeyRinkSpec standard(double originX, double originY, double originZ, boolean alongX) {
        return new HockeyRinkSpec(originX, originY, originZ, alongX);
    }

    public double goalPlaneAbsU() {
        return halfLength - behindGoalRunoffDepth;
    }

    public double toLocalU(double worldX, double worldZ) {
        return alongX ? (worldX - originX) : (worldZ - originZ);
    }

    public double toLocalW(double worldX, double worldZ) {
        return alongX ? (worldZ - originZ) : (worldX - originX);
    }

    public double toLocalY(double worldY) {
        return worldY - originY;
    }

    public double toWorldX(double u, double w) {
        return alongX ? (originX + u) : (originX + w);
    }

    public double toWorldZ(double u, double w) {
        return alongX ? (originZ + w) : (originZ + u);
    }

    public double toWorldY(double y) {
        return originY + y;
    }

    public double vecToLocalU(double vx, double vz) {
        return alongX ? vx : vz;
    }

    public double vecToLocalW(double vx, double vz) {
        return alongX ? vz : vx;
    }

    public double vecToWorldX(double vu, double vw) {
        return alongX ? vu : vw;
    }

    public double vecToWorldZ(double vu, double vw) {
        return alongX ? vw : vu;
    }

    public boolean isInsideRinkOrGoals(double worldX, double worldY, double worldZ, double margin) {
        double u = Math.abs(toLocalU(worldX, worldZ));
        double w = Math.abs(toLocalW(worldX, worldZ));
        double y = toLocalY(worldY);
        if (y < -1.0 - margin || y > wallHeight + 2.0 + margin) {
            return false;
        }
        if (u <= halfLength + margin && w <= halfWidth + margin) {
            return true;
        }
        return u <= halfLength + goalDepth + margin && w <= halfGoalWidth + 0.5 + margin;
    }

    /** True when the puck center sits inside the clear opening between posts and under the crossbar. */
    public boolean isClearGoalMouth(double y, double w, double radiusMargin) {
        double limitW = halfGoalWidth - postRadius - radiusMargin;
        double limitY = goalHeight - postRadius - radiusMargin;
        return Math.abs(w) < limitW && y < limitY && y >= 0.0;
    }

    /** World AABB enclosing one goal cage plus thin side seam wing panels. */
    public double[] goalRenderBounds(int goalSide, double margin) {
        double s = goalSide >= 0 ? 1.0 : -1.0;
        double gU = goalPlaneAbsU();
        double u0 = s > 0 ? gU - postRadius : -(gU + goalDepth);
        double u1 = s > 0 ? (gU + goalDepth) : -(gU - postRadius);
        double wSpan = halfGoalWidth + 0.25 + margin;
        double x0 = Math.min(toWorldX(u0, -wSpan), toWorldX(u1, wSpan));
        double x1 = Math.max(toWorldX(u0, -wSpan), toWorldX(u1, wSpan));
        double z0 = Math.min(toWorldZ(u0, -wSpan), toWorldZ(u1, wSpan));
        double z1 = Math.max(toWorldZ(u0, -wSpan), toWorldZ(u1, wSpan));
        return new double[]{x0 - margin, originY, z0 - margin, x1 + margin, originY + goalHeight + 0.65 + margin, z1 + margin};
    }

    /**
     * Clips all solid player-facing goal boxes (side nets, back net, roof net, posts, crossbar,
     * and the flush wing-seam panels sealing 1.9..2.0m inside the 4-block opening) into [0..1]^3
     * local coordinates of block (bx, by, bz).
     */
    public List<double[]> clipGoalSolidBoxesToBlock(int goalSide, int bx, int by, int bz) {
        List<double[]> out = new ArrayList<double[]>(4);
        double s = goalSide >= 0 ? 1.0 : -1.0;
        double gU = goalPlaneAbsU();
        double t = GOAL_NET_WALL_THICKNESS;
        double uFront = s > 0 ? gU : -(gU + goalDepth);
        double uBack = s > 0 ? (gU + goalDepth) : -gU;
        double uMouth0 = s > 0 ? gU : -(gU + 0.16);
        double uMouth1 = s > 0 ? (gU + 0.16) : -gU;

        // Left & right side net walls
        addClippedLocal(out, uFront, 0.0, -halfGoalWidth - t, uBack, goalHeight, -halfGoalWidth, bx, by, bz);
        addClippedLocal(out, uFront, 0.0, halfGoalWidth, uBack, goalHeight, halfGoalWidth + t, bx, by, bz);
        // Back net wall
        double back0 = s > 0 ? (gU + goalDepth - t) : -(gU + goalDepth);
        double back1 = s > 0 ? (gU + goalDepth) : -(gU + goalDepth - t);
        addClippedLocal(out, back0, 0.0, -halfGoalWidth - t, back1, goalHeight, halfGoalWidth + t, bx, by, bz);
        // Top net roof
        addClippedLocal(out, uFront, goalHeight - t, -halfGoalWidth - t, uBack, goalHeight + 0.08, halfGoalWidth + t, bx, by, bz);
        // Posts & crossbar
        double p0 = s > 0 ? gU - postRadius : -gU - postRadius;
        double p1 = s > 0 ? gU + postRadius : -gU + postRadius;
        addClippedLocal(out, p0, 0.0, -halfGoalWidth - postRadius, p1, goalHeight + postRadius, -halfGoalWidth + postRadius, bx, by, bz);
        addClippedLocal(out, p0, 0.0, halfGoalWidth - postRadius, p1, goalHeight + postRadius, halfGoalWidth + postRadius, bx, by, bz);
        addClippedLocal(out, p0, goalHeight - postRadius, -halfGoalWidth - postRadius, p1, goalHeight + postRadius, halfGoalWidth + postRadius, bx, by, bz);
        // Flush wing-seam filler closing |w| in [halfGoalWidth, 2.0] and top seam y in [goalHeight, 2.0]
        double seamMinU = s > 0 ? gU : -(gU + 1.0);
        double seamMaxU = s > 0 ? (gU + 1.0) : -gU;
        addClippedLocal(out, seamMinU, 0.0, -2.05, seamMaxU, 2.05, -halfGoalWidth, bx, by, bz);
        addClippedLocal(out, seamMinU, 0.0, halfGoalWidth, seamMaxU, 2.05, 2.05, bx, by, bz);
        addClippedLocal(out, seamMinU, goalHeight, -2.05, seamMaxU, 2.05, 2.05, bx, by, bz);
        // Slight guard on mouth face edges for players so body never wedges into seam
        addClippedLocal(out, uMouth0, 0.0, -2.05, uMouth1, 2.05, -halfGoalWidth, bx, by, bz);
        addClippedLocal(out, uMouth0, 0.0, halfGoalWidth, uMouth1, 2.05, 2.05, bx, by, bz);
        return out;
    }

    private void addClippedLocal(List<double[]> out, double u0, double y0, double w0,
                                 double u1, double y1, double w1,
                                 int bx, int by, int bz) {
        double wx0 = Math.min(toWorldX(u0, w0), toWorldX(u1, w1));
        double wx1 = Math.max(toWorldX(u0, w0), toWorldX(u1, w1));
        double wz0 = Math.min(toWorldZ(u0, w0), toWorldZ(u1, w1));
        double wz1 = Math.max(toWorldZ(u0, w0), toWorldZ(u1, w1));
        double wy0 = originY + y0;
        double wy1 = originY + y1;
        double cx0 = Math.max(wx0, bx) - bx;
        double cy0 = Math.max(wy0, by) - by;
        double cz0 = Math.max(wz0, bz) - bz;
        double cx1 = Math.min(wx1, bx + 1.0) - bx;
        double cy1 = Math.min(wy1, by + 1.0) - by;
        double cz1 = Math.min(wz1, bz + 1.0) - bz;
        if (cx1 - cx0 > 1.0e-4 && cy1 - cy0 > 1.0e-4 && cz1 - cz0 > 1.0e-4) {
            out.add(new double[]{cx0, cy0, cz0, cx1, cy1, cz1});
        }
    }
}
