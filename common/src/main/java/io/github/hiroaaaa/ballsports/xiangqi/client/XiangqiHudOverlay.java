package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceSubtitle;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Non-blocking free-look HUD overlay for seated Chinese Chess play:
 * top turn/timer/check bar, maid subtitle strip, and compact bottom-right keybind hints.
 */
public final class XiangqiHudOverlay {

    private static final int WALNUT_BG = 0xCC16100E;
    private static final int GOLD = 0xFFE3B868;
    private static final int GOLD_BORDER = 0xBB9F7A3E;
    private static final int SUB_BG = 0xCC121A18;

    private XiangqiHudOverlay() {
    }

    public static void render(DrawContext ctx, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || mc.options.hudHidden || mc.currentScreen != null) {
            return;
        }
        XiangqiTableBlockEntity table = XiangqiCrosshairController.seatedTable(mc);
        if (table == null) {
            return;
        }
        if (io.github.hiroaaaa.ballsports.core.client.TablePauseLabel.hud(ctx, table.pause.waiting())) return;
        XiangqiCrosshairController.refreshHover(mc, table, tickDelta);

        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        TextRenderer tr = mc.textRenderer;

        renderTopStatusBar(ctx, tr, mc, table, sw);
        renderVoiceSubtitle(ctx, tr, mc, table, sw, sh, tickDelta);
        renderKeybindHints(ctx, tr, table, sw, sh);
    }

    private static Text txt(String key, Object... args) {
        return Text.translatable("xiangqi.ballsports." + key, args);
    }

    private static void renderTopStatusBar(DrawContext ctx, TextRenderer tr, MinecraftClient mc,
                                           XiangqiTableBlockEntity table, int sw) {
        int barW = Math.min(430, sw - 16);
        int bx = (sw - barW) / 2;
        int by = 6;
        int bh = 30;
        ctx.fill(bx, by, bx + barW, by + bh, WALNUT_BG);
        ctx.drawBorder(bx, by, barW, bh, GOLD_BORDER);

        String redLabel = formatSeatLabel(tr, table, 0);
        ctx.drawTextWithShadow(tr, Text.literal(redLabel).formatted(Formatting.RED), bx + 8, by + 4, 0xFFFF7A70);
        String redCap = txt("hud.captured", table.capturedPieceCount(XiangqiSide.BLACK)).getString();
        ctx.drawText(tr, redCap, bx + 8, by + 17, 0xFFD9C7A3, false);

        String blackLabel = formatSeatLabel(tr, table, 1);
        int bw = tr.getWidth(blackLabel);
        ctx.drawTextWithShadow(tr, Text.literal(blackLabel).formatted(Formatting.AQUA),
                bx + barW - 8 - bw, by + 4, 0xFF9ED0DE);
        String blackCap = txt("hud.captured", table.capturedPieceCount(XiangqiSide.RED)).getString();
        int bcw = tr.getWidth(blackCap);
        ctx.drawText(tr, blackCap, bx + barW - 8 - bcw, by + 17, 0xFFD9C7A3, false);

        XiangqiBoard board = table.board();
        Text centerTitle;
        int centerCol = GOLD;
        if (!table.playing()) {
            if (board.status() != XiangqiBoard.Status.ONGOING) {
                centerTitle = txt("hud.result." + board.status().name().toLowerCase() + "." + board.endReason().key);
                centerCol = 0xFFFFE57F;
            } else {
                centerTitle = txt("hud.waiting");
            }
        } else if (board.isInCheck(board.turn())) {
            centerTitle = txt("hud.check", txt("side." + board.turn().key));
            centerCol = 0xFFFF5A4E;
        } else {
            centerTitle = txt("hud.turn", txt("side." + board.turn().key));
            centerCol = board.turn() == XiangqiSide.RED ? 0xFFFF8878 : 0xFF9AD8EA;
        }
        ctx.drawCenteredTextWithShadow(tr, centerTitle, sw / 2, by + 4, centerCol);

        long now = mc.world != null ? mc.world.getTime() : 0L;
        int remSec = table.turnRemainingSeconds(now);
        String subCenter = table.playing()
                ? (remSec >= 0 ? txt("hud.timer", remSec).getString() : txt("hud.unlimited").getString())
                : txt("hud.rule_summary", table.rules.maidDifficulty().label().getString()).getString();
        if (table.playing() && (table.drawOfferMask() != 0 || table.undoOfferMask() != 0)) {
            subCenter = txt(table.drawOfferMask() != 0 ? "hud.draw_pending" : "hud.undo_pending").getString();
        }
        ctx.drawCenteredTextWithShadow(tr, Text.literal(subCenter), sw / 2, by + 17, 0xFFE6D6B8);
    }

    private static String formatSeatLabel(TextRenderer tr, XiangqiTableBlockEntity table, int seatIdx) {
        String sideTag = txt("side.short." + (seatIdx == 0 ? "red" : "black")).getString();
        UUID occ = table.occupant(seatIdx);
        if (occ == null) {
            return sideTag + " " + txt("seat.vacant").getString();
        }
        String name = table.seatDisplayName(seatIdx);
        boolean isHost = table.owner(seatIdx) != null && table.isHost(table.owner(seatIdx));
        String hostTag = isHost ? " [" + txt("seat.host").getString() + "]" : "";
        String maidTag = table.isMaidSeat(seatIdx) ? " [" + txt("seat.maid").getString() + "]" : "";
        String readyTag = !table.playing() && table.owner(seatIdx) != null && table.isReady(seatIdx) ? " ✔" : "";
        return sideTag + " " + tr.trimToWidth(name, 82) + hostTag + maidTag + readyTag;
    }

    private static void renderVoiceSubtitle(DrawContext ctx, TextRenderer tr, MinecraftClient mc,
                                            XiangqiTableBlockEntity table, int sw, int sh, float delta) {
        if (mc.world == null || !table.rules.isVoices()) {
            return;
        }
        XiangqiVoiceSubtitle sub = table.voiceSubtitle();
        float alpha = sub.alpha(mc.world.getTime(), delta);
        if (alpha <= 0.02F || sub.voice() == null) {
            return;
        }
        String speakerName = sub.speaker().isEmpty() ? txt("seat.maid").getString() : sub.speaker();
        Text full = Text.translatable("voice.ballsports.subtitle_format",
                Text.literal(speakerName).formatted(Formatting.GOLD),
                Text.translatable(sub.voice().translationKey()).formatted(Formatting.WHITE))
                .formatted(Formatting.GOLD);

        int boxW = Math.min(300, sw - 48);
        List<OrderedText> wrapped = tr.wrapLines(full, boxW - 16);
        if (wrapped.isEmpty()) {
            return;
        }
        int lineCount = Math.min(2, wrapped.size());
        int boxH = 10 + lineCount * 11;
        int bx = (sw - boxW) / 2;
        int by = sh - 46 - boxH;

        int aBg = ((int) (alpha * 0xCC) & 0xFF) << 24;
        int aBorder = ((int) (alpha * 0xFF) & 0xFF) << 24;
        int aText = ((int) (alpha * 0xFF) & 0xFF) << 24;

        ctx.fill(bx, by, bx + boxW, by + boxH, aBg | (SUB_BG & 0x00FFFFFF));
        ctx.drawBorder(bx, by, boxW, boxH, aBorder | (GOLD_BORDER & 0x00FFFFFF));
        for (int i = 0; i < lineCount; i++) {
            ctx.drawCenteredTextWithShadow(tr, wrapped.get(i), sw / 2, by + 5 + i * 11, aText | 0x00FFFFFF);
        }
    }

    private static void renderKeybindHints(DrawContext ctx, TextRenderer tr, XiangqiTableBlockEntity table, int sw, int sh) {
        String menuKey = XiangqiCrosshairController.keyOpenMenu != null
                ? XiangqiCrosshairController.keyOpenMenu.getBoundKeyLocalizedText().getString()
                : "M";
        String firstHint = table.playing()
                ? txt("hud.hint_play").getString()
                : txt("hud.hint_lobby", menuKey).getString();
        String viewHint = TableTopDownCamera.hudToggleHintText().getString();
        String menuHint = table.playing() ? ("  " + txt("hud.hint_menu", menuKey).getString()) : "";
        String leaveHint = "  " + txt("hud.hint_leave").getString();
        String line = firstHint + menuHint + "  " + viewHint + leaveHint;

        int hw = tr.getWidth(line) + 12;
        int hx = sw - hw - 8;
        int hy = sh - 20;
        ctx.fill(hx, hy, hx + hw, hy + 14, WALNUT_BG);
        ctx.drawBorder(hx, hy, hw, 14, GOLD_BORDER);
        ctx.drawText(tr, line, hx + 6, hy + 3,
                TableTopDownCamera.isTopDownEnabled() ? 0xFFFFE588 : 0xFFE8D8B8, false);
    }
}
