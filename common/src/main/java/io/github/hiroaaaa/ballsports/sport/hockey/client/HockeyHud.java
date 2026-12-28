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
        if (!holding && puck == null) {
            return false;
        }
        if (!holding && puck.squaredDistanceTo(mc.player) > 14.0 * 14.0) {
            return false;
        }

        boolean hasArmor = mc.player.getArmor() > 0;
        int bottomY = mc.getWindow().getScaledHeight() - (hasArmor ? 54 : 44);
        int barX = centerX - BAR_W / 2;
        int barY = bottomY - 12;

        if (HockeyClient.isCharging()) {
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
            String kmh = String.format(Locale.ROOT, "%.1f", puck.worldVelocityMs().length() * 3.6);
            Text status = Text.translatable("hud.ballsports.hockey.status", Text.translatable(modeKey), kmh);
            int infoY = HockeyClient.isCharging() ? barY - 22 : barY - 2;
            ctx.drawCenteredTextWithShadow(mc.textRenderer, status, centerX, infoY, modeColor);

            if (holding && !HockeyClient.isCharging() && !puck.isGoalLocked()) {
                String hintKey = carrying ? "hud.ballsports.hockey.hint_carry" : "hud.ballsports.hockey.hint_free";
                ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.translatable(hintKey), centerX, infoY - 11, 0xFF94A3B8);
            }
        }
        return true;
    }
}
