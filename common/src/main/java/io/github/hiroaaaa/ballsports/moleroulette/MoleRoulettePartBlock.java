package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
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
 * Outer-ring placeholder block for the 3x3 Mole Roulette machine.
 * Facing and offset live directly on the block state so shape/light queries never read neighbors.
 */
public class MoleRoulettePartBlock extends Block {
    public static final IntProperty DX = IntProperty.of("dx", 0, 2);
    public static final IntProperty DZ = IntProperty.of("dz", 0, 2);
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;

    private static final VoxelShape DECK_SLAB = VoxelShapes.cuboid(0.0, 0.0, 0.0, 1.0, MoleRouletteGeometry.DECK_Y, 1.0);
    private static final VoxelShape PILLAR_SHAPE = VoxelShapes.union(
            DECK_SLAB,
            VoxelShapes.cuboid(0.28, MoleRouletteGeometry.DECK_Y, 0.28, 0.72, 1.0, 0.72)
    );

    public MoleRoulettePartBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(DX, 0).with(DZ, 0).with(FACING, Direction.NORTH));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ, FACING);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    private static VoxelShape shapeForState(BlockState state) {
        int ox = state.get(DX) - 1;
        int oz = state.get(DZ) - 1;
        Direction facing = state.contains(FACING) ? state.get(FACING) : Direction.NORTH;
        int yawDeg = MoleRouletteBlock.facingToYawDegrees(facing);
        double[] local = MoleRouletteGeometry.worldCenterOffsetToLocal(ox, oz, yawDeg);
        boolean isPillarCorner = Math.abs(local[1] - (-1.0)) < 0.25 && Math.abs(Math.abs(local[0]) - 1.0) < 0.25;
        return isPillarCorner ? PILLAR_SHAPE : DECK_SLAB;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeForState(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeForState(state);
    }

    public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
        return partPos.add(-(state.get(DX) - 1), 0, -(state.get(DZ) - 1));
    }

    @Override
    public ItemStack getPickStack(WorldView world, BlockPos pos, BlockState state) {
        return MoleRoulette.MACHINE_ITEM != null ? new ItemStack(MoleRoulette.MACHINE_ITEM) : ItemStack.EMPTY;
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        BlockPos center = centerPosOf(pos, state);
        if (!world.isChunkLoaded(center)) {
            return ActionResult.PASS;
        }
        return MoleRouletteBlock.handleInteraction(world, center, player, hit.getPos(), false);
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (!world.isClient && !MoleRouletteBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            boolean drop = player != null && !player.isCreative();
            MoleRouletteBlock.clearEntireMachineFromPart(world, center, pos, drop);
        }
        return super.onBreak(world, pos, state, player);
    }

    @Override
    protected void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock()) && !world.isClient && !MoleRouletteBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            MoleRouletteBlock.clearEntireMachineFromPart(world, center, pos, true);
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }
}
