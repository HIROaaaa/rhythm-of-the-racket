package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.whacamole.core.MaidActionState;
import io.github.hiroaaaa.ballsports.whacamole.core.MoleType;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleEngine;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacGameMode;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacHoleState;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacMaidAiPlanner;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacPhase;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * BlockEntity driving server-authoritative Whac-A-Mole gameplay, dual-machine PK pairing,
 * maid AI planning & safe teleport recovery, restrained sound FX, particles, subtitles,
 * and lightweight client state sync.
 */
public class WhacAMoleMachineBlockEntity extends BlockEntity {
    public static final int SYNC_INTERVAL_TICKS = 2;
    public static final double SYNC_RADIUS_SQ = 36.0 * 36.0;
    public static final double SUBTITLE_RADIUS = 16.0;
    public static final int RESULT_DISPLAY_TICKS = 140; // 7s post-round display

    private final WhacAMoleEngine engine = new WhacAMoleEngine(new Random());
    private final WhacMaidAiPlanner maidAi = new WhacMaidAiPlanner();
    private final Random fxRandom = new Random();

    // Server-side match bookkeeping
    private WhacGameMode selectedMode = WhacGameMode.SOLO;
    private UUID playerA;
    private UUID playerB;
    private UUID maidId;
    private BlockPos partnerPos;
    private boolean isSecondaryPkMachine = false;
    private int maidTier = 2;
    private int lastSyncedTick = -1;
    private int resultDisplayTicks = 0;
    private boolean noSpotWarned = false;
    private String lastSummaryKey = "";
    private int lastResultScoreA = 0;
    private int lastResultScoreB = 0;

    // Client mirror snapshot (updated by S2C_SYNC / chunk NBT)
    private boolean clientRunning = false;
    private WhacGameMode clientMode = WhacGameMode.SOLO;
    private WhacPhase clientPhase = WhacPhase.WARMUP;
    private int clientRemainingTicks = 0;
    private int clientScoreA = 0;
    private int clientScoreB = 0;
    private int clientCombo = 0;
    private int clientMaxCombo = 0;
    private int clientResultTicks = 0;
    private boolean clientFever = false;
    private final WhacHoleState[] clientHoles = new WhacHoleState[WhacAMoleEngine.GRID_SIZE];
    private MaidActionState clientMaidAction = MaidActionState.NONE;
    private int clientMaidTargetHole = -1;
    private int clientMaidEntityId = -1;

    public WhacAMoleMachineBlockEntity(BlockPos pos, BlockState state) {
        super(WhacAMole.MACHINE_TYPE, pos, state);
        for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
            clientHoles[i] = new WhacHoleState();
        }
    }

    public Direction facing() {
        BlockState s = getCachedState();
        if (s != null && s.contains(Properties.HORIZONTAL_FACING)) {
            return s.get(Properties.HORIZONTAL_FACING);
        }
        return Direction.NORTH;
    }

    public boolean isRunning() {
        return world != null && world.isClient ? clientRunning : engine.isRunning();
    }

    public UUID getMaidId() {
        return maidId;
    }

    public WhacGameMode getSelectedMode() {
        return world != null && world.isClient ? clientMode : selectedMode;
    }

    public WhacGameMode getClientMode() {
        return clientMode;
    }

    public WhacPhase getClientPhase() {
        return clientPhase;
    }

    public int getClientRemainingTicks() {
        return clientRemainingTicks;
    }

    public int getClientScoreA() {
        return clientScoreA;
    }

    public int getClientScoreB() {
        return clientScoreB;
    }

    public int getClientCombo() {
        return clientCombo;
    }

    public int getClientMaxCombo() {
        return clientMaxCombo;
    }

    public boolean isClientFever() {
        return clientFever;
    }

    public int getClientResultTicks() {
        return clientResultTicks;
    }

    public WhacHoleState getClientHole(int index) {
        return clientHoles[index];
    }

    public MaidActionState getClientMaidAction() {
        return clientMaidAction;
    }

    public int getClientMaidTargetHole() {
        return clientMaidTargetHole;
    }

    public int getClientMaidEntityId() {
        return clientMaidEntityId;
    }

    public boolean hasParticipant(UUID id) {
        if (id == null) {
            return false;
        }
        return id.equals(playerA) || id.equals(playerB) || id.equals(maidId);
    }

    public void cycleMode(ServerPlayerEntity player) {
        if (engine.isRunning()) {
            player.sendMessage(Text.translatable("message.ballsports.whac.busy").formatted(Formatting.YELLOW), true);
            return;
        }
        selectedMode = selectedMode.next();
        markDirty();
        broadcastSync();
        player.sendMessage(Text.translatable("message.ballsports.whac.mode_switched",
                Text.translatable(selectedMode.getTranslationKey())).formatted(Formatting.AQUA), true);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.40F, 1.35F);
    }

    public void tryStartGame(ServerPlayerEntity starter) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        if (engine.isRunning()) {
            return;
        }

        // If a neighboring PK partner is already running and waiting for a player B in PK_PVP, join it cleanly!
        WhacAMoleMachineBlockEntity waitingPartner = findAdjacentPartner(sw);
        if (waitingPartner != null && waitingPartner.engine.isRunning()
                && waitingPartner.engine.getMode() == WhacGameMode.PK_PVP
                && waitingPartner.playerB == null && !starter.getUuid().equals(waitingPartner.playerA)) {
            waitingPartner.playerB = starter.getUuid();
            this.selectedMode = WhacGameMode.PK_PVP;
            this.isSecondaryPkMachine = true;
            this.partnerPos = waitingPartner.pos;
            this.playerA = starter.getUuid();
            this.playerB = waitingPartner.playerA;
            this.maidId = null;
            this.engine.start(WhacGameMode.PK_PVP);
            this.resultDisplayTicks = 0;
            this.maidAi.reset();
            WhacAMoleServer.track(this);
            playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.55F, 1.25F);
            starter.sendMessage(Text.translatable("message.ballsports.whac.pk_joined").formatted(Formatting.GREEN), true);
            broadcastSync();
            waitingPartner.broadcastSync();
            return;
        }

        if (selectedMode == WhacGameMode.SOLO) {
            beginRound(WhacGameMode.SOLO, starter.getUuid(), null, null, null, false);
            starter.sendMessage(Text.translatable("message.ballsports.whac.started_solo").formatted(Formatting.GREEN), true);
            return;
        }

        if (selectedMode == WhacGameMode.COOP) {
            ServerPlayerEntity ally = findNearbyPlayer(sw, starter.getUuid(), 6.0);
            beginRound(WhacGameMode.COOP, starter.getUuid(), ally != null ? ally.getUuid() : null, null, null, false);
            if (ally != null) {
                ally.sendMessage(Text.translatable("message.ballsports.whac.started_coop").formatted(Formatting.GREEN), true);
            }
            starter.sendMessage(Text.translatable(ally != null
                    ? "message.ballsports.whac.started_coop"
                    : "message.ballsports.whac.started_coop_solo").formatted(Formatting.GREEN), true);
            return;
        }

        // Dual-machine PK modes require an adjacent side-by-side machine.
        WhacAMoleMachineBlockEntity partner = findAdjacentPartner(sw);
        if (partner == null) {
            starter.sendMessage(Text.translatable("message.ballsports.whac.need_partner").formatted(Formatting.RED), true);
            return;
        }
        if (partner.engine.isRunning()) {
            starter.sendMessage(Text.translatable("message.ballsports.whac.partner_busy").formatted(Formatting.YELLOW), true);
            return;
        }

        if (selectedMode == WhacGameMode.PK_PVP) {
            ServerPlayerEntity opponent = findNearbyPlayer(sw, starter.getUuid(), 6.5);
            if (opponent == null) {
                // Start solo lane waiting for player 2 to right-click the partner machine.
                beginRound(WhacGameMode.PK_PVP, starter.getUuid(), null, null, partner.pos, false);
                starter.sendMessage(Text.translatable("message.ballsports.whac.waiting_p2").formatted(Formatting.AQUA), true);
                return;
            }
            beginRound(WhacGameMode.PK_PVP, starter.getUuid(), opponent.getUuid(), null, partner.pos, false);
            partner.beginRound(WhacGameMode.PK_PVP, opponent.getUuid(), starter.getUuid(), null, this.pos, true);
            starter.sendMessage(Text.translatable("message.ballsports.whac.pk_started").formatted(Formatting.GREEN), true);
            opponent.sendMessage(Text.translatable("message.ballsports.whac.pk_started").formatted(Formatting.GREEN), true);
            return;
        }

        // PK_PVM (Player vs Maid)
        Entity maid = WhacAMoleServer.maidBridge.findAvailableMaid(sw, partner.pos, starter);
        if (maid == null) {
            boolean wrongTask = WhacAMoleServer.maidBridge.hasNearbyWrongTaskMaid(sw, partner.pos, starter);
            starter.sendMessage(Text.translatable(wrongTask
                    ? "message.ballsports.maid.wrong_task_hint"
                    : "message.ballsports.whac.no_maid").formatted(Formatting.YELLOW), true);
            return;
        }
        int tier = WhacAMoleServer.maidBridge.getMaidDifficulty(maid);
        beginRound(WhacGameMode.PK_PVM, starter.getUuid(), null, null, partner.pos, false);
        partner.maidTier = tier;
        partner.beginRound(WhacGameMode.PK_PVM, null, starter.getUuid(), maid.getUuid(), this.pos, true);
        Vec3d stand = partner.findSafeStandPos(sw);
        if (stand != null) {
            WhacAMoleServer.maidBridge.onMaidPrepare(maid, stand, Vec3d.ofCenter(partner.pos));
        }
        starter.sendMessage(Text.translatable("message.ballsports.whac.pvm_started",
                maid.getDisplayName().getString()).formatted(Formatting.LIGHT_PURPLE), true);
        MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.start",
                collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
    }

    private void beginRound(WhacGameMode mode, UUID pA, UUID pB, UUID maid, BlockPos partner, boolean secondary) {
        this.selectedMode = mode;
        this.playerA = pA;
        this.playerB = pB;
        this.maidId = maid;
        this.partnerPos = partner;
        this.isSecondaryPkMachine = secondary;
        this.resultDisplayTicks = 0;
        this.noSpotWarned = false;
        this.maidAi.reset();
        this.engine.start(mode);
        WhacAMoleServer.track(this);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.50F, 1.15F);
        broadcastMaidPose(MaidActionState.READY, -1, 0);
        markDirty();
        broadcastSync();
    }

    public static void tickServer(World world, BlockPos pos, BlockState state, WhacAMoleMachineBlockEntity be) {
        if (!(world instanceof ServerWorld) || !world.isChunkLoaded(pos)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        if (be.resultDisplayTicks > 0) {
            be.resultDisplayTicks--;
            if (be.resultDisplayTicks == 0) {
                be.broadcastSync();
            }
        }
        if (!be.engine.isRunning()) {
            return;
        }

        WhacAMoleServer.track(be);
        long nowTick = sw.getTime();
        boolean prevFever = be.engine.isFever();

        // Check away timeout (>8 blocks for 5s = 100 ticks) on human participants belonging to this machine.
        if (be.maidId == null) {
            boolean anyInRange = false;
            if (be.playerA != null && isPlayerInRange(sw, be.playerA, pos)) {
                anyInRange = true;
            }
            if (be.playerB != null && be.engine.getMode() == WhacGameMode.COOP
                    && isPlayerInRange(sw, be.playerB, pos)) {
                anyInRange = true;
            }
            if (be.engine.updateAwayStatus(anyInRange)) {
                be.abortGame("message.ballsports.whac.away_timeout");
                return;
            }
        }

        // Advance simulation clock & spawning
        boolean finished = be.engine.tick(nowTick);

        if (!prevFever && be.engine.isFever()) {
            be.playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.55F, 1.50F);
            be.spawnWorldParticles(sw, ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.25, pos.getZ() + 0.5, 14, 0.35, 0.25, 0.35);
            if (be.maidId != null) {
                Entity maid = sw.getEntity(be.maidId);
                if (maid != null) {
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.fever",
                            be.collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                }
            }
        }

        // Drive Maid AI on maid-owned PK machine
        if (be.maidId != null && !finished) {
            be.tickMaidAi(sw, nowTick);
        }

        if (finished) {
            be.settleRound(sw);
            return;
        }

        // Periodic compact sync (every 2 ticks = 10Hz) keeps animations crisp and light.
        if (nowTick - be.lastSyncedTick >= SYNC_INTERVAL_TICKS) {
            be.lastSyncedTick = (int) nowTick;
            be.broadcastSync();
        }
    }

    private void tickMaidAi(ServerWorld sw, long nowTick) {
        Entity maid = sw.getEntity(maidId);
        if (maid == null || !maid.isAlive() || !WhacAMoleServer.maidBridge.isMaidValidForGame(maid)) {
            abortGame("message.ballsports.whac.maid_left");
            return;
        }
        Vec3d standSpot = findSafeStandPos(sw);
        if (standSpot != null && !LoadedArea.seat(sw, maid, standSpot)) return;
        Vec3d fallbackFront = idealFrontStandPos();
        double distSq = standSpot != null ? maid.squaredDistanceTo(standSpot) : maid.squaredDistanceTo(fallbackFront);
        boolean atStation = distSq <= 1.35 * 1.35;

        if (!atStation) {
            if (standSpot != null) {
                WhacAMoleServer.maidBridge.onMaidMoveToward(maid, standSpot);
            }
            if (maidAi.updateStuck(false)) {
                if (standSpot != null) {
                    maid.setVelocity(Vec3d.ZERO);
                    maid.velocityModified = true;
                    maid.refreshPositionAndAngles(standSpot.x, standSpot.y, standSpot.z,
                            facing().getOpposite().asRotation(), 0.0F);
                    spawnWorldParticles(sw, ParticleTypes.PORTAL, standSpot.x, standSpot.y + 0.6, standSpot.z, 10, 0.25, 0.35, 0.25);
                    noSpotWarned = false;
                } else if (!noSpotWarned) {
                    noSpotWarned = true;
                    notifyHumans("message.ballsports.whac.maid_no_stand_spot", Formatting.YELLOW);
                }
            }
            return;
        }

        maidAi.updateStuck(true);
        WhacAMoleServer.maidBridge.onMaidStopMove(maid);

        // Keep maid facing the arcade deck.
        double[] offset = WhacAMoleGeometry.localToWorldOffset(0.5, 0.5,
                WhacAMoleMachineBlock.facingToYawDegrees(facing()));
        Vec3d lookAt = new Vec3d(pos.getX() + offset[0], pos.getY() + WhacAMoleGeometry.DECK_Y, pos.getZ() + offset[1]);
        double dx = lookAt.x - maid.getX();
        double dz = lookAt.z - maid.getZ();
        float yaw = (float) (Math.atan2(-dx, dz) * (180.0 / Math.PI));
        maid.setYaw(yaw);
        maid.setHeadYaw(yaw);

        MaidActionState prevAction = maidAi.getActionState();
        int holeToHit = maidAi.tickDecision(engine, maidTier, nowTick, fxRandom);
        if (holeToHit >= 0) {
            WhacAMoleEngine.HitResult res = engine.whack(maidId, holeToHit, false, nowTick);
            if (res.outcome != WhacAMoleEngine.HitOutcome.IGNORED_COOLDOWN
                    && res.outcome != WhacAMoleEngine.HitOutcome.IGNORED_STUNNED
                    && res.outcome != WhacAMoleEngine.HitOutcome.IGNORED_NOT_RUNNING) {
                WhacAMoleServer.maidBridge.onMaidSwingArm(maid);
                handleHitFeedback(sw, maid, res);
                if (res.outcome == WhacAMoleEngine.HitOutcome.HIT_BOMB) {
                    maidAi.triggerBombedDizzy();
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.bomb",
                            collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                } else if (res.outcome == WhacAMoleEngine.HitOutcome.HIT_GOLDEN) {
                    maidAi.triggerCheer(26);
                    spawnWorldParticles(sw, ParticleTypes.HEART, maid.getX(), maid.getY() + 1.5, maid.getZ(), 5, 0.3, 0.2, 0.3);
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.golden",
                            collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                } else if (res.outcome == WhacAMoleEngine.HitOutcome.MISS) {
                    maidAi.triggerMissPout();
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.whac.miss",
                            collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                } else {
                    boolean feverRush = engine.isFever() || engine.getCombo() >= WhacAMoleEngine.FEVER_COMBO_THRESHOLD;
                    maidAi.triggerSmash(holeToHit, feverRush);
                }
                broadcastMaidPose(maidAi.getActionState(), holeToHit, maidAi.getActionTicks());
                broadcastSync();
                return;
            }
        }
        if (maidAi.getActionState() != prevAction || (nowTick % 4 == 0)) {
            broadcastMaidPose(maidAi.getActionState(), maidAi.getTargetHole(), maidAi.getActionTicks());
        }
    }

    public void handlePlayerWhack(ServerPlayerEntity player, int holeIndex, boolean goldHammer) {
        if (!(world instanceof ServerWorld) || !engine.isRunning()) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        UUID pid = player.getUuid();
        if (engine.getMode() == WhacGameMode.SOLO && !pid.equals(playerA)) {
            player.sendMessage(Text.translatable("message.ballsports.whac.not_your_machine").formatted(Formatting.YELLOW), true);
            return;
        }
        if (engine.getMode() == WhacGameMode.COOP) {
            if (playerB == null && !pid.equals(playerA)) {
                playerB = pid;
            }
            if (!pid.equals(playerA) && !pid.equals(playerB)) {
                player.sendMessage(Text.translatable("message.ballsports.whac.not_your_machine").formatted(Formatting.YELLOW), true);
                return;
            }
        }
        if (engine.getMode().isDualMachinePk() && !pid.equals(playerA)) {
            player.sendMessage(Text.translatable("message.ballsports.whac.not_your_machine").formatted(Formatting.YELLOW), true);
            return;
        }

        WhacAMoleEngine.HitResult res = engine.whack(pid, holeIndex, goldHammer, sw.getTime());
        if (res.outcome == WhacAMoleEngine.HitOutcome.IGNORED_COOLDOWN
                || res.outcome == WhacAMoleEngine.HitOutcome.IGNORED_STUNNED
                || res.outcome == WhacAMoleEngine.HitOutcome.IGNORED_BAD_HOLE
                || res.outcome == WhacAMoleEngine.HitOutcome.IGNORED_NOT_RUNNING) {
            return;
        }
        handleHitFeedback(sw, player, res);
        broadcastSync();
    }

    private void handleHitFeedback(ServerWorld sw, Entity attacker, WhacAMoleEngine.HitResult res) {
        Vec3d holePos = holeWorldPos(res.holeIndex);
        switch (res.outcome) {
            case HIT_NORMAL:
                playSoftSound(SoundEvents.BLOCK_WOOD_HIT, 0.55F, 1.15F + Math.min(0.4F, res.comboAfter * 0.03F));
                spawnWorldParticles(sw, ParticleTypes.CRIT, holePos.x, holePos.y + 0.18, holePos.z, 6, 0.10, 0.08, 0.10);
                break;
            case HIT_GOLDEN:
                playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.60F, 1.55F);
                spawnWorldParticles(sw, ParticleTypes.WAX_ON, holePos.x, holePos.y + 0.22, holePos.z, 12, 0.14, 0.15, 0.14);
                spawnWorldParticles(sw, ParticleTypes.HAPPY_VILLAGER, holePos.x, holePos.y + 0.25, holePos.z, 6, 0.12, 0.12, 0.12);
                break;
            case HIT_HELMET_CRACK:
                playSoftSound(SoundEvents.BLOCK_ANVIL_LAND, 0.30F, 1.75F);
                spawnWorldParticles(sw, ParticleTypes.CLOUD, holePos.x, holePos.y + 0.22, holePos.z, 5, 0.10, 0.10, 0.10);
                break;
            case HIT_HELMET_KO:
                playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 0.55F, 1.35F);
                spawnWorldParticles(sw, ParticleTypes.CRIT, holePos.x, holePos.y + 0.20, holePos.z, 10, 0.12, 0.12, 0.12);
                break;
            case HIT_BOMB:
                playSoftSound(SoundEvents.ENTITY_GENERIC_EXTINGUISH_FIRE, 0.55F, 0.72F);
                spawnWorldParticles(sw, ParticleTypes.LARGE_SMOKE, holePos.x, holePos.y + 0.20, holePos.z, 14, 0.18, 0.18, 0.18);
                spawnWorldParticles(sw, ParticleTypes.SMOKE, holePos.x, holePos.y + 0.28, holePos.z, 10, 0.15, 0.15, 0.15);
                if (attacker instanceof ServerPlayerEntity) {
                    ((ServerPlayerEntity) attacker).sendMessage(Text.translatable("message.ballsports.whac.bomb_hit").formatted(Formatting.RED), true);
                }
                break;
            case HIT_CLOCK:
                playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.58F, 1.40F);
                spawnWorldParticles(sw, ParticleTypes.END_ROD, holePos.x, holePos.y + 0.22, holePos.z, 10, 0.12, 0.16, 0.12);
                if (attacker instanceof ServerPlayerEntity) {
                    ((ServerPlayerEntity) attacker).sendMessage(Text.translatable("message.ballsports.whac.clock_bonus").formatted(Formatting.AQUA), true);
                }
                break;
            case MISS:
                playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.35F, 0.75F);
                break;
            default:
                break;
        }
        if (res.goldBonusApplied) {
            spawnWorldParticles(sw, ParticleTypes.ELECTRIC_SPARK, holePos.x, holePos.y + 0.28, holePos.z, 5, 0.10, 0.10, 0.10);
        }
        sendHitFx(sw, res.holeIndex, res.outcome.ordinal(), res.scoreDelta, res.comboAfter,
                attacker != null ? attacker.getId() : -1);
    }

    private void settleRound(ServerWorld sw) {
        int myScore = engine.getScore();
        int myMaxCombo = engine.getMaxCombo();
        WhacGameMode mode = engine.getMode();
        WhacAMoleMachineBlockEntity partner = partnerPos != null && sw.isChunkLoaded(partnerPos)
                ? getPartner(sw) : null;

        // Avoid double-reporting PK result: only primary machine prints comparison once both end.
        if (mode.isDualMachinePk() && partner != null && !isSecondaryPkMachine) {
            int oppScore = partner.engine.getScore();
            if (partner.engine.isRunning()) {
                partner.engine.stop();
                partner.releaseMaid(sw);
                partner.resultDisplayTicks = RESULT_DISPLAY_TICKS;
                partner.lastResultScoreA = oppScore;
                partner.lastResultScoreB = myScore;
                partner.broadcastSync();
            }
            lastResultScoreA = myScore;
            lastResultScoreB = oppScore;
            resultDisplayTicks = RESULT_DISPLAY_TICKS;
            boolean pAWon = myScore > oppScore;
            boolean tied = myScore == oppScore;
            if (tied) {
                notifyHumans("message.ballsports.whac.result_pk_tie", Formatting.GOLD, myScore, oppScore);
            } else {
                String key = pAWon ? "message.ballsports.whac.result_pk_win" : "message.ballsports.whac.result_pk_lose";
                notifyPlayer(sw, playerA, key, pAWon ? Formatting.GREEN : Formatting.YELLOW, myScore, oppScore);
                if (mode == WhacGameMode.PK_PVP && playerB != null) {
                    notifyPlayer(sw, playerB, pAWon ? "message.ballsports.whac.result_pk_lose" : "message.ballsports.whac.result_pk_win",
                            pAWon ? Formatting.YELLOW : Formatting.GREEN, oppScore, myScore);
                }
            }
            if (mode == WhacGameMode.PK_PVM && partner.maidId != null) {
                Entity maid = sw.getEntity(partner.maidId);
                if (maid != null) {
                    boolean maidWon = oppScore > myScore;
                    partner.maidAi.triggerCheer(maidWon ? 44 : 18);
                    partner.broadcastMaidPose(maidWon ? MaidActionState.CHEER : MaidActionState.MISS_POUT, -1, 40);
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid,
                            maidWon ? "voice.ballsports.whac.win" : "voice.ballsports.whac.lose",
                            collectHumanParticipants(), SUBTITLE_RADIUS, false, true);
                }
            }
        } else if (!mode.isDualMachinePk()) {
            lastResultScoreA = myScore;
            lastResultScoreB = 0;
            resultDisplayTicks = RESULT_DISPLAY_TICKS;
            notifyHumans("message.ballsports.whac.result_solo", Formatting.GOLD,
                    myScore, myMaxCombo, engine.getHits(), engine.getGoldenHits());
        }

        // Restrained celebratory chime (volume <= 0.65F).
        playSoftSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55F, 1.25F);
        spawnWorldParticles(sw, ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 16, 0.45, 0.30, 0.45);
        engine.stop();
        releaseMaid(sw);
        WhacAMoleServer.untrack(this);
        markDirty();
        broadcastSync();
    }

    public void handleParticipantDisconnect(UUID pid) {
        if (!engine.isRunning() || !hasParticipant(pid)) {
            return;
        }
        if (engine.getMode() == WhacGameMode.COOP && pid.equals(playerB)) {
            playerB = null;
            return;
        }
        abortGame("message.ballsports.whac.aborted_disconnect");
    }

    public void abortGame(String msgKey) {
        if (!(world instanceof ServerWorld)) {
            engine.stop();
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        if (engine.isRunning()) {
            notifyHumans(msgKey, Formatting.YELLOW);
        }
        engine.stop();
        releaseMaid(sw);
        WhacAMoleServer.untrack(this);
        if (partnerPos != null && sw.isChunkLoaded(partnerPos)) {
            WhacAMoleMachineBlockEntity partner = getPartner(sw);
            if (partner != null && partner != this && partner.engine.isRunning()
                    && pos.equals(partner.partnerPos)) {
                partner.engine.stop();
                partner.releaseMaid(sw);
                partner.partnerPos = null;
                partner.isSecondaryPkMachine = false;
                WhacAMoleServer.untrack(partner);
                partner.broadcastSync();
            }
        }
        partnerPos = null;
        isSecondaryPkMachine = false;
        playerA = null;
        playerB = null;
        markDirty();
        broadcastSync();
    }

    public void onMachineDestroyed() {
        abortGame("message.ballsports.whac.aborted_broken");
        WhacAMoleServer.untrack(this);
    }

    private void releaseMaid(ServerWorld sw) {
        if (maidId != null) {
            Entity maid = sw.getEntity(maidId);
            if (maid != null) {
                WhacAMoleServer.maidBridge.onMaidRelease(maid);
            }
            maidId = null;
        }
    }

    private WhacAMoleMachineBlockEntity findAdjacentPartner(ServerWorld sw) {
        Direction myFacing = facing();
        Direction left = myFacing.rotateYCounterclockwise();
        Direction right = myFacing.rotateYClockwise();
        for (int dist = 1; dist <= 3; dist++) {
            for (Direction side : new Direction[]{right, left}) {
                BlockPos cand = pos.offset(side, dist);
                if (!sw.isChunkLoaded(cand)) {
                    continue;
                }
                BlockEntity be = sw.getBlockEntity(cand);
                if (be instanceof WhacAMoleMachineBlockEntity) {
                    WhacAMoleMachineBlockEntity other = (WhacAMoleMachineBlockEntity) be;
                    if (other.facing() == myFacing) {
                        return other;
                    }
                }
            }
        }
        return null;
    }

    private WhacAMoleMachineBlockEntity getPartner(ServerWorld sw) {
        if (partnerPos == null || !sw.isChunkLoaded(partnerPos)) {
            return null;
        }
        BlockEntity be = sw.getBlockEntity(partnerPos);
        return be instanceof WhacAMoleMachineBlockEntity ? (WhacAMoleMachineBlockEntity) be : null;
    }

    private ServerPlayerEntity findNearbyPlayer(ServerWorld sw, UUID exclude, double radius) {
        double bestSq = radius * radius;
        ServerPlayerEntity best = null;
        for (ServerPlayerEntity p : sw.getPlayers()) {
            if (p == null || p.isSpectator() || p.isDisconnected() || p.getUuid().equals(exclude)) {
                continue;
            }
            double dSq = p.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (dSq <= bestSq) {
                bestSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private static boolean isPlayerInRange(ServerWorld sw, UUID pid, BlockPos pos) {
        if (pid == null) {
            return false;
        }
        ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(pid);
        if (p == null || p.isDisconnected() || p.getWorld() != sw) {
            return false;
        }
        return p.squaredDistanceTo(Vec3d.ofCenter(pos)) <= WhacAMoleEngine.MAX_PLAY_DISTANCE_SQ;
    }

    private Vec3d idealFrontStandPos() {
        Direction front = facing();
        return new Vec3d(pos.getX() + 0.5 + front.getOffsetX() * 1.15,
                pos.getY(),
                pos.getZ() + 0.5 + front.getOffsetZ() * 1.15);
    }

    private Vec3d findSafeStandPos(ServerWorld sw) {
        Direction front = facing();
        Direction right = front.rotateYClockwise();
        int[][] offsets = {{1, 0}, {1, -1}, {1, 1}, {2, 0}, {2, -1}, {2, 1}};
        for (int i = 0; i < offsets.length; i++) {
            BlockPos cand = pos.offset(front, offsets[i][0]).offset(right, offsets[i][1]);
            if (isSafeStandBlock(sw, cand)) {
                return new Vec3d(cand.getX() + 0.5, cand.getY(), cand.getZ() + 0.5);
            }
            if (isSafeStandBlock(sw, cand.down())) {
                BlockPos lower = cand.down();
                return new Vec3d(lower.getX() + 0.5, lower.getY(), lower.getZ() + 0.5);
            }
            if (isSafeStandBlock(sw, cand.up())) {
                BlockPos upper = cand.up();
                return new Vec3d(upper.getX() + 0.5, upper.getY(), upper.getZ() + 0.5);
            }
        }
        return null;
    }

    private static boolean isSafeStandBlock(ServerWorld sw, BlockPos feetPos) {
        if (!sw.isChunkLoaded(feetPos)) {
            return false;
        }
        BlockState floor = sw.getBlockState(feetPos.down());
        BlockState feet = sw.getBlockState(feetPos);
        BlockState head = sw.getBlockState(feetPos.up());
        return floor.isSolid() && feet.getCollisionShape(sw, feetPos).isEmpty()
                && head.getCollisionShape(sw, feetPos.up()).isEmpty();
    }

    private Vec3d holeWorldPos(int holeIndex) {
        double[] off = WhacAMoleGeometry.localToWorldOffset(
                WhacAMoleGeometry.holeLocalX(holeIndex),
                WhacAMoleGeometry.holeLocalZ(holeIndex),
                WhacAMoleMachineBlock.facingToYawDegrees(facing()));
        return new Vec3d(pos.getX() + off[0], pos.getY() + WhacAMoleGeometry.DECK_Y, pos.getZ() + off[1]);
    }

    private List<UUID> collectHumanParticipants() {
        List<UUID> list = new ArrayList<UUID>();
        if (playerA != null) list.add(playerA);
        if (playerB != null && !playerB.equals(playerA)) list.add(playerB);
        return list;
    }

    private void notifyHumans(String key, Formatting color, Object... args) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        for (UUID id : collectHumanParticipants()) {
            notifyPlayer(sw, id, key, color, args);
        }
    }

    private void notifyPlayer(ServerWorld sw, UUID pid, String key, Formatting color, Object... args) {
        if (pid == null) {
            return;
        }
        ServerPlayerEntity p = sw.getServer().getPlayerManager().getPlayer(pid);
        if (p != null && !p.isDisconnected()) {
            p.sendMessage(Text.translatable(key, args).formatted(color), false);
        }
    }

    private void playSoftSound(net.minecraft.sound.SoundEvent sound, float volume, float pitch) {
        if (world != null && !world.isClient) {
            world.playSound(null, pos, sound, SoundCategory.BLOCKS, Math.min(0.65F, volume), pitch);
        }
    }

    private void spawnWorldParticles(ServerWorld sw, net.minecraft.particle.ParticleEffect effect,
                                     double x, double y, double z, int count,
                                     double ox, double oy, double oz) {
        sw.spawnParticles(effect, x, y, z, count, ox, oy, oz, 0.03);
    }

    public void broadcastSync() {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        int partnerScore = 0;
        if (partnerPos != null && sw.isChunkLoaded(partnerPos)) {
            WhacAMoleMachineBlockEntity p = getPartner(sw);
            if (p != null) {
                partnerScore = p.engine.isRunning() ? p.engine.getScore() : lastResultScoreB;
            }
        } else {
            partnerScore = lastResultScoreB;
        }
        final int scoreAOut = engine.isRunning() ? engine.getScore() : lastResultScoreA;
        final int scoreBOut = partnerScore;
        final boolean runningOut = engine.isRunning();
        final WhacGameMode modeOut = engine.isRunning() ? engine.getMode() : selectedMode;
        final WhacPhase phaseOut = engine.getPhase();
        final int remOut = engine.getRemainingTicks();
        final int comboOut = engine.getCombo();
        final int maxComboOut = engine.getMaxCombo();
        final int resTicksOut = resultDisplayTicks;
        final boolean feverOut = engine.isFever();
        final Entity boundMaid = maidId == null ? null : sw.getEntity(maidId);
        final int maidEntId = boundMaid == null ? -1 : boundMaid.getId();
        final int maidActId = maidAi.getActionState().getId();
        final int maidHole = maidAi.getTargetHole();

        Vec3d center = Vec3d.ofCenter(pos);
        for (ServerPlayerEntity player : sw.getPlayers()) {
            if (player.isDisconnected() || player.squaredDistanceTo(center) > SYNC_RADIUS_SQ) {
                continue;
            }
            BallSportsServices.PLATFORM.sendToPlayer(player, WhacAMoleNet.S2C_SYNC, buf -> {
                buf.writeBlockPos(pos);
                buf.writeBoolean(runningOut);
                buf.writeByte(modeOut.getId());
                buf.writeByte(phaseOut.getId());
                buf.writeVarInt(remOut);
                buf.writeVarInt(scoreAOut);
                buf.writeVarInt(scoreBOut);
                buf.writeVarInt(comboOut);
                buf.writeVarInt(maxComboOut);
                buf.writeVarInt(resTicksOut);
                buf.writeBoolean(feverOut);
                buf.writeInt(maidEntId);
                buf.writeByte(maidActId);
                buf.writeByte(maidHole);
                for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
                    WhacHoleState h = engine.getHole(i);
                    buf.writeByte(h.stage.getId());
                    buf.writeByte(h.type.getId());
                    buf.writeBoolean(h.helmetOn);
                    buf.writeByte(Math.min(127, h.stateTicks));
                    buf.writeByte(Math.min(127, h.stayDuration));
                    buf.writeByte(Math.min(127, h.helmetFlyTicks));
                }
            });
        }
    }

    private void sendHitFx(ServerWorld sw, int holeIndex, int outcomeOrd, int delta, int comboAfter, int attackerId) {
        Vec3d center = Vec3d.ofCenter(pos);
        for (ServerPlayerEntity player : sw.getPlayers()) {
            if (player.isDisconnected() || player.squaredDistanceTo(center) > SYNC_RADIUS_SQ) {
                continue;
            }
            BallSportsServices.PLATFORM.sendToPlayer(player, WhacAMoleNet.S2C_HIT_FX, buf -> {
                buf.writeBlockPos(pos);
                buf.writeByte(holeIndex);
                buf.writeByte(outcomeOrd);
                buf.writeVarInt(delta);
                buf.writeVarInt(comboAfter);
                buf.writeInt(attackerId);
            });
        }
    }

    private void broadcastMaidPose(MaidActionState action, int targetHole, int durationTicks) {
        if (!(world instanceof ServerWorld) || maidId == null) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        Entity maid = sw.getEntity(maidId);
        if (maid == null) {
            return;
        }
        final int entId = maid.getId();
        final int actId = action.getId();
        Vec3d center = Vec3d.ofCenter(pos);
        for (ServerPlayerEntity player : sw.getPlayers()) {
            if (player.isDisconnected() || player.squaredDistanceTo(center) > SYNC_RADIUS_SQ) {
                continue;
            }
            BallSportsServices.PLATFORM.sendToPlayer(player, WhacAMoleNet.S2C_MAID_POSE, buf -> {
                buf.writeInt(entId);
                buf.writeByte(actId);
                buf.writeByte(targetHole);
                buf.writeVarInt(durationTicks);
                buf.writeBlockPos(pos);
            });
        }
    }

    public void applyClientSync(boolean running, int modeId, int phaseId, int remTicks,
                                int scoreA, int scoreB, int combo, int maxCombo, int resTicks,
                                boolean fever, int maidEntId, int maidActId, int maidHole,
                                int[] stages, int[] types, boolean[] helmets,
                                int[] stateTicks, int[] stayTicks, int[] flyTicks) {
        this.clientRunning = running;
        this.clientMode = WhacGameMode.byId(modeId);
        this.clientPhase = WhacPhase.byId(phaseId);
        this.clientRemainingTicks = remTicks;
        this.clientScoreA = scoreA;
        this.clientScoreB = scoreB;
        this.clientCombo = combo;
        this.clientMaxCombo = maxCombo;
        this.clientResultTicks = resTicks;
        this.clientFever = fever;
        this.clientMaidEntityId = maidEntId;
        this.clientMaidAction = MaidActionState.byId(maidActId);
        this.clientMaidTargetHole = maidHole;
        for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
            WhacHoleState h = clientHoles[i];
            h.stage = WhacHoleState.Stage.byId(stages[i]);
            h.type = MoleType.byId(types[i]);
            h.helmetOn = helmets[i];
            h.stateTicks = stateTicks[i];
            h.stayDuration = stayTicks[i];
            h.helmetFlyTicks = flyTicks[i];
        }
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(nbt, registryLookup);
        nbt.putInt("SelectedMode", selectedMode.getId());
        nbt.putInt("LastScoreA", lastResultScoreA);
        nbt.putInt("LastScoreB", lastResultScoreB);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(nbt, registryLookup);
        selectedMode = WhacGameMode.byId(nbt.getInt("SelectedMode"));
        lastResultScoreA = nbt.getInt("LastScoreA");
        lastResultScoreB = nbt.getInt("LastScoreB");
        clientMode = selectedMode;
        clientScoreA = lastResultScoreA;
        clientScoreB = lastResultScoreB;
    }

    @Override
    public BlockEntityUpdateS2CPacket toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup registryLookup) {
        return createNbt(registryLookup);
    }

    @Override
    public void markRemoved() {
        if (world instanceof ServerWorld && isRunning()) {
            abortGame(null);
        }
        WhacAMoleServer.untrack(this);
        super.markRemoved();
    }
}
