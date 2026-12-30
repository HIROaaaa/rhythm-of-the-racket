package io.github.hiroaaaa.ballsports.sport.soccer.block;

import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.EntityShapeContext;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.Entity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

import java.util.List;

/**
 * Lightweight non-BlockEntity invisible collision cell forming the physical walls, posts, crossbar,
 * and roof of a soccer goal cage.
 * - Solid to players, maids, and all non-ball entities so nobody can clip or walk through the goal net/posts.
 * - Empty collision for {@link SoccerBallEntity} so {@code SoccerPhysics} swept-sphere CCD handles exact
 *   post deflection and net ripple deformation without snagging.
 */
public final class SoccerGoalPartBlock extends Block {
    public static final BooleanProperty SOLID_NORTH = BooleanProperty.of("north");
    public static final BooleanProperty SOLID_SOUTH = BooleanProperty.of("south");
    public static final BooleanProperty SOLID_WEST = BooleanProperty.of("west");
    public static final BooleanProperty SOLID_EAST = BooleanProperty.of("east");
    public static final BooleanProperty SOLID_TOP = BooleanProperty.of("top");

    private static final VoxelShape FALLBACK_NORTH = Block.createCuboidShape(0, 0, 0, 16, 16, 4);
    private static final VoxelShape FALLBACK_SOUTH = Block.createCuboidShape(0, 0, 12, 16, 16, 16);
    private static final VoxelShape FALLBACK_WEST = Block.createCuboidShape(0, 0, 0, 4, 16, 16);
    private static final VoxelShape FALLBACK_EAST = Block.createCuboidShape(12, 0, 0, 16, 16, 16);
    private static final VoxelShape FALLBACK_TOP = Block.createCuboidShape(0, 12, 0, 16, 16, 16);
    private static final VoxelShape FALLBACK_CORE = Block.createCuboidShape(4, 0, 4, 12, 16, 12);

    public SoccerGoalPartBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState()
                .with(SOLID_NORTH, Boolean.FALSE)
                .with(SOLID_SOUTH, Boolean.FALSE)
                .with(SOLID_WEST, Boolean.FALSE)
                .with(SOLID_EAST, Boolean.FALSE)
                .with(SOLID_TOP, Boolean.FALSE));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(SOLID_NORTH, SOLID_SOUTH, SOLID_WEST, SOLID_EAST, SOLID_TOP);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return VoxelShapes.empty();
    }

    @Override
    public VoxelShape getCameraCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return VoxelShapes.empty();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        if (isSoccerBallContext(context)) {
            return VoxelShapes.empty();
        }
        VoxelShape exact = computeTrackedGoalShape(world, pos);
        if (exact != null && !exact.isEmpty()) {
            return exact;
        }
        return fallbackShape(state);
    }

    public static boolean isSoccerBallContext(ShapeContext context) {
        if (context instanceof EntityShapeContext) {
            Entity entity = ((EntityShapeContext) context).getEntity();
            return entity instanceof SoccerBallEntity;
        }
        return false;
    }

    public static VoxelShape computeTrackedGoalShape(BlockView world, BlockPos pos) {
        if (!(world instanceof World) || pos == null) {
            return null;
        }
        World w = (World) world;
        VoxelShape combined = VoxelShapes.empty();
        for (SoccerGoalNetBlockEntity goal : Soccer.trackedGoals(w)) {
            if (goal == null || goal.isRemoved() || goal.getWorld() != w) {
                continue;
            }
            SoccerFieldSpec spec = goal.fieldSpec();
            double[] bounds = spec.goalRenderBounds(goal.goalSide(), 1.0);
            if (pos.getX() + 1.0 < bounds[0] || pos.getX() > bounds[3]
                    || pos.getY() + 1.0 < bounds[1] || pos.getY() > bounds[4]
                    || pos.getZ() + 1.0 < bounds[2] || pos.getZ() > bounds[5]) {
                continue;
            }
            List<double[]> boxes = spec.clipGoalSolidBoxesToBlock(goal.goalSide(), pos.getX(), pos.getY(), pos.getZ());
            for (int i = 0; i < boxes.size(); i++) {
                double[] b = boxes.get(i);
                combined = VoxelShapes.union(combined, VoxelShapes.cuboid(b[0], b[1], b[2], b[3], b[4], b[5]));
            }
        }
        return combined;
    }

    public static BlockState stateForCellBoxes(Block block, List<double[]> cellBoxes) {
        boolean n = false, s = false, w = false, e = false, t = false;
        for (int i = 0; i < cellBoxes.size(); i++) {
            double[] b = cellBoxes.get(i);
            if (b[2] <= 0.35) n = true;
            if (b[5] >= 0.65) s = true;
            if (b[0] <= 0.35) w = true;
            if (b[3] >= 0.65) e = true;
            if (b[1] >= 0.55 || (b[4] - b[1] <= 0.45 && b[1] > 0.1)) t = true;
        }
        return block.getDefaultState()
                .with(SOLID_NORTH, Boolean.valueOf(n))
                .with(SOLID_SOUTH, Boolean.valueOf(s))
                .with(SOLID_WEST, Boolean.valueOf(w))
                .with(SOLID_EAST, Boolean.valueOf(e))
                .with(SOLID_TOP, Boolean.valueOf(t));
    }

    private static VoxelShape fallbackShape(BlockState state) {
        VoxelShape shape = VoxelShapes.empty();
        if (state.get(SOLID_NORTH)) shape = VoxelShapes.union(shape, FALLBACK_NORTH);
        if (state.get(SOLID_SOUTH)) shape = VoxelShapes.union(shape, FALLBACK_SOUTH);
        if (state.get(SOLID_WEST)) shape = VoxelShapes.union(shape, FALLBACK_WEST);
        if (state.get(SOLID_EAST)) shape = VoxelShapes.union(shape, FALLBACK_EAST);
        if (state.get(SOLID_TOP)) shape = VoxelShapes.union(shape, FALLBACK_TOP);
        return shape.isEmpty() ? FALLBACK_CORE : shape;
    }
}
