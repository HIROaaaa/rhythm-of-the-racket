package io.github.hiroaaaa.ballsports.sport.volleyball;

import net.minecraft.block.*;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

public final class VolleySurface extends Block {
    public static final BooleanProperty X = BooleanProperty.of("along_x");
    public static final IntProperty PART = IntProperty.of("part", 0, 5);

    public VolleySurface(Settings settings) { super(settings); }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(X, PART);
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        if (state.getBlock() != io.github.hiroaaaa.ballsports.core.registry.ModBlocks.VOLLEY_NET)
            return super.getOutlineShape(state, world, pos, context);
        boolean upper = state.get(PART) == 1;
        int a = upper ? 0 : 6, b = upper ? 7 : 16;
        return state.get(X) ? createCuboidShape(7,a,0,9,b,16) : createCuboidShape(0,a,7,16,b,9);
    }
}
