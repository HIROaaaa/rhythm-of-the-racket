package io.github.hiroaaaa.ballsports.sport.hockey.block;

import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

import java.util.List;

/** Master anchor block for a hockey goal frame, net cage, and flashing red Goal Lamp. */
public final class HockeyGoalBlock extends BlockWithEntity {
    public static final MapCodec<HockeyGoalBlock> CODEC = createCodec(HockeyGoalBlock::new);
    private static final VoxelShape ANCHOR_SHAPE = Block.createCuboidShape(2, 0, 2, 14, 2, 14);
    private static final VoxelShape FALLBACK_SOLID = Block.createCuboidShape(0, 0, 0, 16, 16, 16);

    public HockeyGoalBlock(Settings settings) {
        super(settings);
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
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
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return ANCHOR_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        if (HockeyGoalPartBlock.isPuckContext(context)) {
            return VoxelShapes.empty();
        }
        VoxelShape exact = HockeyGoalPartBlock.computeTrackedGoalShape(world, pos);
        if (exact != null && !exact.isEmpty()) {
            return exact;
        }
        return FALLBACK_SOLID;
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock()) && world != null && !world.isClient) {
            BlockEntity be = world.getBlockEntity(pos);
            if (be instanceof HockeyGoalBlockEntity) {
                HockeyGoalBlockEntity goal = (HockeyGoalBlockEntity) be;
                clearHelperParts(world, goal.rinkSpec(), goal.goalSide());
            }
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    public static void populateHelperParts(World world, HockeyRinkSpec spec, int goalSide, BlockPos anchorPos) {
        if (world == null || spec == null || Hockey.GOAL_PART == null) {
            return;
        }
        double[] b = spec.goalRenderBounds(goalSide, 0.3);
        int x0 = MathHelper.floor(b[0]);
        int y0 = Math.max(world.getBottomY(), MathHelper.floor(spec.originY));
        int z0 = MathHelper.floor(b[2]);
        int x1 = MathHelper.floor(b[3]);
        int y1 = MathHelper.floor(spec.originY + spec.goalHeight + 0.15);
        int z1 = MathHelper.floor(b[5]);
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                for (int bz = z0; bz <= z1; bz++) {
                    m.set(bx, by, bz);
                    if (!world.isChunkLoaded(m) || (anchorPos != null && anchorPos.equals(m))) {
                        continue;
                    }
                    List<double[]> boxes = spec.clipGoalSolidBoxesToBlock(goalSide, bx, by, bz);
                    if (boxes.isEmpty()) {
                        continue;
                    }
                    BlockState cur = world.getBlockState(m);
                    if (cur.isAir() || cur.isOf(Hockey.GOAL_PART)) {
                        world.setBlockState(m, Hockey.GOAL_PART.getDefaultState(), Block.NOTIFY_LISTENERS);
                    }
                }
            }
        }
    }

    public static void clearHelperParts(World world, HockeyRinkSpec spec, int goalSide) {
        if (world == null || spec == null || Hockey.GOAL_PART == null) {
            return;
        }
        double[] b = spec.goalRenderBounds(goalSide, 0.4);
        int x0 = MathHelper.floor(b[0]);
        int y0 = Math.max(world.getBottomY(), MathHelper.floor(spec.originY));
        int z0 = MathHelper.floor(b[2]);
        int x1 = MathHelper.floor(b[3]);
        int y1 = MathHelper.floor(spec.originY + spec.goalHeight + 0.4);
        int z1 = MathHelper.floor(b[5]);
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                for (int bz = z0; bz <= z1; bz++) {
                    m.set(bx, by, bz);
                    if (world.isChunkLoaded(m) && world.getBlockState(m).isOf(Hockey.GOAL_PART)) {
                        world.setBlockState(m, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
                    }
                }
            }
        }
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new HockeyGoalBlockEntity(pos, state);
    }
}
