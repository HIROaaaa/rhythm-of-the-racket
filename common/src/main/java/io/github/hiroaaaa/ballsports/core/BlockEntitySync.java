package io.github.hiroaaaa.ballsports.core;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class BlockEntitySync {
    private BlockEntitySync() {}

    /** Block effects are only useful to clients tracking the block's chunk. */
    public static List<ServerPlayerEntity> nearby(ServerWorld world, BlockPos pos, double rangeSq, UUID exclude) {
        List<ServerPlayerEntity> watching = world.getChunkManager().chunkLoadingManager
                .getPlayersWatchingChunk(new ChunkPos(pos));
        if (watching.isEmpty()) return watching;
        List<ServerPlayerEntity> nearby = new ArrayList<>(watching.size());
        for (ServerPlayerEntity player : watching) {
            if (player.isDisconnected() || (exclude != null && exclude.equals(player.getUuid()))) continue;
            if (player.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= rangeSq) {
                nearby.add(player);
            }
        }
        return nearby;
    }

    /** Share one client snapshot among trackers without notifying block models or neighbors. */
    public static void send(BlockEntity entity) {
        if (!(entity.getWorld() instanceof ServerWorld)) return;
        ServerWorld world = (ServerWorld) entity.getWorld();
        java.util.List<ServerPlayerEntity> players = world.getChunkManager().chunkLoadingManager
                .getPlayersWatchingChunk(new ChunkPos(entity.getPos()));
        if (players.isEmpty()) return;
        net.minecraft.network.packet.Packet<net.minecraft.network.listener.ClientPlayPacketListener> packet = entity.toUpdatePacket();
        if (packet != null) {
            for (ServerPlayerEntity player : players) {
                net.minecraft.server.network.ServerCommonNetworkHandler connection = player.networkHandler;
                connection.send(packet, null);
            }
        }
    }
}
