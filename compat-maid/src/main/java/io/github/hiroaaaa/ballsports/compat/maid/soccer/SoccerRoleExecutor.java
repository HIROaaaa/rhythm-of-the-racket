package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.ExecutionOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.KickIntent;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TeamPhase;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;

import java.util.List;
import java.util.UUID;

/**
 * Layer 2 Role Execution Engine for GK / DF / LDF / RDF / LMF / RMF / FW / LFW / RFW
 * (pure Java 8, zero MC/TLM imports).
 * Implements:
 * - Jockey defense standoff (1.8..2.4m between carrier and own goal) instead of diving straight into feet
 * - Difficulty- and pose-scaled tackle success probability with clear windup & miss pause
 * - Settle -> look-up -> decide carrier rhythm (12..24 ticks) instead of blind 1-tick kicking
 * - Strong human-player link-up passing with pass-lane clearance & velocity lead
 * - Decisive anti-deadlock wing/downfield clearance when stuck in a clump
 */
public final class SoccerRoleExecutor {
    public static final double FW_SHOOT_RANGE = 15.0;
    public static final double FW_5V5_SHOOT_RANGE = 18.5;
    public static final double GK_SAVE_REACH_MAX = 2.15;
    public static final double GK_BASE_SAVE_HEIGHT = 2.35;

    public static final double JOCKEY_MIN_DIST = 1.80;
    public static final double JOCKEY_TARGET_DIST = 2.10;
    public static final double JOCKEY_MAX_DIST = 2.40;
    public static final int TACKLE_WINDUP_TICKS = 10;
    public static final int TACKLE_MISS_PAUSE_TICKS = 15;
    public static final int TEAM_TACKLE_STAGGER_TICKS = 22;

    public static final int SETTLE_TICKS_NORMAL = 18;
    public static final int SETTLE_TICKS_PRESSED = 12;

    private SoccerRoleExecutor() {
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
        double attackDir = self.team == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
        double ownGoalU = -attackDir * field.halfLength;
        double oppGoalU = attackDir * field.halfLength;
        boolean hasBall = self.id.equals(ball.carrierId);

        if (hasBall && forceClearance) {
            // Break close-range stalemate decisively toward the open sideline / downfield!
            double clearW = self.w >= 0.0 ? -0.65 : 0.65;
            return new ExecutionOrder(self.u + attackDir * 2.5, self.w + clearW * 3.0, 1.05, false, false,
                    KickIntent.CLEAR, attackDir, clearW, 0.72F, -6.0, false, false);
        }

        if (self.role.isGoalkeeper()) {
            return decideGk(self, order, field, ball, agents, ownGoalU, attackDir, hasBall, requestedPassCaller, heldTicks);
        }
        if (self.role.isDefender()) {
            return decideDf(self, order, field, ball, agents, ownGoalU, oppGoalU, attackDir, hasBall,
                    requestedPassCaller, oneTwoTarget, heldTicks, canTackleNow);
        }
        return decideAttackingOutfield(self, order, field, ball, agents, ownGoalU, oppGoalU, attackDir, hasBall,
                requestedPassCaller, oneTwoTarget, skillFactor, heldTicks, canTackleNow);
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
        return new ExecutionOrder(self.u + avoidU, self.w + avoidW, 0.94, false, true,
                KickIntent.NONE, oppGoalU - self.u, -self.w * 0.25, 0.0F, 0.0, false, false);
    }

    private static boolean needsSettleHold(AgentSnapshot self, List<AgentSnapshot> agents, int heldTicks) {
        double oppDist = nearestOpponentDist(self.team, self.u, self.w, agents);
        int targetHold = oppDist < 2.6 ? SETTLE_TICKS_PRESSED : SETTLE_TICKS_NORMAL;
        return heldTicks < targetHold;
    }

    private static ExecutionOrder decideGk(AgentSnapshot self, TacticalOrder order,
                                           SoccerFieldSpec field, BallSnapshot ball,
                                           List<AgentSnapshot> agents,
                                           double ownGoalU, double attackDir,
                                           boolean hasBall, UUID requestedPassCaller,
                                           int heldTicks) {
        if (hasBall) {
            if (needsSettleHold(self, agents, heldTicks)) {
                return new ExecutionOrder(self.u, self.w, 0.80, false, true,
                        KickIntent.NONE, attackDir, 0.0, 0.0F, 0.0, false, false);
            }
            AgentSnapshot outlet = findBestPassTarget(self, agents, requestedPassCaller, attackDir, true);
            if (outlet != null) {
                double leadU = outlet.u + outlet.vu * 0.35;
                double leadW = outlet.w + outlet.vw * 0.35;
                double dist = Math.hypot(leadU - self.u, leadW - self.w);
                float charge = (float) clamp((dist - 4.0) / 14.0, 0.25, 0.80);
                return new ExecutionOrder(self.u, self.w, 0.85, false, true,
                        KickIntent.PASS, leadU - self.u, leadW - self.w, charge, 2.0, false, false);
            }
            return new ExecutionOrder(self.u, self.w, 0.85, false, false,
                    KickIntent.CLEAR, attackDir, self.w >= 0 ? -0.45 : 0.45, 0.65F, -6.0, false, false);
        }

        double predW = predictGoalLineW(ball, ownGoalU + attackDir * 0.9, field.halfGoalWidth * 0.92);
        double anchorU = order != null ? order.anchorU : ownGoalU + attackDir * 1.2;
        double targetW = Double.isNaN(predW)
                ? (order != null ? order.anchorW : clamp(ball.w * 0.5, -field.halfGoalWidth * 0.78, field.halfGoalWidth * 0.78))
                : predW;
        double ballDist = Math.hypot(ball.u - self.u, ball.w - self.w);
        double ballHorizSpd = Math.hypot(ball.vu, ball.vw);
        boolean shotIncoming = ((ownGoalU - ball.u) * ball.vu > 0.0) && ballHorizSpd > 6.0
                && Math.abs(ball.u - ownGoalU) < field.penaltyAreaDepth + 6.5;
        boolean attemptSave = shotIncoming && ballDist <= GK_SAVE_REACH_MAX + 0.5;
        return new ExecutionOrder(anchorU, targetW, shotIncoming ? 1.34 : 1.02,
                shotIncoming, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, attemptSave);
    }

    private static ExecutionOrder decideDf(AgentSnapshot self, TacticalOrder order,
                                           SoccerFieldSpec field, BallSnapshot ball,
                                           List<AgentSnapshot> agents,
                                           double ownGoalU, double oppGoalU, double attackDir,
                                           boolean hasBall, UUID requestedPassCaller,
                                           AgentSnapshot oneTwoTarget,
                                           int heldTicks, boolean canTackleNow) {
        if (hasBall) {
            if (oneTwoTarget != null) {
                double leadU = oneTwoTarget.u + oneTwoTarget.vu * 0.45 + attackDir * 1.4;
                double leadW = oneTwoTarget.w + oneTwoTarget.vw * 0.45;
                double dist = Math.hypot(leadU - self.u, leadW - self.w);
                float charge = (float) clamp((dist - 3.5) / 13.0, 0.35, 0.88);
                return new ExecutionOrder(leadU, leadW, 0.92, false, false,
                        KickIntent.THROUGH_PASS, leadU - self.u, leadW - self.w, charge, 2.0, false, false);
            }
            if (needsSettleHold(self, agents, heldTicks)) {
                return settleCarryOrder(self, agents, attackDir, oppGoalU);
            }
            AgentSnapshot outlet = findBestPassTarget(self, agents, requestedPassCaller, attackDir, true);
            if (outlet != null) {
                double leadU = outlet.u + outlet.vu * 0.40;
                double leadW = outlet.w + outlet.vw * 0.40;
                double dist = Math.hypot(leadU - self.u, leadW - self.w);
                float charge = (float) clamp((dist - 3.5) / 13.0, 0.25, 0.82);
                return new ExecutionOrder(self.u, self.w, 0.88, false, false,
                        KickIntent.PASS, leadU - self.u, leadW - self.w, charge, 2.0, false, false);
            }
            return new ExecutionOrder(self.u + attackDir * 2.0, self.w, 0.92, false, false,
                    KickIntent.CLEAR, attackDir, self.w >= 0 ? 0.45 : -0.45, 0.68F, -7.0, false, false);
        }

        if (order != null && order.primaryPresser) {
            return buildJockeyOrPressOrder(self, ball, ownGoalU, oppGoalU, 1.08, canTackleNow);
        }
        double targetU = order != null ? order.anchorU : self.u;
        double targetW = order != null ? order.anchorW : self.w;
        double moveDist = Math.hypot(targetU - self.u, targetW - self.w);
        return new ExecutionOrder(targetU, targetW, moveDist > 6.0 ? 1.12 : 0.96,
                false, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false);
    }

    private static ExecutionOrder decideAttackingOutfield(AgentSnapshot self, TacticalOrder order,
                                                          SoccerFieldSpec field, BallSnapshot ball,
                                                          List<AgentSnapshot> agents,
                                                          double ownGoalU, double oppGoalU, double attackDir,
                                                          boolean hasBall, UUID requestedPassCaller,
                                                          AgentSnapshot oneTwoTarget,
                                                          double skillFactor,
                                                          int heldTicks, boolean canTackleNow) {
        if (hasBall) {
            // Priority 1: execute one-two return through-ball immediately when passer breaks into open space.
            if (oneTwoTarget != null) {
                double leadU = oneTwoTarget.u + oneTwoTarget.vu * 0.45 + attackDir * 1.6;
                double leadW = oneTwoTarget.w + oneTwoTarget.vw * 0.45;
                double dist = Math.hypot(leadU - self.u, leadW - self.w);
                float charge = (float) clamp((dist - 3.0) / 13.0, 0.35, 0.90);
                return new ExecutionOrder(leadU, leadW, 0.94, false, false,
                        KickIntent.THROUGH_PASS, leadU - self.u, leadW - self.w, charge, 2.0, false, false);
            }

            // Priority 2: honor player's explicit call-for-pass if teammate is open.
            if (requestedPassCaller != null) {
                AgentSnapshot caller = findAgent(agents, requestedPassCaller);
                if (caller != null && caller.team == self.team && !caller.id.equals(self.id)) {
                    double leadU = caller.u + caller.vu * 0.38;
                    double leadW = caller.w + caller.vw * 0.38;
                    double dist = Math.hypot(leadU - self.u, leadW - self.w);
                    if (dist >= 2.2 && dist <= 38.0) {
                        float charge = (float) clamp((dist - 3.0) / 16.0, 0.25, 0.92);
                        return new ExecutionOrder(leadU, leadW, 1.06, false, false,
                                KickIntent.PASS, leadU - self.u, leadW - self.w, charge, 2.0, false, false);
                    }
                }
            }

            // Settle -> look up -> decide rhythm (no blind 1-tick kick!).
            if (needsSettleHold(self, agents, heldTicks)) {
                return settleCarryOrder(self, agents, attackDir, oppGoalU);
            }

            // Priority 3: proactively link up with open human teammate (or better-placed teammate) with clear lane.
            AgentSnapshot mate = findBestPassTarget(self, agents, null, attackDir, true);
            if (mate != null && (mate.playerControlled || (mate.u - self.u) * attackDir > 3.2)) {
                double leadU = mate.u + mate.vu * 0.42;
                double leadW = mate.w + mate.vw * 0.42;
                if (hasClearPassLane(self.team, self.u, self.w, leadU, leadW, 1.35, agents)) {
                    double dist = Math.hypot(leadU - self.u, leadW - self.w);
                    float charge = (float) clamp((dist - 3.0) / 13.0, 0.28, 0.84);
                    KickIntent intent = mate.playerControlled && (mate.u - self.u) * attackDir > 2.5
                            ? KickIntent.THROUGH_PASS : KickIntent.PASS;
                    return new ExecutionOrder(self.u, self.w, 0.92, false, false,
                            intent, leadU - self.u, leadW - self.w, charge, 2.0, false, false);
                }
            }

            // Priority 4: shoot at far corner once in range.
            double shootRange = field.is5v5() ? FW_5V5_SHOOT_RANGE : FW_SHOOT_RANGE;
            double distGoal = Math.hypot(oppGoalU - self.u, self.w);
            if (distGoal <= shootRange && Math.abs(self.w) <= field.halfWidth - 2.0) {
                double cornerW = self.w >= 0.0 ? -field.halfGoalWidth * 0.72 : field.halfGoalWidth * 0.72;
                float charge = (float) clamp(0.56 + (distGoal / 28.0) + (skillFactor - 0.6) * 0.25, 0.54, 0.94);
                double pitch = distGoal > 8.5 ? -6.5 : -2.5;
                return new ExecutionOrder(oppGoalU, cornerW, 0.98, false, false,
                        KickIntent.SHOOT, oppGoalU - self.u, cornerW - self.w, charge, pitch, false, false);
            }

            // Priority 5: advance along wing channel toward opponent box.
            double laneW = self.role.lateralSign() != 0.0
                    ? self.role.lateralSign() * Math.min(8.5, field.halfWidth * 0.48)
                    : self.w * 0.55;
            return new ExecutionOrder(oppGoalU - attackDir * 7.0, laneW, 1.14, false, false,
                    KickIntent.NONE, oppGoalU - self.u, laneW - self.w, 0.0F, 0.0, false, false);
        }

        if (order != null && order.primaryPresser) {
            return buildJockeyOrPressOrder(self, ball, ownGoalU, oppGoalU, 1.12, canTackleNow);
        }

        double targetU = order != null ? order.anchorU : (ball.u + attackDir * 5.5);
        double targetW = order != null ? order.anchorW : self.w;
        boolean attacking = order != null && order.phase == TeamPhase.ATTACKING;
        return new ExecutionOrder(targetU, targetW, attacking ? 1.12 : 1.00,
                false, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false);
    }

    /**
     * When opposing side holds possession, hold a jockey standoff (1.8..2.4m between ball and own goal)
     * rather than diving blindly into the carrier. Only signal attemptSteal when tackle is ready and in range.
     */
    private static ExecutionOrder buildJockeyOrPressOrder(AgentSnapshot self, BallSnapshot ball,
                                                          double ownGoalU, double oppGoalU,
                                                          double baseSpeed, boolean canTackleNow) {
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
                return new ExecutionOrder(ball.u, ball.w, baseSpeed, false, false,
                        KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, dist <= 1.65, false);
            }
            return new ExecutionOrder(standoffU, standoffW, dist > JOCKEY_MAX_DIST ? baseSpeed : baseSpeed * 0.88,
                    false, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false);
        }

        // Loose ball: jog cleanly toward predicted interception point.
        double leadU = ball.u + ball.vu * 0.14;
        double leadW = ball.w + ball.vw * 0.14;
        return new ExecutionOrder(leadU, leadW, baseSpeed, false, false,
                KickIntent.NONE, oppGoalU - self.u, -self.w * 0.2, 0.0F, 0.0, false, false);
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

    private static AgentSnapshot findBestPassTarget(AgentSnapshot self, List<AgentSnapshot> agents,
                                                    UUID requestedCaller, double attackDir,
                                                    boolean preferForward) {
        AgentSnapshot best = null;
        double bestScore = -1.0e9;
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team != self.team || a.id.equals(self.id) || a.role.isGoalkeeper()) {
                continue;
            }
            double dist = Math.hypot(a.u - self.u, a.w - self.w);
            if (dist < 2.2 || dist > 38.0) {
                continue;
            }
            double forwardGain = (a.u - self.u) * attackDir;
            double nearestOpp = nearestOpponentDist(self.team, a.u, a.w, agents);
            boolean laneClear = hasClearPassLane(self.team, self.u, self.w, a.u, a.w, 1.30, agents);
            double score = forwardGain * (preferForward ? 1.5 : 1.0)
                    + Math.min(7.0, nearestOpp) * 1.5
                    - dist * 0.12
                    + (laneClear ? 3.5 : -6.0);
            if (a.playerControlled) {
                // Make the human player the attacking focal point.
                score += 6.5;
            }
            if (requestedCaller != null && a.id.equals(requestedCaller)) {
                score += 12.0;
            }
            if (score > bestScore) {
                bestScore = score;
                best = a;
            }
        }
        return best;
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
