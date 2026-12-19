package io.github.hiroaaaa.ballsports.card;

import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;

public class CardTablePartBlock extends Block {

    public static final IntProperty DX = IntProperty.of("dx", 0, 4);
    public static final IntProperty DZ = IntProperty.of("dz", 0, 4);
    public static final DirectionProperty FACING = CardTableBlock.FACING;
    public static final EnumProperty<CardLayout> LAYOUT = CardTableBlock.LAYOUT;
    public static final IntProperty SEATS = CardTableBlock.SEATS;

    public static final class Air extends CardTablePartBlock {
        public Air(Settings settings) { super(settings); }
    }

    public CardTablePartBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.stateManager.getDefaultState()
                .with(DX, 0).with(DZ, 0)
                .with(FACING, Direction.NORTH)
                .with(LAYOUT, CardLayout.SQUARE)
                .with(SEATS, 4));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(DX, DZ, FACING, LAYOUT, SEATS);
    }

    private static int offsetX(BlockState state) {
        return state.get(DX) == 4 ? -2 : state.get(DX) - 1;
    }

    private static int offsetZ(BlockState state) {
        return state.get(DZ) == 4 ? -2 : state.get(DZ) - 1;
    }

    private static VoxelShape shapeFor(BlockState state) {
        return CardShapes.forState(state, offsetX(state), offsetZ(state));
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeFor(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeFor(state);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    public static BlockPos centerPosOf(BlockPos partPos, BlockState state) {
        int offsetX = state.get(DX) == 4 ? -2 : state.get(DX) - 1;
        int offsetZ = state.get(DZ) == 4 ? -2 : state.get(DZ) - 1;
        return partPos.add(-offsetX, 0, -offsetZ);
    }

    @Override
    public ItemStack getPickStack(WorldView world, BlockPos pos, BlockState state) {
        if (this instanceof Air) return new ItemStack(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.AIR_TABLE_ITEM);
        return io.github.hiroaaaa.ballsports.core.registry.ModBlocks.CARD_TABLE_ITEM != null
            ? new ItemStack(io.github.hiroaaaa.ballsports.core.registry.ModBlocks.CARD_TABLE_ITEM)
            : ItemStack.EMPTY;
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        return CardTableBlock.interact(world, centerPosOf(pos, state), player,hit);
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (!world.isClient && !CardTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            boolean drop = player != null && !player.isCreative();
            CardTableBlock.clearEntireTableFromPart(world, center, pos, drop);
        }
        return super.onBreak(world, pos, state, player);
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock()) && !world.isClient && !CardTableBlock.isClearing()) {
            BlockPos center = centerPosOf(pos, state);
            CardTableBlock.clearEntireTableFromPart(world, center, pos, true);
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }
}
