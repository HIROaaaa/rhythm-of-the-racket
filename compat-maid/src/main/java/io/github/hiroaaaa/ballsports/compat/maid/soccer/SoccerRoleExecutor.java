package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.ExecutionOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.KickIntent;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TeamPhase;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;

import java.util.List;
import java.util.UUID;

/**
 * Layer 2 Role Execution Engine for GK / DF / LDF / RDF / LMF / RMF / FW / LFW / RFW
 * (pure Java 8, zero MC/TLM imports).
 * Implements:
 * - Explicit real horizontal speed hard caps (jog 3.4..4.2 m/s; sprint 4.6..5.6 m/s < Speed I player 6.7 m/s)
 * - Jockey defense standoff (1.8..2.4m between carrier and own goal) & difficulty-scaled tackles
 * - PendingPass reception interception & non-designated teammate yielding
 * - Anti-solo-dribble timer (2.0..2.8s) & multi-agent passing (maid<->maid + maid<->player, crosses, through-balls, back-passes)
 * - SoccerPhysics-calibrated pass charge & lead-time solver
 */
public final class SoccerRoleExecutor {
    public static final double FW_SHOOT_RANGE = 17.0;
    public static final double FW_5V5_SHOOT_RANGE = 21.0;
    public static final double GK_SAVE_REACH_MAX = 2.15;
    public static final double GK_BASE_SAVE_HEIGHT = 2.35;

    /** Explicit horizontal speed caps (m/s), tuned to match Speed I human players (~6.7 m/s). */
    public static final double SPEED_I_PLAYER_SPRINT_MS = 6.70;
    public static final double JOG_HOLD_SPEED_MS = 4.40;
    public static final double JOG_RECOVERY_SPEED_MS = 5.10;
    public static final double CARRY_SHIELD_SPEED_MS = 5.00;
    public static final double CARRY_ADVANCE_SPEED_MS = 5.50;
    public static final double GK_POSITION_SPEED_MS = 4.80;

    public static final double JOCKEY_MIN_DIST = 1.80;
    public static final double JOCKEY_TARGET_DIST = 2.10;
    public static final double JOCKEY_MAX_DIST = 2.40;
    public static final int TACKLE_WINDUP_TICKS = 10;
    public static final int TACKLE_MISS_PAUSE_TICKS = 15;
    public static final int TEAM_TACKLE_STAGGER_TICKS = 22;

    public static final int SETTLE_TICKS_NORMAL = 16;
    public static final int SETTLE_TICKS_PRESSED = 10;
    /** Force passing decision after ~2.4s of solo carrying (within 2.0..2.8s) unless clear 1v1 breakaway. */
    public static final int MAX_SOLO_CARRY_TICKS = 48;
    public static final int PRESSED_PASS_CARRY_TICKS = 26;
    public static final double FRONTAL_PRESSURE_DIST = 3.6;

    private SoccerRoleExecutor() {
    }

    /** Difficulty-tiered sprint hard cap in [5.70 .. 6.75] m/s matching Speed I players (~6.7 m/s). */
    public static double maxSprintSpeedMs(int difficulty) {
        switch (difficulty) {
            case 0: return 5.70; // EASY
            case 1: return 6.00; // NORMAL
            case 2: return 6.25; // HARD
            case 3: return 6.50; // LUNATIC
            case 4: return 6.75; // GODLIKE
            default: return 6.00;
        }
    }

    /** Difficulty-tiered GK lateral shift / save lunge hard cap in [4.80 .. 5.80] m/s. */
    public static double maxGkSpeedMs(int difficulty) {
        switch (difficulty) {
            case 0: return 4.80;
            case 1: return 5.05;
            case 2: return 5.30;
            case 3: return 5.55;
            case 4: return 5.80;
            default: return 5.05;
        }
    }

    /** Converts a desired m/s speed cap to a Minecraft PathNavigation speed multiplier (capped by enforceSpeedCap). */
    public static double navSpeedMultiplierFor(double maxSpeedMs) {
        return clamp(maxSpeedMs / 4.25, 0.90, 1.65);
    }

    /** Clamps a horizontal velocity (m/s) strictly within maxSpeedMs and stores into out[0..1]. */
    public static boolean clampHorizontalVelocity(double vx, double vz, double maxSpeedMs, double[] out) {
        double safeCap = Math.max(0.1, maxSpeedMs);
        double mag = Math.hypot(vx, vz);
        if (mag <= safeCap) {
            out[0] = vx;
            out[1] = vz;
            return false;
        }
        double scale = safeCap / mag;
        out[0] = vx * scale;
        out[1] = vz * scale;
        return true;
    }

    /** Per-maid tackle cooldown (40..60 ticks) calibrated by scoreboard difficulty (0..4). */
    public static int tackleCooldownForDifficulty(int difficulty) {
        switch (difficulty) {
            case 0: return 60; // EASY
            case 2: return 46; // HARD
            case 3: return 42; // LUNATIC
            case 4: return 40; // GODLIKE
            default: return 52; // NORMAL
        }
    }

    /** Difficulty skill factor used for shooting and GK diving saves. */
    public static double skillForDifficulty(int difficulty) {
        switch (difficulty) {
            case 0: return 0.45;
            case 2: return 0.70;
            case 3: return 0.78;
            case 4: return 0.84;
            default: return 0.60;
        }
    }

    /** Infers discrete difficulty index (0..4) from skillFactor for legacy overloads. */
    public static int difficultyFromSkill(double skillFactor) {
        if (skillFactor <= 0.50) return 0;
        if (skillFactor <= 0.65) return 1;
        if (skillFactor <= 0.74) return 2;
        if (skillFactor <= 0.81) return 3;
        return 4;
    }

    /**
     * Computes exact rolling travel distance (m) on soccer turf from initial speed v0 down to arrivalSpeed
     * using SoccerPhysics's real GROUND_ROLL_DECEL (3.1) and GROUND_ROLL_DRAG (0.24) coefficients.
     */
    public static double turfRollDistance(double v0, double arrivalSpeed) {
        double vEnd = Math.max(0.0, arrivalSpeed);
        if (v0 <= vEnd) {
            return 0.0;
        }
        double a = SoccerPhysics.GROUND_ROLL_DECEL;
        double b = SoccerPhysics.GROUND_ROLL_DRAG;
        return ((v0 - vEnd) - (a / b) * Math.log((a + b * v0) / (a + b * vEnd))) / b;
    }

    /**
     * Solves pass charge [0.06..0.98] so a ground pass travels {@code distance} meters on turf and
     * arrives at {@code arrivalSpeedMs} (e.g. 2.6 m/s to feet, 4.0 m/s for through-ball lead).
     */
    public static float computePassCharge(double distance, double arrivalSpeedMs) {
        double targetDist = Math.max(0.5, distance);
        double vMin = SoccerPossessionState.PASS_MIN_SPEED;
        double vMax = SoccerPossessionState.PASS_MAX_SPEED;
        // Account for slight initial airborne hop (~0.6m..1.6m) before rolling on turf.
        double rollTarget = Math.max(0.0, targetDist - Math.min(1.6, targetDist * 0.08));
        if (turfRollDistance(vMin, arrivalSpeedMs) >= rollTarget) {
            return 0.08F;
        }
        if (turfRollDistance(vMax, arrivalSpeedMs) <= rollTarget) {
            return 0.98F;
        }
        double lo = vMin;
        double hi = vMax;
        for (int it = 0; it < 10; it++) {
            double mid = (lo + hi) * 0.5;
            if (turfRollDistance(mid, arrivalSpeedMs) < rollTarget) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        double v0 = (lo + hi) * 0.5;
        return (float) clamp((v0 - vMin) / (vMax - vMin), 0.08, 0.98);
    }

    /** Estimates pass travel time in seconds for receiver velocity lead calculations. */
    public static double estimatePassTravelTimeSec(double distance, float charge, double arrivalSpeedMs) {
        double v0 = SoccerPossessionState.PASS_MIN_SPEED
                + (SoccerPossessionState.PASS_MAX_SPEED - SoccerPossessionState.PASS_MIN_SPEED) * clamp(charge, 0.0, 1.0);
        double avgSpeed = Math.max(3.0, 0.5 * (v0 + Math.max(1.5, arrivalSpeedMs)));
        return clamp(distance / avgSpeed, 0.12, 1.15);
    }

    /** Realistic tackle success probability heavily reduced by sneak shielding or recent cutbacks. */
    public static boolean evaluateTackleSuccess(int difficulty, boolean carrierSneaking,
                                                boolean carrierCutbackProtected, double roll01) {
        double base;
        switch (difficulty) {
            case 0: base = 0.28; break;
            case 2: base = 0.52; break;
            case 3: base = 0.64; break;
            case 4: base = 0.74; break;
            default: base = 0.40; break;
        }
        if (carrierSneaking) {
            base *= 0.35;
        }
        if (carrierCutbackProtected) {
            base *= 0.25;
        }
        return roll01 < clamp(base, 0.05, 0.80);
    }

    /** Evaluates whether a diving/blocking GK successfully reaches and saves an incoming shot. */
    public static boolean evaluateGkSaveSuccess(double lateralOffset, double ballHeight,
                                                double incomingSpeed, double skillFactor,
                                                double roll01) {
        if (lateralOffset > GK_SAVE_REACH_MAX || ballHeight > GK_BASE_SAVE_HEIGHT) {
            return false;
        }
        double distPenalty = Math.min(0.48, lateralOffset * 0.24);
        double speedPenalty = incomingSpeed > 18.0 ? Math.min(0.32, (incomingSpeed - 18.0) * 0.022) : 0.0;
        double heightPenalty = ballHeight > 1.45 ? 0.16 : 0.0;
        double chance = clamp(skillFactor - distPenalty - speedPenalty - heightPenalty, 0.12, 0.84);
        return roll01 < chance;
    }

    /** Predicts lateral W coordinate where the ball crosses targetGoalU, or NaN if heading away. */
    public static double predictGoalLineW(BallSnapshot ball, double targetGoalU, double halfWidth) {
        double du = targetGoalU - ball.u;
        if (du * ball.vu <= 0.05) {
            return Double.NaN;
        }
        double t = du / ball.vu;
        if (t < 0.0 || t > 1.8) {
            return Double.NaN;
        }
        double w = ball.w + ball.vw * t;
        return clamp(w, -halfWidth, halfWidth);
    }

    /** Returns true if no opposing outfield player sits close to the straight pass line segment. */
    public static boolean hasClearPassLane(int myTeam, double x0, double z0, double x1, double z1,
                                           double minClearance, List<AgentSnapshot> agents) {
        double dx = x1 - x0;
        double dz = z1 - z0;
        double lenSq = dx * dx + dz * dz;
        if (lenSq < 1.0e-4) {
            return true;
        }
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == myTeam) {
                continue;
            }
            double t = clamp(((a.u - x0) * dx + (a.w - z0) * dz) / lenSq, 0.0, 1.0);
            if (t < 0.08 || t > 0.92) {
                continue;
            }
            double px = x0 + dx * t;
            double pz = z0 + dz * t;
            if (Math.hypot(a.u - px, a.w - pz) < minClearance) {
                return false;
            }
        }
        return true;
    }

    private static final class PassCandidate {
        final AgentSnapshot target;
        final double leadU;
        final double leadW;
        final double score;
        final boolean throughBall;
        final boolean boxCross;
        final boolean backPass;
        final float charge;

        PassCandidate(AgentSnapshot target, double leadU, double leadW, double score,
                      boolean throughBall, boolean boxCross, boolean backPass, float charge) {
            this.target = target;
            this.leadU = leadU;
            this.leadW = leadW;
            this.score = score;
            this.throughBall = throughBall;
            this.boxCross = boxCross;
            this.backPass = backPass;
            this.charge = charge;
        }
    }

    /** Backwards-compatible overload (already settled, no forced clearance). */
    public static ExecutionOrder decide(AgentSnapshot self, TacticalOrder order,
                                        SoccerFieldSpec field, BallSnapshot ball,
                                        List<AgentSnapshot> agents,
                                        UUID requestedPassCaller,
                                        AgentSnapshot oneTwoTarget,
                                        double skillFactor) {
        return decide(self, order, field, ball, agents, requestedPassCaller, oneTwoTarget,
                skillFactor, SETTLE_TICKS_NORMAL, false, true);
    }

    public static ExecutionOrder decide(AgentSnapshot self, TacticalOrder order,
                                        SoccerFieldSpec field, BallSnapshot ball,
                                        List<AgentSnapshot> agents,
                                        UUID requestedPassCaller,
                                        AgentSnapshot oneTwoTarget,
                                        double skillFactor,
                                        int heldTicks,
                                        boolean forceClearance,
                                        boolean canTackleNow) {
        return decide(self, order, field, ball, agents, requestedPassCaller, oneTwoTarget,
                difficultyFromSkill(skillFactor), skillFactor, heldTicks, forceClearance, canTackleNow);
    }

    public static ExecutionOrder decide(AgentSnapshot self, TacticalOrder order,
                                        SoccerFieldSpec field, BallSnapshot ball,
                                        List<AgentSnapshot> agents,
                                        UUID requestedPassCaller,
                                        AgentSnapshot oneTwoTarget,
                                        int difficulty,
                                        double skillFactor,
                                        int heldTicks,
                                        boolean forceClearance,
                                        boolean canTackleNow) {
        double attackDir = self.team == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
        double ownGoalU = -attackDir * field.halfLength;
        double oppGoalU = attackDir * field.halfLength;
        boolean hasBall = self.id.equals(ball.carrierId);
        double sprintCap = maxSprintSpeedMs(difficulty);
        double gkCap = maxGkSpeedMs(difficulty);

        if (hasBall && forceClearance) {
            // Break close-range stalemate decisively toward the open sideline / downfield!
            double clearW = self.w >= 0.0 ? -0.65 : 0.65;
            return makeOrder(self.u + attackDir * 2.5, self.w + clearW * 3.0, CARRY_ADVANCE_SPEED_MS,
                    false, false, KickIntent.CLEAR, attackDir, clearW, 0.72F, -6.0, false, false, null, 0, 0);
        }

        // Designated PendingPass receiver sprints directly to intercept/trap the incoming pass!
        if (!hasBall && order != null && order.isPendingPassReceiver && !self.role.isGoalkeeper()) {
            double ballDist = Math.hypot(ball.u - self.u, ball.w - self.w);
            double destU = ballDist <= 3.6 ? (ball.u + ball.vu * 0.08) : order.pendingPassTargetU;
            double destW = ballDist <= 3.6 ? (ball.w + ball.vw * 0.08) : order.pendingPassTargetW;
            return makeOrder(destU, destW, sprintCap, true, false,
                    KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false, null, 0, 0);
        }

        // Non-designated teammates yield while a teammate's PendingPass is in flight (never steal!).
        if (!hasBall && order != null && order.yieldToPendingPass && !self.role.isGoalkeeper()) {
            double speedCap = order.giveAndGoRunner ? sprintCap * 0.92 : JOG_HOLD_SPEED_MS;
            return makeOrder(order.anchorU, order.anchorW, speedCap, order.giveAndGoRunner, false,
                    KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false, null, 0, 0);
        }

        if (self.role.isGoalkeeper()) {
            return decideGk(self, order, field, ball, agents, ownGoalU, attackDir, hasBall,
                    requestedPassCaller, heldTicks, gkCap);
        }
        if (self.role.isDefender()) {
            return decideDf(self, order, field, ball, agents, ownGoalU, oppGoalU, attackDir, hasBall,
                    requestedPassCaller, oneTwoTarget, heldTicks, canTackleNow, sprintCap);
        }
        return decideAttackingOutfield(self, order, field, ball, agents, ownGoalU, oppGoalU, attackDir, hasBall,
                requestedPassCaller, oneTwoTarget, skillFactor, heldTicks, canTackleNow, sprintCap);
    }

    private static ExecutionOrder makeOrder(double moveU, double moveW, double maxSpeedMs,
                                            boolean sprint, boolean shield,
                                            KickIntent kickIntent, double aimU, double aimW,
                                            float kickCharge, double kickPitchDeg,
                                            boolean attemptSteal, boolean attemptGkSave,
                                            UUID passTargetId, double passTargetU, double passTargetW) {
        return new ExecutionOrder(
                moveU, moveW, navSpeedMultiplierFor(maxSpeedMs), maxSpeedMs,
                sprint, shield, kickIntent, aimU, aimW,
                kickCharge, kickPitchDeg, attemptSteal, attemptGkSave,
                passTargetId, passTargetU, passTargetW);
    }

    private static ExecutionOrder makePassOrder(AgentSnapshot self, PassCandidate cand, boolean throughOverride) {
        KickIntent intent = (throughOverride || cand.throughBall) ? KickIntent.THROUGH_PASS : KickIntent.PASS;
        return makeOrder(self.u, self.w, CARRY_SHIELD_SPEED_MS, false, false,
                intent, cand.leadU - self.u, cand.leadW - self.w, cand.charge, 2.0,
                false, false, cand.target.id, cand.leadU, cand.leadW);
    }

    private static ExecutionOrder settleCarryOrder(AgentSnapshot self, List<AgentSnapshot> agents,
                                                   double attackDir, double oppGoalU) {
        // Carry gently away from the nearest opponent while lifting head to scan lanes.
        double avoidU = attackDir * 1.6;
        double avoidW = -self.w * 0.15;
        double bestOppDist = 99.0;
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == self.team) continue;
            double d = Math.hypot(a.u - self.u, a.w - self.w);
            if (d < bestOppDist) {
                bestOppDist = d;
                if (d > 0.1 && d < 3.6) {
                    avoidU = (self.u - a.u) / d * 1.6 + attackDir * 0.6;
                    avoidW = (self.w - a.w) / d * 1.6;
                }
            }
        }
        return makeOrder(self.u + avoidU, self.w + avoidW, CARRY_SHIELD_SPEED_MS, false, true,
                KickIntent.NONE, oppGoalU - self.u, -self.w * 0.25, 0.0F, 0.0, false, false, null, 0, 0);
    }

    private static boolean needsSettleHold(AgentSnapshot self, List<AgentSnapshot> agents, int heldTicks) {
        double oppDist = nearestOpponentDist(self.team, self.u, self.w, agents);
        int targetHold = oppDist < 2.8 ? SETTLE_TICKS_PRESSED : SETTLE_TICKS_NORMAL;
        return heldTicks < targetHold;
    }

    private static boolean isFrontallyPressed(AgentSnapshot self, List<AgentSnapshot> agents, double attackDir) {
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == self.team || a.role.isGoalkeeper()) {
                continue;
            }
            double dist = Math.hypot(a.u - self.u, a.w - self.w);
            double ahead = (a.u - self.u) * attackDir;
            if (dist <= FRONTAL_PRESSURE_DIST && ahead > -0.8) {
                return true;
            }
        }
        return false;
    }

    private static boolean isClearBreakaway(AgentSnapshot self, SoccerFieldSpec field,
                                            List<AgentSnapshot> agents, double oppGoalU, double attackDir) {
        double distToGoal = (oppGoalU - self.u) * attackDir;
        double shootRange = field.is5v5() ? FW_5V5_SHOOT_RANGE : FW_SHOOT_RANGE;
        if (distToGoal > shootRange + 5.0 || distToGoal < 0.0) {
            return false;
        }
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == self.team || a.role.isGoalkeeper()) {
                continue;
            }
            double oppAhead = (a.u - self.u) * attackDir;
            if (oppAhead > -1.0 && Math.abs(a.w - self.w) < 4.5) {
                return false;
            }
        }
        return true;
    }

    private static ExecutionOrder decideGk(AgentSnapshot self, TacticalOrder order,
                                           SoccerFieldSpec field, BallSnapshot ball,
                                           List<AgentSnapshot> agents,
                                           double ownGoalU, double attackDir,
                                           boolean hasBall, UUID requestedPassCaller,
                                           int heldTicks, double gkCap) {
        if (hasBall) {
            if (needsSettleHold(self, agents, heldTicks)) {
                return makeOrder(self.u, self.w, GK_POSITION_SPEED_MS, false, true,
                        KickIntent.NONE, attackDir, 0.0, 0.0F, 0.0, false, false, null, 0, 0);
            }
            PassCandidate outlet = evaluateBestPass(self, field, agents, requestedPassCaller, attackDir, true, true);
            if (outlet != null) {
                return makePassOrder(self, outlet, false);
            }
            return makeOrder(self.u, self.w, GK_POSITION_SPEED_MS, false, false,
                    KickIntent.CLEAR, attackDir, self.w >= 0 ? -0.45 : 0.45, 0.65F, -6.0, false, false, null, 0, 0);
        }

        double predW = predictGoalLineW(ball, ownGoalU + attackDir * 0.9, field.halfGoalWidth * 0.90);
        double anchorU = order != null ? order.anchorU : ownGoalU + attackDir * 1.2;
        double targetW = Double.isNaN(predW)
                ? (order != null ? order.anchorW : clamp(ball.w * 0.5, -field.halfGoalWidth * 0.78, field.halfGoalWidth * 0.78))
                : predW;
        double ballDist = Math.hypot(ball.u - self.u, ball.w - self.w);
        double ballHorizSpd = Math.hypot(ball.vu, ball.vw);
        boolean shotIncoming = ((ownGoalU - ball.u) * ball.vu > 0.0) && ballHorizSpd > 6.0
                && Math.abs(ball.u - ownGoalU) < field.penaltyAreaDepth + 7.5;
        boolean attemptSave = shotIncoming && ballDist <= GK_SAVE_REACH_MAX + 0.5;
        return makeOrder(anchorU, targetW, shotIncoming ? gkCap : GK_POSITION_SPEED_MS,
                shotIncoming, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                0.0F, 0.0, false, attemptSave, null, 0, 0);
    }

    private static ExecutionOrder decideDf(AgentSnapshot self, TacticalOrder order,
                                           SoccerFieldSpec field, BallSnapshot ball,
                                           List<AgentSnapshot> agents,
                                           double ownGoalU, double oppGoalU, double attackDir,
                                           boolean hasBall, UUID requestedPassCaller,
                                           AgentSnapshot oneTwoTarget,
                                           int heldTicks, boolean canTackleNow, double sprintCap) {
        if (hasBall) {
            if (oneTwoTarget != null) {
                PassCandidate cand = buildDirectPass(self, oneTwoTarget, field, attackDir, true);
                return makePassOrder(self, cand, true);
            }
            if (needsSettleHold(self, agents, heldTicks)) {
                return settleCarryOrder(self, agents, attackDir, oppGoalU);
            }
            PassCandidate outlet = evaluateBestPass(self, field, agents, requestedPassCaller, attackDir, true, true);
            if (outlet != null) {
                return makePassOrder(self, outlet, false);
            }
            return makeOrder(self.u + attackDir * 2.0, self.w, CARRY_ADVANCE_SPEED_MS, false, false,
                    KickIntent.CLEAR, attackDir, self.w >= 0 ? 0.45 : -0.45, 0.68F, -7.0, false, false, null, 0, 0);
        }

        if (order != null && order.primaryPresser) {
            return buildJockeyOrPressOrder(self, ball, ownGoalU, oppGoalU, sprintCap, canTackleNow);
        }
        double targetU = order != null ? order.anchorU : self.u;
        double targetW = order != null ? order.anchorW : self.w;
        double moveDist = Math.hypot(targetU - self.u, targetW - self.w);
        double jogSpeed = moveDist > 5.5 ? JOG_RECOVERY_SPEED_MS : JOG_HOLD_SPEED_MS;
        return makeOrder(targetU, targetW, jogSpeed,
                false, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                0.0F, 0.0, false, false, null, 0, 0);
    }

    private static ExecutionOrder decideAttackingOutfield(AgentSnapshot self, TacticalOrder order,
                                                          SoccerFieldSpec field, BallSnapshot ball,
                                                          List<AgentSnapshot> agents,
                                                          double ownGoalU, double oppGoalU, double attackDir,
                                                          boolean hasBall, UUID requestedPassCaller,
                                                          AgentSnapshot oneTwoTarget,
                                                          double skillFactor,
                                                          int heldTicks, boolean canTackleNow, double sprintCap) {
        if (hasBall) {
            // Priority 1: execute one-two return through-ball immediately when passer breaks into open space.
            if (oneTwoTarget != null) {
                PassCandidate cand = buildDirectPass(self, oneTwoTarget, field, attackDir, true);
                return makePassOrder(self, cand, true);
            }

            // Priority 2: honor player's explicit call-for-pass when caller is reachable.
            if (requestedPassCaller != null) {
                AgentSnapshot caller = findAgent(agents, requestedPassCaller);
                if (caller != null && caller.team == self.team && !caller.id.equals(self.id)) {
                    double dist = Math.hypot(caller.u - self.u, caller.w - self.w);
                    if (dist >= 2.2 && dist <= 42.0) {
                        boolean through = (caller.u - self.u) * attackDir > 2.5;
                        PassCandidate cand = buildDirectPass(self, caller, field, attackDir, through);
                        return makePassOrder(self, cand, through);
                    }
                }
            }

            // Settle -> look up -> decide rhythm (no blind 1-tick kick!).
            if (needsSettleHold(self, agents, heldTicks)) {
                return settleCarryOrder(self, agents, attackDir, oppGoalU);
            }

            boolean breakaway = isClearBreakaway(self, field, agents, oppGoalU, attackDir);
            boolean frontPressed = isFrontallyPressed(self, agents, attackDir);
            boolean mustPass = !breakaway
                    && (heldTicks >= MAX_SOLO_CARRY_TICKS
                    || (frontPressed && heldTicks >= PRESSED_PASS_CARRY_TICKS));

            PassCandidate bestPass = evaluateBestPass(self, field, agents, null, attackDir, true, mustPass || frontPressed);

            // Priority 3: Wing cutback / box cross when driving wide in final third with open box runner.
            if (bestPass != null && bestPass.boxCross) {
                return makePassOrder(self, bestPass, false);
            }

            // Priority 4: Proactive link-up pass (human teammate OR well-placed open maid teammate).
            if (bestPass != null && !bestPass.backPass) {
                double forwardGain = (bestPass.target.u - self.u) * attackDir;
                if (mustPass
                        || bestPass.target.playerControlled
                        || forwardGain > 2.8
                        || bestPass.score >= 9.0) {
                    return makePassOrder(self, bestPass, false);
                }
            }

            // Priority 5: Shoot at far corner once in range (scaled by difficulty tier without changing speed caps).
            int difficulty = difficultyFromSkill(skillFactor);
            double baseRange = field.is5v5() ? FW_5V5_SHOOT_RANGE : FW_SHOOT_RANGE;
            double rangeScale = difficulty == 0 ? 0.80 : (difficulty == 1 ? 0.88 : (difficulty == 2 ? 0.96 : (difficulty == 3 ? 1.0 : 1.05)));
            double shootRange = baseRange * rangeScale;
            double distGoal = Math.hypot(oppGoalU - self.u, self.w);
            if (distGoal <= shootRange && Math.abs(self.w) <= field.halfWidth - 2.0) {
                double cornerFrac = difficulty == 0 ? 0.38 : (difficulty == 1 ? 0.54 : (difficulty == 2 ? 0.68 : (difficulty == 3 ? 0.78 : 0.84)));
                double cornerW = self.w >= 0.0 ? -field.halfGoalWidth * cornerFrac : field.halfGoalWidth * cornerFrac;
                float minCh = difficulty == 0 ? 0.48F : (difficulty == 1 ? 0.54F : 0.58F);
                float maxCh = difficulty == 0 ? 0.78F : (difficulty == 1 ? 0.84F : (difficulty == 2 ? 0.90F : 0.95F));
                float charge = (float) clamp(0.52 + (distGoal / 30.0) + (skillFactor - 0.55) * 0.30, minCh, maxCh);
                double pitch = distGoal > 9.5 ? (difficulty >= 3 ? -7.2 : -5.5) : (difficulty >= 3 ? -3.0 : -1.8);
                return makeOrder(oppGoalU, cornerW, CARRY_ADVANCE_SPEED_MS, false, false,
                        KickIntent.SHOOT, oppGoalU - self.u, cornerW - self.w, charge, pitch,
                        false, false, null, 0, 0);
            }

            // Priority 6: Anti-solo-dribble forced recycle / safe back-pass if forward lanes are blocked.
            if (mustPass && bestPass != null) {
                return makePassOrder(self, bestPass, false);
            }

            // Priority 7: Advance along wing channel toward opponent box at controlled carry pace.
            double laneW = self.role.lateralSign() != 0.0
                    ? self.role.lateralSign() * Math.min(10.5, field.halfWidth * 0.52)
                    : self.w * 0.55;
            return makeOrder(oppGoalU - attackDir * 7.5, laneW, CARRY_ADVANCE_SPEED_MS, false, false,
                    KickIntent.NONE, oppGoalU - self.u, laneW - self.w, 0.0F, 0.0, false, false, null, 0, 0);
        }

        if (order != null && order.primaryPresser) {
            return buildJockeyOrPressOrder(self, ball, ownGoalU, oppGoalU, sprintCap, canTackleNow);
        }

        double targetU = order != null ? order.anchorU : (ball.u + attackDir * 6.0);
        double targetW = order != null ? order.anchorW : self.w;
        boolean giveAndGo = order != null && order.giveAndGoRunner;
        double moveDist = Math.hypot(targetU - self.u, targetW - self.w);
        double speedCap;
        if (giveAndGo) {
            speedCap = sprintCap;
        } else if (order != null && order.phase == TeamPhase.ATTACKING && moveDist > 6.0) {
            speedCap = Math.min(sprintCap, JOG_RECOVERY_SPEED_MS + 0.55);
        } else if (moveDist > 5.5) {
            speedCap = JOG_RECOVERY_SPEED_MS;
        } else {
            speedCap = JOG_HOLD_SPEED_MS;
        }
        return makeOrder(targetU, targetW, speedCap,
                giveAndGo, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                0.0F, 0.0, false, false, null, 0, 0);
    }

    /**
     * When opposing side holds possession, hold a jockey standoff (1.8..2.4m between ball and own goal)
     * rather than diving blindly into the carrier. Only signal attemptSteal when tackle is ready and in range.
     */
    private static ExecutionOrder buildJockeyOrPressOrder(AgentSnapshot self, BallSnapshot ball,
                                                          double ownGoalU, double oppGoalU,
                                                          double sprintCap, boolean canTackleNow) {
        double dist = Math.hypot(ball.u - self.u, ball.w - self.w);
        if (ball.carrierTeam != 0 && ball.carrierTeam != self.team) {
            // Stand between the ball and our own goal at JOCKEY_TARGET_DIST (~2.1m).
            double toGoalU = ownGoalU - ball.u;
            double toGoalW = -ball.w * 0.35;
            double len = Math.hypot(toGoalU, toGoalW);
            double standoffU = ball.u + (len > 1.0e-4 ? (toGoalU / len) * JOCKEY_TARGET_DIST : 0.0);
            double standoffW = ball.w + (len > 1.0e-4 ? (toGoalW / len) * JOCKEY_TARGET_DIST : 0.0);
            boolean readyToLunge = canTackleNow && dist <= JOCKEY_MAX_DIST + 0.25;
            if (readyToLunge) {
                return makeOrder(ball.u, ball.w, sprintCap, true, false,
                        KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, dist <= 1.65, false, null, 0, 0);
            }
            double speedCap = dist > JOCKEY_MAX_DIST + 1.5 ? sprintCap : JOG_RECOVERY_SPEED_MS;
            return makeOrder(standoffU, standoffW, speedCap,
                    dist > JOCKEY_MAX_DIST + 1.5, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                    0.0F, 0.0, false, false, null, 0, 0);
        }

        // Loose ball: sprint cleanly (capped <= sprintCap) toward predicted interception point.
        double leadU = ball.u + ball.vu * 0.14;
        double leadW = ball.w + ball.vw * 0.14;
        return makeOrder(leadU, leadW, sprintCap, true, false,
                KickIntent.NONE, oppGoalU - self.u, -self.w * 0.2, 0.0F, 0.0, false, false, null, 0, 0);
    }

    private static PassCandidate buildDirectPass(AgentSnapshot self, AgentSnapshot mate,
                                                 SoccerFieldSpec field, double attackDir,
                                                 boolean throughBall) {
        double rawDist = Math.hypot(mate.u - self.u, mate.w - self.w);
        double arrivalSpeed = throughBall ? 3.9 : 2.5;
        float initialCharge = computePassCharge(rawDist, arrivalSpeed);
        double travelSec = estimatePassTravelTimeSec(rawDist, initialCharge, arrivalSpeed);
        double leadExtraU = throughBall ? attackDir * 1.6 : 0.0;
        double leadU = clamp(mate.u + mate.vu * travelSec + leadExtraU,
                -field.halfLength + 1.8, field.halfLength - 1.8);
        double leadW = clamp(mate.w + mate.vw * travelSec,
                -field.halfWidth + 1.6, field.halfWidth - 1.6);
        double finalDist = Math.hypot(leadU - self.u, leadW - self.w);
        float calibratedCharge = computePassCharge(finalDist, arrivalSpeed);
        return new PassCandidate(mate, leadU, leadW, 100.0, throughBall, false, false, calibratedCharge);
    }

    /**
     * Multi-agent pass evaluator considering ALL teammates (both human players and other maids):
     * forward value, openness, strict pass-lane clearance, wing cutbacks/crosses into box,
     * call-for-pass priority, and safe back-pass recycling when forward lanes are blocked.
     */
    private static PassCandidate evaluateBestPass(AgentSnapshot self, SoccerFieldSpec field,
                                                  List<AgentSnapshot> agents,
                                                  UUID requestedCaller, double attackDir,
                                                  boolean preferForward, boolean allowBackPass) {
        double oppGoalU = attackDir * field.halfLength;
        double selfDistGoal = (oppGoalU - self.u) * attackDir;
        boolean selfOnFinalWing = Math.abs(self.w) >= field.halfWidth * 0.38
                && selfDistGoal <= field.length * 0.36;

        PassCandidate best = null;
        double bestScore = -1.0e9;

        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team != self.team || a.id.equals(self.id) || a.role.isGoalkeeper()) {
                continue;
            }
            double rawDist = Math.hypot(a.u - self.u, a.w - self.w);
            if (rawDist < 2.8 || rawDist > 38.0) {
                continue;
            }
            double forwardGain = (a.u - self.u) * attackDir;
            boolean isBackPass = forwardGain < -1.2;
            if (isBackPass && !allowBackPass) {
                continue;
            }
            if (isBackPass && forwardGain < -16.0) {
                continue;
            }

            boolean mateSprintingFwd = (a.vu * attackDir) > 1.8 && forwardGain > 1.5;
            boolean mateInBox = Math.abs(a.w) <= field.penaltyAreaWidth * 0.58
                    && ((oppGoalU - a.u) * attackDir) <= field.penaltyAreaDepth + 6.0;
            boolean isBoxCross = selfOnFinalWing && mateInBox && Math.abs(a.w - self.w) >= 3.5;
            boolean throughBall = !isBackPass && (mateSprintingFwd || (forwardGain > 4.5 && !isBoxCross));

            double arrivalSpeed = throughBall ? 3.8 : 2.5;
            float estCharge = computePassCharge(rawDist, arrivalSpeed);
            double leadSec = estimatePassTravelTimeSec(rawDist, estCharge, arrivalSpeed);
            double extraU = throughBall ? attackDir * 1.4 : 0.0;
            double leadU = clamp(a.u + a.vu * leadSec + extraU,
                    -field.halfLength + 1.8, field.halfLength - 1.8);
            double leadW = clamp(a.w + a.vw * leadSec,
                    -field.halfWidth + 1.6, field.halfWidth - 1.6);

            boolean laneClear = hasClearPassLane(self.team, self.u, self.w, leadU, leadW, 1.35, agents);
            if (!laneClear) {
                // Retry direct pass to feet if led pass ran into a defender.
                if (hasClearPassLane(self.team, self.u, self.w, a.u, a.w, 1.30, agents)) {
                    leadU = a.u;
                    leadW = a.w;
                    throughBall = false;
                    laneClear = true;
                } else if (requestedCaller == null || !a.id.equals(requestedCaller)) {
                    continue;
                }
            }

            double nearestOpp = nearestOpponentDist(self.team, leadU, leadW, agents);
            if (isBackPass && nearestOpp < 2.6) {
                continue; // Never back-pass to a tightly marked teammate.
            }

            double finalDist = Math.hypot(leadU - self.u, leadW - self.w);
            float charge = computePassCharge(finalDist, throughBall ? 3.8 : 2.5);

            double score = forwardGain * (preferForward ? 1.25 : 0.85)
                    + Math.min(8.0, nearestOpp) * 1.65
                    - Math.abs(finalDist - 12.0) * 0.14
                    + (laneClear ? 4.0 : -8.0);

            if (isBoxCross) {
                score += 10.5;
            }
            if (isBackPass) {
                // Safe recycle outlet scores positively when forward options are blocked.
                score = Math.min(7.5, nearestOpp) * 1.4 + 2.5 - Math.abs(forwardGain) * 0.18;
            }
            if (a.playerControlled) {
                // Reward linking up with human players while still letting maids combine freely!
                score += 3.5;
            }
            if (requestedCaller != null && a.id.equals(requestedCaller)) {
                score += 12.0;
            }
            if (score > bestScore) {
                bestScore = score;
                best = new PassCandidate(a, leadU, leadW, score, throughBall, isBoxCross, isBackPass, charge);
            }
        }
        return best;
    }

    private static AgentSnapshot findAgent(List<AgentSnapshot> agents, UUID id) {
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.id.equals(id)) {
                return a;
            }
        }
        return null;
    }

    static double nearestOpponentDist(int myTeam, double u, double w, List<AgentSnapshot> agents) {
        double best = 99.0;
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == myTeam) {
                continue;
            }
            double d = Math.hypot(a.u - u, a.w - w);
            if (d < best) {
                best = d;
            }
        }
        return best;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
