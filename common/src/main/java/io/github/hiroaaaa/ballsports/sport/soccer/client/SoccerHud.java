package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Compact soccer HUD invoked inside BallSportsHud.onHudRender (inherits HudPriority topmost Z).
 * Strictly O(1) cached lookup, zero String.format allocations.
 * Hides sandbox score pill for unbound off-field free balls while preserving charge, dribble mode, and speed.
 */
public final class SoccerHud {
    private static final int BAR_W = 108;
    private static final int BAR_H = 6;

    private SoccerHud() {
    }

    public static boolean render(DrawContext ctx, MinecraftClient mc, int centerX) {
        if (ctx == null || mc == null || mc.player == null || mc.world == null) {
            return false;
        }
        SoccerBallEntity ball = SoccerClient.cachedHudBall(mc);
        boolean holding = Soccer.isSoccerItem(mc.player);
        if (!holding && (ball == null || !mc.player.getMainHandStack().isEmpty())) {
            return false;
        }
        if (ball != null && !holding) {
            if (ball.isFieldBound()) {
                if (!ball.fieldSpec().isInsidePitchOrGoals(
                        mc.player.getX(), mc.player.getY(), mc.player.getZ(), 4.0)) {
                    return false;
                }
            } else if (ball.squaredDistanceTo(mc.player) > 20.0 * 20.0) {
                return false;
            }
        }

        // Top score pill: shown ONLY for pitch-bound sandbox / 3v3 / penalty shootout balls.
        if (ball != null && (ball.isFieldBound() || ball.matchModeId() != 0)) {
            int red = ball.scoreRed();
            int blue = ball.scoreBlue();
            byte modeId = ball.matchModeId();
            int meta = ball.matchHudMeta();
            SoccerMatchMode.Phase phase = SoccerMatchMode.unpackPhase(meta);
            int timerOrRound = SoccerMatchMode.unpackTimerOrRound(meta);
            int winner = SoccerMatchMode.unpackWinnerTeam(meta);

            String scoreStr = red + "  :  " + blue;
            int pillW = modeId == SoccerMatchMode.Mode.SANDBOX.id ? 108 : 148;
            int topY = 6;
            int left = centerX - pillW / 2;
            ctx.fill(left - 1, topY - 1, left + pillW + 1, topY + 17, 0xE60B0E15);
            ctx.fill(left, topY, left + 26, topY + 16, 0xD835131B);
            ctx.fill(left, topY, left + 2, topY + 16, 0xFFE5484D);
            ctx.fill(left + 26, topY, left + pillW - 26, topY + 16, 0xEC161B26);
            ctx.fill(left + pillW - 26, topY, left + pillW, topY + 16, 0xD812243E);
            ctx.fill(left + pillW - 2, topY, left + pillW, topY + 16, 0xFF38BDF8);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.translatable("hud.ballsports.soccer.red"), left + 14, topY + 4, 0xFFFFD6DC);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal(scoreStr).formatted(Formatting.BOLD),
                    modeId == SoccerMatchMode.Mode.SANDBOX.id ? centerX : centerX - 18, topY + 4, 0xFFFFFFFF);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.translatable("hud.ballsports.soccer.blue"), left + pillW - 14, topY + 4, 0xFFBAE6FD);

            if (modeId == SoccerMatchMode.Mode.MATCH_3V3.id || modeId == SoccerMatchMode.Mode.MATCH_5V5.id) {
                ctx.drawCenteredTextWithShadow(mc.textRenderer,
                        Text.literal(formatClock(timerOrRound)).formatted(Formatting.AQUA),
                        centerX + 26, topY + 4, 0xFF7DD3FC);
            } else if (modeId == SoccerMatchMode.Mode.PENALTY_SHOOTOUT.id) {
                boolean sd = SoccerMatchMode.unpackSuddenDeath(meta);
                Text tag = sd
                        ? Text.translatable("hud.ballsports.soccer.pen_sd")
                        : Text.literal("R" + timerOrRound);
                ctx.drawCenteredTextWithShadow(mc.textRenderer, tag, centerX + 26, topY + 4, 0xFFFDE047);
            }

            if (phase == SoccerMatchMode.Phase.FINISHED && modeId != SoccerMatchMode.Mode.SANDBOX.id) {
                String winKey = winner == SoccerFieldSpec.TEAM_RED
                        ? "hud.ballsports.soccer.winner_red"
                        : (winner == SoccerFieldSpec.TEAM_BLUE
                        ? "hud.ballsports.soccer.winner_blue"
                        : "hud.ballsports.soccer.winner_draw");
                ctx.drawCenteredTextWithShadow(mc.textRenderer,
                        Text.translatable(winKey).formatted(Formatting.GOLD, Formatting.BOLD),
                        centerX, topY + 22, 0xFFFFD86B);
            } else if (phase == SoccerMatchMode.Phase.INTRO_TOSS
                    && (modeId == SoccerMatchMode.Mode.MATCH_3V3.id || modeId == SoccerMatchMode.Mode.MATCH_5V5.id)) {
                renderIntroTossBanner(ctx, mc, centerX, topY + 24,
                        SoccerMatchMode.unpackIntroMeta(meta) != 0,
                        SoccerMatchMode.unpackBlueTurn(meta));
            } else if (phase == SoccerMatchMode.Phase.INTRO_COUNTDOWN
                    && (modeId == SoccerMatchMode.Mode.MATCH_3V3.id || modeId == SoccerMatchMode.Mode.MATCH_5V5.id)) {
                boolean blueKickoff = SoccerMatchMode.unpackBlueTurn(meta);
                String koKey = blueKickoff ? "hud.ballsports.soccer.kickoff_blue" : "hud.ballsports.soccer.kickoff_red";
                ctx.drawCenteredTextWithShadow(mc.textRenderer,
                        Text.translatable(koKey).formatted(Formatting.BOLD),
                        centerX, topY + 22, blueKickoff ? 0xFF7DD3FC : 0xFFFCA5A5);
                int countVal = Math.max(1, Math.min(3, SoccerMatchMode.unpackIntroMeta(meta)));
                renderIntroCountdownCenter(ctx, mc, centerX, countVal);
            } else if (ball.isGoalLocked()) {
                ctx.drawCenteredTextWithShadow(mc.textRenderer,
                        Text.translatable("hud.ballsports.soccer.goal").formatted(Formatting.GOLD, Formatting.BOLD),
                        centerX, topY + 22, 0xFFFFD86B);
            } else if (phase == SoccerMatchMode.Phase.KICKOFF_HOLD
                    && (modeId == SoccerMatchMode.Mode.MATCH_3V3.id || modeId == SoccerMatchMode.Mode.MATCH_5V5.id)) {
                boolean blueKickoff = SoccerMatchMode.unpackBlueTurn(meta);
                String koKey = blueKickoff ? "hud.ballsports.soccer.kickoff_blue" : "hud.ballsports.soccer.kickoff_red";
                int koColor = blueKickoff ? 0xFF7DD3FC : 0xFFFCA5A5;
                ctx.drawCenteredTextWithShadow(mc.textRenderer,
                        Text.translatable(koKey).formatted(Formatting.BOLD),
                        centerX, topY + 22, koColor);
            } else if ((phase == SoccerMatchMode.Phase.OUT_WHISTLE || phase == SoccerMatchMode.Phase.SET_PIECE_HOLD)
                    && (modeId == SoccerMatchMode.Mode.MATCH_3V3.id || modeId == SoccerMatchMode.Mode.MATCH_5V5.id)) {
                boolean blueTurn = SoccerMatchMode.unpackBlueTurn(meta);
                SoccerMatchMode.RestartType rType = SoccerMatchMode.unpackRestartType(meta);
                String spKey;
                if (rType == SoccerMatchMode.RestartType.CORNER_KICK) {
                    spKey = blueTurn ? "hud.ballsports.soccer.corner_blue" : "hud.ballsports.soccer.corner_red";
                } else if (rType == SoccerMatchMode.RestartType.GOAL_KICK) {
                    spKey = blueTurn ? "hud.ballsports.soccer.goal_kick_blue" : "hud.ballsports.soccer.goal_kick_red";
                } else {
                    spKey = blueTurn ? "hud.ballsports.soccer.throw_in_blue" : "hud.ballsports.soccer.throw_in_red";
                }
                int spColor = blueTurn ? 0xFF7DD3FC : 0xFFFCA5A5;
                ctx.drawCenteredTextWithShadow(mc.textRenderer,
                        Text.translatable(spKey).formatted(Formatting.BOLD),
                        centerX, topY + 22, spColor);
            } else if (modeId == SoccerMatchMode.Mode.PENALTY_SHOOTOUT.id) {
                boolean blueTurn = SoccerMatchMode.unpackBlueTurn(meta);
                int outId = SoccerMatchMode.unpackPenaltyOutcome(meta);
                String subKey;
                int subColor = 0xFFE2E8F0;
                if (phase == SoccerMatchMode.Phase.PENALTY_RESULT) {
                    if (outId == SoccerMatchMode.PenaltyOutcome.GOAL.id) {
                        subKey = "hud.ballsports.soccer.goal";
                        subColor = 0xFFFFD86B;
                    } else if (outId == SoccerMatchMode.PenaltyOutcome.SAVED.id) {
                        subKey = "hud.ballsports.soccer.pen_saved";
                        subColor = 0xFF38BDF8;
                    } else {
                        subKey = "hud.ballsports.soccer.pen_missed";
                        subColor = 0xFFF87171;
                    }
                } else {
                    subKey = blueTurn ? "hud.ballsports.soccer.pen_turn_blue" : "hud.ballsports.soccer.pen_turn_red";
                    subColor = blueTurn ? 0xFF7DD3FC : 0xFFFCA5A5;
                }
                ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.translatable(subKey), centerX, topY + 22, subColor);
            }
            if (SoccerIntroCamera.goBannerTicks() > 0 && phase != SoccerMatchMode.Phase.INTRO_TOSS
                    && phase != SoccerMatchMode.Phase.INTRO_COUNTDOWN) {
                renderIntroGoBanner(ctx, mc, centerX);
            }
        }

        // Bottom dock above hotbar/armor bar
        boolean hasArmor = mc.player.getArmor() > 0;
        int bottomY = mc.getWindow().getScaledHeight() - (hasArmor ? 54 : 44);
        int barX = centerX - BAR_W / 2;
        int barY = bottomY - 12;

        if (SoccerClient.isCharging()) {
            float ratio = SoccerClient.chargeRatio();
            boolean pass = SoccerClient.isChargingPass();
            boolean lob = SoccerClient.isChargingLob();
            int fillW = Math.round(BAR_W * ratio);
            int color = pass
                    ? 0xFF38E58D
                    : (lob
                    ? 0xFFC494FF
                    : (ratio < 0.5F ? 0xFF38BDF8 : (ratio < 0.85F ? 0xFFFFC83D : 0xFFFF5A4E)));
            ctx.fill(barX - 1, barY - 1, barX + BAR_W + 1, barY + BAR_H + 1, 0xCC0B111B);
            ctx.fill(barX, barY, barX + fillW, barY + BAR_H, color);
            String chargeKey = pass
                    ? "hud.ballsports.soccer.pass_charge"
                    : (lob ? "hud.ballsports.soccer.lob_charge" : "hud.ballsports.soccer.shoot_charge");
            Text label = Text.translatable(chargeKey, Math.round(ratio * 100.0F));
            ctx.drawCenteredTextWithShadow(mc.textRenderer, label, centerX, barY - 11, 0xFFFFFFFF);
        }

        if (ball != null) {
            byte mode = ball.packedMode();
            String modeKey;
            int modeColor;
            if (mode == 1) {
                modeKey = "hud.ballsports.soccer.mode_shield";
                modeColor = 0xFFFDE047;
            } else if (mode == 2) {
                modeKey = "hud.ballsports.soccer.mode_dribble";
                modeColor = 0xFF4ADE80;
            } else if (mode == 3) {
                modeKey = "hud.ballsports.soccer.mode_sprint";
                modeColor = 0xFF38BDF8;
            } else if (mode == 4) {
                modeKey = "hud.ballsports.soccer.goal";
                modeColor = 0xFFFFD86B;
            } else if (mode == 5) {
                modeKey = "hud.ballsports.soccer.mode_gk_hold";
                modeColor = 0xFF38BDF8;
            } else {
                modeKey = "hud.ballsports.soccer.mode_free";
                modeColor = 0xFFCBD5E1;
            }
            double speed = ball.getWorldVelocityMs().length();
            Text info = Text.translatable("hud.ballsports.soccer.status",
                    Text.translatable(modeKey), formatOneDecimal(speed));
            int stamina = SoccerClient.stamina(ball);
            if (stamina >= 0 && io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.isShowStaminaHud()) {
                int y = barY - 32;
                int tint = SoccerClient.tired() ? 0xFFFF6359 : stamina < 30 ? 0xFFFFBF47 : 0xFF4ADE80;
                ctx.fill(barX - 1, y - 1, barX + BAR_W + 1, y + 5, 0xCC101624);
                ctx.fill(barX, y, barX + BAR_W * stamina / 100, y + 4, tint);
                for (int i = 1; i < 5; i++) {
                    int x = barX + BAR_W * i / 5;
                    ctx.fill(x, y, x + 1, y + 4, 0xFF101624);
                }
                ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.translatable(SoccerClient.tired()
                        ? "hud.ballsports.soccer.recover" : "hud.ballsports.soccer.stamina", stamina),
                        centerX, y - 10, tint);
            }
            int infoY = SoccerClient.isCharging() ? barY - 22 : barY - 2;
            ctx.drawCenteredTextWithShadow(mc.textRenderer, info, centerX, infoY, modeColor);

            if (!SoccerClient.isCharging() && !SoccerClient.isPreMatchMovementLocked(mc)) {
                String hintKey = null;
                int hintColor = 0xFF94A3B8;
                if (SoccerClient.isTargetingScoreboard(mc)) {
                    hintKey = "hud.ballsports.soccer.hint_scoreboard";
                    hintColor = 0xFFFDE047;
                } else if (SoccerClient.isGkHoldLocalPlayer(mc, ball)) {
                    hintKey = "hud.ballsports.soccer.hint_gk_hold";
                    hintColor = 0xFF38BDF8;
                } else if (SoccerClient.isGkDiveCandidate(mc, ball)) {
                    hintKey = "hud.ballsports.soccer.hint_gk_dive";
                    hintColor = 0xFF7DD3FC;
                } else if (!SoccerClient.canKick(mc, ball)) {
                    return true;
                } else if (SoccerClient.isTackleTarget(mc, ball)) {
                    hintKey = "hud.ballsports.soccer.hint_tackle";
                    hintColor = 0xFFFCA5A5;
                } else if (SoccerClient.isAerialTarget(mc, ball)) {
                    hintKey = "hud.ballsports.soccer.hint_aerial";
                    hintColor = 0xFF7DD3FC;
                } else if (ball.carrierEntityId() == mc.player.getId()
                        || (ball.carrierEntityId() < 0 && ball.squaredDistanceTo(mc.player) <= 16.0)) {
                    hintKey = "hud.ballsports.soccer.hint_carry";
                    hintColor = 0xFFCBD5E1;
                } else if (ball.isMatchActive()
                        && (ball.matchModeId() == SoccerMatchMode.Mode.MATCH_3V3.id
                        || ball.matchModeId() == SoccerMatchMode.Mode.MATCH_5V5.id)
                        && mc.player.getMainHandStack().isEmpty()) {
                    hintKey = "hud.ballsports.soccer.context_hint";
                }
                if (hintKey != null) {
                    ctx.drawCenteredTextWithShadow(mc.textRenderer,
                            Text.translatable(hintKey),
                            centerX, infoY - 11, hintColor);
                }
            }
        }
        return true;
    }

    private static void renderIntroTossBanner(DrawContext ctx, MinecraftClient mc, int centerX, int y,
                                              boolean revealed, boolean blueWinner) {
        long tick = mc.world != null ? mc.world.getTime() : 0L;
        int bannerW = 176;
        int bannerH = 22;
        int bx = centerX - bannerW / 2;
        int borderColor = revealed ? (blueWinner ? 0xFF38BDF8 : 0xFFE5484D) : 0xFFFACC15;
        ctx.fill(bx - 1, y - 1, bx + bannerW + 1, y + bannerH + 1, 0xEA0B0E15);
        ctx.fill(bx, y, bx + bannerW, y + bannerH, 0xDF161C28);
        ctx.drawBorder(bx, y, bannerW, bannerH, borderColor);

        if (!revealed) {
            int frame = (int) ((tick / 3L) & 3L);
            String coinGlyph = frame == 0 ? "●" : (frame == 1 ? "◎" : (frame == 2 ? "○" : "◉"));
            int coinCol = (frame & 1) == 0 ? 0xFFFDE047 : 0xFFE2E8F0;
            Text msg = Text.literal(coinGlyph + " ")
                    .formatted(Formatting.BOLD)
                    .append(Text.translatable("hud.ballsports.soccer.intro_toss_flipping"));
            ctx.drawCenteredTextWithShadow(mc.textRenderer, msg, centerX, y + 7, coinCol);
        } else {
            String winKey = blueWinner ? "hud.ballsports.soccer.intro_toss_blue" : "hud.ballsports.soccer.intro_toss_red";
            int textCol = blueWinner ? 0xFF7DD3FC : 0xFFFCA5A5;
            Text msg = Text.literal("● ")
                    .formatted(Formatting.GOLD, Formatting.BOLD)
                    .append(Text.translatable(winKey).formatted(Formatting.BOLD));
            ctx.drawCenteredTextWithShadow(mc.textRenderer, msg, centerX, y + 7, textCol);
        }
    }

    private static void renderIntroCountdownCenter(DrawContext ctx, MinecraftClient mc, int centerX, int number) {
        int cy = Math.max(58, mc.getWindow().getScaledHeight() / 2 - 34);
        int color = number >= 3 ? 0xFFFDE047 : (number == 2 ? 0xFFFB923C : 0xFFF87171);
        float scale = 2.6F;
        ctx.getMatrices().push();
        try {
            ctx.getMatrices().translate(centerX, cy, 0.0F);
            ctx.getMatrices().scale(scale, scale, 1.0F);
            ctx.drawCenteredTextWithShadow(mc.textRenderer,
                    Text.literal(String.valueOf(number)).formatted(Formatting.BOLD), 0, -4, color);
        } finally {
            ctx.getMatrices().pop();
        }
        ctx.drawCenteredTextWithShadow(mc.textRenderer,
                Text.translatable("hud.ballsports.soccer.intro_ready_hint"),
                centerX, cy + 20, 0xFFE2E8F0);
    }

    private static void renderIntroGoBanner(DrawContext ctx, MinecraftClient mc, int centerX) {
        int cy = Math.max(58, mc.getWindow().getScaledHeight() / 2 - 34);
        float scale = 2.2F;
        ctx.getMatrices().push();
        try {
            ctx.getMatrices().translate(centerX, cy, 0.0F);
            ctx.getMatrices().scale(scale, scale, 1.0F);
            ctx.drawCenteredTextWithShadow(mc.textRenderer,
                    Text.translatable("hud.ballsports.soccer.intro_go").formatted(Formatting.BOLD),
                    0, -4, 0xFF4ADE80);
        } finally {
            ctx.getMatrices().pop();
        }
    }

    private static String formatOneDecimal(double value) {
        int tenths = (int) Math.round(Math.max(0.0, value) * 10.0);
        return (tenths / 10) + "." + (tenths % 10);
    }

    private static String formatClock(int totalSec) {
        int safe = Math.max(0, totalSec);
        int min = safe / 60;
        int sec = safe % 60;
        return (min < 10 ? "0" : "") + min + ":" + (sec < 10 ? "0" : "") + sec;
    }
}
