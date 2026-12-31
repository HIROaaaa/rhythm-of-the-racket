package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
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
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * 3x3 多方块麻将桌中心主块：
 * - 碰撞箱高度 14px (0.875 格)；
 * - 放置时校验周围 3x3 区域并自动铺设 8 个占位块；
 * - 任意一块破坏时联动拆除整桌，仅掉落 1 个麻将桌物品；
 * - 负责持有 MahjongTableBlockEntity 与驱动服务端 Tick。
 */
public class MahjongTableBlock extends BlockWithEntity {

    public static final MapCodec<MahjongTableBlock> CODEC = createCodec(MahjongTableBlock::new);
    public static final VoxelShape TABLE_SHAPE = VoxelShapes.union(
        Block.createCuboidShape(2.0, 0.0, 2.0, 14.0, 11.12, 14.0),
        Block.createCuboidShape(0.0, 11.12, 0.0, 16.0, 15.60, 16.0)
    );
    private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public MahjongTableBlock(Settings settings) {
        super(settings);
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
                if (!world.isInBuildLimit(p) || !world.getBlockState(p).isReplaceable()) {
                    return null;
                }
            }
        }
        return this.getDefaultState();
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.onPlaced(world, pos, state, placer, itemStack);
        if (world.isClient) {
            return;
        }
        Block partBlock = ModBlocks.MAHJONG_TABLE_PART;
        if (partBlock == null) {
            return;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = pos.add(dx, 0, dz);
                if (!world.isChunkLoaded(p)) continue;
                BlockState partState = partBlock.getDefaultState()
                    .with(MahjongTablePartBlock.DX, dx + 1)
                    .with(MahjongTablePartBlock.DZ, dz + 1);
                world.setBlockState(p, partState, Block.NOTIFY_ALL);
            }
        }
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        return handleInteraction(world, pos, player, hit.getPos(), true, -1);
    }

    public static ActionResult handleInteraction(World world,
                                               BlockPos centerPos,
                                               PlayerEntity player,
                                               Vec3d hitPos,
                                               boolean clickedCenter) {
        return handleInteraction(world, centerPos, player, hitPos, clickedCenter, -1);
    }

    public static ActionResult handleInteraction(World world,
                                               BlockPos centerPos,
                                               PlayerEntity player,
                                               Vec3d hitPos,
                                               boolean clickedCenter,
                                               int clickedSeat) {
        if (world.isClient) {
            return ActionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayerEntity)) {
            return ActionResult.PASS;
        }
        ServerPlayerEntity serverPlayer = (ServerPlayerEntity) player;
        BlockEntity be = world.isChunkLoaded(centerPos) ? world.getBlockEntity(centerPos) : null;
        if (!(be instanceof MahjongTableBlockEntity)) {
            return ActionResult.PASS;
        }
        MahjongTableBlockEntity table = (MahjongTableBlockEntity) be;
        if (player.isSneaking()) {
            // Shift + 右键：打开轻量规则/座位配置面板
            table.openControlScreen(serverPlayer);
            return ActionResult.SUCCESS;
        }
        int existingSeat = table.findSeatOf(player.getUuid());
        if (table.pause.paused()) {
            if (existingSeat >= 0) table.trySeatAtSpecificSeat(serverPlayer, existingSeat);
            else table.openControlScreen(serverPlayer);
            return ActionResult.SUCCESS;
        }
        if (clickedCenter) {
            // 右键桌面中央 / 骰盅按键：绝不自动将未入座玩家坐上沙发；下注窗口期内可重开下注界面，其余按开局/下一局流转
            if (table.isWageringWindowActive() && existingSeat >= 0 && table.needsWagerConfirmation(existingSeat)) {
                table.openWageringScreenForPlayer(serverPlayer);
            } else if (table.getGame().getPhase() == io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.INIT) {
                if (table.guardStart(serverPlayer)) {
                    table.triggerDiceStart(existingSeat >= 0 ? existingSeat : 0);
                }
            } else if (table.getGame().isRoundOver()) {
                if (table.guardStart(serverPlayer)) {
                    if (table.getRuleSettings().isWageringEnabled() && !table.isWageringMatchActive()) {
                        table.triggerDiceStart(existingSeat >= 0 ? existingSeat : 0);
                    } else {
                        table.triggerNextRoundWithAnim(existingSeat >= 0 ? existingSeat : 0);
                    }
                }
            } else if (existingSeat < 0 && table.isAllFourMaids()) {
                table.openControlScreen(serverPlayer);
            }
            return ActionResult.SUCCESS;
        }
        if (existingSeat < 0 && table.isAllFourMaids()) {
            table.openControlScreen(serverPlayer);
            return ActionResult.SUCCESS;
        }
        if (clickedSeat >= 0 && clickedSeat < 4) {
            if (existingSeat < 0) {
                boolean[] occupied = new boolean[4];
                for (int s = 0; s < 4; s++) {
                    occupied[s] = table.isSeatOccupied(s);
                }
                TableSeatPicker.Result pick = TableSeatPicker.pickExplicitSeat(clickedSeat, occupied);
                if (pick.status != TableSeatPicker.Status.SIT || table.trySeatAtSpecificSeat(serverPlayer, pick.seatIndex) < 0) {
                    String msgKey = pick.status == TableSeatPicker.Status.FULL
                        ? "message.ballsports.mahjong.table_full"
                        : "message.ballsports.mahjong.seat_occupied";
                    serverPlayer.sendMessage(
                        net.minecraft.text.Text.translatable(msgKey)
                            .formatted(net.minecraft.util.Formatting.RED),
                        true);
                }
                return ActionResult.SUCCESS;
            }
            if (existingSeat != clickedSeat && table.isSeatOccupied(clickedSeat)) {
                serverPlayer.sendMessage(
                    net.minecraft.text.Text.translatable("message.ballsports.mahjong.seat_occupied")
                        .formatted(net.minecraft.util.Formatting.RED),
                    true);
            }
            return ActionResult.SUCCESS;
        }
        if (existingSeat < 0 && hitPos != null) {
            double[] sx = new double[4];
            double[] sz = new double[4];
            boolean[] occupied = new boolean[4];
            for (int s = 0; s < 4; s++) {
                Vec3d sp = MahjongSeatEntity.seatWorldPos(centerPos, s);
                sx[s] = sp.x;
                sz[s] = sp.z;
                occupied[s] = table.isSeatOccupied(s);
            }
            TableSeatPicker.Result pick = TableSeatPicker.pickByHitPosition(
                hitPos.x, hitPos.z,
                centerPos.getX() + 0.5D, centerPos.getZ() + 0.5D,
                player.getX(), player.getZ(),
                sx, sz, occupied, 0.30D);
            if (pick.status == TableSeatPicker.Status.SIT) {
                table.trySeatAtSpecificSeat(serverPlayer, pick.seatIndex);
            } else {
                String msgKey = pick.status == TableSeatPicker.Status.FULL
                    ? "message.ballsports.mahjong.table_full"
                    : "message.ballsports.mahjong.seat_occupied";
                serverPlayer.sendMessage(
                    net.minecraft.text.Text.translatable(msgKey)
                        .formatted(net.minecraft.util.Formatting.RED),
                    true);
            }
        }
        return ActionResult.SUCCESS;
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClient && !state.isOf(newState.getBlock())) {
            BlockEntity be = LoadedBlocks.entity(world, pos);
            if (be instanceof MahjongTableBlockEntity) {
                MahjongTableBlockEntity table = (MahjongTableBlockEntity) be;
                table.releaseWageringEscrow();
                table.dismountAllSeats(true);
            }
            io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper.removeTableSeats(world, pos);
            clearSurroundingParts(world, pos);
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        announceForfeit(world, pos, player);
        return super.onBreak(world, pos, state, player);
    }

    static void announceForfeit(World world, BlockPos center, PlayerEntity player) {
        if (world.isClient || player == null) return;
        BlockEntity be = LoadedBlocks.entity(world, center);
        if (be instanceof MahjongTableBlockEntity) {
            ((MahjongTableBlockEntity) be).announceForfeit(player);
        }
    }

    public static boolean allowMining(World world, PlayerEntity player, BlockPos pos, BlockState state, BlockEntity be) {
        if (state.isOf(ModBlocks.MAHJONG_TABLE_PART)) {
            be = LoadedBlocks.entity(world, MahjongTablePartBlock.centerPosOf(pos, state));
        }
        if (!(be instanceof MahjongTableBlockEntity)) return true;
        MahjongTableBlockEntity table = (MahjongTableBlockEntity) be;
        if (!table.getWageringSession().blocksMining(player.isCreative())) return true;
        player.sendMessage(net.minecraft.text.Text.translatable("message.ballsports.mahjong.locked"), true);
        return false;
    }

    static boolean isClearing() {
        return Boolean.TRUE.equals(CLEARING.get());
    }

    static void clearEntireTableFromPart(World world, BlockPos centerPos, BlockPos brokenPartPos, boolean dropItem) {
        if (world.isClient || isClearing() || !world.isChunkLoaded(centerPos) || !world.getBlockState(centerPos).isOf(ModBlocks.MAHJONG_TABLE)) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            // The part's replacement callback follows onBreak, even for creative players.
            if (!world.setBlockState(centerPos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS)) {
                return;
            }
            if (dropItem && ModBlocks.MAHJONG_TABLE_ITEM != null) {
                Block.dropStack(world, centerPos, new ItemStack(ModBlocks.MAHJONG_TABLE_ITEM));
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = centerPos.add(dx, 0, dz);
                    if (!world.isChunkLoaded(p)) continue;
                    if (p.equals(brokenPartPos)) {
                        continue;
                    }
                    BlockState st = world.getBlockState(p);
                    if (st.isOf(ModBlocks.MAHJONG_TABLE_PART) && MahjongTablePartBlock.centerPosOf(p, st).equals(centerPos)) {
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
                    if (world.getBlockState(p).isOf(ModBlocks.MAHJONG_TABLE_PART)) {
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
        return new MahjongTableBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        if (world.isClient) {
            return null;
        }
        return validateTicker(type, ModBlocks.MAHJONG_TABLE_BLOCK_ENTITY, MahjongTableBlockEntity::serverTick);
    }
}
