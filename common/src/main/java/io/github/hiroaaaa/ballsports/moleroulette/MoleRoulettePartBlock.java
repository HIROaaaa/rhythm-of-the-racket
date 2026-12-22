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
 * Structural part block for the 3x3 Mole Roulette machine.
 * Facing and offset live directly on the block state so shape/light queries never read neighbors.
 */
public class MoleRoulettePartBlock extends Block {
    public static final IntProperty DX = IntProperty.of("dx", 0, 2);
    public static final IntProperty DZ = IntProperty.of("dz", 0, 2);
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;

    public static final IntProperty DY = IntProperty.of("dy", 0, 2);

    public MoleRoulettePartBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(DY, 0).with(DX, 0).with(DZ, 0).with(FACING, Direction.NORTH));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(DX, DY, DZ, FACING);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    private static VoxelShape shapeForState(BlockState state) {
        int ox = state.get(DX) - 1;
        int oz = state.get(DZ) - 1;
        int y = state.get(DY);
        VoxelShape shape = y == 0 ? MoleRouletteBlock.CENTER_SHAPE : VoxelShapes.empty();
        double wall = y == 2 ? .125 : 1;
        if (ox != 0) {
            double x = ox < 0 ? 0 : .875;
            shape = VoxelShapes.union(shape, VoxelShapes.cuboid(x, 0, 0, x+.125, wall, 1));
        }
        if (oz != 0) {
            double z = oz < 0 ? 0 : .875;
            shape = VoxelShapes.union(shape, VoxelShapes.cuboid(0, 0, z, 1, wall, z+.125));
        }
        if (y < 2) return shape;
        shape = VoxelShapes.union(shape, VoxelShapes.cuboid(0, .125, 0, 1, .875, 1));
        int yaw = MoleRouletteBlock.facingToYawDegrees(state.get(FACING));
        for (int i = 0; i < 3; i++) {
            double[] offset = MoleRouletteGeometry.localToWorldCenterOffset(
                    MoleRouletteGeometry.holeLocalX(i), MoleRouletteGeometry.holeLocalZ(i), yaw);
            double x = .5 + offset[0] - ox, z = .5 + offset[1] - oz;
            double r = MoleRouletteGeometry.HOLE_RADIUS;
            shape = VoxelShapes.combineAndSimplify(shape, VoxelShapes.cuboid(x-r, 0, z-r, x+r, 1, z+r),
                    net.minecraft.util.function.BooleanBiFunction.ONLY_FIRST);
        }
        if (ox == 0 && oz == 0) {
            shape = VoxelShapes.union(shape, VoxelShapes.cuboid(.04, .875, .04, .96, 1, .96));
        }
        return shape;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return state.get(DY) == 2 ? VoxelShapes.cuboid(0, .125, 0, 1, 1, 1) : shapeForState(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeForState(state);
    }

    public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
        return partPos.add(-(state.get(DX) - 1), -state.get(DY), -(state.get(DZ) - 1));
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
