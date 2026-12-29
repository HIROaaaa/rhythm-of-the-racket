package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Collections;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Server-side coordination, C2S packet validation, disconnect cleanup, and
 * soft-dependency maid bridge for Whac-A-Mole machines.
 */
public final class WhacAMoleServer {
    public interface MaidBridge {
        Entity findAvailableMaid(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester);
        int getMaidDifficulty(Entity maid);
        boolean isMaidEntity(Entity entity);
        boolean isMaidValidForGame(Entity maid);
        void onMaidPrepare(Entity maid, Vec3d standPos, Vec3d lookTarget);
        void onMaidMoveToward(Entity maid, Vec3d standPos);
        void onMaidStopMove(Entity maid);
        void onMaidSwingArm(Entity maid);
        void onMaidRelease(Entity maid);
        default boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos machinePos, ServerPlayerEntity requester) {
            return false;
        }
    }

    public static MaidBridge maidBridge = new MaidBridge() {
        @Override public Entity findAvailableMaid(ServerWorld world, BlockPos pos, ServerPlayerEntity req) { return null; }
        @Override public int getMaidDifficulty(Entity maid) { return 2; }
        @Override public boolean isMaidEntity(Entity entity) { return false; }
        @Override public boolean isMaidValidForGame(Entity maid) { return false; }
        @Override public void onMaidPrepare(Entity maid, Vec3d standPos, Vec3d lookTarget) {}
        @Override public void onMaidMoveToward(Entity maid, Vec3d standPos) {}
        @Override public void onMaidStopMove(Entity maid) {}
        @Override public void onMaidSwingArm(Entity maid) {}
        @Override public void onMaidRelease(Entity maid) {}
    };

    private static final Set<WhacAMoleMachineBlockEntity> ACTIVE = Collections.newSetFromMap(
            new WeakHashMap<WhacAMoleMachineBlockEntity, Boolean>());
    private static boolean registered = false;

    private WhacAMoleServer() {
    }

    public static void track(WhacAMoleMachineBlockEntity be) {
        if (be != null && !be.isRemoved()) {
            synchronized (ACTIVE) {
                ACTIVE.add(be);
            }
        }
    }

    public static void untrack(WhacAMoleMachineBlockEntity be) {
        if (be != null) {
            synchronized (ACTIVE) {
                ACTIVE.remove(be);
            }
        }
    }

    public static boolean isMaidBoundToAnyMachine(UUID maidId) {
        if (maidId == null) {
            return false;
        }
        synchronized (ACTIVE) {
            for (WhacAMoleMachineBlockEntity be : ACTIVE) {
                if (be != null && !be.isRemoved() && be.isRunning() && maidId.equals(be.getMaidId())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static WhacAMoleMachineBlockEntity findMachineForMaid(ServerWorld world, UUID maidId) {
        if (world == null || maidId == null) {
            return null;
        }
        synchronized (ACTIVE) {
            for (WhacAMoleMachineBlockEntity be : ACTIVE) {
                if (be != null && !be.isRemoved() && be.getWorld() == world
                        && be.isRunning() && maidId.equals(be.getMaidId())) {
                    return be;
                }
            }
        }
        return null;
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        BallSportsServices.PLATFORM.registerC2S(WhacAMoleNet.C2S_ACTION, (server, player, buf) -> {
            final BlockPos pos = buf.readBlockPos();
            final int holeIndex = buf.readByte();
            final int action = buf.readByte();
            final boolean goldHint = buf.readBoolean();
            server.execute(() -> handleAction(player, pos, holeIndex, action, goldHint));
        });

        BallSportsServices.PLATFORM.registerServerPlayerDisconnect((server, player) -> {
            UUID pid = player.getUuid();
            java.util.List<WhacAMoleMachineBlockEntity> snapshot;
            synchronized (ACTIVE) {
                snapshot = new java.util.ArrayList<WhacAMoleMachineBlockEntity>(ACTIVE);
            }
            for (int i = 0; i < snapshot.size(); i++) {
                WhacAMoleMachineBlockEntity be = snapshot.get(i);
                if (be == null || be.isRemoved()) {
                    untrack(be);
                    continue;
                }
                if (be.hasParticipant(pid)) {
                    be.handleParticipantDisconnect(pid);
                }
            }
        });

        BallSportsServices.PLATFORM.registerServerWorldUnload(world -> {
            java.util.List<WhacAMoleMachineBlockEntity> snapshot;
            synchronized (ACTIVE) {
                snapshot = new java.util.ArrayList<WhacAMoleMachineBlockEntity>(ACTIVE);
            }
            for (int i = 0; i < snapshot.size(); i++) {
                WhacAMoleMachineBlockEntity be = snapshot.get(i);
                if (be == null || be.isRemoved() || be.getWorld() == world) {
                    if (be != null && be.getWorld() == world && be.isRunning()) {
                        be.abortGame(null);
                    }
                    untrack(be);
                }
            }
        });

        BallSportsServices.PLATFORM.registerServerStopping(server -> {
            java.util.List<WhacAMoleMachineBlockEntity> snapshot;
            synchronized (ACTIVE) {
                snapshot = new java.util.ArrayList<WhacAMoleMachineBlockEntity>(ACTIVE);
                ACTIVE.clear();
            }
            for (int i = 0; i < snapshot.size(); i++) {
                WhacAMoleMachineBlockEntity be = snapshot.get(i);
                if (be != null && !be.isRemoved() && be.isRunning()) {
                    be.abortGame(null);
                }
            }
        });
    }

    private static void handleAction(ServerPlayerEntity player, BlockPos pos, int holeIndex, int action, boolean goldHint) {
        if (player == null || player.isSpectator() || player.isRemoved()) {
            return;
        }
        if (player.getWorld() == null || !player.getWorld().isChunkLoaded(pos)) {
            return;
        }
        double distSq = player.squaredDistanceTo(Vec3d.ofCenter(pos));
        if (distSq > 36.0) {
            return;
        }
        BlockEntity be = player.getWorld().getBlockEntity(pos);
        if (!(be instanceof WhacAMoleMachineBlockEntity)) {
            return;
        }
        WhacAMoleMachineBlockEntity machine = (WhacAMoleMachineBlockEntity) be;
        boolean holdingGold = ToyHammerItem.isGoldenHammer(player.getMainHandStack())
                || ToyHammerItem.isGoldenHammer(player.getOffHandStack());

        if (action == WhacAMoleNet.ACTION_CYCLE_MODE) {
            machine.cycleMode(player);
            return;
        }
        if (action == WhacAMoleNet.ACTION_STOP) {
            if (machine.hasParticipant(player.getUuid())) {
                machine.abortGame("message.ballsports.whac.aborted");
            }
            return;
        }
        if (!machine.isRunning()) {
            machine.tryStartGame(player);
            return;
        }
        // Server authoritatively checks actual held item rather than trusting goldHint.
        boolean useGold = holdingGold && (goldHint || holdingGold);
        machine.handlePlayerWhack(player, holeIndex, useGold);
        player.swingHand(Hand.MAIN_HAND, true);
    }
}
