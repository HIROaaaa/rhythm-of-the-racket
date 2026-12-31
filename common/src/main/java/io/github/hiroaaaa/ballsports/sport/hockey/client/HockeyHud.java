package io.github.hiroaaaa.ballsports.sport.hockey.client;

import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Locale;

/**
 * Compact HUD overlay for the Ice Hockey MVP (rendered inside BallSportsHud).
 */
public final class HockeyHud {
    private static final int BAR_W = 108;
    private static final int BAR_H = 6;

    private static final Text RED = Text.translatable("message.ballsports.hockey.team_red");
    private static final Text BLUE = Text.translatable("message.ballsports.hockey.team_blue");
    private static final Text CARRY = Text.translatable("hud.ballsports.hockey.hint_carry");
    private static final Text FREE = Text.translatable("hud.ballsports.hockey.hint_free");
    private static Text scoreText, sub, status;
    private static int red, blue, target, phase;
    private static double speed;
    private static String mode;

    private HockeyHud() {
    }

    public static boolean render(DrawContext ctx, MinecraftClient mc, int centerX) {
        if (ctx == null || mc == null || mc.player == null || mc.world == null) {
            return false;
        }
        boolean drewOverlay = false;
        HockeyClient.MatchHudState hud = HockeyClient.matchHud();
        if (hud.active) {
            renderMatchScoreboard(ctx, mc, centerX, hud);
            drewOverlay = true;
        }
        int cue = HockeyClient.faceoffCueValue();
        if (cue >= 0) {
            renderFaceoffCue(ctx, mc, centerX, cue);
            drewOverlay = true;
        }
        boolean holding = HockeyClient.isHoldingStick(mc);
        HockeyPuckEntity puck = HockeyClient.cachedPuck(mc);
        if (!holding && !mc.player.getMainHandStack().isEmpty()) {
            return drewOverlay;
        }
        if (!holding && (puck == null || puck.squaredDistanceTo(mc.player) > 14.0 * 14.0)) {
            if (!HockeyClient.prefersHockeyHud(mc)) return drewOverlay;
            puck = null;
        }

        boolean hasArmor = mc.player.getArmor() > 0;
        int bottomY = mc.getWindow().getScaledHeight() - (hasArmor ? 54 : 44);
        int barX = centerX - BAR_W / 2;
        int barY = bottomY - 12;

        if (holding && HockeyClient.isCharging()) {
            float ratio = HockeyClient.chargeRatio();
            boolean isShot = HockeyClient.isChargingShot();
            boolean isSlap = HockeyClient.isSlapshotWindup();
            boolean isSaucer = HockeyClient.isSaucerCharge(mc);
            int fillW = Math.round(BAR_W * ratio);
            int color = isShot
                    ? (isSlap ? (ratio > 0.78F ? 0xFFFF4D4D : 0xFFFFC83D) : 0xFF38BDF8)
                    : (isSaucer ? 0xFFC494FF : 0xFF34D399);
            ctx.fill(barX - 1, barY - 1, barX + BAR_W + 1, barY + BAR_H + 1, 0xCC0B111B);
            ctx.fill(barX, barY, barX + fillW, barY + BAR_H, color);
            Text label;
            if (isShot) {
                label = isSlap
                        ? Text.translatable("hud.ballsports.hockey.slapshot", Math.round(ratio * 100.0F))
                        : Text.translatable("hud.ballsports.hockey.wrist_shot");
            } else {
                label = isSaucer
                        ? Text.translatable("hud.ballsports.hockey.saucer_pass", Math.round(ratio * 100.0F))
                        : Text.translatable("hud.ballsports.hockey.flat_pass");
            }
            ctx.drawCenteredTextWithShadow(mc.textRenderer, label, centerX, barY - 11, 0xFFFFFFFF);
        }

        if (puck != null) {
            boolean carrying = HockeyClient.isLocalCarrying(mc, puck);
            String modeKey = puck.isGoalLocked()
                    ? "hud.ballsports.hockey.mode_goal"
                    : (carrying ? "hud.ballsports.hockey.mode_carry" : "hud.ballsports.hockey.mode_free");
            int modeColor = puck.isGoalLocked() ? 0xFFFFD86B : (carrying ? 0xFF4ADE80 : 0xFFCBD5E1);
            double kmh = puck.worldVelocityMs().length() * 3.6;
            if (speed != kmh || !modeKey.equals(mode)) {
                speed = kmh;
                mode = modeKey;
                status = Text.translatable("hud.ballsports.hockey.status", Text.translatable(modeKey),
                        String.format(Locale.ROOT, "%.1f", kmh));
            }
            int infoY = HockeyClient.isCharging() ? barY - 22 : barY - 2;
            ctx.drawCenteredTextWithShadow(mc.textRenderer, status, centerX, infoY, modeColor);

            int nextY = infoY - 11;
            float stamAlpha = HockeyClient.staminaAlpha();
            if (stamAlpha > 0.02F) {
                drawStaminaBar(ctx, centerX, nextY + 2, HockeyClient.staminaRatio(),
                        HockeyClient.isStaminaExhausted(), stamAlpha);
                nextY -= 9;
            }
            if (holding && !HockeyClient.isCharging() && !puck.isGoalLocked()) {
                ctx.drawCenteredTextWithShadow(mc.textRenderer, carrying ? CARRY : FREE, centerX, nextY, 0xFF94A3B8);
            }
        } else {
            float stamAlpha = HockeyClient.staminaAlpha();
            if (stamAlpha > 0.02F) {
                drawStaminaBar(ctx, centerX, barY, HockeyClient.staminaRatio(),
                        HockeyClient.isStaminaExhausted(), stamAlpha);
            }
        }
        return true;
    }

    private static void renderMatchScoreboard(DrawContext ctx, MinecraftClient mc, int centerX,
                                              HockeyClient.MatchHudState hud) {
        int topY = 6;
        int pillW = 148;
        int pillH = 17;
        int left = centerX - pillW / 2;
        // Ice-slate frame with crisp ice-white/blue hairline border and red/blue team accents
        ctx.fill(left - 1, topY - 1, left + pillW + 1, topY + pillH + 1, 0xAA93C5FD);
        ctx.fill(left, topY, left + 38, topY + pillH, 0xDE331520);
        ctx.fill(left, topY, left + 3, topY + pillH, 0xFFEF4444);
        ctx.fill(left + 38, topY, left + pillW - 38, topY + pillH, 0xE60D1829);
        ctx.fill(left + pillW - 38, topY, left + pillW, topY + pillH, 0xDE112742);
        ctx.fill(left + pillW - 3, topY, left + pillW, topY + pillH, 0xFF38BDF8);

        if (scoreText == null || red != hud.red || blue != hud.blue) {
            red = hud.red;
            blue = hud.blue;
            scoreText = Text.literal(red + "  :  " + blue).formatted(Formatting.BOLD);
        }
        ctx.drawCenteredTextWithShadow(mc.textRenderer, RED, left + 20, topY + 5, 0xFFFFD6DC);
        ctx.drawCenteredTextWithShadow(mc.textRenderer, scoreText, centerX, topY + 5, 0xFFFFFFFF);
        ctx.drawCenteredTextWithShadow(mc.textRenderer, BLUE, left + pillW - 20, topY + 5, 0xFFBAE6FD);

        String phaseKey = hud.phaseOrd == 0 ? "hud.ballsports.hockey.phase_faceoff"
                : (hud.phaseOrd == 1 ? "hud.ballsports.hockey.phase_live"
                : (hud.phaseOrd == 2 ? "hud.ballsports.hockey.phase_goal"
                : "hud.ballsports.hockey.phase_finished"));
        int phaseColor = hud.phaseOrd == 2 ? 0xFFFDE047
                : (hud.phaseOrd == 3 ? 0xFF4ADE80
                : (hud.phaseOrd == 0 ? 0xFF7DD3FC : 0xFFE2E8F0));
        if (sub == null || target != hud.target || phase != hud.phaseOrd) {
            target = hud.target;
            phase = hud.phaseOrd;
            sub = Text.translatable("gui.ballsports.hockey.target", target)
                    .append(Text.literal(" · "))
                    .append(Text.translatable(phaseKey));
        }
        int subW = Math.max(108, mc.textRenderer.getWidth(sub) + 12);
        int subY = topY + pillH + 2;
        ctx.fill(centerX - subW / 2, subY, centerX + subW / 2, subY + 11, 0xB80B1422);
        ctx.fill(centerX - subW / 2, subY + 10, centerX + subW / 2, subY + 11, 0x6693C5FD);
        ctx.drawCenteredTextWithShadow(mc.textRenderer, sub, centerX, subY + 2, phaseColor);
    }

    private static void renderFaceoffCue(DrawContext ctx, MinecraftClient mc, int centerX, int seconds) {
        int cy = Math.max(58, mc.getWindow().getScaledHeight() / 2 - 34);
        boolean go = seconds <= 0;
        int color = go ? 0xFF4ADE80 : (seconds >= 3 ? 0xFFFDE047 : (seconds == 2 ? 0xFFFB923C : 0xFFF87171));
        float scale = go ? 2.2F : 2.6F;
        Text label = go
                ? Text.translatable("hud.ballsports.soccer.intro_go").formatted(Formatting.BOLD)
                : Text.literal(Integer.toString(seconds)).formatted(Formatting.BOLD);
        ctx.getMatrices().push();
        try {
            ctx.getMatrices().translate(centerX, cy, 0.0F);
            ctx.getMatrices().scale(scale, scale, 1.0F);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, label, 0, -4, color);
        } finally {
            ctx.getMatrices().pop();
        }
    }

    private static void drawStaminaBar(DrawContext ctx, int centerX, int y,
                                       float ratio, boolean exhausted, float alpha) {
        int aBg = Math.max(0, Math.min(255, Math.round(alpha * 204.0F))) << 24;
        int aFill = Math.max(0, Math.min(255, Math.round(alpha * 240.0F))) << 24;
        int w = 96;
        int h = 4;
        int left = centerX - w / 2;
        ctx.fill(left - 1, y - 1, left + w + 1, y + h + 1, aBg | 0x0B1524);
        int fillW = Math.round(w * Math.max(0.0F, Math.min(1.0F, ratio)));
        if (fillW > 0) {
            if (exhausted) {
                boolean pulse = (System.currentTimeMillis() / 220L) % 2L == 0L;
                ctx.fill(left, y, left + fillW, y + h, aFill | (pulse ? 0xEF4444 : 0xF97316));
            } else {
                // Clean blue-white ice sprint gradient (3 crisp horizontal segments)
                int seg1 = Math.min(fillW, w / 3);
                int seg2 = Math.min(Math.max(0, fillW - w / 3), w / 3);
                int seg3 = Math.max(0, fillW - (w * 2) / 3);
                if (seg1 > 0) ctx.fill(left, y, left + seg1, y + h, aFill | 0x0EA5E9);
                if (seg2 > 0) ctx.fill(left + w / 3, y, left + w / 3 + seg2, y + h, aFill | 0x38BDF8);
                if (seg3 > 0) ctx.fill(left + (w * 2) / 3, y, left + (w * 2) / 3 + seg3, y + h, aFill | 0xE0F2FE);
            }
        }
    }
}
