package io.github.hiroaaaa.ballsports.sport.soccer;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Auxiliary /soccer commands scoped strictly to a bound pitch and existing ScoreboardBlock.
 * Never auto-summons maids or fabricates imaginary pitches; players manage teams via the scoreboard.
 */
final class SoccerCommands {
    private SoccerCommands() {
    }

    static void register() {
        BallSportsServices.PLATFORM.registerServerCommand(SoccerCommands::registerToDispatcher);
    }

    private static void registerToDispatcher(CommandDispatcher<ServerCommandSource> dispatcher) {
        int minL = (int) SoccerFieldSpec.CUSTOM_MIN_LENGTH;
        int maxL = (int) SoccerFieldSpec.CUSTOM_MAX_LENGTH;
        int minW = (int) SoccerFieldSpec.CUSTOM_MIN_WIDTH;
        int maxW = (int) SoccerFieldSpec.CUSTOM_MAX_WIDTH;
        int minDur = SoccerMatchMode.MIN_MATCH_DURATION_SECONDS;
        int maxDur = SoccerMatchMode.MAX_MATCH_DURATION_SECONDS;
        dispatcher.register(CommandManager.literal("soccer")
                .then(CommandManager.literal("match")
                        .requires(src -> src.hasPermissionLevel(2))
                        .then(CommandManager.literal("3v3")
                                .executes(ctx -> startViaBoard(ctx.getSource(), 0, 120, 0, 0))
                                .then(CommandManager.argument("seconds", IntegerArgumentType.integer(minDur, maxDur))
                                        .executes(ctx -> startViaBoard(ctx.getSource(), 0,
                                                IntegerArgumentType.getInteger(ctx, "seconds"), 0, 0)))
                                .then(CommandManager.literal("custom")
                                        .then(CommandManager.argument("length", IntegerArgumentType.integer(minL, maxL))
                                                .then(CommandManager.argument("width", IntegerArgumentType.integer(minW, maxW))
                                                        .executes(ctx -> startViaBoard(ctx.getSource(), 0, 120,
                                                                IntegerArgumentType.getInteger(ctx, "length"),
                                                                IntegerArgumentType.getInteger(ctx, "width")))
                                                        .then(CommandManager.argument("seconds", IntegerArgumentType.integer(minDur, maxDur))
                                                                .executes(ctx -> startViaBoard(ctx.getSource(), 0,
                                                                        IntegerArgumentType.getInteger(ctx, "seconds"),
                                                                        IntegerArgumentType.getInteger(ctx, "length"),
                                                                        IntegerArgumentType.getInteger(ctx, "width"))))))))
                        .then(CommandManager.literal("5v5")
                                .executes(ctx -> startViaBoard(ctx.getSource(), 1, 180, 0, 0))
                                .then(CommandManager.argument("seconds", IntegerArgumentType.integer(minDur, maxDur))
                                        .executes(ctx -> startViaBoard(ctx.getSource(), 1,
                                                IntegerArgumentType.getInteger(ctx, "seconds"), 0, 0)))
                                .then(CommandManager.literal("custom")
                                        .then(CommandManager.argument("length", IntegerArgumentType.integer(minL, maxL))
                                                .then(CommandManager.argument("width", IntegerArgumentType.integer(minW, maxW))
                                                        .executes(ctx -> startViaBoard(ctx.getSource(), 1, 180,
                                                                IntegerArgumentType.getInteger(ctx, "length"),
                                                                IntegerArgumentType.getInteger(ctx, "width")))
                                                        .then(CommandManager.argument("seconds", IntegerArgumentType.integer(minDur, maxDur))
                                                                .executes(ctx -> startViaBoard(ctx.getSource(), 1,
                                                                        IntegerArgumentType.getInteger(ctx, "seconds"),
                                                                        IntegerArgumentType.getInteger(ctx, "length"),
                                                                        IntegerArgumentType.getInteger(ctx, "width")))))))))
                .then(CommandManager.literal("penalty")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> startPenaltyViaBoard(ctx.getSource(), SoccerMatchMode.DEFAULT_PENALTY_ROUNDS))
                        .then(CommandManager.argument("rounds", IntegerArgumentType.integer(1, 10))
                                .executes(ctx -> startPenaltyViaBoard(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "rounds")))))
                .then(CommandManager.literal("stop")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> stopMatch(ctx.getSource())))
                .then(CommandManager.literal("reset")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> resetBall(ctx.getSource())))
                .then(CommandManager.literal("recall")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> recallBall(ctx.getSource())))
                .then(CommandManager.literal("status")
                        .executes(ctx -> status(ctx.getSource()))));
    }

    private static ScoreboardBlockEntity findSoccerBoard(ServerPlayerEntity player) {
        return ScoreboardMatchRegistry.findSoccerBoardNear(player.getWorld(), player.getPos(), 84.0);
    }

    private static int startViaBoard(ServerCommandSource src, int soccerMode, int seconds,
                                     int customLength, int customWidth) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            src.sendError(Text.translatable("message.ballsports.soccer.player_only"));
            return 0;
        }
        ScoreboardBlockEntity board = findSoccerBoard(player);
        if (board == null) {
            src.sendError(Text.translatable("message.ballsports.soccer.no_scoreboard_nearby"));
            return 0;
        }
        if (board.getSoccerTeamCount(true) == 0 && board.getSoccerTeamCount(false) == 0) {
            board.batchBindSoccerPlayersAndMaids(player.getServerWorld(), player, true);
        }
        boolean ok = board.startSoccerFromCommand(player.getServerWorld(), player, soccerMode, seconds, 5);
        if (!ok) {
            src.sendError(Text.translatable("message.ballsports.soccer.roster_empty"));
            return 0;
        }
        if (customLength >= SoccerFieldSpec.CUSTOM_MIN_LENGTH && customWidth >= SoccerFieldSpec.CUSTOM_MIN_WIDTH) {
            SoccerBallEntity ball = Soccer.findNearbyBall(player, 96.0);
            if (ball != null && ball.isFieldBound()) {
                SoccerFieldSpec base = ball.fieldSpec();
                ball.bindField(SoccerFieldSpec.custom(
                        base.originX, base.originY, base.originZ, base.alongX, customLength, customWidth));
                ball.resetToCenter();
            }
        }
        final String modeLabel = soccerMode == 1 ? "5v5" : "3v3";
        src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.scoreboard_match_started",
                modeLabel, seconds).formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int startPenaltyViaBoard(ServerCommandSource src, int rounds) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            src.sendError(Text.translatable("message.ballsports.soccer.player_only"));
            return 0;
        }
        ScoreboardBlockEntity board = findSoccerBoard(player);
        if (board == null) {
            src.sendError(Text.translatable("message.ballsports.soccer.no_scoreboard_nearby"));
            return 0;
        }
        if (board.getSoccerTeamCount(true) == 0 && board.getSoccerTeamCount(false) == 0) {
            board.batchBindSoccerPlayersAndMaids(player.getServerWorld(), player, true);
        }
        boolean ok = board.startSoccerFromCommand(player.getServerWorld(), player, 2, 120, rounds);
        if (!ok) {
            src.sendError(Text.translatable("message.ballsports.soccer.roster_empty"));
            return 0;
        }
        src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.penalty_started", rounds)
                .formatted(Formatting.GOLD), false);
        return 1;
    }

    private static int stopMatch(ServerCommandSource src) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            return 0;
        }
        ScoreboardBlockEntity board = findSoccerBoard(player);
        if (board != null && board.getSportType() == SportType.SOCCER) {
            board.resetMatch();
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.match_stopped")
                    .formatted(Formatting.GRAY), false);
            return 1;
        }
        SoccerBallEntity ball = Soccer.findNearbyBall(player, 96.0);
        if (ball != null) {
            Soccer.SoccerMaidBridge bridge = Soccer.maidBridge();
            if (bridge != null) {
                bridge.stopMatch(player.getServerWorld(), ball);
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
        ScoreboardBlockEntity board = findSoccerBoard(player);
        if (board != null) {
            board.handleGuiAction(player, 29);
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.ball_reset")
                    .formatted(Formatting.GREEN), false);
            return 1;
        }
        SoccerBallEntity ball = Soccer.findNearbyBall(player, 96.0);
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

    private static int recallBall(ServerCommandSource src) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            return 0;
        }
        ScoreboardBlockEntity board = findSoccerBoard(player);
        if (board != null) {
            board.handleGuiAction(player, 28);
            return 1;
        }
        ServerWorld sw = player.getServerWorld();
        SoccerFieldSpec spec = SoccerBallEntity.findNearestField(sw, player.getPos(), 84.0);
        if (spec == null) {
            src.sendFeedback(() -> Text.translatable("message.ballsports.soccer.no_scoreboard_nearby")
                    .formatted(Formatting.GRAY), false);
            return 0;
        }
        int removed = Soccer.recallBallsInPitch(sw, spec, player);
        src.sendFeedback(() -> Text.translatable(
                removed > 0 ? "message.ballsports.soccer.ball_recalled" : "message.ballsports.soccer.no_ball_nearby")
                .formatted(removed > 0 ? Formatting.GREEN : Formatting.GRAY), false);
        return removed > 0 ? 1 : 0;
    }

    private static int status(ServerCommandSource src) {
        ServerPlayerEntity player = src.getPlayer();
        if (player == null) {
            return 0;
        }
        SoccerBallEntity ball = Soccer.findNearbyBall(player, 96.0);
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
                + " preset=" + ball.fieldSpec().preset()
                + " score=" + ball.scoreRed() + ":" + ball.scoreBlue()
                + " sec=" + m.remainingSeconds()
                + " penRound=" + m.currentRound()
                + " " + tlmDiag;
        src.sendFeedback(() -> Text.literal(msg).formatted(Formatting.AQUA), false);
        return 1;
    }
}
