package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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

    /** Team IDs identify the defended end. Progress is measured toward the opposite end. */
    public static double attackSign(int team) {
        return team == TEAM_RED ? 1.0 : team == TEAM_BLUE ? -1.0 : 0.0;
    }

    /** Minimum extra clearance outside the center circle for the defending team during kickoff. */
    public static final double KICKOFF_DEFENDER_CLEARANCE = 0.6;
    /** Lush grass buffer width (blocks) built around all four sides outside the white boundary lines. */
    public static final int PITCH_BUFFER_BLOCKS = 4;
    /** Minimum opponent standoff distance for throw-ins and corner kicks. */
    public static final double THROW_IN_DEFENDER_CLEARANCE = 3.5;
    public static final double CORNER_DEFENDER_CLEARANCE = 5.0;
    /** Solid collision wall thickness (blocks) for goal side/back/top nets (non-ball entities only). */
    public static final double GOAL_NET_WALL_THICKNESS = 0.22;

    public enum OutOfBoundsKind {
        NONE,
        SIDELINE,
        ENDLINE_RED_GOAL,
        ENDLINE_BLUE_GOAL
    }

    /** Role kind constants for pure Java 8 kickoff formation placement without coupling to AI packages. */
    public static final int ROLE_GK = 0;
    public static final int ROLE_DF = 1;
    public static final int ROLE_LDF = 2;
    public static final int ROLE_RDF = 3;
    public static final int ROLE_MF = 4;
    public static final int ROLE_LMF = 5;
    public static final int ROLE_RMF = 6;
    public static final int ROLE_FW = 7;
    public static final int ROLE_LFW = 8;

    /** Maps scoreboard lineup slot keys (GK/DF/FW/LDF/RDF/LMF/RMF/PEN_KICKER) to pure field role kind constants. */
    public static int roleKindFromLineupKey(String roleKey) {
        if (roleKey == null) return ROLE_FW;
        String k = roleKey.trim().toUpperCase(java.util.Locale.ROOT);
        if ("GK".equals(k)) return ROLE_GK;
        if ("DF".equals(k)) return ROLE_DF;
        if ("LDF".equals(k)) return ROLE_LDF;
        if ("RDF".equals(k)) return ROLE_RDF;
        if ("LMF".equals(k)) return ROLE_LMF;
        if ("RMF".equals(k)) return ROLE_RMF;
        if ("LFW".equals(k)) return ROLE_LFW;
        return ROLE_FW;
    }

    /** Reserve live manual assignments before filling the remaining player-only formation. */
    public static Map<UUID, Integer> playerKickoffRoles(List<UUID> live, Map<String, UUID> lineup, boolean five) {
        Map<UUID, Integer> roles = new LinkedHashMap<>();
        for (Map.Entry<String, UUID> slot : lineup.entrySet()) {
            if (live.contains(slot.getValue())) {
                roles.putIfAbsent(slot.getValue(), roleKindFromLineupKey(slot.getKey()));
            }
        }
        if (live.size() >= 2 && !roles.containsValue(ROLE_GK)) {
            for (int i = live.size() - 1; i >= 0; i--) {
                if (!roles.containsKey(live.get(i))) {
                    roles.put(live.get(i), ROLE_GK);
                    break;
                }
            }
        }
        int[] order = five ? new int[]{ROLE_LMF, ROLE_RMF, ROLE_LDF, ROLE_RDF} : new int[]{ROLE_FW, ROLE_DF};
        int next = 0;
        for (UUID id : live) {
            if (roles.containsKey(id)) continue;
            while (next < order.length && roles.containsValue(order[next])) next++;
            roles.put(id, next < order.length ? order[next++] : ROLE_FW);
        }
        return roles;
    }

    public static UUID playerPenaltyRole(List<UUID> live, Map<String, UUID> lineup, boolean keeper) {
        UUID preferred = lineup.get(keeper ? "GK" : "PEN_KICKER");
        if (preferred != null && live.contains(preferred)) return preferred;
        UUID reserved = lineup.get(keeper ? "PEN_KICKER" : "GK");
        for (UUID id : live) {
            if (!id.equals(reserved)) return id;
        }
        return live.isEmpty() ? null : live.get(0);
    }

    /** Immutable local pitch placement coordinate and facing target for kickoff / penalty teleportation. */
    public static final class FormationPoint {
        public final double u;
        public final double w;
        public final double lookU;
        public final double lookW;

        public FormationPoint(double u, double w, double lookU, double lookW) {
            this.u = u;
            this.w = w;
            this.lookU = lookU;
            this.lookW = lookW;
        }
    }

    public enum Preset {
        SMALL_3V3(0, 44.0, 28.0, 5.6, 2.9, 2.2, 7.5, 15.0, 5.5, 4.2, 3.0, 8.0),
        STANDARD_5V5(1, 64.0, 40.0, 6.8, 3.2, 2.6, 10.5, 21.0, 7.8, 5.8, 4.0, 11.0);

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
        public final double goalAreaDepth;
        public final double goalAreaWidth;

        Preset(int id, double length, double width, double goalWidth, double goalHeight, double goalDepth,
               double penaltyAreaDepth, double penaltyAreaWidth, double penaltySpotDist, double centerCircleRadius,
               double goalAreaDepth, double goalAreaWidth) {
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
            this.goalAreaDepth = goalAreaDepth;
            this.goalAreaWidth = goalAreaWidth;
        }

        public Preset next() {
            return this == SMALL_3V3 ? STANDARD_5V5 : SMALL_3V3;
        }

        public static Preset byId(int id) {
            return id == STANDARD_5V5.id ? STANDARD_5V5 : SMALL_3V3;
        }

        public static Preset infer(double length) {
            return length >= 54.0 ? STANDARD_5V5 : SMALL_3V3;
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
            return halfLengthBlocks() + PITCH_BUFFER_BLOCKS + 1;
        }

        public int totalHalfWidthBlocks() {
            return halfWidthBlocks() + PITCH_BUFFER_BLOCKS + 1;
        }
    }

    public static final double CUSTOM_MIN_LENGTH = 20.0;
    public static final double CUSTOM_MAX_LENGTH = 80.0;
    public static final double CUSTOM_MIN_WIDTH = 14.0;
    public static final double CUSTOM_MAX_WIDTH = 52.0;

    public static final double DEFAULT_LENGTH = 44.0;
    public static final double DEFAULT_WIDTH = 28.0;
    public static final double DEFAULT_GOAL_WIDTH = 5.6;
    public static final double DEFAULT_GOAL_HEIGHT = 2.9;
    public static final double DEFAULT_GOAL_DEPTH = 2.2;
    public static final double DEFAULT_POST_RADIUS = 0.08;
    public static final double DEFAULT_BALL_RADIUS = 0.19;
    public static final double DEFAULT_WALL_HEIGHT = 1.6;
    public static final double DEFAULT_PENALTY_AREA_DEPTH = 7.5;
    public static final double DEFAULT_PENALTY_AREA_WIDTH = 15.0;
    public static final double DEFAULT_PENALTY_SPOT_DIST = 5.5;
    public static final double DEFAULT_CENTER_CIRCLE_RADIUS = 4.2;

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

    /** Creates a proportionally scaled custom pitch within [20..80] x [14..52]. */
    public static SoccerFieldSpec custom(double originX, double originY, double originZ, boolean alongX,
                                         double rawLength, double rawWidth) {
        double len = Math.max(CUSTOM_MIN_LENGTH, Math.min(CUSTOM_MAX_LENGTH, rawLength));
        double wid = Math.max(CUSTOM_MIN_WIDTH, Math.min(CUSTOM_MAX_WIDTH, rawWidth));
        double gWidth = Math.max(4.4, Math.min(Math.min(7.4, wid - 2.0), wid * 0.175));
        double gHeight = Math.max(2.7, Math.min(3.4, 2.5 + wid * 0.017));
        double gDepth = Math.max(2.0, Math.min(2.8, 1.8 + len * 0.012));
        double penDepth = Math.max(4.5, Math.min(len * 0.24, len * 0.165));
        double penWidth = Math.max(gWidth + 3.0, Math.min(wid - 2.0, wid * 0.525));
        double penSpot = Math.max(3.5, Math.min(penDepth - 1.2, len * 0.122));
        double centerR = Math.max(2.6, Math.min(wid * 0.24, len * 0.092));
        return new SoccerFieldSpec(
                originX, originY, originZ, alongX,
                len, wid, gWidth, gHeight, gDepth,
                DEFAULT_POST_RADIUS, DEFAULT_BALL_RADIUS, DEFAULT_WALL_HEIGHT,
                penDepth, penWidth, penSpot, centerR);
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
        return (int) Math.ceil(halfLength) + PITCH_BUFFER_BLOCKS + 1;
    }

    public int halfBuildWidth() {
        return (int) Math.ceil(halfWidth) + PITCH_BUFFER_BLOCKS + 1;
    }

    /** Outer perimeter fence plane along U (outside the 4-block turf buffer). */
    public double outerWallHalfLength() {
        return halfLength + PITCH_BUFFER_BLOCKS + 0.5;
    }

    /** Outer perimeter fence plane along W (outside the 4-block turf buffer). */
    public double outerWallHalfWidth() {
        return halfWidth + PITCH_BUFFER_BLOCKS + 0.5;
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

    /** Returns true if local (u, w) lies strictly inside the white boundary lines by at least {@code margin} meters. */
    public boolean isStrictlyInBounds(double u, double w, double margin) {
        double safeM = Math.max(0.0, margin);
        double maxU = Math.max(0.5, halfLength - safeM);
        double maxW = Math.max(0.5, halfWidth - safeM);
        return Math.abs(u) <= maxU && Math.abs(w) <= maxW;
    }

    /** Clamps local (u, w) strictly inside the white boundary lines with at least {@code margin} meters of clearance. */
    public void clampInBounds(double u, double w, double margin, double[] outUW) {
        double safeM = Math.max(0.0, margin);
        double maxU = Math.max(0.5, halfLength - safeM);
        double maxW = Math.max(0.5, halfWidth - safeM);
        outUW[0] = Math.max(-maxU, Math.min(maxU, u));
        outUW[1] = Math.max(-maxW, Math.min(maxW, w));
    }

    /** Returns true if local (u, w) is inside {@code team}'s own penalty area (with slight line tolerance). */
    public boolean isInsideOwnPenaltyBox(double u, double w, int team) {
        if (team != TEAM_RED && team != TEAM_BLUE) {
            return false;
        }
        double ownSign = team == TEAM_BLUE ? 1.0 : -1.0;
        double signedU = u * ownSign;
        return signedU >= (halfLength - penaltyAreaDepth - 0.5)
                && signedU <= (halfLength + 0.6)
                && Math.abs(w) <= (penaltyAreaWidth * 0.5 + 0.5);
    }

    /** Returns true if local (u, w) is inside {@code team}'s own small goal box (6-yard box). */
    public boolean isInsideOwnGoalBox(double u, double w, int team) {
        if (team != TEAM_RED && team != TEAM_BLUE) {
            return false;
        }
        double ownSign = team == TEAM_BLUE ? 1.0 : -1.0;
        double signedU = u * ownSign;
        double boxDepth = Math.max(3.2, Math.min(penaltyAreaDepth * 0.60, preset().goalAreaDepth + 0.6));
        double boxHalfW = Math.max(halfGoalWidth + 1.4, preset().goalAreaWidth * 0.5 + 0.4);
        return signedU >= (halfLength - boxDepth)
                && signedU <= (halfLength + 0.5)
                && Math.abs(w) <= boxHalfW;
    }

    /** Returns true if a world point lies inside the playable pitch + outer turf buffer + goal pockets. */
    public boolean isInsidePitchOrGoals(double worldX, double worldY, double worldZ, double margin) {
        double u = toLocalU(worldX, worldZ);
        double w = toLocalW(worldX, worldZ);
        double y = toLocalY(worldY);
        if (y < -1.5 || y > 10.0) {
            return false;
        }
        double uSpan = Math.max(goalDepth, PITCH_BUFFER_BLOCKS);
        return Math.abs(u) <= halfLength + uSpan + margin
                && Math.abs(w) <= halfWidth + PITCH_BUFFER_BLOCKS + margin;
    }

    /**
     * Classifies whether the entire ball has crossed completely over a white touchline or goal line
     * outside the goal cage (strictly returns NONE when inside the goal net or scoring a valid goal).
     */
    public OutOfBoundsKind checkOutOfBounds(double localU, double localY, double localW, boolean inNet) {
        if (inNet || checkGoalScored(localU, localY, localW) != TEAM_NONE) {
            return OutOfBoundsKind.NONE;
        }
        if (Math.abs(localW) > halfWidth + ballRadius) {
            return OutOfBoundsKind.SIDELINE;
        }
        if (localU > halfLength + ballRadius) {
            if (!isInsideGoalOpening(localY, localW)) {
                return OutOfBoundsKind.ENDLINE_BLUE_GOAL;
            }
        }
        if (localU < -halfLength - ballRadius) {
            if (!isInsideGoalOpening(localY, localW)) {
                return OutOfBoundsKind.ENDLINE_RED_GOAL;
            }
        }
        return OutOfBoundsKind.NONE;
    }

    public void computeThrowInSpot(double outU, double outW, double[] outUW) {
        double limU = Math.max(1.0, halfLength - 0.8);
        outUW[0] = Math.max(-limU, Math.min(limU, outU));
        outUW[1] = (outW >= 0.0 ? 1.0 : -1.0) * Math.max(1.0, halfWidth - 0.15);
    }

    public void computeCornerSpot(int defendingEndSide, double outW, double[] outUW) {
        double signU = defendingEndSide >= 0 ? 1.0 : -1.0;
        double signW = outW >= 0.0 ? 1.0 : -1.0;
        outUW[0] = signU * Math.max(1.0, halfLength - 0.45);
        outUW[1] = signW * Math.max(1.0, halfWidth - 0.45);
    }

    public void computeGoalKickSpot(int defendingEndSide, double outW, double[] outUW) {
        double signU = defendingEndSide >= 0 ? 1.0 : -1.0;
        double goalBoxDepth = Math.max(2.6, Math.min(penaltyAreaDepth * 0.45, preset().goalAreaDepth));
        double goalBoxHalfW = Math.max(halfGoalWidth + 0.6, preset().goalAreaWidth * 0.35);
        outUW[0] = signU * Math.max(2.0, halfLength - goalBoxDepth);
        outUW[1] = Math.max(-goalBoxHalfW, Math.min(goalBoxHalfW, outW));
    }

    public FormationPoint computeSetPieceTakerSlot(int restartTypeId, double ballU, double ballW, int defendingEndSide) {
        if (restartTypeId == 1) { // THROW_IN
            double sideSign = ballW >= 0.0 ? 1.0 : -1.0;
            return new FormationPoint(ballU, sideSign * (halfWidth + 0.85), ballU, 0.0);
        }
        if (restartTypeId == 2) { // CORNER_KICK
            double endSign = defendingEndSide >= 0 ? 1.0 : -1.0;
            double sideSign = ballW >= 0.0 ? 1.0 : -1.0;
            return new FormationPoint(
                    endSign * (halfLength + 0.65),
                    sideSign * (halfWidth + 0.65),
                    endSign * (halfLength - penaltySpotDist),
                    0.0);
        }
        // GOAL_KICK
        double endSign = defendingEndSide >= 0 ? 1.0 : -1.0;
        double takerU = ballU + endSign * 1.15;
        takerU = Math.max(-halfLength + 0.8, Math.min(halfLength - 0.8, takerU));
        return new FormationPoint(takerU, ballW, -endSign * halfLength, 0.0);
    }

    public boolean isEncroachingSetPiece(double actorU, double actorW, int actorTeam, int restartTeam,
                                         int restartTypeId, double ballU, double ballW, int defendingEndSide) {
        if (actorTeam == TEAM_NONE || restartTeam == TEAM_NONE || actorTeam == restartTeam || restartTypeId <= 0) {
            return false;
        }
        if (restartTypeId == 1) { // THROW_IN
            return Math.hypot(actorU - ballU, actorW - ballW) < THROW_IN_DEFENDER_CLEARANCE;
        }
        if (restartTypeId == 2) { // CORNER_KICK
            return Math.hypot(actorU - ballU, actorW - ballW) < CORNER_DEFENDER_CLEARANCE;
        }
        // GOAL_KICK: opponents must remain outside the defending penalty area.
        double endSign = defendingEndSide >= 0 ? 1.0 : -1.0;
        double boxEdgeU = halfLength - penaltyAreaDepth - 0.4;
        double boxHalfW = penaltyAreaWidth * 0.5 + 0.4;
        return (actorU * endSign) > boxEdgeU && Math.abs(actorW) < boxHalfW;
    }

    public void clampOutsideSetPiece(double actorU, double actorW, int restartTypeId,
                                     double ballU, double ballW, int defendingEndSide, double[] outUW) {
        double maxU = Math.max(2.0, halfLength - 1.0);
        double maxW = Math.max(1.5, halfWidth - 1.0);
        if (restartTypeId == 3) { // GOAL_KICK
            double endSign = defendingEndSide >= 0 ? 1.0 : -1.0;
            double safeU = endSign * Math.max(1.0, halfLength - penaltyAreaDepth - 1.0);
            outUW[0] = Math.max(-maxU, Math.min(maxU, safeU));
            outUW[1] = Math.max(-maxW, Math.min(maxW, actorW));
            return;
        }
        double minDist = (restartTypeId == 2 ? CORNER_DEFENDER_CLEARANCE : THROW_IN_DEFENDER_CLEARANCE) + 0.35;
        double du = actorU - ballU;
        double dw = actorW - ballW;
        double d = Math.hypot(du, dw);
        if (d < 1.0e-4) {
            du = -ballU;
            dw = -ballW;
            d = Math.max(1.0e-4, Math.hypot(du, dw));
        }
        double nu = ballU + (du / d) * minDist;
        double nw = ballW + (dw / d) * minDist;
        outUW[0] = Math.max(-maxU, Math.min(maxU, nu));
        outUW[1] = Math.max(-maxW, Math.min(maxW, nw));
    }

    /**
     * Returns the 7 exact world-space solid collision boxes {minX, minY, minZ, maxX, maxY, maxZ}
     * for the goal on {@code defendingGoalSide} (-1 = RED goal, +1 = BLUE goal):
     * left post, right post, crossbar, back net, left side net, right side net, top roof net.
     * The front goalposts sit directly on the white goal line (u = ±halfLength, zero gap) while
     * the front mouth and interior cavity remain completely open.
     */
    public double[][] goalSolidBoxesWorld(int defendingGoalSide) {
        double g = defendingGoalSide >= 0 ? 1.0 : -1.0;
        double frontU = g * halfLength;
        double backU = g * (halfLength + goalDepth);
        double uMin = Math.min(frontU, backU);
        double uMax = Math.max(frontU, backU);
        double pr = Math.max(0.10, postRadius + 0.02);
        double ht = GOAL_NET_WALL_THICKNESS * 0.5;
        double hw = halfGoalWidth;
        double gh = goalHeight;
        return new double[][] {
                localBoxToWorld(frontU - pr, 0.0, -hw - pr, frontU + pr, gh + pr, -hw + pr),
                localBoxToWorld(frontU - pr, 0.0, hw - pr, frontU + pr, gh + pr, hw + pr),
                localBoxToWorld(frontU - pr, gh - pr, -hw - pr, frontU + pr, gh + pr, hw + pr),
                localBoxToWorld(backU - ht, 0.0, -hw - ht, backU + ht, gh + ht, hw + ht),
                localBoxToWorld(uMin, 0.0, -hw - ht, uMax, gh + ht, -hw + ht),
                localBoxToWorld(uMin, 0.0, hw - ht, uMax, gh + ht, hw + ht),
                localBoxToWorld(uMin, gh - ht, -hw - ht, uMax, gh + ht, hw + ht)
        };
    }

    /** Clips this goal's 7 solid boxes to block cell (bx, by, bz) and returns block-local [0..1] sub-boxes. */
    public java.util.List<double[]> clipGoalSolidBoxesToBlock(int defendingGoalSide, int bx, int by, int bz) {
        double[][] boxes = goalSolidBoxesWorld(defendingGoalSide);
        java.util.List<double[]> out = new java.util.ArrayList<double[]>(4);
        for (int i = 0; i < boxes.length; i++) {
            double[] b = boxes[i];
            double x0 = Math.max(bx, b[0]) - bx;
            double y0 = Math.max(by, b[1]) - by;
            double z0 = Math.max(bz, b[2]) - bz;
            double x1 = Math.min(bx + 1.0, b[3]) - bx;
            double y1 = Math.min(by + 1.0, b[4]) - by;
            double z1 = Math.min(bz + 1.0, b[5]) - bz;
            if (x1 - x0 > 1.0e-3 && y1 - y0 > 1.0e-3 && z1 - z0 > 1.0e-3) {
                out.add(new double[] { x0, y0, z0, x1, y1, z1 });
            }
        }
        return out;
    }

    private double[] localBoxToWorld(double u0, double y0, double w0, double u1, double y1, double w1) {
        double wx0 = toWorldX(u0, w0);
        double wz0 = toWorldZ(u0, w0);
        double wx1 = toWorldX(u1, w1);
        double wz1 = toWorldZ(u1, w1);
        return new double[] {
                Math.min(wx0, wx1), originY + Math.min(y0, y1), Math.min(wz0, wz1),
                Math.max(wx0, wx1), originY + Math.max(y0, y1), Math.max(wz0, wz1)
        };
    }

    /** Returns true if a point (local coordinates) lies inside the rectangular opening between posts and crossbar. */
    public boolean isInsideGoalOpening(double localY, double localW) {
        double clearW = halfGoalWidth - postRadius;
        double clearH = goalHeight - postRadius;
        return Math.abs(localW) < clearW && localY >= 0.0 && localY < clearH;
    }

    /**
     * Strict goal-line crossing check: returns TEAM_RED when the entire ball crosses inside BLUE's goal cage (+u),
     * TEAM_BLUE when the entire ball crosses inside RED's goal cage (-u), or TEAM_NONE otherwise.
     */
    public int checkGoalScored(double localU, double localY, double localW) {
        double clearW = halfGoalWidth - postRadius;
        double clearH = goalHeight - postRadius;
        if (Math.abs(localW) >= clearW || localY < 0.0 || localY >= clearH) {
            return TEAM_NONE;
        }
        double maxCageU = halfLength + goalDepth;
        if (localU >= halfLength + ballRadius && localU <= maxCageU) {
            return TEAM_RED;
        }
        if (localU <= -halfLength - ballRadius && localU >= -maxCageU) {
            return TEAM_BLUE;
        }
        return TEAM_NONE;
    }

    /** Penalty spot local U coordinate for shooting at the specified defending side (-1 = RED goal, +1 = BLUE goal). */
    public double penaltySpotU(int defendingGoalSide) {
        return defendingGoalSide >= 0 ? (halfLength - penaltySpotDist) : (-halfLength + penaltySpotDist);
    }

    /**
     * Computes a safe, pitch-scaled kickoff formation slot in local (u, w) coordinates.
     * - RED occupies the -u half; BLUE occupies the +u half.
     * - The designated kickoff taker stands beside the center spot on their own half facing the opposing goal.
     * - Every non-taker (especially the entire defending team) is strictly placed in their own half at
     *   radial distance >= centerCircleRadius + KICKOFF_DEFENDER_CLEARANCE from the center spot.
     */
    public FormationPoint computeKickoffSlot(int team, int roleKind, int slotIndexInTeam, boolean isKickoffTaker) {
        double ownSign = (team == TEAM_BLUE) ? 1.0 : -1.0;
        double maxU = Math.max(2.0, halfLength - 1.35);
        double maxW = Math.max(1.5, halfWidth - 1.5);
        double minCircleDist = centerCircleRadius + KICKOFF_DEFENDER_CLEARANCE + 0.25;

        if (isKickoffTaker) {
            // Stand safely 1.8..2.0 blocks behind the center spot in own half (strictly outside 1.48m acquire radius).
            double takerDist = Math.min(2.0, Math.max(1.80, Math.min(maxU, 1.90)));
            double takerU = ownSign * takerDist;
            return new FormationPoint(takerU, 0.0, -ownSign * halfLength, 0.0);
        }

        double u;
        double w;
        switch (roleKind) {
            case ROLE_GK:
                u = ownSign * Math.max(2.0, halfLength - 1.5);
                w = 0.0;
                break;
            case ROLE_DF:
                u = ownSign * Math.max(minCircleDist + 1.4, halfLength - penaltyAreaDepth - 1.4);
                w = 0.0;
                break;
            case ROLE_LDF:
                u = ownSign * Math.max(minCircleDist + 1.4, halfLength - penaltyAreaDepth - 1.4);
                w = -Math.min(maxW, Math.max(2.6, penaltyAreaWidth * 0.34));
                break;
            case ROLE_RDF:
                u = ownSign * Math.max(minCircleDist + 1.4, halfLength - penaltyAreaDepth - 1.4);
                w = Math.min(maxW, Math.max(2.6, penaltyAreaWidth * 0.34));
                break;
            case ROLE_LMF:
                u = ownSign * Math.max(minCircleDist + 0.6, halfLength * 0.36);
                w = -Math.min(maxW, Math.max(3.2, width * 0.22));
                break;
            case ROLE_RMF:
                u = ownSign * Math.max(minCircleDist + 0.6, halfLength * 0.36);
                w = Math.min(maxW, Math.max(3.2, width * 0.22));
                break;
            case ROLE_MF:
                u = ownSign * Math.max(minCircleDist + 0.6, halfLength * 0.36);
                w = (slotIndexInTeam % 2 == 0 ? -1.0 : 1.0) * Math.min(maxW, Math.max(2.8, width * 0.18));
                break;
            case ROLE_LFW:
                u = ownSign * Math.max(minCircleDist + 0.3, centerCircleRadius + 1.15);
                w = -Math.min(maxW, Math.max(2.8, width * 0.18));
                break;
            case ROLE_FW:
            default: {
                double latSign = (slotIndexInTeam % 2 == 0) ? 1.0 : -1.0;
                double latMag = slotIndexInTeam == 0
                        ? Math.min(maxW, Math.max(2.4, width * 0.14))
                        : Math.min(maxW, Math.max(3.0, width * 0.20));
                u = ownSign * Math.max(minCircleDist + 0.3, centerCircleRadius + 1.15);
                w = latSign * latMag;
                break;
            }
        }

        // Clamp strictly within own half and outside the kickoff exclusion arc.
        w = Math.max(-maxW, Math.min(maxW, w));
        double absU = Math.min(maxU, Math.max(1.2, Math.abs(u)));
        double minDistReq = centerCircleRadius + KICKOFF_DEFENDER_CLEARANCE + 0.20;
        if (Math.hypot(absU, w) < minDistReq) {
            double neededU = Math.sqrt(Math.max(0.0, minDistReq * minDistReq - w * w));
            absU = Math.min(maxU, Math.max(absU, neededU));
            if (Math.hypot(absU, w) < minDistReq) {
                double neededW = Math.sqrt(Math.max(0.0, minDistReq * minDistReq - absU * absU));
                w = (w >= 0.0 ? 1.0 : -1.0) * Math.min(maxW, neededW);
            }
        }
        return new FormationPoint(ownSign * absU, w, 0.0, 0.0);
    }

    /**
     * Computes safe formation slots for Penalty Shootout:
     * - Active kicker just behind the penalty spot facing goal
     * - Defending GK on the goal line center facing the spot
     * - Remaining participants arranged neatly along the sideline outside the penalty area
     */
    public FormationPoint computePenaltySlot(int defendingGoalSide, boolean isKicker, boolean isGoalkeeper,
                                             int spectatorIndex) {
        int defSign = defendingGoalSide >= 0 ? 1 : -1;
        double spotU = penaltySpotU(defSign);
        if (isKicker) {
            double kickerU = spotU - defSign * 1.15;
            kickerU = Math.max(-halfLength + 1.5, Math.min(halfLength - 1.5, kickerU));
            return new FormationPoint(kickerU, 0.0, defSign * halfLength, 0.0);
        }
        if (isGoalkeeper) {
            double gkU = defSign * Math.max(2.0, halfLength - 0.95);
            return new FormationPoint(gkU, 0.0, spotU, 0.0);
        }
        // Arrange spectators in a tidy sideline row outside the penalty box watching the kick.
        int idx = Math.max(0, spectatorIndex);
        double sideSign = (idx % 2 == 0) ? 1.0 : -1.0;
        int rank = idx / 2;
        double boxEdgeAbs = Math.max(1.0, halfLength - penaltyAreaDepth - 2.0);
        double specU = defSign * (boxEdgeAbs - rank * 2.0);
        specU = Math.max(-halfLength + 2.0, Math.min(halfLength - 2.0, specU));
        double specW = sideSign * Math.max(halfGoalWidth + 2.5, Math.min(halfWidth - 1.8, penaltyAreaWidth * 0.5 + 2.0));
        return new FormationPoint(specU, specW, spotU, 0.0);
    }

    /**
     * Returns true if an entity on the non-kickoff team has encroached inside the center circle
     * or crossed the halfway line during KICKOFF_HOLD protection.
     */
    public boolean isEncroachingKickoffHold(double localU, double localW, int actorTeam, int kickoffTeam) {
        if (actorTeam == TEAM_NONE || kickoffTeam == TEAM_NONE || actorTeam == kickoffTeam) {
            return false;
        }
        double ownSign = (actorTeam == TEAM_BLUE) ? 1.0 : -1.0;
        if (localU * ownSign < 0.35) {
            return true;
        }
        double minDist = centerCircleRadius + KICKOFF_DEFENDER_CLEARANCE;
        return Math.hypot(localU, localW) < minDist;
    }

    /**
     * Projects an encroaching non-kickoff entity safely back onto their own half outside the
     * center circle arc (radius = centerCircleRadius + KICKOFF_DEFENDER_CLEARANCE + 0.15).
     */
    public void clampOutsideKickoffHold(double localU, double localW, int actorTeam, double[] outUW) {
        double ownSign = (actorTeam == TEAM_BLUE) ? 1.0 : -1.0;
        double maxU = Math.max(2.0, halfLength - 1.2);
        double maxW = Math.max(1.5, halfWidth - 1.2);
        double minDist = centerCircleRadius + KICKOFF_DEFENDER_CLEARANCE + 0.15;

        double u = (localU * ownSign < 0.5) ? ownSign * 0.5 : localU;
        double w = Math.max(-maxW, Math.min(maxW, localW));
        double dist = Math.hypot(u, w);
        if (dist < minDist) {
            if (dist < 1.0e-4) {
                u = ownSign * minDist;
                w = 0.0;
            } else {
                double scale = minDist / dist;
                u = u * scale;
                w = w * scale;
                if (u * ownSign < 0.5) {
                    u = ownSign * Math.min(maxU, Math.sqrt(Math.max(0.25, minDist * minDist - w * w)));
                }
            }
        }
        outUW[0] = Math.max(-maxU, Math.min(maxU, u));
        outUW[1] = Math.max(-maxW, Math.min(maxW, w));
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
