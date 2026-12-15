package io.github.hiroaaaa.ballsports.card;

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
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

public class CardTableBlock extends BlockWithEntity {

    public static final MapCodec<CardTableBlock> CODEC = createCodec(CardTableBlock::new);
    private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public CardTableBlock(Settings settings) {
        super(settings);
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
        return CardShapes.at(world, pos, pos);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return CardShapes.at(world, pos, pos);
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
                if (!world.isInBuildLimit(p) || !world.getWorldBorder().contains(p) || !world.getBlockState(p).isAir()) {
                    return null;
                }
            }
        }
        return getDefaultState().with(Properties.HORIZONTAL_FACING, ctx.getHorizontalPlayerFacing());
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
                if (!world.isChunkLoaded(p) || !world.getBlockState(p).isAir()) continue;
                BlockState partState = partBlock.getDefaultState()
                    .with(CardTablePartBlock.DX, dx == -2 ? 4 : dx + 1)
                    .with(CardTablePartBlock.DZ, dz == -2 ? 4 : dz + 1);
                world.setBlockState(p, partState, Block.NOTIFY_ALL);
            }
        }
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        return interact(world, pos, player,hit);
    }

    static ActionResult interact(World world, BlockPos pos, PlayerEntity player,BlockHitResult hit) {
        if (!player.isSneaking()) {
            BlockEntity be=world.getBlockEntity(pos);
            if (be instanceof CardTableBlockEntity) {
                CardTableBlockEntity table=(CardTableBlockEntity)be;
                if (world.isClient) {
                    if (table.seat(player.getUuid()) < 0 && table.allMaids()) {
                        if (CardTableBlockEntity.openSettings!=null) CardTableBlockEntity.openSettings.accept(table);
                    } else if (CardTableBlockEntity.openGame!=null
                            && (table.seat(player.getUuid()) >= 0 || table.playing()
                            || table.resolveJoinSeat(hit.getPos(), player.getPos()).status
                            == io.github.hiroaaaa.ballsports.core.util.TableSeatPicker.Status.SIT)) {
                        CardTableBlockEntity.openGame.accept(table);
                    }
                } else if (player instanceof net.minecraft.server.network.ServerPlayerEntity) {
                    if (table.seat(player.getUuid()) >= 0 || !table.allMaids()) {
                        table.join((net.minecraft.server.network.ServerPlayerEntity)player,hit.getPos());
                    }
                }
            }
            return ActionResult.SUCCESS;
        }
        if (!player.getMainHandStack().isEmpty()) return ActionResult.PASS;
        if (world.isClient && CardTableBlockEntity.openSettings != null) {
            BlockEntity be = world.getBlockEntity(pos);
            if (be instanceof CardTableBlockEntity) CardTableBlockEntity.openSettings.accept((CardTableBlockEntity) be);
        }
        return ActionResult.SUCCESS;
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClient && !state.isOf(newState.getBlock())) {
            BlockEntity be = world.getBlockEntity(pos);
            if (be instanceof CardTableBlockEntity) {
                CardTableBlockEntity table = (CardTableBlockEntity) be;
                table.broken();
            }
            clearSurroundingParts(world, pos);
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    static boolean isClearing() {
        return Boolean.TRUE.equals(CLEARING.get());
    }

    static void clearEntireTableFromPart(World world, BlockPos centerPos, BlockPos brokenPartPos, boolean dropItem) {
        if (world.isClient || isClearing() || !world.getBlockState(centerPos).isOf(ModBlocks.CARD_TABLE)) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            // The part's replacement callback follows onBreak, even for creative players.
            if (!world.setBlockState(centerPos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS)) {
                return;
            }
            if (dropItem && ModBlocks.CARD_TABLE_ITEM != null) {
                Block.dropStack(world, centerPos, new ItemStack(ModBlocks.CARD_TABLE_ITEM));
            }
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos p = centerPos.add(dx, 0, dz);
                    if (p.equals(brokenPartPos)) {
                        continue;
                    }
                    BlockState st = world.getBlockState(p);
                    if (st.isOf(ModBlocks.CARD_TABLE_PART) && CardTablePartBlock.centerPosOf(p, st).equals(centerPos)) {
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
                    BlockState part = world.getBlockState(p);
                    if (part.isOf(ModBlocks.CARD_TABLE_PART) && CardTablePartBlock.centerPosOf(p, part).equals(centerPos)) {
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
