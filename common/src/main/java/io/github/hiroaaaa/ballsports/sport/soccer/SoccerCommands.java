package io.github.hiroaaaa.ballsports.sport.soccer;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.item.SoccerPitchBuilderItem;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Self-contained /soccer commands for Stage 2 match modes:
 * - /soccer match 3v3 [length] [width] [seconds]
 * - /soccer penalty [rounds]
 * - /soccer stop
 * - /soccer reset
 * - /soccer status
 * Registered strictly from Soccer.register() so core stays free of sport couplings.
 */
final class SoccerCommands {
    private SoccerCommands() {
    }

    static void register() {
        BallSportsServices.PLATFORM.registerServerCommand(SoccerCommands::registerToDispatcher);
    }

    private static void registerToDispatcher(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("soccer")
                .then(CommandManager.literal("match")
                        .then(CommandManager.literal("3v3")
                                .executes(ctx -> start3v3(ctx.getSource(), 32, 20, 120))
                                .then(CommandManager.argument("seconds", IntegerArgumentType.integer(30, 600))
                                        .executes(ctx -> start3v3(ctx.getSource(), 32, 20,
                                                IntegerArgumentType.getInteger(ctx, "seconds"))))
                                .then(CommandManager.argument("length", IntegerArgumentType.integer(16, 64))
                                        .then(CommandManager.argument("width", IntegerArgumentType.integer(12, 40))
                                                .executes(ctx -> start3v3(ctx.getSource(),
                                                        IntegerArgumentType.getInteger(ctx, "length"),
                                                        IntegerArgumentType.getInteger(ctx, "width"), 120))
                                                .then(CommandManager.argument("seconds", IntegerArgumentType.integer(30, 600))
                                                        .executes(ctx -> start3v3(ctx.getSource(),
                                                                IntegerArgumentType.getInteger(ctx, "length"),
                                                                IntegerArgumentType.getInteger(ctx, "width"),
                                                                IntegerArgumentType.getInteger(ctx, "seconds"))))))))
                .then(CommandManager.literal("penalty")
                        .executes(ctx -> startPenalty(ctx.getSource(), SoccerMatchMode.DEFAULT_PENALTY_ROUNDS))
                        .then(CommandManager.argument("rounds", IntegerArgumentType.integer(1, 10))
                                .executes(ctx -> startPenalty(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "rounds")))))
                .then(CommandManager.literal("stop")
                        .executes(ctx -> stopMatch(ctx.getSource())))
                .then(CommandManager.literal("reset")
                        .executes(ctx -> resetBall(ctx.getSource())))
                .then(CommandManager.literal("status")
                        .executes(ctx -> status(ctx.getSource()))));
    }

    private static SoccerBallEntity ensurePitchAndBall(ServerWorld sw, ServerPlayerEntity player,
                                                       int length, int width) {
        SoccerFieldSpec spec = SoccerBallEntity.findNearestField(sw, player.getPos(), 48.0);
        if (spec == null) {
            Direction fwd = player.getHorizontalFacing();
            BlockPos centerFloor = player.getBlockPos().down().offset(fwd, SoccerPitchBuilderItem.TOTAL_HALF_DEPTH + 1);
            Box checkBox = new Box(centerFloor).expand(22.0, 6.0, 22.0);
            if (!LoadedArea.loaded(sw, checkBox)) {
                return null;
            }
            SoccerPitchBuilderItem.buildPitch(sw, player, centerFloor, fwd);
            spec = SoccerBallEntity.findNearestField(sw, Vec3d.ofCenter(centerFloor), 32.0);
            if (spec == null) {
                spec = SoccerFieldSpec.standard(centerFloor.getX() + 0.5, centerFloor.getY() + 1.0,
                        centerFloor.getZ() + 0.5, fwd.getAxis() == Direction.Axis.X);
            }
        } else if (Math.abs(spec.length - length) > 0.5 || Math.abs(spec.width - width) > 0.5) {
            spec = new SoccerFieldSpec(
                    spec.originX, spec.originY, spec.originZ, spec.alongX,
                    length, width,
                    Math.min(SoccerFieldSpec.DEFAULT_GOAL_WIDTH, Math.max(3.0, width * 0.25)),
                    SoccerFieldSpec.DEFAULT_GOAL_HEIGHT, SoccerFieldSpec.DEFAULT_GOAL_DEPTH,
                    SoccerFieldSpec.DEFAULT_POST_RADIUS, SoccerFieldSpec.DEFAULT_BALL_RADIUS,
                    SoccerFieldSpec.DEFAULT_WALL_HEIGHT,
                    Math.min(SoccerFieldSpec.DEFAULT_PENALTY_AREA_DEPTH, length * 0.20),
                    Math.min(SoccerFieldSpec.DEFAULT_PENALTY_AREA_WIDTH, width * 0.55),
                    Math.min(SoccerFieldSpec.DEFAULT_PENALTY_SPOT_DIST, length * 0.16),
                    SoccerFieldSpec.DEFAULT_CENTER_CIRCLE_RADIUS);
        }

        SoccerBallEntity ball = Soccer.findNearbyBall(player, 48.0);
        if (ball == null) {
            Vec3d spawnPos = new Vec3d(spec.originX, spec.originY, spec.originZ);
            if (!LoadedArea.loaded(sw, new Box(spawnPos, spawnPos).expand(0.5))) {
                return null;
            }
            ball = new SoccerBallEntity(Soccer.BALL_ENTITY, sw);
            ball.bindField(spec);
            ball.setPosition(spec.originX, spec.originY, spec.originZ);
            if (!sw.spawnEntity(ball)) {
                return null;
            }
        } else {
            ball.bindField(spec);
        }
        return ball;
    }

    private static int start3v3(ServerCommandSource src, int length, int width, int seconds) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            src.sendError(Text.translatable("message.ballsports.soccer.player_only"));
            return 0;
        }
        ServerWorld sw = player.getServerWorld();
        SoccerBallEntity ball = ensurePitchAndBall(sw, player, length, width);
        if (ball == null) {
            src.sendError(Text.translatable("message.ballsports.soccer.area_unloaded"));
            return 0;
        }
        Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
        if (bridge != null) {
            bridge.stopMatch(sw, ball);
        }
        ball.startMatch3v3(seconds);
        if (bridge != null) {
            final int spawned = bridge.startMatch3v3(sw, player, ball, ball.fieldSpec(), seconds);
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.match_3v3_started",
                    length, width, seconds, spawned).formatted(Formatting.GREEN), false);
        } else {
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.match_3v3_no_tlm",
                    length, width, seconds).formatted(Formatting.YELLOW), false);
        }
        return 1;
    }

    private static int startPenalty(ServerCommandSource src, int rounds) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            src.sendError(Text.translatable("message.ballsports.soccer.player_only"));
            return 0;
        }
        ServerWorld sw = player.getServerWorld();
        SoccerBallEntity ball = ensurePitchAndBall(sw, player, 32, 20);
        if (ball == null) {
            src.sendError(Text.translatable("message.ballsports.soccer.area_unloaded"));
            return 0;
        }
        Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
        if (bridge != null) {
            bridge.stopMatch(sw, ball);
        }
        ball.startPenaltyShootout(rounds);
        if (bridge != null) {
            bridge.startPenaltyShootout(sw, player, ball, ball.fieldSpec(), rounds);
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.penalty_started", rounds)
                    .formatted(Formatting.GOLD), false);
        } else {
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.penalty_started_no_tlm", rounds)
                    .formatted(Formatting.YELLOW), false);
        }
        return 1;
    }

    private static int stopMatch(ServerCommandSource src) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            return 0;
        }
        ServerWorld sw = player.getServerWorld();
        SoccerBallEntity ball = Soccer.findNearbyBall(player, 64.0);
        if (ball != null) {
            Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
            if (bridge != null) {
                bridge.stopMatch(sw, ball);
            }
            ball.stopMatchMode();
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.match_stopped")
                    .formatted(Formatting.GRAY), false);
            return 1;
        }
        src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.no_ball_nearby")
                .formatted(Formatting.GRAY), false);
        return 0;
    }

    private static int resetBall(ServerCommandSource src) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            return 0;
        }
        SoccerBallEntity ball = Soccer.findNearbyBall(player, 64.0);
        if (ball == null) {
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.no_ball_nearby")
                    .formatted(Formatting.GRAY), false);
            return 0;
        }
        ball.resetToCenter();
        src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.ball_reset")
                .formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int status(ServerCommandSource src) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            return 0;
        }
        SoccerBallEntity ball = Soccer.findNearbyBall(player, 64.0);
        if (ball == null) {
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.no_ball_nearby")
                    .formatted(Formatting.GRAY), false);
            return 0;
        }
        SoccerMatchMode m = ball.matchMode();
        Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
        String tlmDiag = bridge != null ? bridge.diagnostics(ball) : "tlm=absent";
        String msg = "mode=" + m.mode() + " phase=" + m.phase()
                + " bound=" + ball.isFieldBound()
                + " score=" + ball.scoreRed() + ":" + ball.scoreBlue()
                + " sec=" + m.remainingSeconds()
                + " penRound=" + m.currentRound()
                + " " + tlmDiag;
        src.sendFeedback(() -> Text.literal(msg).formatted(Formatting.AQUA), false);
        return 1;
    }
}
