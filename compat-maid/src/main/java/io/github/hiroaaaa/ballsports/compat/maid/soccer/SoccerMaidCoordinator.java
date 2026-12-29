package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.ExecutionOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.KickIntent;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.Role;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerAerial;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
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
        long strideTick = -1000;
        double prevWorldX = Double.NaN;
        double prevWorldZ = Double.NaN;
        int kickCooldown;
        int aerialRetry;
        int tackleCooldown;
        int tackleWindup;
        int missPause;
        int gkRecoveryUntil;
        int gkDiveReadyAt;
        int gkReholdIgnoreTicks;
        int gkThrowWindup;
        double pendingThrowAimU;
        double pendingThrowAimW;
        double pendingThrowTargetU;
        double pendingThrowTargetW;
        float pendingThrowCharge;
        UUID pendingThrowTargetId;
        double pendingThrowPitch;
        boolean designatedPenaltyKicker;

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
        final MaidNewVoice.Tracker voiceTracker = new MaidNewVoice.Tracker();
        final Random rng = new Random();
        final List<LivingEntity> actorCache = new ArrayList<LivingEntity>(10);
        final List<AgentSnapshot> snapshotCache = new ArrayList<AgentSnapshot>(12);
        final double[] velClampScratch = new double[2];
        final double[] holdClampScratch = new double[2];
        final SoccerGoalPredictor.MaidKeeper keeper = new SoccerGoalPredictor.MaidKeeper();
        ActorSlot trackingKeeper;
        int lastFlightTick = -1;
        UUID lastShooter;
        UUID lastSeenCarrierId;
        UUID kickoffTakerId;
        UUID setPieceTakerId;
        long carrierAcquiredTick = -1000L;
        int teamTackleCooldownRed;
        int teamTackleCooldownBlue;
        int penaltyAimWaitTicks;
        int kickoffHoldElapsed;
        int setPieceHoldElapsed;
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
        if (!MaidSportsMovement.hasSportsTask(maid)) {
            return false;
        }
        return !MaidSportsMovement.atCards(maid)
                && !MaidSportsMovement.atXiangqi(maid)
                && !MaidSportsMovement.atWhacAMole(maid)
                && !MaidSportsMovement.atMoleRoulette(maid);
    }

    @Override
    public boolean hasNearbyWrongTaskMaid(ServerWorld world, Vec3d center, double halfX, double halfZ) {
        if (world == null || center == null) {
            return false;
        }
        Box box = new Box(
                center.x - halfX, center.y - 8.0, center.z - halfZ,
                center.x + halfX, center.y + 10.0, center.z + halfZ);
        List<EntityMaid> found = LoadedArea.entities(world, EntityMaid.class, box,
                m -> m != null && m.isAlive() && m.isTamed() && m.getOwnerUuid() != null
                        && !m.hasVehicle() && !MaidSportsMovement.hasSportsTask(m));
        return !found.isEmpty();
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
    public void collectRosterEntityIds(ServerWorld world, SoccerBallEntity ball,
                                       List<Integer> redOut, List<Integer> blueOut) {
        if (ball == null || world == null) {
            return;
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return;
        }
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            Entity e = resolveEntity(world, ps.entityId);
            if (e != null && e.isAlive() && !e.isSpectator()) {
                (ps.team == SoccerFieldSpec.TEAM_RED ? redOut : blueOut).add(Integer.valueOf(e.getId()));
            }
        }
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            Entity e = world.getEntity(ms.entityId);
            if (e != null && e.isAlive()) {
                (ms.team == SoccerFieldSpec.TEAM_RED ? redOut : blueOut).add(Integer.valueOf(e.getId()));
            }
        }
    }

    @Override
    public void onSetPieceReset(ServerWorld world, SoccerBallEntity ball,
                                SoccerMatchMode.RestartType type, int restartTeam,
                                double spotU, double spotW, int defendingEndSide) {
        if (ball == null || world == null) {
            return;
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return;
        }
        arrangeSetPieceFormation(s, world, ball.fieldSpec(), type, restartTeam, spotU, spotW, defendingEndSide);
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
        return startTeamMatch(world, ball, spec, is5v5, redIds, blueIds,
                Collections.<String, UUID>emptyMap(), Collections.<String, UUID>emptyMap(),
                difficulty, durationSec);
    }

    @Override
    public int startTeamMatch(ServerWorld world, SoccerBallEntity ball, SoccerFieldSpec spec,
                              boolean is5v5, List<UUID> redIds, List<UUID> blueIds,
                              Map<String, UUID> redLineup, Map<String, UUID> blueLineup,
                              int difficulty, int durationSec) {
        stopMatch(world, ball);
        MatchSession s = new MatchSession(ball.getUuid(), world, difficulty);
        SESSIONS.put(ball.getUuid(), s);

        bindRoster(s, spec, SoccerFieldSpec.TEAM_RED, redIds, redLineup, is5v5, false);
        bindRoster(s, spec, SoccerFieldSpec.TEAM_BLUE, blueIds, blueLineup, is5v5, false);
        teleportAllToKickoffFormation(s, world, ball, spec, ball.matchMode().kickoffTeam());

        speakSoccerVoice(s, world, firstMaidSlot(s, SoccerFieldSpec.TEAM_RED),
                s.rng.nextBoolean() ? MaidNewVoice.SOCCER_KICKOFF_1 : MaidNewVoice.SOCCER_KICKOFF_2,
                ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        return s.maidSlots.size();
    }

    @Override
    public int startPenaltyWithRoster(ServerWorld world, SoccerBallEntity ball, SoccerFieldSpec spec,
                                      List<UUID> redIds, List<UUID> blueIds,
                                      int difficulty, int rounds) {
        return startPenaltyWithRoster(world, ball, spec, redIds, blueIds,
                Collections.<String, UUID>emptyMap(), Collections.<String, UUID>emptyMap(),
                difficulty, rounds);
    }

    @Override
    public int startPenaltyWithRoster(ServerWorld world, SoccerBallEntity ball, SoccerFieldSpec spec,
                                      List<UUID> redIds, List<UUID> blueIds,
                                      Map<String, UUID> redLineup, Map<String, UUID> blueLineup,
                                      int difficulty, int rounds) {
        stopMatch(world, ball);
        MatchSession s = new MatchSession(ball.getUuid(), world, difficulty);
        SESSIONS.put(ball.getUuid(), s);

        bindRoster(s, spec, SoccerFieldSpec.TEAM_RED, redIds, redLineup, false, true);
        bindRoster(s, spec, SoccerFieldSpec.TEAM_BLUE, blueIds, blueLineup, false, true);
        teleportAllToPenaltyFormation(s, world, spec, ball.matchMode());

        ActorSlot readySpeaker = firstMaidSlot(s, ball.matchMode().currentTurnTeam());
        speakSoccerVoice(s, world, readySpeaker, MaidNewVoice.SOCCER_PENALTY_KICK,
                ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        return s.maidSlots.size();
    }

    @Override
    public int matchDifficulty(ServerWorld world, SoccerBallEntity ball) {
        if (ball == null) return 1;
        MatchSession s = SESSIONS.get(ball.getUuid());
        return (s != null && s.world == world) ? s.difficulty : 1;
    }

    @Override
    public void onKickoffReset(ServerWorld world, SoccerBallEntity ball, int kickoffTeam) {
        if (world == null || ball == null) {
            return;
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return;
        }
        teleportAllToKickoffFormation(s, world, ball, ball.fieldSpec(), kickoffTeam);
        ActorSlot speaker = firstMaidSlot(s, kickoffTeam);
        speakSoccerVoice(s, world, speaker,
                s.rng.nextBoolean() ? MaidNewVoice.SOCCER_CONCEDE_2 : MaidNewVoice.SOCCER_KICKOFF_2,
                ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
    }

    @Override
    public void onNextPenaltyKick(ServerWorld world, SoccerBallEntity ball) {
        if (world == null || ball == null) {
            return;
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return;
        }
        s.penaltyAimWaitTicks = 0;
        teleportAllToPenaltyFormation(s, world, ball.fieldSpec(), ball.matchMode());
    }

    @Override
    public void onCloseupShot(ServerWorld world, SoccerBallEntity ball, LivingEntity shooter, int attackingTeam) {
        if (world == null || ball == null) {
            return;
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return;
        }
        ActorSlot slot = shooter != null ? s.slotById.get(shooter.getUuid()) : null;
        if (slot == null || slot.isPlayer) {
            slot = firstMaidSlot(s, attackingTeam);
        }
        speakSoccerVoice(s, world, slot,
                (ball.age & 1) == 0 ? MaidNewVoice.SOCCER_CLOSEUP_1 : MaidNewVoice.SOCCER_CLOSEUP_2,
                ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
    }

    @Override
    public void onActorSteal(ServerWorld world, SoccerBallEntity ball, LivingEntity stealer) {
        if (world == null || ball == null || stealer == null) {
            return;
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return;
        }
        ActorSlot slot = s.slotById.get(stealer.getUuid());
        if (slot != null && !slot.isPlayer) {
            speakSoccerVoice(s, world, slot, MaidNewVoice.SOCCER_TACKLE_1,
                    ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        }
    }

    private void bindRoster(MatchSession s, SoccerFieldSpec spec, int team,
                            List<UUID> ids, Map<String, UUID> configuredLineup,
                            boolean is5v5, boolean penaltyMode) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<Entity> live = new ArrayList<Entity>(ids.size());
        for (int i = 0; i < ids.size(); i++) {
            UUID id = ids.get(i);
            if (id == null || s.slotById.containsKey(id)) continue;
            Entity ent = resolveEntity(s.world, id);
            if (ent instanceof ServerPlayerEntity && ent.isAlive() && !ent.isSpectator()) {
                live.add(ent);
            } else if (ent instanceof EntityMaid && isTamedMaid((EntityMaid) ent)) {
                live.add(ent);
            }
        }
        if (live.isEmpty()) {
            return;
        }
        // Sort human players first so unassigned players naturally occupy leading attacking roles.
        live.sort((a, b) -> {
            boolean pa = a instanceof PlayerEntity;
            boolean pb = b instanceof PlayerEntity;
            if (pa == pb) return 0;
            return pa ? -1 : 1;
        });

        // Resolve configured lineup assignments strictly via authoritative pure resolver (filters offline UUIDs,
        // prevents duplicate GK when a human player occupies GK, and aligns partial 5v5 rosters cleanly).
        List<UUID> liveIds = new ArrayList<UUID>(live.size());
        Set<UUID> livePlayerIds = new HashSet<UUID>();
        for (int i = 0; i < live.size(); i++) {
            Entity ent = live.get(i);
            liveIds.add(ent.getUuid());
            if (ent instanceof PlayerEntity) {
                livePlayerIds.add(ent.getUuid());
            }
        }
        Map<UUID, Role> resolvedRoles = SoccerTacticalController.resolveTeamRoles(
                liveIds, livePlayerIds, configuredLineup, is5v5, penaltyMode);

        UUID explicitPenKickerId = null;
        if (configuredLineup != null && !configuredLineup.isEmpty()) {
            for (Map.Entry<String, UUID> entry : configuredLineup.entrySet()) {
                String key = entry.getKey();
                UUID memberId = entry.getValue();
                if (key != null && memberId != null && liveIds.contains(memberId)
                        && ("PEN_KICKER".equalsIgnoreCase(key) || "KICKER".equalsIgnoreCase(key))) {
                    explicitPenKickerId = memberId;
                    break;
                }
            }
        }

        for (int i = 0; i < live.size(); i++) {
            Entity ent = live.get(i);
            boolean isPlayer = ent instanceof PlayerEntity;
            Role role = resolvedRoles.get(ent.getUuid());
            if (s.slotById.containsKey(ent.getUuid())) continue;
            if (role == null) {
                role = Role.FW;
            }
            boolean isDesignatedPen = explicitPenKickerId != null && explicitPenKickerId.equals(ent.getUuid());
            if (isPlayer) {
                ActorSlot slot = new ActorSlot(ent.getUuid(), team, role, i, true, false);
                slot.designatedPenaltyKicker = isDesignatedPen;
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
                slot.designatedPenaltyKicker = isDesignatedPen;
                s.maidSlots.add(slot);
                s.slotById.put(slot.entityId, slot);
                CONTROLLED_MAIDS.add(slot.entityId);
                MaidSportsMovement.playing(maid);
            }
        }
    }

    /** Maps scoreboard lineup slot keys (GK/DF/FW/LDF/RDF/LMF/RMF/PEN_KICKER) cleanly to AI Roles. */
    public static Role parseLineupRoleKey(String roleKey) {
        return Role.fromLineupKey(roleKey);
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
    public void onMatchGoal(ServerWorld world, SoccerBallEntity ball, int scoringTeam, UUID scorerId) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null) {
            return;
        }
        s.oneTwo.clear();
        s.tactics.clearAllPendingPasses();
        s.goalCelebrationDone = false;

        // Teammate cheers must not replace the scorer's synchronized solo animation.
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            Entity ent = world.getEntity(ms.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
                continue;
            }
            EntityMaid maid = (EntityMaid) ent;
            maid.getNavigation().stop();
            if (ms.team == scoringTeam && !ms.entityId.equals(scorerId)) {
                Soccer.broadcastAnim(maid, Soccer.celebrationAction(i + ball.age), 1.0F, (byte) 1);
                maid.swingHand(Hand.MAIN_HAND);
                if (maid.isOnGround()) {
                    maid.addVelocity(0.0, 0.24, 0.0);
                    maid.velocityModified = true;
                }
                world.spawnParticles(ParticleTypes.HAPPY_VILLAGER,
                        maid.getX(), maid.getY() + 1.35, maid.getZ(), 6, 0.35, 0.25, 0.35, 0.04);
                world.spawnParticles(ParticleTypes.NOTE,
                        maid.getX(), maid.getY() + 1.65, maid.getZ(), 2, 0.25, 0.15, 0.25, 0.02);
            }
        }

        ActorSlot scorerSpeaker = firstMaidSlot(s, scoringTeam);
        if (scorerSpeaker != null && scorerSpeaker.team == scoringTeam) {
            speakSoccerVoice(s, world, scorerSpeaker,
                    s.rng.nextBoolean() ? MaidNewVoice.SOCCER_GOAL_1 : MaidNewVoice.SOCCER_GOAL_2,
                    ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
        } else {
            ActorSlot concedeSpeaker = firstMaidSlot(s, -scoringTeam);
            if (concedeSpeaker != null) {
                speakSoccerVoice(s, world, concedeSpeaker, MaidNewVoice.SOCCER_CONCEDE_1,
                        ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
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
        if (winnerTeam != SoccerFieldSpec.TEAM_NONE) {
            ActorSlot winSpeaker = firstMaidSlotStrict(s, winnerTeam);
            if (winSpeaker != null) {
                Entity ent = world.getEntity(winSpeaker.entityId);
                if (ent instanceof EntityMaid && ent.isAlive()) {
                    Soccer.broadcastAnim(ent, Soccer.celebrationAction(ball.age), 1.0F, (byte) 1);
                }
                speakSoccerVoice(s, world, winSpeaker, MaidNewVoice.SOCCER_WIN_1,
                        ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
            } else {
                ActorSlot loseSpeaker = firstMaidSlotStrict(s, -winnerTeam);
                if (loseSpeaker != null) {
                    speakSoccerVoice(s, world, loseSpeaker, MaidNewVoice.SOCCER_LOSE_1,
                            ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
                }
            }
        } else {
            ActorSlot drawSpeaker = firstMaidSlot(s, SoccerFieldSpec.TEAM_RED);
            if (drawSpeaker != null) {
                speakSoccerVoice(s, world, drawSpeaker, MaidNewVoice.SOCCER_LOSE_1,
                        ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
            }
        }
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
        ActorSlot slot = s.slotById.get(maidId);
        if (slot == null) return false;
        // Generic foot traps must never bypass a graded save, landing stun or dive cooldown.
        if (slot.role.isGoalkeeper() && (ball.age < slot.gkRecoveryUntil
                || ball.simVu() * SoccerFieldSpec.attackSign(slot.team) < -0.6
                || Math.hypot(Math.hypot(ball.simVu(), ball.simVw()), ball.simVy())
                > SoccerGoalPredictor.GK_HOLD_MAX_CATCH_SPEED_MS)) {
            return true;
        }
        return s.tactics.shouldYieldBallAcquisition(maidId, slot.team, ball.age);
    }

    @Override
    public boolean isKeeper(ServerWorld world, SoccerBallEntity ball, UUID id) {
        MatchSession session = SESSIONS.get(ball.getUuid());
        ActorSlot slot = session != null && session.world == world ? session.slotById.get(id) : null;
        return slot != null && slot.role.isGoalkeeper();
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
    public List<SoccerGoalPredictor.DefenderSnapshot> collectOpponentsForPrediction(UUID shooterId,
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
        boolean penalty = ball.matchMode().mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT;

        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.entityId.equals(shooterId) || (penalty && !ball.matchMode().allowsPenaltySave(ps.entityId))) {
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
            if (ms.entityId.equals(shooterId)) {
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
            if (penalty && !ball.matchMode().allowsPenaltySave(ms.entityId)) continue;
            if (ms.team == defendingTeam && (ms.role.isGoalkeeper() || penalty)) {
                out.add(keeperSnapshot(s, ms, ball, u, w));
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
            speakSoccerVoice(s, world, firstMaidSlotStrict(s, team), MaidNewVoice.SOCCER_CALL_1,
                    ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        } else {
            s.tactics.registerPressCall(team, ball.age);
            speakSoccerVoice(s, world, firstMaidSlotStrict(s, team), MaidNewVoice.SOCCER_DEFEND_1,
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

        // Pre-match ceremony lock (INTRO_TOSS + INTRO_COUNTDOWN): freeze all maids cleanly at kickoff spots facing center.
        if (mode.isPreMatchIntro()) {
            SoccerFieldSpec introSpec = ball.fieldSpec();
            for (int i = 0; i < s.maidSlots.size(); i++) {
                ActorSlot ms = s.maidSlots.get(i);
                Entity e = world.getEntity(ms.entityId);
                if (!(e instanceof EntityMaid) || !e.isAlive()) continue;
                EntityMaid maid = (EntityMaid) e;
                MaidSportsMovement.playing(maid);
                maid.getNavigation().stop();
                maid.getBrain().forget(MemoryModuleType.WALK_TARGET);
                maid.setVelocity(0.0, Math.min(0.0, maid.getVelocity().y), 0.0);
                maid.velocityModified = true;
                if (!Double.isNaN(ms.prevWorldX) && !Double.isNaN(ms.prevWorldZ)) {
                    double dx = maid.getX() - ms.prevWorldX;
                    double dz = maid.getZ() - ms.prevWorldZ;
                    if (dx * dx + dz * dz > 0.15 * 0.15) {
                        maid.refreshPositionAndAngles(ms.prevWorldX, maid.getY(), ms.prevWorldZ, maid.getYaw(), 0.0F);
                    }
                }
                faceWorldPoint(maid, introSpec.originX, introSpec.originZ);
            }
            return;
        }

        if (mode.isKickoffHold()) {
            tickKickoffHold(world, ball, s, mode);
            return;
        }
        s.kickoffHoldElapsed = 0;

        if (mode.isOutWhistle()) {
            for (int i = 0; i < s.maidSlots.size(); i++) {
                Entity e = world.getEntity(s.maidSlots.get(i).entityId);
                if (e instanceof EntityMaid) {
                    ((EntityMaid) e).getNavigation().stop();
                }
            }
            return;
        }
        if (mode.isSetPieceHold()) {
            tickSetPieceHold(world, ball, s, mode);
            return;
        }
        s.setPieceHoldElapsed = 0;

        if (s.teamTackleCooldownRed > 0) s.teamTackleCooldownRed--;
        if (s.teamTackleCooldownBlue > 0) s.teamTackleCooldownBlue--;

        SoccerFieldSpec spec = ball.fieldSpec();
        long nowTick = ball.age;
        s.oneTwo.expireIfStale(nowTick);

        UUID carrierId = ball.carrierUuid();
        if ((carrierId == null && s.lastSeenCarrierId != null)
                || (carrierId != null && !carrierId.equals(s.lastSeenCarrierId))) {
            for (ActorSlot defender : s.maidSlots) defender.tackleWindup = 0;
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
            // Server player velocity can be zero between movement packets. Measure the actual stride.
            double dx = ent.getX() - ps.prevWorldX, dz = ent.getZ() - ps.prevWorldZ;
            if (ps.strideTick == nowTick - 1 && Math.hypot(dx,dz) <= .75) {
                pv = new Vec3d(dx / SoccerPhysics.TICK_DT, 0, dz / SoccerPhysics.TICK_DT);
            }
            ps.prevWorldX = ent.getX();
            ps.prevWorldZ = ent.getZ();
            ps.strideTick = nowTick;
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
            if (slot.gkReholdIgnoreTicks > 0) {
                if (ball.lastTouchTeam() == -slot.team) {
                    slot.gkReholdIgnoreTicks = 0;
                } else {
                    slot.gkReholdIgnoreTicks--;
                }
            }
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
                carrierId, carrierTeam,
                ball.possession().isGkHeld(), ball.possession().gkHoldTeam(),
                ball.lastTouchTeam());

        // Anti-deadlock detection: break close-range AI clumps after 1.5s.
        boolean forceClearance = s.tactics.tickDeadlockCheck(ballSnap, s.snapshotCache);
        // Layer 1: Low-frequency throttled tactical controller (every 5 ticks, difficulty-aware!).
        s.tactics.updateIfDue(nowTick, false, spec, ballSnap, s.snapshotCache, s.difficulty);

        double baseSkill = SoccerRoleExecutor.skillForDifficulty(s.difficulty);
        int tackleCdBase = SoccerRoleExecutor.tackleCooldownForDifficulty(s.difficulty);
        int tackleWindupReq = SoccerRoleExecutor.tackleWindupForDifficulty(s.difficulty);
        Entity carrierEntity = carrierId != null ? resolveEntity(world, carrierId) : null;
        boolean carrierSneaking = (carrierEntity != null && carrierEntity.isSneaking())
                || ball.possession().dribbleMode() == SoccerPossessionState.DribbleMode.SHIELD;
        boolean carrierCutbackProtected = ball.possession().isCutbackProtected(nowTick);
        AgentSnapshot holder = carrierId == null ? null : findSnapshot(s.snapshotCache, carrierId);
        boolean exposed = s.difficulty >= 3 && holder != null && holder.playerControlled
                && !carrierSneaking && !carrierCutbackProtected && Math.hypot(holder.vu, holder.vw) < .6
                && Math.hypot(ball.simVu(), ball.simVw()) < 1.0;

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

            if (ball.inFlight(slot.entityId)) {
                maid.getNavigation().stop();
                faceWorldPoint(maid, spec.toWorldX(ball.simU(), ball.simW()), spec.toWorldZ(ball.simU(), ball.simW()));
                continue;
            }
            double goalU = SoccerFieldSpec.attackSign(slot.team) * spec.halfLength;
            if (!slot.role.isGoalkeeper() && carrierId == null && maid.isOnGround()
                    && slot.kickCooldown <= 0 && ball.age >= slot.aerialRetry
                    && ball.simY() >= .95 && ball.simVy() < 2
                    && Math.hypot(goalU - selfSnap.u, selfSnap.w) < 16
                    && Math.hypot(ball.simU() - selfSnap.u, ball.simW() - selfSnap.w) < 6
                    && ball.aerialArrival(selfSnap.u, selfSnap.w) > 0) {
                slot.aerialRetry = ball.age + 14;
                double du = goalU - ball.simU();
                double dw = -Math.copySign(spec.halfGoalWidth * .68, ball.simW()) - ball.simW();
                if (s.rng.nextDouble() < SoccerAerial.chance(s.difficulty)
                        && ball.startFlight(maid, spec.vecToWorldX(du, dw), spec.vecToWorldZ(du, dw),
                        0, .9F, 0, s.difficulty)) {
                    maid.getNavigation().stop();
                    slot.kickCooldown = 16;
                    continue;
                }
            }
            if (slot.role.isGoalkeeper()) {
                if (nowTick < slot.gkRecoveryUntil || (ball.carrierUuid() == null
                        && ball.simVu() * SoccerFieldSpec.attackSign(slot.team) < -0.6)) {
                    // Incoming shots use the substep interception clock, never a second navigation impulse.
                    maid.getNavigation().stop();
                    maid.setVelocity(0.0, maid.getVelocity().y, 0.0);
                    faceWorldPoint(maid, spec.toWorldX(ball.simU(), ball.simW()), spec.toWorldZ(ball.simU(), ball.simW()));
                    continue;
                }
                // Two-stage Maid GK_THROW release right at frame ~6 of the 14-tick overhand throw!
                if (slot.gkThrowWindup > 0) {
                    slot.gkThrowWindup--;
                    maid.getNavigation().stop();
                    faceWorldPoint(maid,
                            spec.toWorldX(slot.pendingThrowTargetU, slot.pendingThrowTargetW),
                            spec.toWorldZ(slot.pendingThrowTargetU, slot.pendingThrowTargetW));
                    if (slot.gkThrowWindup == 0 && ball.possession().isGkHeld()
                            && slot.entityId.equals(ball.carrierUuid())) {
                        double dirX = spec.vecToWorldX(slot.pendingThrowAimU, slot.pendingThrowAimW);
                        double dirZ = spec.vecToWorldZ(slot.pendingThrowAimU, slot.pendingThrowAimW);
                        if (ball.tryActorGkThrow(maid, slot.pendingThrowCharge, dirX, dirZ, slot.pendingThrowPitch)) {
                            finishKeeperPass(s, slot, selfSnap, maid, nowTick);
                            speakSoccerVoice(s, world, slot, MaidNewVoice.SOCCER_PASS_1,
                                    nowTick, nowTick, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
                        }
                    }
                    continue;
                }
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
            // Close space during first-touch protection. Only the actual challenge needs permission.
            boolean canClose = slot.tackleCooldown <= 0 && s.getTeamTackleCooldown(slot.team) <= 0;
            boolean canTackleNow = canClose && ball.possession().canStealNow(slot.entityId, nowTick);
            boolean pressReady = s.difficulty >= 2 ? canClose : canTackleNow;
            Vec3d facing = Vec3d.fromPolar(0.0F, maid.bodyYaw);

            boolean intercept = tOrder != null && (tOrder.primaryPresser || tOrder.secondDefenderLaneCut)
                    && carrierTeam == -slot.team && !ballSnap.gkHeld && !slot.role.isGoalkeeper()
                    && SoccerRoleExecutor.drivingAtGoal(holder, s.difficulty);
            ExecutionOrder ex = intercept
                    ? SoccerRoleExecutor.interceptRun(selfSnap, holder, ballSnap, spec, s.difficulty,
                            tOrder.secondDefenderLaneCut, ball.possession().protectedUntilTick() - nowTick)
                    : SoccerRoleExecutor.decide(
                    selfSnap, tOrder, spec, ballSnap, s.snapshotCache, passCaller, oneTwoTarget,
                    s.difficulty, baseSkill, heldTicks, forceClearance, pressReady);

            double runCap = ball.tired(slot.entityId) ? Math.min(5.5, ex.maxSpeedMs) : ex.maxSpeedMs;
            // Direct GK_HOLD pickup inside own small box (immediately stops box clumping!),
            // strictly blocked during 28-tick anti-rehold immunity window after throwing/punting!
            if (ex.attemptGkHold && slot.role.isGoalkeeper() && !ball.possession().isGkHeld()
                    && slot.gkReholdIgnoreTicks <= 0
                    && !ball.possession().isGkReholdIgnored(slot.entityId, nowTick)) {
                if (ball.tryActorGkHold(maid, slot.team, 46)) {
                    slot.kickCooldown = 8;
                    maid.getNavigation().stop();
                    continue;
                }
            }

            double wx = spec.toWorldX(ex.moveU, ex.moveW);
            double wz = spec.toWorldZ(ex.moveU, ex.moveW);
            if (slot.entityId.equals(carrierId) && !ball.possession().isGkHeld()) {
                if (ball.simY() >= .60) {
                    faceWorldPoint(maid, spec.toWorldX(ball.simU(), ball.simW()), spec.toWorldZ(ball.simU(), ball.simW()));
                    continue;
                }
                double du = ball.simU() - selfSnap.u, dw = ball.simW() - selfSnap.w;
                double fu = ex.kickIntent == KickIntent.NONE ? ex.moveU - selfSnap.u : ex.aimU;
                double fw = ex.kickIntent == KickIntent.NONE ? ex.moveW - selfSnap.w : ex.aimW;
                double len = Math.hypot(fu, fw);
                if (len > 0.001 && !SoccerPossessionState.inFront(du, dw, fu, fw)) {
                    faceWorldPoint(maid, spec.toWorldX(selfSnap.u + fu, selfSnap.w + fw),
                            spec.toWorldZ(selfSnap.u + fu, selfSnap.w + fw));
                    if (Math.hypot(du, dw) <= 1.35) {
                        // Step around the ball, keeping the intended heading until the foot can reach it.
                        double side = Math.hypot(du, dw) > 1.15 ? 0 : (du * fw > dw * fu ? -0.45 : 0.45);
                        double u = ball.simU() - (fu * 0.8 - fw * side) / len;
                        double w = ball.simW() - (fw * 0.8 + fu * side) / len;
                        approachOnPitch(maid, spec.toWorldX(u, w), spec.toWorldZ(u, w), runCap, 0);
                        enforceSpeedCap(maid, slot, runCap, s.velClampScratch);
                    }
                    continue;
                }
            }
            double dxNav = Double.isNaN(slot.lastNavX) ? 99.0 : (wx - slot.lastNavX);
            double dzNav = Double.isNaN(slot.lastNavZ) ? 99.0 : (wz - slot.lastNavZ);
            boolean pressing = tOrder != null && (tOrder.primaryPresser || intercept) && carrierTeam == -slot.team
                    && !ballSnap.gkHeld && pressReady;
            boolean receiving = tOrder != null && tOrder.isPendingPassReceiver && carrierId == null;
            boolean shielding = slot.entityId.equals(carrierId) && ex.shield && ex.kickIntent == KickIntent.NONE;
            if (intercept) {
                approachOnPitch(maid, wx, wz, runCap, .05);
            } else if ((pressing || receiving || shielding) && Math.hypot(wx - maid.getX(), wz - maid.getZ()) <= 4) {
                approachOnPitch(maid, wx, wz, runCap, pressing ? .72 : .30);
            } else if (((nowTick + slot.index) % 3 == 0) || maid.getNavigation().isIdle()
                    || dxNav * dxNav + dzNav * dzNav > 0.49) {
                slot.lastNavX = wx;
                slot.lastNavZ = wz;
                maid.getNavigation().startMovingTo(wx, spec.originY, wz, ex.moveSpeed);
            }
            enforceSpeedCap(maid, slot, runCap, s.velClampScratch);
            if (slot.entityId.equals(carrierId) && ex.kickIntent == KickIntent.NONE) {
                // Looking back at a trailing ball would reverse the next dribble touch.
                faceWorldPoint(maid, wx, wz);
                ball.guideMaidDribble(slot.entityId, ex.shield, ex.sprint);
            } else {
                faceWorldPoint(maid, spec.toWorldX(ball.simU(), ball.simW()), spec.toWorldZ(ball.simU(), ball.simW()));
            }

            // Explicit windup + cooldown + difficulty/pose probability tackle (never strips on contact!).
            // Wind up on the approach; the actual challenge still requires a facing, reachable ball.
            boolean preparing = intercept && pressing && !ex.attemptSteal
                    && Math.hypot(ballSnap.u - selfSnap.u, ballSnap.w - selfSnap.w) < 4.5;
            if (preparing) {
                slot.tackleWindup = Math.min(tackleWindupReq - 1, slot.tackleWindup + 1);
            } else if (ex.attemptSteal && pressing
                    && carrierId.equals(ball.carrierUuid())
                    && SoccerRoleExecutor.facingTackle(ball.simU() - selfSnap.u, ball.simW() - selfSnap.w,
                            spec.vecToLocalU(facing.x, facing.z), spec.vecToLocalW(facing.x, facing.z))) {
                slot.tackleWindup = Math.min(tackleWindupReq, slot.tackleWindup + 1);
                if (canTackleNow && slot.tackleWindup >= tackleWindupReq) {
                    slot.tackleWindup = 0;
                    slot.tackleCooldown = exposed ? tackleCdBase / 2 : tackleCdBase;
                    s.setTeamTackleCooldown(slot.team, intercept ? 6 : SoccerRoleExecutor.TEAM_TACKLE_STAGGER_TICKS);
                    ball.spendEffort(slot.entityId, 6);
                    Soccer.broadcastAnim(maid, Soccer.ANIM_TACKLE_LUNGE, 0.90F, (byte) 0);
                    boolean success = SoccerRoleExecutor.evaluateTackleSuccess(
                            s.difficulty, carrierSneaking, carrierCutbackProtected,
                            s.rng.nextDouble() * (intercept && !carrierSneaking && !carrierCutbackProtected ? .84 : 1));
                    if (success && ball.tryActorAcquireOrSteal(maid, true, false)) {
                        slot.kickCooldown = s.difficulty >= 3 ? 2 : 10;
                        if (exposed && outletAfterSteal(s, slot, maid, ball, holder)) slot.kickCooldown = 8;
                        maid.swingHand(Hand.MAIN_HAND);
                    } else {
                        slot.missPause = SoccerRoleExecutor.TACKLE_MISS_PAUSE_TICKS;
                        maid.getNavigation().stop();
                    }
                }
            } else {
                slot.tackleWindup = 0;
            }

            // Maid GK_THROW / GK_PUNT execution from GK_HOLD with 2-phase overhand throw windup!
            if ((ex.kickIntent == KickIntent.GK_THROW || ex.kickIntent == KickIntent.GK_PUNT)
                    && slot.role.isGoalkeeper() && ball.possession().isGkHeld()
                    && slot.entityId.equals(ball.carrierUuid())) {
                slot.pendingThrowAimU = ex.aimU;
                slot.pendingThrowAimW = ex.aimW;
                slot.pendingThrowTargetU = ex.passTargetU;
                slot.pendingThrowTargetW = ex.passTargetW;
                slot.pendingThrowCharge = ex.kickCharge;
                slot.pendingThrowTargetId = ex.passTargetId;
                slot.pendingThrowPitch = ex.kickPitchDeg;
                if (ex.kickIntent == KickIntent.GK_PUNT) {
                    double dirX = spec.vecToWorldX(ex.aimU, ex.aimW);
                    double dirZ = spec.vecToWorldZ(ex.aimU, ex.aimW);
                    if (ball.tryActorGkPunt(maid, ex.kickCharge, dirX, dirZ, ex.kickPitchDeg)) {
                        finishKeeperPass(s, slot, selfSnap, maid, nowTick);
                    }
                } else {
                    Soccer.broadcastAnim(maid, Soccer.ANIM_GK_HOLD, -1.0F, (byte) 1);
                    Soccer.broadcastAnim(maid, Soccer.ANIM_GK_THROW, 0.85F, (byte) 1);
                    slot.gkThrowWindup = 6; // Releases ball cleanly at ~0.42 progress of 14-tick GK_THROW!
                }
                continue;
            }

            if (ex.kickIntent != KickIntent.NONE && slot.kickCooldown <= 0) {
                SoccerRoleExecutor.Launch launch = SoccerRoleExecutor.planKick(spec, selfSnap, ex, s.snapshotCache,
                        ball.simU(), ball.simY(), ball.simW(), s.difficulty, s.rng.nextDouble() * 2 - 1);
                double worldDirX = spec.vecToWorldX(launch.u, launch.w);
                double worldDirZ = spec.vecToWorldZ(launch.u, launch.w);
                faceWorldPoint(maid, maid.getX() + worldDirX, maid.getZ() + worldDirZ);
                if (ball.tryActorKick(maid, launch.action, launch.charge, worldDirX, worldDirZ, launch.pitch,
                        launch.swipe, ex.kickIntent == KickIntent.SHOOT, s.difficulty)) {
                    slot.kickCooldown = ex.kickIntent == KickIntent.CLEAR ? 16 : (s.difficulty >= 3 ? 8 : 11);
                    maid.swingHand(Hand.MAIN_HAND);
                    if (ex.kickIntent == KickIntent.PASS || ex.kickIntent == KickIntent.THROUGH_PASS) {
                        if (ex.passTargetId != null) {
                            double passDist = Math.hypot(ex.passTargetU - selfSnap.u, ex.passTargetW - selfSnap.w);
                            double estSec = SoccerRoleExecutor.estimatePassTravelTimeSec(
                                    passDist, launch.charge, ex.kickIntent == KickIntent.THROUGH_PASS ? 3.8 : 2.5);
                            int pendingTicks = Math.max(16, Math.min(60, (int) Math.ceil(estSec * 20.0) + 14));
                            s.tactics.registerPendingPass(slot.entityId, ex.passTargetId, slot.team,
                                    ex.passTargetU, ex.passTargetW, nowTick, pendingTicks);
                        }
                        // Give-and-go: after passing to a player or teammate maid, burst into forward support space!
                        s.tactics.registerGiveAndGo(slot.entityId, slot.team, nowTick);
                    }
                    if (s.difficulty == 4 && ex.passTargetId != null) {
                        s.oneTwo.recordPass(slot.entityId, slot.team, SoccerFieldSpec.attackSign(slot.team),
                                selfSnap.u, selfSnap.w, nowTick);
                    }
                    if (ex.kickIntent == KickIntent.THROUGH_PASS) {
                        if (s.difficulty < 4) s.oneTwo.clear();
                        speakSoccerVoice(s, world, slot,
                                oneTwoTarget != null ? MaidNewVoice.SOCCER_ONETWO_1 : MaidNewVoice.SOCCER_PASS_2,
                                nowTick, nowTick, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
                    } else if (ex.kickIntent == KickIntent.PASS) {
                        boolean wideCross = Math.abs(selfSnap.w) >= spec.halfWidth * 0.45
                                && Math.abs(ex.passTargetU) >= spec.halfLength - spec.penaltyAreaDepth - 3.0;
                        speakSoccerVoice(s, world, slot,
                                wideCross ? MaidNewVoice.SOCCER_PASS_3 : MaidNewVoice.SOCCER_PASS_1,
                                nowTick, nowTick, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
                    } else if (ex.kickIntent == KickIntent.SHOOT) {
                        speakSoccerVoice(s, world, slot, MaidNewVoice.SOCCER_SHOOT_1,
                                nowTick, nowTick, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
                    }
                }
            }
        }
    }

    private static void finishKeeperPass(MatchSession s, ActorSlot slot, AgentSnapshot self,
                                         EntityMaid maid, long nowTick) {
        slot.kickCooldown = 16;
        slot.gkReholdIgnoreTicks = SoccerPossessionState.GK_REHOLD_IGNORE_TICKS;
        maid.swingHand(Hand.MAIN_HAND);
        if (slot.pendingThrowTargetId != null) {
            double dist = Math.hypot(slot.pendingThrowTargetU - self.u, slot.pendingThrowTargetW - self.w);
            int ticks = Math.max(20, Math.min(60, (int) Math.ceil(dist * 1.4) + 14));
            s.tactics.registerPendingPass(slot.entityId, slot.pendingThrowTargetId, slot.team,
                    slot.pendingThrowTargetU, slot.pendingThrowTargetW, nowTick, ticks);
        }
    }

    private void tickPenaltyShootout(ServerWorld world, SoccerBallEntity ball,
                                     MatchSession s, SoccerMatchMode mode) {
        SoccerFieldSpec spec = ball.fieldSpec();
        int turnTeam = mode.currentTurnTeam();
        int defSide = mode.currentPenaltyDefendingGoalSide();
        UUID resolvedGkId = resolvePenaltyGkId(s, world, -turnTeam);
        UUID resolvedKickerId = resolvePenaltyKickerId(s, world, turnTeam);
        mode.setPenaltyParticipants(resolvedKickerId, resolvedGkId);
        ActorSlot defGkSlot = resolvedGkId != null ? s.slotById.get(resolvedGkId) : null;
        ActorSlot defGk = (defGkSlot != null && !defGkSlot.isPlayer) ? defGkSlot : null;
        ActorSlot kickerSlot = resolvedKickerId != null ? s.slotById.get(resolvedKickerId) : null;
        ActorSlot aiShooter = (kickerSlot != null && !kickerSlot.isPlayer) ? kickerSlot : null;

        if (mode.phase() == SoccerMatchMode.Phase.PENALTY_AIMING) {
            s.penaltyAimWaitTicks++;
            if (defGk != null) {
                Entity e = world.getEntity(defGk.entityId);
                if (e instanceof EntityMaid && e.isAlive()) {
                    EntityMaid gk = (EntityMaid) e;
                    MaidSportsMovement.playing(gk);
                    double gkU = defSide * (spec.halfLength - 1.15);
                    double cap = SoccerRoleExecutor.maxGkSpeedMs(s.difficulty);
                    if (ball.age % 6 == 0) {
                        gk.getNavigation().startMovingTo(spec.toWorldX(gkU, 0.0), spec.originY, spec.toWorldZ(gkU, 0.0),
                                SoccerRoleExecutor.navSpeedMultiplierFor(cap));
                    }
                    enforceSpeedCap(gk, defGk, cap, s.velClampScratch);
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
                                0.72F + s.rng.nextFloat() * 0.20F, dirX, dirZ, -3.5, 0.0F, true, s.difficulty)) {
                            fw.swingHand(Hand.MAIN_HAND);
                            s.penaltyAimWaitTicks = 0;
                            speakSoccerVoice(s, world, aiShooter, MaidNewVoice.SOCCER_PENALTY_KICK,
                                    ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
                        }
                    }
                }
            }
        } else {
            s.penaltyAimWaitTicks = 0;
        }
    }

    private static SoccerGoalPredictor.DefenderSnapshot keeperSnapshot(MatchSession s, ActorSlot slot,
                                                                         SoccerBallEntity ball, double u, double w) {
        int age = ball.age;
        return SoccerGoalPredictor.DefenderSnapshot.maidGk(u, 0.0, w, 0.0, 0.0,
                SoccerFieldSpec.attackSign(slot.team), 0.0, s.difficulty,
                Math.max(0, slot.gkRecoveryUntil - age), Math.max(0, slot.gkDiveReadyAt - age), ball.keeperRoll());
    }

    // A stationary opponent can block a straight counter. Play away from their feet on the winning touch.
    private static boolean outletAfterSteal(MatchSession s, ActorSlot slot, EntityMaid maid,
                                            SoccerBallEntity ball, AgentSnapshot holder) {
        SoccerFieldSpec field = ball.fieldSpec();
        double u = ball.simU(), w = ball.simW();
        double awayU = u - holder.u, awayW = w - holder.w;
        double range = 19;
        AgentSnapshot target = null;
        for (AgentSnapshot mate : s.snapshotCache) {
            if (mate.team != slot.team || mate.role.isGoalkeeper() || mate.id.equals(slot.entityId)) continue;
            double du = mate.u - u, dw = mate.w - w;
            double d = Math.hypot(du, dw);
            if (d > 3 && d < range && du * awayU + dw * awayW >= 0) {
                target = mate;
                range = d;
            }
        }
        double du = target != null ? target.u - u : awayU * .3;
        double dw = target != null ? target.w - w : Math.copySign(1, Math.abs(awayW) > .15 ? awayW : -w);
        double x = field.vecToWorldX(du, dw), z = field.vecToWorldZ(du, dw);
        faceWorldPoint(maid, maid.getX() + x, maid.getZ() + z);
        return ball.tryActorKick(maid, SoccerPossessionState.KickAction.PASS,
                target == null ? 0F : (float) (range / 25), x, z, 0, 0, false, s.difficulty);
    }

    @Override
    public SoccerGoalPredictor.MaidKeeper prepareKeeper(ServerWorld world, SoccerBallEntity ball) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world || Math.abs(ball.simVu()) <= 0.6) return null;
        SoccerMatchMode mode = ball.matchMode();
        int team = ball.simVu() > 0.0 ? SoccerFieldSpec.TEAM_BLUE : SoccerFieldSpec.TEAM_RED;
        ActorSlot slot = mode.mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT
                ? s.slotById.get(resolvePenaltyGkId(s, world, team)) : findMaidRoleSlot(s, team, Role.GK);
        if (slot == null || slot.isPlayer || !mode.allowsPenaltySave(slot.entityId)
                || ball.possession().isGkReholdIgnored(slot.entityId, ball.age)) return null;
        Entity ent = world.getEntity(slot.entityId);
        if (!(ent instanceof EntityMaid) || !ent.isAlive()) return null;
        SoccerFieldSpec f = ball.fieldSpec();
        if (s.trackingKeeper != slot || s.lastFlightTick != ball.age - 1
                || !java.util.Objects.equals(s.lastShooter, ball.lastKickerUuid())) {
            s.trackingKeeper = slot;
            s.lastShooter = ball.lastKickerUuid();
            s.keeper.start(keeperSnapshot(s, slot, ball, f.toLocalU(ent.getX(), ent.getZ()),
                    f.toLocalW(ent.getX(), ent.getZ())), team, f);
        }
        s.lastFlightTick = ball.age;
        return s.keeper;
    }

    @Override
    public void finishKeeper(ServerWorld world, SoccerBallEntity ball) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.trackingKeeper == null) return;
        ActorSlot slot = s.trackingKeeper;
        Entity ent = world.getEntity(slot.entityId);
        if (!(ent instanceof EntityMaid) || !ent.isAlive()) return;
        EntityMaid maid = (EntityMaid) ent;
        SoccerFieldSpec f = ball.fieldSpec();
        maid.getNavigation().stop();
        maid.setVelocity(0.0, maid.getVelocity().y, 0.0);
        double step = SoccerRoleExecutor.maxGkSpeedMs(s.difficulty) * SoccerPhysics.TICK_DT;
        double dw = clamp(s.keeper.positionW() - f.toLocalW(maid.getX(), maid.getZ()), -step, step);
        Vec3d shift = new Vec3d(f.vecToWorldX(0, dw), 0.0, f.vecToWorldZ(0, dw));
        if (Math.abs(dw) > 1.0e-6 && LoadedArea.space(world, maid, maid.getBoundingBox().offset(shift))) {
            maid.move(MovementType.SELF, shift);
        }
        slot.prevWorldX = maid.getX();
        slot.prevWorldZ = maid.getZ();
        double outU = SoccerFieldSpec.attackSign(slot.team);
        if (s.keeper.diving() && ball.age >= slot.gkDiveReadyAt) {
            double side = ball.simW() - f.toLocalW(maid.getX(), maid.getZ());
            if (!f.alongX) side = -side;
            slot.gkDiveReadyAt = ball.age + SoccerRoleExecutor.gkDiveCooldownTicks(s.difficulty);
            slot.gkRecoveryUntil = ball.age + 9 + SoccerRoleExecutor.gkRecoveryTicks(s.difficulty);
            Soccer.broadcastAnim(maid, Soccer.ANIM_GK_DIVE, 1.0F, (byte) (side * outU >= 0.0 ? 1 : -1));
            world.spawnParticles(ParticleTypes.POOF, maid.getX(), maid.getY() + 0.2, maid.getZ(),
                    5, 0.20, 0.08, 0.20, 0.03);
        }
        if (!s.keeper.saved()) return;
        s.trackingKeeper = null;
        int save = ball.tryActorSaveGraded(maid, s.keeper.reach() + 1.0e-6,
                SoccerRoleExecutor.GK_BASE_SAVE_HEIGHT, outU, true);
        if (save == 0) return;
        if (save == 1) maid.swingHand(Hand.MAIN_HAND);
        MaidNewVoice voice = ball.matchMode().mode() == SoccerMatchMode.Mode.PENALTY_SHOOTOUT
                ? MaidNewVoice.SOCCER_PENALTY_SAVE
                : (s.rng.nextBoolean() ? MaidNewVoice.SOCCER_SAVE_1 : MaidNewVoice.SOCCER_SAVE_2);
        speakSoccerVoice(s, world, slot, voice, ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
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
        s.voiceTracker.reset();
        s.kickoffTakerId = null;
        s.kickoffHoldElapsed = 0;
        s.setPieceTakerId = null;
        s.setPieceHoldElapsed = 0;
    }

    /** Arranges set-piece taker, corner/goal-kick support slots, and legal defender clearance on restart. */
    private void arrangeSetPieceFormation(MatchSession s, ServerWorld world, SoccerFieldSpec spec,
                                          SoccerMatchMode.RestartType type, int restartTeam,
                                          double ballU, double ballW, int defendingEndSide) {
        if (s == null || world == null || spec == null || type == null || type == SoccerMatchMode.RestartType.NONE) {
            return;
        }
        s.tactics.reset();
        s.oneTwo.clear();
        s.setPieceHoldElapsed = 0;
        s.lastSeenCarrierId = null;

        // Designate 1 set-piece taker on restartTeam honoring GK role (GOAL_KICK -> GK; THROW_IN/CORNER -> non-GK).
        UUID takerId = null;
        if (type == SoccerMatchMode.RestartType.GOAL_KICK) {
            for (int i = 0; i < s.playerSlots.size(); i++) {
                ActorSlot ps = s.playerSlots.get(i);
                if (ps.team == restartTeam && ps.role.isGoalkeeper()) {
                    Entity ent = resolveEntity(world, ps.entityId);
                    if (ent instanceof ServerPlayerEntity && ent.isAlive() && !ent.isSpectator()) {
                        takerId = ps.entityId;
                        break;
                    }
                }
            }
            if (takerId == null) {
                ActorSlot gkMaid = findMaidRoleSlot(s, restartTeam, Role.GK);
                if (gkMaid != null) {
                    Entity ent = world.getEntity(gkMaid.entityId);
                    if (ent instanceof EntityMaid && ent.isAlive()) {
                        takerId = gkMaid.entityId;
                    }
                }
            }
        }
        if (takerId == null) {
            for (int i = 0; i < s.playerSlots.size(); i++) {
                ActorSlot ps = s.playerSlots.get(i);
                if (ps.team == restartTeam && (type == SoccerMatchMode.RestartType.GOAL_KICK || !ps.role.isGoalkeeper())) {
                    Entity ent = resolveEntity(world, ps.entityId);
                    if (ent instanceof ServerPlayerEntity && ent.isAlive() && !ent.isSpectator()) {
                        takerId = ps.entityId;
                        break;
                    }
                }
            }
        }
        if (takerId == null) {
            ActorSlot best = null;
            double bestScore = Double.MAX_VALUE;
            for (int i = 0; i < s.maidSlots.size(); i++) {
                ActorSlot ms = s.maidSlots.get(i);
                if (ms.team != restartTeam) continue;
                Entity ent = world.getEntity(ms.entityId);
                if (!(ent instanceof EntityMaid) || !ent.isAlive()) continue;
                if (type == SoccerMatchMode.RestartType.GOAL_KICK && ms.role.isGoalkeeper()) {
                    best = ms;
                    break;
                }
                if (type != SoccerMatchMode.RestartType.GOAL_KICK && ms.role.isGoalkeeper() && s.maidSlots.size() > 1) {
                    continue;
                }
                double d = Math.hypot(spec.toLocalU(ent.getX(), ent.getZ()) - ballU,
                        spec.toLocalW(ent.getX(), ent.getZ()) - ballW);
                if (d < bestScore) {
                    bestScore = d;
                    best = ms;
                }
            }
            if (best != null) {
                takerId = best.entityId;
            }
        }
        s.setPieceTakerId = takerId;

        int rTypeId = type.id;
        SoccerFieldSpec.FormationPoint takerSlot = spec.computeSetPieceTakerSlot(rTypeId, ballU, ballW, defendingEndSide);

        // Reposition taker & clamp encroaching players cleanly.
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            Entity ent = resolveEntity(world, ps.entityId);
            if (!(ent instanceof ServerPlayerEntity) || !ent.isAlive() || ent.isSpectator()) continue;
            if (ps.entityId.equals(takerId)) {
                safeTeleportActor(world, ent, ps, spec, takerSlot.u, takerSlot.w, takerSlot.lookU, takerSlot.lookW);
            } else if (ps.team != restartTeam) {
                double pu = spec.toLocalU(ent.getX(), ent.getZ());
                double pw = spec.toLocalW(ent.getX(), ent.getZ());
                if (spec.isEncroachingSetPiece(pu, pw, ps.team, restartTeam, rTypeId, ballU, ballW, defendingEndSide)) {
                    spec.clampOutsideSetPiece(pu, pw, rTypeId, ballU, ballW, defendingEndSide, s.holdClampScratch);
                    safeTeleportActor(world, ent, ps, spec, s.holdClampScratch[0], s.holdClampScratch[1], ballU, ballW);
                }
            }
        }

        int cornerAttackerIdx = 0;
        int cornerDefenderIdx = 0;
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            Entity ent = world.getEntity(ms.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) continue;
            if (ms.entityId.equals(takerId)) {
                safeTeleportActor(world, ent, ms, spec, takerSlot.u, takerSlot.w, takerSlot.lookU, takerSlot.lookW);
                continue;
            }
            if (type == SoccerMatchMode.RestartType.CORNER_KICK && !ms.role.isGoalkeeper()) {
                double endSign = defendingEndSide >= 0 ? 1.0 : -1.0;
                double boxU = endSign * Math.max(2.0, spec.halfLength - spec.penaltySpotDist * 0.95);
                if (ms.team == restartTeam) {
                    double targetW = (cornerAttackerIdx % 2 == 0 ? -1.0 : 1.0) * (1.8 + (cornerAttackerIdx / 2) * 2.2);
                    cornerAttackerIdx++;
                    safeTeleportActor(world, ent, ms, spec, boxU, targetW, ballU, ballW);
                } else {
                    double targetW = (cornerDefenderIdx % 2 == 0 ? 1.0 : -1.0) * (1.6 + (cornerDefenderIdx / 2) * 2.1);
                    cornerDefenderIdx++;
                    double defU = endSign * Math.max(2.0, spec.halfLength - spec.penaltySpotDist * 0.72);
                    safeTeleportActor(world, ent, ms, spec, defU, targetW, ballU, ballW);
                }
                continue;
            }
            if (ms.team != restartTeam) {
                double mu = spec.toLocalU(ent.getX(), ent.getZ());
                double mw = spec.toLocalW(ent.getX(), ent.getZ());
                if (spec.isEncroachingSetPiece(mu, mw, ms.team, restartTeam, rTypeId, ballU, ballW, defendingEndSide)) {
                    spec.clampOutsideSetPiece(mu, mw, rTypeId, ballU, ballW, defendingEndSide, s.holdClampScratch);
                    safeTeleportActor(world, ent, ms, spec, s.holdClampScratch[0], s.holdClampScratch[1], ballU, ballW);
                }
            }
        }
    }

    /** Enforces legal defender clearance during throw-in / corner / goal kick and lets maid taker deliver the ball cleanly. */
    private void tickSetPieceHold(ServerWorld world, SoccerBallEntity ball, MatchSession s, SoccerMatchMode mode) {
        SoccerFieldSpec spec = ball.fieldSpec();
        int rTeam = mode.restartTeam();
        int rTypeId = mode.restartType().id;
        double ballU = mode.restartSpotU();
        double ballW = mode.restartSpotW();
        int endSide = mode.restartEndSide();
        s.setPieceHoldElapsed++;

        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.team == rTeam) continue;
            Entity ent = resolveEntity(world, ps.entityId);
            if (!(ent instanceof ServerPlayerEntity) || !ent.isAlive() || ent.isSpectator()) continue;
            double pu = spec.toLocalU(ent.getX(), ent.getZ());
            double pw = spec.toLocalW(ent.getX(), ent.getZ());
            if (spec.isEncroachingSetPiece(pu, pw, ps.team, rTeam, rTypeId, ballU, ballW, endSide)) {
                spec.clampOutsideSetPiece(pu, pw, rTypeId, ballU, ballW, endSide, s.holdClampScratch);
                safeTeleportActor(world, ent, ps, spec, s.holdClampScratch[0], s.holdClampScratch[1], ballU, ballW);
            }
        }

        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            Entity ent = world.getEntity(ms.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) continue;
            EntityMaid maid = (EntityMaid) ent;
            MaidSportsMovement.playing(maid);

            if (ms.entityId.equals(s.setPieceTakerId) && ms.team == rTeam) {
                faceWorldPoint(maid, spec.toWorldX(ballU, ballW), spec.toWorldZ(ballU, ballW));
                if (s.setPieceHoldElapsed >= 14) {
                    double dist = Math.hypot(
                            spec.toLocalU(maid.getX(), maid.getZ()) - ball.simU(),
                            spec.toLocalW(maid.getX(), maid.getZ()) - ball.simW());
                    if (dist > 1.65) {
                        maid.getNavigation().startMovingTo(spec.toWorldX(ballU, ballW), spec.originY,
                                spec.toWorldZ(ballU, ballW),
                                SoccerRoleExecutor.navSpeedMultiplierFor(SoccerRoleExecutor.JOG_RECOVERY_SPEED_MS));
                    } else {
                        double aimU;
                        double aimW;
                        SoccerPossessionState.KickAction act;
                        float charge;
                        double pitchDeg;
                        if (mode.restartType() == SoccerMatchMode.RestartType.CORNER_KICK) {
                            double endSign = endSide >= 0 ? 1.0 : -1.0;
                            aimU = endSign * Math.max(2.0, spec.halfLength - spec.penaltySpotDist * 0.90) - ball.simU();
                            aimW = -ball.simW() * 0.90;
                            act = SoccerPossessionState.KickAction.LOB;
                            charge = 0.68F;
                            pitchDeg = -18.0;
                        } else if (mode.restartType() == SoccerMatchMode.RestartType.GOAL_KICK) {
                            double endSign = endSide >= 0 ? 1.0 : -1.0;
                            aimU = -endSign * (spec.halfLength * 0.55) - ball.simU();
                            aimW = (s.rng.nextBoolean() ? 1.0 : -1.0) * (spec.halfWidth * 0.35) - ball.simW();
                            act = SoccerPossessionState.KickAction.LOB;
                            charge = 0.78F;
                            pitchDeg = -14.0;
                        } else {
                            // Throw-in: crisp pass inward to midfield/teammate space.
                            double attackSign = rTeam == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
                            aimU = attackSign * 4.5;
                            aimW = -Math.signum(ball.simW() == 0.0 ? 1.0 : ball.simW()) * 6.5;
                            act = SoccerPossessionState.KickAction.PASS;
                            charge = 0.55F;
                            pitchDeg = -4.0;
                        }
                        double dirX = spec.vecToWorldX(aimU, aimW);
                        double dirZ = spec.vecToWorldZ(aimU, aimW);
                        if (ball.tryActorKick(maid, act, charge, dirX, dirZ, pitchDeg, 0.0F, false, s.difficulty)) {
                            ms.kickCooldown = 12;
                            maid.swingHand(Hand.MAIN_HAND);
                            speakSoccerVoice(s, world, ms,
                                    mode.restartType() == SoccerMatchMode.RestartType.CORNER_KICK
                                            ? MaidNewVoice.SOCCER_PASS_3 : MaidNewVoice.SOCCER_PASS_1,
                                    ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
                        } else {
                            ball.tryActorAcquireOrSteal(maid, false, false);
                        }
                    }
                } else {
                    maid.getNavigation().stop();
                }
                continue;
            }
            maid.getNavigation().stop();
            maid.setVelocity(0.0, maid.getVelocity().y, 0.0);
            maid.velocityModified = true;
            double mu = spec.toLocalU(maid.getX(), maid.getZ());
            double mw = spec.toLocalW(maid.getX(), maid.getZ());
            if (ms.team != rTeam && spec.isEncroachingSetPiece(mu, mw, ms.team, rTeam, rTypeId, ballU, ballW, endSide)) {
                spec.clampOutsideSetPiece(mu, mw, rTypeId, ballU, ballW, endSide, s.holdClampScratch);
                safeTeleportActor(world, maid, ms, spec, s.holdClampScratch[0], s.holdClampScratch[1], ballU, ballW);
            } else {
                faceWorldPoint(maid, spec.toWorldX(ballU, ballW), spec.toWorldZ(ballU, ballW));
            }
        }
    }

    /** Teleports all bound players and maids onto their pitch formation slots for match start or post-goal kickoff. */
    private void teleportAllToKickoffFormation(MatchSession s, ServerWorld world, SoccerBallEntity ball,
                                               SoccerFieldSpec spec, int kickoffTeam) {
        if (s == null || world == null || spec == null) {
            return;
        }
        s.tactics.reset();
        s.oneTwo.clear();
        s.kickoffHoldElapsed = 0;
        s.lastSeenCarrierId = null;
        if (ball != null) {
            ball.clearAllIntroAnchors();
        }

        // Designate 1 kickoff taker on kickoffTeam strictly by position priority (FW -> MF -> DF -> GK),
        // so human players manually configured as GK or DF stay at their exact configured slot!
        UUID takerId = null;
        int bestPriority = Integer.MAX_VALUE;
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.team != kickoffTeam) continue;
            Entity ent = resolveEntity(world, ps.entityId);
            if (!(ent instanceof ServerPlayerEntity) || !ent.isAlive() || ent.isSpectator()) continue;
            int prio = SoccerTacticalController.kickoffTakerPriority(ps.role, true);
            if (prio < bestPriority) {
                bestPriority = prio;
                takerId = ps.entityId;
            }
        }
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            if (ms.team != kickoffTeam) continue;
            Entity ent = world.getEntity(ms.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) continue;
            int prio = SoccerTacticalController.kickoffTakerPriority(ms.role, false);
            if (prio < bestPriority) {
                bestPriority = prio;
                takerId = ms.entityId;
            }
        }
        s.kickoffTakerId = takerId;

        int redIdx = 0;
        int blueIdx = 0;
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            int idxInTeam = ps.team == SoccerFieldSpec.TEAM_RED ? redIdx++ : blueIdx++;
            Entity ent = resolveEntity(world, ps.entityId);
            if (!(ent instanceof ServerPlayerEntity) || !ent.isAlive() || ent.isSpectator()) {
                continue;
            }
            boolean isTaker = ps.entityId.equals(takerId);
            SoccerFieldSpec.FormationPoint fp = spec.computeKickoffSlot(
                    ps.team, toFieldRoleKind(ps.role), idxInTeam, isTaker);
            safeTeleportActor(world, ent, ps, spec, fp.u, fp.w, fp.lookU, fp.lookW);
            if (ball != null && ball.matchMode().isPreMatchIntro()) {
                ball.registerIntroAnchor(ps.entityId, ent.getX(), ent.getY(), ent.getZ());
            }
        }
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            int idxInTeam = ms.team == SoccerFieldSpec.TEAM_RED ? redIdx++ : blueIdx++;
            ms.kickCooldown = 0;
            ms.tackleWindup = 0;
            ms.missPause = 0;
            ms.gkReholdIgnoreTicks = 0;
            Entity ent = world.getEntity(ms.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
                continue;
            }
            boolean isTaker = ms.entityId.equals(takerId);
            SoccerFieldSpec.FormationPoint fp = spec.computeKickoffSlot(
                    ms.team, toFieldRoleKind(ms.role), idxInTeam, isTaker);
            safeTeleportActor(world, ent, ms, spec, fp.u, fp.w, fp.lookU, fp.lookW);
        }
    }

    private UUID resolvePenaltyKickerId(MatchSession s, ServerWorld world, int turnTeam) {
        // 1. Honor explicitly configured Penalty Kicker from SoccerLineupScreen!
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.team == turnTeam && ps.designatedPenaltyKicker) {
                Entity e = resolveEntity(world, ps.entityId);
                if (e instanceof ServerPlayerEntity && e.isAlive() && !e.isSpectator()) {
                    return ps.entityId;
                }
            }
        }
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            if (ms.team == turnTeam && ms.designatedPenaltyKicker) {
                Entity e = world.getEntity(ms.entityId);
                if (e instanceof EntityMaid && e.isAlive()) {
                    return ms.entityId;
                }
            }
        }
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.team == turnTeam && !ps.role.isGoalkeeper()) {
                Entity e = resolveEntity(world, ps.entityId);
                if (e instanceof ServerPlayerEntity && e.isAlive() && !e.isSpectator()) {
                    return ps.entityId;
                }
            }
        }
        ActorSlot fw = findMaidRoleSlot(s, turnTeam, Role.FW);
        if (fw != null) {
            Entity e = world.getEntity(fw.entityId);
            if (e instanceof EntityMaid && e.isAlive()) {
                return fw.entityId;
            }
        }
        ActorSlot anyMaid = firstMaidSlotStrict(s, turnTeam);
        if (anyMaid != null) return anyMaid.entityId;
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.team == turnTeam) {
                Entity e = resolveEntity(world, ps.entityId);
                if (e instanceof ServerPlayerEntity && e.isAlive() && !e.isSpectator()) {
                    return ps.entityId;
                }
            }
        }
        return null;
    }

    private UUID resolvePenaltyGkId(MatchSession s, ServerWorld world, int defendingTeam) {
        // Honor configured player GK first if explicitly assigned GK in lineup, else maid GK!
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.team == defendingTeam && ps.role.isGoalkeeper()) {
                Entity e = resolveEntity(world, ps.entityId);
                if (e instanceof ServerPlayerEntity && e.isAlive() && !e.isSpectator()) {
                    return ps.entityId;
                }
            }
        }
        ActorSlot gkSlot = findMaidRoleSlot(s, defendingTeam, Role.GK);
        if (gkSlot != null) {
            Entity e = world.getEntity(gkSlot.entityId);
            if (e instanceof EntityMaid && e.isAlive()) {
                return gkSlot.entityId;
            }
        }
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.team == defendingTeam) {
                Entity e = resolveEntity(world, ps.entityId);
                if (e instanceof ServerPlayerEntity && e.isAlive() && !e.isSpectator()) {
                    return ps.entityId;
                }
            }
        }
        ActorSlot anyDef = firstMaidSlotStrict(s, defendingTeam);
        return anyDef != null ? anyDef.entityId : null;
    }

    /** Teleports penalty taker to penalty spot, opposing GK to goal line, and remaining roster neatly along sideline. */
    private void teleportAllToPenaltyFormation(MatchSession s, ServerWorld world, SoccerFieldSpec spec, SoccerMatchMode mode) {
        if (s == null || world == null || spec == null || mode == null) {
            return;
        }
        int turnTeam = mode.currentTurnTeam();
        int defSide = mode.currentPenaltyDefendingGoalSide();

        UUID kickerId = resolvePenaltyKickerId(s, world, turnTeam);
        UUID gkId = resolvePenaltyGkId(s, world, -turnTeam);
        mode.setPenaltyParticipants(kickerId, gkId);

        int specIdx = 0;
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            Entity ent = resolveEntity(world, ps.entityId);
            if (!(ent instanceof ServerPlayerEntity) || !ent.isAlive() || ent.isSpectator()) {
                continue;
            }
            boolean isKicker = ps.entityId.equals(kickerId);
            boolean isGk = !isKicker && ps.entityId.equals(gkId);
            SoccerFieldSpec.FormationPoint fp = spec.computePenaltySlot(defSide, isKicker, isGk,
                    (!isKicker && !isGk) ? specIdx++ : 0);
            safeTeleportActor(world, ent, ps, spec, fp.u, fp.w, fp.lookU, fp.lookW);
        }
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            ms.kickCooldown = 0;
            ms.tackleWindup = 0;
            ms.missPause = 0;
            Entity ent = world.getEntity(ms.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
                continue;
            }
            boolean isKicker = ms.entityId.equals(kickerId);
            boolean isGk = !isKicker && ms.entityId.equals(gkId);
            SoccerFieldSpec.FormationPoint fp = spec.computePenaltySlot(defSide, isKicker, isGk,
                    (!isKicker && !isGk) ? specIdx++ : 0);
            safeTeleportActor(world, ent, ms, spec, fp.u, fp.w, fp.lookU, fp.lookW);
        }
    }

    /** Enforces KICKOFF_HOLD: defending team stays outside center circle while kickoff taker starts play. */
    private void tickKickoffHold(ServerWorld world, SoccerBallEntity ball, MatchSession s, SoccerMatchMode mode) {
        SoccerFieldSpec spec = ball.fieldSpec();
        int kickoffTeam = mode.kickoffTeam();
        s.kickoffHoldElapsed++;

        // Keep encroaching scoring-team human players outside the center circle arc during KICKOFF_HOLD.
        for (int i = 0; i < s.playerSlots.size(); i++) {
            ActorSlot ps = s.playerSlots.get(i);
            if (ps.team == kickoffTeam) {
                continue;
            }
            Entity ent = resolveEntity(world, ps.entityId);
            if (!(ent instanceof ServerPlayerEntity) || !ent.isAlive() || ent.isSpectator()) {
                continue;
            }
            double pu = spec.toLocalU(ent.getX(), ent.getZ());
            double pw = spec.toLocalW(ent.getX(), ent.getZ());
            if (spec.isEncroachingKickoffHold(pu, pw, ps.team, kickoffTeam)) {
                spec.clampOutsideKickoffHold(pu, pw, ps.team, s.holdClampScratch);
                safeTeleportActor(world, ent, ps, spec, s.holdClampScratch[0], s.holdClampScratch[1], 0.0, 0.0);
            }
        }

        // Hold all non-taker maids in position facing midfield; let AI kickoff taker touch/pass after a crisp beat.
        for (int i = 0; i < s.maidSlots.size(); i++) {
            ActorSlot ms = s.maidSlots.get(i);
            Entity ent = world.getEntity(ms.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
                continue;
            }
            EntityMaid maid = (EntityMaid) ent;
            MaidSportsMovement.playing(maid);
            if (ms.entityId.equals(s.kickoffTakerId) && ms.team == kickoffTeam) {
                faceWorldPoint(maid, spec.originX, spec.originZ);
                if (s.kickoffHoldElapsed >= 12) {
                    double distToBall = Math.hypot(
                            spec.toLocalU(maid.getX(), maid.getZ()) - ball.simU(),
                            spec.toLocalW(maid.getX(), maid.getZ()) - ball.simW());
                    if (distToBall > 1.25) {
                        maid.getNavigation().startMovingTo(spec.originX, spec.originY, spec.originZ,
                                SoccerRoleExecutor.navSpeedMultiplierFor(SoccerRoleExecutor.JOG_RECOVERY_SPEED_MS));
                    } else {
                        // Everyone starts in their own half. Take control and let the normal attack choose a lane.
                        ball.tryActorAcquireOrSteal(maid, true, false);
                    }
                } else {
                    maid.getNavigation().stop();
                }
                continue;
            }
            // Non-taker maids hold formation; clamp defending maids strictly outside the kickoff exclusion arc.
            maid.getNavigation().stop();
            maid.setVelocity(0.0, maid.getVelocity().y, 0.0);
            maid.velocityModified = true;
            double mu = spec.toLocalU(maid.getX(), maid.getZ());
            double mw = spec.toLocalW(maid.getX(), maid.getZ());
            if (ms.team != kickoffTeam && spec.isEncroachingKickoffHold(mu, mw, ms.team, kickoffTeam)) {
                spec.clampOutsideKickoffHold(mu, mw, ms.team, s.holdClampScratch);
                safeTeleportActor(world, maid, ms, spec, s.holdClampScratch[0], s.holdClampScratch[1], 0.0, 0.0);
            } else {
                faceWorldPoint(maid, spec.originX, spec.originZ);
            }
        }
    }

    private static int toFieldRoleKind(Role role) {
        if (role == null) return SoccerFieldSpec.ROLE_FW;
        switch (role) {
            case GK: return SoccerFieldSpec.ROLE_GK;
            case DF: return SoccerFieldSpec.ROLE_DF;
            case LDF: return SoccerFieldSpec.ROLE_LDF;
            case RDF: return SoccerFieldSpec.ROLE_RDF;
            case LMF: return SoccerFieldSpec.ROLE_LMF;
            case RMF: return SoccerFieldSpec.ROLE_RMF;
            case LFW: return SoccerFieldSpec.ROLE_LFW;
            case FW:
            default:
                return SoccerFieldSpec.ROLE_FW;
        }
    }

    private static void safeTeleportActor(ServerWorld world, Entity ent, ActorSlot slot, SoccerFieldSpec spec,
                                          double localU, double localW, double lookU, double lookW) {
        double wx = spec.toWorldX(localU, localW);
        double wz = spec.toWorldZ(localU, localW);
        double wy = resolveSafeGroundY(world, wx, spec.originY, wz);
        double lx = spec.toWorldX(lookU, lookW);
        double lz = spec.toWorldZ(lookU, lookW);
        float yaw = (float) (MathHelper.atan2(lz - wz, lx - wx) * 57.29577951308232) - 90.0F;

        if (ent.hasVehicle()) {
            ent.stopRiding();
        }
        ent.setVelocity(Vec3d.ZERO);
        ent.fallDistance = 0.0F;
        ent.velocityModified = true;

        if (ent instanceof ServerPlayerEntity) {
            ServerPlayerEntity sp = (ServerPlayerEntity) ent;
            sp.networkHandler.requestTeleport(wx, wy, wz, yaw, 0.0F);
        } else if (ent instanceof EntityMaid) {
            EntityMaid maid = (EntityMaid) ent;
            if (maid.isMaidInSittingPose()) {
                maid.setInSittingPose(false);
            }
            maid.getNavigation().stop();
            maid.getBrain().forget(MemoryModuleType.WALK_TARGET);
            maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
            maid.refreshPositionAndAngles(wx, wy, wz, yaw, 0.0F);
            maid.setYaw(yaw);
            maid.setHeadYaw(yaw);
            maid.bodyYaw = yaw;
        }
        if (slot != null) {
            slot.prevWorldX = wx;
            slot.prevWorldZ = wz;
            slot.lastNavX = Double.NaN;
            slot.lastNavZ = Double.NaN;
        }
    }

    private static double resolveSafeGroundY(ServerWorld world, double wx, double baseY, double wz) {
        int bx = MathHelper.floor(wx);
        int bz = MathHelper.floor(wz);
        int baseBy = MathHelper.floor(baseY);
        int[] offsets = new int[]{0, 1, -1, 2};
        for (int i = 0; i < offsets.length; i++) {
            int y = baseBy + offsets[i];
            BlockPos foot = new BlockPos(bx, y, bz);
            if (!world.isChunkLoaded(foot)) {
                return baseY + 0.05;
            }
            BlockPos head = foot.up();
            BlockPos floor = foot.down();
            BlockState footSt = world.getBlockState(foot);
            BlockState headSt = world.getBlockState(head);
            BlockState floorSt = world.getBlockState(floor);
            if (footSt.getCollisionShape(world, foot).isEmpty()
                    && headSt.getCollisionShape(world, head).isEmpty()
                    && (floorSt.isSideSolidFullSquare(world, floor, Direction.UP)
                    || !floorSt.getCollisionShape(world, floor).isEmpty())) {
                return y + 0.05;
            }
        }
        return baseY + 0.05;
    }

    private void speakSoccerVoice(MatchSession s, ServerWorld world, ActorSlot slot, MaidNewVoice voice,
                                  long eventTick, long nowTick, int perMaidCooldown) {
        if (slot == null || voice == null) {
            return;
        }
        if (!s.dialogue.tryAcquire(slot.entityId, voice.id(), eventTick, nowTick,
                SoccerDialogueGuard.DEFAULT_MAX_AGE_TICKS, perMaidCooldown,
                SoccerDialogueGuard.DEFAULT_TEAM_EVENT_COOLDOWN_TICKS)) {
            return;
        }
        Entity ent = world.getEntity(slot.entityId);
        if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
            return;
        }
        MaidNewVoice.emit(world, ent, voice, s.voiceTracker, false, true, false, s.participantPlayers);
    }

    private static ActorSlot firstMaidSlotStrict(MatchSession s, int team) {
        for (int i = 0; i < s.maidSlots.size(); i++) {
            if (s.maidSlots.get(i).team == team) {
                return s.maidSlots.get(i);
            }
        }
        return null;
    }

    private static ActorSlot firstMaidSlot(MatchSession s, int team) {
        ActorSlot exact = firstMaidSlotStrict(s, team);
        if (exact != null) {
            return exact;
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

    // Block navigation may report arrival outside foot reach. Finish the approach with
    // bounded horizontal movement, leaving vertical motion and collision to the entity.
    private static void approachOnPitch(EntityMaid maid, double x, double z, double speedMs, double gap) {
        maid.getNavigation().stop();
        double dx = x - maid.getX(), dz = z - maid.getZ();
        double distance = Math.hypot(dx, dz);
        double step = Math.min(speedMs * SoccerPhysics.TICK_DT, Math.max(0, distance - gap));
        double scale = step / Math.max(1.0e-5, distance);
        maid.setVelocity(dx * scale, maid.getVelocity().y, dz * scale);
        maid.velocityModified = true;
    }

    private static void faceWorldPoint(EntityMaid maid, double tx, double tz) {
        float yaw = (float) (MathHelper.atan2(tz - maid.getZ(), tx - maid.getX()) * 57.29577951308232) - 90.0F;
        maid.setYaw(yaw);
        maid.setHeadYaw(yaw);
        maid.bodyYaw = yaw;
    }
}
