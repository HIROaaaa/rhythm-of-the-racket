package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic, zero-allocation guaranteed-goal predictor (pure Java 8, zero MC imports).
 * Invoked ONCE at the moment of an offensive shot/volley/header/lob/penalty on a bound pitch.
 * Reuses the authoritative {@link SoccerPhysics#stepTick} engine over up to {@link #MAX_SIM_TICKS}
 * ticks (3.5s) and evaluates every opposing outfield player/maid and goalkeeper on the pitch
 * to guarantee zero false-positive closeup triggers.
 */
public final class SoccerGoalPredictor {
    public static final int MAX_SIM_TICKS = 70; // 3.5 seconds
    public static final double MIN_OFFENSIVE_SPEED_MS = 9.5;
    public static final int MIN_GOAL_TICK = 4;
    public static final int MIN_FAST_CLOSE_GOAL_TICK = 2;
    public static final double MIN_DIST_FROM_GOAL_SLOW_SHOT = 2.8;
    public static final double FAST_CLOSE_SHOT_SPEED_MS = 15.0;

    /** Standard Speed I human player sprint speed (m/s). */
    public static final double PLAYER_SPEED_I_SPRINT_MS = 6.70;
    public static final double PLAYER_OUTFIELD_REACT_TICKS = 3.5;
    public static final double PLAYER_GK_REACT_TICKS = 3.5;
    public static final double PLAYER_BLOCK_RADIUS = SoccerPossessionState.ACQUIRE_RADIUS + 0.06;
    public static final double PLAYER_BLOCK_HEIGHT = 2.15;
    public static final double PLAYER_GK_LATERAL_SPEED_MS = 5.60;
    public static final double PLAYER_GK_REACH_RADIUS = 1.85;
    public static final double PLAYER_GK_MAX_HEIGHT = 2.40;

    public static final double MAID_BLOCK_RADIUS = SoccerPossessionState.ACQUIRE_RADIUS;
    public static final double MAID_BLOCK_HEIGHT = 1.95;
    public static final double MAID_GK_REACH_RADIUS = 1.55;
    public static final double MAID_GK_MAX_HEIGHT = 2.30;
    private static final double MAID_OUTFIELD_PURSUIT_EFFICIENCY = 0.56;
    private static final double PLAYER_OUTFIELD_PURSUIT_EFFICIENCY = 0.74;
    private static final double MAID_GK_LATERAL_EFFICIENCY = 0.58;
    private static final double PLAYER_GK_LATERAL_EFFICIENCY = 0.78;

    private SoccerGoalPredictor() {
    }

    /** Immutable field-local snapshot of an opposing defender or goalkeeper at kick instant. */
    public static final class DefenderSnapshot {
        public final double u;
        public final double y;
        public final double w;
        public final double vu;
        public final double vw;
        public final double facingU;
        public final double facingW;
        public final boolean isGk;
        public final boolean isPlayer;
        public final double maxSpeedMs;
        public final double reactionDelayTicks;
        public final double blockRadius;
        public final double blockHeight;
        public final double gkLateralSpeedMs;
        public final double gkReachRadius;
        public final double gkMaxHeight;

        public DefenderSnapshot(double u, double y, double w,
                                double vu, double vw,
                                double facingU, double facingW,
                                boolean isGk, boolean isPlayer,
                                double maxSpeedMs, double reactionDelayTicks,
                                double blockRadius, double blockHeight,
                                double gkLateralSpeedMs, double gkReachRadius, double gkMaxHeight) {
            this.u = u;
            this.y = y;
            this.w = w;
            this.vu = vu;
            this.vw = vw;
            double fl = Math.hypot(facingU, facingW);
            this.facingU = fl > 1.0e-5 ? (facingU / fl) : 0.0;
            this.facingW = fl > 1.0e-5 ? (facingW / fl) : 0.0;
            this.isGk = isGk;
            this.isPlayer = isPlayer;
            this.maxSpeedMs = maxSpeedMs;
            this.reactionDelayTicks = reactionDelayTicks;
            this.blockRadius = blockRadius;
            this.blockHeight = blockHeight;
            this.gkLateralSpeedMs = gkLateralSpeedMs;
            this.gkReachRadius = gkReachRadius;
            this.gkMaxHeight = gkMaxHeight;
        }

        public static DefenderSnapshot playerOutfield(double u, double y, double w,
                                                      double vu, double vw,
                                                      double facingU, double facingW) {
            return new DefenderSnapshot(u, y, w, vu, vw, facingU, facingW,
                    false, true, PLAYER_SPEED_I_SPRINT_MS, PLAYER_OUTFIELD_REACT_TICKS,
                    PLAYER_BLOCK_RADIUS, PLAYER_BLOCK_HEIGHT,
                    PLAYER_GK_LATERAL_SPEED_MS, PLAYER_GK_REACH_RADIUS, PLAYER_GK_MAX_HEIGHT);
        }

        public static DefenderSnapshot playerGk(double u, double y, double w,
                                                double vu, double vw,
                                                double facingU, double facingW) {
            return new DefenderSnapshot(u, y, w, vu, vw, facingU, facingW,
                    true, true, PLAYER_SPEED_I_SPRINT_MS, PLAYER_GK_REACT_TICKS,
                    PLAYER_BLOCK_RADIUS, PLAYER_BLOCK_HEIGHT,
                    PLAYER_GK_LATERAL_SPEED_MS, PLAYER_GK_REACH_RADIUS, PLAYER_GK_MAX_HEIGHT);
        }

        public static DefenderSnapshot maidOutfield(double u, double y, double w,
                                                    double vu, double vw,
                                                    double facingU, double facingW,
                                                    double maxSpeedMs, int difficulty) {
            double react = maidOutfieldReactionTicks(difficulty);
            return new DefenderSnapshot(u, y, w, vu, vw, facingU, facingW,
                    false, false, maxSpeedMs, react,
                    MAID_BLOCK_RADIUS, MAID_BLOCK_HEIGHT,
                    maxSpeedMs, MAID_GK_REACH_RADIUS, MAID_GK_MAX_HEIGHT);
        }

        public static DefenderSnapshot maidGk(double u, double y, double w,
                                              double vu, double vw,
                                              double facingU, double facingW,
                                              double gkLateralSpeedMs, int difficulty) {
            double react = maidGkReactionTicks(difficulty);
            return new DefenderSnapshot(u, y, w, vu, vw, facingU, facingW,
                    true, false, gkLateralSpeedMs, react,
                    MAID_BLOCK_RADIUS, MAID_BLOCK_HEIGHT,
                    gkLateralSpeedMs, MAID_GK_REACH_RADIUS, MAID_GK_MAX_HEIGHT);
        }

        public static double maidOutfieldReactionTicks(int difficulty) {
            switch (difficulty) {
                case 0: return 5.5;
                case 2: return 3.8;
                case 3: return 3.2;
                case 4: return 2.8;
                default: return 4.5;
            }
        }

        public static double maidGkReactionTicks(int difficulty) {
            switch (difficulty) {
                case 0: return 6.0;
                case 2: return 4.0;
                case 3: return 3.5;
                case 4: return 3.0;
                default: return 5.0;
            }
        }
    }

    /** Deterministic outcome of a single post-kick guaranteed-goal evaluation. */
    public static final class PredictionResult {
        public final boolean willScore;
        public final int goalTick;
        public final int scoringTeam;
        public final double impactU;
        public final double impactY;
        public final double impactW;
        public final boolean postDeflected;
        public final boolean groundBounced;
        public final String reason;

        public PredictionResult(boolean willScore, int goalTick, int scoringTeam,
                                double impactU, double impactY, double impactW,
                                boolean postDeflected, boolean groundBounced, String reason) {
            this.willScore = willScore;
            this.goalTick = goalTick;
            this.scoringTeam = scoringTeam;
            this.impactU = impactU;
            this.impactY = impactY;
            this.impactW = impactW;
            this.postDeflected = postDeflected;
            this.groundBounced = groundBounced;
            this.reason = reason;
        }

        static PredictionResult rejected(String reason) {
            return new PredictionResult(false, -1, SoccerFieldSpec.TEAM_NONE,
                    0.0, 0.0, 0.0, false, false, reason);
        }
    }

    /** Reusable zero-allocation scratch workspace for single-shot full-physics dry-runs. */
    public static final class Scratch {
        final SoccerPhysics.BallState simCopy = new SoccerPhysics.BallState();
        final SoccerPhysics.Scratch physScratch = new SoccerPhysics.Scratch();
        final List<SoccerPhysics.Event> events = new ArrayList<SoccerPhysics.Event>(8);
        final double[] trajU = new double[MAX_SIM_TICKS + 1];
        final double[] trajY = new double[MAX_SIM_TICKS + 1];
        final double[] trajW = new double[MAX_SIM_TICKS + 1];
        final double[] trajSpeed = new double[MAX_SIM_TICKS + 1];

        void copyFrom(SoccerPhysics.BallState src) {
            simCopy.u = src.u;
            simCopy.y = src.y;
            simCopy.w = src.w;
            simCopy.vu = src.vu;
            simCopy.vy = src.vy;
            simCopy.vw = src.vw;
            simCopy.wu = src.wu;
            simCopy.wy = src.wy;
            simCopy.ww = src.ww;
            simCopy.onGround = src.onGround;
            simCopy.inNet = false;
            simCopy.scoringTeam = SoccerFieldSpec.TEAM_NONE;
        }
    }

    /** Convenience overload allocating a local Scratch (use Scratch overload in runtime hot paths). */
    public static PredictionResult predict(SoccerPhysics.BallState postKickState,
                                           SoccerFieldSpec field,
                                           int attackingTeam,
                                           List<DefenderSnapshot> opponents) {
        return predict(postKickState, field, attackingTeam, opponents, new Scratch());
    }

    /**
     * Full-variable dry-run prediction:
     * 1. Runs authoritative SoccerPhysics.stepTick for up to 70 ticks (3.5s).
     * 2. Verifies ball crosses the opponent's goal line (strictly excluding own-goals & slow tap-ins).
     * 3. Sweeps every opposing outfield entity & goalkeeper against the exact trajectory and goal-line save envelope.
     */
    public static PredictionResult predict(SoccerPhysics.BallState postKickState,
                                           SoccerFieldSpec field,
                                           int attackingTeam,
                                           List<DefenderSnapshot> opponents,
                                           Scratch sc) {
        if (postKickState == null || field == null || sc == null) {
            return PredictionResult.rejected("INVALID_INPUT");
        }
        if (attackingTeam != SoccerFieldSpec.TEAM_RED && attackingTeam != SoccerFieldSpec.TEAM_BLUE) {
            return PredictionResult.rejected("NO_ATTACKING_TEAM");
        }
        double initialSpeed = postKickState.speed();
        if (initialSpeed < MIN_OFFENSIVE_SPEED_MS) {
            return PredictionResult.rejected("BELOW_MIN_SHOT_SPEED");
        }
        double targetGoalU = attackingTeam == SoccerFieldSpec.TEAM_RED ? field.halfLength : -field.halfLength;
        double startDistToGoal = Math.abs(targetGoalU - postKickState.u);
        if (startDistToGoal < MIN_DIST_FROM_GOAL_SLOW_SHOT && initialSpeed < FAST_CLOSE_SHOT_SPEED_MS) {
            return PredictionResult.rejected("POINT_BLANK_TAP_IN");
        }

        sc.copyFrom(postKickState);
        sc.trajU[0] = sc.simCopy.u;
        sc.trajY[0] = sc.simCopy.y;
        sc.trajW[0] = sc.simCopy.w;
        sc.trajSpeed[0] = initialSpeed;

        int goalTick = -1;
        int scoredTeam = SoccerFieldSpec.TEAM_NONE;
        double goalEventU = 0.0;
        double goalEventY = 0.0;
        double goalEventW = 0.0;
        boolean postDeflected = false;
        boolean groundBounced = false;

        for (int t = 1; t <= MAX_SIM_TICKS; t++) {
            SoccerPhysics.stepTick(sc.simCopy, field, true, sc.events, sc.physScratch);
            sc.trajU[t] = sc.simCopy.u;
            sc.trajY[t] = sc.simCopy.y;
            sc.trajW[t] = sc.simCopy.w;
            sc.trajSpeed[t] = sc.simCopy.speed();

            for (int i = 0; i < sc.events.size(); i++) {
                SoccerPhysics.Event ev = sc.events.get(i);
                if (ev.kind == SoccerPhysics.EventKind.POST_HIT) {
                    postDeflected = true;
                } else if (ev.kind == SoccerPhysics.EventKind.GROUND_BOUNCE) {
                    groundBounced = true;
                } else if (ev.kind == SoccerPhysics.EventKind.GOAL_SCORED) {
                    goalTick = t;
                    scoredTeam = ev.scoringTeam;
                    goalEventU = ev.u;
                    goalEventY = ev.y;
                    goalEventW = ev.w;
                }
            }
            if (goalTick > 0) {
                break;
            }
            // Early out if ball stopped dead mid-pitch before crossing goal line.
            if (sc.simCopy.onGround && sc.trajSpeed[t] <= SoccerPhysics.STOP_SPEED_EPS) {
                break;
            }
        }

        if (goalTick < 0 || scoredTeam == SoccerFieldSpec.TEAM_NONE) {
            return PredictionResult.rejected("NO_GOAL_WITHIN_WINDOW");
        }
        if (scoredTeam != attackingTeam) {
            return PredictionResult.rejected("OWN_GOAL");
        }
        int minAllowedGoalTick = initialSpeed >= FAST_CLOSE_SHOT_SPEED_MS ? MIN_FAST_CLOSE_GOAL_TICK : MIN_GOAL_TICK;
        if (goalTick < minAllowedGoalTick) {
            return PredictionResult.rejected("TOO_CLOSE_TO_GOAL_LINE");
        }

        // Interpolate exact crossing point on the goal-line plane (u = targetGoalU).
        double prevU = sc.trajU[goalTick - 1];
        double currU = sc.trajU[goalTick];
        double impactU = targetGoalU;
        double impactY = goalEventY;
        double impactW = goalEventW;
        double duStep = currU - prevU;
        if (Math.abs(duStep) > 1.0e-5) {
            double alpha = clamp01((targetGoalU - prevU) / duStep);
            impactY = sc.trajY[goalTick - 1] + (sc.trajY[goalTick] - sc.trajY[goalTick - 1]) * alpha;
            impactW = sc.trajW[goalTick - 1] + (sc.trajW[goalTick] - sc.trajW[goalTick - 1]) * alpha;
        }
        impactY = Math.max(field.ballRadius, Math.min(field.goalHeight - field.postRadius, impactY));
        double maxOpenW = Math.max(0.1, field.halfGoalWidth - field.postRadius);
        impactW = Math.max(-maxOpenW, Math.min(maxOpenW, impactW));
        double impactSpeed = Math.max(sc.trajSpeed[goalTick], sc.trajSpeed[Math.max(0, goalTick - 1)]);

        // Evaluate full-field opposing entities (outfield interceptors & defending goalkeeper).
        if (opponents != null && !opponents.isEmpty()) {
            for (int i = 0; i < opponents.size(); i++) {
                DefenderSnapshot opp = opponents.get(i);
                if (opp == null) {
                    continue;
                }
                if (opp.isGk) {
                    String gkBlock = checkGoalkeeperSave(opp, field, targetGoalU,
                            impactY, impactW, impactSpeed, goalTick, sc);
                    if (gkBlock != null) {
                        return PredictionResult.rejected(gkBlock);
                    }
                } else {
                    String defBlock = checkOutfieldIntercept(opp, field, goalTick, sc);
                    if (defBlock != null) {
                        return PredictionResult.rejected(defBlock);
                    }
                }
            }
        }

        return new PredictionResult(true, goalTick, scoredTeam,
                impactU, impactY, impactW, postDeflected, groundBounced, "GUARANTEED_GOAL");
    }

    private static String checkOutfieldIntercept(DefenderSnapshot opp, SoccerFieldSpec field,
                                                 int goalTick, Scratch sc) {
        double maxBallY = opp.blockHeight + field.ballRadius;
        double reflexBallY = 1.85 + field.ballRadius;
        double reactSec = Math.max(0.0, opp.reactionDelayTicks) * SoccerPhysics.TICK_DT;

        for (int t = 1; t <= goalTick; t++) {
            double bu = sc.trajU[t];
            double by = sc.trajY[t];
            double bw = sc.trajW[t];
            if (by > maxBallY) {
                continue;
            }
            // Immediate trap/reflex block matching live SoccerPossessionState.ACQUIRE_RADIUS/HEIGHT.
            if (by <= SoccerPossessionState.ACQUIRE_HEIGHT && Math.hypot(bu - opp.u, bw - opp.w) <= opp.blockRadius) {
                return "BLOCKED_BY_DEFENDER_BODY";
            }
            if (by <= reflexBallY && Math.hypot(bu - opp.u, bw - opp.w) <= 0.72) {
                return "BLOCKED_BY_DEFENDER_BODY";
            }
            double elapsedSec = t * SoccerPhysics.TICK_DT;
            double moveSec = Math.max(0.0, elapsedSec - reactSec);
            double driftSec = Math.min(elapsedSec, reactSec) * 0.55;
            double baseU = opp.u + opp.vu * driftSec;
            double baseW = opp.w + opp.vw * driftSec;
            double du = bu - baseU;
            double dw = bw - baseW;
            double dist = Math.hypot(du, dw);

            double speedFactor = opp.isPlayer ? PLAYER_OUTFIELD_PURSUIT_EFFICIENCY : MAID_OUTFIELD_PURSUIT_EFFICIENCY;
            if (dist > 0.25 && (opp.facingU != 0.0 || opp.facingW != 0.0)) {
                double align = (du * opp.facingU + dw * opp.facingW) / dist;
                if (align < -0.20) {
                    speedFactor *= 0.85;
                }
            }
            double effBlockR = by <= SoccerPossessionState.ACQUIRE_HEIGHT ? Math.min(1.18, opp.blockRadius) : 0.85;
            double reach = opp.maxSpeedMs * speedFactor * moveSec + effBlockR;
            if (dist <= reach) {
                return "INTERCEPTED_BY_DEFENDER";
            }
        }
        return null;
    }

    private static String checkGoalkeeperSave(DefenderSnapshot gk, SoccerFieldSpec field,
                                              double targetGoalU, double impactY, double impactW,
                                              double impactSpeed, int goalTick, Scratch sc) {
        double maxGkY = gk.gkMaxHeight + field.ballRadius;
        double reactSec = Math.max(0.0, gk.reactionDelayTicks) * SoccerPhysics.TICK_DT;
        double lateralEfficiency = gk.isPlayer ? PLAYER_GK_LATERAL_EFFICIENCY : MAID_GK_LATERAL_EFFICIENCY;

        // 1. Direct body/close-range intercept check only along the goalkeeper's immediate plane.
        for (int t = 1; t <= goalTick; t++) {
            double bu = sc.trajU[t];
            double by = sc.trajY[t];
            double bw = sc.trajW[t];
            if (by > maxGkY) {
                continue;
            }
            if (Math.hypot(bu - gk.u, bw - gk.w) <= 0.72) {
                return "BLOCKED_BY_GK_BODY";
            }
            if (Math.abs(bu - gk.u) <= 2.4 && Math.abs(bu - targetGoalU) <= field.penaltyAreaDepth + 0.5) {
                double elapsedSec = t * SoccerPhysics.TICK_DT;
                double moveSec = Math.max(0.0, elapsedSec - reactSec);
                double driftSec = Math.min(elapsedSec, reactSec) * 0.45;
                double baseU = gk.u + gk.vu * driftSec;
                double baseW = gk.w + gk.vw * driftSec;
                double reach = gk.gkLateralSpeedMs * lateralEfficiency * moveSec + Math.min(0.88, gk.gkReachRadius * 0.55);
                if (Math.hypot(bu - baseU, bw - baseW) <= reach) {
                    return "INTERCEPTED_BY_GK";
                }
            }
        }

        // 2. Goal-line dive & vertical save envelope check at goal crossing time.
        if (Math.abs(gk.u - targetGoalU) > field.penaltyAreaDepth + 4.5) {
            return null;
        }
        double elapsedSec = goalTick * SoccerPhysics.TICK_DT;
        double moveSec = Math.max(0.0, elapsedSec - reactSec);
        double driftSec = Math.min(elapsedSec, reactSec) * 0.45;
        double gkU = gk.u + gk.vu * driftSec;
        double gkW = gk.w + gk.vw * driftSec;

        double shiftDist = gk.gkLateralSpeedMs * lateralEfficiency * moveSec;
        double residualW = Math.max(0.0, Math.abs(impactW - gkW) - shiftDist);
        double residualU = Math.max(0.0, Math.abs(targetGoalU - gkU) - (1.25 + shiftDist * 0.45));

        double cornerRatio = Math.min(1.0, Math.abs(impactW) / Math.max(0.5, field.halfGoalWidth));
        double speedExcess = Math.max(0.0, impactSpeed - 17.0);
        double upperFactor = impactY > 1.45 ? Math.min(1.0, (impactY - 1.45) / 1.15) : 0.0;
        double reachShrink = Math.min(0.65, speedExcess * 0.032 + upperFactor * cornerRatio * 0.40);

        double effReach = Math.max(0.55, gk.gkReachRadius - reachShrink);
        double diveExtensionRatio = Math.min(1.0, residualW / Math.max(0.55, gk.gkReachRadius));
        double effHeight = Math.max(1.70, gk.gkMaxHeight - diveExtensionRatio * 0.38);

        if (residualU <= 1.25 && impactY <= effHeight + field.ballRadius && residualW <= effReach) {
            return "SAVEABLE_BY_GK";
        }
        return null;
    }

    private static double clamp01(double v) {
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }
}
