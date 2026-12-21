package io.github.hiroaaaa.ballsports.core;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

public final class BlockEntitySync {
    private BlockEntitySync() {}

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
