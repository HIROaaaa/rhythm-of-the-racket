package io.github.hiroaaaa.ballsports.sport.soccer.item;

import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.util.BuilderPreviewState;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.property.Properties;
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
 * One-click configurable soccer pitch builder reusing StructureBuilderHelper + BuilderPreviewClient.
 * Supports toggling between 3v3 Pitch (44x28, goal 5.6x2.9x2.2) and 5v5 Pitch (64x40, goal 6.8x3.2x2.6).
 * Places the mod's existing ScoreboardBlock right outside the halfway line and binds it automatically.
 */
public final class SoccerPitchBuilderItem extends Item {
    private static final String PRESET_NBT_KEY = "PitchPreset";
    public static final int HALF_LENGTH = 22;
    public static final int HALF_WIDTH = 14;
    public static final int GOAL_DEPTH = 3;
    public static final int BUFFER_BLOCKS = SoccerFieldSpec.PITCH_BUFFER_BLOCKS;
    public static final int TOTAL_HALF_DEPTH = HALF_LENGTH + BUFFER_BLOCKS + 1;
    public static final int TOTAL_HALF_WIDTH = HALF_WIDTH + BUFFER_BLOCKS + 1;

    public SoccerPitchBuilderItem() {
        super(new Settings().maxCount(1));
    }

    public static SoccerFieldSpec.Preset getPreset(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return SoccerFieldSpec.Preset.SMALL_3V3;
        }
        NbtComponent comp = stack.get(DataComponentTypes.CUSTOM_DATA);
        if (comp == null) {
            return SoccerFieldSpec.Preset.SMALL_3V3;
        }
        NbtCompound tag = comp.copyNbt();
        return SoccerFieldSpec.Preset.byId(tag.getInt(PRESET_NBT_KEY));
    }

    public static void setPreset(ItemStack stack, SoccerFieldSpec.Preset preset) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        final int id = (preset != null ? preset : SoccerFieldSpec.Preset.SMALL_3V3).id;
        NbtComponent.set(DataComponentTypes.CUSTOM_DATA, stack, tag -> tag.putInt(PRESET_NBT_KEY, id));
    }

    public static SoccerFieldSpec.Preset togglePreset(ItemStack stack, PlayerEntity player) {
        SoccerFieldSpec.Preset next = getPreset(stack).next();
        setPreset(stack, next);
        if (player instanceof ServerPlayerEntity) {
            BuilderPreviewState.clearAndNotify((ServerPlayerEntity) player);
        } else if (player != null) {
            BuilderPreviewState.clearPlayer(player.getUuid());
        }
        return next;
    }

    @Override
    public Text getName(ItemStack stack) {
        SoccerFieldSpec.Preset preset = getPreset(stack);
        return Text.translatable(preset == SoccerFieldSpec.Preset.STANDARD_5V5
                ? "item.ballsports.soccer_pitch_builder.name_5v5"
                : "item.ballsports.soccer_pitch_builder.name_3v3");
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        SoccerFieldSpec.Preset preset = getPreset(stack);
        tooltip.add(Text.translatable(preset == SoccerFieldSpec.Preset.STANDARD_5V5
                ? "item.ballsports.soccer_pitch_builder.mode_5v5"
                : "item.ballsports.soccer_pitch_builder.mode_3v3").formatted(Formatting.GOLD));
        tooltip.add(Text.translatable("item.ballsports.soccer_pitch_builder.tip1").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable("item.ballsports.soccer_pitch_builder.tip2").formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.ballsports.soccer_pitch_builder.tip3").formatted(Formatting.DARK_GRAY));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        return ActionResult.PASS;
    }

    private static StructureBuilderHelper.Spec specFor(SoccerFieldSpec.Preset preset) {
        int halfDepth = preset.totalHalfDepthBlocks();
        int halfWidth = preset.totalHalfWidthBlocks() + 1; // +1 apron slot for the halfway-line scoreboard
        return new StructureBuilderHelper.Spec(
                1, halfDepth * 2 + 1, halfWidth, 0, 5, halfDepth + 1, 2, 1,
                preset == SoccerFieldSpec.Preset.STANDARD_5V5 ? 104 : 72,
                preset == SoccerFieldSpec.Preset.STANDARD_5V5 ? 15.0 : 10.5,
                1.5,
                preset == SoccerFieldSpec.Preset.STANDARD_5V5 ? 10.5 : 7.5,
                0.65F, 1.15F, 0.55F, 1.25F);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        SoccerFieldSpec.Preset preset = getPreset(stack);
        StructureBuilderHelper.Spec buildSpec = specFor(preset);
        int halfDepth = preset.totalHalfDepthBlocks();
        return StructureBuilderHelper.handleUse(
                this, world, player, hand, buildSpec,
                Text.translatable("message.ballsports.hall_out_of_bounds"),
                Text.translatable("message.ballsports.card_parlor_blocked"),
                Text.translatable(preset == SoccerFieldSpec.Preset.STANDARD_5V5
                        ? "message.ballsports.soccer.pitch_built_5v5"
                        : "message.ballsports.soccer.pitch_built"),
                false, null, null,
                (serverWorld, user, base, forward, right) -> {
                    BlockPos center = base.offset(forward, halfDepth + 1);
                    return buildPitch(serverWorld, user, center, forward, preset);
                },
                null);
    }

    public static boolean buildPitch(World world, PlayerEntity player, BlockPos centerFloor, Direction forward) {
        return buildPitch(world, player, centerFloor, forward, SoccerFieldSpec.Preset.SMALL_3V3);
    }

    public static boolean buildPitch(World world, PlayerEntity player, BlockPos centerFloor, Direction forward,
                                     SoccerFieldSpec.Preset preset) {
        SoccerFieldSpec.Preset safePreset = preset != null ? preset : SoccerFieldSpec.Preset.SMALL_3V3;
        Direction right = forward.rotateYClockwise();
        boolean alongX = forward.getAxis() == Direction.Axis.X;

        int halfLen = safePreset.halfLengthBlocks();
        int halfWid = safePreset.halfWidthBlocks();
        int goalDepthBlocks = safePreset.goalDepthBlocks();
        int bufferBlocks = SoccerFieldSpec.PITCH_BUFFER_BLOCKS;
        int totalHalfDepth = safePreset.totalHalfDepthBlocks();
        int totalHalfWidth = safePreset.totalHalfWidthBlocks();

        // Clear build volume safely (includes 4-block outer turf buffer, perimeter curb, and scoreboard slot).
        BlockState air = Blocks.AIR.getDefaultState();
        for (int u = -totalHalfDepth; u <= totalHalfDepth; u++) {
            for (int w = -totalHalfWidth; w <= totalHalfWidth + 1; w++) {
                BlockPos pBase = centerFloor.offset(forward, u).offset(right, w);
                for (int y = 1; y <= 5; y++) {
                    BlockPos p = pBase.up(y);
                    if (!world.isAir(p)) {
                        StructureBuilderHelper.setBlockIfBreakable(world, p, air, Block.NOTIFY_LISTENERS);
                    }
                }
            }
        }

        BlockState lightTurf = Blocks.LIME_CONCRETE.getDefaultState();
        BlockState darkTurf = Blocks.GREEN_CONCRETE.getDefaultState();
        BlockState bufferBorder = Blocks.MOSS_BLOCK.getDefaultState();
        BlockState whiteLine = Blocks.WHITE_CONCRETE.getDefaultState();
        BlockState apron = Blocks.GRAY_CONCRETE.getDefaultState();
        BlockState fenceBase = Blocks.LIGHT_GRAY_CONCRETE.getDefaultState();
        BlockState fenceBar = Blocks.IRON_BARS.getDefaultState();

        for (int u = -totalHalfDepth; u <= totalHalfDepth; u++) {
            for (int w = -totalHalfWidth; w <= totalHalfWidth; w++) {
                BlockPos floor = centerFloor.offset(forward, u).offset(right, w);
                int au = Math.abs(u);
                int aw = Math.abs(w);
                boolean insidePitch = au <= halfLen && aw <= halfWid;
                boolean insideBuffer = !insidePitch && au <= halfLen + bufferBlocks && aw <= halfWid + bufferBlocks;

                if (insidePitch) {
                    boolean stripe = ((u + halfLen) / 2) % 2 == 0;
                    BlockState tile = stripe ? lightTurf : darkTurf;
                    if (isLineTile(u, w, halfLen, halfWid, safePreset)) {
                        tile = whiteLine;
                    }
                    StructureBuilderHelper.setBlockIfBreakable(world, floor, tile, Block.NOTIFY_LISTENERS);
                } else if (insideBuffer) {
                    boolean outerEdge = (au == halfLen + bufferBlocks || aw == halfWid + bufferBlocks);
                    StructureBuilderHelper.setBlockIfBreakable(world, floor,
                            outerEdge ? bufferBorder : darkTurf, Block.NOTIFY_LISTENERS);
                } else {
                    StructureBuilderHelper.setBlockIfBreakable(world, floor, apron, Block.NOTIFY_LISTENERS);
                }

                // Continuous outer safety curb outside the 4-block turf buffer so balls never roll off cliffs.
                boolean outerSideWall = aw == totalHalfWidth && au <= totalHalfDepth;
                boolean outerEndWall = au == totalHalfDepth && aw <= totalHalfWidth;
                if (outerSideWall || outerEndWall) {
                    StructureBuilderHelper.setBlockIfBreakable(world, floor.up(1), fenceBase, Block.NOTIFY_LISTENERS);
                    StructureBuilderHelper.setBlockIfBreakable(world, floor.up(2), fenceBar, Block.NOTIFY_LISTENERS);
                }
            }
        }

        // Exact world spec centered on top of turf floor (y = centerFloor.getY() + 1.0).
        double turfTopY = centerFloor.getY() + 1.0;
        double originX = centerFloor.getX() + 0.5;
        double originZ = centerFloor.getZ() + 0.5;
        SoccerFieldSpec field = SoccerFieldSpec.forPreset(safePreset, originX, turfTopY, originZ, alongX);

        // Place master SoccerGoalNetBlock + solid entity-aware collision shell aligned flush with the white goal line.
        for (int side = -1; side <= 1; side += 2) {
            int goalBackU = side * (halfLen + goalDepthBlocks);
            BlockPos goalAnchor = centerFloor.offset(forward, goalBackU).up(1);
            int axisSign = alongX ? forward.getOffsetX() : forward.getOffsetZ();
            int worldGoalSide = side * (axisSign >= 0 ? 1 : -1);
            Direction inwardFacing = side > 0 ? forward.getOpposite() : forward;
            StructureBuilderHelper.setBlockIfBreakable(world, goalAnchor,
                    Soccer.GOAL_NET.getDefaultState().with(Properties.HORIZONTAL_FACING, inwardFacing),
                    Block.NOTIFY_ALL);
            if (LoadedBlocks.entity(world, goalAnchor) instanceof SoccerGoalNetBlockEntity) {
                ((SoccerGoalNetBlockEntity) LoadedBlocks.entity(world, goalAnchor)).configure(field, worldGoalSide);
            }
            io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlock.populateHelperParts(
                    world, field, worldGoalSide, goalAnchor);
        }

        // Place existing mod ScoreboardBlock outside the outer buffer edge on the halfway line.
        BlockPos boardFloor = centerFloor.offset(right, totalHalfWidth + 1);
        StructureBuilderHelper.setBlockIfBreakable(world, boardFloor, apron, Block.NOTIFY_LISTENERS);
        BlockPos boardStand = boardFloor.up(1);
        StructureBuilderHelper.setBlockIfBreakable(world, boardStand, fenceBase, Block.NOTIFY_LISTENERS);
        BlockPos boardPos = boardFloor.up(2);
        StructureBuilderHelper.setBlockIfBreakable(world, boardPos,
                ModBlocks.SCOREBOARD.getDefaultState().with(ScoreboardBlock.FACING, right.getOpposite()),
                Block.NOTIFY_ALL);
        if (LoadedBlocks.entity(world, boardPos) instanceof ScoreboardBlockEntity) {
            ((ScoreboardBlockEntity) LoadedBlocks.entity(world, boardPos))
                    .configureForSoccer(centerFloor.up(1), alongX, safePreset.id);
        }

        // Spawn one ready-to-kick soccer ball right on the center spot!
        if (world instanceof net.minecraft.server.world.ServerWorld) {
            SoccerBallEntity ball = new SoccerBallEntity(Soccer.BALL_ENTITY, world);
            ball.bindField(field);
            ball.bindScoreboard(boardPos);
            ball.setPosition(field.originX, field.originY, field.originZ);
            ball.resetToCenter();
            world.spawnEntity(ball);
        }

        if (player != null && player.getBlockY() <= centerFloor.getY()
                && field.isInsidePitchOrGoals(player.getX(), centerFloor.getY(), player.getZ(), 1.5)) {
            player.requestTeleport(player.getX(), turfTopY + 0.02, player.getZ());
        }
        if (player != null && !world.isClient) {
            player.sendMessage(Text.translatable("message.ballsports.soccer.scoreboard_placed")
                    .formatted(Formatting.AQUA), false);
        }
        return true;
    }

    private static boolean isLineTile(int u, int w, int halfLen, int halfWid, SoccerFieldSpec.Preset preset) {
        int au = Math.abs(u);
        int aw = Math.abs(w);
        if (au == halfLen || aw == halfWid || u == 0) {
            return true;
        }
        double distCenter = Math.hypot(u, w);
        if (Math.abs(distCenter - preset.centerCircleRadius) <= 0.45) {
            return true;
        }
        int penDepth = (int) Math.round(preset.penaltyAreaDepth);
        int penHalfW = (int) Math.round(preset.penaltyAreaWidth * 0.5);
        int penSpot = (int) Math.round(preset.penaltySpotDist);
        if (au >= halfLen - penDepth && au <= halfLen && aw == penHalfW) {
            return true;
        }
        if (au == halfLen - penDepth && aw <= penHalfW) {
            return true;
        }
        int goalAreaDepth = (int) Math.round(preset.goalAreaDepth);
        int goalAreaHalfW = (int) Math.round(preset.goalAreaWidth * 0.5);
        if (au >= halfLen - goalAreaDepth && au <= halfLen && aw == goalAreaHalfW) {
            return true;
        }
        if (au == halfLen - goalAreaDepth && aw <= goalAreaHalfW) {
            return true;
        }
        if (au == halfLen - penSpot && aw == 0) {
            return true;
        }
        return false;
    }
}
