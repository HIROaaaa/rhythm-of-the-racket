package io.github.hiroaaaa.ballsports.card;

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
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

public class CardTableBlock extends BlockWithEntity {

    public static final MapCodec<CardTableBlock> CODEC = createCodec(CardTableBlock::new);
    private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** Seat layout mirrored onto the block state so shape queries never read the block entity. */
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    public static final EnumProperty<CardLayout> LAYOUT = EnumProperty.of("layout", CardLayout.class);
    public static final IntProperty SEATS = IntProperty.of("seats", 2, 8);

    public CardTableBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.stateManager.getDefaultState()
                .with(FACING, Direction.NORTH)
                .with(LAYOUT, CardLayout.SQUARE)
                .with(SEATS, 4));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, LAYOUT, SEATS);
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return CardShapes.forState(state, 0, 0);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return CardShapes.forState(state, 0, 0);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        World world = ctx.getWorld();
        BlockPos center = ctx.getBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos p = center.add(dx, 0, dz);
                if (!world.isChunkLoaded(p)) return null;
                if (!world.isInBuildLimit(p) || !world.getWorldBorder().contains(p) || !world.getBlockState(p).isAir()) {
                    return null;
                }
            }
        }
        return getDefaultState().with(FACING, ctx.getHorizontalPlayerFacing());
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.onPlaced(world, pos, state, placer, itemStack);
        if (world.isClient) {
            return;
        }
        placeParts(world, pos);
    }

    static void placeParts(World world, BlockPos pos) {
        if (!world.isChunkLoaded(pos)) return;
        BlockState center = world.getBlockState(pos);
        if (!(center.getBlock() instanceof CardTableBlock)) {
            return;
        }
        applyParts(world, pos, center.get(FACING), center.get(LAYOUT), center.get(SEATS));
    }

    /**
     * Mirrors the live seat layout onto the center state and every footprint part. Shape queries
     * are pure state lookups, so legacy saves (whose parts carry the default layout) are repaired
     * here on the main thread instead of being probed from chunk workers.
     */
    static void syncShapeState(World world, BlockPos pos, CardTableBlockEntity table) {
        if (!world.isChunkLoaded(pos)) return;
        BlockState center = world.getBlockState(pos);
        if (!(center.getBlock() instanceof CardTableBlock)) {
            return;
        }
        CardLayout layout = table.rules.layout();
        int seats = table.rules.seats();
        BlockState synced = center.with(LAYOUT, layout).with(SEATS, seats);
        if (synced != center) {
            world.setBlockState(pos, synced, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        }
        applyParts(world, pos, center.get(FACING), layout, seats);
    }

    private static void applyParts(World world, BlockPos pos, Direction front, CardLayout layout, int seats) {
        Block partBlock = ModBlocks.CARD_TABLE_PART;
        if (partBlock == null) {
            return;
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = pos.add(dx, 0, dz);
                if (!world.isChunkLoaded(p)) continue;
                BlockState existing = world.getBlockState(p);
                if (existing.isOf(partBlock)) {
                    if (!CardTablePartBlock.centerPosOf(p, existing).equals(pos)) continue;
                    BlockState repaired = existing
                        .with(CardTablePartBlock.FACING, front)
                        .with(CardTablePartBlock.LAYOUT, layout)
                        .with(CardTablePartBlock.SEATS, seats);
                    if (repaired != existing) world.setBlockState(p, repaired, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
                    continue;
                }
                if (!existing.isAir()) continue;
                BlockState partState = partBlock.getDefaultState()
                    .with(CardTablePartBlock.DX, dx == -2 ? 4 : dx + 1)
                    .with(CardTablePartBlock.DZ, dz == -2 ? 4 : dz + 1)
                    .with(CardTablePartBlock.FACING, front)
                    .with(CardTablePartBlock.LAYOUT, layout)
                    .with(CardTablePartBlock.SEATS, seats);
                world.setBlockState(p, partState, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            }
        }
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        return interact(world, pos, player,hit);
    }

    static ActionResult interact(World world, BlockPos pos, PlayerEntity player,BlockHitResult hit) {
        if (!player.isSneaking()) {
            BlockEntity be=LoadedBlocks.entity(world, pos);
            if (be instanceof CardTableBlockEntity) {
                CardTableBlockEntity table=(CardTableBlockEntity)be;
                boolean seated=table.seat(player.getUuid())>=0;
                if (seated && table.pause.paused() && !(player.getVehicle() instanceof CardSeatEntity)) {
                    if (player instanceof net.minecraft.server.network.ServerPlayerEntity)
                        table.join((net.minecraft.server.network.ServerPlayerEntity)player,hit.getPos());
                    return ActionResult.SUCCESS;
                }
                // During an active match (any of the 10 tabletop games), non-seated players enter read-only spectator mode.
                if (!seated && table.playing()) {
                    if (player instanceof net.minecraft.server.network.ServerPlayerEntity) {
                        table.enterSpectate((net.minecraft.server.network.ServerPlayerEntity) player);
                    }
                    return ActionResult.SUCCESS;
                }
                if (table.board()) {
                    if (world.isClient && CardTableBlockEntity.openSettings!=null)
                        CardTableBlockEntity.openSettings.accept(table);
                    return ActionResult.SUCCESS;
                }
                boolean settings=!seated && !table.playing() && table.isFullAllMaids();
                if (world.isClient) {
                    if (settings) {
                        if (CardTableBlockEntity.openSettings!=null) CardTableBlockEntity.openSettings.accept(table);
                    } else if (CardTableBlockEntity.openGame!=null) {
                        CardTableBlockEntity.openGame.accept(table);
                    }
                } else if (player instanceof net.minecraft.server.network.ServerPlayerEntity) {
                    if (seated || !table.playing() && !settings) {
                        table.join((net.minecraft.server.network.ServerPlayerEntity)player,hit.getPos());
                    }
                }
            }
            return ActionResult.SUCCESS;
        }
        if (!player.getMainHandStack().isEmpty()) return ActionResult.PASS;
        if (world.isClient && CardTableBlockEntity.openSettings != null) {
            BlockEntity be = LoadedBlocks.entity(world, pos);
            if (be instanceof CardTableBlockEntity) CardTableBlockEntity.openSettings.accept((CardTableBlockEntity) be);
        }
        return ActionResult.SUCCESS;
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClient && !state.isOf(newState.getBlock())) {
            BlockEntity be = LoadedBlocks.entity(world, pos);
            if (be instanceof CardTableBlockEntity) {
                CardTableBlockEntity table = (CardTableBlockEntity) be;
                table.broken();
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
        if (world.isClient || isClearing() || !world.isChunkLoaded(centerPos) || !(world.getBlockState(centerPos).getBlock() instanceof CardTableBlock)) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            // The part's replacement callback follows onBreak, even for creative players.
            Block anchor=world.getBlockState(centerPos).getBlock();
            if (!world.setBlockState(centerPos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS)) {
                return;
            }
            if (dropItem && ModBlocks.CARD_TABLE_ITEM != null) {
                Block.dropStack(world, centerPos, new ItemStack(anchor));
            }
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos p = centerPos.add(dx, 0, dz);
                    if (!world.isChunkLoaded(p)) continue;
                    if (p.equals(brokenPartPos)) {
                        continue;
                    }
                    BlockState st = world.getBlockState(p);
                    if (st.getBlock() instanceof CardTablePartBlock && CardTablePartBlock.centerPosOf(p, st).equals(centerPos)) {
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
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos p = centerPos.add(dx, 0, dz);
                    if (!world.isChunkLoaded(p)) continue;
                    BlockState part = world.getBlockState(p);
                    if (part.getBlock() instanceof CardTablePartBlock && CardTablePartBlock.centerPosOf(p, part).equals(centerPos)) {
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
        return new CardTableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        if (world.isClient) {
            return null;
        }
        return validateTicker(type, ModBlocks.CARD_TABLE_BLOCK_ENTITY, CardTableBlockEntity::serverTick);
    }
}
