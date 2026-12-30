package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityTicker;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * 5x3 multi-block Chinese 8-Ball table center block:
 * validates and places 14 surrounding placeholder blocks on placement,
 * tears down the entire footprint cleanly on break, and hosts BilliardsTableBlockEntity.
 */
public class BilliardsTableBlock extends BlockWithEntity {

	public static final MapCodec<BilliardsTableBlock> CODEC = createCodec(BilliardsTableBlock::new);
	public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
	private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

	public BilliardsTableBlock(Settings settings) {
		super(settings);
		this.setDefaultState(this.stateManager.getDefaultState().with(FACING, Direction.EAST));
	}

	@Override
	protected MapCodec<? extends BlockWithEntity> getCodec() {
		return CODEC;
	}

	@Override
	protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState rotate(BlockState state, BlockRotation rotation) {
		return state.with(FACING, rotation.rotate(state.get(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, BlockMirror mirror) {
		return state.rotate(mirror.getRotation(state.get(FACING)));
	}

	public static int halfSpanX(Direction facing) {
		return facing.getAxis() == Direction.Axis.X ? 2 : 1;
	}

	public static int halfSpanZ(Direction facing) {
		return facing.getAxis() == Direction.Axis.Z ? 2 : 1;
	}

	protected int getHalfSpanX(Direction facing) {
		return halfSpanX(facing);
	}

	protected int getHalfSpanZ(Direction facing) {
		return halfSpanZ(facing);
	}

	protected int getPartOffsetBase() {
		return 2;
	}

	protected Block getPartBlock() {
		return ModBlocks.BILLIARDS_TABLE_PART;
	}

	protected Item getTableItem() {
		return ModBlocks.BILLIARDS_TABLE_ITEM;
	}

	protected BlockState createPartState(Direction facing, int dx, int dz) {
		Block partBlock = getPartBlock();
		if (partBlock == null) {
			return null;
		}
		int base = getPartOffsetBase();
		return partBlock.getDefaultState()
				.with(BilliardsTablePartBlock.DX, dx + base)
				.with(BilliardsTablePartBlock.DZ, dz + base)
				.with(BilliardsTablePartBlock.FACING, facing);
	}

	@Override
	public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return BilliardsTableShapes.get(this instanceof SnookerTableBlock, state.get(FACING), 0, 0);
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return getOutlineShape(state, world, pos, context);
	}

	@Override
	public BlockRenderType getRenderType(BlockState state) {
		return BlockRenderType.INVISIBLE;
	}

	@Override
	public BlockState getPlacementState(ItemPlacementContext ctx) {
		World world = ctx.getWorld();
		BlockPos center = ctx.getBlockPos();
		Direction facing = ctx.getHorizontalPlayerFacing().rotateYClockwise();
		int hx = getHalfSpanX(facing);
		int hz = getHalfSpanZ(facing);
		for (int dx = -hx; dx <= hx; dx++) {
			for (int dz = -hz; dz <= hz; dz++) {
				BlockPos p = center.add(dx, 0, dz);
				if (!world.isChunkLoaded(p)) return null;
				if (!world.isInBuildLimit(p) || !world.getBlockState(p).isReplaceable()) {
					return null;
				}
			}
		}
		return this.getDefaultState().with(FACING, facing);
	}

	@Override
	public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
		super.onPlaced(world, pos, state, placer, itemStack);
		if (!world.isClient) {
			placeSurroundingParts(world, pos, state);
		}
	}

	public static void placeSurroundingParts(World world, BlockPos centerPos, BlockState centerState) {
		if (centerState == null || !(centerState.getBlock() instanceof BilliardsTableBlock)) {
			return;
		}
		BilliardsTableBlock tableBlock = (BilliardsTableBlock) centerState.getBlock();
		if (tableBlock.getPartBlock() == null) {
			return;
		}
		Direction facing = centerState.contains(FACING) ? centerState.get(FACING) : Direction.EAST;
		int hx = tableBlock.getHalfSpanX(facing);
		int hz = tableBlock.getHalfSpanZ(facing);
		for (int dx = -hx; dx <= hx; dx++) {
			for (int dz = -hz; dz <= hz; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos p = centerPos.add(dx, 0, dz);
				if (!world.isChunkLoaded(p)) continue;
				BlockState partState = tableBlock.createPartState(facing, dx, dz);
				if (partState != null) {
					world.setBlockState(p, partState, Block.NOTIFY_ALL);
				}
			}
		}
	}

	/**
	 * Re-stamps the table facing onto every footprint part. Part shapes are pure state lookups,
	 * so parts saved before FACING existed (default EAST) are corrected here on the main thread.
	 */
	public static void syncPartFacings(World world, BlockPos centerPos, BlockState centerState) {
		if (centerState == null || !(centerState.getBlock() instanceof BilliardsTableBlock)) {
			return;
		}
		BilliardsTableBlock tableBlock = (BilliardsTableBlock) centerState.getBlock();
		Direction facing = centerState.contains(FACING) ? centerState.get(FACING) : Direction.EAST;
		int hx = tableBlock.getHalfSpanX(facing);
		int hz = tableBlock.getHalfSpanZ(facing);
		for (int dx = -hx; dx <= hx; dx++) {
			for (int dz = -hz; dz <= hz; dz++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				BlockPos p = centerPos.add(dx, 0, dz);
				BlockState part = LoadedBlocks.stateIfLoaded(world, p);
				if (part == null) continue;
				BlockState synced = withPartFacing(part, facing);
				if (synced != part) {
					world.setBlockState(p, synced, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
				}
			}
		}
	}

	private static BlockState withPartFacing(BlockState part, Direction facing) {
		if (part.getBlock() instanceof BilliardsTablePartBlock) {
			return part.get(BilliardsTablePartBlock.FACING) == facing
					? part
					: part.with(BilliardsTablePartBlock.FACING, facing);
		}
		if (part.getBlock() instanceof SnookerTablePartBlock) {
			return part.get(SnookerTablePartBlock.FACING) == facing
					? part
					: part.with(SnookerTablePartBlock.FACING, facing);
		}
		return part;
	}

	@Override
	protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
		return handleInteraction(world, pos, player);
	}

	public static ActionResult handleInteraction(World world, BlockPos centerPos, PlayerEntity player) {
		if (player == null) {
			return ActionResult.PASS;
		}
		ItemStack held = player.getMainHandStack();
		if (player.isSneaking()) {
			if (world.isClient) {
				return ActionResult.SUCCESS;
			}
			if (!(player instanceof ServerPlayerEntity)) {
				return ActionResult.PASS;
			}
			ServerPlayerEntity serverPlayer = (ServerPlayerEntity) player;
			BlockEntity be = world.isChunkLoaded(centerPos) ? world.getBlockEntity(centerPos) : null;
			if (!(be instanceof BilliardsTableBlockEntity)) {
				return ActionResult.PASS;
			}
			BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) be;
			if (!table.tryResetRack(serverPlayer)) {
				serverPlayer.sendMessage(
						Text.translatable(table.isSeriesLocked() ? "message.ballsports.scoreboard.billiards_use_board"
								: "message.ballsports.billiards.racking").formatted(Formatting.YELLOW), true);
				return ActionResult.SUCCESS;
			}
			world.playSound(null, centerPos, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 0.85F, 1.1F);
			if (!table.isPractice()) {
				serverPlayer.sendMessage(
						Text.translatable("message.ballsports.billiards.racked").formatted(Formatting.GREEN), false);
			}
			return ActionResult.SUCCESS;
		}
		if (held.getItem() instanceof BilliardsCueItem) {
			return ActionResult.PASS;
		}
		if (world.isClient) {
			return ActionResult.SUCCESS;
		}
		if (!(player instanceof ServerPlayerEntity)) {
			return ActionResult.PASS;
		}
		ServerPlayerEntity serverPlayer = (ServerPlayerEntity) player;
		BlockEntity be = world.isChunkLoaded(centerPos) ? world.getBlockEntity(centerPos) : null;
		if (!(be instanceof BilliardsTableBlockEntity)) {
			return ActionResult.PASS;
		}
		BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) be;
		BilliardsNetwork.sendOpenSettings(serverPlayer, centerPos, table);
		return ActionResult.SUCCESS;
	}

	@Override
	public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
		if (!world.isClient) {
			clearSurroundingParts(world, pos, state);
		}
		return super.onBreak(world, pos, state, player);
	}

	@Override
	public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
		if (!state.isOf(newState.getBlock()) && !world.isClient) {
			BlockEntity be = LoadedBlocks.entity(world, pos);
			if (be instanceof BilliardsTableBlockEntity) {
				((BilliardsTableBlockEntity) be).onTableBroken();
			}
			clearSurroundingParts(world, pos, state);
		}
		super.onStateReplaced(state, world, pos, newState, moved);
	}

	static boolean isClearing() {
		return Boolean.TRUE.equals(CLEARING.get());
	}

	static void clearEntireTableFromPart(World world, BlockPos centerPos, BlockPos brokenPartPos, boolean dropItem) {
		clearEntireTableFromPart(world, centerPos, brokenPartPos, dropItem,
				2, ModBlocks.BILLIARDS_TABLE, ModBlocks.BILLIARDS_TABLE_PART, ModBlocks.BILLIARDS_TABLE_ITEM);
	}

	static void clearEntireTableFromPart(World world,
										 BlockPos centerPos,
										 BlockPos brokenPartPos,
										 boolean dropItem,
										 int maxRadius,
										 Block centerBlock,
										 Block partBlock,
										 Item dropItemTarget) {
		if (world.isClient || isClearing() || !world.isChunkLoaded(centerPos) || !world.getBlockState(centerPos).isOf(centerBlock)) {
			return;
		}
		CLEARING.set(Boolean.TRUE);
		try {
			// The part's replacement callback follows onBreak, even for creative players.
			if (!world.setBlockState(centerPos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS)) {
				return;
			}
			if (dropItem && dropItemTarget != null) {
				Block.dropStack(world, centerPos, new ItemStack(dropItemTarget));
			}
			for (int dx = -maxRadius; dx <= maxRadius; dx++) {
				for (int dz = -maxRadius; dz <= maxRadius; dz++) {
					BlockPos p = centerPos.add(dx, 0, dz);
					if (!world.isChunkLoaded(p)) continue;
					if (p.equals(brokenPartPos)) {
						continue;
					}
					BlockState st = world.getBlockState(p);
					if (belongsToTable(p, st, centerPos, partBlock)) {
						world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS);
					}
				}
			}
		} finally {
			CLEARING.set(Boolean.FALSE);
		}
	}

	private static boolean belongsToTable(BlockPos pos, BlockState state, BlockPos center, Block partBlock) {
		if (partBlock == null || !state.isOf(partBlock)) {
			return false;
		}
		BlockPos owner = partBlock == ModBlocks.SNOOKER_TABLE_PART
				? SnookerTablePartBlock.centerPosOf(pos, state)
				: BilliardsTablePartBlock.centerPosOf(pos, state);
		return center.equals(owner);
	}

	private void clearSurroundingParts(World world, BlockPos centerPos, BlockState state) {
		if (world.isClient || isClearing()) {
			return;
		}
		int maxRadius = getPartOffsetBase();
		Block partBlock = getPartBlock();
		CLEARING.set(Boolean.TRUE);
		try {
			for (int dx = -maxRadius; dx <= maxRadius; dx++) {
				for (int dz = -maxRadius; dz <= maxRadius; dz++) {
					if (dx == 0 && dz == 0) {
						continue;
					}
					BlockPos p = centerPos.add(dx, 0, dz);
					if (!world.isChunkLoaded(p)) continue;
					if (belongsToTable(p, world.getBlockState(p), centerPos, partBlock)) {
						world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS);
					}
				}
			}
		} finally {
			CLEARING.set(Boolean.FALSE);
		}
	}

	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return new BilliardsTableBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
		if (world.isClient) {
			return null;
		}
		return validateTicker(type, ModBlocks.BILLIARDS_TABLE_BLOCK_ENTITY, BilliardsTableBlockEntity::serverTick);
	}
}
