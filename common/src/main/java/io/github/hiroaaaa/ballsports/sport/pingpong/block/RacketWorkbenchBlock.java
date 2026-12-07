package io.github.hiroaaaa.ballsports.sport.pingpong.block;

import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchScreenHandler;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.screen.ScreenHandlerContext;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * Racket Workbench block for assembling blades and rubbers into dual-sided custom paddles
 * and swapping forehand/backhand rubbers with live physics preview.
 */
public class RacketWorkbenchBlock extends Block {

	public static final MapCodec<RacketWorkbenchBlock> CODEC = createCodec(RacketWorkbenchBlock::new);
	public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
	private static final Text TITLE = Text.translatable("container.ballsports.racket_workbench");

	public RacketWorkbenchBlock(Settings settings) {
		super(settings);
		this.setDefaultState(this.stateManager.getDefaultState().with(FACING, Direction.NORTH));
	}

	@Override
	protected MapCodec<? extends Block> getCodec() {
		return CODEC;
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getPlacementState(ItemPlacementContext ctx) {
		return this.getDefaultState().with(FACING, ctx.getHorizontalPlayerFacing().getOpposite());
	}

	@Override
	public BlockState rotate(BlockState state, BlockRotation rotation) {
		return state.with(FACING, rotation.rotate(state.get(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, BlockMirror mirror) {
		return state.rotate(mirror.getRotation(state.get(FACING)));
	}

	@Override
	protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player,
								 BlockHitResult hit) {
		if (!world.isClient && player instanceof ServerPlayerEntity) {
			ServerPlayerEntity serverPlayer = (ServerPlayerEntity) player;
			BallSportsServices.PLATFORM.openExtendedScreen(
					serverPlayer,
					new SimpleNamedScreenHandlerFactory(
							(syncId, inv, p) -> new RacketWorkbenchScreenHandler(
									syncId, inv, ScreenHandlerContext.create(world, pos)),
							TITLE),
					buf -> buf.writeBlockPos(pos));
		}
		return ActionResult.success(world.isClient);
	}
}
