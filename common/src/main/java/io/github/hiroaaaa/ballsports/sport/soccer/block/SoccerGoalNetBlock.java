package io.github.hiroaaaa.ballsports.sport.soccer.block;

import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

import java.util.List;

/**
 * Master anchor block placed at the back-center floor of each soccer goal.
 * Renders the full goal frame and deformable translucent net via SoccerGoalNetBlockEntity + BER;
 * provides solid entity collision for non-ball entities while letting SoccerBallEntity pass into
 * SoccerPhysics swept-sphere CCD.
 */
public final class SoccerGoalNetBlock extends BlockWithEntity {
    public static final MapCodec<SoccerGoalNetBlock> CODEC = createCodec(SoccerGoalNetBlock::new);
    private static final VoxelShape ANCHOR_SHAPE = Block.createCuboidShape(2.0, 0.0, 2.0, 14.0, 2.0, 14.0);
    private static final VoxelShape FALLBACK_SOLID = Block.createCuboidShape(0.0, 0.0, 0.0, 16.0, 16.0, 16.0);

    public SoccerGoalNetBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(Properties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(Properties.HORIZONTAL_FACING);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return getDefaultState().with(Properties.HORIZONTAL_FACING, ctx.getHorizontalPlayerFacing().getOpposite());
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    @Override
    public VoxelShape getCameraCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return VoxelShapes.empty();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        if (SoccerGoalPartBlock.isSoccerBallContext(context)) {
            return VoxelShapes.empty();
        }
        VoxelShape exact = SoccerGoalPartBlock.computeTrackedGoalShape(world, pos);
        if (exact != null && !exact.isEmpty()) {
            return exact;
        }
        return FALLBACK_SOLID;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return ANCHOR_SHAPE;
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock()) && world != null && !world.isClient) {
            BlockEntity be = world.getBlockEntity(pos);
            if (be instanceof SoccerGoalNetBlockEntity) {
                SoccerGoalNetBlockEntity goal = (SoccerGoalNetBlockEntity) be;
                clearHelperParts(world, goal.fieldSpec(), goal.goalSide());
            }
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    public static void populateHelperParts(World world, SoccerFieldSpec spec, int goalSide, BlockPos anchorPos) {
        if (world == null || spec == null || Soccer.GOAL_PART == null) {
            return;
        }
        double[] b = spec.goalRenderBounds(goalSide, 0.5);
        int x0 = MathHelper.floor(b[0]);
        int y0 = Math.max(world.getBottomY(), MathHelper.floor(spec.originY));
        int z0 = MathHelper.floor(b[2]);
        int x1 = MathHelper.floor(b[3]);
        int y1 = MathHelper.floor(spec.originY + spec.goalHeight + spec.postRadius + 0.25);
        int z1 = MathHelper.floor(b[5]);
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                for (int bz = z0; bz <= z1; bz++) {
                    m.set(bx, by, bz);
                    if (anchorPos != null && anchorPos.equals(m)) {
                        continue;
                    }
                    List<double[]> boxes = spec.clipGoalSolidBoxesToBlock(goalSide, bx, by, bz);
                    if (boxes.isEmpty()) {
                        continue;
                    }
                    BlockState cur = world.getBlockState(m);
                    if (cur.isAir() || cur.isOf(Soccer.GOAL_PART)) {
                        world.setBlockState(m, SoccerGoalPartBlock.stateForCellBoxes(Soccer.GOAL_PART, boxes),
                                Block.NOTIFY_LISTENERS);
                    }
                }
            }
        }
    }

    public static void clearHelperParts(World world, SoccerFieldSpec spec, int goalSide) {
        if (world == null || spec == null || Soccer.GOAL_PART == null) {
            return;
        }
        double[] b = spec.goalRenderBounds(goalSide, 0.5);
        int x0 = MathHelper.floor(b[0]);
        int y0 = Math.max(world.getBottomY(), MathHelper.floor(spec.originY));
        int z0 = MathHelper.floor(b[2]);
        int x1 = MathHelper.floor(b[3]);
        int y1 = MathHelper.floor(spec.originY + spec.goalHeight + spec.postRadius + 0.5);
        int z1 = MathHelper.floor(b[5]);
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                for (int bz = z0; bz <= z1; bz++) {
                    m.set(bx, by, bz);
                    if (world.isChunkLoaded(m) && world.getBlockState(m).isOf(Soccer.GOAL_PART)) {
                        world.setBlockState(m, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
                    }
                }
            }
        }
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new SoccerGoalNetBlockEntity(pos, state);
    }
}
