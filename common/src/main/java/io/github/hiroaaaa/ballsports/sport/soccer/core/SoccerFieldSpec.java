package io.github.hiroaaaa.ballsports.sport.soccer.core;

/**
 * Fully configurable soccer pitch and goal geometry specification (pure Java 8, zero MC imports).
 * Coordinates use a local frame centered on the turf surface:
 *   u = longitudinal axis from RED goal (-halfLength) to BLUE goal (+halfLength)
 *   y = height above turf top surface (0.0 at turf surface)
 *   w = lateral axis across pitch width (-halfWidth .. +halfWidth)
 */
public final class SoccerFieldSpec {
    public static final int TEAM_NONE = 0;
    public static final int TEAM_RED = -1;
    public static final int TEAM_BLUE = 1;

    public enum Preset {
        SMALL_3V3(0, 32.0, 20.0, 5.0, 2.8, 2.0, 5.5, 11.0, 4.2, 3.2),
        STANDARD_5V5(1, 48.0, 30.0, 6.0, 3.0, 2.5, 8.0, 16.0, 6.0, 4.5);

        public final int id;
        public final double length;
        public final double width;
        public final double goalWidth;
        public final double goalHeight;
        public final double goalDepth;
        public final double penaltyAreaDepth;
        public final double penaltyAreaWidth;
        public final double penaltySpotDist;
        public final double centerCircleRadius;

        Preset(int id, double length, double width, double goalWidth, double goalHeight, double goalDepth,
               double penaltyAreaDepth, double penaltyAreaWidth, double penaltySpotDist, double centerCircleRadius) {
            this.id = id;
            this.length = length;
            this.width = width;
            this.goalWidth = goalWidth;
            this.goalHeight = goalHeight;
            this.goalDepth = goalDepth;
            this.penaltyAreaDepth = penaltyAreaDepth;
            this.penaltyAreaWidth = penaltyAreaWidth;
            this.penaltySpotDist = penaltySpotDist;
            this.centerCircleRadius = centerCircleRadius;
        }

        public Preset next() {
            return this == SMALL_3V3 ? STANDARD_5V5 : SMALL_3V3;
        }

        public static Preset byId(int id) {
            return id == STANDARD_5V5.id ? STANDARD_5V5 : SMALL_3V3;
        }

        public static Preset infer(double length) {
            return length >= 42.0 ? STANDARD_5V5 : SMALL_3V3;
        }

        public int halfLengthBlocks() {
            return (int) Math.round(length * 0.5);
        }

        public int halfWidthBlocks() {
            return (int) Math.round(width * 0.5);
        }

        public int goalDepthBlocks() {
            return (int) Math.ceil(goalDepth);
        }

        public int totalHalfDepthBlocks() {
            return halfLengthBlocks() + goalDepthBlocks() + 1;
        }

        public int totalHalfWidthBlocks() {
            return halfWidthBlocks() + 1;
        }
    }

    public static final double DEFAULT_LENGTH = 32.0;
    public static final double DEFAULT_WIDTH = 20.0;
    public static final double DEFAULT_GOAL_WIDTH = 5.0;
    public static final double DEFAULT_GOAL_HEIGHT = 2.8;
    public static final double DEFAULT_GOAL_DEPTH = 2.0;
    public static final double DEFAULT_POST_RADIUS = 0.08;
    public static final double DEFAULT_BALL_RADIUS = 0.19;
    public static final double DEFAULT_WALL_HEIGHT = 1.6;
    public static final double DEFAULT_PENALTY_AREA_DEPTH = 5.5;
    public static final double DEFAULT_PENALTY_AREA_WIDTH = 11.0;
    public static final double DEFAULT_PENALTY_SPOT_DIST = 4.2;
    public static final double DEFAULT_CENTER_CIRCLE_RADIUS = 3.2;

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
    public final double ballRadius;
    public final double wallHeight;
    public final double penaltyAreaDepth;
    public final double penaltyAreaWidth;
    public final double penaltySpotDist;
    public final double centerCircleRadius;

    public SoccerFieldSpec(double originX, double originY, double originZ, boolean alongX,
                           double length, double width, double goalWidth, double goalHeight,
                           double goalDepth, double postRadius, double ballRadius, double wallHeight,
                           double penaltyAreaDepth, double penaltyAreaWidth,
                           double penaltySpotDist, double centerCircleRadius) {
        if (length < 12.0 || width < 8.0) {
            throw new IllegalArgumentException("Pitch too small: " + length + "x" + width);
        }
        if (goalWidth <= 1.0 || goalWidth >= width - 1.0) {
            throw new IllegalArgumentException("Invalid goalWidth: " + goalWidth);
        }
        if (goalHeight <= 1.0 || goalDepth <= 0.5) {
            throw new IllegalArgumentException("Invalid goal dimensions");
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
        this.ballRadius = ballRadius;
        this.wallHeight = wallHeight;
        this.penaltyAreaDepth = penaltyAreaDepth;
        this.penaltyAreaWidth = penaltyAreaWidth;
        this.penaltySpotDist = penaltySpotDist;
        this.centerCircleRadius = centerCircleRadius;
    }

    public static SoccerFieldSpec forPreset(Preset preset, double originX, double originY, double originZ, boolean alongX) {
        Preset p = preset != null ? preset : Preset.SMALL_3V3;
        return new SoccerFieldSpec(
                originX, originY, originZ, alongX,
                p.length, p.width,
                p.goalWidth, p.goalHeight, p.goalDepth,
                DEFAULT_POST_RADIUS, DEFAULT_BALL_RADIUS, DEFAULT_WALL_HEIGHT,
                p.penaltyAreaDepth, p.penaltyAreaWidth,
                p.penaltySpotDist, p.centerCircleRadius
        );
    }

    public static SoccerFieldSpec standard(double originX, double originY, double originZ, boolean alongX) {
        return forPreset(Preset.SMALL_3V3, originX, originY, originZ, alongX);
    }

    public static SoccerFieldSpec standard5v5(double originX, double originY, double originZ, boolean alongX) {
        return forPreset(Preset.STANDARD_5V5, originX, originY, originZ, alongX);
    }

    public Preset preset() {
        return Preset.infer(this.length);
    }

    public boolean is5v5() {
        return preset() == Preset.STANDARD_5V5;
    }

    public static SoccerFieldSpec localDefault() {
        return standard(0.0, 0.0, 0.0, true);
    }

    public int halfBuildLength() {
        return (int) Math.ceil(halfLength + goalDepth) + 1;
    }

    public int halfBuildWidth() {
        return (int) Math.ceil(halfWidth) + 1;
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
        return originX + (alongX ? u : w);
    }

    public double toWorldZ(double u, double w) {
        return originZ + (alongX ? w : u);
    }

    public double toWorldY(double localY) {
        return originY + localY;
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

    /** Returns true if a world point lies inside the playable pitch apron (including goal pockets). */
    public boolean isInsidePitchOrGoals(double worldX, double worldY, double worldZ, double margin) {
        double u = toLocalU(worldX, worldZ);
        double w = toLocalW(worldX, worldZ);
        double y = toLocalY(worldY);
        if (y < -1.5 || y > 10.0) {
            return false;
        }
        return Math.abs(u) <= halfLength + goalDepth + margin
                && Math.abs(w) <= halfWidth + margin;
    }

    /** Returns true if a point (local coordinates) lies inside the rectangular opening between posts and crossbar. */
    public boolean isInsideGoalOpening(double localY, double localW) {
        double clearW = halfGoalWidth - postRadius;
        double clearH = goalHeight - postRadius;
        return Math.abs(localW) < clearW && localY >= 0.0 && localY < clearH;
    }

    /**
     * Strict goal-line crossing check: returns TEAM_RED when the entire ball crosses into BLUE's goal (+u),
     * TEAM_BLUE when the entire ball crosses into RED's goal (-u), or TEAM_NONE otherwise.
     */
    public int checkGoalScored(double localU, double localY, double localW) {
        double clearW = halfGoalWidth - postRadius;
        double clearH = goalHeight - postRadius;
        if (Math.abs(localW) >= clearW || localY < 0.0 || localY >= clearH) {
            return TEAM_NONE;
        }
        if (localU >= halfLength + ballRadius) {
            return TEAM_RED;
        }
        if (localU <= -halfLength - ballRadius) {
            return TEAM_BLUE;
        }
        return TEAM_NONE;
    }

    /** Penalty spot local U coordinate for shooting at the specified defending side (-1 = RED goal, +1 = BLUE goal). */
    public double penaltySpotU(int defendingGoalSide) {
        return defendingGoalSide >= 0 ? (halfLength - penaltySpotDist) : (-halfLength + penaltySpotDist);
    }

    /** Wide render bounding box in world space for the goal anchored on defendingGoalSide (-1 or +1). */
    public double[] goalRenderBounds(int defendingGoalSide, double inflate) {
        double sign = defendingGoalSide >= 0 ? 1.0 : -1.0;
        double uLine = sign * halfLength;
        double uBack = sign * (halfLength + goalDepth);
        double uMin = Math.min(uLine, uBack) - inflate;
        double uMax = Math.max(uLine, uBack) + inflate;
        double wMin = -halfGoalWidth - postRadius - inflate;
        double wMax = halfGoalWidth + postRadius + inflate;
        double yMin = originY - 0.5;
        double yMax = originY + goalHeight + postRadius + inflate;
        double x0 = alongX ? originX + uMin : originX + wMin;
        double x1 = alongX ? originX + uMax : originX + wMax;
        double z0 = alongX ? originZ + wMin : originZ + uMin;
        double z1 = alongX ? originZ + wMax : originZ + uMax;
        return new double[] { x0, yMin, z0, x1, yMax, z1 };
    }

    public boolean samePitch(SoccerFieldSpec other) {
        if (other == null) {
            return false;
        }
        return alongX == other.alongX
                && Math.abs(originX - other.originX) < 0.01
                && Math.abs(originY - other.originY) < 0.01
                && Math.abs(originZ - other.originZ) < 0.01;
    }
}
