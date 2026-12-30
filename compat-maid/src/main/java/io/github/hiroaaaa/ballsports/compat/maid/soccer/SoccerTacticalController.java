package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.PendingPass;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.Role;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TeamPhase;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Layer 1 Team Tactical Controller (pure Java 8, zero MC/TLM imports).
 * - Low-frequency throttled updates (every 5 ticks)
 * - Strictly at most ONE AI primary presser per team with hysteresis
 * - Team-scoped PendingPass reservation (receiver runs to intercept, non-designated teammates yield)
 * - Dynamic attacking passing triangles (>= 6.0 block spacing) & give-and-go forward runs
 * - Anti-deadlock tracker forcing decisive outlet clearances when >= 2 AI maids stall on the ball
 */
public final class SoccerTacticalController {
    public static final int UPDATE_INTERVAL_TICKS = 5;
    public static final double PRESS_HYSTERESIS_DIST = 2.0;
    public static final double MIN_TEAMMATE_SPACING = 6.0;
    public static final int CALL_PRESS_DURATION_TICKS = 40;
    public static final int CALL_PASS_DURATION_TICKS = 35;
    public static final int PENDING_PASS_DEFAULT_TICKS = 42;
    public static final int GIVE_AND_GO_DURATION_TICKS = 48;

    /** Deadlock detector constants: if >= 2 AI maids crowd within 2.6m and ball stalls for 1.5s, clear wide. */
    public static final double DEADLOCK_CROWD_RADIUS = 2.6;
    public static final double DEADLOCK_BALL_DRIFT_MAX = 2.2;
    public static final int DEADLOCK_TRIGGER_TICKS = 30;

    private static final class GiveAndGoRun {
        final UUID runnerId;
        final long untilTick;

        GiveAndGoRun(UUID runnerId, long untilTick) {
            this.runnerId = runnerId;
            this.untilTick = untilTick;
        }
    }

    private long lastUpdateTick = -1000L;
    private final Map<Integer, UUID> primaryPresserByTeam = new HashMap<Integer, UUID>();
    private final Map<Integer, TeamPhase> phaseByTeam = new HashMap<Integer, TeamPhase>();
    private final Map<UUID, TacticalOrder> orders = new HashMap<UUID, TacticalOrder>();
    private final Map<Integer, PendingPass> pendingPassByTeam = new HashMap<Integer, PendingPass>();
    private final Map<Integer, GiveAndGoRun> giveAndGoByTeam = new HashMap<Integer, GiveAndGoRun>();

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
        pendingPassByTeam.clear();
        giveAndGoByTeam.clear();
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
     * Authoritative team role resolver honoring every configured manual slot (for BOTH human players and maids)
     * strictly first, filtering out offline/missing UUIDs, and auto-filling only unassigned live members without
     * ever duplicating GK or stealing a human player's configured position.
     */
    public static Map<UUID, Role> resolveTeamRoles(List<UUID> liveIds,
                                                   java.util.Set<UUID> playerIds,
                                                   Map<String, UUID> configuredLineup,
                                                   boolean is5v5,
                                                   boolean penaltyMode) {
        Map<UUID, Role> result = new java.util.LinkedHashMap<UUID, Role>();
        if (liveIds == null || liveIds.isEmpty()) {
            return result;
        }
        java.util.Set<UUID> liveSet = new java.util.HashSet<UUID>(liveIds);
        java.util.Set<Role> claimedRoles = new java.util.HashSet<Role>();

        // Pass 1: Strictly apply every configured manual assignment for live members.
        if (configuredLineup != null && !configuredLineup.isEmpty()) {
            for (Map.Entry<String, UUID> entry : configuredLineup.entrySet()) {
                String key = entry.getKey();
                UUID memberId = entry.getValue();
                if (key == null || memberId == null || !liveSet.contains(memberId)) {
                    continue;
                }
                Role parsed = Role.fromLineupKey(key);
                if (parsed != null && !result.containsKey(memberId)) {
                    result.put(memberId, parsed);
                    claimedRoles.add(parsed);
                }
            }
        }

        // Collect unassigned live members sorted with human players first (so auto players take attacking slots).
        List<UUID> unassigned = new ArrayList<UUID>(liveIds.size());
        for (int i = 0; i < liveIds.size(); i++) {
            UUID id = liveIds.get(i);
            if (id != null && !result.containsKey(id)) {
                unassigned.add(id);
            }
        }
        if (unassigned.isEmpty()) {
            return result;
        }
        unassigned.sort((a, b) -> {
            boolean pa = playerIds != null && playerIds.contains(a);
            boolean pb = playerIds != null && playerIds.contains(b);
            if (pa == pb) return 0;
            return pa ? -1 : 1;
        });

        boolean hasGk = claimedRoles.contains(Role.GK);
        // Reserve GK for the last unassigned member when team has >= 2 total live members and GK is not yet claimed.
        UUID autoGkId = null;
        if (!hasGk && liveIds.size() >= 2) {
            autoGkId = unassigned.remove(unassigned.size() - 1);
            result.put(autoGkId, Role.GK);
            claimedRoles.add(Role.GK);
        }

        // Build ordered remaining outfield role pool aligned to the active match mode's slot schema.
        Role[] modeOutfieldOrder;
        if (is5v5) {
            modeOutfieldOrder = new Role[]{Role.LMF, Role.RMF, Role.LDF, Role.RDF, Role.FW, Role.DF};
        } else if (penaltyMode) {
            modeOutfieldOrder = new Role[]{Role.FW, Role.DF, Role.LMF, Role.RMF};
        } else {
            modeOutfieldOrder = new Role[]{Role.FW, Role.DF, Role.LMF, Role.RMF};
        }
        List<Role> availableOutfield = new ArrayList<Role>(modeOutfieldOrder.length);
        for (int i = 0; i < modeOutfieldOrder.length; i++) {
            Role r = modeOutfieldOrder[i];
            if (!claimedRoles.contains(r)) {
                availableOutfield.add(r);
            }
        }
        for (int i = 0; i < unassigned.size(); i++) {
            UUID id = unassigned.get(i);
            Role chosen = i < availableOutfield.size() ? availableOutfield.get(i) : Role.FW;
            result.put(id, chosen);
            claimedRoles.add(chosen);
        }
        return result;
    }

    /**
     * Authoritative kickoff taker selector honoring configured positions:
     * FW/LFW/RFW -> LMF/RMF -> DF/LDF/RDF -> GK (last resort for 1-person GK-only team).
     * Within the same role tier, human players take precedence over maids.
     */
    public static int kickoffTakerPriority(Role role, boolean isPlayer) {
        int tier;
        if (role == null || role.isForward()) {
            tier = 0;
        } else if (role.isMidfielder()) {
            tier = 1;
        } else if (role.isDefender()) {
            tier = 2;
        } else {
            tier = 3; // GK
        }
        return tier * 2 + (isPlayer ? 0 : 1);
    }

    /** Registers a team-scoped pending pass reservation so the designated receiver meets the pass. */
    public void registerPendingPass(UUID passerId, UUID receiverId, int team,
                                    double targetU, double targetW,
                                    long nowTick, int durationTicks) {
        if (receiverId == null || team == 0) {
            return;
        }
        int dur = Math.max(12, Math.min(70, durationTicks <= 0 ? PENDING_PASS_DEFAULT_TICKS : durationTicks));
        PendingPass pp = new PendingPass(passerId, receiverId, team, targetU, targetW, nowTick, nowTick + dur);
        pendingPassByTeam.put(Integer.valueOf(team), pp);
        // Trigger immediate tactical refresh on next tick so receiver reacts without 5-tick lag.
        lastUpdateTick = -1000L;
    }

    public PendingPass activePendingPass(int team, long nowTick) {
        PendingPass pp = pendingPassByTeam.get(Integer.valueOf(team));
        if (pp == null) {
            return null;
        }
        if (pp.isExpired(nowTick)) {
            pendingPassByTeam.remove(Integer.valueOf(team));
            return null;
        }
        return pp;
    }

    public void clearPendingPass(int team) {
        pendingPassByTeam.remove(Integer.valueOf(team));
    }

    public void clearAllPendingPasses() {
        pendingPassByTeam.clear();
        giveAndGoByTeam.clear();
    }

    /** Clears pending passes cleanly when possession is received or turned over. */
    public void onPossessionChanged(UUID newCarrierId, int newCarrierTeam, long nowTick) {
        if (newCarrierId == null || newCarrierTeam == 0) {
            return;
        }
        lastUpdateTick = nowTick - UPDATE_INTERVAL_TICKS;
        // Any reception by own team completes the pass; opponent turnover cancels our pass.
        PendingPass own = activePendingPass(newCarrierTeam, nowTick);
        if (own != null && !newCarrierId.equals(own.passerId)) {
            pendingPassByTeam.remove(Integer.valueOf(newCarrierTeam));
        }
        pendingPassByTeam.remove(Integer.valueOf(-newCarrierTeam));
        giveAndGoByTeam.remove(Integer.valueOf(-newCarrierTeam));
    }

    /** True when a teammate maid must NOT steal/intercept a free ball reserved for another teammate. */
    public boolean shouldYieldBallAcquisition(UUID maidId, int team, long nowTick) {
        if (maidId == null || team == 0) {
            return false;
        }
        PendingPass pp = activePendingPass(team, nowTick);
        if (pp == null || pp.receiverId == null) {
            return false;
        }
        return !maidId.equals(pp.receiverId);
    }

    /** Registers a passing maid for a brief forward support run (give-and-go). */
    public void registerGiveAndGo(UUID passerId, int team, long nowTick) {
        if (passerId == null || team == 0) {
            return;
        }
        giveAndGoByTeam.put(Integer.valueOf(team), new GiveAndGoRun(passerId, nowTick + GIVE_AND_GO_DURATION_TICKS));
    }

    public boolean isGiveAndGoRunner(UUID agentId, int team, long nowTick) {
        if (agentId == null || team == 0) {
            return false;
        }
        GiveAndGoRun run = giveAndGoByTeam.get(Integer.valueOf(team));
        if (run == null) {
            return false;
        }
        if (nowTick > run.untilTick) {
            giveAndGoByTeam.remove(Integer.valueOf(team));
            return false;
        }
        return agentId.equals(run.runnerId);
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
        return updateIfDue(nowTick, force, field, ball, agents, 1);
    }

    public boolean updateIfDue(long nowTick, boolean force,
                               SoccerFieldSpec field, BallSnapshot ball,
                               List<AgentSnapshot> agents, int difficulty) {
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
        updateTeam(SoccerFieldSpec.TEAM_RED, field, ball, agents, nowTick, difficulty);
        updateTeam(SoccerFieldSpec.TEAM_BLUE, field, ball, agents, nowTick, difficulty);
        return true;
    }

    private void updateTeam(int team, SoccerFieldSpec field, BallSnapshot ball,
                            List<AgentSnapshot> allAgents, long nowTick, int difficulty) {
        double attackDir = SoccerFieldSpec.attackSign(team);
        double ownGoalU = -attackDir * field.halfLength;
        PendingPass pendingPass = activePendingPass(team, nowTick);

        // Detect GK_HOLD or GK actively sweeping inside own small box (< 3.5m of loose ball) to force anti-clump box clearout!
        boolean ownGkCollecting = false;
        boolean oppGkCollecting = false;
        if (ball.gkHeld && ball.gkHoldTeam != 0) {
            ownGkCollecting = (ball.gkHoldTeam == team);
            oppGkCollecting = (ball.gkHoldTeam == -team);
        } else if (ball.carrierTeam == 0 && Math.hypot(Math.hypot(ball.vu, ball.vw), ball.vy)
                <= SoccerGoalPredictor.GK_HOLD_MAX_CATCH_SPEED_MS) {
            for (int i = 0; i < allAgents.size(); i++) {
                AgentSnapshot a = allAgents.get(i);
                if (!a.role.isGoalkeeper()) continue;
                if (field.isInsideOwnGoalBox(ball.u, ball.w, a.team)
                        && Math.hypot(a.u - ball.u, a.w - ball.w) < 3.5) {
                    if (a.team == team) ownGkCollecting = true;
                    else oppGkCollecting = true;
                }
            }
        }
        boolean anyGkClearout = ownGkCollecting || oppGkCollecting;

        TeamPhase phase;
        if (ownGkCollecting || ball.carrierTeam == team || pendingPass != null) {
            phase = TeamPhase.ATTACKING;
        } else if (oppGkCollecting || ball.carrierTeam == -team) {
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
        // Suppress pressing when GK is holding/collecting in small box or PendingPass is active!
        UUID prevPresser = primaryPresserByTeam.get(Integer.valueOf(team));
        UUID chosenPresser = null;
        if (ball.carrierTeam != team && pendingPass == null && !anyGkClearout) {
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

        // On HARD/LUNATIC/GODLIKE, assign a 2nd defending maid to actively cut the opposing carrier's best passing lane.
        UUID laneCutterId = null;
        double laneCutU = 0.0;
        double laneCutW = 0.0;
        if (difficulty >= 2 && ball.carrierTeam == -team && !anyGkClearout && chosenPresser != null) {
            AgentSnapshot oppCarrier = null;
            AgentSnapshot bestOppTarget = null;
            double bestOppThreat = -1.0e9;
            for (int i = 0; i < allAgents.size(); i++) {
                AgentSnapshot a = allAgents.get(i);
                if (a.team != -team) continue;
                if (a.id.equals(ball.carrierId)) {
                    oppCarrier = a;
                } else if (!a.role.isGoalkeeper()) {
                    double threat = -Math.abs(a.u - ownGoalU) * 1.1 + (a.playerControlled ? 3.0 : 0.0);
                    if (threat > bestOppThreat) {
                        bestOppThreat = threat;
                        bestOppTarget = a;
                    }
                }
            }
            boolean driving = SoccerRoleExecutor.drivingAtGoal(oppCarrier, difficulty);
            if (oppCarrier != null && (driving || bestOppTarget != null)) {
                double lead = .14 * (difficulty - 2);
                double weight = .58 + .10 * (difficulty - 2);
                double cutU = driving ? ball.u + oppCarrier.vu * .85 : oppCarrier.u + (bestOppTarget.u + lead * bestOppTarget.vu - oppCarrier.u) * weight;
                double cutW = driving ? ball.w + oppCarrier.vw * .85 : oppCarrier.w + (bestOppTarget.w + lead * bestOppTarget.vw - oppCarrier.w) * weight;
                double bestCutterDist = Double.MAX_VALUE;
                for (int i = 0; i < allAgents.size(); i++) {
                    AgentSnapshot a = allAgents.get(i);
                    if (a.team != team || a.playerControlled || a.role.isGoalkeeper() || a.id.equals(chosenPresser)) {
                        continue;
                    }
                    double d = Math.hypot(a.u - cutU, a.w - cutW);
                    if (driving && (a.u - ball.u) * attackDir >= 0) d += 6;
                    if (d < bestCutterDist) {
                        bestCutterDist = d;
                        laneCutterId = a.id;
                        laneCutU = clamp(cutU, -field.halfLength + 2.2, field.halfLength - 2.2);
                        laneCutW = clamp(cutW, -field.halfWidth + 2.0, field.halfWidth - 2.0);
                    }
                }
            }
        }

        // Precompute dynamic passing-triangle anchors around the ball carrier when team is in possession.
        AgentSnapshot carrier = null;
        List<AgentSnapshot> offBallOutfield = new ArrayList<AgentSnapshot>(5);
        for (int i = 0; i < allAgents.size(); i++) {
            AgentSnapshot a = allAgents.get(i);
            if (a.team != team || a.role.isGoalkeeper()) {
                continue;
            }
            if (a.id.equals(ball.carrierId)) {
                carrier = a;
            } else {
                offBallOutfield.add(a);
            }
        }
        Map<UUID, double[]> dynamicTriangles = null;
        if (difficulty > 0 && carrier != null && !offBallOutfield.isEmpty()) {
            dynamicTriangles = computeAttackingTriangles(carrier, offBallOutfield, team, attackDir, ownGoalU,
                    field, allAgents, nowTick);
        }

        // Compute final anchors with strong spacing repulsion (>= 6.0 blocks) so teammates form open triangles.
        for (int i = 0; i < allAgents.size(); i++) {
            AgentSnapshot a = allAgents.get(i);
            if (a.team != team) {
                continue;
            }
            boolean isPresser = a.id.equals(chosenPresser);
            boolean isLaneCutter = a.id.equals(laneCutterId);
            boolean vacateBox = anyGkClearout && !a.role.isGoalkeeper();
            boolean isPendingReceiver = pendingPass != null && a.id.equals(pendingPass.receiverId);
            boolean yieldToPass = pendingPass != null && !isPendingReceiver && !a.role.isGoalkeeper();
            boolean giveAndGo = isGiveAndGoRunner(a.id, team, nowTick) && !a.id.equals(ball.carrierId);

            double au;
            double aw;
            if (isPendingReceiver) {
                au = pendingPass.targetU;
                aw = pendingPass.targetW;
            } else if (vacateBox) {
                // Anti-clump GK clearout: allied outfield maids sprint wide/midfield in-bounds for counter outlet;
                // opposing attackers drop cleanly outside the defending penalty area!
                if (ownGkCollecting) {
                    double depth = a.role.isDefender()
                            ? Math.max(field.penaltyAreaDepth + 4.5, field.length * 0.28)
                            : Math.max(field.penaltyAreaDepth + 9.0, field.length * (difficulty >= 3 ? 0.56 : 0.46));
                    au = ownGoalU + attackDir * depth;
                    double wingSign = a.role.lateralSign() != 0.0
                            ? a.role.lateralSign()
                            : (a.w >= 0.0 ? 1.0 : -1.0);
                    aw = wingSign * Math.min(field.halfWidth - 2.6, Math.max(5.5, field.halfWidth * 0.58));
                } else {
                    double oppGoalU = attackDir * field.halfLength;
                    double safeOutsideBoxU = oppGoalU - attackDir * (field.penaltyAreaDepth + 3.2);
                    au = (a.u - oppGoalU) * (-attackDir) < field.penaltyAreaDepth + 2.8 ? safeOutsideBoxU : a.u;
                    aw = clamp(a.w, -field.halfWidth + 2.2, field.halfWidth - 2.2);
                }
            } else if (isLaneCutter) {
                au = laneCutU;
                aw = laneCutW;
            } else if (dynamicTriangles != null && dynamicTriangles.containsKey(a.id)) {
                double[] tri = dynamicTriangles.get(a.id);
                au = tri[0];
                aw = tri[1];
                if (difficulty >= 2 && !a.role.isDefender()) {
                    au += attackDir * (difficulty - 1) * 1.1;
                    if (difficulty >= 3 && Math.abs(ball.u - ownGoalU) > field.length * .64) aw *= .72;
                    else aw += Math.copySign(1.4, aw);
                }
            } else {
                double[] anchor = computeFormationAnchor(a, phase, attackDir, ownGoalU, field, ball, allAgents);
                au = anchor[0];
                aw = anchor[1];
            }

            if (giveAndGo && !isPendingReceiver && !a.role.isGoalkeeper()) {
                // Give-and-go runner sprints dynamically into open forward half-space ahead of the ball.
                double targetForwardU = clamp(ball.u + attackDir * Math.min(11.0, field.length * 0.22),
                        -field.halfLength + 4.5, field.halfLength - 3.5);
                double preferredSide = a.role.lateralSign() != 0.0
                        ? a.role.lateralSign()
                        : (ball.w >= 0.0 ? -1.0 : 1.0);
                double targetW = clamp(preferredSide * Math.min(10.5, field.halfWidth * 0.56),
                        -field.halfWidth + 2.2, field.halfWidth - 2.2);
                au = targetForwardU;
                aw = targetW;
            }

            if (yieldToPass) {
                // Keep non-designated teammates cleanly clear of the pass destination so they never intercept.
                double du = au - pendingPass.targetU;
                double dw = aw - pendingPass.targetW;
                double d = Math.hypot(du, dw);
                if (d < MIN_TEAMMATE_SPACING) {
                    double push = (MIN_TEAMMATE_SPACING - d) + 1.0;
                    if (d > 1.0e-3) {
                        au += (du / d) * push;
                        aw += (dw / d) * push;
                    } else {
                        double side = a.role.lateralSign() != 0.0 ? a.role.lateralSign()
                                : (pendingPass.targetW >= 0.0 ? -1.0 : 1.0);
                        aw += side * push;
                    }
                }
            }

            if (!a.role.isGoalkeeper() && !isPresser && !isPendingReceiver) {
                for (int j = 0; j < allAgents.size(); j++) {
                    AgentSnapshot other = allAgents.get(j);
                    if (other.team != team || other.id.equals(a.id) || other.role.isGoalkeeper()) {
                        continue;
                    }
                    double du = au - other.u;
                    double dw = aw - other.w;
                    double d = Math.hypot(du, dw);
                    if (d < MIN_TEAMMATE_SPACING) {
                        double push = (MIN_TEAMMATE_SPACING - d) * 0.85;
                        if (d > 1.0e-4) {
                            au += (du / d) * push;
                            aw += (dw / d) * push;
                        } else {
                            aw += (a.role.lateralSign() != 0.0 ? a.role.lateralSign()
                                    : (a.role.isForward() ? 1.0 : -1.0)) * push;
                        }
                    }
                }
                au = clamp(au, -field.halfLength + 1.8, field.halfLength - 1.8);
                aw = clamp(aw, -field.halfWidth + 1.8, field.halfWidth - 1.8);
            } else if (!a.role.isGoalkeeper()) {
                // Hard anti-OOB invariant: off-ball outfield targets never wander onto or outside white lines.
                au = clamp(au, -field.halfLength + 1.8, field.halfLength - 1.8);
                aw = clamp(aw, -field.halfWidth + 1.8, field.halfWidth - 1.8);
            }

            double ppU = isPendingReceiver ? clamp(pendingPass.targetU, -field.halfLength + 1.5, field.halfLength - 1.5) : au;
            double ppW = isPendingReceiver ? clamp(pendingPass.targetW, -field.halfWidth + 1.5, field.halfWidth - 1.5) : aw;
            orders.put(a.id, new TacticalOrder(a.id, a.role, phase, isPresser, au, aw,
                    isPendingReceiver, yieldToPass, giveAndGo, ppU, ppW, isLaneCutter, vacateBox));
        }
    }

    /**
     * Dynamically pulls off-ball outfield teammates into left/right/forward/pivot passing triangles
     * around the carrier with clear lanes and >= 6.0 block spacing adapted to 44x28 and 64x40 pitches.
     */
    private Map<UUID, double[]> computeAttackingTriangles(AgentSnapshot carrier,
                                                          List<AgentSnapshot> offBall,
                                                          int team, double attackDir, double ownGoalU,
                                                          SoccerFieldSpec field,
                                                          List<AgentSnapshot> allAgents,
                                                          long nowTick) {
        Map<UUID, double[]> out = new HashMap<UUID, double[]>();
        double maxLat = field.halfWidth - 2.2;
        double wideSpan = Math.min(maxLat, Math.max(7.2, field.halfWidth * 0.56));
        double forwardStep = Math.min(11.5, Math.max(7.5, field.length * 0.19));
        double supportStep = Math.min(8.0, Math.max(5.5, field.length * 0.12));
        double oppGoalU = attackDir * field.halfLength;
        double distToOppGoal = (oppGoalU - carrier.u) * attackDir;

        // First assign any give-and-go runner to the lead forward diagonal channel.
        double farSide = carrier.w >= 0.0 ? -1.0 : 1.0;
        int wingSlot = 0;

        for (int i = 0; i < offBall.size(); i++) {
            AgentSnapshot mate = offBall.get(i);
            double candU;
            double candW;

            if (isGiveAndGoRunner(mate.id, team, nowTick)) {
                candU = carrier.u + attackDir * forwardStep;
                candW = clamp(farSide * wideSpan * 0.78, -maxLat, maxLat);
            } else if (mate.role.isDefender() && offBall.size() >= 2 && distToOppGoal < field.length * 0.65) {
                // Pivot / back-pass recycle outlet staying behind carrier on opposite angle.
                candU = carrier.u - attackDir * Math.min(8.5, Math.max(6.2, field.length * 0.14));
                double side = mate.role.lateralSign() != 0.0 ? mate.role.lateralSign() : farSide;
                candW = clamp(side * Math.min(maxLat * 0.65, 7.5), -maxLat, maxLat);
            } else {
                // Attacking triangle points: stretch opposite wing / near wing / box penetration!
                double preferredSide;
                if (mate.role.lateralSign() != 0.0) {
                    preferredSide = mate.role.lateralSign();
                } else {
                    preferredSide = (wingSlot % 2 == 0) ? farSide : -farSide;
                }
                wingSlot++;

                boolean carrierOnWing = Math.abs(carrier.w) > field.halfWidth * 0.38;
                if (carrierOnWing && distToOppGoal < field.length * 0.38 && wingSlot == 1) {
                    // Crash the penalty box / cutback spot when carrier drives down the wing!
                    candU = oppGoalU - attackDir * Math.max(4.5, field.penaltySpotDist + 1.0);
                    candW = clamp(-Math.signum(carrier.w) * Math.min(3.2, field.halfGoalWidth * 0.55), -maxLat, maxLat);
                } else if (mate.role.isForward() || wingSlot == 1) {
                    candU = carrier.u + attackDir * forwardStep;
                    candW = clamp(preferredSide * wideSpan, -maxLat, maxLat);
                } else {
                    candU = carrier.u + attackDir * supportStep;
                    candW = clamp(preferredSide * wideSpan * 0.85, -maxLat, maxLat);
                }
            }

            candU = clamp(candU, -field.halfLength + 3.5, field.halfLength - 3.2);
            candW = clamp(candW, -maxLat, maxLat);

            // If a defender blocks the pass lane from carrier -> (candU, candW), nudge laterally to open a lane.
            if (!SoccerRoleExecutor.hasClearPassLane(team, carrier.u, carrier.w, candU, candW, 1.45, allAgents)) {
                double shiftW1 = clamp(candW + 3.5, -maxLat, maxLat);
                double shiftW2 = clamp(candW - 3.5, -maxLat, maxLat);
                boolean ok1 = SoccerRoleExecutor.hasClearPassLane(team, carrier.u, carrier.w, candU, shiftW1, 1.45, allAgents);
                boolean ok2 = SoccerRoleExecutor.hasClearPassLane(team, carrier.u, carrier.w, candU, shiftW2, 1.45, allAgents);
                if (ok1 && !ok2) {
                    candW = shiftW1;
                } else if (ok2 && !ok1) {
                    candW = shiftW2;
                } else if (ok1 && ok2) {
                    candW = Math.abs(shiftW1 - mate.w) <= Math.abs(shiftW2 - mate.w) ? shiftW1 : shiftW2;
                }
            }

            // Guarantee >= MIN_TEAMMATE_SPACING away from carrier as well.
            double duC = candU - carrier.u;
            double dwC = candW - carrier.w;
            double dC = Math.hypot(duC, dwC);
            if (dC < MIN_TEAMMATE_SPACING) {
                double push = (MIN_TEAMMATE_SPACING - dC) + 0.5;
                if (dC > 1.0e-3) {
                    candU = clamp(candU + (duC / dC) * push, -field.halfLength + 3.0, field.halfLength - 3.0);
                    candW = clamp(candW + (dwC / dC) * push, -maxLat, maxLat);
                } else {
                    candW = clamp(candW + farSide * MIN_TEAMMATE_SPACING, -maxLat, maxLat);
                }
            }

            out.put(mate.id, new double[]{candU, candW});
        }
        return out;
    }

    private static double[] computeFormationAnchor(AgentSnapshot a, TeamPhase phase,
                                                   double attackDir, double ownGoalU,
                                                   SoccerFieldSpec field, BallSnapshot ball,
                                                   List<AgentSnapshot> allAgents) {
        double maxLat = field.halfWidth - 2.0;
        if (a.role.isGoalkeeper()) {
            double depth = 1.15 + Math.min(1.8, Math.max(0.0, Math.abs(ball.u - ownGoalU) / field.length * 1.6));
            double u = ownGoalU + attackDir * depth;
            double maxGkW = field.halfGoalWidth * 0.78;
            double w = clamp(ball.w * 0.52, -maxGkW, maxGkW);
            return new double[]{u, w};
        }

        if (a.role.isDefender()) {
            double backBias = phase == TeamPhase.ATTACKING ? 0.34 : 0.22;
            double targetU = ownGoalU + attackDir * Math.max(6.0, field.length * backBias);
            double ballMix = phase == TeamPhase.DEFENDING ? 0.38 : 0.22;
            double u = clamp(targetU + (ball.u - targetU) * ballMix,
                    -field.halfLength + 4.0, field.halfLength - 4.0);
            double sideBias = a.role.lateralSign();
            double w;
            if (sideBias != 0.0) {
                w = clamp(sideBias * Math.min(10.5, maxLat * 0.52) + ball.w * 0.22, -maxLat * 0.84, maxLat * 0.84);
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
                    ? (ball.u + attackDir * Math.min(8.5, field.length * 0.16))
                    : (phase == TeamPhase.TRANSITION ? ball.u : ownGoalU + attackDir * field.length * 0.45);
            double u = clamp(midBase, -field.halfLength + 5.5, field.halfLength - 5.0);
            double channel = sideBias != 0.0 ? sideBias : (ball.w >= 0.0 ? -1.0 : 1.0);
            double w = clamp(channel * Math.min(14.0, maxLat * 0.68), -maxLat, maxLat);
            return new double[]{u, w};
        }

        // FW / LFW / RFW: stretch wide attacking channels or stay high for counters.
        double wingSign = a.role.lateralSign() != 0.0
                ? a.role.lateralSign()
                : (ball.w >= 0.0 ? -1.0 : 1.0);
        double baseU = phase == TeamPhase.ATTACKING
                ? ball.u + attackDir * Math.min(10.5, field.length * 0.18)
                : (phase == TeamPhase.TRANSITION ? ball.u + attackDir * 5.0 : ownGoalU + attackDir * (field.length * 0.56));
        double u = clamp(baseU, -field.halfLength + 5.0, field.halfLength - 3.5);
        double w = clamp(wingSign * Math.min(11.5, maxLat * 0.58), -maxLat, maxLat);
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
