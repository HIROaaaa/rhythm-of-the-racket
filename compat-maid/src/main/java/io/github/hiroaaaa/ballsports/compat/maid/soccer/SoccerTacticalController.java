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
 * - Low-frequency throttled updates (every 5 ticks)
 * - Strictly at most ONE AI primary presser per team with hysteresis
 * - Wide formation spacing (>= 4.2 blocks) supporting dynamic 1v1 .. 3v3 .. 5v5 rosters
 * - Anti-deadlock tracker forcing decisive outlet clearances when >= 2 AI maids stall on the ball
 */
public final class SoccerTacticalController {
    public static final int UPDATE_INTERVAL_TICKS = 5;
    public static final double PRESS_HYSTERESIS_DIST = 2.0;
    public static final double MIN_TEAMMATE_SPACING = 4.2;
    public static final int CALL_PRESS_DURATION_TICKS = 40;
    public static final int CALL_PASS_DURATION_TICKS = 35;

    /** Deadlock detector constants: if >= 2 AI maids crowd within 2.6m and ball stalls for 1.5s, clear wide. */
    public static final double DEADLOCK_CROWD_RADIUS = 2.6;
    public static final double DEADLOCK_BALL_DRIFT_MAX = 2.2;
    public static final int DEADLOCK_TRIGGER_TICKS = 30;

    private long lastUpdateTick = -1000L;
    private final Map<Integer, UUID> primaryPresserByTeam = new HashMap<Integer, UUID>();
    private final Map<Integer, TeamPhase> phaseByTeam = new HashMap<Integer, TeamPhase>();
    private final Map<UUID, TacticalOrder> orders = new HashMap<UUID, TacticalOrder>();

    private UUID passRequestCaller;
    private int passRequestTeam;
    private long passRequestUntilTick = -1L;

    private int pressCallTeam;
    private long pressCallUntilTick = -1L;

    private double deadlockAnchorU;
    private double deadlockAnchorW;
    private boolean hasDeadlockAnchor;
    private int deadlockTicks;
    private int deadlockCooldownTicks;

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
        hasDeadlockAnchor = false;
        deadlockTicks = 0;
        deadlockCooldownTicks = 0;
    }

    /**
     * Dynamically maps roster slot index (0..teamSize-1) to balanced roles across 1v1 .. 3v3 .. 5v5.
     * Index 0 is assigned the leading attacking role when a human player occupies slot 0.
     */
    public static Role[] assignFormationRoles(int teamSize, boolean is5v5) {
        int n = Math.max(1, Math.min(5, teamSize));
        if (n == 1) {
            return new Role[]{Role.FW};
        }
        if (n == 2) {
            return new Role[]{Role.FW, Role.GK};
        }
        if (n == 3) {
            return new Role[]{Role.FW, Role.DF, Role.GK};
        }
        if (n == 4) {
            return is5v5
                    ? new Role[]{Role.LFW, Role.RMF, Role.DF, Role.GK}
                    : new Role[]{Role.FW, Role.LMF, Role.DF, Role.GK};
        }
        return new Role[]{Role.LMF, Role.RMF, Role.LDF, Role.RDF, Role.GK};
    }

    /**
     * Advances the anti-deadlock detector once per server tick.
     * Returns true when >= 2 AI maids have been stalled around the ball for >= 1.5s and a clearance must trigger.
     */
    public boolean tickDeadlockCheck(BallSnapshot ball, List<AgentSnapshot> agents) {
        if (deadlockCooldownTicks > 0) {
            deadlockCooldownTicks--;
            deadlockTicks = 0;
            hasDeadlockAnchor = false;
            return false;
        }
        if (ball == null || agents == null || agents.size() < 2) {
            deadlockTicks = 0;
            hasDeadlockAnchor = false;
            return false;
        }
        int nearMaids = 0;
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.playerControlled) {
                continue;
            }
            if (Math.hypot(a.u - ball.u, a.w - ball.w) <= DEADLOCK_CROWD_RADIUS) {
                nearMaids++;
            }
        }
        if (nearMaids < 2) {
            deadlockTicks = 0;
            hasDeadlockAnchor = false;
            return false;
        }
        if (!hasDeadlockAnchor || Math.hypot(ball.u - deadlockAnchorU, ball.w - deadlockAnchorW) > DEADLOCK_BALL_DRIFT_MAX) {
            deadlockAnchorU = ball.u;
            deadlockAnchorW = ball.w;
            hasDeadlockAnchor = true;
            deadlockTicks = 1;
            return false;
        }
        deadlockTicks++;
        if (deadlockTicks >= DEADLOCK_TRIGGER_TICKS) {
            deadlockTicks = 0;
            hasDeadlockAnchor = false;
            deadlockCooldownTicks = 24;
            return true;
        }
        return false;
    }

    public int deadlockTicks() {
        return deadlockTicks;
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
                if (a.team != team || a.playerControlled || a.role.isGoalkeeper()) {
                    continue;
                }
                double d = Math.hypot(a.u - ball.u, a.w - ball.w);
                double score = d;
                if (a.id.equals(prevPresser)) {
                    score -= PRESS_HYSTERESIS_DIST;
                }
                if (a.role.isDefender() && Math.abs(ball.u - ownGoalU) < field.length * 0.42) {
                    score -= 0.75;
                }
                if (forcePress && (a.role.isForward() || a.role.isMidfielder())) {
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

        // Compute formation anchors with strong spacing repulsion (>= 4.2m) so teammates never cluster.
        for (int i = 0; i < allAgents.size(); i++) {
            AgentSnapshot a = allAgents.get(i);
            if (a.team != team) {
                continue;
            }
            boolean isPresser = a.id.equals(chosenPresser);
            double[] anchor = computeFormationAnchor(a, phase, attackDir, ownGoalU, field, ball, allAgents);
            double au = anchor[0];
            double aw = anchor[1];

            if (!a.role.isGoalkeeper() && !isPresser) {
                for (int j = 0; j < allAgents.size(); j++) {
                    AgentSnapshot other = allAgents.get(j);
                    if (other.team != team || other.id.equals(a.id) || other.role.isGoalkeeper()) {
                        continue;
                    }
                    double du = au - other.u;
                    double dw = aw - other.w;
                    double d = Math.hypot(du, dw);
                    if (d < MIN_TEAMMATE_SPACING) {
                        double push = (MIN_TEAMMATE_SPACING - d) * 0.75;
                        if (d > 1.0e-4) {
                            au += (du / d) * push;
                            aw += (dw / d) * push;
                        } else {
                            aw += (a.role.lateralSign() != 0.0 ? a.role.lateralSign() : (a.role.isForward() ? 1.0 : -1.0)) * push;
                        }
                    }
                }
                au = clamp(au, -field.halfLength + 1.8, field.halfLength - 1.8);
                aw = clamp(aw, -field.halfWidth + 1.5, field.halfWidth - 1.5);
            }

            orders.put(a.id, new TacticalOrder(a.id, a.role, phase, isPresser, au, aw));
        }
    }

    private static double[] computeFormationAnchor(AgentSnapshot a, TeamPhase phase,
                                                   double attackDir, double ownGoalU,
                                                   SoccerFieldSpec field, BallSnapshot ball,
                                                   List<AgentSnapshot> allAgents) {
        double maxLat = field.halfWidth - 1.8;
        if (a.role.isGoalkeeper()) {
            double depth = 1.1 + Math.min(1.8, Math.max(0.0, Math.abs(ball.u - ownGoalU) / field.length * 1.6));
            double u = ownGoalU + attackDir * depth;
            double maxGkW = field.halfGoalWidth * 0.80;
            double w = clamp(ball.w * 0.55, -maxGkW, maxGkW);
            return new double[]{u, w};
        }

        if (a.role.isDefender()) {
            double backBias = phase == TeamPhase.ATTACKING ? 0.34 : 0.22;
            double targetU = ownGoalU + attackDir * Math.max(5.0, field.length * backBias);
            double ballMix = phase == TeamPhase.DEFENDING ? 0.40 : 0.22;
            double u = clamp(targetU + (ball.u - targetU) * ballMix,
                    -field.halfLength + 3.8, field.halfLength - 3.8);
            double sideBias = a.role.lateralSign();
            double w;
            if (sideBias != 0.0) {
                w = clamp(sideBias * Math.min(8.5, maxLat * 0.48) + ball.w * 0.22, -maxLat * 0.84, maxLat * 0.84);
            } else {
                w = clamp(ball.w * 0.38, -maxLat * 0.72, maxLat * 0.72);
            }
            AgentSnapshot danger = findMostDangerousOpponent(a.team, ownGoalU, allAgents);
            if (danger != null && phase == TeamPhase.DEFENDING && sideBias == 0.0) {
                u = (u + (danger.u + ownGoalU) * 0.5) * 0.5;
                w = clamp((w + danger.w * 0.72) * 0.5, -maxLat * 0.78, maxLat * 0.78);
            }
            return new double[]{u, w};
        }

        if (a.role.isMidfielder()) {
            double sideBias = a.role.lateralSign();
            double midBase = phase == TeamPhase.ATTACKING
                    ? (ball.u + attackDir * Math.min(7.0, field.length * 0.16))
                    : (phase == TeamPhase.TRANSITION ? ball.u : ownGoalU + attackDir * field.length * 0.45);
            double u = clamp(midBase, -field.halfLength + 5.0, field.halfLength - 4.5);
            double channel = sideBias != 0.0 ? sideBias : (ball.w >= 0.0 ? -1.0 : 1.0);
            double w = clamp(channel * Math.min(12.0, maxLat * 0.68), -maxLat, maxLat);
            return new double[]{u, w};
        }

        // FW / LFW / RFW: stretch wide attacking channels or stay high for counters.
        double wingSign = a.role.lateralSign() != 0.0
                ? a.role.lateralSign()
                : (ball.w >= 0.0 ? -1.0 : 1.0);
        double baseU = phase == TeamPhase.ATTACKING
                ? ball.u + attackDir * Math.min(8.5, field.length * 0.16)
                : (phase == TeamPhase.TRANSITION ? ball.u + attackDir * 4.5 : ownGoalU + attackDir * (field.length * 0.56));
        double u = clamp(baseU, -field.halfLength + 4.5, field.halfLength - 3.5);
        double w = clamp(wingSign * Math.min(9.5, maxLat * 0.56), -maxLat, maxLat);
        return new double[]{u, w};
    }

    private static AgentSnapshot findMostDangerousOpponent(int myTeam, double ownGoalU,
                                                           List<AgentSnapshot> agents) {
        AgentSnapshot best = null;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == myTeam || a.role.isGoalkeeper()) {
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
