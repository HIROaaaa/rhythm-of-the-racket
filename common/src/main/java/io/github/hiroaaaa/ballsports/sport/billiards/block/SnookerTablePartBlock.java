package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * Outer placeholder blocks for the 7x5 Snooker Table footprint.
 * Delegates interaction and linked teardown back to the center Snooker table block.
 *
 * <p>Like the pool table parts, the slice shape is resolved from DX/DZ + FACING on the part
 * state itself, so light and shape queries never touch the anchor block off-thread.
 */
public class SnookerTablePartBlock extends Block {

	public static final IntProperty DX = IntProperty.of("dx", 0, 6);
	public static final IntProperty DZ = IntProperty.of("dz", 0, 6);
	public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;

	public SnookerTablePartBlock(Settings settings) {
		super(settings.dynamicBounds());
		this.setDefaultState(this.stateManager.getDefaultState()
				.with(DX, 3).with(DZ, 3).with(FACING, Direction.EAST));
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		builder.add(DX, DZ, FACING);
	}

	/** Pure state lookup: the table facing is part of the block state. */
	public static VoxelShape shapeFor(BlockState state) {
		return BilliardsTableShapes.get(true, state.get(FACING), state.get(DX) - 3, state.get(DZ) - 3);
	}

	@Override
	public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return shapeFor(state);
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return shapeFor(state);
	}

	@Override
	public BlockRenderType getRenderType(BlockState state) {
		return BlockRenderType.INVISIBLE;
	}

	public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
		int offsetX = state.get(DX) - 3;
		int offsetZ = state.get(DZ) - 3;
		return partPos.add(-offsetX, 0, -offsetZ);
	}

	@Override
	public ItemStack getPickStack(BlockView world, BlockPos pos, BlockState state) {
		return ModBlocks.SNOOKER_TABLE_ITEM != null
				? new ItemStack(ModBlocks.SNOOKER_TABLE_ITEM)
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
			BilliardsTableBlock.clearEntireTableFromPart(world, center, pos, drop,
					3, ModBlocks.SNOOKER_TABLE, ModBlocks.SNOOKER_TABLE_PART, ModBlocks.SNOOKER_TABLE_ITEM);
		}
		super.onBreak(world, pos, state, player);
	}

	@Override
	public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
		if (!state.isOf(newState.getBlock()) && !world.isClient && !BilliardsTableBlock.isClearing()) {
			BlockPos center = centerPosOf(pos, state);
			BilliardsTableBlock.clearEntireTableFromPart(world, center, pos, true,
					3, ModBlocks.SNOOKER_TABLE, ModBlocks.SNOOKER_TABLE_PART, ModBlocks.SNOOKER_TABLE_ITEM);
		}
		super.onStateReplaced(state, world, pos, newState, moved);
	}
}
