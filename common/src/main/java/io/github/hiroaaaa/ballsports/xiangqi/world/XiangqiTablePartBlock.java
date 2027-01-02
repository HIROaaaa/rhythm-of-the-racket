package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.core.util.TablePartOffset;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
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
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;

/**
 * 3x3 Xiangqi table outer-ring placeholder block delegating interactions and teardown
 * to the center XiangqiTableBlock.
 *
 * <p>The table facing lives on the part state so shape and light queries stay pure state
 * functions and never read the center block while a chunk is still loading.
 */
public class XiangqiTablePartBlock extends Block {

    public static final IntProperty DX = IntProperty.of("dx", 0, 2);
    public static final IntProperty DZ = IntProperty.of("dz", 0, 2);
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;

    private static final VoxelShape COMPACT_EMPTY_RIM = Block.createCuboidShape(0.0, 6.40, 0.0, 16.0, 8.32, 16.0);

    public XiangqiTablePartBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.stateManager.getDefaultState()
                .with(DX, 0).with(DZ, 0).with(FACING, Direction.SOUTH));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ, FACING);
    }

    private static VoxelShape shapeForPart(BlockState state) {
        int ox = state.get(DX) - 1;
        int oz = state.get(DZ) - 1;
        Direction facing = state.contains(FACING) ? state.get(FACING) : Direction.SOUTH;
        int seat = seatForOffset(ox + 1, oz + 1, facing);
        boolean ewTable = facing == Direction.EAST || facing == Direction.WEST;
        // Tabletop footprint: W=1.32 x D=1.40 x H=0.52 (strictly below board surface 0.535)
        double rx = ewTable ? (XiangqiVfx.TABLE_DEPTH * 0.5D) : (XiangqiVfx.TABLE_WIDTH * 0.5D);
        double rz = ewTable ? (XiangqiVfx.TABLE_WIDTH * 0.5D) : (XiangqiVfx.TABLE_DEPTH * 0.5D);
        double minX = Math.max(0.0D, 0.5D - rx - ox);
        double maxX = Math.min(1.0D, 0.5D + rx - ox);
        double minZ = Math.max(0.0D, 0.5D - rz - oz);
        double maxZ = Math.min(1.0D, 0.5D + rz - oz);
        VoxelShape shape = VoxelShapes.empty();
        if (maxX > minX + 1.0E-4D && maxZ > minZ + 1.0E-4D) {
            shape = VoxelShapes.cuboid(minX, 0.40D, minZ, maxX, XiangqiVfx.TABLE_HEIGHT, maxZ);
        }
        if (seat >= 0) {
            Direction sideDir = seat == 0 ? facing.getOpposite() : facing;
            double cx = 0.5D + sideDir.getOffsetX() * XiangqiSeatEntity.SEAT_RADIUS - ox;
            double cz = 0.5D + sideDir.getOffsetZ() * XiangqiSeatEntity.SEAT_RADIUS - oz;
            double hw = ewTable ? 0.19D : 0.24D;
            double hd = ewTable ? 0.24D : 0.19D;
            double sMinX = Math.max(0.0D, cx - hw);
            double sMaxX = Math.min(1.0D, cx + hw);
            double sMinZ = Math.max(0.0D, cz - hd);
            double sMaxZ = Math.min(1.0D, cz + hd);
            if (sMaxX > sMinX + 1.0E-4D && sMaxZ > sMinZ + 1.0E-4D) {
                shape = VoxelShapes.union(shape, VoxelShapes.cuboid(sMinX, 0.0D, sMinZ, sMaxX, 0.50D, sMaxZ));
            }
            double bx = cx + sideDir.getOffsetX() * 0.18D;
            double bz = cz + sideDir.getOffsetZ() * 0.18D;
            double bhw = ewTable ? 0.04D : 0.23D;
            double bhd = ewTable ? 0.23D : 0.04D;
            double bMinX = Math.max(0.0D, bx - bhw);
            double bMaxX = Math.min(1.0D, bx + bhw);
            double bMinZ = Math.max(0.0D, bz - bhd);
            double bMaxZ = Math.min(1.0D, bz + bhd);
            if (bMaxX > bMinX + 1.0E-4D && bMaxZ > bMinZ + 1.0E-4D) {
                shape = VoxelShapes.union(shape, VoxelShapes.cuboid(bMinX, 0.50D, bMinZ, bMaxX, 0.92D, bMaxZ));
            }
        }
        return shape.isEmpty() ? COMPACT_EMPTY_RIM : shape;
    }

    public static int seatForOffset(int dx, int dz, Direction facing) {
        int ox = dx - 1;
        int oz = dz - 1;
        Direction dir = facing == null ? Direction.SOUTH : facing;
        Direction redSide = dir.getOpposite();
        if (ox == redSide.getOffsetX() && oz == redSide.getOffsetZ()) {
            return 0;
        }
        if (ox == dir.getOffsetX() && oz == dir.getOffsetZ()) {
            return 1;
        }
        return -1;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeForPart(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeForPart(state);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
        return TablePartOffset.center(partPos, state.get(DX), state.get(DZ));
    }

    @Override
    public ItemStack getPickStack(WorldView world, BlockPos pos, BlockState state) {
        return ModBlocks.XIANGQI_TABLE_ITEM != null
                ? new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM)
                : ItemStack.EMPTY;
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        BlockPos center = centerPosOf(pos, state);
        Direction facing = Direction.SOUTH;
        if (!world.isChunkLoaded(center)) return ActionResult.PASS;
        BlockState centerState = world.getBlockState(center);
        if (centerState.contains(Properties.HORIZONTAL_FACING)) {
            facing = centerState.get(Properties.HORIZONTAL_FACING);
        }
        int clickedSeat = seatForOffset(state.get(DX), state.get(DZ), facing);
        return XiangqiTableBlock.handleInteraction(world, center, player, hit.getPos(), clickedSeat);
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (!world.isClient && !XiangqiTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            boolean drop = player != null && !player.isCreative();
            XiangqiTableBlock.clearEntireTableFromPart(world, center, pos, drop);
        }
        return super.onBreak(world, pos, state, player);
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock()) && !world.isClient && !XiangqiTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            XiangqiTableBlock.clearEntireTableFromPart(world, center, pos, true);
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }
}
