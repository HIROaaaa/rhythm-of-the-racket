package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.ExecutionOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.KickIntent;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.Role;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Runtime coordinator bridging {@code common} Soccer hooks strictly to player-brought tamed
 * Touhou Little Maid entities.
 *
 * <p>NEVER auto-summons temporary maids and NEVER discards/damages any player maid on cleanup.</p>
 */
public final class SoccerMaidCoordinator implements Soccer.SoccerMaidBridge {
    private static final double DIALOGUE_RADIUS = 64.0;

    private static final class ActorSlot {
        final UUID entityId;
        final int team; // -1 = RED, +1 = BLUE
        final Role role;
        final int index;
        final boolean isPlayer;
        final boolean wasSitting;
        double lastNavX = Double.NaN;
        double lastNavZ = Double.NaN;
        double prevWorldX = Double.NaN;
        double prevWorldZ = Double.NaN;
        int kickCooldown;
        int tackleCooldown;
        int tackleWindup;
        int missPause;

        ActorSlot(UUID entityId, int team, Role role, int index, boolean isPlayer, boolean wasSitting) {
            this.entityId = entityId;
            this.team = team;
            this.role = role;
            this.index = index;
            this.isPlayer = isPlayer;
            this.wasSitting = wasSitting;
        }
    }

    private static final class MatchSession {
        final UUID ballId;
        final ServerWorld world;
        final int difficulty;
        final List<ActorSlot> playerSlots = new ArrayList<ActorSlot>(4);
        final List<ActorSlot> maidSlots = new ArrayList<ActorSlot>(10);
        final Map<UUID, ActorSlot> slotById = new HashMap<UUID, ActorSlot>();
        final List<UUID> participantPlayers = new ArrayList<UUID>(4);
        final SoccerTacticalController tactics = new SoccerTacticalController();
        final SoccerOneTwoTracker oneTwo = new SoccerOneTwoTracker();
        final SoccerDialogueGuard dialogue = new SoccerDialogueGuard();
        final Random rng = new Random();
        final List<LivingEntity> actorCache = new ArrayList<LivingEntity>(10);
        final List<AgentSnapshot> snapshotCache = new ArrayList<AgentSnapshot>(12);
        final double[] velClampScratch = new double[2];
        UUID lastSeenCarrierId;
        long carrierAcquiredTick = -1000L;
        int teamTackleCooldownRed;
        int teamTackleCooldownBlue;
        int penaltyAimWaitTicks;
        boolean goalCelebrationDone;

        MatchSession(UUID ballId, ServerWorld world, int difficulty) {
            this.ballId = ballId;
            this.world = world;
            this.difficulty = Math.max(0, Math.min(4, difficulty));
        }

        int getTeamTackleCooldown(int team) {
            return team == SoccerFieldSpec.TEAM_RED ? teamTackleCooldownRed : teamTackleCooldownBlue;
        }

        void setTeamTackleCooldown(int team, int ticks) {
            if (team == SoccerFieldSpec.TEAM_RED) {
                teamTackleCooldownRed = ticks;
            } else {
                teamTackleCooldownBlue = ticks;
            }
        }
    }

    private static final SoccerMaidCoordinator INSTANCE = new SoccerMaidCoordinator();
    private static final Map<UUID, MatchSession> SESSIONS = new HashMap<UUID, MatchSession>();
    private static final Set<UUID> CONTROLLED_MAIDS = new HashSet<UUID>();
    private static boolean registered;

    private SoccerMaidCoordinator() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        Soccer.registerMaidBridge(INSTANCE);
    }

    public static boolean controls(EntityMaid maid) {
        return maid != null && CONTROLLED_MAIDS.contains(maid.getUuid());
    }

    @Override
    public boolean isTamedMaid(LivingEntity entity) {
        if (!(entity instanceof EntityMaid) || !entity.isAlive()) {
            return false;
        }
        EntityMaid maid = (EntityMaid) entity;
        if (!maid.isTamed() || maid.getOwnerUuid() == null || maid.hasVehicle()) {
            return false;
        }
        return !MaidSportsMovement.atCards(maid)
                && !MaidSportsMovement.atXiangqi(maid)
                && !MaidSportsMovement.atWhacAMole(maid)
                && !MaidSportsMovement.atMoleRoulette(maid);
    }

    @Override
    public List<LivingEntity> findEligibleTamedMaids(ServerWorld world, Vec3d center,
                                                     double halfX, double halfZ, Set<UUID> excluded) {
        if (world == null || center == null) {
            return Collections.emptyList();
        }
        Box box = new Box(
                center.x - halfX, center.y - 8.0, center.z - halfZ,
                center.x + halfX, center.y + 10.0, center.z + halfZ);
        List<EntityMaid> found = LoadedArea.entities(world, EntityMaid.class, box,
                m -> isTamedMaid(m)
                        && !CONTROLLED_MAIDS.contains(m.getUuid())
                        && (excluded == null || !excluded.contains(m.getUuid())));
        List<LivingEntity> out = new ArrayList<LivingEntity>(found.size());
        for (int i = 0; i < found.size(); i++) {
            out.add(found.get(i));
        }
        return out;
    }

    @Override
    public List<LivingEntity> activeMatchActors(ServerWorld world, SoccerBallEntity ball) {
        if (ball == null) {
            return Collections.emptyList();
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return Collections.emptyList();
        }
        s.actorCache.clear();
        for (int i = 0; i < s.maidSlots.size(); i++) {
            Entity e = world.getEntity(s.maidSlots.get(i).entityId);
            if (e instanceof EntityMaid && e.isAlive()) {
                s.actorCache.add((EntityMaid) e);
            }
        }
        return s.actorCache;
    }

    @Override
    public int startTeamMatch(ServerWorld world, SoccerBallEntity ball, SoccerFieldSpec spec,
                              boolean is5v5, List<UUID> redIds, List<UUID> blueIds,
                              int difficulty, int durationSec) {
        stopMatch(world, ball);
        MatchSession s = new MatchSession(ball.getUuid(), world, difficulty);
        SESSIONS.put(ball.getUuid(), s);

        bindRoster(s, spec, SoccerFieldSpec.TEAM_RED, redIds, is5v5, false);
        bindRoster(s, spec, SoccerFieldSpec.TEAM_BLUE, blueIds, is5v5, false);

        speakLine(s, world, firstMaidSlot(s, SoccerFieldSpec.TEAM_RED), "voice.ballsports.soccer.kickoff",
                ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        return s.maidSlots.size();
    }

    @Override
    public int startPenaltyWithRoster(ServerWorld world, SoccerBallEntity ball, SoccerFieldSpec spec,
                                      List<UUID> redIds, List<UUID> blueIds,
                                      int difficulty, int rounds) {
        stopMatch(world, ball);
        MatchSession s = new MatchSession(ball.getUuid(), world, difficulty);
        SESSIONS.put(ball.getUuid(), s);

        bindRoster(s, spec, SoccerFieldSpec.TEAM_RED, redIds, false, true);
        bindRoster(s, spec, SoccerFieldSpec.TEAM_BLUE, blueIds, false, true);

        speakLine(s, world, firstMaidSlot(s, SoccerFieldSpec.TEAM_BLUE), "voice.ballsports.soccer.penalty_ready",
                ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        return s.maidSlots.size();
    }

    private void bindRoster(MatchSession s, SoccerFieldSpec spec, int team,
                            List<UUID> ids, boolean is5v5, boolean penaltyMode) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<Entity> live = new ArrayList<Entity>(ids.size());
        for (int i = 0; i < ids.size(); i++) {
            UUID id = ids.get(i);
            if (id == null) continue;
            Entity ent = resolveEntity(s.world, id);
            if (ent instanceof ServerPlayerEntity && ent.isAlive()) {
                live.add(ent);
            } else if (ent instanceof EntityMaid && isTamedMaid((EntityMaid) ent)) {
                live.add(ent);
            }
        }
        if (live.isEmpty()) {
            return;
        }
        // Sort human players first so players naturally occupy leading attacking roles.
        live.sort((a, b) -> {
            boolean pa = a instanceof PlayerEntity;
            boolean pb = b instanceof PlayerEntity;
            if (pa == pb) return 0;
            return pa ? -1 : 1;
        });

        Role[] roles = SoccerTacticalController.assignFormationRoles(live.size(), is5v5);
        for (int i = 0; i < live.size(); i++) {
            Entity ent = live.get(i);
            boolean isPlayer = ent instanceof PlayerEntity;
            Role role;
            if (penaltyMode && !isPlayer && i == live.size() - 1) {
                role = Role.GK;
            } else if (penaltyMode && !isPlayer && i == 0) {
                role = Role.FW;
            } else {
                role = i < roles.length ? roles[i] : Role.FW;
            }
            if (isPlayer) {
                ActorSlot slot = new ActorSlot(ent.getUuid(), team, role, i, true, false);
                s.playerSlots.add(slot);
                s.slotById.put(slot.entityId, slot);
                s.participantPlayers.add(ent.getUuid());
            } else {
                EntityMaid maid = (EntityMaid) ent;
                boolean wasSitting = maid.isMaidInSittingPose();
                if (wasSitting) {
                    maid.setInSittingPose(false);
                }
                maid.getNavigation().stop();
                ActorSlot slot = new ActorSlot(maid.getUuid(), team, role, s.maidSlots.size(), false, wasSitting);
                s.maidSlots.add(slot);
                s.slotById.put(slot.entityId, slot);
                CONTROLLED_MAIDS.add(slot.entityId);
                MaidSportsMovement.playing(maid);
            }
        }
    }

    private static Entity resolveEntity(ServerWorld world, UUID id) {
        if (world.getServer() != null) {
            ServerPlayerEntity p = world.getServer().getPlayerManager().getPlayer(id);
            if (p != null && p.getWorld() == world) {
                return p;
            }
        }
        return world.getEntity(id);
    }

    @Override
    public void stopMatch(ServerWorld world, SoccerBallEntity ball) {
        if (ball == null) {
            return;
        }
        MatchSession s = SESSIONS.remove(ball.getUuid());
        if (s != null) {
            cleanupSession(s);
        }
    }

    @Override
    public void onBallRemoved(SoccerBallEntity ball) {
        if (ball == null) {
            return;
        }
        MatchSession s = SESSIONS.remove(ball.getUuid());
        if (s != null) {
            cleanupSession(s);
        }
    }

    @Override
    public void onServerStopping() {
        for (MatchSession s : new ArrayList<MatchSession>(SESSIONS.values())) {
            cleanupSession(s);
        }
        SESSIONS.clear();
        CONTROLLED_MAIDS.clear();
    }

    @Override
    public void onMatchGoal(ServerWorld world, SoccerBallEntity ball, int scoringTeam) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null) {
            return;
        }
        s.oneTwo.clear();
        s.tactics.clearAllPendingPasses();
        s.goalCelebrationDone = false;
        ActorSlot speaker = firstMaidSlot(s, scoringTeam);
        String key = scoringTeam == SoccerFieldSpec.TEAM_RED
                ? "voice.ballsports.soccer.goal_red"
                : "voice.ballsports.soccer.goal_blue";
        speakLine(s, world, speaker, key, ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
        if (speaker != null) {
            Entity ent = world.getEntity(speaker.entityId);
            if (ent instanceof EntityMaid && ent.isAlive()) {
                ((EntityMaid) ent).swingHand(Hand.MAIN_HAND);
            }
        }
    }

    @Override
    public void onMatchFinished(ServerWorld world, SoccerBallEntity ball, int winnerTeam) {
        MatchSession s = ball != null ? SESSIONS.remove(ball.getUuid()) : null;
        if (s == null) {
            return;
        }
        s.oneTwo.clear();
        ActorSlot speaker = firstMaidSlot(s, winnerTeam != 0 ? winnerTeam : SoccerFieldSpec.TEAM_RED);
        String key = winnerTeam == SoccerFieldSpec.TEAM_RED
                ? "voice.ballsports.soccer.win_red"
                : (winnerTeam == SoccerFieldSpec.TEAM_BLUE
                ? "voice.ballsports.soccer.win_blue"
                : "voice.ballsports.soccer.draw");
        speakLine(s, world, speaker, key, ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
        cleanupSession(s);
    }

    @Override
    public void onPlayerPass(ServerWorld world, ServerPlayerEntity passer, SoccerBallEntity ball) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || passer == null || !ball.matchMode().mode().isTeamMatch()) {
            return;
        }
        int team = teamOf(s, passer.getUuid());
        if (team == 0) {
            return;
        }
        SoccerFieldSpec spec = ball.fieldSpec();
        double pu = spec.toLocalU(passer.getX(), passer.getZ());
        double pw = spec.toLocalW(passer.getX(), passer.getZ());
        double attackDir = team == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
        s.oneTwo.recordPass(passer.getUuid(), team, attackDir, pu, pw, ball.age);

        // Identify the best-aligned allied maid along the player's pass ray and register PendingPass.
        double bvu = ball.simVu();
        double bvw = ball.simVw();
        double bSpd = Math.hypot(bvu, bvw);
        if (bSpd > 2.0) {
            double dirU = bvu / bSpd;
            double dirW = bvw / bSpd;
            UUID bestReceiver = null;
            double bestScore = Double.MAX_VALUE;
            double bestTargetU = ball.simU();
            double bestTargetW = ball.simW();
            for (int i = 0; i < s.maidSlots.size(); i++) {
                ActorSlot ms = s.maidSlots.get(i);
                if (ms.team != team || ms.role.isGoalkeeper()) {
                    continue;
                }
                Entity ent = world.getEntity(ms.entityId);
                if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
                    continue;
                }
                double mu = spec.toLocalU(ent.getX(), ent.getZ());
                double mw = spec.toLocalW(ent.getX(), ent.getZ());
                double du = mu - ball.simU();
                double dw = mw - ball.simW();
                double dist = Math.hypot(du, dw);
                if (dist < 2.0 || dist > 34.0) {
                    continue;
                }
                double proj = du * dirU + dw * dirW;
                if (proj <= 1.0) {
                    continue;
                }
                double cosA = proj / dist;
                if (cosA < 0.78) {
                    continue;
                }
                double perp = Math.abs(du * dirW - dw * dirU);
                double score = perp * 2.2 + dist * 0.25;
                if (score < bestScore) {
                    bestScore = score;
                    bestReceiver = ms.entityId;
                    double projClamped = Math.min(dist, proj);
                    bestTargetU = clamp(ball.simU() + dirU * projClamped, -spec.halfLength + 1.8, spec.halfLength - 1.8);
                    bestTargetW = clamp(ball.simW() + dirW * projClamped, -spec.halfWidth + 1.6, spec.halfWidth - 1.6);
                }
            }
            if (bestReceiver != null) {
                s.tactics.registerPendingPass(passer.getUuid(), bestReceiver, team,
                        bestTargetU, bestTargetW, ball.age, SoccerTacticalController.PENDING_PASS_DEFAULT_TICKS);
            }
        }
    }

    @Override
    public boolean shouldMaidYieldFreeBall(ServerWorld world, SoccerBallEntity ball, UUID maidId) {
        if (ball == null || maidId == null) {
            return false;
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return false;
        }
        int team = teamOf(s, maidId);
        return team != 0 && s.tactics.shouldYieldBallAcquisition(maidId, team, ball.age);
    }

    @Override
    public int teamOfActor(ServerWorld world, SoccerBallEntity ball, UUID actorId) {
        if (ball == null || actorId == null) {
            return SoccerFieldSpec.TEAM_NONE;
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return SoccerFieldSpec.TEAM_NONE;
        }
        return teamOf(s, actorId);
    }

    @Override
    public List<SoccerGoalPredictor.DefenderSnapshot> collectOpponentsForPrediction(
            ServerWorld world, SoccerBallEntity ball, int attackingTeam) {
        if (world == null || ball == null || attackingTeam == SoccerFieldSpec.TEAM_NONE) {
            return Collections.emptyList();
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return Collections.emptyList();
        }
        SoccerFieldSpec spec = ball.fieldSpec();
        int defendingTeam = -attackingTeam;
        List<SoccerGoalPredictor.DefenderSnapshot> out = new ArrayList<SoccerGoalPredictor.DefenderSnapshot>(8);
        double maidSprintCap = SoccerRoleExecutor.maxSprintSpeedMs(s.difficulty);
        double maidGkCap = SoccerRoleExecutor.maxGkSpeedMs(s.difficulty);

        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.team != defendingTeam) {
                continue;
            }
            Entity ent = resolveEntity(world, ps.entityId);
            if (!(ent instanceof ServerPlayerEntity) || !ent.isAlive() || ent.isSpectator()) {
                continue;
            }
            double u = spec.toLocalU(ent.getX(), ent.getZ());
            double y = spec.toLocalY(ent.getY());
            double w = spec.toLocalW(ent.getX(), ent.getZ());
            Vec3d pv = ent.getVelocity().multiply(20.0);
            double vu = spec.vecToLocalU(pv.x, pv.z);
            double vw = spec.vecToLocalW(pv.x, pv.z);
            Vec3d look = Vec3d.fromPolar(0.0F, ent.getYaw());
            double fu = spec.vecToLocalU(look.x, look.z);
            double fw = spec.vecToLocalW(look.x, look.z);
            double defGoalU = attackingTeam == SoccerFieldSpec.TEAM_RED ? spec.halfLength : -spec.halfLength;
            boolean nearGoalAsGk = ps.role.isGoalkeeper()
                    || (Math.abs(u - defGoalU) <= 5.0 && Math.abs(w) <= spec.halfGoalWidth + 2.0);
            out.add(nearGoalAsGk
                    ? SoccerGoalPredictor.DefenderSnapshot.playerGk(u, y, w, vu, vw, fu, fw)
                    : SoccerGoalPredictor.DefenderSnapshot.playerOutfield(u, y, w, vu, vw, fu, fw));
        }

        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            if (ms.team != defendingTeam) {
                continue;
            }
            Entity ent = world.getEntity(ms.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
                continue;
            }
            double u = spec.toLocalU(ent.getX(), ent.getZ());
            double y = spec.toLocalY(ent.getY());
            double w = spec.toLocalW(ent.getX(), ent.getZ());
            Vec3d mv = ent.getVelocity().multiply(20.0);
            double vu = spec.vecToLocalU(mv.x, mv.z);
            double vw = spec.vecToLocalW(mv.x, mv.z);
            Vec3d look = Vec3d.fromPolar(0.0F, ent.getYaw());
            double fu = spec.vecToLocalU(look.x, look.z);
            double fw = spec.vecToLocalW(look.x, look.z);
            if (ms.role.isGoalkeeper()) {
                out.add(SoccerGoalPredictor.DefenderSnapshot.maidGk(u, y, w, vu, vw, fu, fw, maidGkCap, s.difficulty));
            } else {
                out.add(SoccerGoalPredictor.DefenderSnapshot.maidOutfield(u, y, w, vu, vw, fu, fw, maidSprintCap, s.difficulty));
            }
        }
        return out;
    }

    @Override
    public void onPlayerContextCall(ServerWorld world, ServerPlayerEntity player, SoccerBallEntity ball,
                                    boolean requestPass) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || player == null || !ball.matchMode().mode().isTeamMatch()) {
            return;
        }
        int team = teamOf(s, player.getUuid());
        if (team == 0) {
            return;
        }
        if (requestPass) {
            s.tactics.registerPassCall(player.getUuid(), team, ball.age);
            speakLine(s, world, firstMaidSlot(s, team), "voice.ballsports.soccer.call_pass_ack",
                    ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        } else {
            s.tactics.registerPressCall(team, ball.age);
            speakLine(s, world, firstMaidSlot(s, team), "voice.ballsports.soccer.call_press_ack",
                    ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        }
    }

    @Override
    public void tickMatch(ServerWorld world, SoccerBallEntity ball) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return;
        }
        SoccerMatchMode mode = ball.matchMode();
        if (mode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT) {
            tickPenaltyShootout(world, ball, s, mode);
            return;
        }
        if (!mode.mode().isTeamMatch() || mode.phase() == SoccerMatchMode.Phase.FINISHED) {
            return;
        }
        if (mode.phase() == SoccerMatchMode.Phase.GOAL_LOCK) {
            if (!s.goalCelebrationDone) {
                s.goalCelebrationDone = true;
                for (int i = 0; i < s.maidSlots.size(); i++) {
                    Entity e = world.getEntity(s.maidSlots.get(i).entityId);
                    if (e instanceof EntityMaid) {
                        ((EntityMaid) e).getNavigation().stop();
                    }
                }
            }
            return;
        }
        s.goalCelebrationDone = false;

        if (s.teamTackleCooldownRed > 0) s.teamTackleCooldownRed--;
        if (s.teamTackleCooldownBlue > 0) s.teamTackleCooldownBlue--;

        SoccerFieldSpec spec = ball.fieldSpec();
        long nowTick = ball.age;
        s.oneTwo.expireIfStale(nowTick);

        UUID carrierId = ball.carrierUuid();
        if ((carrierId == null && s.lastSeenCarrierId != null)
                || (carrierId != null && !carrierId.equals(s.lastSeenCarrierId))) {
            s.lastSeenCarrierId = carrierId;
            s.carrierAcquiredTick = carrierId != null ? nowTick : -1000L;
            if (carrierId != null) {
                int newTeam = teamOf(s, carrierId);
                s.oneTwo.onPossessionChanged(carrierId, newTeam, nowTick);
                s.tactics.onPossessionChanged(carrierId, newTeam, nowTick);
            }
        }

        // Build lightweight reused snapshot list (<= 10 actors total for 5v5).
        s.snapshotCache.clear();
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            Entity ent = resolveEntity(world, ps.entityId);
            if (!(ent instanceof ServerPlayerEntity) || !ent.isAlive()) {
                continue;
            }
            Vec3d pv = ent.getVelocity().multiply(20.0);
            s.snapshotCache.add(new AgentSnapshot(
                    ent.getUuid(), ps.team, ps.role,
                    spec.toLocalU(ent.getX(), ent.getZ()),
                    spec.toLocalW(ent.getX(), ent.getZ()),
                    spec.vecToLocalU(pv.x, pv.z),
                    spec.vecToLocalW(pv.x, pv.z),
                    true));
        }
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot slot = s.maidSlots.get(i);
            if (slot.kickCooldown > 0) slot.kickCooldown--;
            if (slot.tackleCooldown > 0) slot.tackleCooldown--;
            if (slot.missPause > 0) slot.missPause--;
            Entity ent = world.getEntity(slot.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
                continue;
            }
            EntityMaid m = (EntityMaid) ent;
            MaidSportsMovement.playing(m);
            Vec3d mv = m.getVelocity().multiply(20.0);
            s.snapshotCache.add(new AgentSnapshot(
                    m.getUuid(), slot.team, slot.role,
                    spec.toLocalU(m.getX(), m.getZ()),
                    spec.toLocalW(m.getX(), m.getZ()),
                    spec.vecToLocalU(mv.x, mv.z),
                    spec.vecToLocalW(mv.x, mv.z),
                    false));
        }

        int carrierTeam = carrierId == null ? 0 : teamOf(s, carrierId);
        BallSnapshot ballSnap = new BallSnapshot(
                ball.simU(), ball.simY(), ball.simW(),
                ball.simVu(), ball.simVy(), ball.simVw(),
                carrierId, carrierTeam);

        // Anti-deadlock detection: break close-range AI clumps after 1.5s.
        boolean forceClearance = s.tactics.tickDeadlockCheck(ballSnap, s.snapshotCache);
        // Layer 1: Low-frequency throttled tactical controller (every 5 ticks).
        s.tactics.updateIfDue(nowTick, false, spec, ballSnap, s.snapshotCache);

        double baseSkill = SoccerRoleExecutor.skillForDifficulty(s.difficulty);
        int tackleCdBase = SoccerRoleExecutor.tackleCooldownForDifficulty(s.difficulty);
        Entity carrierEntity = carrierId != null ? resolveEntity(world, carrierId) : null;
        boolean carrierSneaking = carrierEntity != null && carrierEntity.isSneaking();
        boolean carrierCutbackProtected = ball.possession().isCutbackProtected(nowTick);

        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot slot = s.maidSlots.get(i);
            Entity ent = world.getEntity(slot.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
                continue;
            }
            EntityMaid maid = (EntityMaid) ent;
            AgentSnapshot selfSnap = findSnapshot(s.snapshotCache, slot.entityId);
            if (selfSnap == null) {
                continue;
            }

            if (slot.missPause > 0) {
                // Brief pause after a missed tackle so human players can genuinely dribble past!
                maid.getNavigation().stop();
                enforceSpeedCap(maid, slot, 0.5, s.velClampScratch);
                faceWorldPoint(maid, spec.toWorldX(ball.simU(), ball.simW()), spec.toWorldZ(ball.simU(), ball.simW()));
                continue;
            }

            TacticalOrder tOrder = s.tactics.orderFor(slot.entityId);
            UUID passCaller = s.tactics.activePassRequestCaller(slot.team, nowTick);

            AgentSnapshot oneTwoTarget = null;
            if (slot.entityId.equals(carrierId) && s.oneTwo.isActive() && s.oneTwo.passerId() != null) {
                AgentSnapshot passerSnap = findSnapshot(s.snapshotCache, s.oneTwo.passerId());
                if (passerSnap != null && passerSnap.team == slot.team) {
                    double oppDist = SoccerRoleExecutor.nearestOpponentDist(slot.team, passerSnap.u, passerSnap.w, s.snapshotCache);
                    if (s.oneTwo.shouldTriggerReturnPass(slot.entityId, nowTick, passerSnap.u, passerSnap.w, oppDist)) {
                        oneTwoTarget = passerSnap;
                    }
                }
            }

            int heldTicks = slot.entityId.equals(carrierId) ? (int) Math.max(0L, nowTick - s.carrierAcquiredTick) : 0;
            boolean canTackleNow = slot.tackleCooldown <= 0
                    && s.getTeamTackleCooldown(slot.team) <= 0
                    && ball.possession().canStealNow(slot.entityId, nowTick);

            ExecutionOrder ex = SoccerRoleExecutor.decide(
                    selfSnap, tOrder, spec, ballSnap, s.snapshotCache, passCaller, oneTwoTarget,
                    s.difficulty, baseSkill, heldTicks, forceClearance, canTackleNow);

            double wx = spec.toWorldX(ex.moveU, ex.moveW);
            double wz = spec.toWorldZ(ex.moveU, ex.moveW);
            double dxNav = Double.isNaN(slot.lastNavX) ? 99.0 : (wx - slot.lastNavX);
            double dzNav = Double.isNaN(slot.lastNavZ) ? 99.0 : (wz - slot.lastNavZ);
            if (((nowTick + slot.index) % 3 == 0) || maid.getNavigation().isIdle()
                    || dxNav * dxNav + dzNav * dzNav > 0.49) {
                slot.lastNavX = wx;
                slot.lastNavZ = wz;
                maid.getNavigation().startMovingTo(wx, spec.originY, wz, ex.moveSpeed);
            }
            enforceSpeedCap(maid, slot, ex.maxSpeedMs, s.velClampScratch);
            faceWorldPoint(maid, spec.toWorldX(ball.simU(), ball.simW()), spec.toWorldZ(ball.simU(), ball.simW()));

            if (ex.attemptGkSave && slot.role.isGoalkeeper() && slot.kickCooldown <= 0) {
                double latOffset = Math.abs(ball.simW() - selfSnap.w);
                double incomingSpd = Math.hypot(ball.simVu(), ball.simVw());
                boolean saved = SoccerRoleExecutor.evaluateGkSaveSuccess(
                        latOffset, ball.simY(), incomingSpd, baseSkill, s.rng.nextDouble());
                double outU = slot.team == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
                if (saved && ball.tryActorSave(maid, SoccerRoleExecutor.GK_SAVE_REACH_MAX,
                        SoccerRoleExecutor.GK_BASE_SAVE_HEIGHT, outU)) {
                    slot.kickCooldown = 16;
                    byte diveSide = (ball.simW() >= selfSnap.w ? 1 : -1) * (slot.team == SoccerFieldSpec.TEAM_RED ? 1 : -1) >= 0
                            ? (byte) 1 : (byte) -1;
                    Soccer.broadcastAnim(maid, Soccer.ANIM_GK_DIVE, 1.0F, diveSide);
                    maid.swingHand(Hand.MAIN_HAND);
                    speakLine(s, world, slot, "voice.ballsports.soccer.gk_save",
                            nowTick, nowTick, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
                }
            }

            // Explicit windup + cooldown + difficulty/pose probability tackle (never strips on contact!).
            if (ex.attemptSteal && canTackleNow && carrierTeam != 0 && carrierTeam != slot.team) {
                slot.tackleWindup++;
                if (slot.tackleWindup >= SoccerRoleExecutor.TACKLE_WINDUP_TICKS) {
                    slot.tackleWindup = 0;
                    slot.tackleCooldown = tackleCdBase;
                    s.setTeamTackleCooldown(slot.team, SoccerRoleExecutor.TEAM_TACKLE_STAGGER_TICKS);
                    Soccer.broadcastAnim(maid, Soccer.ANIM_TACKLE_LUNGE, 0.90F, (byte) 0);
                    boolean success = SoccerRoleExecutor.evaluateTackleSuccess(
                            s.difficulty, carrierSneaking, carrierCutbackProtected, s.rng.nextDouble());
                    if (success && ball.tryActorAcquireOrSteal(maid, false, false)) {
                        slot.kickCooldown = 10;
                        maid.swingHand(Hand.MAIN_HAND);
                    } else {
                        slot.missPause = SoccerRoleExecutor.TACKLE_MISS_PAUSE_TICKS;
                        maid.getNavigation().stop();
                    }
                }
            } else {
                slot.tackleWindup = 0;
            }

            if (ex.kickIntent != KickIntent.NONE && slot.kickCooldown <= 0) {
                double worldDirX = spec.vecToWorldX(ex.aimU, ex.aimW);
                double worldDirZ = spec.vecToWorldZ(ex.aimU, ex.aimW);
                SoccerPossessionState.KickAction act = ex.kickIntent == KickIntent.SHOOT || ex.kickIntent == KickIntent.CLEAR
                        ? SoccerPossessionState.KickAction.SHOOT
                        : SoccerPossessionState.KickAction.PASS;
                if (ball.tryActorKick(maid, act, ex.kickCharge, worldDirX, worldDirZ, ex.kickPitchDeg, 0.0F)) {
                    slot.kickCooldown = ex.kickIntent == KickIntent.CLEAR ? 18 : 12;
                    maid.swingHand(Hand.MAIN_HAND);
                    if (ex.kickIntent == KickIntent.PASS || ex.kickIntent == KickIntent.THROUGH_PASS) {
                        if (ex.passTargetId != null) {
                            double passDist = Math.hypot(ex.passTargetU - selfSnap.u, ex.passTargetW - selfSnap.w);
                            double estSec = SoccerRoleExecutor.estimatePassTravelTimeSec(
                                    passDist, ex.kickCharge, ex.kickIntent == KickIntent.THROUGH_PASS ? 3.8 : 2.5);
                            int pendingTicks = Math.max(16, Math.min(60, (int) Math.ceil(estSec * 20.0) + 14));
                            s.tactics.registerPendingPass(slot.entityId, ex.passTargetId, slot.team,
                                    ex.passTargetU, ex.passTargetW, nowTick, pendingTicks);
                        }
                        // Give-and-go: after passing to a player or teammate maid, burst into forward support space!
                        s.tactics.registerGiveAndGo(slot.entityId, slot.team, nowTick);
                    }
                    if (ex.kickIntent == KickIntent.THROUGH_PASS) {
                        s.oneTwo.clear();
                        speakLine(s, world, slot, "voice.ballsports.soccer.one_two",
                                nowTick, nowTick, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
                    } else if (ex.kickIntent == KickIntent.SHOOT) {
                        speakLine(s, world, slot, "voice.ballsports.soccer.shoot",
                                nowTick, nowTick, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
                    }
                }
            }
        }
    }

    private void tickPenaltyShootout(ServerWorld world, SoccerBallEntity ball,
                                     MatchSession s, SoccerMatchMode mode) {
        SoccerFieldSpec spec = ball.fieldSpec();
        int turnTeam = mode.currentTurnTeam();
        int defSide = mode.currentPenaltyDefendingGoalSide();
        ActorSlot defGk = findMaidRoleSlot(s, -turnTeam, Role.GK);
        ActorSlot aiShooter = findMaidRoleSlot(s, turnTeam, Role.FW);
        double skill = SoccerRoleExecutor.skillForDifficulty(s.difficulty);

        if (mode.phase() == SoccerMatchMode.Phase.PENALTY_AIMING) {
            s.penaltyAimWaitTicks++;
            if (defGk != null) {
                Entity e = world.getEntity(defGk.entityId);
                if (e instanceof EntityMaid && e.isAlive()) {
                    EntityMaid gk = (EntityMaid) e;
                    MaidSportsMovement.playing(gk);
                    double gkU = defSide * (spec.halfLength - 1.15);
                    if (ball.age % 6 == 0) {
                        gk.getNavigation().startMovingTo(spec.toWorldX(gkU, 0.0), spec.originY, spec.toWorldZ(gkU, 0.0),
                                SoccerRoleExecutor.navSpeedMultiplierFor(SoccerRoleExecutor.GK_POSITION_SPEED_MS));
                    }
                    enforceSpeedCap(gk, defGk, SoccerRoleExecutor.GK_POSITION_SPEED_MS, s.velClampScratch);
                    faceWorldPoint(gk, spec.toWorldX(ball.simU(), ball.simW()), spec.toWorldZ(ball.simU(), ball.simW()));
                }
            }
            if (aiShooter != null && s.penaltyAimWaitTicks >= 36) {
                Entity e = world.getEntity(aiShooter.entityId);
                if (e instanceof EntityMaid && e.isAlive()) {
                    EntityMaid fw = (EntityMaid) e;
                    MaidSportsMovement.playing(fw);
                    double spotU = spec.penaltySpotU(defSide);
                    double targetX = spec.toWorldX(spotU - defSide * 0.8, 0.0);
                    double targetZ = spec.toWorldZ(spotU - defSide * 0.8, 0.0);
                    if (fw.squaredDistanceTo(targetX, spec.originY, targetZ) > 2.2 * 2.2) {
                        if (ball.age % 4 == 0) {
                            fw.getNavigation().startMovingTo(targetX, spec.originY, targetZ,
                                    SoccerRoleExecutor.navSpeedMultiplierFor(SoccerRoleExecutor.JOG_RECOVERY_SPEED_MS));
                        }
                        enforceSpeedCap(fw, aiShooter, SoccerRoleExecutor.JOG_RECOVERY_SPEED_MS, s.velClampScratch);
                    } else {
                        double cornerW = (s.rng.nextBoolean() ? 1.0 : -1.0) * spec.halfGoalWidth * (0.55 + s.rng.nextDouble() * 0.28);
                        double goalU = defSide * spec.halfLength;
                        double dirX = spec.vecToWorldX(goalU - ball.simU(), cornerW - ball.simW());
                        double dirZ = spec.vecToWorldZ(goalU - ball.simU(), cornerW - ball.simW());
                        if (ball.tryActorKick(fw, SoccerPossessionState.KickAction.SHOOT,
                                0.72F + s.rng.nextFloat() * 0.20F, dirX, dirZ, -3.5, 0.0F)) {
                            fw.swingHand(Hand.MAIN_HAND);
                            s.penaltyAimWaitTicks = 0;
                        }
                    }
                }
            }
        } else if (mode.phase() == SoccerMatchMode.Phase.PENALTY_IN_FLIGHT) {
            s.penaltyAimWaitTicks = 0;
            if (defGk != null) {
                Entity e = world.getEntity(defGk.entityId);
                if (e instanceof EntityMaid && e.isAlive()) {
                    EntityMaid gk = (EntityMaid) e;
                    MaidSportsMovement.playing(gk);
                    double predW = SoccerRoleExecutor.predictGoalLineW(
                            new BallSnapshot(ball.simU(), ball.simY(), ball.simW(),
                                    ball.simVu(), ball.simVy(), ball.simVw(), null, 0),
                            defSide * (spec.halfLength - 0.9), spec.halfGoalWidth * 0.92);
                    double moveW = Double.isNaN(predW) ? 0.0 : predW;
                    double gkU = defSide * (spec.halfLength - 1.1);
                    double gkCap = SoccerRoleExecutor.maxGkSpeedMs(s.difficulty);
                    gk.getNavigation().startMovingTo(spec.toWorldX(gkU, moveW), spec.originY, spec.toWorldZ(gkU, moveW),
                            SoccerRoleExecutor.navSpeedMultiplierFor(gkCap));
                    enforceSpeedCap(gk, defGk, gkCap, s.velClampScratch);
                    double lat = Math.abs(ball.simW() - spec.toLocalW(gk.getX(), gk.getZ()));
                    double incomingSpd = Math.hypot(ball.simVu(), ball.simVw());
                    if (defGk.kickCooldown <= 0
                            && SoccerRoleExecutor.evaluateGkSaveSuccess(lat, ball.simY(), incomingSpd, skill, s.rng.nextDouble())) {
                        double outU = defSide > 0 ? -1.0 : 1.0;
                        if (ball.tryActorSave(gk, SoccerRoleExecutor.GK_SAVE_REACH_MAX,
                                SoccerRoleExecutor.GK_BASE_SAVE_HEIGHT, outU)) {
                            defGk.kickCooldown = 16;
                            byte diveSide = (ball.simW() >= spec.toLocalW(gk.getX(), gk.getZ()) ? 1 : -1)
                                    * (defSide > 0 ? -1 : 1) >= 0 ? (byte) 1 : (byte) -1;
                            Soccer.broadcastAnim(gk, Soccer.ANIM_GK_DIVE, 1.0F, diveSide);
                            gk.swingHand(Hand.MAIN_HAND);
                            speakLine(s, world, defGk, "voice.ballsports.soccer.gk_save",
                                    ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
                        }
                    }
                }
            }
        } else {
            s.penaltyAimWaitTicks = 0;
            if (defGk != null && defGk.kickCooldown > 0) {
                defGk.kickCooldown--;
            }
        }
    }

    @Override
    public String diagnostics(SoccerBallEntity ball) {
        MatchSession s = ball != null ? SESSIONS.get(ball.getUuid()) : null;
        if (s == null) {
            return "tlm=ready maids=0";
        }
        return "tlm=ready maids=" + s.maidSlots.size()
                + " players=" + s.playerSlots.size()
                + " diff=" + s.difficulty
                + " redPhase=" + s.tactics.teamPhase(SoccerFieldSpec.TEAM_RED)
                + " bluePhase=" + s.tactics.teamPhase(SoccerFieldSpec.TEAM_BLUE)
                + " oneTwo=" + s.oneTwo.isActive();
    }

    /** Smoothly releases every player-brought maid back to normal AI; NEVER discards or harms maids. */
    private void cleanupSession(MatchSession s) {
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot slot = s.maidSlots.get(i);
            CONTROLLED_MAIDS.remove(slot.entityId);
            Entity e = s.world.getEntity(slot.entityId);
            if (e instanceof EntityMaid) {
                EntityMaid m = (EntityMaid) e;
                m.getNavigation().stop();
                m.getBrain().forget(MemoryModuleType.WALK_TARGET);
                m.getBrain().forget(MemoryModuleType.LOOK_TARGET);
                MaidSportsMovement.release(m);
                if (slot.wasSitting) {
                    m.setInSittingPose(true);
                }
            }
        }
        s.maidSlots.clear();
        s.playerSlots.clear();
        s.slotById.clear();
        s.participantPlayers.clear();
        s.tactics.reset();
        s.oneTwo.clear();
        s.dialogue.clear();
    }

    private void speakLine(MatchSession s, ServerWorld world, ActorSlot slot, String key,
                           long eventTick, long nowTick, int perMaidCooldown) {
        if (slot == null || s.participantPlayers.isEmpty()) {
            return;
        }
        if (!s.dialogue.tryAcquire(slot.entityId, key, eventTick, nowTick,
                SoccerDialogueGuard.DEFAULT_MAX_AGE_TICKS, perMaidCooldown,
                SoccerDialogueGuard.DEFAULT_TEAM_EVENT_COOLDOWN_TICKS)) {
            return;
        }
        Entity ent = world.getEntity(slot.entityId);
        if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
            return;
        }
        MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(world, ent, key, s.participantPlayers, DIALOGUE_RADIUS, false, true);
    }

    private static ActorSlot firstMaidSlot(MatchSession s, int team) {
        for (int i = 0; i < s.maidSlots.size(); i++) {
            if (s.maidSlots.get(i).team == team) {
                return s.maidSlots.get(i);
            }
        }
        return s.maidSlots.isEmpty() ? null : s.maidSlots.get(0);
    }

    private static ActorSlot findMaidRoleSlot(MatchSession s, int team, Role role) {
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot slot = s.maidSlots.get(i);
            if (slot.team == team && slot.role == role) {
                return slot;
            }
        }
        return null;
    }

    private static int teamOf(MatchSession s, UUID id) {
        ActorSlot slot = s.slotById.get(id);
        return slot != null ? slot.team : 0;
    }

    private static AgentSnapshot findSnapshot(List<AgentSnapshot> list, UUID id) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                return list.get(i);
            }
        }
        return null;
    }

    /**
     * Enforces an explicit real horizontal speed hard cap (m/s) on both the entity's velocity vector
     * and actual per-tick XZ displacement so maids never exceed their tactical/difficulty envelope.
     */
    private static void enforceSpeedCap(EntityMaid maid, ActorSlot slot, double maxSpeedMs, double[] scratch) {
        double maxStepBlocks = Math.max(0.02, maxSpeedMs * SoccerPhysics.TICK_DT);
        if (!Double.isNaN(slot.prevWorldX) && !Double.isNaN(slot.prevWorldZ)) {
            double dx = maid.getX() - slot.prevWorldX;
            double dz = maid.getZ() - slot.prevWorldZ;
            double stepDist = Math.hypot(dx, dz);
            if (stepDist > maxStepBlocks && stepDist < 4.0) {
                double scale = maxStepBlocks / stepDist;
                double clampedX = slot.prevWorldX + dx * scale;
                double clampedZ = slot.prevWorldZ + dz * scale;
                maid.setPosition(clampedX, maid.getY(), clampedZ);
            }
        }
        Vec3d vel = maid.getVelocity();
        if (SoccerRoleExecutor.clampHorizontalVelocity(vel.x * 20.0, vel.z * 20.0, maxSpeedMs, scratch)) {
            maid.setVelocity(scratch[0] * SoccerPhysics.TICK_DT, vel.y, scratch[1] * SoccerPhysics.TICK_DT);
            maid.velocityModified = true;
        }
        slot.prevWorldX = maid.getX();
        slot.prevWorldZ = maid.getZ();
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static void faceWorldPoint(EntityMaid maid, double tx, double tz) {
        float yaw = (float) (MathHelper.atan2(tz - maid.getZ(), tx - maid.getX()) * 57.29577951308232) - 90.0F;
        maid.setYaw(yaw);
        maid.setHeadYaw(yaw);
        maid.bodyYaw = yaw;
    }
}
