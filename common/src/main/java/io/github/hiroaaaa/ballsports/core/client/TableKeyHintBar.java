package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * Unified compact bottom-right keybind hint strip shared across all seated tabletop games
 * (Spirit Folios, UNO, Dou Dizhu, Blackjack, Eleven Points, Texas Hold'em, Three Card Brag,
 * Aeroplane Chess, Monopoly, Starlight Party, Mahjong, and Xiangqi).
 */
public final class TableKeyHintBar {
    private static final float SCALE = 0.80F;
    private static final int PAD_X = 5;
    private static final int PAD_Y = 2;
    private static final int MARGIN = 6;
    private static final int BG = 0xC40D1720;
    private static final int BORDER = 0xAA8F7744;
    private static final int BORDER_ACTIVE = 0xDDE5BF66;

    private TableKeyHintBar() {
    }

    public static String menuKeyName() {
        return XiangqiCrosshairController.keyOpenMenu != null
                ? XiangqiCrosshairController.keyOpenMenu.getBoundKeyLocalizedText().getString()
                : "M";
    }

    public static String menuHintSegment() {
        return Text.translatable("hud.ballsports.table_hint.settings", menuKeyName()).getString();
    }

    public static String viewHintSegment() {
        return TableTopDownCamera.hudToggleHintText().getString();
    }

    public static String zoomHintSegment() {
        return TableTopDownCamera.hudZoomHintText().getString();
    }

    /** Renders a compact, unobtrusive bottom-right hint pill and returns its top Y coordinate. */
    public static int render(DrawContext ctx, TextRenderer tr, int sw, int sh, String text, boolean highlight) {
        return renderAtOffset(ctx, tr, sw, sh, text, highlight, 0);
    }

    /** Renders above an optional bottom offset (in scaled GUI pixels) and returns the pill top Y. */
    public static int renderAtOffset(DrawContext ctx, TextRenderer tr, int sw, int sh,
                                     String text, boolean highlight, int bottomOffset) {
        if (ctx == null || tr == null || text == null || text.isEmpty()) {
            return sh - MARGIN - bottomOffset;
        }
        int maxTextW = Math.max(80, Math.round((sw * 0.62F - PAD_X * 2) / SCALE));
        String shown = tr.trimToWidth(text, maxTextW);
        int textW = tr.getWidth(shown);
        int boxW = Math.round(textW * SCALE) + PAD_X * 2;
        int boxH = Math.round(tr.fontHeight * SCALE) + PAD_Y * 2 + 1;
        int x = Math.max(MARGIN, sw - boxW - MARGIN);
        int y = Math.max(MARGIN, sh - boxH - MARGIN - bottomOffset);

        int border = highlight ? BORDER_ACTIVE : BORDER;
        ctx.fill(x, y, x + boxW, y + boxH, BG);
        ctx.fill(x, y, x + boxW, y + 1, border);
        ctx.fill(x, y + boxH - 1, x + boxW, y + boxH, border);
        ctx.fill(x, y, x + 1, y + boxH, border);
        ctx.fill(x + boxW - 1, y, x + boxW, y + boxH, border);

        ctx.getMatrices().push();
        ctx.getMatrices().translate(x + PAD_X, y + PAD_Y + 1, 0.0F);
        ctx.getMatrices().scale(SCALE, SCALE, 1.0F);
        ctx.drawTextWithShadow(tr, shown, 0, 0, highlight ? 0xFFFFE588 : 0xFFD6E4DC);
        ctx.getMatrices().pop();
        return y;
    }
}
