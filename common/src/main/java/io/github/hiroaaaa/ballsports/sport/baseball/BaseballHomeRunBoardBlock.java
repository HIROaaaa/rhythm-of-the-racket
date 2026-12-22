package io.github.hiroaaaa.ballsports.sport.baseball;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

public final class BaseballHomeRunBoardBlock extends Block {
	public BaseballHomeRunBoardBlock(Settings settings) {
		super(settings);
		setDefaultState(getDefaultState().with(Properties.LIT, false));
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		builder.add(Properties.LIT);
	}

	public static void flash(ServerWorld world, BlockPos pos) {
		for (BlockPos p : BlockPos.iterate(pos.add(-2,-1,-2), pos.add(2,1,2))) {
			if (!world.isChunkLoaded(p)) continue;
			BlockState state = world.getBlockState(p);
			if (!state.isOf(Baseball.BOARD)) continue;
			world.setBlockState(p, state.with(Properties.LIT, true), Block.NOTIFY_LISTENERS);
			world.scheduleBlockTick(p.toImmutable(), Baseball.BOARD, 20);
		}
	}

	@Override
	protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
		if (world.isChunkLoaded(pos)) world.setBlockState(pos, state.with(Properties.LIT, false), Block.NOTIFY_LISTENERS);
	}
}
