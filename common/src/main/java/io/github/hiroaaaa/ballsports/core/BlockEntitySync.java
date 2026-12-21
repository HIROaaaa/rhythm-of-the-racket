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
        java.util.List<ServerPlayerEntity> players = world.getChunkManager().threadedAnvilChunkStorage
                .getPlayersWatchingChunk(new ChunkPos(entity.getPos()), false);
        if (players.isEmpty()) return;
        net.minecraft.network.packet.Packet<net.minecraft.network.listener.ClientPlayPacketListener> packet = entity.toUpdatePacket();
        if (packet != null) {
            for (ServerPlayerEntity player : players) player.networkHandler.sendPacket(packet);
        }
    }
}
