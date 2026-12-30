package io.github.hiroaaaa.ballsports.core.util;

import io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTablePartBlock;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public final class SeatSpace {
    public static final String BLOCKED = "message.ballsports.maid_seat_blocked";

    private SeatSpace() {}

    public static boolean clear(Entity rider, BlockPos center, Vec3d anchor) {
        World world = rider.getWorld();
        Box body = rider.getBoundingBox().offset(anchor.subtract(rider.getPos())).stretch(0, -0.125, 0);
        for (BlockPos at : BlockPos.iterate(BlockPos.ofFloored(body.minX, body.minY, body.minZ),
                                           BlockPos.ofFloored(body.maxX, body.maxY, body.maxZ))) {
            if (!world.isChunkLoaded(at) || !world.getWorldBorder().contains(at)) return false;
            BlockState state = world.getBlockState(at);
            if (center.equals(at)
                    || state.getBlock() instanceof CardTablePartBlock && center.equals(CardTablePartBlock.centerPosOf(at, state))
                    || state.getBlock() instanceof MahjongTablePartBlock && center.equals(MahjongTablePartBlock.centerPosOf(at, state))
                    || state.getBlock() instanceof XiangqiTablePartBlock && center.equals(XiangqiTablePartBlock.centerPosOf(at, state))) continue;
            for (Box box : state.getCollisionShape(world, at).getBoundingBoxes()) {
                if (body.intersects(box.offset(at))) return false;
            }
        }
        return true;
    }

    public static void blocked(ServerWorld world, BlockPos center, Entity rider) {
        world.getPlayers().forEach(player -> {
            if (player.squaredDistanceTo(Vec3d.ofCenter(center)) <= 256)
                player.sendMessage(Text.translatable(BLOCKED), true);
        });
        com.mojang.logging.LogUtils.getLogger().warn("Maid seat unavailable at {}", center);
        if (rider == null || rider.hasVehicle() || LoadedArea.space(world, rider, rider.getBoundingBox())) return;
        Vec3d best = null;
        double distance = Double.MAX_VALUE;
        for (BlockPos at : BlockPos.iterateOutwards(rider.getBlockPos(), 3, 2, 3)) {
            if (!world.isChunkLoaded(at) || !world.getWorldBorder().contains(at)
                    || !world.getBlockState(at.down()).isSolidBlock(world, at.down()) || !world.getFluidState(at).isEmpty()) continue;
            Vec3d dest = Vec3d.ofBottomCenter(at);
            if (rider.squaredDistanceTo(dest) < distance && LoadedArea.space(world, rider,
                    rider.getBoundingBox().offset(dest.subtract(rider.getPos())))) {
                best = dest;
                distance = rider.squaredDistanceTo(dest);
            }
        }
        if (best != null) rider.refreshPositionAndAngles(best.x, best.y, best.z, rider.getYaw(), rider.getPitch());
    }
}
