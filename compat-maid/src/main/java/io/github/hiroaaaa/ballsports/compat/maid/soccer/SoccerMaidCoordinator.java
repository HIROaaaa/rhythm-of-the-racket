package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.MaidSchedule;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import io.github.hiroaaaa.ballsports.compat.maid.MaidBallSportsTask;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongCompat;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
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
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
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
 * Runtime coordinator bridging {@code common} Soccer hooks to Touhou Little Maid entities.
 * Lives exclusively in {@code compat-maid/soccer/} so common stays zero-hard-dep on TLM and YSM.
 */
public final class SoccerMaidCoordinator implements Soccer.SoccerMaidBridge {
    private static final String SOCCER_MAID_TAG = "ballsports_soccer_match";
    private static final double DIALOGUE_RADIUS = 32.0;

    private static final class MaidSlot {
        final UUID entityId;
        final int team; // -1 = RED, +1 = BLUE
        final Role role;
        final int index;
        final boolean spawnedByMatch;
        double lastNavX = Double.NaN;
        double lastNavZ = Double.NaN;
        int kickCooldown;

        MaidSlot(UUID entityId, int team, Role role, int index, boolean spawnedByMatch) {
            this.entityId = entityId;
            this.team = team;
            this.role = role;
            this.index = index;
            this.spawnedByMatch = spawnedByMatch;
        }
    }

    private static final class MatchSession {
        final UUID ballId;
        final ServerWorld world;
        final UUID ownerPlayerId;
        final List<MaidSlot> slots = new ArrayList<MaidSlot>(6);
        final Map<UUID, MaidSlot> slotById = new HashMap<UUID, MaidSlot>();
        final SoccerTacticalController tactics = new SoccerTacticalController();
        final SoccerOneTwoTracker oneTwo = new SoccerOneTwoTracker();
        final SoccerDialogueGuard dialogue = new SoccerDialogueGuard();
        final Random rng = new Random();
        final List<LivingEntity> actorCache = new ArrayList<LivingEntity>(6);
        final List<AgentSnapshot> snapshotCache = new ArrayList<AgentSnapshot>(8);
        UUID lastSeenCarrierId;
        int penaltyAimWaitTicks;
        boolean goalCelebrationDone;

        MatchSession(UUID ballId, ServerWorld world, UUID ownerPlayerId) {
            this.ballId = ballId;
            this.world = world;
            this.ownerPlayerId = ownerPlayerId;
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
    public List<LivingEntity> activeMatchActors(ServerWorld world, SoccerBallEntity ball) {
        if (ball == null) {
            return Collections.emptyList();
        }
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || s.world != world) {
            return Collections.emptyList();
        }
        s.actorCache.clear();
        for (int i = 0; i < s.slots.size(); i++) {
            Entity e = world.getEntity(s.slots.get(i).entityId);
            if (e instanceof EntityMaid && e.isAlive()) {
                s.actorCache.add((EntityMaid) e);
            }
        }
        return s.actorCache;
    }

    @Override
    public int startMatch3v3(ServerWorld world, ServerPlayerEntity player, SoccerBallEntity ball,
                             SoccerFieldSpec spec, int durationSec) {
        stopMatch(world, ball);
        MatchSession s = new MatchSession(ball.getUuid(), world, player.getUuid());
        SESSIONS.put(ball.getUuid(), s);

        // RED: Player (FW) + Maid DF + Maid GK | BLUE: Maid FW + Maid DF + Maid GK
        spawnRoleMaid(s, spec, player, SoccerFieldSpec.TEAM_RED, Role.DF, -5.5, -2.5, 0);
        spawnRoleMaid(s, spec, player, SoccerFieldSpec.TEAM_RED, Role.GK, -spec.halfLength + 1.4, 0.0, 1);

        spawnRoleMaid(s, spec, player, SoccerFieldSpec.TEAM_BLUE, Role.FW, 3.8, 0.5, 2);
        spawnRoleMaid(s, spec, player, SoccerFieldSpec.TEAM_BLUE, Role.DF, 7.5, -2.0, 3);
        spawnRoleMaid(s, spec, player, SoccerFieldSpec.TEAM_BLUE, Role.GK, spec.halfLength - 1.4, 0.0, 4);

        // Place player smoothly in RED attacking kickoff position if far from center.
        double px = spec.toWorldX(-2.8, 0.0);
        double pz = spec.toWorldZ(-2.8, 0.0);
        if (player.squaredDistanceTo(spec.originX, spec.originY, spec.originZ) > 10.0 * 10.0) {
            player.requestTeleport(px, spec.originY + 0.05, pz);
        }
        speakLine(s, world, firstSlot(s, SoccerFieldSpec.TEAM_RED), "voice.ballsports.soccer.kickoff",
                ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        return s.slots.size();
    }

    @Override
    public int startPenaltyShootout(ServerWorld world, ServerPlayerEntity player, SoccerBallEntity ball,
                                    SoccerFieldSpec spec, int rounds) {
        stopMatch(world, ball);
        MatchSession s = new MatchSession(ball.getUuid(), world, player.getUuid());
        SESSIONS.put(ball.getUuid(), s);

        spawnRoleMaid(s, spec, player, SoccerFieldSpec.TEAM_BLUE, Role.GK, spec.halfLength - 1.2, 0.0, 0);
        spawnRoleMaid(s, spec, player, SoccerFieldSpec.TEAM_BLUE, Role.FW, -spec.halfLength + 8.5, 0.0, 1);
        spawnRoleMaid(s, spec, player, SoccerFieldSpec.TEAM_RED, Role.GK, -spec.halfLength + 1.2, 0.0, 2);

        double spotU = spec.penaltySpotU(SoccerFieldSpec.TEAM_BLUE);
        player.requestTeleport(spec.toWorldX(spotU - 2.0, 0.0), spec.originY + 0.05, spec.toWorldZ(spotU - 2.0, 0.0));
        speakLine(s, world, firstSlot(s, SoccerFieldSpec.TEAM_BLUE), "voice.ballsports.soccer.penalty_ready",
                ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        return s.slots.size();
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
        s.goalCelebrationDone = false;
        MaidSlot speaker = firstSlot(s, scoringTeam);
        String key = scoringTeam == SoccerFieldSpec.TEAM_RED
                ? "voice.ballsports.soccer.goal_red"
                : "voice.ballsports.soccer.goal_blue";
        speakLine(s, world, speaker, key, ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
        // Subtle celebration arm swing (YSM-safe vanilla action).
        if (speaker != null) {
            Entity ent = world.getEntity(speaker.entityId);
            if (ent instanceof EntityMaid && ent.isAlive()) {
                ((EntityMaid) ent).swingHand(Hand.MAIN_HAND);
            }
        }
    }

    @Override
    public void onMatchFinished(ServerWorld world, SoccerBallEntity ball, int winnerTeam) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null) {
            return;
        }
        s.oneTwo.clear();
        MaidSlot speaker = firstSlot(s, winnerTeam != 0 ? winnerTeam : SoccerFieldSpec.TEAM_RED);
        String key = winnerTeam == SoccerFieldSpec.TEAM_RED
                ? "voice.ballsports.soccer.win_red"
                : (winnerTeam == SoccerFieldSpec.TEAM_BLUE
                ? "voice.ballsports.soccer.win_blue"
                : "voice.ballsports.soccer.draw");
        speakLine(s, world, speaker, key, ball.age, ball.age, SoccerDialogueGuard.GOAL_PER_MAID_COOLDOWN_TICKS);
    }

    @Override
    public void onPlayerPass(ServerWorld world, ServerPlayerEntity passer, SoccerBallEntity ball) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || passer == null || ball.matchMode().mode() != SoccerMatchMode.Mode.MATCH_3V3) {
            return;
        }
        SoccerFieldSpec spec = ball.fieldSpec();
        double pu = spec.toLocalU(passer.getX(), passer.getZ());
        double pw = spec.toLocalW(passer.getX(), passer.getZ());
        // Player plays for RED attacking +u.
        s.oneTwo.recordPass(passer.getUuid(), SoccerFieldSpec.TEAM_RED, 1.0, pu, pw, ball.age);
    }

    @Override
    public void onPlayerContextCall(ServerWorld world, ServerPlayerEntity player, SoccerBallEntity ball,
                                    boolean requestPass) {
        MatchSession s = SESSIONS.get(ball.getUuid());
        if (s == null || player == null || ball.matchMode().mode() != SoccerMatchMode.Mode.MATCH_3V3) {
            return;
        }
        if (requestPass) {
            s.tactics.registerPassCall(player.getUuid(), SoccerFieldSpec.TEAM_RED, ball.age);
            speakLine(s, world, firstSlot(s, SoccerFieldSpec.TEAM_RED), "voice.ballsports.soccer.call_pass_ack",
                    ball.age, ball.age, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
        } else {
            s.tactics.registerPressCall(SoccerFieldSpec.TEAM_RED, ball.age);
            speakLine(s, world, firstSlot(s, SoccerFieldSpec.TEAM_RED), "voice.ballsports.soccer.call_press_ack",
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
        if (mode.mode() != SoccerMatchMode.Mode.MATCH_3V3
                || mode.phase() == SoccerMatchMode.Phase.FINISHED) {
            return;
        }
        if (mode.phase() == SoccerMatchMode.Phase.GOAL_LOCK) {
            if (!s.goalCelebrationDone) {
                s.goalCelebrationDone = true;
                for (int i = 0; i < s.slots.size(); i++) {
                    Entity e = world.getEntity(s.slots.get(i).entityId);
                    if (e instanceof EntityMaid) {
                        ((EntityMaid) e).getNavigation().stop();
                    }
                }
            }
            return;
        }
        s.goalCelebrationDone = false;

        SoccerFieldSpec spec = ball.fieldSpec();
        long nowTick = ball.age;
        s.oneTwo.expireIfStale(nowTick);

        // Track possession transitions for one-two confirmation / turnover discard.
        UUID carrierId = ball.carrierUuid();
        if ((carrierId == null && s.lastSeenCarrierId != null)
                || (carrierId != null && !carrierId.equals(s.lastSeenCarrierId))) {
            s.lastSeenCarrierId = carrierId;
            if (carrierId != null) {
                int cTeam = teamOf(s, carrierId);
                s.oneTwo.onPossessionChanged(carrierId, cTeam, nowTick);
            }
        }

        // Build lightweight reused snapshot list (<= 6 actors total).
        s.snapshotCache.clear();
        ServerPlayerEntity owner = world.getServer().getPlayerManager().getPlayer(s.ownerPlayerId);
        if (owner != null && owner.isAlive() && owner.getWorld() == world) {
            Vec3d pv = owner.getVelocity().multiply(20.0);
            s.snapshotCache.add(new AgentSnapshot(
                    owner.getUuid(), SoccerFieldSpec.TEAM_RED, Role.FW,
                    spec.toLocalU(owner.getX(), owner.getZ()),
                    spec.toLocalW(owner.getX(), owner.getZ()),
                    spec.vecToLocalU(pv.x, pv.z),
                    spec.vecToLocalW(pv.x, pv.z),
                    true));
        }
        for (int i = 0; i < s.slots.size(); i++) {
            MaidSlot slot = s.slots.get(i);
            if (slot.kickCooldown > 0) {
                slot.kickCooldown--;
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
                carrierId, carrierTeam);

        // Layer 1: Low-frequency throttled tactical controller (every 5 ticks).
        s.tactics.updateIfDue(nowTick, false, spec, ballSnap, s.snapshotCache);

        // Layer 2: Role execution (sliced navigation updates so pathfinding never spikes).
        AgentSnapshot ownerSnap = findOwnerSnap(s.snapshotCache, s.ownerPlayerId);
        for (int i = 0; i < s.slots.size(); i++) {
            MaidSlot slot = s.slots.get(i);
            Entity ent = world.getEntity(slot.entityId);
            if (!(ent instanceof EntityMaid) || !ent.isAlive()) {
                continue;
            }
            EntityMaid maid = (EntityMaid) ent;
            AgentSnapshot selfSnap = findSnapshot(s.snapshotCache, slot.entityId);
            if (selfSnap == null) {
                continue;
            }
            TacticalOrder tOrder = s.tactics.orderFor(slot.entityId);
            UUID passCaller = s.tactics.activePassRequestCaller(slot.team, nowTick);

            // Check one-two return pass trigger only when this maid received the player's pass.
            AgentSnapshot oneTwoTarget = null;
            if (slot.team == SoccerFieldSpec.TEAM_RED && ownerSnap != null
                    && slot.entityId.equals(carrierId)) {
                double oppDist = SoccerRoleExecutor.nearestOpponentDist(slot.team, ownerSnap.u, ownerSnap.w, s.snapshotCache);
                if (s.oneTwo.shouldTriggerReturnPass(slot.entityId, nowTick, ownerSnap.u, ownerSnap.w, oppDist)) {
                    oneTwoTarget = ownerSnap;
                }
            }

            double skill = skillForMaid(maid);
            ExecutionOrder ex = SoccerRoleExecutor.decide(
                    selfSnap, tOrder, spec, ballSnap, s.snapshotCache, passCaller, oneTwoTarget, skill);

            double wx = spec.toWorldX(ex.moveU, ex.moveW);
            double wz = spec.toWorldZ(ex.moveU, ex.moveW);
            double dxNav = Double.isNaN(slot.lastNavX) ? 99.0 : (wx - slot.lastNavX);
            double dzNav = Double.isNaN(slot.lastNavZ) ? 99.0 : (wz - slot.lastNavZ);
            // Sliced path update: refresh every 3rd tick per maid (staggered) or when target shifts > 0.7m.
            if (((nowTick + slot.index) % 3 == 0) || maid.getNavigation().isIdle()
                    || dxNav * dxNav + dzNav * dzNav > 0.49) {
                slot.lastNavX = wx;
                slot.lastNavZ = wz;
                maid.getNavigation().startMovingTo(wx, spec.originY, wz, ex.moveSpeed);
            }
            faceWorldPoint(maid, spec.toWorldX(ball.simU(), ball.simW()), spec.toWorldZ(ball.simU(), ball.simW()));

            if (ex.attemptGkSave && slot.role == Role.GK && slot.kickCooldown <= 0) {
                double latOffset = Math.abs(ball.simW() - selfSnap.w);
                double incomingSpd = Math.hypot(ball.simVu(), ball.simVw());
                boolean saved = SoccerRoleExecutor.evaluateGkSaveSuccess(
                        latOffset, ball.simY(), incomingSpd, skill, s.rng.nextDouble());
                double outU = slot.team == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
                if (saved && ball.tryActorSave(maid, SoccerRoleExecutor.GK_SAVE_REACH_MAX,
                        SoccerRoleExecutor.GK_BASE_SAVE_HEIGHT, outU)) {
                    slot.kickCooldown = 14;
                    maid.swingHand(Hand.MAIN_HAND);
                    speakLine(s, world, slot, "voice.ballsports.soccer.gk_save",
                            nowTick, nowTick, SoccerDialogueGuard.DEFAULT_PER_MAID_COOLDOWN_TICKS);
                }
            }

            if (ex.attemptSteal && slot.kickCooldown <= 0) {
                if (ball.tryActorAcquireOrSteal(maid, false, true)) {
                    slot.kickCooldown = 8;
                    maid.swingHand(Hand.MAIN_HAND);
                }
            }

            if (ex.kickIntent != KickIntent.NONE && slot.kickCooldown <= 0) {
                double worldDirX = spec.vecToWorldX(ex.aimU, ex.aimW);
                double worldDirZ = spec.vecToWorldZ(ex.aimU, ex.aimW);
                SoccerPossessionState.KickAction act = ex.kickIntent == KickIntent.SHOOT || ex.kickIntent == KickIntent.CLEAR
                        ? SoccerPossessionState.KickAction.SHOOT
                        : SoccerPossessionState.KickAction.PASS;
                if (ball.tryActorKick(maid, act, ex.kickCharge, worldDirX, worldDirZ, ex.kickPitchDeg, 0.0F)) {
                    slot.kickCooldown = 10;
                    maid.swingHand(Hand.MAIN_HAND);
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
        MaidSlot defGk = findRoleSlot(s, -turnTeam, Role.GK);
        MaidSlot aiShooter = turnTeam == SoccerFieldSpec.TEAM_BLUE
                ? findRoleSlot(s, SoccerFieldSpec.TEAM_BLUE, Role.FW)
                : null;

        if (mode.phase() == SoccerMatchMode.Phase.PENALTY_AIMING) {
            s.penaltyAimWaitTicks++;
            if (defGk != null) {
                Entity e = world.getEntity(defGk.entityId);
                if (e instanceof EntityMaid && e.isAlive()) {
                    EntityMaid gk = (EntityMaid) e;
                    MaidSportsMovement.playing(gk);
                    double gkU = defSide * (spec.halfLength - 1.15);
                    if (ball.age % 6 == 0) {
                        gk.getNavigation().startMovingTo(spec.toWorldX(gkU, 0.0), spec.originY, spec.toWorldZ(gkU, 0.0), 1.0);
                    }
                    faceWorldPoint(gk, spec.toWorldX(ball.simU(), ball.simW()), spec.toWorldZ(ball.simU(), ball.simW()));
                }
            }
            if (aiShooter != null && s.penaltyAimWaitTicks >= 32) {
                Entity e = world.getEntity(aiShooter.entityId);
                if (e instanceof EntityMaid && e.isAlive()) {
                    EntityMaid fw = (EntityMaid) e;
                    MaidSportsMovement.playing(fw);
                    double spotU = spec.penaltySpotU(defSide);
                    double targetX = spec.toWorldX(spotU + 0.8, 0.0);
                    double targetZ = spec.toWorldZ(spotU + 0.8, 0.0);
                    if (fw.squaredDistanceTo(targetX, spec.originY, targetZ) > 2.2 * 2.2) {
                        if (ball.age % 4 == 0) {
                            fw.getNavigation().startMovingTo(targetX, spec.originY, targetZ, 1.15);
                        }
                    } else {
                        // AI takes penalty toward left or right corner!
                        double cornerW = (s.rng.nextBoolean() ? 1.0 : -1.0) * spec.halfGoalWidth * (0.55 + s.rng.nextDouble() * 0.28);
                        double goalU = defSide * spec.halfLength;
                        double dirX = spec.vecToWorldX(goalU - ball.simU(), cornerW - ball.simW());
                        double dirZ = spec.vecToWorldZ(goalU - ball.simU(), cornerW - ball.simW());
                        if (ball.tryActorKick(fw, SoccerPossessionState.KickAction.SHOOT,
                                0.72F + s.rng.nextFloat() * 0.22F, dirX, dirZ, -3.5, 0.0F)) {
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
                    gk.getNavigation().startMovingTo(spec.toWorldX(gkU, moveW), spec.originY, spec.toWorldZ(gkU, moveW), 1.32);
                    double lat = Math.abs(ball.simW() - spec.toLocalW(gk.getX(), gk.getZ()));
                    double incomingSpd = Math.hypot(ball.simVu(), ball.simVw());
                    if (defGk.kickCooldown <= 0
                            && SoccerRoleExecutor.evaluateGkSaveSuccess(lat, ball.simY(), incomingSpd, skillForMaid(gk), s.rng.nextDouble())) {
                        double outU = defSide > 0 ? -1.0 : 1.0;
                        if (ball.tryActorSave(gk, SoccerRoleExecutor.GK_SAVE_REACH_MAX,
                                SoccerRoleExecutor.GK_BASE_SAVE_HEIGHT, outU)) {
                            defGk.kickCooldown = 14;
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
        return "tlm=ready maids=" + s.slots.size()
                + " redPhase=" + s.tactics.teamPhase(SoccerFieldSpec.TEAM_RED)
                + " bluePhase=" + s.tactics.teamPhase(SoccerFieldSpec.TEAM_BLUE)
                + " oneTwo=" + s.oneTwo.isActive();
    }

    private void spawnRoleMaid(MatchSession s, SoccerFieldSpec spec, ServerPlayerEntity owner,
                               int team, Role role, double localU, double localW, int index) {
        double wx = spec.toWorldX(localU, localW);
        double wz = spec.toWorldZ(localU, localW);
        BlockPos bp = BlockPos.ofFloored(wx, spec.originY, wz);
        if (!LoadedArea.loaded(s.world, new Box(bp).expand(0.5))) {
            return;
        }
        float yaw = (float) (MathHelper.atan2(spec.originZ - wz, spec.originX - wx) * 57.29577951308232) - 90.0F;
        EntityMaid maid = new EntityMaid(s.world);
        maid.refreshPositionAndAngles(wx, spec.originY, wz, yaw, 0.0F);
        maid.initialize(s.world, s.world.getLocalDifficulty(bp), SpawnReason.COMMAND, null);
        maid.setModelId(team == SoccerFieldSpec.TEAM_RED
                ? MaidPingPongCompat.MODEL_WINE_FOX
                : MaidPingPongCompat.MODEL_SNOW_FOX);
        maid.setOwner(owner);
        maid.setInSittingPose(false);
        maid.setSchedule(MaidSchedule.ALL);
        maid.addCommandTag(SOCCER_MAID_TAG);
        maid.setTask(com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager.findTask(MaidBallSportsTask.UID)
                .orElse(maid.getTask()));
        s.world.spawnEntity(maid);

        MaidSlot slot = new MaidSlot(maid.getUuid(), team, role, index, true);
        s.slots.add(slot);
        s.slotById.put(slot.entityId, slot);
        CONTROLLED_MAIDS.add(slot.entityId);
        MaidSportsMovement.playing(maid);
    }

    private void cleanupSession(MatchSession s) {
        for (int i = 0; i < s.slots.size(); i++) {
            MaidSlot slot = s.slots.get(i);
            CONTROLLED_MAIDS.remove(slot.entityId);
            Entity e = s.world.getEntity(slot.entityId);
            if (e instanceof EntityMaid) {
                EntityMaid m = (EntityMaid) e;
                m.getNavigation().stop();
                m.getBrain().forget(MemoryModuleType.WALK_TARGET);
                m.getBrain().forget(MemoryModuleType.LOOK_TARGET);
                MaidSportsMovement.release(m);
                if (slot.spawnedByMatch && m.getCommandTags().contains(SOCCER_MAID_TAG)) {
                    m.discard();
                }
            }
        }
        s.slots.clear();
        s.slotById.clear();
        s.tactics.reset();
        s.oneTwo.clear();
        s.dialogue.clear();
    }

    private void speakLine(MatchSession s, ServerWorld world, MaidSlot slot, String key,
                           long eventTick, long nowTick, int perMaidCooldown) {
        if (slot == null) {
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
        List<UUID> participants = Collections.singletonList(s.ownerPlayerId);
        MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(world, ent, key, participants, DIALOGUE_RADIUS, false, true);
    }

    private static MaidSlot firstSlot(MatchSession s, int team) {
        for (int i = 0; i < s.slots.size(); i++) {
            if (s.slots.get(i).team == team) {
                return s.slots.get(i);
            }
        }
        return s.slots.isEmpty() ? null : s.slots.get(0);
    }

    private static MaidSlot findRoleSlot(MatchSession s, int team, Role role) {
        for (int i = 0; i < s.slots.size(); i++) {
            MaidSlot slot = s.slots.get(i);
            if (slot.team == team && slot.role == role) {
                return slot;
            }
        }
        return null;
    }

    private static int teamOf(MatchSession s, UUID id) {
        if (id.equals(s.ownerPlayerId)) {
            return SoccerFieldSpec.TEAM_RED;
        }
        MaidSlot slot = s.slotById.get(id);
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

    private static AgentSnapshot findOwnerSnap(List<AgentSnapshot> list, UUID ownerId) {
        return findSnapshot(list, ownerId);
    }

    private static void faceWorldPoint(EntityMaid maid, double tx, double tz) {
        float yaw = (float) (MathHelper.atan2(tz - maid.getZ(), tx - maid.getX()) * 57.29577951308232) - 90.0F;
        maid.setYaw(yaw);
        maid.setHeadYaw(yaw);
        maid.bodyYaw = yaw;
    }

    private static double skillForMaid(EntityMaid maid) {
        MaidPingPongDifficulty d = MaidPingPongCompat.safePingPongData(maid).difficulty();
        switch (d) {
            case EASY: return 0.45;
            case HARD: return 0.70;
            case LUNATIC: return 0.78;
            case GODLIKE: return 0.84;
            default: return 0.60;
        }
    }
}
