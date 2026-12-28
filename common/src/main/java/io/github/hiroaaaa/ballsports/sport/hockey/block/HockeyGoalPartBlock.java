package io.github.hiroaaaa.ballsports.sport.hockey.block;

import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.EntityShapeContext;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

import java.util.List;

/**
 * Lightweight non-BlockEntity invisible collision shell for hockey goal nets, posts, and seams.
 * Solid to players and all non-puck entities; empty for {@link HockeyPuckEntity} so swept CCD handles rebounds.
 */
public final class HockeyGoalPartBlock extends Block {
    private static final VoxelShape FALLBACK_SOLID = Block.createCuboidShape(0, 0, 0, 16, 16, 16);

    public HockeyGoalPartBlock(Settings settings) {
        super(settings);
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
        if (isPuckContext(context)) {
            return VoxelShapes.empty();
        }
        VoxelShape exact = computeTrackedGoalShape(world, pos);
        if (exact != null && !exact.isEmpty()) {
            return exact;
        }
        return FALLBACK_SOLID;
    }

    public static boolean isPuckContext(ShapeContext context) {
        if (context instanceof EntityShapeContext) {
            Entity entity = ((EntityShapeContext) context).getEntity();
            return entity instanceof HockeyPuckEntity;
        }
        return false;
    }

    public static VoxelShape computeTrackedGoalShape(BlockView world, BlockPos pos) {
        if (!(world instanceof World) || pos == null) {
            return null;
        }
        World w = (World) world;
        VoxelShape combined = VoxelShapes.empty();
        for (HockeyGoalBlockEntity goal : Hockey.trackedGoals(w)) {
            if (goal == null || goal.isRemoved() || goal.getWorld() != w) {
                continue;
            }
            HockeyRinkSpec spec = goal.rinkSpec();
            double[] bounds = spec.goalRenderBounds(goal.goalSide(), 0.5);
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
}
