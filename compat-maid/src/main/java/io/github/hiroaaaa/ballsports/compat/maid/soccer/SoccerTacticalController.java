package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.Role;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TeamPhase;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Layer 1 Team Tactical Controller (pure Java 8, zero MC/TLM imports).
 * Runs at a throttled low cadence (default every 5 ticks) to keep TPS stable:
 * - Determines team phase (ATTACKING / DEFENDING / TRANSITION)
 * - Assigns strictly at most ONE primary presser per team with hysteresis to prevent dog-piling
 * - Maintains formation anchors with teammate spacing repulsion (anti-bunching)
 * - Supports temporary player call overrides (call-for-pass / call-press)
 */
public final class SoccerTacticalController {
    public static final int UPDATE_INTERVAL_TICKS = 5;
    public static final double PRESS_HYSTERESIS_DIST = 1.65;
    public static final double MIN_TEAMMATE_SPACING = 3.2;
    public static final int CALL_PRESS_DURATION_TICKS = 40;
    public static final int CALL_PASS_DURATION_TICKS = 35;

    private long lastUpdateTick = -1000L;
    private final Map<Integer, UUID> primaryPresserByTeam = new HashMap<Integer, UUID>();
    private final Map<Integer, TeamPhase> phaseByTeam = new HashMap<Integer, TeamPhase>();
    private final Map<UUID, TacticalOrder> orders = new HashMap<UUID, TacticalOrder>();

    private UUID passRequestCaller;
    private int passRequestTeam;
    private long passRequestUntilTick = -1L;

    private int pressCallTeam;
    private long pressCallUntilTick = -1L;

    public void reset() {
        lastUpdateTick = -1000L;
        primaryPresserByTeam.clear();
        phaseByTeam.clear();
        orders.clear();
        passRequestCaller = null;
        passRequestTeam = 0;
        passRequestUntilTick = -1L;
        pressCallTeam = 0;
        pressCallUntilTick = -1L;
    }

    public void registerPassCall(UUID callerId, int team, long nowTick) {
        this.passRequestCaller = callerId;
        this.passRequestTeam = team;
        this.passRequestUntilTick = nowTick + CALL_PASS_DURATION_TICKS;
    }

    public void registerPressCall(int team, long nowTick) {
        this.pressCallTeam = team;
        this.pressCallUntilTick = nowTick + CALL_PRESS_DURATION_TICKS;
    }

    public UUID activePassRequestCaller(int team, long nowTick) {
        if (passRequestCaller != null && passRequestTeam == team && nowTick <= passRequestUntilTick) {
            return passRequestCaller;
        }
        return null;
    }

    public boolean isPressCallActive(int team, long nowTick) {
        return pressCallTeam == team && nowTick <= pressCallUntilTick;
    }

    public UUID primaryPresser(int team) {
        return primaryPresserByTeam.get(Integer.valueOf(team));
    }

    public TeamPhase teamPhase(int team) {
        TeamPhase p = phaseByTeam.get(Integer.valueOf(team));
        return p != null ? p : TeamPhase.TRANSITION;
    }

    public TacticalOrder orderFor(UUID agentId) {
        return orders.get(agentId);
    }

    public long lastUpdateTick() {
        return lastUpdateTick;
    }

    /**
     * Updates both teams' tactical plans ONLY if UPDATE_INTERVAL_TICKS have elapsed (or force == true).
     * Returns true when a fresh tactical decision pass was performed.
     */
    public boolean updateIfDue(long nowTick, boolean force,
                               SoccerFieldSpec field, BallSnapshot ball,
                               List<AgentSnapshot> agents) {
        if (!force && nowTick - lastUpdateTick < UPDATE_INTERVAL_TICKS) {
            return false;
        }
        lastUpdateTick = nowTick;
        orders.clear();
        if (field == null || ball == null || agents == null || agents.isEmpty()) {
            primaryPresserByTeam.clear();
            phaseByTeam.clear();
            return true;
        }
        updateTeam(SoccerFieldSpec.TEAM_RED, field, ball, agents, nowTick);
        updateTeam(SoccerFieldSpec.TEAM_BLUE, field, ball, agents, nowTick);
        return true;
    }

    private void updateTeam(int team, SoccerFieldSpec field, BallSnapshot ball,
                            List<AgentSnapshot> allAgents, long nowTick) {
        // Direction this team attacks: RED (-1) attacks +u; BLUE (+1) attacks -u.
        double attackDir = team == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
        double ownGoalU = -attackDir * field.halfLength;

        TeamPhase phase;
        if (ball.carrierTeam == team) {
            phase = TeamPhase.ATTACKING;
        } else if (ball.carrierTeam == -team) {
            phase = TeamPhase.DEFENDING;
        } else {
            double ownGoalDist = Math.abs(ball.u - ownGoalU);
            if (ownGoalDist < field.length * 0.38 || (ball.vu * attackDir < -2.0)) {
                phase = TeamPhase.DEFENDING;
            } else if (ownGoalDist > field.length * 0.62) {
                phase = TeamPhase.ATTACKING;
            } else {
                phase = TeamPhase.TRANSITION;
            }
        }
        phaseByTeam.put(Integer.valueOf(team), phase);

        // Select strictly at most ONE AI outfield primary presser per team (hysteresis stops flip-flopping).
        UUID prevPresser = primaryPresserByTeam.get(Integer.valueOf(team));
        UUID chosenPresser = null;
        if (ball.carrierTeam != team) {
            double bestScore = Double.MAX_VALUE;
            boolean forcePress = isPressCallActive(team, nowTick);
            for (int i = 0; i < allAgents.size(); i++) {
                AgentSnapshot a = allAgents.get(i);
                if (a.team != team || a.playerControlled || a.role == Role.GK) {
                    continue;
                }
                double d = Math.hypot(a.u - ball.u, a.w - ball.w);
                double score = d;
                // Keep previous presser unless another teammate is meaningfully closer.
                if (a.id.equals(prevPresser)) {
                    score -= PRESS_HYSTERESIS_DIST;
                }
                // During defensive emergency near own box, favor DF slightly over FW.
                if (a.role == Role.DF && Math.abs(ball.u - ownGoalU) < field.length * 0.42) {
                    score -= 0.75;
                }
                if (forcePress && a.role == Role.FW) {
                    score -= 0.5;
                }
                if (score < bestScore) {
                    bestScore = score;
                    chosenPresser = a.id;
                }
            }
        }
        if (chosenPresser != null) {
            primaryPresserByTeam.put(Integer.valueOf(team), chosenPresser);
        } else {
            primaryPresserByTeam.remove(Integer.valueOf(team));
        }

        // Compute base formation anchors with spacing repulsion against teammates.
        for (int i = 0; i < allAgents.size(); i++) {
            AgentSnapshot a = allAgents.get(i);
            if (a.team != team) {
                continue;
            }
            boolean isPresser = a.id.equals(chosenPresser);
            double[] anchor = computeFormationAnchor(a, phase, attackDir, ownGoalU, field, ball, allAgents);
            double au = anchor[0];
            double aw = anchor[1];

            // Soft anti-bunching repulsion from teammates (skip GK staying on goal line).
            if (a.role != Role.GK && !isPresser) {
                for (int j = 0; j < allAgents.size(); j++) {
                    AgentSnapshot other = allAgents.get(j);
                    if (other.team != team || other.id.equals(a.id) || other.role == Role.GK) {
                        continue;
                    }
                    double du = au - other.u;
                    double dw = aw - other.w;
                    double d = Math.hypot(du, dw);
                    if (d < MIN_TEAMMATE_SPACING) {
                        double push = (MIN_TEAMMATE_SPACING - d) * 0.65;
                        if (d > 1.0e-4) {
                            au += (du / d) * push;
                            aw += (dw / d) * push;
                        } else {
                            aw += (a.role == Role.FW ? 1.0 : -1.0) * push;
                        }
                    }
                }
                au = clamp(au, -field.halfLength + 1.4, field.halfLength - 1.4);
                aw = clamp(aw, -field.halfWidth + 1.2, field.halfWidth - 1.2);
            }

            orders.put(a.id, new TacticalOrder(a.id, a.role, phase, isPresser, au, aw));
        }
    }

    private static double[] computeFormationAnchor(AgentSnapshot a, TeamPhase phase,
                                                   double attackDir, double ownGoalU,
                                                   SoccerFieldSpec field, BallSnapshot ball,
                                                   List<AgentSnapshot> allAgents) {
        double maxLat = field.halfWidth - 1.5;
        if (a.role == Role.GK) {
            // Goal arc: stay near own goal mouth, narrow angle toward ball laterally.
            double depth = 1.0 + Math.min(1.5, Math.max(0.0, Math.abs(ball.u - ownGoalU) / field.length * 1.6));
            double u = ownGoalU + attackDir * depth;
            double maxGkW = field.halfGoalWidth * 0.80;
            double w = clamp(ball.w * 0.55, -maxGkW, maxGkW);
            return new double[]{u, w};
        }

        if (a.role == Role.DF) {
            // Defensive triangle between ball and own goal; block passing lane to opposing FW.
            double backBias = phase == TeamPhase.ATTACKING ? 0.34 : 0.22;
            double targetU = ownGoalU + attackDir * Math.max(4.5, field.length * backBias);
            double ballMix = phase == TeamPhase.DEFENDING ? 0.45 : 0.25;
            double u = targetU + (ball.u - targetU) * ballMix;
            u = clamp(u, -field.halfLength + 3.2, field.halfLength - 3.2);
            double w = clamp(ball.w * 0.42, -maxLat * 0.72, maxLat * 0.72);
            // If defending against an opposing forward closer to own goal, shadow the lane.
            AgentSnapshot danger = findMostDangerousOpponent(a.team, ownGoalU, allAgents);
            if (danger != null && phase == TeamPhase.DEFENDING) {
                u = (u + (danger.u + ownGoalU) * 0.5) * 0.5;
                w = clamp((w + danger.w * 0.75) * 0.5, -maxLat * 0.78, maxLat * 0.78);
            }
            return new double[]{u, w};
        }

        // FW: stretch opposite wing channel when supporting, or stay high for counter-attacks.
        double wingSign = ball.w >= 0.0 ? -1.0 : 1.0;
        double baseU = phase == TeamPhase.ATTACKING
                ? ball.u + attackDir * 5.2
                : (phase == TeamPhase.TRANSITION ? ball.u + attackDir * 3.0 : ownGoalU + attackDir * (field.length * 0.52));
        double u = clamp(baseU, -field.halfLength + 4.0, field.halfLength - 3.5);
        double w = clamp(wingSign * Math.min(4.8, maxLat * 0.55), -maxLat, maxLat);
        return new double[]{u, w};
    }

    private static AgentSnapshot findMostDangerousOpponent(int myTeam, double ownGoalU,
                                                           List<AgentSnapshot> agents) {
        AgentSnapshot best = null;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == myTeam || a.role == Role.GK) {
                continue;
            }
            double d = Math.abs(a.u - ownGoalU);
            if (d < bestDist) {
                bestDist = d;
                best = a;
            }
        }
        return best;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
