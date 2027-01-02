package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * Unified compact bottom-left keybind hint strip shared across all seated tabletop games
 * (Spirit Folios, UNO, Dou Dizhu, Blackjack, Eleven Points, Texas Hold'em, Three Card Brag,
 * Aeroplane Chess, Monopoly, Starlight Party, Mahjong, and Xiangqi).
 *
 * <p>Uses compact multi-line layout anchored at the bottom-left corner so long hints never
 * collide with the bottom-right card detail popup, right event feed, or centered fan/buttons.</p>
 */
public final class TableKeyHintBar {
    private static final float SCALE = 0.76F;
    private static final int PAD_X = 5;
    private static final int PAD_Y = 3;
    private static final int LINE_GAP = 2;
    private static final int MARGIN = 6;
    private static final int BG = 0xC60D1720;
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

    /** Renders a compact bottom-left hint pill (auto-wrapping long " · " hints into 2 lines) and returns top Y. */
    public static int render(DrawContext ctx, TextRenderer tr, int sw, int sh, String text, boolean highlight) {
        return renderAtOffset(ctx, tr, sw, sh, text, highlight, 0);
    }

    /** Renders above an optional bottom offset (in scaled GUI pixels) at bottom-left and returns pill top Y. */
    public static int renderAtOffset(DrawContext ctx, TextRenderer tr, int sw, int sh,
                                     String text, boolean highlight, int bottomOffset) {
        if (ctx == null || tr == null || text == null || text.isEmpty()) {
            return sh - MARGIN - bottomOffset;
        }
        int maxSingleW = Math.max(110, Math.round((sw * 0.36F - PAD_X * 2) / SCALE));
        List<String> lines = splitCompactLines(tr, text, maxSingleW);
        return renderLinesAtOffset(ctx, tr, sw, sh, lines, highlight, bottomOffset);
    }

    /** Renders an explicit list of 1..3 short lines anchored at bottom-left and returns the pill top Y. */
    public static int renderLines(DrawContext ctx, TextRenderer tr, int sw, int sh,
                                  List<String> lines, boolean highlight) {
        return renderLinesAtOffset(ctx, tr, sw, sh, lines, highlight, 0);
    }

    /** Renders an explicit list of 1..3 short lines anchored at bottom-left with a bottom offset. */
    public static int renderLinesAtOffset(DrawContext ctx, TextRenderer tr, int sw, int sh,
                                          List<String> lines, boolean highlight, int bottomOffset) {
        if (ctx == null || tr == null || lines == null || lines.isEmpty()) {
            return sh - MARGIN - bottomOffset;
        }
        int maxTextW = Math.max(96, Math.round((sw * 0.44F - PAD_X * 2) / SCALE));
        List<String> shown = new ArrayList<String>(lines.size());
        int widest = 0;
        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw == null || raw.trim().isEmpty()) continue;
            String trimmed = tr.trimToWidth(raw.trim(), maxTextW);
            shown.add(trimmed);
            widest = Math.max(widest, tr.getWidth(trimmed));
        }
        if (shown.isEmpty()) {
            return sh - MARGIN - bottomOffset;
        }

        int scaledLineH = Math.max(7, Math.round(tr.fontHeight * SCALE));
        int boxW = Math.round(widest * SCALE) + PAD_X * 2;
        int boxH = shown.size() * scaledLineH + Math.max(0, shown.size() - 1) * LINE_GAP + PAD_Y * 2;
        int x = MARGIN;
        int y = Math.max(MARGIN, sh - boxH - MARGIN - bottomOffset);

        int border = highlight ? BORDER_ACTIVE : BORDER;
        ctx.fill(x, y, x + boxW, y + boxH, BG);
        ctx.fill(x, y, x + boxW, y + 1, border);
        ctx.fill(x, y + boxH - 1, x + boxW, y + boxH, border);
        ctx.fill(x, y, x + 1, y + boxH, border);
        ctx.fill(x + boxW - 1, y, x + boxW, y + boxH, border);

        int textColor = highlight ? 0xFFFFE588 : 0xFFD6E4DC;
        for (int i = 0; i < shown.size(); i++) {
            int ly = y + PAD_Y + i * (scaledLineH + LINE_GAP);
            ctx.getMatrices().push();
            ctx.getMatrices().translate(x + PAD_X, ly, 0.0F);
            ctx.getMatrices().scale(SCALE, SCALE, 1.0F);
            ctx.drawTextWithShadow(tr, shown.get(i), 0, 0, textColor);
            ctx.getMatrices().pop();
        }
        return y;
    }

    private static List<String> splitCompactLines(TextRenderer tr, String text, int maxLineW) {
        if (tr.getWidth(text) <= maxLineW) {
            return Collections.singletonList(text);
        }
        String[] parts = text.split("\\s*(?:·|  )\\s*");
        if (parts.length <= 1) {
            return Collections.singletonList(text);
        }
        List<String> lines = new ArrayList<String>(3);
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.isEmpty()) continue;
            if (cur.length() == 0) {
                cur.append(p);
            } else {
                String candidate = cur + " · " + p;
                if (tr.getWidth(candidate) <= maxLineW || lines.size() >= 2) {
                    cur.append(" · ").append(p);
                } else {
                    lines.add(cur.toString());
                    cur.setLength(0);
                    cur.append(p);
                }
            }
        }
        if (cur.length() > 0) {
            lines.add(cur.toString());
        }
        return lines;
    }
}
