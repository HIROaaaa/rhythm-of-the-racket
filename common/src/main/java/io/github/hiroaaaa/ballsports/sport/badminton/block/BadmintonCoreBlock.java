package io.github.hiroaaaa.ballsports.sport.badminton.block;

import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * 羽毛球场中心核心锚点方块（位于 u=12, v=6）：区块加载时自动重注册场地边界。
 */
public class BadmintonCoreBlock extends BadmintonCourtBlock {

	public BadmintonCoreBlock(Settings settings) {
		super(settings);
	}

	@Override
	public void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify) {
		super.onBlockAdded(state, world, pos, oldState, notify);
		if (!world.isClient && state.contains(ALONG_X)) {
			BadmintonCourtGeometry.registerCourt(world, createSpec(pos, state.get(ALONG_X)));
		}
	}

	@Override
	public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
		if (!world.isClient && !state.isOf(newState.getBlock())) {
			BadmintonCourtGeometry.unregisterCourt(world, pos);
			io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.notifyVenueBroken(
					world, net.minecraft.util.math.Vec3d.ofCenter(pos), 24.0);
		}
		super.onStateReplaced(state, world, pos, newState, moved);
	}
}
