package io.github.hiroaaaa.ballsports.sport.volleyball;

import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

public class VolleySurface extends Block {
    public static final BooleanProperty X = BooleanProperty.of("along_x");
    public static final IntProperty PART = IntProperty.of("part", 0, 17);

    public static Settings floorSettings() {
        return io.github.hiroaaaa.ballsports.core.registry.CourtFinish.floor(MapColor.ORANGE,
                net.minecraft.sound.BlockSoundGroup.WOOL).luminance(state -> {
            int part = state.get(PART);
            return part == 7 || part >= 12 && part <= 15 ? 6 : 8;
        });
    }

    public VolleySurface(Settings settings) { super(settings); }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(X, PART);
    }

    public static Settings baseSettings() {
        return Settings.create().mapColor(MapColor.PALE_YELLOW).strength(.8F);
    }

    public static final class Sand extends ColoredFallingBlock {
        public Sand(Settings settings) {
            super(new net.minecraft.util.ColorCode(0xDBD3A0), settings);
        }

        public static Settings sandSettings() {
            return Settings.create().mapColor(MapColor.PALE_YELLOW).strength(.5F)
                    .sounds(net.minecraft.sound.BlockSoundGroup.SAND);
        }

        @Override
        protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
            builder.add(X, PART);
        }

        @Override
        public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
            recover(world,pos,state,player);
            return super.onBreak(world,pos,state,player);
        }

        @Override
        public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState next, boolean moved) {
            if (!world.isClient && !next.isOf(this)) VolleyCourt.remove(world,pos,state);
            super.onStateReplaced(state,world,pos,next,moved);
        }
    }

    private static void recover(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (world.isClient) return;
        io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig rule = VolleyCourt.remove(world,pos,state);
        if (rule != null && !player.isCreative())
            dropStack(world,pos,new ItemStack(rule == VolleyCourt.BEACH ? ModItems.BEACH_COURT : ModItems.VOLLEY_COURT));
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        recover(world,pos,state,player);
        return super.onBreak(world,pos,state,player);
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState next, boolean moved) {
        if (!world.isClient && !next.isOf(this)) VolleyCourt.remove(world,pos,state);
        super.onStateReplaced(state,world,pos,next,moved);
    }

    public static final class Post extends VolleySurface {
        private static final VoxelShape[] SHAPES = {
                createCuboidShape(2,0,2,14,16,14),
                createCuboidShape(4,0,4,12,16,12),
                createCuboidShape(6,0,6,10,8,10)
        };

        public Post(Settings settings) { super(settings); }

        @Override
        public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
            return SHAPES[state.get(PART) % 3];
        }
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

        public static boolean upper(int part) { return part == 1 || part == 4 || part == 6; }

        public Net(Settings settings) { super(settings); }

        @Override
        public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
            return SHAPES[(state.get(X) ? 2 : 0) + (upper(state.get(PART)) ? 1 : 0)];
        }
    }
}
