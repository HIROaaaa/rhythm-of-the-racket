package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.ExecutionOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.KickIntent;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.Role;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TeamPhase;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;

import java.util.List;
import java.util.UUID;

/**
 * Layer 2 Role Execution Engine for GK / DF / FW (pure Java 8, zero MC/TLM imports).
 * Translates low-frequency team tactical orders into concrete move/press/pass/shoot/save decisions.
 * Goalkeeper dives use a realistic non-100% probability curve so well-placed corner rockets can score.
 */
public final class SoccerRoleExecutor {
    public static final double FW_SHOOT_RANGE = 12.0;
    public static final double GK_SAVE_REACH_MAX = 2.05;
    public static final double GK_BASE_SAVE_HEIGHT = 2.20;

    private SoccerRoleExecutor() {
    }

    /**
     * Evaluates whether a diving/blocking GK successfully reaches and saves an incoming shot.
     * Deliberately NOT 100%: fast shots aimed into corners beat slower or mispositioned keepers.
     *
     * @param skillFactor   0.45 (easy) .. 0.88 (godlike)
     * @param roll01        deterministic uniform random sample in [0, 1)
     */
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

    public static ExecutionOrder decide(AgentSnapshot self, TacticalOrder order,
                                        SoccerFieldSpec field, BallSnapshot ball,
                                        List<AgentSnapshot> agents,
                                        UUID requestedPassCaller,
                                        AgentSnapshot oneTwoTarget,
                                        double skillFactor) {
        double attackDir = self.team == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
        double ownGoalU = -attackDir * field.halfLength;
        double oppGoalU = attackDir * field.halfLength;
        boolean hasBall = self.id.equals(ball.carrierId);

        if (self.role == Role.GK) {
            return decideGk(self, order, field, ball, agents, ownGoalU, attackDir, hasBall, requestedPassCaller);
        }
        if (self.role == Role.DF) {
            return decideDf(self, order, field, ball, agents, oppGoalU, attackDir, hasBall, requestedPassCaller, oneTwoTarget);
        }
        return decideFw(self, order, field, ball, agents, oppGoalU, attackDir, hasBall, requestedPassCaller, oneTwoTarget, skillFactor);
    }

    private static ExecutionOrder decideGk(AgentSnapshot self, TacticalOrder order,
                                           SoccerFieldSpec field, BallSnapshot ball,
                                           List<AgentSnapshot> agents,
                                           double ownGoalU, double attackDir,
                                           boolean hasBall, UUID requestedPassCaller) {
        if (hasBall) {
            AgentSnapshot outlet = findBestPassTarget(self, agents, requestedPassCaller, attackDir, true);
            if (outlet != null) {
                double dist = Math.hypot(outlet.u - self.u, outlet.w - self.w);
                float charge = (float) clamp((dist - 4.0) / 14.0, 0.25, 0.80);
                return new ExecutionOrder(self.u, self.w, 0.85, false, true,
                        KickIntent.PASS, outlet.u - self.u, outlet.w - self.w, charge, 2.0, false, false);
            }
            return new ExecutionOrder(self.u, self.w, 0.85, false, false,
                    KickIntent.CLEAR, attackDir, self.w >= 0 ? -0.35 : 0.35, 0.65F, -6.0, false, false);
        }

        // Intercept trajectory heading toward our goal mouth.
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
        return new ExecutionOrder(anchorU, targetW, shotIncoming ? 1.24 : 0.96,
                shotIncoming, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, attemptSave);
    }

    private static ExecutionOrder decideDf(AgentSnapshot self, TacticalOrder order,
                                           SoccerFieldSpec field, BallSnapshot ball,
                                           List<AgentSnapshot> agents,
                                           double oppGoalU, double attackDir,
                                           boolean hasBall, UUID requestedPassCaller,
                                           AgentSnapshot oneTwoTarget) {
        if (hasBall) {
            if (oneTwoTarget != null) {
                double leadU = oneTwoTarget.u + oneTwoTarget.vu * 0.48 + attackDir * 1.4;
                double leadW = oneTwoTarget.w + oneTwoTarget.vw * 0.48;
                double dist = Math.hypot(leadU - self.u, leadW - self.w);
                float charge = (float) clamp((dist - 3.5) / 13.0, 0.35, 0.90);
                return new ExecutionOrder(leadU, leadW, 0.95, false, false,
                        KickIntent.THROUGH_PASS, leadU - self.u, leadW - self.w, charge, 2.0, false, false);
            }
            AgentSnapshot outlet = findBestPassTarget(self, agents, requestedPassCaller, attackDir, false);
            if (outlet != null) {
                double dist = Math.hypot(outlet.u - self.u, outlet.w - self.w);
                float charge = (float) clamp((dist - 3.5) / 13.0, 0.25, 0.85);
                return new ExecutionOrder(self.u, self.w, 0.90, false, false,
                        KickIntent.PASS, outlet.u - self.u, outlet.w - self.w, charge, 2.0, false, false);
            }
            // Clear wide away from own box when pressed.
            return new ExecutionOrder(self.u + attackDir * 2.0, self.w, 0.95, false, false,
                    KickIntent.CLEAR, attackDir, self.w >= 0 ? 0.35 : -0.35, 0.72F, -7.0, false, false);
        }

        if (order != null && order.primaryPresser) {
            double dist = Math.hypot(ball.u - self.u, ball.w - self.w);
            double leadU = ball.u + ball.vu * 0.14;
            double leadW = ball.w + ball.vw * 0.14;
            return new ExecutionOrder(leadU, leadW, 1.12, dist > 3.2, false,
                    KickIntent.NONE, oppGoalU - self.u, -self.w * 0.2, 0.0F, 0.0, dist <= 1.65, false);
        }
        double targetU = order != null ? order.anchorU : self.u;
        double targetW = order != null ? order.anchorW : self.w;
        double moveDist = Math.hypot(targetU - self.u, targetW - self.w);
        return new ExecutionOrder(targetU, targetW, moveDist > 4.0 ? 1.04 : 0.90,
                moveDist > 5.5, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false);
    }

    private static ExecutionOrder decideFw(AgentSnapshot self, TacticalOrder order,
                                           SoccerFieldSpec field, BallSnapshot ball,
                                           List<AgentSnapshot> agents,
                                           double oppGoalU, double attackDir,
                                           boolean hasBall, UUID requestedPassCaller,
                                           AgentSnapshot oneTwoTarget,
                                           double skillFactor) {
        if (hasBall) {
            // Priority 1: execute one-two return through-ball immediately when passer breaks into open space.
            if (oneTwoTarget != null) {
                double leadU = oneTwoTarget.u + oneTwoTarget.vu * 0.50 + attackDir * 1.6;
                double leadW = oneTwoTarget.w + oneTwoTarget.vw * 0.50;
                double dist = Math.hypot(leadU - self.u, leadW - self.w);
                float charge = (float) clamp((dist - 3.0) / 13.0, 0.35, 0.92);
                return new ExecutionOrder(leadU, leadW, 0.98, false, false,
                        KickIntent.THROUGH_PASS, leadU - self.u, leadW - self.w, charge, 2.0, false, false);
            }

            // Priority 2: honor player's call-for-pass if teammate is open and roughly ahead/lateral.
            if (requestedPassCaller != null) {
                AgentSnapshot caller = findAgent(agents, requestedPassCaller);
                if (caller != null && caller.team == self.team && !caller.id.equals(self.id)) {
                    double dist = Math.hypot(caller.u - self.u, caller.w - self.w);
                    if (dist >= 2.2 && dist <= 20.0) {
                        float charge = (float) clamp((dist - 3.0) / 13.0, 0.25, 0.88);
                        return new ExecutionOrder(caller.u, caller.w, 0.96, false, false,
                                KickIntent.PASS, caller.u - self.u, caller.w - self.w, charge, 2.0, false, false);
                    }
                }
            }

            // Priority 3: shoot at far corner once in range.
            double distGoal = Math.hypot(oppGoalU - self.u, self.w);
            if (distGoal <= FW_SHOOT_RANGE && Math.abs(self.w) <= field.halfWidth - 2.0) {
                double cornerW = self.w >= 0.0 ? -field.halfGoalWidth * 0.72 : field.halfGoalWidth * 0.72;
                float charge = (float) clamp(0.58 + (distGoal / 28.0) + (skillFactor - 0.6) * 0.25, 0.55, 0.96);
                double pitch = distGoal > 8.5 ? -6.5 : -2.5;
                return new ExecutionOrder(oppGoalU, cornerW, 1.05, false, false,
                        KickIntent.SHOOT, oppGoalU - self.u, cornerW - self.w, charge, pitch, false, false);
            }

            // Priority 4: dribble aggressively toward goal (or pass to better-positioned teammate).
            AgentSnapshot ahead = findBestPassTarget(self, agents, null, attackDir, false);
            if (ahead != null && (ahead.u - self.u) * attackDir > 3.5) {
                double dist = Math.hypot(ahead.u - self.u, ahead.w - self.w);
                float charge = (float) clamp((dist - 3.0) / 13.0, 0.30, 0.82);
                return new ExecutionOrder(self.u, self.w, 0.95, false, false,
                        KickIntent.PASS, ahead.u - self.u, ahead.w - self.w, charge, 2.0, false, false);
            }
            return new ExecutionOrder(oppGoalU - attackDir * 5.0, self.w * 0.4, 1.15, true, false,
                    KickIntent.NONE, oppGoalU - self.u, -self.w * 0.4, 0.0F, 0.0, false, false);
        }

        if (order != null && order.primaryPresser) {
            double dist = Math.hypot(ball.u - self.u, ball.w - self.w);
            double leadU = ball.u + ball.vu * 0.16;
            double leadW = ball.w + ball.vw * 0.16;
            return new ExecutionOrder(leadU, leadW, 1.16, dist > 2.8, false,
                    KickIntent.NONE, oppGoalU - self.u, -self.w * 0.2, 0.0F, 0.0, dist <= 1.65, false);
        }

        double targetU = order != null ? order.anchorU : (ball.u + attackDir * 4.5);
        double targetW = order != null ? order.anchorW : self.w;
        boolean attacking = order != null && order.phase == TeamPhase.ATTACKING;
        double moveDist = Math.hypot(targetU - self.u, targetW - self.w);
        return new ExecutionOrder(targetU, targetW, attacking ? 1.10 : 0.96,
                moveDist > 4.5 && attacking, false,
                KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false);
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
            if (a.team != self.team || a.id.equals(self.id) || a.role == Role.GK) {
                continue;
            }
            double dist = Math.hypot(a.u - self.u, a.w - self.w);
            if (dist < 2.2 || dist > 22.0) {
                continue;
            }
            double forwardGain = (a.u - self.u) * attackDir;
            double nearestOpp = nearestOpponentDist(self.team, a.u, a.w, agents);
            double score = forwardGain * (preferForward ? 1.8 : 1.1) + Math.min(6.0, nearestOpp) * 1.4 - dist * 0.15;
            if (a.playerControlled) {
                score += 2.2;
            }
            if (requestedCaller != null && a.id.equals(requestedCaller)) {
                score += 10.0;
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
