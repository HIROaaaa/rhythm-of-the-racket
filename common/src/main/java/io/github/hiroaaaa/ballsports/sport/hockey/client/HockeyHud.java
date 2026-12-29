package io.github.hiroaaaa.ballsports.sport.hockey.client;

import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.util.Locale;

/**
 * Compact HUD overlay for the Ice Hockey MVP (rendered inside BallSportsHud).
 */
public final class HockeyHud {
    private static final int BAR_W = 108;
    private static final int BAR_H = 6;

    private HockeyHud() {
    }

    public static boolean render(DrawContext ctx, MinecraftClient mc, int centerX) {
        if (ctx == null || mc == null || mc.player == null || mc.world == null) {
            return false;
        }
        boolean holding = HockeyClient.isHoldingStick(mc);
        HockeyPuckEntity puck = HockeyClient.cachedPuck(mc);
        if (!holding && !mc.player.getMainHandStack().isEmpty()) {
            return false;
        }
        if (!holding && (puck == null || puck.squaredDistanceTo(mc.player) > 14.0 * 14.0)) {
            if (!HockeyClient.prefersHockeyHud(mc)) return false;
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
            if (isSlap) {
                int marker = centerX + HockeyClient.sweepDegrees(mc) * (BAR_W - 4) / 36;
                ctx.fill(marker - 1, barY - 2, marker + 2, barY + BAR_H + 2, 0xFFFFFFFF);
            }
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
            String kmh = String.format(Locale.ROOT, "%.1f", puck.worldVelocityMs().length() * 3.6);
            Text status = Text.translatable("hud.ballsports.hockey.status", Text.translatable(modeKey), kmh);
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
                String hintKey = carrying ? "hud.ballsports.hockey.hint_carry" : "hud.ballsports.hockey.hint_free";
                ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.translatable(hintKey), centerX, nextY, 0xFF94A3B8);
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
