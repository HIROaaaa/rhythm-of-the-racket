package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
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
 *   <li>During HIDE_PHASE and ATTACK_PHASE, the hider entity is kept below the machine
 *       (never positioned near its chosen hole), silenced via crash-safe tag, and flagged hidden
 *       so clients suppress model, shadow, held items, hitbox, and nametag.</li>
 * </ul>
 */
public class MoleRouletteBlockEntity extends BlockEntity {
    public static final double SYNC_RADIUS_SQ = 36.0 * 36.0;
    public static final int SYNC_INTERVAL_TICKS = 4;
    public static final double SUBTITLE_RADIUS = 16.0;

    private final MoleRouletteEngine engine = new MoleRouletteEngine(new Random());

    private MoleGameMode selectedMode = MoleGameMode.PVM;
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
        selectedMode = selectedMode.next();
        engine.setMode(selectedMode);
        markDirty();
        broadcastSync();
        player.sendMessage(Text.translatable("message.ballsports.mole_roulette.mode_switched",
                Text.translatable(selectedMode.getTranslationKey())).formatted(Formatting.AQUA), true);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.40F, 1.35F);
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
        if (selectedMode == MoleGameMode.PVM) {
            Entity maid = MoleRouletteServer.maidBridge.findAvailableMaid(sw, pos, player);
            if (maid == null) {
                player.sendMessage(Text.translatable("message.ballsports.mole_roulette.no_maid").formatted(Formatting.YELLOW), true);
                return;
            }
            startWithMaid(player, maid);
            return;
        }

        // PvP join queue
        if (side0Uuid == null) {
            side0Uuid = player.getUuid();
            side0Name = player.getName().getString();
            MoleRouletteServer.track(this);
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.waiting_p2").formatted(Formatting.AQUA), true);
            playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 0.45F, 1.2F);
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
        if (!(world instanceof ServerWorld) || engine.isRunning() || player == null || maid == null) {
            return false;
        }
        ServerWorld sw = (ServerWorld) world;
        if (!MoleRouletteServer.maidBridge.isMaidValidForGame(maid)) {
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
        engine.startMatch(MoleGameMode.PVM);
        onMatchStarted(sw);
        String persKey = MoleRouletteServer.maidBridge.getPersonalityKey(maid);
        player.sendMessage(Text.translatable("message.ballsports.mole_roulette.pvm_started",
                side1Name, Text.translatable(persKey)).formatted(Formatting.LIGHT_PURPLE), false);
        MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, "voice.ballsports.mole_roulette.start",
                collectHumans(), SUBTITLE_RADIUS, false, true);
        return true;
    }

    private void onMatchStarted(ServerWorld sw) {
        decoyRevealPending = false;
        pendingDecoyRevealHole = -1;
        MoleRouletteServer.track(this);
        engine.setWineFoxSide(maidId != null && MoleRouletteServer.maidBridge
                .resolveAnimationVariant(sw.getEntity(maidId), true, false).isWineFoxSpecial() ? 1 : -1);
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
                playSoundAt(sw, hp, SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.55F, 1.55F);
                spawnParticles(sw, ParticleTypes.NOTE, hp.x, hp.y + 0.55, hp.z, 8, 0.22, 0.18, 0.22);
                spawnParticles(sw, ParticleTypes.CLOUD, hp.x, hp.y + 0.30, hp.z, 6, 0.18, 0.12, 0.18);
                sendEventPacket(sw, MoleRouletteEngine.EventKind.ITEM_DECOY_BELL, -1, hole, 0,
                        AnimationVariant.STANDARD, false, false);
            }
        }
        positionEntitiesForPhase(sw);
        if (next == MolePhase.RESOLVE_HIT || next == MolePhase.RESOLVE_MISS) {
            if (maidId != null) {
                Entity maid = sw.getEntity(maidId);
                if (maid != null) {
                    boolean maidHit = (next == MolePhase.RESOLVE_HIT && engine.getHiderSide() == 1);
                    String voiceKey = next == MolePhase.RESOLVE_HIT
                            ? (maidHit ? "voice.ballsports.mole_roulette.hit_taken" : "voice.ballsports.mole_roulette.hit_landed")
                            : (engine.getAttackerSide() == 1 ? "voice.ballsports.mole_roulette.counter" : "voice.ballsports.mole_roulette.miss");
                    MaidVoiceSubtitleRouter.dispatchSubtitleAndChat(sw, maid, voiceKey,
                            collectHumans(), SUBTITLE_RADIUS, false, true);
                }
            }
        } else if (next == MolePhase.MATCH_END) {
            int winner = engine.getWinnerSide();
            lastWinnerSide = winner;
            String winName = winner == 0 ? side0Name : side1Name;
            notifyHumans(sw, "message.ballsports.mole_roulette.match_end", Formatting.GOLD, winName);
            playSoftSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.60F, 1.25F);
            spawnParticles(sw, ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.35, pos.getZ() + 0.5,
                    18, 0.85, 0.35, 0.85);
            if (maidId != null) {
                Entity maid = sw.getEntity(maidId);
                if (maid != null) {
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
        MoleRouletteServer.MaidDecision decision = MoleRouletteServer.maidBridge.planNextMove(maid, view, sw.getTime());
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
                AnimationVariant variant = decision.variant != null
                        ? decision.variant
                        : MoleRouletteServer.maidBridge.resolveAnimationVariant(maid, true, false);
                MoleRouletteEngine.ActionResult res = engine.attackHole(maidSide, decision.targetHole, variant);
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

    public void handleUseItem(ServerPlayerEntity player, int slot, int targetHole) {
        if (!(world instanceof ServerWorld)) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        int side = sideOf(player.getUuid());
        if (side < 0) {
            return;
        }
        MoleRouletteEngine.ActionResult res = engine.useItem(side, slot, targetHole);
        if (res == MoleRouletteEngine.ActionResult.OK) {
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
            releaseAllParticipants(sw, true);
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
            MoleRouletteServer.applySilent(ent, false);
            if (returnPos != null && LoadedArea.seat(sw, ent, returnPos)) {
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

    private void positionEntitiesForPhase(ServerWorld sw) {
        MolePhase p = engine.getPhase();
        int atk = engine.getAttackerSide();
        int hide = engine.getHiderSide();
        Entity atkEnt = findEntity(sw, atk == 0 ? side0Uuid : side1Uuid);
        Entity hideEnt = findEntity(sw, hide == 0 ? side0Uuid : side1Uuid);

        if (p == MolePhase.SUPPLY) {
            setConcealed(atkEnt, false);
            setConcealed(hideEnt, false);
            safeTeleport(sw, findEntity(sw, side0Uuid), sideStandPos(0), facingYawTowardCenter(sideStandPos(0)));
            safeTeleport(sw, findEntity(sw, side1Uuid), sideStandPos(1), facingYawTowardCenter(sideStandPos(1)));
        } else if (p == MolePhase.HIDE_PHASE || p == MolePhase.ATTACK_PHASE) {
            setConcealed(atkEnt, false);
            setConcealed(hideEnt, true);
            safeTeleport(sw, atkEnt, centerPodiumPos(), atkEnt != null ? atkEnt.getYaw() : facing().asRotation());
            // A shared underground anchor keeps tracking packets independent of the secret hole.
            safeTeleport(sw, hideEnt, centerAnchorPos(), facing().asRotation());
        } else if (p == MolePhase.RESOLVE_HIT || p == MolePhase.RESOLVE_MISS) {
            setConcealed(atkEnt, false);
            setConcealed(hideEnt, false);
            animateResolve(sw);
        } else if (p == MolePhase.MATCH_END) {
            setConcealed(atkEnt, false);
            setConcealed(hideEnt, false);
            safeTeleport(sw, findEntity(sw, side0Uuid), sideStandPos(0), facingYawTowardCenter(sideStandPos(0)));
            safeTeleport(sw, findEntity(sw, side1Uuid), sideStandPos(1), facingYawTowardCenter(sideStandPos(1)));
        }
    }

    private void anchorPlayers(ServerWorld sw) {
        int hide = engine.getHiderSide();
        Entity hider = findEntity(sw, hide == 0 ? side0Uuid : side1Uuid);
        Entity attacker = findEntity(sw, hide == 0 ? side1Uuid : side0Uuid);
        if (hider != null) safeTeleport(sw, hider, centerAnchorPos(), hider.getYaw());
        if (attacker != null && attacker.squaredDistanceTo(centerPodiumPos()) > 0.035) {
            safeTeleport(sw, attacker, centerPodiumPos(), attacker.getYaw());
        }
    }

    private static double ramp(int tick, int start, int duration) {
        return Math.max(0, Math.min(1, (tick - start) / (double)duration));
    }

    private void animateResolve(ServerWorld sw) {
        int t = MoleRouletteEngine.RESOLVE_TICKS - engine.getRemainingTicks();
        int side = engine.resolvingAttacker();
        Entity a = findEntity(sw, side == 0 ? side0Uuid : side1Uuid);
        Entity h = findEntity(sw, side == 0 ? side1Uuid : side0Uuid);
        if (a == null || h == null) return;
        Vec3d center = centerPodiumPos();
        Vec3d hole = holePopPos(engine.getHiddenHoleServerOnly());
        Vec3d strike = holePopPos(engine.strikeHole());
        Vec3d dest = hole;
        Vec3d attackerPos = center;
        float yaw = MoleRouletteGeometry.yawToFaceHole(engine.strikeHole(), MoleRouletteBlock.facingToYawDegrees(facing()));
        float turn = facingYawTowardCenter(hole);
        AnimationVariant variant = engine.getResolveVariant();
        boolean fox = variant.isWineFoxSpecial();
        boolean hit = engine.getPhase() == MolePhase.RESOLVE_HIT;
        if (t == 10 && !hit) playSoundAt(sw, strike, SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), .5F, .72F);
        if (t == (hit ? 10 : 19)) {
            Vec3d impact = (hit ? hole : center).add(0, 1.1, 0);
            if (variant == AnimationVariant.DOLL_SWAP) {
                playSoundAt(sw, impact, SoundEvents.ENTITY_ITEM_BREAK, .55F, 1.15F);
                spawnParticles(sw, new net.minecraft.particle.ItemStackParticleEffect(ParticleTypes.ITEM,
                        net.minecraft.item.Items.WHEAT.getDefaultStack()), impact.x, impact.y, impact.z, 20, .2, .25, .2);
            } else {
                playSoundAt(sw, impact, helmetImpact ? SoundEvents.BLOCK_ANVIL_LAND : SoundEvents.BLOCK_WOOD_HIT,
                        helmetImpact ? .28F : .55F, helmetImpact ? 1.75F : .9F);
                spawnParticles(sw, helmetImpact ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.CRIT,
                        impact.x, impact.y, impact.z, 16, .2, .2, .2);
            }
        }
        if (hit) {
            boolean doll = variant == AnimationVariant.DOLL_SWAP;
            double rise = ramp(t, doll ? 13 : (fox ? 8 : 0), 8);
            if (!doll && !fox) rise *= .64 + .36 * ramp(t, 13, 4);
            double bounce = ramp(t, 13, 16);
            dest = hole.add(0, -1.85 * (1 - rise) + (fox ? 7 : 3) * bounce * (1 - bounce), 0);
            if (fox) {
                attackerPos = center.lerp(hole, 0.32 * (1 - ramp(t, 9, 6)));
                if (t == 13) playSoundAt(sw, hole, SoundEvents.ENTITY_ITEM_PICKUP, 0.55F, 1.55F);
            }
            if (!doll && t >= 14 && t < 31 && t % 2 == 0) {
                spawnParticles(sw, ParticleTypes.CRIT, dest.x + 0.32 * Math.cos(t), dest.y + h.getHeight() + 0.1,
                        dest.z + 0.32 * Math.sin(t), 2, 0.03, 0.02, 0.03);
            }
        } else {
            boolean bonk = variant == AnimationVariant.MAID_BONK;
            double u = ramp(t, 8, 16);
            double fly = ramp(t, 19, 17);
            Vec3d behind = center.add(center.subtract(strike).multiply(0.72));
            Vec3d target = bonk ? behind.lerp(center, ramp(t, 22, 11)) : center;
            dest = hole.lerp(target, u).add(0, (bonk ? 0.8 : 5.6) * u * (1 - u) - 1.8 * (1 - ramp(t, 5, 5)), 0);
            if (bonk) {
                turn = facingYawTowardCenter(behind);
                dest = dest.add(.42 * Math.sin(Math.PI*u), 0, 0);
            }
            if (fox) {
                turn += 360 * u;
                if (t >= 12 && t <= 23) {
                    double angle = u * Math.PI * 2;
                    spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(1F, .76F, .12F), .9F), dest.x + Math.sin(angle), dest.y + 0.5,
                            dest.z + Math.cos(angle), 3, 0.06, 0.04, 0.06);
                }
            }
            attackerPos = center.lerp(sideStandPos(side), fly).add(0, 5.2 * fly * (1 - fly), 0);
        }
        safeTeleport(sw, a, attackerPos, yaw);
        safeTeleport(sw, h, dest, turn);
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
                        playSoundAt(sw, hp, SoundEvents.ITEM_SPYGLASS_USE, 0.50F, 1.20F);
                        spawnParticles(sw, ParticleTypes.END_ROD, hp.x, hp.y + 0.40, hp.z, 8, 0.16, 0.18, 0.16);
                    }
                    sendEventPacket(sw, ev.kind, ev.side, ev.hole, ev.amount, ev.variant, false, false);
                    break;
                }
                case ITEM_BOARD: {
                    if (ev.hole >= 0) {
                        Vec3d hp = holeWorldPos(ev.hole);
                        playSoundAt(sw, hp, SoundEvents.BLOCK_WOOD_PLACE, 0.50F, 0.85F);
                        spawnParticles(sw, ParticleTypes.CLOUD, hp.x, hp.y + 0.25, hp.z, 5, 0.18, 0.08, 0.18);
                    }
                    sendEventPacket(sw, ev.kind, ev.side, ev.hole, ev.amount, ev.variant, false, false);
                    break;
                }
                case ITEM_MALLET:
                    playSoftSound(SoundEvents.BLOCK_ANVIL_PLACE, 0.30F, 1.25F);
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
                    }
                    break;
                }
                case ITEM_HELMET:
                    playSoftSound(SoundEvents.ITEM_ARMOR_EQUIP_IRON.value(), 0.45F, 1.15F);
                    sendEventPacket(sw, ev.kind, ev.side, -1, ev.amount, ev.variant, false, false);
                    break;
                case ITEM_CARROT:
                    playSoftSound(SoundEvents.ENTITY_GENERIC_EAT, 0.45F, 1.15F);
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
                    playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 0.45F, 1.45F);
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
            case HOLE_IS_DECOY: key = "message.ballsports.mole_roulette.err.decoy_conflict"; break;
            case BOARD_STACK_LIMIT: key = "message.ballsports.mole_roulette.err.board_limit"; break;
            case NO_EXCLUDABLE_HOLE: key = "message.ballsports.mole_roulette.err.no_excludable"; break;
            case FULL_HP: key = "message.ballsports.mole_roulette.err.full_hp"; break;
            case ALREADY_ACTIVE: key = "message.ballsports.mole_roulette.err.already_active"; break;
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
        });
    }

    private void sendEventPacket(ServerWorld sw, MoleRouletteEngine.EventKind kind, int side, int hole,
                                 int amount, AnimationVariant variant, boolean subTrig, boolean helmTrig) {
        Vec3d center = Vec3d.ofCenter(pos);
        for (ServerPlayerEntity player : sw.getPlayers()) {
            if (player.isDisconnected() || player.squaredDistanceTo(center) > SYNC_RADIUS_SQ) {
                continue;
            }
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
        return centerPodiumPos().add(0, -2.65, 0);
    }

    private Vec3d holeWorldPos(int holeIndex) {
        double[] off = MoleRouletteGeometry.localToWorldCenterOffset(
                MoleRouletteGeometry.holeLocalX(holeIndex),
                MoleRouletteGeometry.holeLocalZ(holeIndex),
                MoleRouletteBlock.facingToYawDegrees(facing()));
        return new Vec3d(pos.getX() + 0.5 + off[0], pos.getY() + MoleRouletteGeometry.DECK_Y, pos.getZ() + 0.5 + off[1]);
    }

    private Vec3d holePopPos(int holeIndex) {
        Vec3d base = holeWorldPos(holeIndex);
        return new Vec3d(base.x, pos.getY() + MoleRouletteGeometry.DECK_Y + 0.05, base.z);
    }

    private Vec3d sideStandPos(int side) {
        double lx = side == 0 ? -1.0 : 1.0;
        double lz = 1.95;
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

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(nbt, registryLookup);
        nbt.putInt("SelectedMode", selectedMode.getId());
        nbt.putInt("LastWinner", lastWinnerSide);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(nbt, registryLookup);
        selectedMode = MoleGameMode.byId(nbt.getInt("SelectedMode"));
        engine.setMode(selectedMode);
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
