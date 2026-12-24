package io.github.hiroaaaa.ballsports.moleroulette;

import com.mojang.serialization.MapCodec;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityTicker;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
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
 * 3x3 multi-block Mole Roulette machine floor anchor.
 * All shape and light queries resolve strictly from block state without reading neighbors or BEs.
 */
public class MoleRouletteBlock extends BlockWithEntity {
    public static final MapCodec<MoleRouletteBlock> CODEC = createCodec(MoleRouletteBlock::new);

    public static final VoxelShape CENTER_SHAPE = VoxelShapes.cuboid(0, .002, 0, 1, MoleRouletteGeometry.FLOOR_Y, 1);

    private static final ThreadLocal<Boolean> CLEARING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    static Settings hollowCabinet(Settings settings) {
        // LocalPlayer tests the entire column for suffocation before applying horizontal push-out.
        return settings.nonOpaque().suffocates((state, world, pos) -> false)
                .blockVision((state, world, pos) -> false)
                .velocityMultiplier(1F).jumpVelocityMultiplier(1F).slipperiness(.6F);
    }

    public MoleRouletteBlock(Settings settings) {
        super(hollowCabinet(settings));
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
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return CENTER_SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return CENTER_SHAPE;
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        World world = ctx.getWorld();
        BlockPos center = ctx.getBlockPos();
        for (int dy = 0; dy < 3; dy++) for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos p = center.add(dx, dy, dz);
                if (!world.isChunkLoaded(p)) {
                    return null;
                }
                if (!world.isInBuildLimit(p) || !world.getWorldBorder().contains(p) || !world.getBlockState(p).isReplaceable()) {
                    return null;
                }
            }
        }
        if (!world.getOtherEntities(null, new net.minecraft.util.math.Box(center).expand(1, 0, 1).stretch(0, 2, 0),
                e -> e instanceof LivingEntity && !e.isSpectator()).isEmpty()) return null;
        return getDefaultState().with(Properties.HORIZONTAL_FACING, ctx.getHorizontalPlayerFacing().getOpposite());
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.onPlaced(world, pos, state, placer, itemStack);
        if (!world.isClient) {
            placeParts(world, pos, state);
        }
    }

    public static void placeParts(World world, BlockPos centerPos, BlockState centerState) {
        if (MoleRoulette.MACHINE_PART == null || !world.isChunkLoaded(centerPos)) {
            return;
        }
        Direction facing = centerState.contains(Properties.HORIZONTAL_FACING)
                ? centerState.get(Properties.HORIZONTAL_FACING) : Direction.NORTH;
        for (int dy = 0; dy < 3; dy++) for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dy == 0 && dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = centerPos.add(dx, dy, dz);
                if (!world.isChunkLoaded(p) || !world.getBlockState(p).isReplaceable()) {
                    continue;
                }
                BlockState partState = MoleRoulette.MACHINE_PART.getDefaultState()
                        .with(MoleRoulettePartBlock.DX, dx + 1)
                        .with(MoleRoulettePartBlock.DY, dy)
                        .with(MoleRoulettePartBlock.DZ, dz + 1)
                        .with(MoleRoulettePartBlock.FACING, facing);
                world.setBlockState(p, partState, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            }
        }
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        return handleInteraction(world, pos, player);
    }

    public static ActionResult handleInteraction(World world, BlockPos centerPos, PlayerEntity player) {
        if (world == null || player == null) {
            return ActionResult.PASS;
        }
        if (world.isClient) {
            return ActionResult.SUCCESS;
        }
        BlockEntity be = LoadedBlocks.entity(world, centerPos);
        if (!(be instanceof MoleRouletteBlockEntity) || !(player instanceof ServerPlayerEntity)) {
            return ActionResult.PASS;
        }
        MoleRouletteBlockEntity machine = (MoleRouletteBlockEntity) be;
        ServerPlayerEntity sp = (ServerPlayerEntity) player;

        // Shift + right-click on any of the 27 machine blocks opens the settings screen (idle or active).
        if (sp.isSneaking()) {
            machine.sendSettingsToPlayer(sp, true);
            return ActionResult.SUCCESS;
        }

        if (!machine.isRunning()) {
            machine.tryJoinOrStart(sp);
            return ActionResult.SUCCESS;
        }

        if (machine.isParticipant(sp.getUuid())) {
            if (MoleHotbar.marked(sp.getMainHandStack())) return ActionResult.SUCCESS;
            if (machine.isAttacker(sp.getUuid()) && machine.isAttackPhase()) {
                int pickedHole = aimedHole(sp, machine, false);
                if (pickedHole >= 0) {
                    machine.handleAttackHole(sp, pickedHole);
                    return ActionResult.SUCCESS;
                }
            }
            machine.sendSyncToPlayer(sp);
            return ActionResult.SUCCESS;
        }

        // Non-participant ordinary right-click during an active match enters Spectator Mode!
        machine.toggleOrJoinSpectator(sp);
        return ActionResult.SUCCESS;
    }

    @Override
    protected void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClient && !state.isOf(newState.getBlock())) {
            BlockEntity be = LoadedBlocks.entity(world, pos);
            if (be instanceof MoleRouletteBlockEntity) {
                ((MoleRouletteBlockEntity) be).onMachineDestroyed();
            }
            clearSurroundingParts(world, pos);
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    static boolean isClearing() {
        return Boolean.TRUE.equals(CLEARING.get());
    }

    static void clearEntireMachineFromPart(World world, BlockPos centerPos, BlockPos brokenPartPos, boolean dropItem) {
        if (world.isClient || isClearing() || !world.isChunkLoaded(centerPos)) {
            return;
        }
        BlockState centerState = world.getBlockState(centerPos);
        if (!centerState.isOf(MoleRoulette.MACHINE)) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            BlockEntity be = LoadedBlocks.entity(world, centerPos);
            if (be instanceof MoleRouletteBlockEntity) {
                ((MoleRouletteBlockEntity) be).onMachineDestroyed();
            }
            if (!world.setBlockState(centerPos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS)) {
                return;
            }
            if (dropItem && MoleRoulette.MACHINE_ITEM != null) {
                Block.dropStack(world, centerPos, new ItemStack(MoleRoulette.MACHINE_ITEM));
            }
            for (int dy = 0; dy < 3; dy++) for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = centerPos.add(dx, dy, dz);
                    if (p.equals(brokenPartPos) || !world.isChunkLoaded(p)) {
                        continue;
                    }
                    BlockState st = world.getBlockState(p);
                    if (st.isOf(MoleRoulette.MACHINE_PART)
                            && MoleRoulettePartBlock.centerPosOf(p, st).equals(centerPos)) {
                        world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS);
                    }
                }
            }
        } finally {
            CLEARING.set(Boolean.FALSE);
        }
    }

    private static void clearSurroundingParts(World world, BlockPos centerPos) {
        if (world.isClient || isClearing()) {
            return;
        }
        CLEARING.set(Boolean.TRUE);
        try {
            for (int dy = 0; dy < 3; dy++) for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dy == 0 && dx == 0 && dz == 0) {
                        continue;
                    }
                    BlockPos p = centerPos.add(dx, dy, dz);
                    if (!world.isChunkLoaded(p)) {
                        continue;
                    }
                    BlockState part = world.getBlockState(p);
                    if (part.isOf(MoleRoulette.MACHINE_PART)
                            && MoleRoulettePartBlock.centerPosOf(p, part).equals(centerPos)) {
                        world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL | Block.SKIP_DROPS);
                    }
                }
            }
        } finally {
            CLEARING.set(Boolean.FALSE);
        }
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new MoleRouletteBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        return world.isClient ? null : validateTicker(type, MoleRoulette.MACHINE_TYPE, MoleRouletteBlockEntity::tickServer);
    }

    public static int aimedHole(PlayerEntity player, MoleRouletteBlockEntity machine, boolean below) {
        Vec3d eye = player.getEyePos().subtract(Vec3d.ofBottomCenter(machine.getPos()));
        Vec3d d = player.getRotationVec(1);
        return MoleRouletteGeometry.pickRay(eye.x, eye.y, eye.z, d.x, d.y, d.z,
                facingToYawDegrees(machine.facing()), below);
    }

    public static int facingToYawDegrees(Direction facing) {
        if (facing == Direction.EAST) return 90;
        if (facing == Direction.SOUTH) return 180;
        if (facing == Direction.WEST) return 270;
        return 0;
    }
}
