package io.github.hiroaaaa.ballsports.sport.volleyball;

import net.minecraft.block.*;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

public class VolleySurface extends Block {
    public static final BooleanProperty X = BooleanProperty.of("along_x");
    public static final IntProperty PART = IntProperty.of("part", 0, 5);

    public VolleySurface(Settings settings) { super(settings); }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(X, PART);
    }

    public static final class Net extends VolleySurface {
        private static final double LOW = (VolleyCourt.RULE.bottom - 1) * 16;
        private static final double HIGH = (VolleyCourt.RULE.top - 2) * 16;
        private static final VoxelShape[] SHAPES = {
                createCuboidShape(0, LOW, 7, 16, 16, 9),
                createCuboidShape(0, 0, 7, 16, HIGH, 9),
                createCuboidShape(7, LOW, 0, 9, 16, 16),
                createCuboidShape(7, 0, 0, 9, HIGH, 16)
        };

        public Net(Settings settings) { super(settings); }

        @Override
        public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
            return SHAPES[(state.get(X) ? 2 : 0) + (state.get(PART) == 1 ? 1 : 0)];
        }
    }
}
