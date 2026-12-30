package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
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
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * 3x3 multi-block Chinese Chess table center block with walnut wood pedestal,
 * embedded yellow wooden board, and two opposing rideable seats.
 */
public class XiangqiTableBlock extends BlockWithEntity {

    public static final MapCodec<XiangqiTableBlock> CODEC = createCodec(XiangqiTableBlock::new);
    public static final VoxelShape TABLE_SHAPE = VoxelShapes.union(
            Block.createCuboidShape(3.0, 0.0, 3.0, 13.0, 6.40, 13.0),
            Block.createCuboidShape(0.0, 6.40, 0.0, 16.0, 8.32, 16.0)
    );
    private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public XiangqiTableBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.stateManager.getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(Properties.HORIZONTAL_FACING);
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return TABLE_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return TABLE_SHAPE;
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        World world = ctx.getWorld();
        BlockPos center = ctx.getBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos p = center.add(dx, 0, dz);
                if (!world.isChunkLoaded(p)) return null;
                if (!world.isInBuildLimit(p) || !world.getWorldBorder().contains(p) || !world.getBlockState(p).isReplaceable()) {
                    return null;
                }
            }
        }
        return this.getDefaultState().with(Properties.HORIZONTAL_FACING, ctx.getHorizontalPlayerFacing());
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.onPlaced(world, pos, state, placer, itemStack);
        if (!world.isClient) {
            placeParts(world, pos);
        }
    }

    public static void placeParts(World world, BlockPos pos) {
        Block partBlock = ModBlocks.XIANGQI_TABLE_PART;
        if (partBlock == null) {
            return;
        }
        if (!world.isChunkLoaded(pos)) return;
        BlockState centerState = world.getBlockState(pos);
        Direction facing = centerState.contains(Properties.HORIZONTAL_FACING)
                ? centerState.get(Properties.HORIZONTAL_FACING) : Direction.SOUTH;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = pos.add(dx, 0, dz);
                if (!world.isChunkLoaded(p) || !world.getBlockState(p).isReplaceable()) {
                    continue;
                }
                BlockState partState = partBlock.getDefaultState()
                        .with(XiangqiTablePartBlock.DX, dx + 1)
                        .with(XiangqiTablePartBlock.DZ, dz + 1)
                        .with(XiangqiTablePartBlock.FACING, facing);
                world.setBlockState(p, partState, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            }
        }
    }

    /**
     * Re-stamps the table facing onto every footprint part, repairing saves written before the
     * part state carried FACING (default SOUTH). Runs on the main thread.
     */
    public static void syncPartFacings(World world, BlockPos pos, BlockState centerState) {
        if (centerState == null || !(centerState.getBlock() instanceof XiangqiTableBlock)) {
            return;
        }
        Direction facing = centerState.contains(Properties.HORIZONTAL_FACING)
                ? centerState.get(Properties.HORIZONTAL_FACING) : Direction.SOUTH;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = pos.add(dx, 0, dz);
                if (!world.isChunkLoaded(p)) {
                    continue;
                }
                BlockState part = world.getBlockState(p);
                if (!(part.getBlock() instanceof XiangqiTablePartBlock)) {
                    continue;
                }
                if (part.get(XiangqiTablePartBlock.FACING) == facing) {
                    continue;
                }
                world.setBlockState(p, part.with(XiangqiTablePartBlock.FACING, facing), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            }
        }
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        return handleInteraction(world, pos, player, hit.getPos(), -1);
    }

    public static ActionResult handleInteraction(World world, BlockPos centerPos, PlayerEntity player, Vec3d hitPos) {
        return handleInteraction(world, centerPos, player, hitPos, -1);
    }

    public static ActionResult handleInteraction(World world,
                                               BlockPos centerPos,
                                               PlayerEntity player,
                                               Vec3d hitPos,
                                               int clickedSeat) {
        if (world == null || player == null) {
            return ActionResult.PASS;
        }
        BlockEntity be = world.isChunkLoaded(centerPos) ? world.getBlockEntity(centerPos) : null;
        if (!(be instanceof XiangqiTableBlockEntity)) {
            return ActionResult.PASS;
        }
        XiangqiTableBlockEntity table = (XiangqiTableBlockEntity) be;
        if (player.isSneaking() && player.getMainHandStack().isEmpty()) {
            if (world.isClient && XiangqiTableBlockEntity.openSettings != null) {
                XiangqiTableBlockEntity.openSettings.accept(table);
            }
            return ActionResult.SUCCESS;
        }
        if (table.seatOf(player.getUuid()) < 0 && table.allMaids()) {
            if (world.isClient && XiangqiTableBlockEntity.openGame != null) {
                XiangqiTableBlockEntity.openGame.accept(table);
            }
            return ActionResult.SUCCESS;
        }
        if (!world.isClient && player instanceof ServerPlayerEntity) {
            table.join((ServerPlayerEntity) player, hitPos, clickedSeat);
        }
        return ActionResult.SUCCESS;
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClient && !state.isOf(newState.getBlock())) {
            BlockEntity be = LoadedBlocks.entity(world, pos);
            if (be instanceof XiangqiTableBlockEntity) {
                ((XiangqiTableBlockEntity) be).broken();
            }
            io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.removeTableSeats(world, pos);
            clearSurroundingParts(world, pos);
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    static boolean isClearing() {
        return Boolean.TRUE.equals(CLEARING.get());
    }

    static void clearEntireTableFromPart(World world, BlockPos centerPos, BlockPos brokenPartPos, boolean dropItem) {
        if (world.isClient || isClearing() || !world.isChunkLoaded(centerPos) || !world.getBlockState(centerPos).isOf(ModBlocks.XIANGQI_TABLE)) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            if (!world.setBlockState(centerPos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS)) {
                return;
            }
            if (dropItem && ModBlocks.XIANGQI_TABLE_ITEM != null) {
                Block.dropStack(world, centerPos, new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM));
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = centerPos.add(dx, 0, dz);
                    if (!world.isChunkLoaded(p)) continue;
                    if (p.equals(brokenPartPos)) {
                        continue;
                    }
                    BlockState st = world.getBlockState(p);
                    if (st.isOf(ModBlocks.XIANGQI_TABLE_PART)
                            && XiangqiTablePartBlock.centerPosOf(p, st).equals(centerPos)) {
                        world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS);
                    }
                }
            }
        } finally {
            CLEARING.set(Boolean.FALSE);
        }
    }

    private static void clearSurroundingParts(World world, BlockPos centerPos) {
        if (world.isClient || isClearing()) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos p = centerPos.add(dx, 0, dz);
                    if (!world.isChunkLoaded(p)) continue;
                    BlockState part = world.getBlockState(p);
                    if (part.isOf(ModBlocks.XIANGQI_TABLE_PART)
                            && XiangqiTablePartBlock.centerPosOf(p, part).equals(centerPos)) {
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
        return new XiangqiTableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        if (world.isClient) {
            return null;
        }
        return validateTicker(type, ModBlocks.XIANGQI_TABLE_BLOCK_ENTITY, XiangqiTableBlockEntity::serverTick);
    }
}
