package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;

public final class TablePauseLabel {
    private TablePauseLabel() {}

    public static boolean hud(net.minecraft.client.gui.DrawContext ctx, String names) {
        if (names.isEmpty()) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer font = mc.textRenderer;
        Text title = Text.translatable("table.ballsports.paused", names);
        Text hint = Text.translatable("table.ballsports.pause_hint");
        int width = mc.getWindow().getScaledWidth();
        int half = Math.max(font.getWidth(title), font.getWidth(hint)) / 2 + 9;
        float scale = Math.min(1F, (width - 8F) / (2 * half));
        MatrixStack matrices = ctx.getMatrices();
        matrices.push();
        matrices.translate(width / 2F, 6, 0);
        matrices.scale(scale, scale, 1);
        ctx.fill(-half, 0, half, 30, 0xEA17202D);
        ctx.drawCenteredTextWithShadow(font, title, 0, 5, 0xFFFFCE68);
        ctx.drawCenteredTextWithShadow(font, hint, 0, 17, 0xFFFFFFFF);
        matrices.pop();
        return true;
    }

    public static void draw(String names, MatrixStack matrices, VertexConsumerProvider buffers) {
        if (names.isEmpty()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer font = mc.textRenderer;
        Text title = Text.translatable("table.ballsports.paused", names);
        Text hint = Text.translatable("table.ballsports.pause_hint");
        matrices.push();
        matrices.translate(.5, 1.58, .5);
        matrices.multiply(mc.getEntityRenderDispatcher().getRotation());
        float scale = Math.min(.012F, 2.8F / Math.max(font.getWidth(title), font.getWidth(hint)));
        matrices.scale(-scale, -scale, scale);
        font.draw(title, -font.getWidth(title) / 2F, -12, 0xffffce68, false,
                matrices.peek().getPositionMatrix(), buffers, TextRenderer.TextLayerType.NORMAL, 0xb0000000, 0xf000f0);
        font.draw(hint, -font.getWidth(hint) / 2F, 0, 0xffffffff, false,
                matrices.peek().getPositionMatrix(), buffers, TextRenderer.TextLayerType.NORMAL, 0xb0000000, 0xf000f0);
        matrices.pop();
    }
}
