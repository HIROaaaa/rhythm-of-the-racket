package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic goal predictor with reusable simulation scratch storage.
 * Invoked ONCE at the moment of an offensive shot/volley/header/lob/penalty on a bound pitch.
 * Reuses the authoritative {@link SoccerPhysics#stepTick} engine over up to {@link #MAX_SIM_TICKS}
 * ticks (3.5s). Closeups also require clearance from the frame and all other participants.
 */
public final class SoccerGoalPredictor {
    public static final int MAX_SIM_TICKS = 70; // 3.5 seconds
    public static final double MIN_OFFENSIVE_SPEED_MS = 3.2;
    public static final int MIN_GOAL_TICK = 1;
    public static final int MIN_FAST_CLOSE_GOAL_TICK = 1;
    public static final double MIN_DIST_FROM_GOAL_SLOW_SHOT = 0.0;
    public static final double FAST_CLOSE_SHOT_SPEED_MS = 10.0;

    /** Standard Speed II human player sprint speed (m/s). */
    public static final double PLAYER_SPEED_II_SPRINT_MS = 7.86;
    /** Alias preserved for legacy callers. */
    public static final double PLAYER_SPEED_I_SPRINT_MS = PLAYER_SPEED_II_SPRINT_MS;
    public static final double PLAYER_OUTFIELD_REACT_TICKS = 3.0;
    public static final double PLAYER_GK_REACT_TICKS = 3.0;
    public static final double PLAYER_BLOCK_RADIUS = SoccerPossessionState.ACQUIRE_RADIUS + 0.06;
    public static final double PLAYER_BLOCK_HEIGHT = 2.15;
    public static final double PLAYER_GK_LATERAL_SPEED_MS = 6.70;
    public static final double PLAYER_GK_REACH_RADIUS = 2.65;
    public static final double PLAYER_GK_MAX_HEIGHT = 2.45;

    public static final double MAID_BLOCK_RADIUS = SoccerPossessionState.ACQUIRE_RADIUS;
    public static final double MAID_BLOCK_HEIGHT = 1.95;
    public static final double MAID_GK_REACH_RADIUS = 1.40;
    public static final double MAID_GK_MAX_HEIGHT = 2.45;
    public static final double GK_HOLD_CATCH_RADIUS = 1.35;
    public static final double GK_HOLD_CATCH_HEIGHT = 2.30;
    public static final double GK_HOLD_MAX_CATCH_SPEED_MS = 17.0;
    private static final double MAID_OUTFIELD_PURSUIT_EFFICIENCY = 0.85;
    private static final double PLAYER_OUTFIELD_PURSUIT_EFFICIENCY = 0.90;
    private static final double PLAYER_GK_LATERAL_EFFICIENCY = 0.96;

    /** Authoritative 5-tier maid sprint speed caps (m/s), shared 1:1 with SoccerRoleExecutor. */
    public static double maidOutfieldSprintSpeedMs(int difficulty) {
        switch (difficulty) {
            case 0: return 5.40; // EASY
            case 1: return 6.10; // NORMAL
            case 2: return 6.80; // HARD
            case 3: return 7.35; // LUNATIC
            case 4: return 7.85; // GODLIKE (matches Speed II player ~7.86 m/s)
            default: return 6.10;
        }
    }

    public static double maidGkSpeedMs(int difficulty) {
        switch (difficulty) {
            case 0: return 3.40;
            case 2: return 4.30;
            case 3: return 4.75;
            case 4: return 5.20;
            default: return 3.85;
        }
    }

    public static double maidGkDiveReach(int difficulty) {
        switch (difficulty) {
            case 0: return 1.40;
            case 2: return 1.90;
            case 3: return 2.15;
            case 4: return 2.30;
            default: return 1.65;
        }
    }

    public static boolean canHold(double distance, double height, double speed) {
        return distance <= GK_HOLD_CATCH_RADIUS + 1.0e-9 && height <= GK_HOLD_CATCH_HEIGHT
                && speed <= GK_HOLD_MAX_CATCH_SPEED_MS;
    }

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
        public final int recoveryTicks;
        public final int diveCooldownTicks;
        private final boolean reflex;

        public DefenderSnapshot(double u, double y, double w,
                                double vu, double vw,
                                double facingU, double facingW,
                                boolean isGk, boolean isPlayer,
                                double maxSpeedMs, double reactionDelayTicks,
                                double blockRadius, double blockHeight,
                                double gkLateralSpeedMs, double gkReachRadius, double gkMaxHeight) {
            this(u, y, w, vu, vw, facingU, facingW, isGk, isPlayer, maxSpeedMs, reactionDelayTicks,
                    blockRadius, blockHeight, gkLateralSpeedMs, gkReachRadius, gkMaxHeight, 0, 0, false);
        }

        private DefenderSnapshot(double u, double y, double w, double vu, double vw,
                                 double facingU, double facingW, boolean isGk, boolean isPlayer,
                                 double maxSpeedMs, double reactionDelayTicks, double blockRadius, double blockHeight,
                                 double gkLateralSpeedMs, double gkReachRadius, double gkMaxHeight,
                                 int recoveryTicks, int diveCooldownTicks, boolean reflex) {
            this.reflex = reflex;
            this.recoveryTicks = recoveryTicks;
            this.diveCooldownTicks = diveCooldownTicks;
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
                    false, true, PLAYER_SPEED_II_SPRINT_MS, PLAYER_OUTFIELD_REACT_TICKS,
                    PLAYER_BLOCK_RADIUS, PLAYER_BLOCK_HEIGHT,
                    PLAYER_GK_LATERAL_SPEED_MS, PLAYER_GK_REACH_RADIUS, PLAYER_GK_MAX_HEIGHT);
        }

        public static DefenderSnapshot playerGk(double u, double y, double w,
                                                double vu, double vw,
                                                double facingU, double facingW) {
            return new DefenderSnapshot(u, y, w, vu, vw, facingU, facingW,
                    true, true, PLAYER_SPEED_II_SPRINT_MS, PLAYER_GK_REACT_TICKS,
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
                    maxSpeedMs, maidGkDiveReach(difficulty), MAID_GK_MAX_HEIGHT);
        }

        /** Legacy signature. A caller-supplied speed cannot override the match difficulty. */
        public static DefenderSnapshot maidGk(double u, double y, double w,
                                              double vu, double vw,
                                              double facingU, double facingW,
                                              double ignoredLateralSpeedMs, int difficulty) {
            return maidGk(u, y, w, vu, vw, facingU, facingW, difficulty, 0, 0);
        }

        public static DefenderSnapshot maidGk(double u, double y, double w, double vu, double vw,
                                              double facingU, double facingW, int difficulty,
                                              int recoveryTicks, int diveCooldownTicks) {
            return maidGk(u,y,w,vu,vw,facingU,facingW,difficulty,recoveryTicks,diveCooldownTicks,1);
        }

        /** The server samples once on release. Prediction and live interception share this roll. */
        public static DefenderSnapshot maidGk(double u, double y, double w, double vu, double vw,
                                              double facingU, double facingW, int difficulty,
                                              int recoveryTicks, int diveCooldownTicks, double roll) {
            double chance;
            switch (difficulty) {
                case 0: chance = .06; break;
                case 2: chance = .34; break;
                case 3: chance = .55; break;
                case 4: chance = .82; break;
                default: chance = .18;
            }
            boolean reflex = roll < chance;
            double speed = maidGkSpeedMs(difficulty);
            return new DefenderSnapshot(u, y, w, vu, vw, facingU, facingW,
                    true, false, speed, maidGkReactionTicks(difficulty) - (reflex ? .85 : 0),
                    MAID_BLOCK_RADIUS, MAID_BLOCK_HEIGHT, speed, maidGkDiveReach(difficulty) + (reflex ? .18 : 0),
                    MAID_GK_MAX_HEIGHT, recoveryTicks, diveCooldownTicks, reflex);
        }

        public static double maidOutfieldReactionTicks(int difficulty) {
            switch (difficulty) {
                case 0: return 5.5;
                case 2: return 3.6;
                case 3: return 2.8;
                case 4: return 2.2;
                default: return 4.5;
            }
        }

        /** Authoritative 5-tier maid GK dive reaction delay (ticks), shared 1:1 with runtime GK AI. */
        public static double maidGkReactionTicks(int difficulty) {
            switch (difficulty) {
                case 0: return 12;
                case 2: return 7;
                case 3: return 6;
                case 4: return 5;
                default: return 9;
            }
        }
    }

    /**
     * One shot, one lateral movement budget. Live saves and predictions use the same substep
     * clock, so a closeup cannot grant extra reaction time or a second dive.
     */
    public static final class MaidKeeper implements SoccerPhysics.Interceptor {
        private DefenderSnapshot keeper;
        private double direction;
        private double halfGoalWidth;
        private double ticks;
        private double w;
        private boolean saved;
        private boolean diving;
        private boolean lowDrive;
        private double halfLength;
        private double read;
        private double reach;
        private double spin;

        public void start(DefenderSnapshot snapshot, int defendingTeam, SoccerFieldSpec field) {
            halfGoalWidth = field.halfGoalWidth;
            halfLength = field.halfLength;
            keeper = snapshot;
            direction = SoccerFieldSpec.attackSign(-defendingTeam);
            ticks = 0.0;
            spin = 0;
            w = snapshot.w;
            saved = false;
            diving = false;
        }

        public double positionW() { return w; }
        public boolean saved() { return saved; }
        public boolean diving() { return diving; }
        public double reach() { return reach; }

        @Override
        public boolean intercept(SoccerPhysics.BallState ball, double dt) {
            if (ticks == 0) {
                lowDrive = ball.y < 1.05;
                // A long sight line allows early footwork. Ramp up across the midfield strip.
                double distance = halfLength - direction * ball.u + Math.abs(ball.vu) * dt;
                double depth = Math.min(1, Math.max(0, (distance - halfLength * .87) / (halfLength * .13)));
                read = depth * (keeper.reflex ? 1 : .2)
                        * Math.min(1, Math.max(0, (keeper.gkLateralSpeedMs - 3.4) / 1.8));
            }
            spin = Math.max(spin, Math.abs(ball.wy));
            ticks += dt / SoccerPhysics.TICK_DT;
            if (ticks < keeper.recoveryTicks || ball.vu * direction <= 0.6) return false;
            double du = keeper.u - ball.u;
            double activeTicks = ticks - Math.max(keeper.reactionDelayTicks - read * 1.8, keeper.recoveryTicks);
            double timeToCross = du / ball.vu;
            if (activeTicks > 0.0 && timeToCross >= 0.0) {
                double interceptW = ball.w + ball.vw * Math.max(0.0, du / ball.vu);
                interceptW = Math.max(-halfGoalWidth, Math.min(halfGoalWidth, interceptW));
                double step = keeper.gkLateralSpeedMs * Math.min(dt, activeTicks * SoccerPhysics.TICK_DT);
                // Shuffle after the initial push. A long flight or a slow roller allows another full stride.
                if (activeTicks > 2 && activeTicks < 8 && ball.speed() > GK_HOLD_MAX_CATCH_SPEED_MS) step *= .28 + .72 * read;
                double gap = Math.abs(interceptW - w);
                if (ticks >= keeper.diveCooldownTicks && timeToCross <= 3.5 * SoccerPhysics.TICK_DT
                        && Math.abs(ball.w + ball.vw * timeToCross) <= halfGoalWidth + .3
                        && (gap > .8 || ball.y > MAID_BLOCK_HEIGHT)
                        && gap <= keeper.gkReachRadius + .5 + keeper.gkLateralSpeedMs * timeToCross
                        && ball.y + ball.vy * timeToCross <= keeper.gkMaxHeight + .2) {
                    diving = true;
                }
                w += Math.max(-step, Math.min(step, interceptW - w));
            }
            if (Math.abs(du) > 2.0 || ball.y > keeper.gkMaxHeight) return false;
            double distance = Math.hypot(du, ball.w - w);
            double speed = ball.speed();
            // The stationary body can block a point-blank strike before a conscious dive.
            reach = ball.y <= MAID_BLOCK_HEIGHT ? 0.50 : 0.0;
            // Before a full stride is possible, a quick foot can still turn away a low drive.
            if (lowDrive && keeper.reflex && activeTicks < 0 && ticks >= keeper.diveCooldownTicks && ticks >= 1.25
                    && speed > GK_HOLD_MAX_CATCH_SPEED_MS && ball.y < 1.05) {
                reach = .93;
                if (distance <= reach && Math.abs(ball.w - w) > .5) diving = true;
            }
            if (canHold(distance, ball.y, speed)) {
                reach = GK_HOLD_CATCH_RADIUS + 1.0e-9;
                saved = true;
                return true;
            } else if (activeTicks >= 0.0 && ticks >= keeper.diveCooldownTicks) {
                double paceLoss = Math.min(0.50, Math.max(0.0, speed - 18.0) * 0.025);
                double stretch = Math.max(0.0, ball.y - 1.35) * 0.85;
                // Late curvature and an extended
                // lateral stride reduce the remaining arm span.
                double widthScale = Math.min(1, halfGoalWidth / 3.4);
                double radius = keeper.gkReachRadius * widthScale - paceLoss
                        - Math.min(.06, Math.max(0, activeTicks - 3) * .04) - spin * .029;
                reach = Math.max(reach, Math.sqrt(Math.max(0.0, Math.max(0, radius) * Math.max(0, radius) - stretch * stretch)));
                // Commit on a reachable line, including a fingertip miss. A fresh shot sees the recovery window.
                double lateral = Math.abs(ball.w - w);
                if ((lateral > 0.82 || ball.y > MAID_BLOCK_HEIGHT)
                        && lateral <= keeper.gkReachRadius + 0.5
                        && (speed > GK_HOLD_MAX_CATCH_SPEED_MS || distance <= reach)) {
                    diving = true;
                }
            }
            saved = reach > 0.0 && distance <= reach;
            return saved;
        }
    }

    /** Deterministic outcome of a single post-kick guaranteed-goal evaluation. */
    public static final class PredictionResult {
        public final boolean willScore;
        public final boolean eligibleForCloseup;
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
            this(willScore, goalTick, scoringTeam, impactU, impactY, impactW, postDeflected, groundBounced, reason, false);
        }

        private PredictionResult(boolean willScore, int goalTick, int scoringTeam,
                                 double impactU, double impactY, double impactW,
                                 boolean postDeflected, boolean groundBounced, String reason, boolean eligible) {
            this.eligibleForCloseup = eligible;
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
        final MaidKeeper keeper = new MaidKeeper();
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

        MaidKeeper maid = null;
        if (opponents != null) {
            for (int i = 0; i < opponents.size(); i++) {
                DefenderSnapshot defender = opponents.get(i);
                if (defender != null && defender.isGk && !defender.isPlayer) {
                    maid = sc.keeper;
                    maid.start(defender, -attackingTeam, field);
                    break;
                }
            }
        }
        sc.copyFrom(postKickState);
        sc.simCopy.clampKickSpeedAndSpin();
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
            SoccerPhysics.stepTickScaled(sc.simCopy, field, true, true, 1.0, sc.events, sc.physScratch, maid);
            if (maid != null && maid.saved()) return PredictionResult.rejected("BLOCKED_BY_GK");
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
        if (goalTick < MIN_GOAL_TICK) {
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
                    if (!opp.isPlayer) continue;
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

        double clearance = field.postRadius + field.ballRadius + .22;
        boolean eligible = !postDeflected && !groundBounced
                && Math.max(Math.abs(impactW), Math.abs(goalEventW)) <= field.halfGoalWidth - clearance
                && Math.max(impactY, goalEventY) <= field.goalHeight - clearance
                && clearCorridor(opponents, field, sc, goalTick);
        return new PredictionResult(true, goalTick, scoredTeam,
                impactU, impactY, impactW, postDeflected, groundBounced, "GUARANTEED_GOAL", eligible);
    }

    // Test the whole swept segment, including a possible immediate reaction by a teammate.
    private static boolean clearCorridor(List<DefenderSnapshot> actors, SoccerFieldSpec field, Scratch sc, int end) {
        if (actors == null) return true;
        for (DefenderSnapshot a : actors) {
            if (a == null) continue;
            double radius = a.isGk ? Math.max(a.gkReachRadius, GK_HOLD_CATCH_RADIUS) : a.blockRadius;
            double ceiling = a.y + Math.max(2.35, a.isGk ? a.gkMaxHeight : a.blockHeight) + field.ballRadius;
            for (int t = 1; t <= end; t++) {
                if (Math.min(sc.trajY[t-1], sc.trajY[t]) > ceiling) continue;
                double du = sc.trajU[t] - sc.trajU[t-1], dw = sc.trajW[t] - sc.trajW[t-1];
                double u = a.u - sc.trajU[t-1], w = a.w - sc.trajW[t-1];
                double f = clamp01((u * du + w * dw) / Math.max(1.0e-8, du * du + dw * dw));
                double travel = Math.max(a.maxSpeedMs, Math.hypot(a.vu, a.vw)) * t * SoccerPhysics.TICK_DT;
                if (Math.hypot(u - du * f, w - dw * f) <= radius + travel + .06) return false;
            }
        }
        return true;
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
        double lateralEfficiency = PLAYER_GK_LATERAL_EFFICIENCY;
        int defTeam = targetGoalU >= 0.0 ? SoccerFieldSpec.TEAM_BLUE : SoccerFieldSpec.TEAM_RED;

        // 1. Direct body, small-box GK_HOLD catch, and close-range diving intercept along the ball path.
        for (int t = 1; t <= goalTick; t++) {
            double bu = sc.trajU[t];
            double by = sc.trajY[t];
            double bw = sc.trajW[t];
            double bSpd = sc.trajSpeed[t];
            if (by > maxGkY) {
                continue;
            }
            if (Math.hypot(bu - gk.u, bw - gk.w) <= 0.88) {
                return "BLOCKED_BY_GK";
            }
            double elapsedSec = t * SoccerPhysics.TICK_DT;
            double moveSec = Math.max(0.0, elapsedSec - reactSec);
            double driftSec = Math.min(elapsedSec, reactSec) * 0.55;
            double baseU = gk.u + gk.vu * driftSec;
            double baseW = gk.w + gk.vw * driftSec;
            double moveDist = gk.gkLateralSpeedMs * lateralEfficiency * moveSec;

            if (field.isInsideOwnGoalBox(bu, bw, defTeam)
                    && canHold(Math.hypot(bu - baseU, bw - baseW) - moveDist, by, bSpd)) {
                return "BLOCKED_BY_GK";
            }

            if (Math.abs(bu - gk.u) <= 2.6 && Math.abs(bu - targetGoalU) <= field.penaltyAreaDepth + 0.8) {
                double reach = moveDist + Math.min(1.25, gk.gkReachRadius * 0.55);
                if (Math.hypot(bu - baseU, bw - baseW) <= reach) {
                    return "BLOCKED_BY_GK";
                }
            }
        }

        // 2. Goal-line run + real lateral dive envelope check at goal crossing time (1:1 with runtime dive).
        if (Math.abs(gk.u - targetGoalU) > field.penaltyAreaDepth + 4.5) {
            return null;
        }
        double elapsedSec = goalTick * SoccerPhysics.TICK_DT;
        double moveSec = Math.max(0.0, elapsedSec - reactSec);
        double driftSec = Math.min(elapsedSec, reactSec) * 0.55;
        double gkU = gk.u + gk.vu * driftSec;
        double gkW = gk.w + gk.vw * driftSec;

        double shiftDist = gk.gkLateralSpeedMs * lateralEfficiency * moveSec;
        double residualW = Math.max(0.0, Math.abs(impactW - gkW) - shiftDist);
        double residualU = Math.max(0.0, Math.abs(targetGoalU - gkU) - (1.60 + shiftDist * 0.50));

        // 2D dive reach envelope combining horizontal lunge & upper-corner stretch height.
        double vertStretch = Math.max(0.0, impactY - 1.25);
        double diveDist = Math.hypot(residualW, vertStretch * 0.85);
        double speedBonusMargin = impactSpeed > 26.0 ? Math.min(0.16, (impactSpeed - 26.0) * 0.02) : 0.0;
        double effectiveDiveReach = Math.max(0.85, gk.gkReachRadius + 0.12 - speedBonusMargin);

        if (residualU <= 1.60 && impactY <= maxGkY && diveDist <= effectiveDiveReach) {
            return "BLOCKED_BY_GK";
        }
        return null;
    }

    private static double clamp01(double v) {
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }
}
