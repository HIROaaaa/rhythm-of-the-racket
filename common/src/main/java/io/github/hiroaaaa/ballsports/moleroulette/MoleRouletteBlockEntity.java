package io.github.hiroaaaa.ballsports.moleroulette;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidEmotion;
import net.minecraft.block.Blocks;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Authoritative 3x3 Mole Roulette BlockEntity.
 *
 * <p>Anti-leak contract:
 * <ul>
 *   <li>Every recipient receives an individually built {@link MoleViewSnapshot} from {@code engine.createView(side)}.</li>
 *   <li>During HIDE_PHASE and ATTACK_PHASE, the hider entity is inside the cabinet
 *       silenced via crash-safe tag, and flagged hidden
 *       so clients suppress model, shadow, held items, hitbox, and nametag.</li>
 * </ul>
 */
public class MoleRouletteBlockEntity extends BlockEntity {
    public static final double SYNC_RADIUS_SQ = 36.0 * 36.0;
    public static final int SYNC_INTERVAL_TICKS = 4;
    public static final double SUBTITLE_RADIUS = 16.0;

    private final MoleRouletteEngine engine = new MoleRouletteEngine(new Random());

    private MoleGameMode selectedMode = MoleGameMode.PVM;
    private MoleAiDifficulty aiDifficulty = MoleAiDifficulty.NORMAL;
    private UUID side0Uuid;
    private UUID side1Uuid;
    private UUID maidId;
    private String side0Name = "";
    private String side1Name = "";
    private Vec3d side0ReturnPos;
    private Vec3d side1ReturnPos;
    private float side0ReturnYaw;
    private float side1ReturnYaw;
    private boolean helmetImpact;
    private int lastSyncedTick = -1;
    private int lastWinnerSide = -1;
    private boolean decoyRevealPending = false;
    private int pendingDecoyRevealHole = -1;

    // Client mirror snapshot (safe role-scoped view from S2C_SYNC)
    private MoleViewSnapshot clientView;
    private String clientSide0Name = "";
    private String clientSide1Name = "";
    private int clientSide0EntityId = -1;
    private int clientSide1EntityId = -1;
    private boolean clientHiderConcealed = false;
    private int clientHiderEntityId = -1;

    public MoleRouletteBlockEntity(BlockPos pos, BlockState state) {
        super(MoleRoulette.MACHINE_TYPE, pos, state);
    }

    public Direction facing() {
        BlockState s = getCachedState();
        if (s != null && s.contains(Properties.HORIZONTAL_FACING)) {
            return s.get(Properties.HORIZONTAL_FACING);
        }
        return Direction.NORTH;
    }

    public boolean isRunning() {
        if (world != null && world.isClient) {
            return clientView != null && clientView.phase.isRunning();
        }
        return engine.isRunning();
    }

    public boolean isAttackPhase() {
        return engine.getPhase() == MolePhase.ATTACK_PHASE;
    }

    public MoleGameMode getSelectedMode() {
        return world != null && world.isClient && clientView != null ? clientView.mode : selectedMode;
    }

    public MoleAiDifficulty getAiDifficulty() {
        return world != null && world.isClient && clientView != null ? clientView.aiDifficulty : aiDifficulty;
    }

    public UUID getMaidId() {
        return maidId;
    }

    public boolean isParticipant(UUID id) {
        return id != null && (id.equals(side0Uuid) || id.equals(side1Uuid));
    }

    public boolean hasParticipantOrWaiting(UUID id) {
        return isParticipant(id);
    }

    public boolean isAttacker(UUID id) {
        int s = sideOf(id);
        return s >= 0 && engine.getAttackerSide() == s;
    }

    public int sideOf(UUID id) {
        if (id == null) {
            return -1;
        }
        if (id.equals(side0Uuid)) return 0;
        if (id.equals(side1Uuid)) return 1;
        return -1;
    }

    public MoleViewSnapshot getClientView() {
        return clientView;
    }

    public String getClientSide0Name() {
        return clientSide0Name;
    }

    public String getClientSide1Name() {
        return clientSide1Name;
    }

    public int getClientSide0EntityId() {
        return clientSide0EntityId;
    }

    public int getClientSide1EntityId() {
        return clientSide1EntityId;
    }

    public boolean isClientHiderConcealed() {
        return clientHiderConcealed;
    }

    public int getClientHiderEntityId() {
        return clientHiderEntityId;
    }

    public void cycleMode(ServerPlayerEntity player) {
        if (engine.isRunning() || side0Uuid != null) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.busy").formatted(Formatting.YELLOW), true);
            return;
        }
        // Single-gesture 4-state cycle: PvM Easy -> PvM Normal -> PvM Hard -> PvP -> PvM Easy.
        if (selectedMode == MoleGameMode.PVM) {
            if (aiDifficulty == MoleAiDifficulty.HARD) {
                selectedMode = MoleGameMode.PVP;
                aiDifficulty = MoleAiDifficulty.NORMAL;
            } else {
                aiDifficulty = aiDifficulty.next();
            }
        } else {
            selectedMode = MoleGameMode.PVM;
            aiDifficulty = MoleAiDifficulty.EASY;
        }
        engine.setMode(selectedMode);
        engine.setAiDifficulty(aiDifficulty);
        markDirty();
        broadcastSync();
        if (selectedMode == MoleGameMode.PVM) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.mode_pvm_switched",
                    Text.translatable(aiDifficulty.getTranslationKey())).formatted(Formatting.AQUA), true);
        } else {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.mode_switched",
                    Text.translatable(selectedMode.getTranslationKey())).formatted(Formatting.AQUA), true);
        }
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.40F, 1.35F);
    }

    private boolean stageReady(ServerWorld sw, ServerPlayerEntity player) {
        net.minecraft.util.math.Box stage = new net.minecraft.util.math.Box(pos.up(3)).expand(1, 0, 1).stretch(0, 3, 0);
        BlockPos roof = pos.up(2);
        if (sw.isChunkLoaded(roof) && sw.getBlockState(roof).isOf(MoleRoulette.MACHINE_PART)
                && stage.maxY <= sw.getBottomY()+sw.getHeight() && LoadedArea.loaded(sw, stage.expand(.01))
                && !sw.getBlockCollisions(null, stage).iterator().hasNext()) return true;
        player.sendMessage(Text.translatable("message.ballsports.mole_roulette.clear_stage"), true);
        return false;
    }

    public void tryJoinOrStart(ServerPlayerEntity player) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        if (engine.isRunning()) {
            if (isParticipant(player.getUuid())) {
                sendSyncToPlayer(player);
            } else {
                player.sendMessage(Text.translatable("message.ballsports.mole_roulette.busy").formatted(Formatting.YELLOW), true);
            }
            return;
        }
        if (MoleRouletteServer.isProtected(player.getUuid())) return;
        if (selectedMode == MoleGameMode.PVM) {
            Entity maid = MoleRouletteServer.maidBridge.findAvailableMaid(sw, pos, player);
            if (maid == null) {
                player.sendMessage(Text.translatable("message.ballsports.mole_roulette.no_maid").formatted(Formatting.YELLOW), true);
                return;
            }
            startWithMaid(player, maid);
            return;
        }

        if (!stageReady(sw, player)) return;
        // PvP join queue
        if (side0Uuid == null) {
            side0Uuid = player.getUuid();
            side0Name = player.getName().getString();
            MoleRouletteServer.track(this);
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.waiting_p2").formatted(Formatting.AQUA), true);
            broadcastSync();
            return;
        }
        if (side0Uuid.equals(player.getUuid())) {
            // Right-clicking again while waiting cancels waiting cleanly.
            side0Uuid = null;
            side0Name = "";
            MoleRouletteServer.untrack(this);
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.left_queue").formatted(Formatting.GRAY), true);
            broadcastSync();
            return;
        }
        ServerPlayerEntity p0 = sw.getServer().getPlayerManager().getPlayer(side0Uuid);
        if (MoleRouletteServer.isProtected(side0Uuid)) return;
        if (p0 == null || p0.isDisconnected() || p0.getWorld() != sw) {
            side0Uuid = player.getUuid();
            side0Name = player.getName().getString();
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.waiting_p2").formatted(Formatting.AQUA), true);
            broadcastSync();
            return;
        }
        side1Uuid = player.getUuid();
        side1Name = player.getName().getString();
        maidId = null;
        captureReturnStates(sw);
        engine.startMatch(MoleGameMode.PVP);
        onMatchStarted(sw);
    }

    /**
     * Starts a PvM match directly against a challenged Touhou Little Maid entity.
     */
    public boolean startWithMaid(ServerPlayerEntity player, Entity maid) {
        if (!(world instanceof ServerWorld) || engine.isRunning() || player == null || maid == null || MoleRouletteServer.isProtected(player.getUuid())) {
            return false;
        }
        ServerWorld sw = (ServerWorld) world;
        if (!stageReady(sw, player) || !MoleRouletteServer.maidBridge.isMaidValidForGame(maid)) {
            return false;
        }
        selectedMode = MoleGameMode.PVM;
        side0Uuid = player.getUuid();
        side0Name = player.getName().getString();
        side1Uuid = maid.getUuid();
        side1Name = maid.getDisplayName().getString();
        maidId = maid.getUuid();
        captureReturnStates(sw);
        MoleRouletteServer.maidBridge.onMaidReset(maidId);
        MoleRouletteServer.maidBridge.onMaidPrepare(maid, centerPodiumPos());
        engine.setAiDifficulty(aiDifficulty);
        engine.startMatch(MoleGameMode.PVM);
        onMatchStarted(sw);
        String persKey = MoleRouletteServer.maidBridge.getPersonalityKey(maid);
        player.sendMessage(Text.translatable("message.ballsports.mole_roulette.pvm_started",
                side1Name, Text.translatable(persKey)).formatted(Formatting.LIGHT_PURPLE), false);
        player.sendMessage(Text.translatable("message.ballsports.mole_roulette.difficulty_active",
                Text.translatable(aiDifficulty.getTranslationKey())).formatted(Formatting.AQUA), true);
        MoleRouletteServer.maidBridge.onMaidEmotion(maid, MoleMaidEmotion.MATCH_START);
        MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.mole_roulette.start",
                collectHumans(), SUBTITLE_RADIUS, false, true);
        return true;
    }

    void reportTail(ServerPlayerEntity player, int hasTail) {
        if (maidId != null && player.getUuid().equals(side0Uuid)
                && (engine.getPhase() == MolePhase.SUPPLY
                || engine.getPhase() == MolePhase.HIDE_PHASE
                || engine.getPhase() == MolePhase.ATTACK_PHASE)) {
            engine.setWineFoxSide(hasTail == 1 ? 1 : -1);
        }
    }

    private void onMatchStarted(ServerWorld sw) {
        decoyRevealPending = false;
        pendingDecoyRevealHole = -1;
        MoleRouletteServer.track(this);
        // Wait for client model observation to confirm actual tail bones (excludes tailless skins like winefox_astronaut).
        engine.setWineFoxSide(-1);
        if (side0Uuid != null) MoleRouletteServer.setProtected(side0Uuid, true);
        if (side1Uuid != null) MoleRouletteServer.setProtected(side1Uuid, true);
        positionEntitiesForPhase(sw);
        drainAndDispatchEvents(sw);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.55F, 1.15F);
        broadcastSync();
        markDirty();
    }

    public static void tickServer(World world, BlockPos pos, BlockState state, MoleRouletteBlockEntity be) {
        if (!(world instanceof ServerWorld) || !world.isChunkLoaded(pos)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        MoleRouletteServer.registerLoaded(be);
        if (!be.engine.isRunning()) {
            if (be.side0Uuid != null) {
                ServerPlayerEntity waiting = sw.getServer().getPlayerManager().getPlayer(be.side0Uuid);
                if (waiting == null || waiting.isDisconnected() || waiting.getWorld() != sw
                        || waiting.squaredDistanceTo(Vec3d.ofCenter(pos)) > 144.0) {
                    be.side0Uuid = null;
                    be.side0Name = "";
                    MoleRouletteServer.untrack(be);
                    be.broadcastSync();
                }
            }
            return;
        }
        MoleRouletteServer.track(be);

        // Ensure participants remain valid and in same world.
        if (!be.checkParticipantsAlive(sw)) {
            be.abortMatch("message.ballsports.mole_roulette.aborted_disconnect");
            return;
        }

        MolePhase prevPhase = be.engine.getPhase();
        be.engine.tick();
        MolePhase nextPhase = be.engine.getPhase();

        if (prevPhase != nextPhase) {
            be.onPhaseChanged(sw, prevPhase, nextPhase);
        } else if (nextPhase.isHiderConcealed()) {
            be.anchorPlayers(sw);
        } else if (nextPhase == MolePhase.MATCH_END) {
            be.positionEntitiesForPhase(sw);
        } else if (nextPhase.isResolve()) {
            be.animateResolve(sw);
        }

        if (be.engine.isRunning() && be.maidId != null) {
            be.tickMaidTurn(sw);
        }

        be.drainAndDispatchEvents(sw);

        long now = sw.getTime();
        if (prevPhase != nextPhase || now - be.lastSyncedTick >= SYNC_INTERVAL_TICKS) {
            be.lastSyncedTick = (int) now;
            be.broadcastSync();
        }
    }

    private void onPhaseChanged(ServerWorld sw, MolePhase prev, MolePhase next) {
        if (next == MolePhase.WAITING) {
            // Natural end after MATCH_END timer elapsed.
            lastWinnerSide = engine.getWinnerSide();
            releaseAllParticipants(sw, true);
            markDirty();
            broadcastSync();
            return;
        }
        if (prev == MolePhase.HIDE_PHASE && next == MolePhase.ATTACK_PHASE && decoyRevealPending) {
            decoyRevealPending = false;
            int hole = pendingDecoyRevealHole;
            pendingDecoyRevealHole = -1;
            if (hole >= 0 && hole < MoleRouletteGeometry.HOLE_COUNT) {
                Vec3d hp = holeWorldPos(hole);
                spawnParticles(sw, ParticleTypes.NOTE, hp.x, hp.y + 0.55, hp.z, 8, 0.22, 0.18, 0.22);
                spawnParticles(sw, ParticleTypes.CLOUD, hp.x, hp.y + 0.30, hp.z, 6, 0.18, 0.12, 0.18);
                sendEventPacket(sw, MoleRouletteEngine.EventKind.ITEM_DECOY_BELL, -1, hole, 0,
                        AnimationVariant.STANDARD, false, false);
            }
        }
        positionEntitiesForPhase(sw);
        if (next == MolePhase.MATCH_END) {
            int winner = engine.getWinnerSide();
            lastWinnerSide = winner;
            String winName = winner == 0 ? side0Name : side1Name;
            notifyHumans(sw, "message.ballsports.mole_roulette.match_end", Formatting.GOLD, winName);
            spawnParticles(sw, ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.35, pos.getZ() + 0.5,
                    18, 0.85, 0.35, 0.85);
            if (maidId != null) {
                Entity maid = sw.getEntity(maidId);
                if (maid != null) {
                    MoleRouletteServer.maidBridge.onMaidEmotion(maid,
                            winner == 1 ? MoleMaidEmotion.VICTORY : MoleMaidEmotion.DEFEAT);
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid,
                            winner == 1 ? "voice.ballsports.mole_roulette.win" : "voice.ballsports.mole_roulette.lose",
                            collectHumans(), SUBTITLE_RADIUS, false, true);
                }
            }
        }
    }

    private void tickMaidTurn(ServerWorld sw) {
        Entity maid = sw.getEntity(maidId);
        if (maid == null || !maid.isAlive()) {
            return;
        }
        int maidSide = 1;
        MolePhase p = engine.getPhase();
        if (p == MolePhase.DISCARD_OVERFLOW) {
            if (engine.tickMaidDiscard(io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidPersonality.fromUuid(maidId), aiDifficulty)) {
                if (engine.getPhase() != p) onPhaseChanged(sw, p, engine.getPhase());
                broadcastSync();
            }
            return;
        }
        if (p == MolePhase.HIDE_PHASE && engine.getHiderSide() != maidSide) {
            return;
        }
        if (p == MolePhase.ATTACK_PHASE && engine.getAttackerSide() != maidSide) {
            return;
        }
        if (p != MolePhase.HIDE_PHASE && p != MolePhase.ATTACK_PHASE) {
            return;
        }
        // Strictly pass ONLY the role-scoped view (never the engine or opponent secret hole).
        MoleViewSnapshot view = engine.createView(maidSide);
        MoleRouletteServer.MaidDecision decision = MoleRouletteServer.maidBridge.planNextMove(maid, view, aiDifficulty, sw.getTime());
        if (decision == null || decision.kind == MoleRouletteServer.MaidDecision.Kind.WAIT) {
            return;
        }
        switch (decision.kind) {
            case USE_ITEM: {
                MoleRouletteEngine.ActionResult res = engine.useItem(maidSide, decision.slot, decision.targetHole);
                if (res == MoleRouletteEngine.ActionResult.OK) {
                    drainAndDispatchEvents(sw);
                    broadcastSync();
                }
                break;
            }
            case CONFIRM_HIDE: {
                MoleRouletteEngine.ActionResult res = engine.confirmHide(maidSide, decision.targetHole);
                if (res == MoleRouletteEngine.ActionResult.OK) {
                    onPhaseChanged(sw, MolePhase.HIDE_PHASE, engine.getPhase());
                    drainAndDispatchEvents(sw);
                    broadcastSync();
                }
                break;
            }
            case ATTACK_HOLE: {
                MoleRouletteEngine.ActionResult res = engine.attackHole(maidSide, decision.targetHole);
                if (res == MoleRouletteEngine.ActionResult.OK) {
                    MoleRouletteServer.maidBridge.onMaidSwingArm(maid);
                    onPhaseChanged(sw, MolePhase.ATTACK_PHASE, engine.getPhase());
                    drainAndDispatchEvents(sw);
                    broadcastSync();
                }
                break;
            }
            default:
                break;
        }
    }

    public void handleSelectHide(ServerPlayerEntity player, int hole) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        int side = sideOf(player.getUuid());
        if (side < 0) {
            return;
        }
        MoleRouletteEngine.ActionResult res = engine.selectHideHole(side, hole);
        if (res == MoleRouletteEngine.ActionResult.OK) {
            sendSyncToPlayer(player);
        } else {
            notifyActionError(player, res);
        }
    }

    public void handleConfirmHide(ServerPlayerEntity player, int hole) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        int side = sideOf(player.getUuid());
        if (side < 0) {
            return;
        }
        MolePhase prev = engine.getPhase();
        MoleRouletteEngine.ActionResult res = engine.confirmHide(side, hole);
        if (res == MoleRouletteEngine.ActionResult.OK) {
            playSoftSound(SoundEvents.BLOCK_WOOD_PLACE, 0.40F, 0.85F);
            onPhaseChanged(sw, prev, engine.getPhase());
            drainAndDispatchEvents(sw);
            broadcastSync();
        } else {
            notifyActionError(player, res);
        }
    }

    public void handleAttackHole(ServerPlayerEntity player, int hole) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        int side = sideOf(player.getUuid());
        if (side < 0) {
            return;
        }
        MolePhase prev = engine.getPhase();
        MoleRouletteEngine.ActionResult res = engine.attackHole(side, hole);
        if (res == MoleRouletteEngine.ActionResult.OK) {
            player.swingHand(Hand.MAIN_HAND, true);
            onPhaseChanged(sw, prev, engine.getPhase());
            drainAndDispatchEvents(sw);
            broadcastSync();
        } else {
            notifyActionError(player, res);
        }
    }

    public void handleUseItem(ServerPlayerEntity player, int slot, int targetHole, boolean discard) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        if (engine.getPhase().isResolve() || engine.getPhase() == MolePhase.MATCH_END) {
            notifyActionError(player, MoleRouletteEngine.ActionResult.INVALID_PHASE);
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        int side = sideOf(player.getUuid());
        if (side < 0) {
            return;
        }
        MolePhase prev = engine.getPhase();
        int index = MoleHotbar.heldIndex(player, slot, engine.getItems(side));
        MoleRouletteEngine.ActionResult res = index < 0 ? MoleRouletteEngine.ActionResult.INVALID_SLOT
                : (discard ? engine.discard(side, index) : engine.useItem(side, index, targetHole));
        if (res == MoleRouletteEngine.ActionResult.OK) {
            MoleHotbar.consume(player, slot);
            if (discard) playSoundAt(sw, player.getPos(), SoundEvents.ENTITY_ITEM_PICKUP, .35F, 1.3F);
            if (engine.getPhase() != prev) onPhaseChanged(sw, prev, engine.getPhase());
            drainAndDispatchEvents(sw);
            broadcastSync();
        } else {
            notifyActionError(player, res);
        }
    }

    public void handleLeave(ServerPlayerEntity player) {
        if (side0Uuid != null && side0Uuid.equals(player.getUuid()) && !engine.isRunning()) {
            side0Uuid = null;
            side0Name = "";
            MoleRouletteServer.untrack(this);
            broadcastSync();
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.left_queue").formatted(Formatting.GRAY), true);
            return;
        }
        if (isParticipant(player.getUuid()) && engine.isRunning()) {
            abortMatch("message.ballsports.mole_roulette.aborted_leave");
        }
    }

    public void handleParticipantDisconnect(UUID uuid) {
        if (!engine.isRunning()) {
            if (uuid.equals(side0Uuid)) {
                side0Uuid = null;
                side0Name = "";
                MoleRouletteServer.untrack(this);
                broadcastSync();
            }
            return;
        }
        abortMatch("message.ballsports.mole_roulette.aborted_disconnect");
    }

    public void onMachineDestroyed() {
        abortMatch("message.ballsports.mole_roulette.aborted_broken");
        MoleRouletteServer.untrack(this);
    }

    public void abortMatch(String messageKey) {
        if (world instanceof ServerWorld) {
            ServerWorld sw = (ServerWorld) world;
            if (engine.isRunning() && messageKey != null) {
                notifyHumans(sw, messageKey, Formatting.YELLOW);
            }
            engine.resetMatch();
            if (side1Uuid != null) releaseAllParticipants(sw, true);
            else {
                side0Uuid = null;
                side0Name = "";
            }
            broadcastSync();
        } else {
            engine.resetMatch();
        }
        MoleRouletteServer.untrack(this);
        markDirty();
    }

    private void captureReturnStates(ServerWorld sw) {
        Entity e0 = findEntity(sw, side0Uuid);
        if (e0 != null) {
            side0ReturnPos = e0.getPos();
            side0ReturnYaw = e0.getYaw();
        }
        Entity e1 = findEntity(sw, side1Uuid);
        if (e1 != null) {
            side1ReturnPos = e1.getPos();
            side1ReturnYaw = e1.getYaw();
        }
    }

    private void releaseAllParticipants(ServerWorld sw, boolean restorePos) {
        decoyRevealPending = false;
        pendingDecoyRevealHole = -1;
        releaseSide(sw, side0Uuid, restorePos ? side0ReturnPos : null, side0ReturnYaw);
        releaseSide(sw, side1Uuid, restorePos ? side1ReturnPos : null, side1ReturnYaw);
        if (maidId != null) {
            Entity maid = sw.getEntity(maidId);
            if (maid != null) {
                MoleRouletteServer.maidBridge.onMaidClearEmotion(maid);
                MoleRouletteServer.maidBridge.onMaidRelease(maid);
            }
            MoleRouletteServer.maidBridge.onMaidReset(maidId);
        }
        side0Uuid = null;
        side1Uuid = null;
        maidId = null;
        side0Name = "";
        side1Name = "";
        side0ReturnPos = null;
        side1ReturnPos = null;
    }

    private void releaseSide(ServerWorld sw, UUID uuid, Vec3d returnPos, float returnYaw) {
        if (uuid == null) {
            return;
        }
        MoleRouletteServer.setProtected(uuid, false);
        MoleRouletteServer.setHidden(uuid, false);
        Entity ent = findEntity(sw, uuid);
        if (ent != null) {
            if (ent instanceof ServerPlayerEntity) MoleHotbar.restore((ServerPlayerEntity)ent);
            MoleRouletteServer.applySilent(ent, false);
            if (returnPos != null) {
                if (!LoadedArea.space(sw, ent, ent.getBoundingBox().offset(returnPos.subtract(ent.getPos())))) {
                    returnPos = landing(sw, ent, uuid.equals(side0Uuid) ? 0 : 1);
                }
                safeTeleport(sw, ent, returnPos, returnYaw);
                ent.setVelocity(Vec3d.ZERO);
                ent.velocityModified = true;
            }
        }
    }

    private boolean checkParticipantsAlive(ServerWorld sw) {
        Entity e0 = findEntity(sw, side0Uuid);
        Entity e1 = findEntity(sw, side1Uuid);
        if (e0 == null || !e0.isAlive() || e0.getWorld() != sw) {
            return false;
        }
        if (e1 == null || !e1.isAlive() || e1.getWorld() != sw) {
            return false;
        }
        if (maidId != null && !MoleRouletteServer.maidBridge.isMaidValidForGame(e1)) {
            return false;
        }
        return true;
    }

    private void standBeside(ServerWorld sw, int side) {
        Entity actor = findEntity(sw, side == 0 ? side0Uuid : side1Uuid);
        if (actor != null) {
            Vec3d seat = landing(sw, actor, side);
            safeTeleport(sw, actor, seat, facingYawTowardCenter(seat));
        }
    }

    private void positionEntitiesForPhase(ServerWorld sw) {
        MolePhase p = engine.getPhase();
        int atk = engine.getAttackerSide();
        int hide = engine.getHiderSide();
        Entity atkEnt = findEntity(sw, atk == 0 ? side0Uuid : side1Uuid);
        Entity hideEnt = findEntity(sw, hide == 0 ? side0Uuid : side1Uuid);

        if (p == MolePhase.SUPPLY || p == MolePhase.DISCARD_OVERFLOW) {
            MoleHotbar.sync(findPlayer(sw, side0Uuid), engine.getItems(0));
            MoleHotbar.sync(findPlayer(sw, side1Uuid), engine.getItems(1));
        }
        if (p.isHiderConcealed()) {
            setConcealed(atkEnt, false);
            setConcealed(hideEnt, true);
            Vec3d origin = Vec3d.ofBottomCenter(pos);
            safeTeleport(sw, atkEnt, origin.add(0, MoleRouletteGeometry.roleHeight(p, atk, atk)+.01, 0),
                    atkEnt != null ? atkEnt.getYaw() : facing().asRotation());
            if (p != MolePhase.ATTACK_PHASE) safeTeleport(sw, hideEnt,
                    origin.add(0, MoleRouletteGeometry.roleHeight(p, atk, hide), 0), facing().asRotation());
        } else if (p == MolePhase.RESOLVE_HIT || p == MolePhase.RESOLVE_MISS) {
            setConcealed(atkEnt, false);
            setConcealed(hideEnt, false);
            animateResolve(sw);
        } else if (p == MolePhase.MATCH_END) {
            setConcealed(atkEnt, false);
            setConcealed(hideEnt, false);
            Entity winner = engine.getWinnerSide() == atk ? atkEnt : hideEnt;
            safeTeleport(sw, winner, centerPodiumPos(), facing().asRotation());
            standBeside(sw, 1-engine.getWinnerSide());
        }
    }

    private void anchorPlayers(ServerWorld sw) {
        int hide = engine.getHiderSide();
        Entity hider = findEntity(sw, hide == 0 ? side0Uuid : side1Uuid);
        Entity attacker = findEntity(sw, hide == 0 ? side1Uuid : side0Uuid);
        if (hider != null) {
            Vec3d offset = hider.getPos().subtract(centerAnchorPos());
            if (Math.abs(offset.x) > 1.12 || Math.abs(offset.z) > 1.12 || offset.y < -.05 || offset.y > .5) {
                safeTeleport(sw, hider, centerAnchorPos(), hider.getYaw());
            }
        }
        if (attacker != null && attacker.squaredDistanceTo(centerPodiumPos()) > 0.035) {
            safeTeleport(sw, attacker, centerPodiumPos(), attacker.getYaw());
        }
    }

    private static double ramp(int tick, int start, int duration) {
        return Math.max(0, Math.min(1, (tick - start) / (double)duration));
    }

    private Vec3d hideOrigin;
    private float windupYaw;
    private MoleFlight flight;

    private MoleFlight planFlight(ServerWorld sw, Entity actor, int hole) {
        double[] h = MoleRouletteGeometry.holeOffset(hole, MoleRouletteBlock.facingToYawDegrees(facing()));
        double d = Math.hypot(h[0], h[1]);
        return planFlightDir(sw, actor, -h[0] / d, -h[1] / d, LAUNCH, LAND, 0.0, 3.01, 0.0);
    }

    private MoleFlight planFlightDir(ServerWorld sw, Entity actor, double dx, double dz,
                                     int launchTick, int landTick,
                                     double startX, double startY, double startZ) {
        Vec3d center = Vec3d.ofBottomCenter(pos);
        return MoleFlight.planFromDirection(dx, dz, actor.getWidth() / 2 + .025, engine.resolveTicks(),
                launchTick, landTick, startX, startY, startZ,
                new MoleFlight.Terrain() {
            public MoleFlight.Cell cell(int x, int y, int z) {
                BlockPos p = pos.add(x,y,z);
                net.minecraft.block.BlockState state = io.github.hiroaaaa.ballsports.core.util.LoadedBlocks.stateIfLoaded(sw,p);
                if (state == null || !state.getFluidState().isEmpty() || state.isOf(Blocks.CACTUS)
                        || state.isOf(Blocks.MAGMA_BLOCK) || state.isOf(Blocks.CAMPFIRE)
                        || state.isOf(Blocks.SOUL_CAMPFIRE) || state.isOf(Blocks.FIRE)
                        || state.isOf(Blocks.SOUL_FIRE) || state.isOf(Blocks.POWDER_SNOW)
                        || state.isOf(Blocks.SWEET_BERRY_BUSH)) return MoleFlight.Cell.UNSAFE;
                return state.isFullCube(sw,p) ? MoleFlight.Cell.SOLID : MoleFlight.Cell.PASSABLE;
            }

            public boolean clear(double x, double y, double z) {
                Vec3d target = center.add(x,y,z);
                net.minecraft.util.math.Box body = actor.getBoundingBox().offset(target.subtract(actor.getPos()));
                if (target.y <= sw.getBottomY() || !sw.getWorldBorder().contains(body)
                        || !LoadedArea.loaded(sw,body.expand(1)) || sw.getBlockCollisions(actor,body).iterator().hasNext()) return false;
                for (BlockPos p : BlockPos.iterate(BlockPos.ofFloored(body.minX,body.minY,body.minZ),
                        BlockPos.ofFloored(body.maxX,body.maxY,body.maxZ))) {
                    if (cell(p.getX()-pos.getX(),p.getY()-pos.getY(),p.getZ()-pos.getZ()) == MoleFlight.Cell.UNSAFE) return false;
                }
                return true;
            }
        });
    }

    private void animateResolve(ServerWorld sw) {
        int t = engine.resolveTicks() - engine.getRemainingTicks();
        int side = engine.resolvingAttacker();
        Entity a = findEntity(sw, side == 0 ? side0Uuid : side1Uuid);
        Entity h = findEntity(sw, side == 0 ? side1Uuid : side0Uuid);
        if (a == null || h == null) return;
        int resolveTargetHole = engine.strikeHole();
        int resolveRealHole = engine.getHiddenHoleServerOnly();
        Vec3d strike = holePopPos(resolveTargetHole);
        Vec3d hole = engine.getPhase() == MolePhase.RESOLVE_HIT ? strike : holePopPos(resolveRealHole);
        Vec3d origin = Vec3d.ofBottomCenter(pos);
        int facingYaw = MoleRouletteBlock.facingToYawDegrees(facing());
        Vec3d dest;
        float yaw = MoleRouletteGeometry.yawToFaceHole(resolveTargetHole, facingYaw);
        float turn = facingYawTowardCenter(hole);
        AnimationVariant variant = engine.getResolveVariant();
        boolean fox = variant.isWineFoxSpecial();
        boolean hit = engine.getPhase() == MolePhase.RESOLVE_HIT;
        boolean pull = hit && fox;
        boolean isKo = engine.getHp(0) <= 0 || engine.getHp(1) <= 0;
        if (t == 0 || hideOrigin == null || ((!hit || pull) && flight == null)) {
            hideOrigin = h.getPos();
            windupYaw = a.getYaw();
            if (!hit) {
                flight = planFlight(sw, a, resolveRealHole);
            } else if (pull) {
                double[] tan = MoleRouletteGeometry.spinTangent(resolveTargetHole, facingYaw);
                double[] launchPos = MoleRouletteGeometry.foxPullPos(resolveTargetHole, facingYaw, FLING);
                flight = planFlightDir(sw, h, tan[0], tan[1], FLING, FOX_LAND,
                        launchPos[0], launchPos[1], launchPos[2]);
            } else {
                flight = null;
            }
        }
        if (pull) {
            yaw = t < POP ? windupYaw + net.minecraft.util.math.MathHelper.wrapDegrees(yaw - windupYaw) * progress(t, 0, GRAB)
                    : MoleRouletteGeometry.spinYaw(resolveTargetHole, facingYaw, t);
        } else {
            yaw = windupYaw + net.minecraft.util.math.MathHelper.wrapDegrees(yaw - windupYaw) * progress(t, 0, WINDUP);
        }
        double[] step = MoleRouletteGeometry.step(resolveTargetHole, facingYaw, pull, t);
        Vec3d attackerPos = origin.add(step[0], step[1], step[2]);
        int impactTick = hit ? (pull ? TUG_ONE : IMPACT) : COUNTER;
        if (t == IMPACT && !hit) {
            double[] face = MoleRouletteGeometry.hammer(resolveTargetHole, facingYaw, false, false, t);
            Vec3d rim = origin.add(face[0], face[1], face[2]);
            spawnParticles(sw, ParticleTypes.POOF, rim.x, rim.y, rim.z, 12, .19, .08, .19);
        }
        if (t == impactTick) {
            if (maidId != null) {
                Entity maid = sw.getEntity(maidId);
                if (maid != null) {
                    boolean trickedByBell = !hit && resolveTargetHole >= 0
                            && resolveTargetHole == engine.getDecoyHoleServerOnly();
                    boolean subTrig = engine.createView(side).lastSubstituteTriggered;
                    // On any KO blow, suppress ALL regular round lines so MATCH_END win/lose plays cleanly.
                    if (!isKo) {
                        MoleMaidEmotion emo = MoleMaidEmotion.forResolve(hit, variant, side == 1,
                                subTrig, trickedByBell, false, false);
                        MoleRouletteServer.maidBridge.onMaidEmotion(maid, emo);
                        String line = io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.reaction(hit, side, 1);
                        MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.mole_roulette." + line,
                                collectHumans(), SUBTITLE_RADIUS, false, true);
                    }
                }
            }
            if (!pull) {
                double[] point = hit ? MoleRouletteGeometry.hammer(resolveTargetHole, facingYaw, true,
                        variant == AnimationVariant.DOLL_SWAP, engine.isHeavyMalletActive(), IMPACT)
                        : MoleRouletteGeometry.counterContact(resolveRealHole, resolveTargetHole, facingYaw, variant, t);
                Vec3d impact = origin.add(point[0], point[1], point[2]);
                if (variant == AnimationVariant.DOLL_SWAP) {
                    spawnParticles(sw, new net.minecraft.particle.ItemStackParticleEffect(ParticleTypes.ITEM,
                            net.minecraft.item.Items.WHEAT.getDefaultStack()), impact.x, impact.y, impact.z, 22, .22, .25, .22);
                } else if (hit && engine.isHeavyMalletActive()) {
                    spawnParticles(sw, ParticleTypes.ELECTRIC_SPARK, impact.x, impact.y, impact.z, 24, .32, .26, .32);
                    spawnParticles(sw, ParticleTypes.CRIT, impact.x, impact.y, impact.z, 20, .30, .22, .30);
                    spawnRing(sw, ParticleTypes.CLOUD, impact.x, origin.y + MoleRouletteGeometry.DECK_Y + 0.14, impact.z, 0.78, 16);
                } else if (!hit && fox) {
                    // Shockwave burst ring for WINE_FOX_TAIL_WHIP impact.
                    spawnRing(sw, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(1.0F, 0.62F, 0.14F), 1.45F), impact.x, impact.y, impact.z, 1.15, 18);
                    spawnParticles(sw, ParticleTypes.CRIT, impact.x, impact.y, impact.z, 22, .36, .28, .36);
                    spawnParticles(sw, ParticleTypes.POOF, impact.x, impact.y, impact.z, 12, .28, .18, .28);
                } else {
                    spawnParticles(sw, helmetImpact ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.CRIT,
                            impact.x, impact.y, impact.z, 18, .24, .22, .24);
                }
            }
        }
        if (pull) {
            if (t >= FLING && flight != null) {
                double[] flung = flight.at(t);
                dest = origin.add(flung[0], flung[1], flung[2]);
                turn = flight.yaw();
                if (t == flight.impact) {
                    Vec3d contact = dest.add(0, flight.wall() ? .9 : .1, 0);
                    spawnParticles(sw, ParticleTypes.POOF, contact.x, contact.y, contact.z, 22, .45, .32, .45);
                    spawnParticles(sw, new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.BLOCK,
                            (flight.wall() ? Blocks.STONE : Blocks.DIRT).getDefaultState()),
                            contact.x, contact.y, contact.z, 36, .44, .34, .44);
                }
            } else {
                double[] foxPos = MoleRouletteGeometry.foxPullPos(resolveTargetHole, facingYaw, t);
                dest = origin.add(foxPos[0], foxPos[1], foxPos[2]);
                turn = t < SPIN ? facingYawTowardCenter(hole)
                        : MoleRouletteGeometry.spinYaw(resolveTargetHole, facingYaw, t);
                if ((Math.abs(t - TUG_ONE) <= 3 || Math.abs(t - TUG_TWO) <= 3) && t % 2 == 0) {
                    spawnParticles(sw, new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.BLOCK,
                            Blocks.DIRT.getDefaultState()), hole.x, hole.y + .2, hole.z, 9, .18, .14, .18);
                    spawnParticles(sw, ParticleTypes.SPLASH, hole.x, hole.y + .6, hole.z, 6, .15, .2, .15);
                }
                if (t == POP) {
                    spawnParticles(sw, ParticleTypes.POOF, hole.x, hole.y + .4, hole.z, 14, .22, .18, .22);
                }
                if (t >= SPIN) {
                    double baseY = dest.y + MoleRouletteGeometry.FOX_MODEL_HIPS_Y;
                    for (int j = 0; j < 3; j++) {
                        double trailAngle = Math.toRadians(MoleRouletteGeometry.spinYaw(resolveTargetHole, facingYaw, t - j * 0.9));
                        double tx = origin.x - MoleRouletteGeometry.FOX_SPIN_RADIUS * Math.sin(trailAngle);
                        double tz = origin.z + MoleRouletteGeometry.FOX_SPIN_RADIUS * Math.cos(trailAngle);
                        spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                                new org.joml.Vector3f(1F, .45F + .12F * j, .10F), 1.15F),
                                tx, baseY, tz, 2, .05, .05, .05);
                    }
                }
            }
        } else if (hit) {
            double[] peek = MoleRouletteGeometry.peek(resolveRealHole, facingYaw, h.getHeight(), false,
                    variant == AnimationVariant.DOLL_SWAP, t);
            dest = origin.add(peek[0], peek[1], peek[2]);
            if (t < 6) dest = hideOrigin.lerp(dest, ramp(t, 0, 6));
        } else {
            boolean bonk = variant == AnimationVariant.MAID_BONK;
            double u = progress(t, EMERGE, COUNTER);
            double[] path = MoleRouletteGeometry.counterPosition(resolveRealHole, resolveTargetHole, facingYaw, variant, t);
            dest = origin.add(path[0], path[1], path[2]);
            if (bonk) turn = facingYawTowardCenter(dest);
            if (fox) {
                turn += 180 * u;
                if (t >= EMERGE && t <= COUNTER) {
                    for (int j = 0; j < 4; j++) {
                        double angle = (u - j / 60.0) * Math.PI * 2;
                        spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                                new org.joml.Vector3f(1F, .42F + .1F * j, .08F), 1F),
                                dest.x + Math.sin(angle), dest.y + .55, dest.z + Math.cos(angle), 2, .03, .04, .03);
                    }
                }
            }
            double[] victim = flight.at(t);
            if (t >= LAUNCH) {
                attackerPos = origin.add(victim[0], victim[1], victim[2]);
                yaw = flight.yaw();
            }
            if (t == flight.impact) {
                Vec3d contact = attackerPos.add(0, flight.wall() ? .9 : .1, 0);
                spawnParticles(sw, ParticleTypes.POOF, contact.x, contact.y, contact.z, 22, .45, .32, .45);
                spawnParticles(sw, new net.minecraft.particle.BlockStateParticleEffect(ParticleTypes.BLOCK,
                        (flight.wall() ? Blocks.STONE : Blocks.DIRT).getDefaultState()),
                        contact.x, contact.y, contact.z, 36, .44, .34, .44);
            }
            if (!bonk && t >= COUNTER - 6 && t <= COUNTER) {
                spawnParticles(sw, ParticleTypes.CLOUD, dest.x, dest.y + .24, dest.z, 5, .34, .06, .34);
            }
            if (t < 6) dest = hideOrigin.lerp(dest, ramp(t, 0, 6));
        }
        safeTeleport(sw, a, attackerPos, yaw);
        safeTeleport(sw, h, dest, turn);
    }

    private Vec3d landing(ServerWorld sw, Entity actor, int side) {
        Vec3d target = sideStandPos(side);
        net.minecraft.util.math.Box body = actor.getBoundingBox().offset(target.subtract(actor.getPos()));
        if (target.y > sw.getBottomY() && sw.getWorldBorder().contains(body)
                && LoadedArea.space(sw, actor, body.stretch(0, 4, 0))
                && sw.getBlockCollisions(actor, body.offset(0, -.08, 0)).iterator().hasNext()) return target;
        double[] off = MoleRouletteGeometry.localToWorldCenterOffset(side == 0 ? -.95 : .95, -.26,
                MoleRouletteBlock.facingToYawDegrees(facing()));
        return centerPodiumPos().add(off[0], 0, off[1]);
    }

    private void setConcealed(Entity ent, boolean conceal) {
        if (ent == null) {
            return;
        }
        MoleRouletteServer.setHidden(ent.getUuid(), conceal);
        MoleRouletteServer.applySilent(ent, conceal);
    }

    private void safeTeleport(ServerWorld sw, Entity ent, Vec3d target, float yaw) {
        if (ent == null || target == null || !LoadedArea.seat(sw, ent, target)) {
            return;
        }
        if (target.y < sw.getBottomY() || target.y + ent.getHeight() > sw.getBottomY() + sw.getHeight()) return;
        if (engine.getPhase().isResolve() || engine.getPhase() == MolePhase.MATCH_END) {
            if (ent instanceof ServerPlayerEntity) yaw = ent.getYaw();
            ent.setVelocity(Vec3d.ZERO);
            ent.fallDistance = 0;
        }
        if (engine.getPhase().isResolve() && sw.getBlockCollisions(ent,
                ent.getBoundingBox().offset(target.subtract(ent.getPos())).contract(.001)).iterator().hasNext()) return;
        if (engine.getPhase().isResolve() && ent instanceof net.minecraft.entity.LivingEntity) {
            ((net.minecraft.entity.LivingEntity)ent).setBodyYaw(yaw);
        }
        ent.fallDistance = 0;
        if (ent.squaredDistanceTo(target) > 0.0001 || Math.abs(ent.getYaw() - yaw) > 1) {
            if (ent instanceof ServerPlayerEntity) {
                ((ServerPlayerEntity)ent).networkHandler.requestTeleport(target.x, target.y, target.z, yaw, ent.getPitch());
            } else {
                ent.refreshPositionAndAngles(target.x, target.y, target.z, yaw, ent.getPitch());
            }
            ent.setVelocity(Vec3d.ZERO);
            ent.velocityModified = true;
            ent.setHeadYaw(yaw);
        } else {
            ent.setYaw(yaw);
            ent.setHeadYaw(yaw);
        }
    }

    private void drainAndDispatchEvents(ServerWorld sw) {
        MoleRouletteEngine.EventRecord ev;
        while ((ev = engine.pollEvent()) != null) {
            switch (ev.kind) {
                case SUPPLY_GRANTED:
                    playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.45F, 1.35F);
                    break;
                case ITEM_MAGNIFY: {
                    if (ev.hole >= 0) {
                        Vec3d hp = holeWorldPos(ev.hole);
                        spawnParticles(sw, ParticleTypes.END_ROD, hp.x, hp.y + 0.40, hp.z, 8, 0.16, 0.18, 0.16);
                    }
                    sendEventPacket(sw, ev.kind, ev.side, ev.hole, ev.amount, ev.variant, false, false);
                    break;
                }
                case ITEM_BOARD: {
                    if (ev.hole >= 0) {
                        Vec3d hp = holeWorldPos(ev.hole);
                        spawnParticles(sw, ParticleTypes.CLOUD, hp.x, hp.y + 0.25, hp.z, 10, 0.24, 0.10, 0.24);
                        spawnRing(sw, new net.minecraft.particle.DustParticleEffect(
                                new org.joml.Vector3f(0.96F, 0.62F, 0.04F), 1.15F), hp.x, hp.y + 0.16, hp.z, 0.44, 12);
                        ServerPlayerEntity actor = findPlayer(sw, ev.side == 0 ? side0Uuid : side1Uuid);
                        if (actor != null) {
                            actor.sendMessage(Text.translatable("message.ballsports.mole_roulette.board_scheduled",
                                    ev.hole + 1).formatted(Formatting.GOLD), true);
                        }
                    }
                    sendEventPacket(sw, ev.kind, ev.side, ev.hole, ev.amount, ev.variant, false, false);
                    break;
                }
                case ITEM_MALLET:
                    sendEventPacket(sw, ev.kind, ev.side, -1, ev.amount, ev.variant, false, false);
                    break;
                case ITEM_DECOY_BELL:
                    // Delay public fake noise until ATTACK_PHASE begins so timing never leaks hider choices.
                    decoyRevealPending = true;
                    pendingDecoyRevealHole = ev.hole;
                    break;
                case ITEM_SUBSTITUTE: {
                    // Do NOT reveal substitute to opponent until triggered! Only private feedback to hider.
                    ServerPlayerEntity hider = findPlayer(sw, ev.side == 0 ? side0Uuid : side1Uuid);
                    if (hider != null) {
                        hider.sendMessage(Text.translatable("message.ballsports.mole_roulette.doll_ready").formatted(Formatting.LIGHT_PURPLE), true);
                        sendEventToPlayer(hider, ev.kind, ev.side, -1, ev.amount, ev.variant, false, false);
                    }
                    break;
                }
                case ITEM_HELMET:
                    sendEventPacket(sw, ev.kind, ev.side, -1, ev.amount, ev.variant, false, false);
                    break;
                case ITEM_CARROT:
                    sendEventPacket(sw, ev.kind, ev.side, -1, ev.amount, ev.variant, false, false);
                    break;
                case RESOLVE_HIT: {
                    helmetImpact = ev.helmetTriggered;
                    sendEventPacket(sw, ev.kind, ev.side, ev.hole, ev.amount, ev.variant,
                            ev.substituteTriggered, ev.helmetTriggered);
                    break;
                }
                case RESOLVE_MISS: {
                    helmetImpact = ev.helmetTriggered;
                    sendEventPacket(sw, ev.kind, ev.side, ev.hole, ev.amount, ev.variant, false, ev.helmetTriggered);
                    break;
                }
                case ROLE_SWAPPED:
                    break;
                default:
                    break;
            }
        }
    }

    private void notifyActionError(ServerPlayerEntity player, MoleRouletteEngine.ActionResult res) {
        String key;
        switch (res) {
            case HOLE_BLOCKED: key = "message.ballsports.mole_roulette.err.blocked"; break;
            case BOARD_STACK_LIMIT: key = "message.ballsports.mole_roulette.err.board_limit"; break;
            case NO_EXCLUDABLE_HOLE: key = "message.ballsports.mole_roulette.err.no_excludable"; break;
            case FULL_HP: key = "message.ballsports.mole_roulette.err.full_hp"; break;
            case ALREADY_ACTIVE: key = "message.ballsports.mole_roulette.err.already_active"; break;
            case INVALID_HOLE:
            case NO_HOLE_SELECTED: key = "message.ballsports.mole_roulette.err.pick_hole"; break;
            default: key = "message.ballsports.mole_roulette.err.cannot_use"; break;
        }
        player.sendMessage(Text.translatable(key).formatted(Formatting.YELLOW), true);
    }

    public void broadcastSync() {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        Vec3d center = Vec3d.ofCenter(pos);
        for (ServerPlayerEntity player : sw.getPlayers()) {
            if (player.isDisconnected() || player.squaredDistanceTo(center) > SYNC_RADIUS_SQ) {
                continue;
            }
            sendSyncToPlayer(player);
        }
    }

    public void sendSyncToPlayer(ServerPlayerEntity player) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        int viewerSide = sideOf(player.getUuid());
        final MoleViewSnapshot snap = engine.createView(viewerSide);
        final Entity e0 = findEntity(sw, side0Uuid);
        final Entity e1 = findEntity(sw, side1Uuid);
        final int entId0 = e0 != null ? e0.getId() : -1;
        final int entId1 = e1 != null ? e1.getId() : -1;
        final int hiderEntId = engine.isHiderConcealed()
                ? (engine.getHiderSide() == 0 ? entId0 : entId1) : -1;
        final String name0Out = side0Name == null ? "" : side0Name;
        final String name1Out = side1Name == null ? "" : side1Name;

        BallSportsServices.PLATFORM.sendToPlayer(player, MoleRouletteNet.S2C_SYNC, buf -> {
            buf.writeBlockPos(pos);
            buf.writeBoolean(false); // Reserved wire field
            buf.writeByte(snap.mode.getId());
            buf.writeByte(snap.phase.getId());
            buf.writeByte(snap.viewerSide);
            buf.writeByte(snap.viewerRole.getId());
            buf.writeByte(snap.attackerSide);
            buf.writeVarInt(snap.roundNumber);
            buf.writeVarInt(snap.remainingTicks);
            buf.writeByte(snap.hp[0]);
            buf.writeByte(snap.hp[1]);
            for (int s = 0; s < 2; s++) {
                buf.writeByte(snap.items[s].length);
                for (int i = 0; i < snap.items[s].length; i++) {
                    buf.writeByte(snap.items[s][i].getId());
                }
            }
            buf.writeBoolean(snap.helmetActive[0]);
            buf.writeBoolean(snap.helmetActive[1]);
            buf.writeBoolean(snap.heavyMalletActive);
            buf.writeBoolean(snap.substituteVisibleToViewer);
            buf.writeBoolean(snap.substituteActivePublic);
            buf.writeByte(snap.blockedHole);
            buf.writeByte(snap.pendingBlockedHole);
            buf.writeByte(snap.excludedMask);
            buf.writeByte(snap.suspiciousMask);
            // Strictly privacy-filtered values computed by MoleRouletteEngine.createView(viewerSide).
            buf.writeByte(snap.hiddenHole);
            buf.writeByte(snap.pendingHideHole);
            buf.writeByte(snap.attackHole);
            buf.writeByte(snap.decoyRevealedHole);
            buf.writeByte(snap.lastDamage);
            buf.writeByte(snap.lastDamagedSide);
            buf.writeBoolean(snap.lastSubstituteTriggered);
            buf.writeBoolean(snap.lastHelmetTriggered);
            buf.writeByte(snap.winnerSide);
            buf.writeByte(snap.animationVariant.getId());
            buf.writeBoolean(snap.hiderEntityHidden);
            buf.writeInt(entId0);
            buf.writeInt(entId1);
            buf.writeInt(hiderEntId);
            buf.writeString(name0Out, 64);
            buf.writeString(name1Out, 64);
            buf.writeFloat(snap.phase.isResolve() ? windupYaw : 0);
            buf.writeByte(snap.aiDifficulty.getId());
            boolean hasFlight = snap.phase.isResolve() && flight != null;
            buf.writeBoolean(hasFlight);
            if (hasFlight) {
                buf.writeDouble(flight.x);
                buf.writeDouble(flight.y);
                buf.writeDouble(flight.z);
                buf.writeByte(flight.nx);
                buf.writeByte(flight.nz);
                buf.writeDouble(flight.slide);
                buf.writeByte(flight.duration);
                buf.writeDouble(flight.arc);
                buf.writeByte(flight.launchTick);
                buf.writeByte(flight.landTick);
                buf.writeDouble(flight.startX);
                buf.writeDouble(flight.startY);
                buf.writeDouble(flight.startZ);
            }
        });
    }

    private void sendEventPacket(ServerWorld sw, MoleRouletteEngine.EventKind kind, int side, int hole,
                                 int amount, AnimationVariant variant, boolean subTrig, boolean helmTrig) {
        Vec3d center = Vec3d.ofCenter(pos);
        for (ServerPlayerEntity player : sw.getPlayers()) {
            if (player.isDisconnected() || player.squaredDistanceTo(center) > SYNC_RADIUS_SQ) {
                continue;
            }
            sendEventToPlayer(player, kind, side, hole, amount, variant, subTrig, helmTrig);
        }
    }

    private void sendEventToPlayer(ServerPlayerEntity player, MoleRouletteEngine.EventKind kind, int side, int hole,
                                   int amount, AnimationVariant variant, boolean subTrig, boolean helmTrig) {
        BallSportsServices.PLATFORM.sendToPlayer(player, MoleRouletteNet.S2C_EVENT, buf -> {
            buf.writeBlockPos(pos);
            buf.writeByte(kind.ordinal());
            buf.writeByte(side);
            buf.writeByte(hole);
            buf.writeByte(amount);
            buf.writeByte(variant.getId());
            buf.writeBoolean(subTrig);
            buf.writeBoolean(helmTrig);
        });
    }

    public void applyClientSync(MoleViewSnapshot snap, String name0, String name1,
                                int entId0, int entId1, int hiderEntId) {
        this.clientView = snap;
        this.clientSide0Name = name0 == null ? "" : name0;
        this.clientSide1Name = name1 == null ? "" : name1;
        this.clientSide0EntityId = entId0;
        this.clientSide1EntityId = entId1;
        this.clientHiderConcealed = snap != null && snap.hiderEntityHidden;
        this.clientHiderEntityId = hiderEntId;
    }

    private Vec3d centerPodiumPos() {
        return new Vec3d(pos.getX() + 0.5, pos.getY() + MoleRouletteGeometry.PODIUM_Y + 0.01, pos.getZ() + 0.5);
    }

    private Vec3d centerAnchorPos() {
        return Vec3d.ofBottomCenter(pos).add(0, MoleRouletteGeometry.FLOOR_Y, 0);
    }

    private Vec3d holeWorldPos(int holeIndex) {
        double[] off = MoleRouletteGeometry.holeOffset(holeIndex, MoleRouletteBlock.facingToYawDegrees(facing()));
        return new Vec3d(pos.getX() + 0.5 + off[0], pos.getY() + MoleRouletteGeometry.DECK_Y, pos.getZ() + 0.5 + off[1]);
    }

    private Vec3d holePopPos(int holeIndex) {
        Vec3d base = holeWorldPos(holeIndex);
        return new Vec3d(base.x, pos.getY() + MoleRouletteGeometry.DECK_Y + 0.05, base.z);
    }

    private Vec3d sideStandPos(int side) {
        double lx = side == 0 ? -1.0 : 1.0;
        double lz = 2.4;
        double[] off = MoleRouletteGeometry.localToWorldCenterOffset(lx, lz, MoleRouletteBlock.facingToYawDegrees(facing()));
        return new Vec3d(pos.getX() + 0.5 + off[0], pos.getY(), pos.getZ() + 0.5 + off[1]);
    }

    private float facingYawTowardCenter(Vec3d from) {
        double dx = (pos.getX() + 0.5) - from.x;
        double dz = (pos.getZ() + 0.5) - from.z;
        return (float) (Math.atan2(-dx, dz) * (180.0 / Math.PI));
    }

    private Entity findEntity(ServerWorld sw, UUID uuid) {
        if (uuid == null) {
            return null;
        }
        ServerPlayerEntity player = sw.getServer().getPlayerManager().getPlayer(uuid);
        if (player != null) {
            return player;
        }
        return sw.getEntity(uuid);
    }

    private ServerPlayerEntity findPlayer(ServerWorld sw, UUID uuid) {
        return uuid == null ? null : sw.getServer().getPlayerManager().getPlayer(uuid);
    }

    private List<UUID> collectHumans() {
        List<UUID> humans = new ArrayList<UUID>(2);
        if (side0Uuid != null && !side0Uuid.equals(maidId)) humans.add(side0Uuid);
        if (side1Uuid != null && !side1Uuid.equals(maidId)) humans.add(side1Uuid);
        return humans;
    }

    private void notifyHumans(ServerWorld sw, String key, Formatting color, Object... args) {
        for (UUID id : collectHumans()) {
            ServerPlayerEntity p = findPlayer(sw, id);
            if (p != null && !p.isDisconnected()) {
                p.sendMessage(Text.translatable(key, args).formatted(color), false);
            }
        }
    }

    private void playSoftSound(SoundEvent sound, float volume, float pitch) {
        if (world != null && !world.isClient && sound != null) {
            world.playSound(null, pos, sound, SoundCategory.BLOCKS, Math.min(0.65F, volume), pitch);
        }
    }

    private void playSoundAt(ServerWorld sw, Vec3d where, SoundEvent sound, float volume, float pitch) {
        if (sound != null) {
            sw.playSound(null, where.x, where.y, where.z, sound, SoundCategory.BLOCKS, Math.min(0.65F, volume), pitch);
        }
    }

    private void spawnParticles(ServerWorld sw, net.minecraft.particle.ParticleEffect effect,
                                double x, double y, double z, int count,
                                double ox, double oy, double oz) {
        sw.spawnParticles(effect, x, y, z, count, ox, oy, oz, 0.02);
    }

    private void spawnRing(ServerWorld sw, net.minecraft.particle.ParticleEffect effect,
                           double cx, double cy, double cz, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double a = (Math.PI * 2.0 * i) / points;
            sw.spawnParticles(effect, cx + Math.cos(a) * radius, cy, cz + Math.sin(a) * radius,
                    1, 0.02, 0.02, 0.02, 0.02);
        }
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(nbt, registryLookup);
        nbt.putInt("SelectedMode", selectedMode.getId());
        nbt.putInt("AiDifficulty", aiDifficulty.getId());
        nbt.putInt("LastWinner", lastWinnerSide);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(nbt, registryLookup);
        selectedMode = MoleGameMode.byId(nbt.getInt("SelectedMode"));
        aiDifficulty = nbt.contains("AiDifficulty") ? MoleAiDifficulty.byId(nbt.getInt("AiDifficulty")) : MoleAiDifficulty.NORMAL;
        engine.setMode(selectedMode);
        engine.setAiDifficulty(aiDifficulty);
        lastWinnerSide = nbt.contains("LastWinner") ? nbt.getInt("LastWinner") : -1;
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
        if (world instanceof ServerWorld && engine.isRunning()) abortMatch(null);
        MoleRouletteServer.unregisterLoaded(this);
        super.markRemoved();
    }
}
