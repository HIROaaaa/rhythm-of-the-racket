package io.github.hiroaaaa.ballsports.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.card.CardTableBlock;
import io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonNetBlock;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballHomeRunBoardBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongNetBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleySurface;
import io.github.hiroaaaa.ballsports.core.registry.CourtFinish;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCourtBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCoreBlock;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonHallBuilderItem;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRoulettePartBlock;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlock;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import net.minecraft.block.MapColor;
import net.minecraft.sound.BlockSoundGroup;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import org.junit.jupiter.api.Test;

/**
 * Chunk light and mesh workers call the shape/light query entry points while a chunk is still
 * loading. Those entry points must resolve from the block state alone: reading a neighbouring
 * block or a block entity makes the worker wait on the main thread, which is itself waiting for
 * the worker, and the world load freezes at 0%.
 *
 * <p>Every legal state of the multi-block tables is probed against a poisoned view that only
 * answers for the queried position and fails loudly on anything else.
 */
class BlockLightThreadSafetyTest {

    private static final BlockPos ORIGIN = new BlockPos(8, 64, 8);
    private static final ShapeContext CONTEXT;

    static {
        // Block states and ShapeContext pull in vanilla registry-backed statics. The full
        // Bootstrap.initialize() cannot run on the yarn-remapped common test classpath (vanilla
        // MobEntity fails verification after the package split), so only the bootstrap flag is
        // raised and the handful of registries these queries touch initialise on demand.
        try {
            SharedConstants.createGameVersion();
            Field initialized = Bootstrap.class.getDeclaredField("initialized");
            initialized.setAccessible(true);
            initialized.setBoolean(null, true);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
        CONTEXT = ShapeContext.absent();
    }

    @Test
    void tableShapesNeverQueryNeighbouringBlocksOrBlockEntities() {
        List<Block> blocks = Arrays.asList(
                new BilliardsTableBlock(settings()),
                new BilliardsTablePartBlock(settings()),
                new SnookerTableBlock(settings()),
                new SnookerTablePartBlock(settings()),
                new XiangqiTableBlock(settings()),
                new XiangqiTablePartBlock(settings()),
                new CardTableBlock(settings()),
                new CardTablePartBlock(settings()),
                new PingPongTableBlock(settings()),
                new GiantPingPongTableBlock(settings()),
                new GiantPingPongNetBlock(settings()),
                new BadmintonNetBlock(settings()),
                new MahjongTableBlock(settings()),
                new MahjongTablePartBlock(settings()),
                new ScoreboardBlock(settings()),
                new io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongCoreBlock(settings()),
                new io.github.hiroaaaa.ballsports.sport.pingpong.block.RacketWorkbenchBlock(settings()),
                new io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlock(settings()),
                new io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlock(settings()),
                new io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlock(settings()),
                new io.github.hiroaaaa.ballsports.moleroulette.MoleRoulettePartBlock(settings()),
                new BaseballHomeRunBoardBlock(settings()));

        int probed = 0;
        for (Block block : blocks) {
            for (BlockState state : block.getStateManager().getStates()) {
                probe(state);
                probed++;
            }
        }
        assertTrue(probed > 500, "expected a broad sweep of legal table states, probed " + probed);
    }

    @Test
    void moleCabinetOffsetsAndLightAreStateOnly() {
        BlockView poison = poisonedWorld(null);
        Block part = new MoleRoulettePartBlock(settings());
        assertEquals(108, part.getStateManager().getStates().size());
        for (BlockState state : part.getStateManager().getStates()) {
            probe(state, poison);
            int dx = state.get(MoleRoulettePartBlock.DX)-1;
            int dz = state.get(MoleRoulettePartBlock.DZ)-1;
            int dy = state.get(MoleRoulettePartBlock.DY);
            assertEquals(ORIGIN, MoleRoulettePartBlock.centerPosOf(ORIGIN.add(dx, dy, dz), state));
            VoxelShape collision = state.getCollisionShape(poison, ORIGIN, CONTEXT);
            double floor = MoleRouletteGeometry.FLOOR_Y;
            if (dy == 0) assertEquals(floor, collision.getBoundingBoxes().stream()
                    .filter(box -> box.minX < .5 && box.maxX > .5 && box.minZ < .5 && box.maxZ > .5)
                    .mapToDouble(box -> box.maxY).max().orElse(-1), 1e-8);
            for (net.minecraft.util.math.Box box : collision.getBoundingBoxes()) {
                if (box.offset(dx-.5, dy, dz-.5).intersects(new net.minecraft.util.math.Box(
                        -1.37499, floor+1e-6, -1.37499, 1.37499, floor+2.05, 1.37499))) {
                    throw new AssertionError("intrusion into basement " + state + " " + box);
                }
            }
            if (dx == 0 && dz == 0 && dy == 1) assertTrue(collision.isEmpty());
            if (dy != 2) continue;
            int yaw = MoleRouletteBlock.facingToYawDegrees(state.get(MoleRoulettePartBlock.FACING));
            for (int hole = 0; hole < 3; hole++) {
                double[] offset = MoleRouletteGeometry.localToWorldCenterOffset(
                        MoleRouletteGeometry.holeLocalX(hole), MoleRouletteGeometry.holeLocalZ(hole), yaw);
                double x = offset[0]+.5-dx, z = offset[1]+.5-dz;
                net.minecraft.util.math.Box shaft = new net.minecraft.util.math.Box(x-.3, 0, z-.3, x+.3, 1, z+.3);
                for (net.minecraft.util.math.Box box : collision.getBoundingBoxes()) {
                    assertTrue(!box.intersects(shaft), "player shaft obstructed at " + state);
                }
            }
        }
    }

    @Test
    void tabletopNeverReadsEvenItsOwnPosition() {
        int count=0;
        BlockView poison=poisonedWorld(null);
        for (Block block:Arrays.asList(new CardTableBlock(settings()),new CardTablePartBlock(settings()))) {
            for (BlockState state:block.getStateManager().getStates()) {
                probe(state,poison);
                VoxelShape fixed=state.getCollisionShape(poison,ORIGIN,CONTEXT);
                org.junit.jupiter.api.Assertions.assertSame(fixed,state.getCollisionShape(poison,ORIGIN.up(),CONTEXT));
                count++;
            }
        }
        assertEquals(4*4*7*(1+25),count);
    }

    @Test
    void volleyballFloorNetAndPostNeverReadEvenTheirOwnPosition() {
        Block floor = new VolleySurface(VolleySurface.floorSettings().dynamicBounds());
        Block net = new VolleySurface.Net(settings());
        Block post = new VolleySurface.Post(settings());
        int probed = 0;
        for (Block block : Arrays.asList(floor, net, post, new VolleySurface.Sand(VolleySurface.Sand.sandSettings().dynamicBounds()),
                new VolleySurface(VolleySurface.baseSettings().dynamicBounds()))) {
            for (BlockState state : block.getStateManager().getStates()) {
                probe(state, poisonedWorld(null));
                probed++;
            }
        }
        assertEquals(180, probed);
        for (BlockState state : floor.getStateManager().getStates()) {
            int part = state.get(VolleySurface.PART);
            assertEquals(part == 7 || part >= 12 && part <= 15 ? 6 : 8, state.getLuminance());
        }
        BlockState wood = new Block(CourtFinish.volleyWood().dynamicBounds()).getDefaultState();
        probe(wood, poisonedWorld(null));
        assertEquals(6,wood.getLuminance());
        for (BlockState state : net.getStateManager().getStates()) {
            VoxelShape shape = state.getCollisionShape(poisonedWorld(null), ORIGIN);
            boolean upper = VolleySurface.Net.upper(state.get(VolleySurface.PART));
            assertEquals(upper ? 0 : .4, shape.getMin(Direction.Axis.Y), 1e-8);
            assertEquals(upper ? .4 : 1, shape.getMax(Direction.Axis.Y), 1e-8);
        }
    }

    @Test
    void litFloorStatesAreIndependentOfWorld() {
        int count = 0;
        for (Block block : Arrays.asList(
                new BadmintonCourtBlock(CourtFinish.floor(MapColor.GREEN, BlockSoundGroup.WOOL).dynamicBounds()),
                new BadmintonCoreBlock(CourtFinish.floor(MapColor.GREEN, BlockSoundGroup.WOOL).dynamicBounds()),
                new Block(CourtFinish.floor(MapColor.ORANGE, BlockSoundGroup.WOOD).dynamicBounds()),
                new Block(CourtFinish.floor(MapColor.CYAN, BlockSoundGroup.WOOL).dynamicBounds()),
                new Block(CourtFinish.floor(MapColor.BLUE, BlockSoundGroup.WOOL).dynamicBounds()),
                new Block(CourtFinish.floor(MapColor.WHITE, BlockSoundGroup.WOOL).dynamicBounds()),
                new Block(CourtFinish.floor(MapColor.GREEN, BlockSoundGroup.WOOL).dynamicBounds()),
                new Block(CourtFinish.floor(MapColor.ORANGE, BlockSoundGroup.WOOL).dynamicBounds()),
                new Block(CourtFinish.floor(MapColor.RED, BlockSoundGroup.WOOL).dynamicBounds()))) {
            for (BlockState state : block.getStateManager().getStates()) {
                probe(state, poisonedWorld(null));
                assertEquals(15,state.getLuminance());
                count++;
            }
        }
        assertEquals(247,count);
    }

    @Test
    void badmintonHallIncludesFoundationButNeverTouchesApproach() {
        for (int d=1;d<=47;d++) for (int w=-17;w<=17;w++) for (int y=-1;y<=24;y++)
            assertTrue(BadmintonHallBuilderItem.inside(d,w,y));
        assertTrue(!BadmintonHallBuilderItem.inside(0,0,0));
        assertTrue(!BadmintonHallBuilderItem.inside(48,0,0));
        assertTrue(!BadmintonHallBuilderItem.inside(24,-18,0));
        assertTrue(!BadmintonHallBuilderItem.inside(24,0,25));
    }

    /** A part's own state must resolve the same slice the anchor block reports for that facing. */
    @Test
    void partSlicesMatchTheAnchorBlockSlice() {
        BilliardsTableBlock pool = new BilliardsTableBlock(settings());
        BilliardsTablePartBlock poolPart = new BilliardsTablePartBlock(settings());
        SnookerTableBlock snooker = new SnookerTableBlock(settings());
        SnookerTablePartBlock snookerPart = new SnookerTablePartBlock(settings());
        for (Direction facing : Direction.Type.HORIZONTAL) {
            BlockState poolCenter = pool.getDefaultState().with(BilliardsTableBlock.FACING, facing);
            BlockState poolSlot = poolPart.getDefaultState().with(BilliardsTablePartBlock.FACING, facing);
            assertEquals(shapeOf(poolCenter).isEmpty(), shapeOf(poolSlot).isEmpty());
            assertEquals(shapeOf(poolCenter).getBoundingBox(), shapeOf(poolSlot).getBoundingBox());

            BlockState snookerCenter = snooker.getDefaultState().with(BilliardsTableBlock.FACING, facing);
            BlockState snookerSlot = snookerPart.getDefaultState().with(SnookerTablePartBlock.FACING, facing);
            assertEquals(shapeOf(snookerCenter).isEmpty(), shapeOf(snookerSlot).isEmpty());
            assertEquals(shapeOf(snookerCenter).getBoundingBox(), shapeOf(snookerSlot).getBoundingBox());
        }
    }

    @Test
    void unloadedBoundaryNeverFetchesState() {
        BlockPos edge = new BlockPos(15, 64, 15);
        BlockState own = new BilliardsTablePartBlock(settings()).getDefaultState();
        net.minecraft.world.WorldView world = (net.minecraft.world.WorldView) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{net.minecraft.world.WorldView.class},
                (proxy, method, args) -> {
                    if ("isChunkLoaded".equals(method.getName())) return edge.equals(args[0]);
                    if ("getBlockState".equals(method.getName()) && edge.equals(args[0])) return own;
                    throw new AssertionError(method.getName());
                });
        assertEquals(own, LoadedBlocks.stateIfLoaded(world, edge));
        org.junit.jupiter.api.Assertions.assertNull(LoadedBlocks.stateIfLoaded(world, edge.east()));
        org.junit.jupiter.api.Assertions.assertNull(LoadedBlocks.stateIfLoaded(world, edge.south()));
    }

    private static VoxelShape shapeOf(BlockState state) {
        return state.getOutlineShape(poisonedWorld(state), ORIGIN, CONTEXT);
    }

    private static AbstractBlock.Settings settings() {
        return AbstractBlock.Settings.create().dynamicBounds().nonOpaque();
    }

    private static void probe(BlockState state) {
        probe(state, poisonedWorld(null));
    }

    private static void probe(BlockState state, BlockView view) {
        try {
            state.getOutlineShape(view, ORIGIN, CONTEXT);
            state.getCollisionShape(view, ORIGIN, CONTEXT);
            state.getCollisionShape(view, ORIGIN);
            state.getCameraCollisionShape(view, ORIGIN, CONTEXT);
            state.getRaycastShape(view, ORIGIN);
            state.emitsRedstonePower();
            state.getCullingShape(view, ORIGIN);
            for (Direction side : Direction.values()) {
                state.getCullingFace(view, ORIGIN, side);
                state.isSideInvisible(state, side);
            }
            state.getOpacity(view, ORIGIN);
            state.isOpaqueFullCube(view, ORIGIN);
            state.isTransparent(view, ORIGIN);
            state.getAmbientOcclusionLightLevel(view, ORIGIN);
            state.getLuminance();
            state.hasSidedTransparency();
            state.isOpaque();
        } catch (AssertionError failure) {
            throw new AssertionError("shape/light query read the world for " + state, failure);
        }
    }

    /**
     * Answers only the queried position; every other block or block-entity request is a
     * main-thread dependency and fails immediately.
     */
    private static BlockView poisonedWorld(final BlockState originState) {
        return new BlockView() {
            @Override
            public BlockEntity getBlockEntity(BlockPos pos) {
                return fail("getBlockEntity", pos);
            }

            @Override
            public BlockState getBlockState(BlockPos pos) {
                if (originState != null && ORIGIN.equals(pos)) {
                    return originState;
                }
                return fail("getBlockState", pos);
            }

            @Override
            public FluidState getFluidState(BlockPos pos) {
                return fail("getFluidState", pos);
            }

            @Override
            public int getMaxLightLevel() {
                return 15;
            }

            @Override
            public int getLuminance(BlockPos pos) {
                return fail("getLuminance", pos);
            }

            @Override
            public int getHeight() {
                return 384;
            }

            @Override
            public int getBottomY() {
                return -64;
            }

            private <T> T fail(String method, BlockPos pos) {
                AssertionError failure = new AssertionError(
                        "shape/light query called " + method + "(" + pos + "); only the queried position may be read");
                failure.printStackTrace();
                throw failure;
            }
        };
    }

    @Test
    void rouletteColumnsAreNeverSuffocatingOrViewBlocking() {
        BlockView poison = poisonedWorld(null);
        Block anchor = new MoleRouletteBlock(settings()), part = new MoleRoulettePartBlock(settings());
        int count = 0;
        for (BlockState state : part.getStateManager().getStates()) {
            int x = state.get(MoleRoulettePartBlock.DX)-1;
            int z = state.get(MoleRoulettePartBlock.DZ)-1;
            int y = state.get(MoleRoulettePartBlock.DY);
            if (x == 0 && y == 0 && z == 0) state = anchor.getDefaultState()
                    .with(MoleRoulettePartBlock.FACING,state.get(MoleRoulettePartBlock.FACING));
            assertTrue(!state.shouldSuffocate(poison,ORIGIN) && !state.shouldBlockVision(poison,ORIGIN));
            assertTrue(!state.isFullCube(poison,ORIGIN) && !state.isOpaqueFullCube(poison,ORIGIN));
            assertTrue(!state.hasSidedTransparency());
            assertEquals(.6F,state.getBlock().getSlipperiness());
            assertEquals(1F,state.getBlock().getVelocityMultiplier());
            assertEquals(1F,state.getBlock().getJumpVelocityMultiplier());
            for (VoxelShape shape : Arrays.asList(state.getCollisionShape(poison,ORIGIN,CONTEXT),
                    state.getOutlineShape(poison,ORIGIN,CONTEXT))) {
                for (net.minecraft.util.math.Box box : shape.getBoundingBoxes()) {
                    assertTrue(!box.offset(x-.5,y,z-.5).intersects(new net.minecraft.util.math.Box(
                            -1.37499,.100001,-1.37499,1.37499,2.18749,1.37499)));
                }
                if (y == 0) for (double u : new double[]{.00001,.5,.99999}) {
                    for (double v : new double[]{.00001,.5,.99999}) {
                        if (Math.abs(x+u-.5) >= 1.375 || Math.abs(z+v-.5) >= 1.375) continue;
                        assertEquals(.1,shape.getBoundingBoxes().stream()
                                .filter(box -> box.minX<=u && box.maxX>=u && box.minZ<=v && box.maxZ>=v)
                                .mapToDouble(box -> box.maxY).max().orElse(-1),1e-8);
                    }
                }
            }
            count++;
        }
        assertEquals(27*4,count);
    }
}
