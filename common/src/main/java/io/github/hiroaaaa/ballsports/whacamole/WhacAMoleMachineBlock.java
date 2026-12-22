package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityTicker;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * 3x3 arcade Whac-A-Mole machine block with rear LED marquee backboard and side hammer rack.
 */
public class WhacAMoleMachineBlock extends BlockWithEntity {
    public static final MapCodec<WhacAMoleMachineBlock> CODEC = createCodec(WhacAMoleMachineBlock::new);

    private static final VoxelShape BASE_SHAPE = VoxelShapes.cuboid(0.0, 0.0, 0.0375, 1.0, 0.63125, 0.9625);
    private static final VoxelShape BACK_NORTH = VoxelShapes.cuboid(0.0375, 0.63125, 0.7875, 0.9625, 1.4375, 0.95);
    private static final VoxelShape BACK_SOUTH = VoxelShapes.cuboid(0.0375, 0.63125, 0.05, 0.9625, 1.4375, 0.2125);
    private static final VoxelShape BACK_EAST = VoxelShapes.cuboid(0.05, 0.63125, 0.0375, 0.2125, 1.4375, 0.9625);
    private static final VoxelShape BACK_WEST = VoxelShapes.cuboid(0.7875, 0.63125, 0.0375, 0.95, 1.4375, 0.9625);

    private static final VoxelShape SHAPE_NORTH = VoxelShapes.union(BASE_SHAPE, BACK_NORTH);
    private static final VoxelShape SHAPE_SOUTH = VoxelShapes.union(BASE_SHAPE, BACK_SOUTH);
    private static final VoxelShape SHAPE_EAST = VoxelShapes.union(BASE_SHAPE, BACK_EAST);
    private static final VoxelShape SHAPE_WEST = VoxelShapes.union(BASE_SHAPE, BACK_WEST);

    public WhacAMoleMachineBlock(Settings settings) {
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
        return BlockRenderType.MODEL;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        Direction f = state.get(Properties.HORIZONTAL_FACING);
        if (f == Direction.SOUTH) return SHAPE_SOUTH;
        if (f == Direction.EAST) return SHAPE_EAST;
        if (f == Direction.WEST) return SHAPE_WEST;
        return SHAPE_NORTH;
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new WhacAMoleMachineBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        return world.isClient ? null : validateTicker(type, WhacAMole.MACHINE_TYPE, WhacAMoleMachineBlockEntity::tickServer);
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (world.isClient) {
            return ActionResult.SUCCESS;
        }
        BlockEntity be = LoadedBlocks.entity(world, pos);
        if (!(be instanceof WhacAMoleMachineBlockEntity) || !(player instanceof ServerPlayerEntity)) {
            return ActionResult.PASS;
        }
        WhacAMoleMachineBlockEntity machine = (WhacAMoleMachineBlockEntity) be;
        ServerPlayerEntity sp = (ServerPlayerEntity) player;

        if (sp.isSneaking()) {
            machine.cycleMode(sp);
            return ActionResult.SUCCESS;
        }
        if (!machine.isRunning()) {
            machine.tryStartGame(sp);
            return ActionResult.SUCCESS;
        }
        Vec3d hitPos = hit.getPos();
        int yawDeg = facingToYawDegrees(state.get(Properties.HORIZONTAL_FACING));
        double[] local = WhacAMoleGeometry.worldOffsetToLocal(
                hitPos.x - pos.getX(), hitPos.z - pos.getZ(), yawDeg);
        int hole = WhacAMoleGeometry.pickHoleFromLocal(local[0], local[1]);
        if (hole < 0) {
            hole = WhacAMoleGeometry.nearestHoleInDeck(local[0], local[1]);
        }
        boolean gold = ToyHammerItem.isGoldenHammer(sp.getMainHandStack())
                || ToyHammerItem.isGoldenHammer(sp.getOffHandStack());
        machine.handlePlayerWhack(sp, hole, gold);
        sp.swingHand(Hand.MAIN_HAND, true);
        return ActionResult.SUCCESS;
    }

    @Override
    protected void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock())) {
            BlockEntity be = LoadedBlocks.entity(world, pos);
            if (be instanceof WhacAMoleMachineBlockEntity) {
                ((WhacAMoleMachineBlockEntity) be).onMachineDestroyed();
            }
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    public static int facingToYawDegrees(Direction facing) {
        if (facing == Direction.EAST) return 90;
        if (facing == Direction.SOUTH) return 180;
        if (facing == Direction.WEST) return 270;
        return 0;
    }
}
