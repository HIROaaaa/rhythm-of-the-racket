package io.github.hiroaaaa.ballsports.sport.soccer.item;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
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
 * Default footprint: 32x20 striped pitch, white markings, low rebound fence, and two CCD-matched goals.
 */
public final class SoccerPitchBuilderItem extends Item {
    public static final int HALF_LENGTH = 16;
    public static final int HALF_WIDTH = 10;
    public static final int GOAL_DEPTH = 2;
    public static final int TOTAL_HALF_DEPTH = HALF_LENGTH + GOAL_DEPTH + 1;
    public static final int TOTAL_HALF_WIDTH = HALF_WIDTH + 1;

    public SoccerPitchBuilderItem() {
        super(new Settings().maxCount(1));
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("item.ballsports.soccer_pitch_builder.tip1").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable("item.ballsports.soccer_pitch_builder.tip2").formatted(Formatting.GRAY));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        return ActionResult.PASS;
    }

    private StructureBuilderHelper.Spec spec() {
        return new StructureBuilderHelper.Spec(
                1, TOTAL_HALF_DEPTH * 2 + 1, TOTAL_HALF_WIDTH, 0, 5, TOTAL_HALF_DEPTH + 1, 2, 1,
                56, 8.0, 1.5, 6.0,
                0.65F, 1.15F, 0.55F, 1.25F);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        return StructureBuilderHelper.handleUse(
                this, world, player, hand, spec(),
                Text.translatable("message.ballsports.hall_out_of_bounds"),
                Text.translatable("message.ballsports.card_parlor_blocked"),
                Text.translatable("message.ballsports.soccer.pitch_built"),
                false, null, null,
                (serverWorld, user, base, forward, right) -> {
                    BlockPos center = base.offset(forward, TOTAL_HALF_DEPTH + 1);
                    return buildPitch(serverWorld, user, center, forward);
                },
                null);
    }

    public static boolean buildPitch(World world, PlayerEntity player, BlockPos centerFloor, Direction forward) {
        Direction right = forward.rotateYClockwise();
        boolean alongX = forward.getAxis() == Direction.Axis.X;

        // Clear build volume safely.
        BlockState air = Blocks.AIR.getDefaultState();
        for (int u = -TOTAL_HALF_DEPTH; u <= TOTAL_HALF_DEPTH; u++) {
            for (int w = -TOTAL_HALF_WIDTH; w <= TOTAL_HALF_WIDTH; w++) {
                BlockPos pBase = centerFloor.offset(forward, u).offset(right, w);
                for (int y = 1; y <= 5; y++) {
                    BlockPos p = pBase.up(y);
                    if (!world.isAir(p)) {
                        StructureBuilderHelper.setBlockIfBreakable(world, p, air, Block.NOTIFY_LISTENERS);
                    }
                }
            }
        }

        // Lay striped turf and crisp white markings.
        BlockState lightTurf = Blocks.LIME_CONCRETE.getDefaultState();
        BlockState darkTurf = Blocks.GREEN_CONCRETE.getDefaultState();
        BlockState whiteLine = Blocks.WHITE_CONCRETE.getDefaultState();
        BlockState apron = Blocks.GRAY_CONCRETE.getDefaultState();
        BlockState fenceBase = Blocks.LIGHT_GRAY_CONCRETE.getDefaultState();
        BlockState fenceBar = Blocks.IRON_BARS.getDefaultState();

        for (int u = -TOTAL_HALF_DEPTH; u <= TOTAL_HALF_DEPTH; u++) {
            for (int w = -TOTAL_HALF_WIDTH; w <= TOTAL_HALF_WIDTH; w++) {
                BlockPos floor = centerFloor.offset(forward, u).offset(right, w);
                boolean insidePitch = Math.abs(u) <= HALF_LENGTH && Math.abs(w) <= HALF_WIDTH;
                boolean insideGoalPocket = Math.abs(u) > HALF_LENGTH && Math.abs(u) <= HALF_LENGTH + GOAL_DEPTH
                        && Math.abs(w) <= 3;

                if (insidePitch) {
                    boolean stripe = ((u + HALF_LENGTH) / 2) % 2 == 0;
                    BlockState tile = stripe ? lightTurf : darkTurf;
                    if (isLineTile(u, w)) {
                        tile = whiteLine;
                    }
                    StructureBuilderHelper.setBlockIfBreakable(world, floor, tile, Block.NOTIFY_LISTENERS);
                } else if (insideGoalPocket) {
                    StructureBuilderHelper.setBlockIfBreakable(world, floor, darkTurf, Block.NOTIFY_LISTENERS);
                } else {
                    StructureBuilderHelper.setBlockIfBreakable(world, floor, apron, Block.NOTIFY_LISTENERS);
                }

                // Low rebound perimeter wall outside goal mouth openings (matches DEFAULT_WALL_HEIGHT = 1.6).
                boolean sideWall = Math.abs(w) == HALF_WIDTH + 1 && Math.abs(u) <= HALF_LENGTH + 1;
                boolean endWall = Math.abs(u) == HALF_LENGTH + 1 && Math.abs(w) <= HALF_WIDTH + 1 && Math.abs(w) > 3;
                if (sideWall || endWall) {
                    StructureBuilderHelper.setBlockIfBreakable(world, floor.up(1), fenceBase, Block.NOTIFY_LISTENERS);
                    StructureBuilderHelper.setBlockIfBreakable(world, floor.up(2), fenceBar, Block.NOTIFY_LISTENERS);
                }
            }
        }

        // Exact world spec centered on top of turf floor (y = centerFloor.getY() + 1.0).
        double turfTopY = centerFloor.getY() + 1.0;
        double originX = centerFloor.getX() + 0.5;
        double originZ = centerFloor.getZ() + 0.5;
        SoccerFieldSpec field = SoccerFieldSpec.standard(originX, turfTopY, originZ, alongX);

        // Place one master SoccerGoalNetBlock at the back-center floor of each goal.
        for (int side = -1; side <= 1; side += 2) {
            int goalBackU = side * (HALF_LENGTH + GOAL_DEPTH);
            BlockPos goalAnchor = centerFloor.offset(forward, goalBackU).up(1);
            // Match SoccerFieldSpec goal side relative to world axis sign.
            int axisSign = alongX ? forward.getOffsetX() : forward.getOffsetZ();
            int worldGoalSide = side * (axisSign >= 0 ? 1 : -1);
            Direction inwardFacing = side > 0 ? forward.getOpposite() : forward;
            StructureBuilderHelper.setBlockIfBreakable(world, goalAnchor,
                    Soccer.GOAL_NET.getDefaultState().with(Properties.HORIZONTAL_FACING, inwardFacing),
                    Block.NOTIFY_ALL);
            if (LoadedBlocks.entity(world, goalAnchor) instanceof SoccerGoalNetBlockEntity) {
                ((SoccerGoalNetBlockEntity) LoadedBlocks.entity(world, goalAnchor)).configure(field, worldGoalSide);
            }
        }

        // Spawn one ready-to-kick soccer ball right on the center spot!
        if (world instanceof net.minecraft.server.world.ServerWorld) {
            SoccerBallEntity ball = new SoccerBallEntity(Soccer.BALL_ENTITY, world);
            ball.bindField(field);
            ball.setPosition(field.originX, field.originY, field.originZ);
            ball.resetToCenter();
            world.spawnEntity(ball);
        }

        if (player != null && player.getBlockY() <= centerFloor.getY()
                && field.isInsidePitchOrGoals(player.getX(), centerFloor.getY(), player.getZ(), 1.5)) {
            player.requestTeleport(player.getX(), turfTopY + 0.02, player.getZ());
        }
        if (player != null && !world.isClient) {
            net.minecraft.text.MutableText btn3v3 = Text.translatable("message.ballsports.soccer.btn_start_3v3")
                    .formatted(Formatting.GREEN, Formatting.UNDERLINE)
                    .styled(s -> s.withClickEvent(new net.minecraft.text.ClickEvent(
                            net.minecraft.text.ClickEvent.Action.RUN_COMMAND, "/soccer match 3v3")));
            net.minecraft.text.MutableText btnPen = Text.translatable("message.ballsports.soccer.btn_start_penalty")
                    .formatted(Formatting.GOLD, Formatting.UNDERLINE)
                    .styled(s -> s.withClickEvent(new net.minecraft.text.ClickEvent(
                            net.minecraft.text.ClickEvent.Action.RUN_COMMAND, "/soccer penalty")));
            player.sendMessage(btn3v3.append(Text.literal("   ")).append(btnPen), false);
        }
        return true;
    }

    private static boolean isLineTile(int u, int w) {
        int au = Math.abs(u);
        int aw = Math.abs(w);
        // Outer touchlines, goal lines, and halfway line
        if (au == HALF_LENGTH || aw == HALF_WIDTH || u == 0) {
            return true;
        }
        // Center spot & center circle ring
        if (au == 0 && aw == 0) {
            return true;
        }
        double distCenter = Math.hypot(u, w);
        if (Math.abs(distCenter - SoccerFieldSpec.DEFAULT_CENTER_CIRCLE_RADIUS) <= 0.45) {
            return true;
        }
        // Penalty boxes (depth 5, half-width 5) & penalty spots (distance 4 from goal line)
        if (au >= HALF_LENGTH - 5 && au <= HALF_LENGTH && aw == 5) {
            return true;
        }
        if (au == HALF_LENGTH - 5 && aw <= 5) {
            return true;
        }
        if (au == HALF_LENGTH - 4 && aw == 0) {
            return true;
        }
        return false;
    }
}
