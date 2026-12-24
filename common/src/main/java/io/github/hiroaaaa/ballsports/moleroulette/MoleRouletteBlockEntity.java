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
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleVoice;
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
    public static final double SPECTATOR_MAX_DIST_SQ = 28.0 * 28.0;
    public static final double SUBTITLE_RADIUS = 16.0;

    private final MoleRouletteEngine engine = new MoleRouletteEngine(new Random());
    private final Random voiceRng = new Random();
    private final boolean[] lowHpVoiced = new boolean[2];
    private final long[] lastVoiceTick = new long[]{-1L, -1L};
    private final int[] lastVoicePriority = new int[]{0, 0};
    private final long[] voiceBusyUntilTick = new long[]{0L, 0L};
    private final java.util.Set<UUID> spectators = new java.util.LinkedHashSet<UUID>();

    private MoleGameMode selectedMode = MoleGameMode.PVM;
    private MoleAiDifficulty aiDifficulty = MoleAiDifficulty.NORMAL;
    private MoleAiDifficulty diff0 = MoleAiDifficulty.NORMAL;
    private MoleAiDifficulty diff1 = MoleAiDifficulty.NORMAL;
    private int maxHp = MoleRouletteEngine.DEFAULT_MAX_HP;
    private int supplyItemCount = MoleRouletteEngine.DEFAULT_SUPPLY_COUNT;
    private UUID side0Uuid;
    private UUID side1Uuid;
    private boolean side0IsMaid;
    private boolean side1IsMaid;
    private UUID starterUuid;
    private UUID draftMaid0Uuid;
    private UUID draftMaid1Uuid;
    private String side0Name = "";
    private String side1Name = "";
    private Vec3d side0ReturnPos;
    private Vec3d side1ReturnPos;
    private float side0ReturnYaw;
    private float side1ReturnYaw;
    private long lastSyncedTick = -1;
    private long particleTick = -1;
    private int particleBudget;
    private int lastWinnerSide = -1;
    private boolean decoyRevealPending = false;
    private int pendingDecoyRevealHole = -1;

    // Client mirror snapshot (safe role-scoped view from S2C_SYNC)
    private MoleViewSnapshot clientView;
    private MoleAiDifficulty clientDiff0 = MoleAiDifficulty.NORMAL;
    private MoleAiDifficulty clientDiff1 = MoleAiDifficulty.NORMAL;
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

    public MoleAiDifficulty getSideDifficulty(int side) {
        if (world != null && world.isClient) {
            return side == 0 ? clientDiff0 : clientDiff1;
        }
        return side == 0 ? diff0 : diff1;
    }

    public UUID getMaidId() {
        if (side1IsMaid && side1Uuid != null) return side1Uuid;
        if (side0IsMaid && side0Uuid != null) return side0Uuid;
        return null;
    }

    public boolean isSideMaid(int side) {
        return side == 0 ? (side0IsMaid && side0Uuid != null) : (side == 1 && side1IsMaid && side1Uuid != null);
    }

    public boolean hasAnyMaid() {
        return isSideMaid(0) || isSideMaid(1);
    }

    public boolean isMaidBound(UUID maidId) {
        if (maidId == null) {
            return false;
        }
        return (side0IsMaid && maidId.equals(side0Uuid)) || (side1IsMaid && maidId.equals(side1Uuid));
    }

    public boolean isParticipant(UUID id) {
        return id != null && (id.equals(side0Uuid) || id.equals(side1Uuid));
    }

    public boolean isSpectator(UUID id) {
        return id != null && spectators.contains(id);
    }

    public int getMaxHp() {
        return world != null && world.isClient && clientView != null ? clientView.maxHp : maxHp;
    }

    public int getSupplyItemCount() {
        return world != null && world.isClient && clientView != null ? clientView.supplyItemCount : supplyItemCount;
    }

    public void setMaxHpFromSettings(ServerPlayerEntity player, int value) {
        if (!(world instanceof ServerWorld) || player == null) return;
        if (engine.isRunning()) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.busy").formatted(Formatting.YELLOW), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        maxHp = MoleRouletteEngine.clampMaxHp(value);
        engine.setMaxHp(maxHp);
        markDirty();
        broadcastSync();
        sendSettingsToPlayer(player, false);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.32F, 1.38F);
    }

    public void setSupplyCountFromSettings(ServerPlayerEntity player, int value) {
        if (!(world instanceof ServerWorld) || player == null) return;
        if (engine.isRunning()) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.busy").formatted(Formatting.YELLOW), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        supplyItemCount = MoleRouletteEngine.clampSupplyItemCount(value);
        engine.setSupplyItemCount(supplyItemCount);
        markDirty();
        broadcastSync();
        sendSettingsToPlayer(player, false);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.32F, 1.48F);
    }

    public void toggleOrJoinSpectator(ServerPlayerEntity player) {
        if (!(world instanceof ServerWorld) || player == null || !engine.isRunning() || isParticipant(player.getUuid())) {
            return;
        }
        UUID id = player.getUuid();
        if (spectators.contains(id)) {
            removeSpectator(id, true);
            return;
        }
        spectators.add(id);
        player.sendMessage(Text.translatable("message.ballsports.mole_roulette.spectate_join").formatted(Formatting.AQUA), true);
        sendSyncToPlayer(player);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.30F, 1.50F);
    }

    public void removeSpectator(UUID id, boolean notify) {
        if (id == null || !spectators.remove(id)) {
            return;
        }
        if (world instanceof ServerWorld) {
            ServerPlayerEntity sp = findPlayer((ServerWorld) world, id);
            if (sp != null && !sp.isDisconnected()) {
                if (notify) {
                    sp.sendMessage(Text.translatable("message.ballsports.mole_roulette.spectate_leave").formatted(Formatting.GRAY), true);
                }
                sendSyncToPlayer(sp);
            }
        }
    }

    public void handleAttackerAimHole(ServerPlayerEntity player, int hole) {
        if (!(world instanceof ServerWorld) || player == null || !engine.isRunning()) {
            return;
        }
        if (!isAttacker(player.getUuid()) || engine.getPhase() != MolePhase.ATTACK_PHASE) {
            return;
        }
        int clamped = (hole >= 0 && hole < MoleRouletteGeometry.HOLE_COUNT) ? hole : -1;
        if (engine.getAttackerAimHole() == clamped) {
            return;
        }
        engine.setAttackerAimHole(clamped);
        syncSpectatorsOnly((ServerWorld) world);
    }

    private void syncSpectatorsOnly(ServerWorld sw) {
        if (spectators.isEmpty()) return;
        for (UUID id : new ArrayList<UUID>(spectators)) {
            ServerPlayerEntity sp = findPlayer(sw, id);
            if (sp != null && !sp.isDisconnected() && sp.getWorld() == sw) {
                sendSyncToPlayer(sp);
            }
        }
    }

    private void pruneSpectators(ServerWorld sw) {
        if (spectators.isEmpty()) return;
        Vec3d center = Vec3d.ofCenter(pos);
        for (UUID id : new ArrayList<UUID>(spectators)) {
            ServerPlayerEntity sp = findPlayer(sw, id);
            if (sp == null || sp.isDisconnected() || !sp.isAlive() || sp.getWorld() != sw
                    || isParticipant(id) || sp.squaredDistanceTo(center) > SPECTATOR_MAX_DIST_SQ) {
                removeSpectator(id, sp != null && !sp.isDisconnected());
            }
        }
    }

    private void clearAllSpectators(ServerWorld sw) {
        if (spectators.isEmpty()) return;
        List<UUID> copy = new ArrayList<UUID>(spectators);
        spectators.clear();
        for (UUID id : copy) {
            ServerPlayerEntity sp = findPlayer(sw, id);
            if (sp != null && !sp.isDisconnected() && sp.getWorld() == sw) {
                sendSyncToPlayer(sp);
            }
        }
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
        if (selectedMode == MoleGameMode.PVP) {
            draftMaid0Uuid = null;
            draftMaid1Uuid = null;
        } else if (selectedMode == MoleGameMode.PVM) {
            draftMaid0Uuid = null;
        }
        engine.setMode(selectedMode);
        engine.setAiDifficulty(aiDifficulty);
        markDirty();
        broadcastSync();
        sendSettingsToPlayer(player, false);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.40F, 1.35F);
    }

    private boolean canManageDifficulty(ServerPlayerEntity player) {
        if (!engine.isRunning()) return true;
        if (player == null) return false;
        return isParticipant(player.getUuid())
                || player.getUuid().equals(starterUuid)
                || player.hasPermissionLevel(2)
                || (side0IsMaid && side1IsMaid);
    }

    private boolean canForceEnd(ServerPlayerEntity player) {
        if (!engine.isRunning() || player == null) return false;
        return isParticipant(player.getUuid())
                || player.getUuid().equals(starterUuid)
                || player.hasPermissionLevel(2);
    }

    public void setModeFromSettings(ServerPlayerEntity player, MoleGameMode mode) {
        if (!(world instanceof ServerWorld) || player == null || mode == null) return;
        if (engine.isRunning()) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.busy").formatted(Formatting.YELLOW), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        if (side0Uuid != null && !side0IsMaid && mode != MoleGameMode.PVP) {
            side0Uuid = null;
            side0Name = "";
            MoleRouletteServer.untrack(this);
        }
        selectedMode = mode;
        if (mode == MoleGameMode.PVP) {
            draftMaid0Uuid = null;
            draftMaid1Uuid = null;
        } else if (mode == MoleGameMode.PVM) {
            draftMaid0Uuid = null;
        }
        engine.setMode(selectedMode);
        markDirty();
        broadcastSync();
        sendSettingsToPlayer(player, false);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.35F, 1.30F);
    }

    public void setDifficultyFromSettings(ServerPlayerEntity player, int side, MoleAiDifficulty diff) {
        if (!(world instanceof ServerWorld) || player == null || diff == null) return;
        if (!canManageDifficulty(player)) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.err.no_permission").formatted(Formatting.RED), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        if (side == 0) {
            diff0 = diff;
            engine.setSideAiDifficulty(0, diff);
        } else if (side == 1) {
            diff1 = diff;
            aiDifficulty = diff;
            engine.setSideAiDifficulty(1, diff);
        } else {
            aiDifficulty = diff;
            diff0 = diff;
            diff1 = diff;
            engine.setAiDifficulty(diff);
        }
        markDirty();
        broadcastSync();
        sendSettingsToPlayer(player, false);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.32F, 1.45F);
    }

    public void selectMaidFromSettings(ServerPlayerEntity player, int side, UUID maidUuid) {
        if (!(world instanceof ServerWorld) || player == null || (side != 0 && side != 1)) return;
        if (engine.isRunning()) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.busy").formatted(Formatting.YELLOW), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        if (maidUuid == null) {
            if (side == 0) draftMaid0Uuid = null;
            else draftMaid1Uuid = null;
            markDirty();
            sendSettingsToPlayer(player, false);
            return;
        }
        UUID other = side == 0 ? draftMaid1Uuid : draftMaid0Uuid;
        if (maidUuid.equals(other)) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.err.duplicate_maid").formatted(Formatting.RED), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        Entity ent = sw.getEntity(maidUuid);
        if (ent == null || !MoleRouletteServer.maidBridge.isMaidValidForGame(ent)
                || MoleRouletteServer.isMaidBoundToOtherMachine(maidUuid, pos)) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.err.maid_unavailable").formatted(Formatting.YELLOW), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        if (side == 0) {
            draftMaid0Uuid = maidUuid;
            if (selectedMode != MoleGameMode.MVM) {
                selectedMode = MoleGameMode.MVM;
                engine.setMode(selectedMode);
            }
        } else {
            draftMaid1Uuid = maidUuid;
            if (selectedMode == MoleGameMode.PVP) {
                selectedMode = MoleGameMode.PVM;
                engine.setMode(selectedMode);
            }
        }
        markDirty();
        broadcastSync();
        sendSettingsToPlayer(player, false);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.30F, 1.35F);
    }

    public void autoSelectMaidsFromSettings(ServerPlayerEntity player) {
        if (!(world instanceof ServerWorld) || player == null) return;
        if (engine.isRunning()) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.busy").formatted(Formatting.YELLOW), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        List<MoleRouletteServer.NearbyMaidEntry> list = MoleRouletteServer.maidBridge.listAvailableMaids(sw, pos, player);
        if (list.size() < 2) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.err.need_two_maids").formatted(Formatting.YELLOW), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        selectedMode = MoleGameMode.MVM;
        engine.setMode(selectedMode);
        draftMaid0Uuid = list.get(0).id;
        draftMaid1Uuid = list.get(1).id;
        side0Uuid = null;
        side0Name = "";
        markDirty();
        broadcastSync();
        sendSettingsToPlayer(player, false);
        playSoftSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.35F, 1.45F);
    }

    public void clearSeatsFromSettings(ServerPlayerEntity player) {
        if (!(world instanceof ServerWorld) || player == null) return;
        if (engine.isRunning()) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.busy").formatted(Formatting.YELLOW), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        draftMaid0Uuid = null;
        draftMaid1Uuid = null;
        side0Uuid = null;
        side0Name = "";
        side0IsMaid = false;
        side1Uuid = null;
        side1Name = "";
        side1IsMaid = false;
        MoleRouletteServer.untrack(this);
        markDirty();
        broadcastSync();
        sendSettingsToPlayer(player, false);
    }

    public void startFromSettings(ServerPlayerEntity player) {
        if (!(world instanceof ServerWorld) || player == null) return;
        if (engine.isRunning()) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.busy").formatted(Formatting.YELLOW), true);
            sendSettingsToPlayer(player, false);
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        if (selectedMode == MoleGameMode.MVM) {
            Entity m0 = draftMaid0Uuid != null ? sw.getEntity(draftMaid0Uuid) : null;
            Entity m1 = draftMaid1Uuid != null ? sw.getEntity(draftMaid1Uuid) : null;
            if (m0 == null || m1 == null) {
                List<MoleRouletteServer.NearbyMaidEntry> list = MoleRouletteServer.maidBridge.listAvailableMaids(sw, pos, player);
                if (m0 == null && list.size() >= 1) {
                    draftMaid0Uuid = list.get(0).id;
                    m0 = sw.getEntity(draftMaid0Uuid);
                }
                if (m1 == null) {
                    for (MoleRouletteServer.NearbyMaidEntry e : list) {
                        if (!e.id.equals(draftMaid0Uuid)) {
                            draftMaid1Uuid = e.id;
                            m1 = sw.getEntity(draftMaid1Uuid);
                            break;
                        }
                    }
                }
            }
            if (!startMvmMatch(player, m0, m1)) {
                player.sendMessage(Text.translatable("message.ballsports.mole_roulette.err.need_two_maids").formatted(Formatting.YELLOW), true);
            }
            sendSettingsToPlayer(player, false);
            return;
        }
        if (selectedMode == MoleGameMode.PVM) {
            Entity maid = draftMaid1Uuid != null ? sw.getEntity(draftMaid1Uuid) : null;
            if (maid == null || !MoleRouletteServer.maidBridge.isMaidValidForGame(maid)
                    || MoleRouletteServer.isMaidBoundToOtherMachine(maid.getUuid(), pos)) {
                maid = MoleRouletteServer.maidBridge.findAvailableMaid(sw, pos, player);
            }
            if (maid == null) {
                player.sendMessage(Text.translatable("message.ballsports.mole_roulette.no_maid").formatted(Formatting.YELLOW), true);
                sendSettingsToPlayer(player, false);
                return;
            }
            startWithMaid(player, maid);
            sendSettingsToPlayer(player, false);
            return;
        }
        tryJoinOrStart(player);
        sendSettingsToPlayer(player, false);
    }

    public boolean forceEndBy(ServerPlayerEntity player) {
        if (!(world instanceof ServerWorld) || player == null || !engine.isRunning()) {
            return false;
        }
        if (!canForceEnd(player)) {
            player.sendMessage(Text.translatable("message.ballsports.mole_roulette.err.no_permission").formatted(Formatting.RED), true);
            sendSettingsToPlayer(player, false);
            return false;
        }
        emitForceEndVoice((ServerWorld) world);
        abortMatch("message.ballsports.mole_roulette.aborted_force");
        sendSettingsToPlayer(player, false);
        return true;
    }

    public void sendSettingsToPlayer(ServerPlayerEntity player, boolean openScreen) {
        if (!(world instanceof ServerWorld) || player == null || player.isDisconnected()) {
            return;
        }
        ServerWorld sw = (ServerWorld) world;
        final List<MoleRouletteServer.NearbyMaidEntry> nearby =
                MoleRouletteServer.maidBridge.listAvailableMaids(sw, pos, player);
        final boolean running = engine.isRunning();
        final UUID s0Uuid;
        final UUID s1Uuid;
        final String s0Name;
        final String s1Name;
        final byte s0Kind;
        final byte s1Kind;
        if (running) {
            s0Uuid = side0Uuid;
            s1Uuid = side1Uuid;
            s0Name = side0Name == null ? "" : side0Name;
            s1Name = side1Name == null ? "" : side1Name;
            s0Kind = side0Uuid == null ? MoleRouletteNet.PARTICIPANT_EMPTY
                    : (side0IsMaid ? MoleRouletteNet.PARTICIPANT_MAID : MoleRouletteNet.PARTICIPANT_PLAYER);
            s1Kind = side1Uuid == null ? MoleRouletteNet.PARTICIPANT_EMPTY
                    : (side1IsMaid ? MoleRouletteNet.PARTICIPANT_MAID : MoleRouletteNet.PARTICIPANT_PLAYER);
        } else if (selectedMode == MoleGameMode.MVM) {
            Entity m0 = draftMaid0Uuid != null ? sw.getEntity(draftMaid0Uuid) : null;
            Entity m1 = draftMaid1Uuid != null ? sw.getEntity(draftMaid1Uuid) : null;
            s0Uuid = m0 != null ? m0.getUuid() : null;
            s1Uuid = m1 != null ? m1.getUuid() : null;
            s0Name = m0 != null ? m0.getDisplayName().getString() : "";
            s1Name = m1 != null ? m1.getDisplayName().getString() : "";
            s0Kind = m0 != null ? MoleRouletteNet.PARTICIPANT_MAID : MoleRouletteNet.PARTICIPANT_EMPTY;
            s1Kind = m1 != null ? MoleRouletteNet.PARTICIPANT_MAID : MoleRouletteNet.PARTICIPANT_EMPTY;
        } else if (selectedMode == MoleGameMode.PVM) {
            Entity m1 = draftMaid1Uuid != null ? sw.getEntity(draftMaid1Uuid) : null;
            s0Uuid = player.getUuid();
            s0Name = player.getName().getString();
            s0Kind = MoleRouletteNet.PARTICIPANT_PLAYER;
            s1Uuid = m1 != null ? m1.getUuid() : null;
            s1Name = m1 != null ? m1.getDisplayName().getString() : "";
            s1Kind = m1 != null ? MoleRouletteNet.PARTICIPANT_MAID : MoleRouletteNet.PARTICIPANT_EMPTY;
        } else {
            s0Uuid = side0Uuid;
            s0Name = side0Name == null ? "" : side0Name;
            s0Kind = side0Uuid != null ? MoleRouletteNet.PARTICIPANT_PLAYER : MoleRouletteNet.PARTICIPANT_EMPTY;
            s1Uuid = null;
            s1Name = "";
            s1Kind = MoleRouletteNet.PARTICIPANT_EMPTY;
        }
        final boolean forceOk = canForceEnd(player);
        final boolean modeOk = !running;
        final boolean diffOk = canManageDifficulty(player);
        final boolean seatOk = !running;
        final boolean startOk = !running && (selectedMode != MoleGameMode.MVM
                || (s0Uuid != null && s1Uuid != null && !s0Uuid.equals(s1Uuid)));

        BallSportsServices.PLATFORM.sendToPlayer(player, MoleRouletteNet.S2C_SETTINGS, buf -> {
            buf.writeBlockPos(pos);
            buf.writeBoolean(openScreen);
            buf.writeByte(selectedMode.getId());
            buf.writeByte(engine.getPhase().getId());
            buf.writeVarInt(engine.getRoundNumber());
            buf.writeByte(engine.getHp(0));
            buf.writeByte(engine.getHp(1));
            buf.writeByte(diff0.getId());
            buf.writeByte(diff1.getId());
            buf.writeString(s0Name, 64);
            buf.writeString(s1Name, 64);
            buf.writeByte(s0Kind);
            buf.writeByte(s1Kind);
            buf.writeBoolean(s0Uuid != null);
            if (s0Uuid != null) buf.writeUuid(s0Uuid);
            buf.writeBoolean(s1Uuid != null);
            if (s1Uuid != null) buf.writeUuid(s1Uuid);
            buf.writeBoolean(forceOk);
            buf.writeBoolean(modeOk);
            buf.writeBoolean(diffOk);
            buf.writeBoolean(seatOk);
            buf.writeBoolean(startOk);
            buf.writeVarInt(nearby.size());
            for (MoleRouletteServer.NearbyMaidEntry entry : nearby) {
                buf.writeUuid(entry.id);
                buf.writeString(entry.name, 64);
                buf.writeBoolean(entry.wineFox);
            }
            buf.writeByte(maxHp);
            buf.writeByte(supplyItemCount);
        });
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
        if (selectedMode == MoleGameMode.MVM) {
            startFromSettings(player);
            return;
        }
        if (selectedMode == MoleGameMode.PVM) {
            Entity maid = draftMaid1Uuid != null ? sw.getEntity(draftMaid1Uuid) : null;
            if (maid == null || !MoleRouletteServer.maidBridge.isMaidValidForGame(maid)
                    || MoleRouletteServer.isMaidBoundToOtherMachine(maid.getUuid(), pos)) {
                maid = MoleRouletteServer.maidBridge.findAvailableMaid(sw, pos, player);
            }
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
        side0IsMaid = false;
        side1IsMaid = false;
        starterUuid = side0Uuid;
        captureReturnStates(sw);
        engine.setMaxHp(maxHp);
        engine.setSupplyItemCount(supplyItemCount);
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
        if (!stageReady(sw, player) || !MoleRouletteServer.maidBridge.isMaidValidForGame(maid)
                || MoleRouletteServer.isMaidBoundToOtherMachine(maid.getUuid(), pos)) {
            return false;
        }
        selectedMode = MoleGameMode.PVM;
        side0Uuid = player.getUuid();
        side0Name = player.getName().getString();
        side0IsMaid = false;
        side1Uuid = maid.getUuid();
        side1Name = maid.getDisplayName().getString();
        side1IsMaid = true;
        starterUuid = player.getUuid();
        captureReturnStates(sw);
        MoleRouletteServer.maidBridge.onMaidReset(side1Uuid);
        MoleRouletteServer.maidBridge.onMaidPrepare(maid, centerPodiumPos());
        engine.setSideAiDifficulty(0, diff0);
        engine.setSideAiDifficulty(1, diff1);
        engine.setMaxHp(maxHp);
        engine.setSupplyItemCount(supplyItemCount);
        engine.startMatch(MoleGameMode.PVM);
        onMatchStarted(sw);
        String persKey = MoleRouletteServer.maidBridge.getPersonalityKey(maid);
        player.sendMessage(Text.translatable("message.ballsports.mole_roulette.pvm_started",
                side1Name, Text.translatable(persKey)).formatted(Formatting.LIGHT_PURPLE), false);
        player.sendMessage(Text.translatable("message.ballsports.mole_roulette.difficulty_active",
                Text.translatable(diff1.getTranslationKey())).formatted(Formatting.AQUA), true);
        MoleRouletteServer.maidBridge.onMaidEmotion(maid, MoleMaidEmotion.MATCH_START);
        emitMoleVoice(sw, maid, MoleVoice.Pool.START);
        return true;
    }

    /**
     * Starts an authoritative MvM (Maid vs Maid) match with zero human participants.
     * Strictly forbids binding the same maid UUID to both seats.
     */
    public boolean startMvmMatch(ServerPlayerEntity initiator, Entity maid0, Entity maid1) {
        if (!(world instanceof ServerWorld) || engine.isRunning() || initiator == null
                || maid0 == null || maid1 == null) {
            return false;
        }
        if (maid0.getUuid().equals(maid1.getUuid())) {
            initiator.sendMessage(Text.translatable("message.ballsports.mole_roulette.err.duplicate_maid").formatted(Formatting.RED), true);
            return false;
        }
        ServerWorld sw = (ServerWorld) world;
        if (!stageReady(sw, initiator)) {
            return false;
        }
        if (!MoleRouletteServer.maidBridge.isMaidValidForGame(maid0)
                || !MoleRouletteServer.maidBridge.isMaidValidForGame(maid1)
                || MoleRouletteServer.isMaidBoundToOtherMachine(maid0.getUuid(), pos)
                || MoleRouletteServer.isMaidBoundToOtherMachine(maid1.getUuid(), pos)
                || MoleRouletteServer.isProtected(maid0.getUuid())
                || MoleRouletteServer.isProtected(maid1.getUuid())) {
            return false;
        }
        selectedMode = MoleGameMode.MVM;
        side0Uuid = maid0.getUuid();
        side1Uuid = maid1.getUuid();
        side0IsMaid = true;
        side1IsMaid = true;
        side0Name = maid0.getDisplayName().getString();
        side1Name = maid1.getDisplayName().getString();
        starterUuid = initiator.getUuid();
        captureReturnStates(sw);
        MoleRouletteServer.maidBridge.onMaidReset(side0Uuid);
        MoleRouletteServer.maidBridge.onMaidReset(side1Uuid);
        MoleRouletteServer.maidBridge.onMaidPrepare(maid0, centerPodiumPos());
        MoleRouletteServer.maidBridge.onMaidPrepare(maid1, sideStandPos(1));
        engine.setSideAiDifficulty(0, diff0);
        engine.setSideAiDifficulty(1, diff1);
        engine.setMaxHp(maxHp);
        engine.setSupplyItemCount(supplyItemCount);
        engine.startMatch(MoleGameMode.MVM);
        onMatchStarted(sw);
        initiator.sendMessage(Text.translatable("message.ballsports.mole_roulette.mvm_started",
                side0Name, side1Name).formatted(Formatting.LIGHT_PURPLE), false);
        MoleRouletteServer.maidBridge.onMaidEmotion(maid0, MoleMaidEmotion.MATCH_START);
        MoleRouletteServer.maidBridge.onMaidEmotion(maid1, MoleMaidEmotion.MATCH_START);
        emitMoleVoice(sw, maid0, MoleVoice.Pool.START);
        return true;
    }

    void reportTail(ServerPlayerEntity player, int side, int hasTail) {
        if (player == null || (side != 0 && side != 1)) return;
        if (!isSideMaid(side)) return;
        MolePhase p = engine.getPhase();
        if (p == MolePhase.SUPPLY || p == MolePhase.HIDE_PHASE
                || p == MolePhase.ATTACK_PHASE || p == MolePhase.DISCARD_OVERFLOW) {
            engine.setWineFoxForSide(side, hasTail == 1);
        }
    }

    private void onMatchStarted(ServerWorld sw) {
        decoyRevealPending = false;
        pendingDecoyRevealHole = -1;
        lowHpVoiced[0] = false;
        lowHpVoiced[1] = false;
        for (int s = 0; s < 2; s++) {
            lastVoiceTick[s] = -1L;
            lastVoicePriority[s] = 0;
            voiceBusyUntilTick[s] = 0L;
        }
        MoleRouletteServer.track(this);
        // A concealed first-round hider may never have rendered on the observing client.
        engine.setWineFoxMask(0);
        for (int side = 0; side < 2; side++) {
            if (!isSideMaid(side)) continue;
            Entity maid = findEntity(sw, side == 0 ? side0Uuid : side1Uuid);
            engine.setWineFoxForSide(side, maid != null && MoleRouletteServer.maidBridge
                    .resolveAnimationVariant(maid, false, false) == AnimationVariant.WINE_FOX_TAIL_WHIP);
        }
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
        be.pruneSpectators(sw);

        // Ensure participants remain valid and in same world.
        if (!be.checkParticipantsAlive(sw)) {
            be.abortMatch("message.ballsports.mole_roulette.aborted_disconnect");
            return;
        }

        MolePhase prevPhase = be.engine.getPhase();
        long lastSync = be.lastSyncedTick;
        int previousTicks = be.engine.getRemainingTicks();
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

        if (be.engine.isRunning() && be.hasAnyMaid()) {
            be.tickMaidTurn(sw);
        }

        be.drainAndDispatchEvents(sw);

        long now = sw.getTime();
        if (be.lastSyncedTick == lastSync && (prevPhase != be.engine.getPhase()
                || nextPhase.shouldSyncTimer(previousTicks, be.engine.getRemainingTicks(), now - be.lastSyncedTick))) {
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
        // A supply/discard transition leaves both seats unchanged. Preserve walking and camera yaw.
        if (!(prev.isHiderConcealed() && next.isHiderConcealed())) positionEntitiesForPhase(sw);
        boolean emittedLowHp = false;
        if (next == MolePhase.SUPPLY || next == MolePhase.HIDE_PHASE) {
            emittedLowHp = checkAndEmitLowHpVoice(sw);
        }
        if (next == MolePhase.ATTACK_PHASE && !emittedLowHp && isSideMaid(engine.getAttackerSide())) {
            UUID atkUuid = engine.getAttackerSide() == 0 ? side0Uuid : side1Uuid;
            Entity atkMaid = atkUuid != null ? sw.getEntity(atkUuid) : null;
            if (atkMaid != null) {
                emitMoleVoice(sw, atkMaid, MoleVoice.Pool.ATTACK);
            }
        }
        if (next == MolePhase.MATCH_END) {
            int winner = engine.getWinnerSide();
            lastWinnerSide = winner;
            String winName = winner == 0 ? side0Name : side1Name;
            notifyHumans(sw, "message.ballsports.mole_roulette.match_end", Formatting.GOLD, winName);
            spawnParticles(sw, ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.35, pos.getZ() + 0.5,
                    18, 0.85, 0.35, 0.85);
            if (side0IsMaid && side1IsMaid && starterUuid != null) {
                ServerPlayerEntity starter = findPlayer(sw, starterUuid);
                if (starter != null && !starter.isDisconnected()
                        && starter.squaredDistanceTo(Vec3d.ofCenter(pos)) <= SYNC_RADIUS_SQ) {
                    starter.sendMessage(Text.translatable("message.ballsports.mole_roulette.match_end", winName)
                            .formatted(Formatting.GOLD), false);
                }
            }
            for (int ms = 0; ms <= 1; ms++) {
                if (!isSideMaid(ms)) continue;
                UUID mUuid = ms == 0 ? side0Uuid : side1Uuid;
                Entity maid = sw.getEntity(mUuid);
                if (maid != null) {
                    boolean won = winner == ms;
                    MoleRouletteServer.maidBridge.onMaidEmotion(maid, won ? MoleMaidEmotion.VICTORY : MoleMaidEmotion.DEFEAT);
                    if (won || !(side0IsMaid && side1IsMaid)) {
                        emitMoleVoice(sw, maid, won ? MoleVoice.Pool.VICTORY : MoleVoice.Pool.DEFEAT);
                    }
                }
            }
        }
    }

    private boolean checkAndEmitLowHpVoice(ServerWorld sw) {
        int threshold = Math.max(1, (int) Math.ceil(engine.getMaxHp() / 3.0));
        long now = sw.getTime();
        for (int ms = 0; ms <= 1; ms++) {
            if (!isSideMaid(ms) || lowHpVoiced[ms]) continue;
            // Defer LOW_HP if a HIGH/CRITICAL line from the shortened resolve window is still playing.
            if (lastVoicePriority[ms] >= MoleVoice.HIGH && now < voiceBusyUntilTick[ms]) continue;
            int hp = engine.getHp(ms);
            if (hp > 0 && hp <= threshold) {
                UUID mUuid = ms == 0 ? side0Uuid : side1Uuid;
                Entity maid = mUuid != null ? sw.getEntity(mUuid) : null;
                if (maid != null && maid.isAlive()) {
                    lowHpVoiced[ms] = true;
                    emitMoleVoice(sw, maid, MoleVoice.Pool.LOW_HP);
                    return true;
                }
            }
        }
        return false;
    }

    private void emitItemVoiceIfMaid(ServerWorld sw, int side, MoleVoice.Pool pool) {
        if (!isSideMaid(side)) return;
        Entity maid = sw.getEntity(side == 0 ? side0Uuid : side1Uuid);
        if (maid != null && maid.isAlive()) {
            emitMoleVoice(sw, maid, pool);
        }
    }

    private void emitResolveBeat(ServerWorld sw, MoleVoice.ResolveBeat beat, Entity attacker, Entity hider,
                                 int attackerSide, int hiderSide, boolean hit, AnimationVariant variant,
                                 boolean subTrig, boolean trickedByBell, boolean heavy, boolean helmetBlocked,
                                 boolean isKo, boolean thornTrig, boolean slam, boolean wallImpact) {
        boolean atkMaid = isSideMaid(attackerSide) && attacker != null && attacker.isAlive();
        boolean hideMaid = isSideMaid(hiderSide) && hider != null && hider.isAlive();
        List<MoleVoice.ResolveCue> cues = MoleVoice.planResolveVoices(
                beat, atkMaid, hideMaid, hit, variant, subTrig, trickedByBell,
                heavy, helmetBlocked, isKo, thornTrig, slam, wallImpact);
        for (int i = 0; i < cues.size(); i++) {
            MoleVoice.ResolveCue cue = cues.get(i);
            emitMoleVoice(sw, cue.targetAttacker ? attacker : hider, cue.pool);
        }
    }

    private void emitMoleVoice(ServerWorld sw, Entity maid, MoleVoice.Pool pool) {
        if (sw == null || maid == null || pool == null) return;
        MoleVoice chosen = pool.pick(voiceRng);
        if (chosen == null) return;
        long now = sw.getTime();
        int side = sideOf(maid.getUuid());
        if (side == 0 || side == 1) {
            // Same-tick per-maid dedup prevents two cues dispatched in one tick from canceling each other.
            if (lastVoiceTick[side] == now && chosen.priority() <= lastVoicePriority[side]) {
                return;
            }
            if (lastVoiceTick[side] != now && chosen.priority() < lastVoicePriority[side]
                    && now < voiceBusyUntilTick[side]) {
                return;
            }
            lastVoiceTick[side] = now;
            lastVoicePriority[side] = chosen.priority();
            voiceBusyUntilTick[side] = now + chosen.durationTicks();
        }
        boolean concealedByMachine = maid.getCommandTags().contains(MoleRouletteServer.SILENT_TAG)
                || MoleRouletteServer.isHidden(maid.getUuid());
        MoleVoice.emit(sw, maid, chosen, collectHumans(), concealedByMachine);
    }

    private void tickMaidTurn(ServerWorld sw) {
        MolePhase p = engine.getPhase();
        if (p != MolePhase.DISCARD_OVERFLOW && p != MolePhase.HIDE_PHASE && p != MolePhase.ATTACK_PHASE) return;
        for (int maidSide = 0; maidSide <= 1; maidSide++) {
            if (!isSideMaid(maidSide)) continue;
            UUID mUuid = maidSide == 0 ? side0Uuid : side1Uuid;
            Entity maid = sw.getEntity(mUuid);
            if (maid == null || !maid.isAlive()) continue;
            MoleAiDifficulty sideDiff = engine.getAiDifficulty(maidSide);
            if (p == MolePhase.DISCARD_OVERFLOW) {
                if (engine.tickMaidDiscard(maidSide,
                        io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidPersonality.fromUuid(mUuid), sideDiff)) {
                    if (engine.getPhase() != p) {
                        onPhaseChanged(sw, p, engine.getPhase());
                        broadcastSync();
                        break;
                    }
                    broadcastSync();
                }
                continue;
            }
            if (p == MolePhase.HIDE_PHASE && engine.getHiderSide() != maidSide
                    && !engine.getItems(maidSide).contains(MoleItemType.HOLE_BOARD)) continue;
            if (p == MolePhase.ATTACK_PHASE && engine.getAttackerSide() != maidSide) continue;
            // Strictly pass ONLY the role-scoped view (never the engine or opponent secret hole).
            MoleViewSnapshot view = engine.createView(maidSide);
            MoleRouletteServer.MaidDecision decision =
                    MoleRouletteServer.maidBridge.planNextMove(maid, view, sideDiff, sw.getTime());
            if (decision == null || decision.kind == MoleRouletteServer.MaidDecision.Kind.WAIT) {
                continue;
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
                        emitMoleVoice(sw, maid, MoleVoice.Pool.HIDE);
                        onPhaseChanged(sw, MolePhase.HIDE_PHASE, engine.getPhase());
                        drainAndDispatchEvents(sw);
                        broadcastSync();
                        return;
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
                        return;
                    }
                    break;
                }
                default:
                    break;
            }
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
            if (discard) {
                playSoundAt(sw, player.getPos(), SoundEvents.ENTITY_ITEM_PICKUP, .35F, 1.3F);
                if (engine.getItems(side).size() >= MoleRouletteEngine.HOTBAR_SIZE) {
                    MoleHotbar.sync(player, engine.getItems(side));
                }
            }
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
            if (world instanceof ServerWorld) {
                emitForceEndVoice((ServerWorld) world);
            }
            abortMatch("message.ballsports.mole_roulette.aborted_leave");
        }
    }

    private void emitForceEndVoice(ServerWorld sw) {
        UUID mUuid = getMaidId();
        Entity maid = mUuid != null ? sw.getEntity(mUuid) : null;
        if (maid != null && maid.isAlive()) {
            emitMoleVoice(sw, maid, MoleVoice.Pool.FORCE_END);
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
        clearAllSpectators(sw);
        decoyRevealPending = false;
        pendingDecoyRevealHole = -1;
        lowHpVoiced[0] = false;
        lowHpVoiced[1] = false;
        for (int s = 0; s < 2; s++) {
            lastVoiceTick[s] = -1L;
            lastVoicePriority[s] = 0;
            voiceBusyUntilTick[s] = 0L;
        }
        releaseSide(sw, side0Uuid, restorePos ? side0ReturnPos : null, side0ReturnYaw);
        releaseSide(sw, side1Uuid, restorePos ? side1ReturnPos : null, side1ReturnYaw);
        if (side0IsMaid && side0Uuid != null) {
            Entity maid = sw.getEntity(side0Uuid);
            if (maid != null) {
                MoleRouletteServer.maidBridge.onMaidClearEmotion(maid);
                MoleRouletteServer.maidBridge.onMaidRelease(maid);
            }
            MoleRouletteServer.maidBridge.onMaidReset(side0Uuid);
        }
        if (side1IsMaid && side1Uuid != null) {
            Entity maid = sw.getEntity(side1Uuid);
            if (maid != null) {
                MoleRouletteServer.maidBridge.onMaidClearEmotion(maid);
                MoleRouletteServer.maidBridge.onMaidRelease(maid);
            }
            MoleRouletteServer.maidBridge.onMaidReset(side1Uuid);
        }
        engine.setWineFoxMask(0);
        side0Uuid = null;
        side1Uuid = null;
        side0IsMaid = false;
        side1IsMaid = false;
        starterUuid = null;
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
        if (e0 == null || e0.isRemoved() || !e0.isAlive() || e0.getWorld() != sw) {
            return false;
        }
        if (e1 == null || e1.isRemoved() || !e1.isAlive() || e1.getWorld() != sw) {
            return false;
        }
        if (side0IsMaid && (!sw.isChunkLoaded(e0.getBlockPos()) || !MoleRouletteServer.maidBridge.isMaidValidForGame(e0))) {
            return false;
        }
        if (side1IsMaid && (!sw.isChunkLoaded(e1.getBlockPos()) || !MoleRouletteServer.maidBridge.isMaidValidForGame(e1))) {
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
            if (MoleRouletteGeometry.outsideBasement(offset.x, offset.y, offset.z)) {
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
        int hiderSide = engine.resolvingHider();
        Entity a = findEntity(sw, side == 0 ? side0Uuid : side1Uuid);
        Entity h = findEntity(sw, hiderSide == 0 ? side0Uuid : side1Uuid);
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
        boolean hit = engine.getPhase() == MolePhase.RESOLVE_HIT;
        boolean pull = hit && variant.isTailPull();
        boolean whip = !hit && variant.isTailWhip();
        boolean slam = engine.isAttackerTailSlam();
        boolean thornTrig = engine.isLastThornTriggered();
        boolean helmetBlocked = engine.isLastHelmetTriggered();
        boolean subTrig = engine.isLastSubstituteTriggered();
        boolean trickedByBell = !hit && engine.isLastTrickedByBell();
        boolean isKo = engine.getHp(0) <= 0 || engine.getHp(1) <= 0;
        int beatTick = hit ? (pull ? TUG_ONE : IMPACT) : counterBeat(variant);
        int launchAt = launchTick(variant);
        int landAt = landTick(variant);
        if (t == 0 || hideOrigin == null || ((!hit || pull) && flight == null)) {
            hideOrigin = h.getPos();
            windupYaw = a.getYaw();
            if (whip) {
                double[] wt = MoleRouletteGeometry.whipTangent(resolveRealHole, facingYaw);
                flight = planFlightDir(sw, a, wt[0], wt[1], WHIP_LAUNCH, WHIP_LAND, 0.0, 3.01, 0.0);
            } else if (!hit) {
                double[] hp = MoleRouletteGeometry.holeOffset(resolveRealHole, facingYaw);
                double d = Math.max(1e-6, Math.hypot(hp[0], hp[1]));
                flight = planFlightDir(sw, a, -hp[0] / d, -hp[1] / d, launchAt, landAt, 0.0, 3.01, 0.0);
            } else if (pull) {
                double[] tan = MoleRouletteGeometry.spinTangent(resolveTargetHole, facingYaw);
                double[] launchPos = MoleRouletteGeometry.foxPullPos(resolveTargetHole, facingYaw, FLING);
                flight = planFlightDir(sw, h, tan[0], tan[1], FLING, FOX_LAND,
                        launchPos[0], launchPos[1], launchPos[2]);
            } else {
                flight = null;
            }
            if (flight != null) flight = flight.oriented(variant, yaw);
        }
        if (t == 0) {
            emitResolveBeat(sw, MoleVoice.ResolveBeat.START, a, h, side, hiderSide, hit, variant,
                    subTrig, trickedByBell, engine.isHeavyMalletActive(), helmetBlocked, isKo, thornTrig, slam, false);
        }
        if (pull) {
            yaw = t < POP ? windupYaw + net.minecraft.util.math.MathHelper.wrapDegrees(yaw - windupYaw) * progress(t, 0, GRAB)
                    : MoleRouletteGeometry.spinYaw(resolveTargetHole, facingYaw, t);
        } else {
            yaw = windupYaw + net.minecraft.util.math.MathHelper.wrapDegrees(yaw - windupYaw) * progress(t, 0, WINDUP);
        }
        double[] step = slam
                ? MoleRouletteGeometry.tailSlamPos(resolveTargetHole, facingYaw, engine.isHeavyMalletActive(), t)
                : MoleRouletteGeometry.step(resolveTargetHole, facingYaw, pull, t);
        Vec3d attackerPos = origin.add(step[0], step[1], step[2]);
        if (slam && t >= 2 && t <= SLAM_APEX_END && t % 2 == 0) {
            spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                    new org.joml.Vector3f(1.0F, 0.68F, 0.16F), engine.isHeavyMalletActive() ? 1.25F : 1.0F),
                    attackerPos.x, attackerPos.y + 1.45, attackerPos.z, 4, 0.25, 0.22, 0.25);
        }
        if (t == IMPACT && !hit) {
            double[] face = slam
                    ? new double[]{holeWorldPos(resolveTargetHole).x - origin.x, MoleRouletteGeometry.DECK_Y + 0.08,
                            holeWorldPos(resolveTargetHole).z - origin.z}
                    : MoleRouletteGeometry.hammer(resolveTargetHole, facingYaw, false, false, t);
            Vec3d rim = origin.add(face[0], face[1], face[2]);
            spawnParticles(sw, ParticleTypes.POOF, rim.x, rim.y, rim.z, slam ? 18 : 12, .24, .08, .24);
            if (slam) {
                spawnRing(sw, new net.minecraft.particle.DustParticleEffect(
                        new org.joml.Vector3f(1.0F, 0.66F, 0.14F), 1.1F),
                        rim.x, origin.y + MoleRouletteGeometry.DECK_Y + 0.12, rim.z,
                        engine.isHeavyMalletActive() ? 0.92 : 0.72, 16);
            }
            emitResolveBeat(sw, MoleVoice.ResolveBeat.IMPACT, a, h, side, hiderSide, false, variant,
                    false, trickedByBell, engine.isHeavyMalletActive(), helmetBlocked, isKo, false, slam, false);
        }
        if (whip && t == WHIP_EMERGE) {
            emitResolveBeat(sw, MoleVoice.ResolveBeat.WHIP_EMERGE, a, h, side, hiderSide, false, variant,
                    false, trickedByBell, engine.isHeavyMalletActive(), helmetBlocked, isKo, false, slam, false);
        }
        if (whip && t == WHIP_PROUD && isSideMaid(hiderSide)) {
            MoleRouletteServer.maidBridge.onMaidEmotion(h, MoleMaidEmotion.COUNTER_SMUG);
        }
        if (whip && t == WHIP_COIL) {
            emitResolveBeat(sw, MoleVoice.ResolveBeat.WHIP_COIL, a, h, side, hiderSide, false, variant,
                    false, trickedByBell, engine.isHeavyMalletActive(), helmetBlocked, isKo, false, slam, false);
        }
        if (pull && t == GRAB) {
            if (isSideMaid(hiderSide)) {
                MoleRouletteServer.maidBridge.onMaidEmotion(h, MoleMaidEmotion.TAIL_PULLED);
            }
            emitResolveBeat(sw, MoleVoice.ResolveBeat.PULL_GRAB, a, h, side, hiderSide, true, variant,
                    false, false, engine.isHeavyMalletActive(), helmetBlocked, isKo, thornTrig, false, false);
            if (thornTrig) {
                spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                        new org.joml.Vector3f(0.92F, 0.24F, 0.62F), 1.05F),
                        attackerPos.x, attackerPos.y + 1.0, attackerPos.z, 14, 0.24, 0.24, 0.24);
                playSoundAt(sw, attackerPos, SoundEvents.ENCHANT_THORNS_HIT, 0.50F, 1.08F);
            }
        }
        if (pull && t == SPIN) {
            emitResolveBeat(sw, MoleVoice.ResolveBeat.PULL_SPIN, a, h, side, hiderSide, true, variant,
                    false, false, engine.isHeavyMalletActive(), helmetBlocked, isKo, thornTrig, false, false);
        }
        if (flight != null && t == flight.impact && (pull || !hit)) {
            if (isSideMaid(pull ? hiderSide : side)) {
                MoleRouletteServer.maidBridge.onMaidEmotion(pull ? h : a, MoleMaidEmotion.HIT_TAKEN);
            }
            if (pull) {
                emitResolveBeat(sw, MoleVoice.ResolveBeat.FLIGHT_IMPACT, a, h, side, hiderSide, true, variant,
                        false, false, engine.isHeavyMalletActive(), helmetBlocked, isKo, thornTrig, false, flight.wall());
                if (thornTrig) {
                    spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(0.92F, 0.24F, 0.62F), 1.15F),
                            attackerPos.x, attackerPos.y + 1.0, attackerPos.z, 18, 0.28, 0.28, 0.28);
                    playSoundAt(sw, attackerPos, SoundEvents.ENCHANT_THORNS_HIT, 0.55F, 1.0F);
                }
            }
        }
        if (t == beatTick) {
            for (int ms = 0; ms <= 1; ms++) {
                if (!isSideMaid(ms)) continue;
                Entity maid = sw.getEntity(ms == 0 ? side0Uuid : side1Uuid);
                if (maid == null) continue;
                MoleMaidEmotion emo = MoleMaidEmotion.forResolve(hit, variant, side == ms,
                        subTrig, trickedByBell, false, false);
                if (emo != MoleMaidEmotion.TAIL_PULLED) MoleRouletteServer.maidBridge.onMaidEmotion(maid, emo);
            }
            if (hit && !pull) {
                emitResolveBeat(sw, MoleVoice.ResolveBeat.IMPACT, a, h, side, hiderSide, true, variant,
                        subTrig, false, engine.isHeavyMalletActive(), helmetBlocked, isKo, thornTrig, slam, false);
            } else if (!hit) {
                emitResolveBeat(sw, whip ? MoleVoice.ResolveBeat.WHIP_CONTACT : MoleVoice.ResolveBeat.COUNTER,
                        a, h, side, hiderSide, false, variant,
                        false, trickedByBell, engine.isHeavyMalletActive(), helmetBlocked, isKo, false, slam, false);
            }
            if (!pull) {
                double[] point = hit ? MoleRouletteGeometry.hammer(resolveTargetHole, facingYaw, true,
                        variant == AnimationVariant.DOLL_SWAP, engine.isHeavyMalletActive(), IMPACT)
                        : MoleRouletteGeometry.counterContact(resolveRealHole, resolveTargetHole, facingYaw, variant, t);
                Vec3d impact = origin.add(point[0], point[1], point[2]);
                if (variant == AnimationVariant.DOLL_SWAP) {
                    spawnParticles(sw, new net.minecraft.particle.ItemStackParticleEffect(ParticleTypes.ITEM,
                            net.minecraft.item.Items.WHEAT.getDefaultStack()), impact.x, impact.y, impact.z, 22, .22, .25, .22);
                } else if (hit && slam) {
                    float ringRadius = engine.isHeavyMalletActive() ? 1.10F : 0.84F;
                    spawnRing(sw, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(1.0F, 0.68F, 0.14F), engine.isHeavyMalletActive() ? 1.25F : 1.0F),
                            impact.x, origin.y + MoleRouletteGeometry.DECK_Y + 0.14, impact.z, ringRadius, 18);
                    spawnParticles(sw, ParticleTypes.FLAME, impact.x, impact.y, impact.z, 14, .28, .18, .28);
                    spawnParticles(sw, ParticleTypes.CRIT, impact.x, impact.y, impact.z, 18, .30, .20, .30);
                } else if (hit && engine.isHeavyMalletActive()) {
                    spawnParticles(sw, ParticleTypes.ELECTRIC_SPARK, impact.x, impact.y, impact.z, 24, .32, .26, .32);
                    spawnParticles(sw, ParticleTypes.CRIT, impact.x, impact.y, impact.z, 20, .30, .22, .30);
                    spawnRing(sw, ParticleTypes.CLOUD, impact.x, origin.y + MoleRouletteGeometry.DECK_Y + 0.14, impact.z, 0.78, 16);
                } else if (whip) {
                    spawnRing(sw, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(1.0F, 0.72F, 0.24F), 0.78F), impact.x, impact.y, impact.z, 0.92, 12);
                    spawnParticles(sw, ParticleTypes.CRIT, impact.x, impact.y, impact.z, 10, .22, .16, .22);
                } else if (!hit && variant == AnimationVariant.DODGE_TAUNT) {
                    spawnRing(sw, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(0.76F, 0.96F, 1.0F), 1.15F), impact.x, impact.y, impact.z, 0.85, 16);
                    spawnParticles(sw, ParticleTypes.END_ROD, impact.x, impact.y, impact.z, 14, .24, .20, .24);
                    spawnParticles(sw, ParticleTypes.CRIT, impact.x, impact.y, impact.z, 16, .26, .20, .26);
                } else {
                    spawnParticles(sw, helmetBlocked ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.CRIT,
                            impact.x, impact.y, impact.z, 18, .24, .22, .24);
                }
                if (hit && thornTrig) {
                    spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(0.92F, 0.24F, 0.62F), 1.15F),
                            attackerPos.x, attackerPos.y + 1.0, attackerPos.z, 20, 0.28, 0.28, 0.28);
                    playSoundAt(sw, attackerPos, SoundEvents.ENCHANT_THORNS_HIT, 0.55F, 1.0F);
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
                turn = t < SPIN ? MoleRouletteGeometry.yawToFaceHole(resolveTargetHole, facingYaw)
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
                    float speedTurns = spinAngularSpeedTurnsPerSec(t);
                    int trailSamples = Math.max(2, Math.min(5, 2 + (int)(speedTurns * 1.15F)));
                    double lagStep = 0.55 + 0.16 * speedTurns;
                    for (int j = 0; j < trailSamples; j++) {
                        double trailAngle = Math.toRadians(MoleRouletteGeometry.spinYaw(resolveTargetHole, facingYaw, Math.max(SPIN, t - j * lagStep)));
                        double tx = origin.x - MoleRouletteGeometry.FOX_SPIN_RADIUS * Math.sin(trailAngle);
                        double tz = origin.z + MoleRouletteGeometry.FOX_SPIN_RADIUS * Math.cos(trailAngle);
                        spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                                new org.joml.Vector3f(1F, Math.min(.95F, .42F + .10F * j), .10F), 1.15F),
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
            double[] path = MoleRouletteGeometry.counterPosition(resolveRealHole, resolveTargetHole, facingYaw, variant, t);
            dest = origin.add(path[0], path[1], path[2]);
            if (bonk) turn = facingYawTowardCenter(dest);
            if (whip) {
                turn = MoleRouletteGeometry.whipYaw(resolveRealHole, facingYaw, t);
                if (t >= WHIP_SNAP && t <= WHIP_CONTACT) {
                    double[] trail = MoleRouletteGeometry.whipTrail(resolveRealHole, facingYaw, t, 0);
                    spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(1.0F, 0.72F, 0.22F), 0.62F),
                            dest.x + trail[0], dest.y + trail[1], dest.z + trail[2], 2, .04, .03, .04);
                }
            } else if (!bonk && t >= KICK_SNAP && t <= KICK_CONTACT) {
                // Crisp pale-cyan/white speedlines trailing behind the flying kick foot.
                spawnParticles(sw, new net.minecraft.particle.DustParticleEffect(
                        new org.joml.Vector3f(0.80F, 0.96F, 1.0F), 0.75F),
                        dest.x, dest.y + 0.72, dest.z, 3, .14, .10, .14);
            }
            double[] victim = flight.at(t);
            if (t >= launchAt) {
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
            if (t < 6) dest = hideOrigin.lerp(dest, ramp(t, 0, 6));
        }
        if (t == beatTick || (flight != null && t == flight.impact)) {
            Entity victim = hit ? h : a;
            if (variant != AnimationVariant.DOLL_SWAP && isSideMaid(hit ? 1-side : side)) {
                Vec3d face = (hit ? dest : attackerPos).add(0,victim.getHeight()*.85,0);
                if (pull && t < POP) face = hole.add(0,.45,0);
                if (flight != null && t == flight.impact && !flight.wall()) face = face.add(0,-.7,0);
                spawnParticles(sw, ParticleTypes.SPLASH, face.x, face.y, face.z, 12,.24,.10,.24);
            }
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
        float bodyYaw = yaw;
        if (engine.getPhase().isResolve() || engine.getPhase() == MolePhase.MATCH_END) {
            if (ent instanceof ServerPlayerEntity) yaw = ent.getYaw();
            ent.setVelocity(Vec3d.ZERO);
            ent.fallDistance = 0;
        }
        if (engine.getPhase().isResolve() && sw.getBlockCollisions(ent,
                ent.getBoundingBox().offset(target.subtract(ent.getPos())).contract(.001)).iterator().hasNext()) return;
        if (engine.getPhase().isResolve() && ent instanceof net.minecraft.entity.LivingEntity) {
            ((net.minecraft.entity.LivingEntity)ent).setBodyYaw(bodyYaw);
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
                    emitItemVoiceIfMaid(sw, ev.side, MoleVoice.Pool.ITEM_MAGNIFIER);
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
                        if (engine.consumeLastBoardCrushedDecoy()) {
                            decoyRevealPending = false;
                            pendingDecoyRevealHole = -1;
                            playSoundAt(sw, hp, SoundEvents.BLOCK_ANVIL_LAND, 0.30F, 1.65F);
                            notifyHumans(sw, "message.ballsports.mole_roulette.board_bell_crushed", Formatting.YELLOW, ev.hole + 1);
                        }
                        if (engine.consumeLastBoardDisplacedHider()) {
                            // Subtle centered basement rustle without leaking the hider's new hole.
                            playSoundAt(sw, new Vec3d(pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5),
                                    SoundEvents.BLOCK_WOODEN_TRAPDOOR_OPEN, 0.25F, 1.45F);
                        }
                    }
                    emitItemVoiceIfMaid(sw, ev.side, MoleVoice.Pool.ITEM_BOARD);
                    sendEventPacket(sw, ev.kind, ev.side, ev.hole, ev.amount, ev.variant, false, false);
                    break;
                }
                case ITEM_MALLET:
                    emitItemVoiceIfMaid(sw, ev.side, MoleVoice.Pool.ITEM_HEAVY);
                    sendEventPacket(sw, ev.kind, ev.side, -1, ev.amount, ev.variant, false, false);
                    break;
                case ITEM_DECOY_BELL:
                    // Delay public fake noise until ATTACK_PHASE begins so timing never leaks hider choices.
                    decoyRevealPending = true;
                    pendingDecoyRevealHole = ev.hole;
                    emitItemVoiceIfMaid(sw, ev.side, MoleVoice.Pool.ITEM_BELL_USE);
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
                    emitItemVoiceIfMaid(sw, ev.side, MoleVoice.Pool.ITEM_CARROT);
                    sendEventPacket(sw, ev.kind, ev.side, -1, ev.amount, ev.variant, false, false);
                    break;
                case ITEM_STEAL: {
                    MoleItemType stolen = MoleItemType.byId(ev.amount);
                    String thiefName = ev.side == 0 ? side0Name : side1Name;
                    String oppName = ev.side == 0 ? side1Name : side0Name;
                    if (stolen != null) {
                        notifyHumans(sw, "message.ballsports.mole_roulette.steal_success", Formatting.LIGHT_PURPLE,
                                thiefName, oppName, Text.translatable(stolen.getTranslationKey()));
                    }
                    MoleHotbar.sync(findPlayer(sw, side0Uuid), engine.getItems(0));
                    MoleHotbar.sync(findPlayer(sw, side1Uuid), engine.getItems(1));
                    spawnParticles(sw, ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 3.4, pos.getZ() + 0.5, 12, 0.45, 0.25, 0.45);
                    emitItemVoiceIfMaid(sw, ev.side, MoleVoice.Pool.ITEM_STEAL);
                    sendEventPacket(sw, ev.kind, ev.side, -1, ev.amount, ev.variant, false, false);
                    break;
                }
                case ITEM_DRUM: {
                    MoleItemType broken = MoleItemType.byId(ev.amount);
                    spawnRing(sw, new net.minecraft.particle.DustParticleEffect(
                            new org.joml.Vector3f(0.55F, 0.36F, 0.96F), 1.3F),
                            pos.getX() + 0.5, pos.getY() + MoleRouletteGeometry.DECK_Y + 0.18, pos.getZ() + 0.5, 1.15, 20);
                    spawnParticles(sw, ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 3.2, pos.getZ() + 0.5, 14, 0.55, 0.20, 0.55);
                    if (broken != null) {
                        notifyHumans(sw, "message.ballsports.mole_roulette.drum_break", Formatting.GOLD,
                                Text.translatable(broken.getTranslationKey()));
                    }
                    emitItemVoiceIfMaid(sw, ev.side, MoleVoice.Pool.ITEM_DRUM);
                    sendEventPacket(sw, ev.kind, ev.side, ev.hole, ev.amount, ev.variant, false, false);
                    break;
                }
                case ITEM_THORN_USE: {
                    ServerPlayerEntity hider = findPlayer(sw, ev.side == 0 ? side0Uuid : side1Uuid);
                    if (hider != null) {
                        hider.sendMessage(Text.translatable("message.ballsports.mole_roulette.thorn_ready").formatted(Formatting.LIGHT_PURPLE), true);
                        sendEventToPlayer(hider, ev.kind, ev.side, -1, ev.amount, ev.variant, false, false);
                    }
                    emitItemVoiceIfMaid(sw, ev.side, MoleVoice.Pool.ITEM_THORN_USE);
                    break;
                }
                case ITEM_DICE: {
                    int roll = ev.hole;
                    int outcome = ev.amount / 16;
                    int drawn = ev.amount % 16;
                    String actorName = ev.side == 0 ? side0Name : side1Name;
                    if (outcome == 0) {
                        notifyHumans(sw, "message.ballsports.mole_roulette.dice_bad_dmg", Formatting.RED, actorName, roll);
                    } else if (outcome == 1) {
                        MoleItemType dropped = engine.getLastDiceDroppedItem();
                        notifyHumans(sw, "message.ballsports.mole_roulette.dice_bad_drop", Formatting.YELLOW, actorName, roll,
                                dropped != null ? Text.translatable(dropped.getTranslationKey()) : "?");
                    } else if (outcome == 2) {
                        notifyHumans(sw, "message.ballsports.mole_roulette.dice_bad_stars", Formatting.YELLOW, actorName, roll);
                    } else if (outcome == 3) {
                        notifyHumans(sw, "message.ballsports.mole_roulette.dice_good_draw", Formatting.AQUA, actorName, roll, drawn);
                    } else if (outcome == 4) {
                        notifyHumans(sw, "message.ballsports.mole_roulette.dice_great_atk", Formatting.GREEN, actorName, roll);
                    } else {
                        notifyHumans(sw, "message.ballsports.mole_roulette.dice_great_def", Formatting.GREEN, actorName, roll);
                    }
                    MoleHotbar.sync(findPlayer(sw, side0Uuid), engine.getItems(0));
                    MoleHotbar.sync(findPlayer(sw, side1Uuid), engine.getItems(1));
                    emitItemVoiceIfMaid(sw, ev.side, outcome <= 2 ? MoleVoice.Pool.ITEM_DICE_BAD : MoleVoice.Pool.ITEM_DICE_GOOD);
                    sendEventPacket(sw, ev.kind, ev.side, roll, ev.amount, ev.variant, false, false);
                    break;
                }
                case RESOLVE_HIT: {
                    sendEventPacket(sw, ev.kind, ev.side, ev.hole, ev.amount, ev.variant,
                            ev.substituteTriggered, ev.helmetTriggered);
                    break;
                }
                case RESOLVE_MISS: {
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
        lastSyncedTick = sw.getTime();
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
        boolean isSpec = viewerSide < 0 && isSpectator(player.getUuid());
        int effectiveReveal = (engine.getPhase() == MolePhase.RESOLVE_HIT
                && engine.getResolveVariant().isTailPull() && flight != null)
                ? flight.impact : engine.getHpRevealTick();
        final MoleViewSnapshot snap = engine.createView(viewerSide, flight != null && flight.faceIntoWall, isSpec, effectiveReveal);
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
            buf.writeBoolean(snap.faceIntoWall);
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
            // Strictly privacy-filtered values computed by MoleRouletteEngine.createView(...).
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
            MoleRouletteNet.writeFlight(buf, snap.phase.isResolve() ? flight : null);
            buf.writeByte(diff0.getId());
            buf.writeByte(diff1.getId());
            buf.writeByte(snap.preResolveHp[0]);
            buf.writeByte(snap.preResolveHp[1]);
            buf.writeVarInt(snap.hpRevealTick);
            buf.writeByte(snap.maxHp);
            buf.writeByte(snap.supplyItemCount);
            buf.writeBoolean(snap.isSpectator);
            buf.writeByte(snap.attackerAimHole);
            buf.writeBoolean(snap.hiderLocked);
            buf.writeByte(snap.decoyHoleVisible);
            buf.writeBoolean(snap.thornVestVisibleToViewer);
            buf.writeBoolean(snap.lastThornTriggered);
            buf.writeBoolean(snap.attackerDiceBonus);
            buf.writeBoolean(snap.attackerTailSlam);
            buf.writeVarInt(snap.resolveElapsedTicks);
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
        applyClientSync(snap, name0, name1, entId0, entId1, hiderEntId,
                snap != null ? snap.aiDifficulty : MoleAiDifficulty.NORMAL,
                snap != null ? snap.aiDifficulty : MoleAiDifficulty.NORMAL);
    }

    public void applyClientSync(MoleViewSnapshot snap, String name0, String name1,
                                int entId0, int entId1, int hiderEntId,
                                MoleAiDifficulty d0, MoleAiDifficulty d1) {
        this.clientView = snap;
        this.clientSide0Name = name0 == null ? "" : name0;
        this.clientSide1Name = name1 == null ? "" : name1;
        this.clientSide0EntityId = entId0;
        this.clientSide1EntityId = entId1;
        this.clientHiderConcealed = snap != null && snap.hiderEntityHidden;
        this.clientHiderEntityId = hiderEntId;
        this.clientDiff0 = d0 != null ? d0 : MoleAiDifficulty.NORMAL;
        this.clientDiff1 = d1 != null ? d1 : MoleAiDifficulty.NORMAL;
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
        if (side0Uuid != null && !side0IsMaid) humans.add(side0Uuid);
        if (side1Uuid != null && !side1IsMaid) humans.add(side1Uuid);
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
        if (particleTick != sw.getTime()) {
            particleTick = sw.getTime();
            particleBudget = 64;
        }
        count = Math.min(count, particleBudget);
        if (count <= 0) return;
        particleBudget -= count;
        sw.spawnParticles(effect, x, y, z, count, ox, oy, oz, 0.02);
    }

    private void spawnRing(ServerWorld sw, net.minecraft.particle.ParticleEffect effect,
                           double cx, double cy, double cz, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double a = (Math.PI * 2.0 * i) / points;
            spawnParticles(sw, effect, cx + Math.cos(a) * radius, cy, cz + Math.sin(a) * radius,
                    1, 0.02, 0.02, 0.02);
        }
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(nbt, registryLookup);
        nbt.putInt("SelectedMode", selectedMode.getId());
        nbt.putInt("AiDifficulty", aiDifficulty.getId());
        nbt.putInt("Diff0", diff0.getId());
        nbt.putInt("Diff1", diff1.getId());
        nbt.putInt("MaxHp", maxHp);
        nbt.putInt("SupplyItemCount", supplyItemCount);
        nbt.putInt("LastWinner", lastWinnerSide);
        if (draftMaid0Uuid != null) nbt.putUuid("DraftMaid0", draftMaid0Uuid);
        if (draftMaid1Uuid != null) nbt.putUuid("DraftMaid1", draftMaid1Uuid);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(nbt, registryLookup);
        selectedMode = MoleGameMode.byId(nbt.getInt("SelectedMode"));
        aiDifficulty = nbt.contains("AiDifficulty") ? MoleAiDifficulty.byId(nbt.getInt("AiDifficulty")) : MoleAiDifficulty.NORMAL;
        diff0 = nbt.contains("Diff0") ? MoleAiDifficulty.byId(nbt.getInt("Diff0")) : aiDifficulty;
        diff1 = nbt.contains("Diff1") ? MoleAiDifficulty.byId(nbt.getInt("Diff1")) : aiDifficulty;
        maxHp = nbt.contains("MaxHp") ? MoleRouletteEngine.clampMaxHp(nbt.getInt("MaxHp")) : MoleRouletteEngine.DEFAULT_MAX_HP;
        supplyItemCount = nbt.contains("SupplyItemCount")
                ? MoleRouletteEngine.clampSupplyItemCount(nbt.getInt("SupplyItemCount"))
                : MoleRouletteEngine.DEFAULT_SUPPLY_COUNT;
        draftMaid0Uuid = nbt.containsUuid("DraftMaid0") ? nbt.getUuid("DraftMaid0") : null;
        draftMaid1Uuid = nbt.containsUuid("DraftMaid1") ? nbt.getUuid("DraftMaid1") : null;
        if (draftMaid0Uuid != null && draftMaid0Uuid.equals(draftMaid1Uuid)) {
            draftMaid1Uuid = null;
        }
        engine.setMode(selectedMode);
        engine.setAiDifficulty(aiDifficulty);
        engine.setSideAiDifficulty(0, diff0);
        engine.setSideAiDifficulty(1, diff1);
        engine.setMaxHp(maxHp);
        engine.setSupplyItemCount(supplyItemCount);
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
