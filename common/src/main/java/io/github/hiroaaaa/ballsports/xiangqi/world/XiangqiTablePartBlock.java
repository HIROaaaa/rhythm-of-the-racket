package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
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
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;

/**
 * 3x3 Xiangqi table outer-ring placeholder block delegating interactions and teardown
 * to the center XiangqiTableBlock.
 */
public class XiangqiTablePartBlock extends Block {

    public static final IntProperty DX = IntProperty.of("dx", 0, 2);
    public static final IntProperty DZ = IntProperty.of("dz", 0, 2);

    public XiangqiTablePartBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.stateManager.getDefaultState().with(DX, 0).with(DZ, 0));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ);
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return XiangqiTableBlock.TABLE_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return XiangqiTableBlock.TABLE_SHAPE;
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
        return ModBlocks.XIANGQI_TABLE_ITEM != null
                ? new ItemStack(ModBlocks.XIANGQI_TABLE_ITEM)
                : ItemStack.EMPTY;
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        BlockPos center = centerPosOf(pos, state);
        return XiangqiTableBlock.handleInteraction(world, center, player, hit.getPos());
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (!world.isClient && !XiangqiTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            boolean drop = player != null && !player.isCreative();
            XiangqiTableBlock.clearEntireTableFromPart(world, center, pos, drop);
        }
        return super.onBreak(world, pos, state, player);
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock()) && !world.isClient && !XiangqiTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            XiangqiTableBlock.clearEntireTableFromPart(world, center, pos, true);
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }
}
