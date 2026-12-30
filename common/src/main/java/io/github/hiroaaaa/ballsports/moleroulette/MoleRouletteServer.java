package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side registry, C2S packet validation, crash-safe silent/damage-guard state,
 * and soft-dependency Touhou Little Maid bridge for Mole Roulette.
 */
public final class MoleRouletteServer {
    public static final String SILENT_TAG = "ballsports:mr_silent";

    /**
     * Decision returned by a maid AI consuming strictly a role-scoped {@link MoleViewSnapshot}.
     */
    public static final class MaidDecision {
        public enum Kind {
            WAIT,
            USE_ITEM,
            CONFIRM_HIDE,
            ATTACK_HOLE
        }

        public final Kind kind;
        public final int slot;
        public final int targetHole;
        public final AnimationVariant variant;

        public MaidDecision(Kind kind, int slot, int targetHole, AnimationVariant variant) {
            this.kind = kind;
            this.slot = slot;
            this.targetHole = targetHole;
            this.variant = variant == null ? AnimationVariant.STANDARD : variant;
        }

        public static MaidDecision waitNow() {
            return new MaidDecision(Kind.WAIT, -1, -1, AnimationVariant.STANDARD);
        }

        public static MaidDecision useItem(int slot, int targetHole) {
            return new MaidDecision(Kind.USE_ITEM, slot, targetHole, AnimationVariant.STANDARD);
        }

        public static MaidDecision hideIn(int hole) {
            return new MaidDecision(Kind.CONFIRM_HIDE, -1, hole, AnimationVariant.STANDARD);
        }

        public static MaidDecision attack(int hole, AnimationVariant variant) {
            return new MaidDecision(Kind.ATTACK_HOLE, -1, hole, variant);
        }
    }

    public static final class NearbyMaidEntry {
        public final UUID id;
        public final String name;
        public final boolean wineFox;

        public NearbyMaidEntry(UUID id, String name, boolean wineFox) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.wineFox = wineFox;
        }
    }

    public interface MaidBridge {
        Entity findAvailableMaid(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester);
        default List<NearbyMaidEntry> listAvailableMaids(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester) {
            return Collections.emptyList();
        }
        default boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester) {
            return false;
        }
        boolean isMaidEntity(Entity entity);
        boolean isMaidValidForGame(Entity maid);
        default boolean canSelectMaid(ServerWorld world, BlockPos machinePos, Entity maid, ServerPlayerEntity requester) {
            return world != null && machinePos != null && maid != null
                    && maid.getWorld() == world
                    && isMaidValidForGame(maid)
                    && maid.squaredDistanceTo(Vec3d.ofCenter(machinePos)) <= 256.0;
        }
        void onMaidPrepare(Entity maid, Vec3d standPos);
        void onMaidRelease(Entity maid);
        void onMaidSwingArm(Entity maid);
        /**
         * Plans the maid's next action using ONLY the role-scoped public+self snapshot.
         * Never receives the engine or opponent hidden state.
         */
        default boolean needsView(UUID id, int round, MolePhase phase, long worldTime) {
            return true;
        }
        MaidDecision planNextMove(Entity maid, MoleViewSnapshot maidView, long worldTime);
        default MaidDecision planNextMove(Entity maid, MoleViewSnapshot maidView, MoleAiDifficulty difficulty, long worldTime) {
            return planNextMove(maid, maidView, worldTime);
        }
        /**
         * Phase 2 hook: selects the animation variant for resolve sequences (e.g., Wine Fox).
         */
        AnimationVariant resolveAnimationVariant(Entity maid, boolean isHit, boolean substituteTriggered);
        /**
         * Human-readable personality label key for optional HUD/message display.
         */
        String getPersonalityKey(Entity maid);
        void onMaidReset(UUID maidId);
    }

    public static MaidBridge maidBridge = new MaidBridge() {
        @Override public Entity findAvailableMaid(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester) { return null; }
        @Override public boolean isMaidEntity(Entity entity) { return false; }
        @Override public boolean isMaidValidForGame(Entity maid) { return false; }
        @Override public void onMaidPrepare(Entity maid, Vec3d standPos) {}
        @Override public void onMaidRelease(Entity maid) {}
        @Override public void onMaidSwingArm(Entity maid) {}
        @Override public MaidDecision planNextMove(Entity maid, MoleViewSnapshot maidView, long worldTime) { return MaidDecision.waitNow(); }
        @Override public AnimationVariant resolveAnimationVariant(Entity maid, boolean isHit, boolean substituteTriggered) {
            return substituteTriggered ? AnimationVariant.DOLL_SWAP : AnimationVariant.STANDARD;
        }
        @Override public String getPersonalityKey(Entity maid) { return "gui.ballsports.mole_roulette.personality.standard"; }
        @Override public void onMaidReset(UUID maidId) {}
    };

    private static final Set<MoleRouletteBlockEntity> ACTIVE = Collections.newSetFromMap(
            new WeakHashMap<MoleRouletteBlockEntity, Boolean>());
    private static final Set<MoleRouletteBlockEntity> LOADED = Collections.newSetFromMap(
            new WeakHashMap<MoleRouletteBlockEntity, Boolean>());
    private static final Set<UUID> PROTECTED_ENTITIES = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> HIDDEN_ENTITIES = ConcurrentHashMap.newKeySet();
    private static boolean registered = false;

    private MoleRouletteServer() {
    }

    public static void registerLoaded(MoleRouletteBlockEntity be) {
        if (be != null && !be.isRemoved()) {
            synchronized (LOADED) {
                LOADED.add(be);
            }
        }
    }

    public static void track(MoleRouletteBlockEntity be) {
        if (be != null && !be.isRemoved()) {
            synchronized (LOADED) {
                LOADED.add(be);
            }
            synchronized (ACTIVE) {
                ACTIVE.add(be);
            }
        }
    }

    public static void untrack(MoleRouletteBlockEntity be) {
        if (be != null) {
            synchronized (ACTIVE) {
                ACTIVE.remove(be);
            }
        }
    }

    public static void unregisterLoaded(MoleRouletteBlockEntity be) {
        if (be != null) {
            synchronized (LOADED) {
                LOADED.remove(be);
            }
            synchronized (ACTIVE) {
                ACTIVE.remove(be);
            }
        }
    }

    public static void setProtected(UUID id, boolean protect) {
        if (id == null) {
            return;
        }
        if (protect) {
            PROTECTED_ENTITIES.add(id);
        } else {
            PROTECTED_ENTITIES.remove(id);
        }
    }

    public static void setHidden(UUID id, boolean hidden) {
        if (id == null) {
            return;
        }
        if (hidden) {
            HIDDEN_ENTITIES.add(id);
        } else {
            HIDDEN_ENTITIES.remove(id);
        }
    }

    public static boolean isProtected(UUID id) {
        return id != null && PROTECTED_ENTITIES.contains(id);
    }

    public static java.util.function.Predicate<Entity> clientHidden = entity -> false;
    public static java.util.function.Predicate<Entity> clientPerforming = entity -> false;

    public static boolean concealed(Entity entity) {
        return entity.getWorld().isClient ? clientHidden.test(entity) : isHidden(entity.getUuid());
    }

    public static boolean noSuffocation(Entity entity) {
        return concealed(entity) || (entity.getWorld().isClient
                ? clientPerforming.test(entity) : isProtected(entity.getUuid()));
    }

    public static boolean isHidden(UUID id) {
        return id != null && HIDDEN_ENTITIES.contains(id);
    }

    public static boolean isMaidBoundToAnyMachine(UUID maidId) {
        return isMaidBoundToOtherMachine(maidId, null);
    }

    public static boolean isMaidBoundToOtherMachine(UUID maidId, BlockPos excludePos) {
        if (maidId == null) {
            return false;
        }
        synchronized (ACTIVE) {
            for (MoleRouletteBlockEntity be : ACTIVE) {
                if (be == null || be.isRemoved() || !be.isRunning()) {
                    continue;
                }
                if (excludePos != null && excludePos.equals(be.getPos())) {
                    continue;
                }
                if (be.isMaidBound(maidId)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static MoleRouletteBlockEntity findNearbyWaitingMachine(ServerWorld world, BlockPos around, double radius) {
        if (world == null || around == null) {
            return null;
        }
        double bestSq = radius * radius;
        MoleRouletteBlockEntity best = null;
        Vec3d center = Vec3d.ofCenter(around);
        synchronized (LOADED) {
            for (MoleRouletteBlockEntity be : LOADED) {
                if (be == null || be.isRemoved() || be.getWorld() != world || be.isRunning()) {
                    continue;
                }
                double dSq = Vec3d.ofCenter(be.getPos()).squaredDistanceTo(center);
                if (dSq <= bestSq) {
                    bestSq = dSq;
                    best = be;
                }
            }
        }
        return best;
    }

    /**
     * Crash-safe cleanup on login: strips lingering silence tag if a server stopped mid-hide.
     */
    public static void cleanPlayerOnJoin(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        setProtected(player.getUuid(), false);
        setHidden(player.getUuid(), false);
        if (player.getCommandTags().contains(SILENT_TAG)) {
            player.removeScoreboardTag(SILENT_TAG);
            player.setSilent(false);
        }
    }

    public static void applySilent(Entity entity, boolean makeSilent) {
        if (entity == null) {
            return;
        }
        if (makeSilent) {
            if (!entity.isSilent()) {
                entity.setSilent(true);
                entity.addCommandTag(SILENT_TAG);
            }
        } else {
            if (entity.getCommandTags().contains(SILENT_TAG)) {
                entity.removeScoreboardTag(SILENT_TAG);
                entity.setSilent(false);
            }
        }
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        BallSportsServices.PLATFORM.registerC2S(MoleRouletteNet.C2S_ACTION, (server, player, buf) -> {
            final BlockPos pos = buf.readBlockPos();
            final byte action = buf.readByte();
            final int arg0 = buf.readByte(); // hole or slot or tail side
            final int arg1 = buf.readByte(); // targetHole for item use or tail flag
            server.execute(() -> handleAction(player, pos, action, arg0, arg1));
        });

        BallSportsServices.PLATFORM.registerC2S(MoleRouletteNet.C2S_SETTINGS, (server, player, buf) -> {
            final BlockPos pos = buf.readBlockPos();
            final byte op = buf.readByte();
            final int arg0 = buf.readByte();
            final int arg1 = buf.readByte();
            final boolean hasUuid = buf.readBoolean();
            final UUID targetUuid = hasUuid ? buf.readUuid() : null;
            server.execute(() -> handleSettingsAction(player, pos, op, arg0, arg1, targetUuid));
        });

        BallSportsServices.PLATFORM.registerServerPlayerJoin(MoleRouletteServer::cleanPlayerOnJoin);

        BallSportsServices.PLATFORM.registerServerPlayerDisconnect((server, player) -> {
            MoleHotbar.restore(player);
            UUID pid = player.getUuid();
            setProtected(pid, false);
            setHidden(pid, false);
            applySilent(player, false);
            synchronized (ACTIVE) {
                Iterator<MoleRouletteBlockEntity> it = new java.util.ArrayList<>(ACTIVE).iterator();
                while (it.hasNext()) {
                    MoleRouletteBlockEntity be = it.next();
                    if (be == null || be.isRemoved()) {
                        ACTIVE.remove(be);
                        continue;
                    }
                    if (be.hasParticipantOrWaiting(pid)) {
                        be.handleParticipantDisconnect(pid);
                    } else {
                        be.removeSpectator(pid, false);
                    }
                }
            }
        });

        BallSportsServices.PLATFORM.registerServerWorldUnload(world -> {
            synchronized (ACTIVE) {
                Iterator<MoleRouletteBlockEntity> it = new java.util.ArrayList<>(ACTIVE).iterator();
                while (it.hasNext()) {
                    MoleRouletteBlockEntity be = it.next();
                    if (be == null || be.isRemoved()) {
                        ACTIVE.remove(be);
                        continue;
                    }
                    if (be.getWorld() == world) {
                        be.abortMatch("message.ballsports.mole_roulette.aborted");
                        ACTIVE.remove(be);
                    }
                }
            }
            synchronized (LOADED) {
                LOADED.removeIf(be -> be == null || be.isRemoved() || be.getWorld() == world);
            }
        });

        BallSportsServices.PLATFORM.registerServerStopping(server -> {
            server.getPlayerManager().getPlayerList().forEach(MoleHotbar::restore);
            synchronized (ACTIVE) {
                for (MoleRouletteBlockEntity be : new java.util.ArrayList<>(ACTIVE)) {
                    if (be != null && !be.isRemoved()) {
                        be.abortMatch("message.ballsports.mole_roulette.aborted");
                    }
                }
                ACTIVE.clear();
            }
            synchronized (LOADED) {
                LOADED.clear();
            }
            PROTECTED_ENTITIES.clear();
            HIDDEN_ENTITIES.clear();
        });
    }

    private static void handleAction(ServerPlayerEntity player, BlockPos pos, byte action, int arg0, int arg1) {
        if (player == null || player.isSpectator() || player.isRemoved()) {
            return;
        }
        if (player.getWorld() == null || !player.getWorld().isChunkLoaded(pos)) {
            return;
        }
        if (player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 64.0) {
            return;
        }
        BlockEntity be = player.getWorld().getBlockEntity(pos);
        if (!(be instanceof MoleRouletteBlockEntity)) {
            return;
        }
        MoleRouletteBlockEntity machine = (MoleRouletteBlockEntity) be;
        switch (action) {
            case MoleRouletteNet.ACTION_JOIN_OR_START:
                machine.tryJoinOrStart(player);
                break;
            case MoleRouletteNet.ACTION_CYCLE_MODE:
                machine.cycleMode(player);
                break;
            case MoleRouletteNet.ACTION_LEAVE:
                machine.handleLeave(player);
                break;
            case MoleRouletteNet.ACTION_SELECT_HIDE:
                machine.handleSelectHide(player, arg0);
                break;
            case MoleRouletteNet.ACTION_CONFIRM_HIDE:
                machine.handleConfirmHide(player, arg0);
                break;
            case MoleRouletteNet.ACTION_ATTACK_HOLE:
                machine.handleAttackHole(player, arg0);
                break;
            case MoleRouletteNet.ACTION_TAIL:
                machine.reportTail(player, arg0, arg1);
                break;
            case MoleRouletteNet.ACTION_REQUEST_SETTINGS:
                machine.sendSettingsToPlayer(player, true);
                break;
            case MoleRouletteNet.ACTION_LEAVE_SPECTATE:
                machine.removeSpectator(player.getUuid(), true);
                break;
            case MoleRouletteNet.ACTION_AIM_HOLE:
                machine.handleAttackerAimHole(player, arg0);
                break;
            case MoleRouletteNet.ACTION_DISCARD:
            case MoleRouletteNet.ACTION_USE_ITEM:
                machine.handleUseItem(player, arg0, arg1, action == MoleRouletteNet.ACTION_DISCARD);
                break;
            default:
                break;
        }
    }

    private static void handleSettingsAction(ServerPlayerEntity player, BlockPos pos, byte op,
                                             int arg0, int arg1, UUID targetUuid) {
        if (player == null || player.isSpectator() || player.isRemoved()) {
            return;
        }
        if (player.getWorld() == null || !player.getWorld().isChunkLoaded(pos)) {
            return;
        }
        if (player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 64.0) {
            return;
        }
        BlockEntity be = player.getWorld().getBlockEntity(pos);
        if (!(be instanceof MoleRouletteBlockEntity)) {
            return;
        }
        MoleRouletteBlockEntity machine = (MoleRouletteBlockEntity) be;
        switch (op) {
            case MoleRouletteNet.SETTINGS_SET_MODE:
                machine.setModeFromSettings(player, MoleGameMode.byId(arg0));
                break;
            case MoleRouletteNet.SETTINGS_SET_DIFFICULTY:
                machine.setDifficultyFromSettings(player, arg0, MoleAiDifficulty.byId(arg1));
                break;
            case MoleRouletteNet.SETTINGS_SELECT_MAID:
                machine.selectMaidFromSettings(player, arg0, targetUuid);
                break;
            case MoleRouletteNet.SETTINGS_AUTO_SELECT_MAIDS:
                machine.autoSelectMaidsFromSettings(player);
                break;
            case MoleRouletteNet.SETTINGS_CLEAR_SEATS:
                machine.clearSeatsFromSettings(player);
                break;
            case MoleRouletteNet.SETTINGS_START_MATCH:
                machine.startFromSettings(player);
                break;
            case MoleRouletteNet.SETTINGS_FORCE_END:
                machine.forceEndBy(player);
                break;
            case MoleRouletteNet.SETTINGS_REFRESH:
                machine.sendSettingsToPlayer(player, false);
                break;
            case MoleRouletteNet.SETTINGS_SET_MAX_HP:
                machine.setMaxHpFromSettings(player, arg0);
                break;
            case MoleRouletteNet.SETTINGS_SET_SUPPLY_COUNT:
                machine.setSupplyCountFromSettings(player, arg0);
                break;
            default:
                break;
        }
    }
}
