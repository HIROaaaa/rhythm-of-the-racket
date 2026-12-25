package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Compact soccer HUD invoked inside BallSportsHud.onHudRender (inherits HudPriority topmost Z).
 * Displays sandbox score, GOAL! banner, kick charge bar, dribble mode, and live ball speed (m/s).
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
        if (ball == null && !holding) {
            return false;
        }
        if (ball != null && !holding && !ball.fieldSpec().isInsidePitchOrGoals(
                mc.player.getX(), mc.player.getY(), mc.player.getZ(), 4.0)) {
            return false;
        }

        // Top compact sandbox score pill
        if (ball != null) {
            int red = ball.scoreRed();
            int blue = ball.scoreBlue();
            String scoreStr = red + "  :  " + blue;
            int pillW = 108;
            int topY = 6;
            int left = centerX - pillW / 2;
            ctx.fill(left - 1, topY - 1, left + pillW + 1, topY + 17, 0xE60B0E15);
            ctx.fill(left, topY, left + 26, topY + 16, 0xD835131B);
            ctx.fill(left, topY, left + 2, topY + 16, 0xFFE5484D);
            ctx.fill(left + 26, topY, left + pillW - 26, topY + 16, 0xEC161B26);
            ctx.fill(left + pillW - 26, topY, left + pillW, topY + 16, 0xD812243E);
            ctx.fill(left + pillW - 2, topY, left + pillW, topY + 16, 0xFF38BDF8);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.translatable("hud.ballsports.soccer.red"), left + 14, topY + 4, 0xFFFFD6DC);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal(scoreStr).formatted(Formatting.BOLD), centerX, topY + 4, 0xFFFFFFFF);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.translatable("hud.ballsports.soccer.blue"), left + pillW - 14, topY + 4, 0xFFBAE6FD);

            if (ball.isGoalLocked()) {
                ctx.drawCenteredTextWithShadow(mc.textRenderer,
                        Text.translatable("hud.ballsports.soccer.goal").formatted(Formatting.GOLD, Formatting.BOLD),
                        centerX, topY + 22, 0xFFFFD86B);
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
            int fillW = Math.round(BAR_W * ratio);
            int color = pass
                    ? 0xFF38E58D
                    : (ratio < 0.5F ? 0xFF38BDF8 : (ratio < 0.85F ? 0xFFFFC83D : 0xFFFF5A4E));
            ctx.fill(barX - 1, barY - 1, barX + BAR_W + 1, barY + BAR_H + 1, 0xCC0B111B);
            ctx.fill(barX, barY, barX + fillW, barY + BAR_H, color);
            Text label = Text.translatable(pass ? "hud.ballsports.soccer.pass_charge" : "hud.ballsports.soccer.shoot_charge",
                    Math.round(ratio * 100.0F));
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
            } else {
                modeKey = "hud.ballsports.soccer.mode_free";
                modeColor = 0xFFCBD5E1;
            }
            double speed = ball.getWorldVelocityMs().length();
            Text info = Text.translatable("hud.ballsports.soccer.status",
                    Text.translatable(modeKey), formatOneDecimal(speed));
            ctx.drawCenteredTextWithShadow(mc.textRenderer, info, centerX,
                    SoccerClient.isCharging() ? barY - 22 : barY - 2, modeColor);
        }
        return true;
    }

    private static String formatOneDecimal(double value) {
        int tenths = (int) Math.round(Math.max(0.0, value) * 10.0);
        return (tenths / 10) + "." + (tenths % 10);
    }
}
