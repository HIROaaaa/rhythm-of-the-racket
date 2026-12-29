package io.github.hiroaaaa.ballsports.sport.hockey.item;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyBoardBlock;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyGoalBlock;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyGoalBlockEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyIceBlock;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.List;

/**
 * One-click compact 3v3 enclosed ice hockey rink builder (34x20 interior ice sheet).
 * Reuses StructureBuilderHelper for 3D X-ray preview on RMB and safe build on Sneak+RMB.
 * Uses solid opaque 2-block white arena boards + 1-block iron bar top rail to avoid glass shader sorting.
 */
public final class HockeyRinkBuilderItem extends Item {
    public static final int HALF_LEN = 17;
    public static final int HALF_WID = 10;
    public static final int SCOREBOARD_IU = 0;
    public static final int SCOREBOARD_IW = 10;
    public static final int SCOREBOARD_DY = 3;
    public static final int RED_GATE_IU = -7;
    public static final int BLUE_GATE_IU = 6;
    public static final int SIDELINE_OUTER_IW = 13;

    private static final StructureBuilderHelper.Spec BUILD_SPEC = new StructureBuilderHelper.Spec(
            1, 42, 14, 0, 5, 21, 2, 1,
            64, 9.0, 1.4, 9.0,
            0.55F, 1.2F, 0.50F, 1.3F);

    public static StructureBuilderHelper.Spec buildSpec() {
        return BUILD_SPEC;
    }

    public static BlockPos scoreboardPos(BlockPos originFloor, boolean alongX) {
        return rinkPos(originFloor.getX(), originFloor.getY(), originFloor.getZ(),
                alongX, SCOREBOARD_IU, SCOREBOARD_IW, SCOREBOARD_DY);
    }

    public static Direction scoreboardFacing(boolean alongX) {
        return alongX ? Direction.NORTH : Direction.WEST;
    }

    public static BlockPos redGatePos(BlockPos originFloor, boolean alongX) {
        return rinkPos(originFloor.getX(), originFloor.getY(), originFloor.getZ(), alongX, RED_GATE_IU, SCOREBOARD_IW, 1);
    }

    public static BlockPos blueGatePos(BlockPos originFloor, boolean alongX) {
        return rinkPos(originFloor.getX(), originFloor.getY(), originFloor.getZ(), alongX, BLUE_GATE_IU, SCOREBOARD_IW, 1);
    }

    public static boolean isPlayerGateIu(int iu) {
        return iu == RED_GATE_IU || iu == BLUE_GATE_IU;
    }

    public HockeyRinkBuilderItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.ballsports.hockey_rink_builder.tip1").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable("item.ballsports.hockey_rink_builder.tip2").formatted(Formatting.GRAY));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        return ActionResult.PASS;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        return StructureBuilderHelper.handleUse(
                this, world, player, hand, BUILD_SPEC,
                Text.translatable("message.ballsports.hall_out_of_bounds"),
                Text.translatable("message.ballsports.card_parlor_blocked"),
                Text.translatable("message.ballsports.hockey.rink_built"),
                false, null, null,
                (serverWorld, user, base, forward, right) -> {
                    BlockPos origin = base.offset(forward, 22);
                    return buildRink(serverWorld, origin, forward);
                },
                null);
    }

    /** Builds the exact symmetric 34x20 enclosed rink anchored at integer corner origin (ox, floorY, oz). */
    public static boolean buildRink(World world, BlockPos originFloor, Direction forward) {
        boolean alongX = forward.getAxis() == Direction.Axis.X;
        int ox = originFloor.getX();
        int oy = originFloor.getY();
        int oz = originFloor.getZ();

        // Clear volume including 1.10m goal pockets, integrated sideline referee wing, and overhead clearance
        BlockState air = Blocks.AIR.getDefaultState();
        for (int iu = -20; iu <= 19; iu++) {
            for (int iw = -11; iw <= SIDELINE_OUTER_IW; iw++) {
                for (int dy = 1; dy <= 5; dy++) {
                    BlockPos p = rinkPos(ox, oy, oz, alongX, iu, iw, dy);
                    if (!world.isAir(p)) {
                        StructureBuilderHelper.setBlockIfBreakable(world, p, air, Block.NOTIFY_LISTENERS);
                    }
                }
            }
        }

        BlockState icePlain = Hockey.ICE_BLOCK.getDefaultState().with(HockeyIceBlock.PATTERN, HockeyIceBlock.Pattern.PLAIN);
        BlockState iceRedLine = Hockey.ICE_BLOCK.getDefaultState().with(HockeyIceBlock.PATTERN,
                alongX ? HockeyIceBlock.Pattern.RED_LINE : HockeyIceBlock.Pattern.RED_LINE_Z);
        BlockState iceBlueLine = Hockey.ICE_BLOCK.getDefaultState().with(HockeyIceBlock.PATTERN,
                alongX ? HockeyIceBlock.Pattern.BLUE_LINE : HockeyIceBlock.Pattern.BLUE_LINE_Z);
        BlockState iceFaceoff = Hockey.ICE_BLOCK.getDefaultState().with(HockeyIceBlock.PATTERN, HockeyIceBlock.Pattern.FACEOFF_RED);
        BlockState iceCrease = Hockey.ICE_BLOCK.getDefaultState().with(HockeyIceBlock.PATTERN, HockeyIceBlock.Pattern.CREASE_BLUE);

        BlockState boardNeutral = Hockey.BOARD_BLOCK.getDefaultState().with(HockeyBoardBlock.TRIM, HockeyBoardBlock.Trim.NEUTRAL);
        BlockState boardRed = Hockey.BOARD_BLOCK.getDefaultState().with(HockeyBoardBlock.TRIM, HockeyBoardBlock.Trim.RED);
        BlockState boardBlue = Hockey.BOARD_BLOCK.getDefaultState().with(HockeyBoardBlock.TRIM, HockeyBoardBlock.Trim.BLUE);
        BlockState rail = Blocks.IRON_BARS.getDefaultState();
        BlockState gate = Blocks.BIRCH_FENCE_GATE.getDefaultState()
                .with(FenceGateBlock.FACING, scoreboardFacing(alongX))
                .with(FenceGateBlock.OPEN, Boolean.TRUE);
        BlockState walkway = Blocks.POLISHED_ANDESITE.getDefaultState();
        BlockState quartzSlab = Blocks.QUARTZ_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState lantern = Blocks.SEA_LANTERN.getDefaultState();
        BlockState stepPlusU = Blocks.POLISHED_ANDESITE_STAIRS.getDefaultState()
                .with(StairsBlock.FACING, alongX ? Direction.EAST : Direction.SOUTH);
        BlockState stepMinusU = Blocks.POLISHED_ANDESITE_STAIRS.getDefaultState()
                .with(StairsBlock.FACING, alongX ? Direction.WEST : Direction.NORTH);

        // Floor layer: 34x20 exact interior ice + goal pockets + perimeter foundation + stepped sideline referee apron
        for (int iu = -20; iu <= 19; iu++) {
            for (int iw = -11; iw <= SIDELINE_OUTER_IW; iw++) {
                boolean insideIce = iu >= -17 && iu <= 16 && iw >= -10 && iw <= 9;
                boolean insidePocketFloor = ((iu == -18 || iu == -19) || (iu == 17 || iu == 18)) && iw >= -2 && iw <= 1;
                boolean insideBackFoundation = (iu == -20 || iu == 19) && iw >= -3 && iw <= 2;
                boolean perimeterBoard = (iu >= -18 && iu <= 17 && (iw == -11 || iw == 10))
                        || (iw >= -11 && iw <= 10 && (iu == -18 || iu == 17));
                boolean sidelineApron = (iw == 11 && iu >= -18 && iu <= 17)
                        || (iw == 12 && iu >= -12 && iu <= 11)
                        || (iw == 13 && iu >= -6 && iu <= 5);
                if (!insideIce && !insidePocketFloor && !insideBackFoundation && !perimeterBoard && !sidelineApron) {
                    continue;
                }
                BlockPos floor = rinkPos(ox, oy, oz, alongX, iu, iw, 0);
                if (insideIce) {
                    StructureBuilderHelper.setBlockIfBreakable(world, floor,
                            pickIcePattern(iu, iw, icePlain, iceRedLine, iceBlueLine, iceFaceoff, iceCrease),
                            Block.NOTIFY_LISTENERS);
                } else if (insidePocketFloor) {
                    StructureBuilderHelper.setBlockIfBreakable(world, floor, icePlain, Block.NOTIFY_LISTENERS);
                } else if (sidelineApron) {
                    StructureBuilderHelper.setBlockIfBreakable(world, floor, walkway, Block.NOTIFY_LISTENERS);
                } else {
                    StructureBuilderHelper.setBlockIfBreakable(world, floor, boardNeutral, Block.NOTIFY_LISTENERS);
                }
            }
        }

        // 2-block solid opaque boards + 1-block slim iron-bar top rail (open scorer's desk window on center sideline)
        for (int iu = -18; iu <= 17; iu++) {
            for (int iw = -11; iw <= 10; iw++) {
                boolean isSide = (iw == -11 || iw == 10);
                boolean isEnd = (iu == -18 || iu == 17);
                if (!isSide && !isEnd) {
                    continue;
                }
                boolean isGoalOpening = isEnd && iw >= -2 && iw <= 1;
                boolean isPlayerGate = (iw == SCOREBOARD_IW && isPlayerGateIu(iu));
                BlockState trimBoard = iu < -6 ? boardRed : (iu > 5 ? boardBlue : boardNeutral);
                if (isPlayerGate) {
                    // Walk-through bench gate: players pass smoothly to walkway/stairs/outside while HockeyPhysics seals |w| <= 10.
                    StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, iw, 1), gate, Block.NOTIFY_LISTENERS);
                } else if (!isGoalOpening) {
                    StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, iw, 1), trimBoard, Block.NOTIFY_LISTENERS);
                    StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, iw, 2), boardNeutral, Block.NOTIFY_LISTENERS);
                }
                boolean isScorerWindow = (iw == 10 && iu >= -3 && iu <= 2);
                if (isScorerWindow) {
                    if (iu != SCOREBOARD_IU) {
                        StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, iw, 3), quartzSlab, Block.NOTIFY_LISTENERS);
                    }
                } else {
                    StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, iw, 3), rail, Block.NOTIFY_LISTENERS);
                }
            }
        }

        // Integrated low-profile referee/scorer's box (iu in [-6, 5], iw in [11, 13]) + stepped team bench wings
        for (int iu = -5; iu <= 4; iu++) {
            StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, 11, 1), walkway, Block.NOTIFY_LISTENERS);
            BlockState backTile = (iu == -4 || iu == 3) ? lantern : walkway;
            StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, 12, 1), backTile, Block.NOTIFY_LISTENERS);
        }
        StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, -6, 11, 1), stepPlusU, Block.NOTIFY_LISTENERS);
        StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, -6, 12, 1), stepPlusU, Block.NOTIFY_LISTENERS);
        StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, 5, 11, 1), stepMinusU, Block.NOTIFY_LISTENERS);
        StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, 5, 12, 1), stepMinusU, Block.NOTIFY_LISTENERS);
        for (int iu = -6; iu <= 5; iu++) {
            StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, 13, 1), boardNeutral, Block.NOTIFY_LISTENERS);
            BlockState cap = (iu >= -4 && iu <= 3) ? boardNeutral : quartzSlab;
            StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, 13, 2), cap, Block.NOTIFY_LISTENERS);
        }
        // Symmetric stepped team bench wings matching red/blue zone trim (iu = -7 and 6 remain open exit passages)
        for (int iu = -12; iu <= -8; iu++) {
            StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, 12, 1),
                    iu == -12 ? quartzSlab : boardRed, Block.NOTIFY_LISTENERS);
            if (iu >= -10 && iu <= -8) {
                StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, 11, 1), quartzSlab, Block.NOTIFY_LISTENERS);
            }
        }
        for (int iu = 7; iu <= 11; iu++) {
            StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, 12, 1),
                    iu == 11 ? quartzSlab : boardBlue, Block.NOTIFY_LISTENERS);
            if (iu >= 7 && iu <= 9) {
                StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, iu, 11, 1), quartzSlab, Block.NOTIFY_LISTENERS);
            }
        }

        // Solid enclosure backing directly behind both 1.10m goal pockets (prevents leaks without blocking goal posts)
        for (int side = -1; side <= 1; side += 2) {
            int backIu = side < 0 ? -20 : 19;
            BlockState trim = side < 0 ? boardRed : boardBlue;
            for (int iw = -3; iw <= 2; iw++) {
                StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, backIu, iw, 1), trim, Block.NOTIFY_LISTENERS);
                StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, backIu, iw, 2), boardNeutral, Block.NOTIFY_LISTENERS);
                StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, backIu, iw, 3), rail, Block.NOTIFY_LISTENERS);
            }
            int pStart = side < 0 ? -19 : 17;
            int pEnd = side < 0 ? -18 : 18;
            for (int pocketIu = pStart; pocketIu <= pEnd; pocketIu++) {
                StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, pocketIu, -3, 1), trim, Block.NOTIFY_LISTENERS);
                StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, pocketIu, -3, 2), boardNeutral, Block.NOTIFY_LISTENERS);
                StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, pocketIu, 2, 1), trim, Block.NOTIFY_LISTENERS);
                StructureBuilderHelper.setBlockIfBreakable(world, rinkPos(ox, oy, oz, alongX, pocketIu, 2, 2), boardNeutral, Block.NOTIFY_LISTENERS);
            }
        }

        HockeyRinkSpec spec = HockeyRinkSpec.standard(ox, oy + 1.0, oz, alongX);

        // Place master HockeyGoalBlock anchors + invisible entity-aware collision shell
        for (int side = -1; side <= 1; side += 2) {
            int anchorIu = side < 0 ? -18 : 17;
            BlockPos goalAnchor = rinkPos(ox, oy, oz, alongX, anchorIu, 0, 1);
            StructureBuilderHelper.setBlockIfBreakable(world, goalAnchor,
                    Hockey.GOAL_BLOCK.getDefaultState(), Block.NOTIFY_ALL);
            if (LoadedBlocks.entity(world, goalAnchor) instanceof HockeyGoalBlockEntity) {
                ((HockeyGoalBlockEntity) LoadedBlocks.entity(world, goalAnchor)).configure(spec, side);
            }
            HockeyGoalBlock.populateHelperParts(world, spec, side, goalAnchor);
        }

        // Mount and auto-bind the integrated hockey ScoreboardBlock on the center-line scorer's desk
        BlockPos boardPos = scoreboardPos(originFloor, alongX);
        StructureBuilderHelper.setBlockIfBreakable(world, boardPos,
                ModBlocks.SCOREBOARD.getDefaultState().with(ScoreboardBlock.FACING, scoreboardFacing(alongX)),
                Block.NOTIFY_ALL);
        if (LoadedBlocks.entity(world, boardPos) instanceof ScoreboardBlockEntity) {
            ((ScoreboardBlockEntity) LoadedBlocks.entity(world, boardPos)).configureHockey();
        }

        // Spawn one ready-to-shoot puck on the center faceoff dot
        if (world instanceof ServerWorld) {
            HockeyPuckEntity puck = new HockeyPuckEntity(Hockey.PUCK_ENTITY, world);
            puck.setItemBacked(false);
            puck.bindRink(spec);
            puck.placeAtLocal(0.0, spec.puckCenterY, 0.0);
            world.spawnEntity(puck);
        }
        return true;
    }

    private static BlockState pickIcePattern(int iu, int iw,
                                             BlockState plain, BlockState redLine, BlockState blueLine,
                                             BlockState faceoff, BlockState crease) {
        // Center faceoff spot & red center line
        if ((iu == -1 || iu == 0) && (iw == -1 || iw == 0)) {
            return faceoff;
        }
        if (iu == -1 || iu == 0) {
            return redLine;
        }
        // Double blue lines dividing neutral and attacking zones
        if (iu == -6 || iu == 5) {
            return blueLine;
        }
        // Four corner zone faceoff dots
        if ((iu == -12 || iu == 11) && (iw == -6 || iw == 5)) {
            return faceoff;
        }
        // Compact blue goal creases proportioned to the 2.50m goal mouth
        boolean redCrease = (iu >= -17 && iu <= -16) && (iw == -1 || iw == 0);
        boolean blueCrease = (iu >= 15 && iu <= 16) && (iw == -1 || iw == 0);
        if (redCrease || blueCrease) {
            return crease;
        }
        return plain;
    }

    private static BlockPos rinkPos(int ox, int oy, int oz, boolean alongX, int iu, int iw, int dy) {
        return alongX
                ? new BlockPos(ox + iu, oy + dy, oz + iw)
                : new BlockPos(ox + iw, oy + dy, oz + iu);
    }
}
