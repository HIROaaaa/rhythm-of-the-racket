package io.github.hiroaaaa.ballsports.mahjong.world;

import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;

/**
 * 3x3 麻将桌外围 8 格占位方块：
 * 按方位构建紧贴机台边缘与四向实体麻将椅的真实轮廓碰撞箱，并统一委托中心主块处理交互。
 */
public class MahjongTablePartBlock extends Block {

    public static final IntProperty DX = IntProperty.of("dx", 0, 2);
    public static final IntProperty DZ = IntProperty.of("dz", 0, 2);

    private static final VoxelShape[][] SHAPES_BY_OFFSET = new VoxelShape[3][3];

    static {
        // 南侧豪华大沙发 (dx=1, dz=2)：桌面过梁 [0..7.68]，坐垫 Y [0..10.64]，左右扶手 Y [10.64..13.20] 留出 [2.75..13.25] 落座空隙，靠背 [17.8..21.6]
        SHAPES_BY_OFFSET[1][2] = VoxelShapes.union(
            Block.createCuboidShape(0.0, 13.44, 0.0, 16.0, 15.60, 7.68),
            Block.createCuboidShape(0.0, 11.12, 0.0, 16.0, 13.44, 5.12),
            Block.createCuboidShape(0.0, 0.0, 7.8, 16.0, 10.64, 21.4),
            Block.createCuboidShape(0.0, 10.64, 8.3, 2.75, 13.20, 21.4),
            Block.createCuboidShape(13.25, 10.64, 8.3, 16.0, 13.20, 21.4),
            Block.createCuboidShape(0.0, 10.64, 17.8, 16.0, 23.76, 21.6)
        );
        // 东侧豪华大沙发 (dx=2, dz=1)
        SHAPES_BY_OFFSET[2][1] = VoxelShapes.union(
            Block.createCuboidShape(0.0, 13.44, 0.0, 7.68, 15.60, 16.0),
            Block.createCuboidShape(0.0, 11.12, 0.0, 5.12, 13.44, 16.0),
            Block.createCuboidShape(7.8, 0.0, 0.0, 21.4, 10.64, 16.0),
            Block.createCuboidShape(8.3, 10.64, 0.0, 21.4, 13.20, 2.75),
            Block.createCuboidShape(8.3, 10.64, 13.25, 21.4, 13.20, 16.0),
            Block.createCuboidShape(17.8, 10.64, 0.0, 21.6, 23.76, 16.0)
        );
        // 北侧豪华大沙发 (dx=1, dz=0)
        SHAPES_BY_OFFSET[1][0] = VoxelShapes.union(
            Block.createCuboidShape(0.0, 13.44, 8.32, 16.0, 15.60, 16.0),
            Block.createCuboidShape(0.0, 11.12, 10.88, 16.0, 13.44, 16.0),
            Block.createCuboidShape(0.0, 0.0, -5.4, 16.0, 10.64, 8.2),
            Block.createCuboidShape(0.0, 10.64, -5.4, 2.75, 13.20, 7.7),
            Block.createCuboidShape(13.25, 10.64, -5.4, 16.0, 13.20, 7.7),
            Block.createCuboidShape(0.0, 10.64, -5.6, 16.0, 23.76, -1.8)
        );
        // 西侧豪华大沙发 (dx=0, dz=1)
        SHAPES_BY_OFFSET[0][1] = VoxelShapes.union(
            Block.createCuboidShape(8.32, 13.44, 0.0, 16.0, 15.60, 16.0),
            Block.createCuboidShape(10.88, 11.12, 0.0, 16.0, 13.44, 16.0),
            Block.createCuboidShape(-5.4, 0.0, 0.0, 8.2, 10.64, 16.0),
            Block.createCuboidShape(-5.4, 10.64, 0.0, 7.7, 13.20, 2.75),
            Block.createCuboidShape(-5.4, 10.64, 13.25, 7.7, 13.20, 16.0),
            Block.createCuboidShape(-5.6, 10.64, 0.0, -1.8, 23.76, 16.0)
        );
        // 四角仅保留桌面外框与机箱护角
        SHAPES_BY_OFFSET[2][2] = VoxelShapes.union(
            Block.createCuboidShape(0.0, 13.44, 0.0, 7.68, 15.60, 7.68),
            Block.createCuboidShape(0.0, 11.12, 0.0, 5.12, 13.44, 5.12)
        );
        SHAPES_BY_OFFSET[0][2] = VoxelShapes.union(
            Block.createCuboidShape(8.32, 13.44, 0.0, 16.0, 15.60, 7.68),
            Block.createCuboidShape(10.88, 11.12, 0.0, 16.0, 13.44, 5.12)
        );
        SHAPES_BY_OFFSET[2][0] = VoxelShapes.union(
            Block.createCuboidShape(0.0, 13.44, 8.32, 7.68, 15.60, 16.0),
            Block.createCuboidShape(0.0, 11.12, 10.88, 5.12, 13.44, 16.0)
        );
        SHAPES_BY_OFFSET[0][0] = VoxelShapes.union(
            Block.createCuboidShape(8.32, 13.44, 8.32, 16.0, 15.60, 16.0),
            Block.createCuboidShape(10.88, 11.12, 10.88, 16.0, 13.44, 16.0)
        );
        SHAPES_BY_OFFSET[1][1] = MahjongTableBlock.TABLE_SHAPE;
    }

    public MahjongTablePartBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.stateManager.getDefaultState().with(DX, 0).with(DZ, 0));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ);
    }

    private static VoxelShape shapeForState(BlockState state) {
        int dx = state.get(DX);
        int dz = state.get(DZ);
        if (dx >= 0 && dx <= 2 && dz >= 0 && dz <= 2) {
            VoxelShape s = SHAPES_BY_OFFSET[dx][dz];
            if (s != null) {
                return s;
            }
        }
        return MahjongTableBlock.TABLE_SHAPE;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeForState(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeForState(state);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
        int offsetX = state.get(DX) - 1;
        int offsetZ = state.get(DZ) - 1;
        return partPos.add(-offsetX, 0, -offsetZ);
    }

    @Override
    public ItemStack getPickStack(WorldView world, BlockPos pos, BlockState state) {
        return io.github.hiroaaaa.ballsports.core.registry.ModBlocks.MAHJONG_TABLE_ITEM != null
            ? new ItemStack(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.MAHJONG_TABLE_ITEM)
            : ItemStack.EMPTY;
    }

    public static int seatForOffset(int dx, int dz) {
        if (dx == 1 && dz == 2) {
            return 0;
        }
        if (dx == 2 && dz == 1) {
            return 1;
        }
        if (dx == 1 && dz == 0) {
            return 2;
        }
        if (dx == 0 && dz == 1) {
            return 3;
        }
        return -1;
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        BlockPos center = centerPosOf(pos, state);
        int clickedSeat = seatForOffset(state.get(DX), state.get(DZ));
        return MahjongTableBlock.handleInteraction(world, center, player, hit.getPos(), false, clickedSeat);
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (!world.isClient && !MahjongTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            MahjongTableBlock.announceForfeit(world, center, player);
            boolean drop = player != null && !player.isCreative();
            MahjongTableBlock.clearEntireTableFromPart(world, center, pos, drop);
        }
        return super.onBreak(world, pos, state, player);
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock()) && !world.isClient && !MahjongTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            MahjongTableBlock.clearEntireTableFromPart(world, center, pos, true);
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }
}
