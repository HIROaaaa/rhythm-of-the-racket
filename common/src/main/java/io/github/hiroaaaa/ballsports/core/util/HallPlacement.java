package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.PaneBlock;
import net.minecraft.block.WallBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

public final class HallPlacement {
	private final ServerWorld world;
	private final int flags;
	private final List<BlockPos> connections = new ArrayList<>();

	public HallPlacement(ServerWorld world, int flags) {
		this.world = world;
		this.flags = flags;
	}

	public void set(BlockPos pos, BlockState state) {
		if (!StructureBuilderHelper.setBlockIfBreakable(world, pos, state, flags)) {
			return;
		}
		if (needsConnections(state)) {
			connections.add(pos.toImmutable());
		}
	}

	private static boolean needsConnections(BlockState state) {
		Block block = state.getBlock();
		return block instanceof PaneBlock || block instanceof FenceBlock || block instanceof WallBlock;
	}

	public void finish() {
		// Default states bypass placement context. Resolve each surviving block against the completed hall.
		for (BlockPos pos : connections) {
			if (!LoadedArea.loaded(world, new net.minecraft.util.math.Box(pos).expand(1, 0, 1))) continue;
			BlockState state = world.getBlockState(pos);
			if (needsConnections(state)) {
				BlockState connected = Block.postProcessState(state, world, pos);
				if (state != connected) {
					world.setBlockState(pos, connected, Block.NOTIFY_ALL);
				}
			}
		}
	}
}
