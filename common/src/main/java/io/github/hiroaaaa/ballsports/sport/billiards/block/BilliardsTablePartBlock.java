package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * Outer placeholder blocks for the 5x3 Billiards Table footprint.
 * Delegates interaction and linked teardown back to the center anchor block.
 */
public class BilliardsTablePartBlock extends Block {

	public static final IntProperty DX = IntProperty.of("dx", 0, 4);
	public static final IntProperty DZ = IntProperty.of("dz", 0, 4);

	public BilliardsTablePartBlock(Settings settings) {
		super(settings.dynamicBounds());
		this.setDefaultState(this.stateManager.getDefaultState().with(DX, 2).with(DZ, 2));
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		builder.add(DX, DZ);
	}

	@Override
	public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		BlockPos center = centerPosOf(pos, state);
		BlockState centerState = world.getBlockState(center);
		if (!(centerState.getBlock() instanceof BilliardsTableBlock)) {
			return VoxelShapes.empty();
		}
		return BilliardsTableShapes.get(false, centerState.get(BilliardsTableBlock.FACING),
				pos.getX() - center.getX(), pos.getZ() - center.getZ());
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return getOutlineShape(state, world, pos, context);
	}

	@Override
	public BlockRenderType getRenderType(BlockState state) {
		return BlockRenderType.INVISIBLE;
	}

	public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
		int offsetX = state.get(DX) - 2;
		int offsetZ = state.get(DZ) - 2;
		return partPos.add(-offsetX, 0, -offsetZ);
	}

	@Override
	public ItemStack getPickStack(BlockView world, BlockPos pos, BlockState state) {
		return ModBlocks.BILLIARDS_TABLE_ITEM != null
				? new ItemStack(ModBlocks.BILLIARDS_TABLE_ITEM)
				: ItemStack.EMPTY;
	}

	@Override
	public ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		if (hand != Hand.MAIN_HAND) {
			return ActionResult.PASS;
		}
		return BilliardsTableBlock.handleInteraction(world, centerPosOf(pos, state), player);
	}

	@Override
	public void onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
		if (!world.isClient && !BilliardsTableBlock.isClearing()) {
			BlockPos center = centerPosOf(pos, state);
			boolean drop = player != null && !player.isCreative();
			BilliardsTableBlock.clearEntireTableFromPart(world, center, pos, drop);
		}
		super.onBreak(world, pos, state, player);
	}

	@Override
	public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
		if (!state.isOf(newState.getBlock()) && !world.isClient && !BilliardsTableBlock.isClearing()) {
			BlockPos center = centerPosOf(pos, state);
			BilliardsTableBlock.clearEntireTableFromPart(world, center, pos, true);
		}
		super.onStateReplaced(state, world, pos, newState, moved);
	}
}
