package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.WorldView;

/** For optional probes only. Placement and structural validation must fail closed. */
public final class LoadedBlocks {
    private LoadedBlocks() {}

    public static void set(net.minecraft.world.World world, BlockPos pos, BlockState state, int flags) {
        if (world.isChunkLoaded(pos)) world.setBlockState(pos, state, flags);
    }

    public static net.minecraft.block.entity.BlockEntity entity(net.minecraft.world.World world, BlockPos pos) {
        return world != null && pos != null && world.isChunkLoaded(pos) ? world.getBlockEntity(pos) : null;
    }

    public static BlockState stateOrAir(WorldView world, BlockPos pos) {
        BlockState state = stateIfLoaded(world, pos);
        return state != null ? state : Blocks.AIR.getDefaultState();
    }

    public static BlockState stateIfLoaded(WorldView world, BlockPos pos) {
        return stateIfLoaded(world, pos, world.isChunkLoaded(pos));
    }

    public static BlockState stateIfLoaded(BlockView world, BlockPos pos, boolean loaded) {
        return loaded ? world.getBlockState(pos) : null;
    }
}
