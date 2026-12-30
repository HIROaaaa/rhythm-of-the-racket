package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.BoardHud;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * Lightweight HUD renderer for Spirit Folios, shared between passive free-look mode
 * ({@code AirClient.hud}) and the interactive {@link FolioActionScreen}.
 *
 * <p>Reuses {@link BoardHud.Layout}, {@link BoardHud#seatNameTextWidth}, and
 * {@link BoardHud#truncate} for consistent Monopoly/Starlight Party safe-area layout.</p>
 */
final class FolioHudRenderer {
    private static final int GOLD = 0xFFD262;
    private static final int WHITE = 0xF5FAFF;
    private static final int MINT = 0x83EDCB;
    private static final int RED_TEAM = 0xE65A5A;
    private static final int BLUE_TEAM = 0x529BFF;

    private FolioHudRenderer() {
    }

    static BoardHud.Layout drawShared(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                      boolean interactivePopup, int selectableSeatMask, int selectedSeat) {
        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        BoardHud.Layout layout = new BoardHud.Layout(sw, sh);
        FolioSyncSnapshot.PublicView pub = table.foliosPublic;
        int me = mc.player == null ? -1 : table.seat(mc.player.getUuid());
        FolioSyncSnapshot.PrivateView pv = mc.player == null ? null : table.foliosPrivate(mc.player.getUuid());

        c.getMatrices().push();
        c.getMatrices().scale(layout.scale, layout.scale, 1.0F);
        if (pub == null) {
            String idle = Text.translatable("folio.ballsports.idle").getString();
            drawScaledLine(mc, c, idle, layout.top.x + 8, 12, layout.top.w - 16, GOLD);
            drawKeyBar(mc, c, layout, interactivePopup, false);
            c.getMatrices().pop();
            return layout;
        }

        for (int i = 0; i < 4; i++) {
            boolean targetable = (selectableSeatMask & (1 << i)) != 0;
            boolean picked = selectedSeat == i;
            drawSeatCard(mc, c, table, layout.seats[i], i, pub, pv, me, targetable, picked);
        }
        drawTopHeader(mc, c, table, layout.top, pub, pv);
        drawEventFeed(mc, c, table, layout.feed, pub);
        if (!interactivePopup && me >= 0 && pv != null && !pv.hand.isEmpty()) {
            drawPassiveHandStrip(mc, c, layout, pv);
        }
        String dialogue = FolioClient.activeDialogueLine();
        if (!dialogue.isEmpty()) {
            BoardHud.Rect n = layout.notice;
            c.fill(n.x, n.y, n.x + n.w, n.y + n.h, 0xDF181E32);
            c.fill(n.x, n.y + n.h - 2, n.x + n.w, n.y + n.h, 0xFFDAA952);
            drawScaledLine(mc, c, dialogue, n.x + 6, n.y + 5, n.w - 12, 0xFFE8A8);
        }
        boolean canReopen = !interactivePopup && pv != null && pv.hasWindow();
        drawKeyBar(mc, c, layout, interactivePopup, canReopen);
        c.getMatrices().pop();
        return layout;
    }

    static int seatHitAt(BoardHud.Layout layout, double mx, double my) {
        if (layout == null) return -1;
        double lx = mx / layout.scale;
        double ly = my / layout.scale;
        for (int i = 0; i < 4; i++) {
            BoardHud.Rect r = layout.seats[i];
            if (lx >= r.x && lx < r.x + r.w && ly >= r.y && ly < r.y + r.h) {
                return i;
            }
        }
        return -1;
    }

    private static void panel(DrawContext c, BoardHud.Rect r, int edge) {
        c.fill(r.x, r.y, r.x + r.w, r.y + r.h, 0xD0000000 | edge);
        c.fill(r.x + 1, r.y + 1, r.x + r.w - 1, r.y + r.h - 1, 0xEC111B2B);
    }

    private static void drawSeatCard(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                     BoardHud.Rect r, int i, FolioSyncSnapshot.PublicView pub,
                                     FolioSyncSnapshot.PrivateView pv, int me,
                                     boolean targetable, boolean picked) {
        FolioSyncSnapshot.PublicSeat s = pub.seats[i];
        boolean isActor = pub.active && i == pub.actorSeat;
        int teamColor = s.team == 0 ? RED_TEAM : BLUE_TEAM;
        int edge = picked ? 0xFFF078 : targetable ? 0x4BE8B0 : isActor ? GOLD : s.alive ? teamColor : 0x46515E;
        panel(c, r, edge);
        c.fill(r.x + 1, r.y + 1, r.x + 4, r.y + r.h - 1, 0xFF000000 | teamColor);

        int x = r.x + 7;
        int y = r.y + 3;
        boolean hasAi = table.aiSeat(i);
        String teamShort = Text.translatable(s.team == 0 ? "folio.ballsports.team.red_short" : "folio.ballsports.team.blue_short").getString();
        String rawName = (isActor ? "▶ " : "") + "[" + teamShort + (i + 1) + "] " + FolioClient.seatName(table, mc, i);
        int nameW = BoardHud.seatNameTextWidth(hasAi, false) + 10;
        String shown = BoardHud.truncate(rawName, nameW, mc.textRenderer::getWidth);
        c.drawTextWithShadow(mc.textRenderer, shown, x, y, (0xFF << 24) | (isActor ? GOLD : s.alive ? WHITE : 0x8A94A0));
        if (hasAi) {
            String aiTag = table.folios != null && table.folios.settings.llmEnabled() ? "LLM" : "AI";
            int tw = mc.textRenderer.getWidth(aiTag);
            c.drawTextWithShadow(mc.textRenderer, aiTag, r.x + r.w - tw - 4, y, 0xFF83EDCB);
        }

        // Row 2: Creature + HP + Hand count + Distance
        String traitStr = FolioClient.traitName(s.trait());
        String hpStr = s.alive ? ("♥" + s.hp + "/" + s.maxHealth) : Text.translatable("folio.ballsports.dead").getString();
        String handStr = Text.translatable("folio.ballsports.hand_short", s.handCount).getString();
        String distStr = "";
        if (pv != null && i != me && s.alive && pv.distances[i] > 0) {
            distStr = " " + Text.translatable("folio.ballsports.dist_short", pv.distances[i]).getString();
        }
        drawScaledLine(mc, c, traitStr + "  " + hpStr + "  " + handStr + distStr, x, y + 12, r.w - 11,
                s.alive ? (s.hp <= 1 ? 0xFF7B7B : 0xD8E8FF) : 0x7A8490);

        // Row 3: Creature markers (charge / vibration / rage / coins)
        StringBuilder markers = new StringBuilder();
        if (s.charge > 0) markers.append(Text.translatable("folio.ballsports.mark.charge", s.charge).getString()).append(" ");
        if (s.vibration > 0) markers.append(Text.translatable("folio.ballsports.mark.vibration", s.vibration).getString()).append(" ");
        if (s.rage > 0) markers.append(Text.translatable("folio.ballsports.mark.rage", s.rage).getString()).append(" ");
        if (s.coins > 0) markers.append(Text.translatable("folio.ballsports.mark.coins", s.coins).getString()).append(" ");
        if (s.spent) markers.append(Text.translatable("folio.ballsports.mark.spent").getString()).append(" ");
        if (markers.length() > 0) {
            drawScaledLine(mc, c, markers.toString().trim(), x, y + 23, r.w - 11, 0xFFD97D);
        }

        // Row 4: Gear & Status zones
        StringBuilder zones = new StringBuilder();
        for (int g = 0; g < s.gear.size(); g++) {
            zones.append("[").append(FolioClient.cardName(s.gear.get(g).kindIndex)).append("] ");
        }
        for (int st = 0; st < s.status.size(); st++) {
            zones.append("!").append(FolioClient.cardName(s.status.get(st).kindIndex)).append(" ");
        }
        if (zones.length() > 0) {
            int color = s.status.isEmpty() ? MINT : 0xFF9C72;
            drawScaledLine(mc, c, zones.toString().trim(), x, y + 35, r.w - 11, color);
        }

        if (targetable) {
            String pickHint = Text.translatable("folio.ballsports.click_target").getString();
            int pw = mc.textRenderer.getWidth(pickHint);
            c.drawTextWithShadow(mc.textRenderer, pickHint, r.x + r.w - pw - 4, r.y + r.h - 11, 0xFF4BE8B0);
        }
    }

    private static void drawTopHeader(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                      BoardHud.Rect r, FolioSyncSnapshot.PublicView pub,
                                      FolioSyncSnapshot.PrivateView pv) {
        int dimColor = FolioClient.dimensionColor(pub.dimension());
        panel(c, r, pub.active ? dimColor : GOLD);
        int x = r.x + 6;
        int y = r.y + 4;
        String title = Text.translatable("card.ballsports.spirit_folios").getString();
        String dim = FolioClient.dimensionName(pub.dimension());
        String headerLeft = title + " · " + dim + " · " + Text.translatable("folio.ballsports.round", pub.round).getString();
        drawScaledLine(mc, c, headerLeft, x, y, 224, GOLD);

        String piles = Text.translatable("folio.ballsports.piles", pub.drawPileSize, pub.discardPileSize).getString();
        int pw = mc.textRenderer.getWidth(piles);
        drawScaledLine(mc, c, piles, r.x + r.w - Math.min(82, pw) - 6, y, 82, 0xB8D4E8);

        String status;
        if (!pub.active && pub.result() != GameMode.Result.PLAYING) {
            status = Text.translatable("folio.ballsports.result." + pub.result().name().toLowerCase(java.util.Locale.ROOT)).getString();
        } else if (pv != null && pv.hasWindow()) {
            status = FolioClient.windowPrompt(pub, pv, table, mc);
        } else if (pub.actorSeat >= 0 && pub.actorSeat < 4) {
            status = Text.translatable("folio.ballsports.waiting_actor",
                    pub.actorSeat + 1, FolioClient.seatName(table, mc, pub.actorSeat)).getString();
        } else {
            status = "";
        }
        drawScaledLine(mc, c, status, x, y + 16, r.w - 12, WHITE);

        // Countdown bar along bottom of top header
        if (pub.active && pub.timeoutTotalTicks > 0 && mc.world != null) {
            long now = table.pause.time(mc.world.getTime());
            long left = Math.max(0L, pub.deadlineTick - now);
            double ratio = Math.min(1.0D, left / (double) pub.timeoutTotalTicks);
            int barW = r.w - 4;
            int fillW = (int) Math.round(barW * ratio);
            int barCol = left < 100 ? 0xFFEE5B52 : left < 200 ? 0xFFF2C14E : 0xFF53E3A7;
            c.fill(r.x + 2, r.y + r.h - 4, r.x + r.w - 2, r.y + r.h - 1, 0xFF202B3D);
            if (fillW > 0) {
                c.fill(r.x + 2, r.y + r.h - 4, r.x + 2 + fillW, r.y + r.h - 1, barCol);
            }
            int sec = (int) ((left + 19) / 20);
            String secText = sec + "s";
            int sw = mc.textRenderer.getWidth(secText);
            c.drawTextWithShadow(mc.textRenderer, secText, r.x + r.w - sw - 6, y + 16,
                    left < 100 ? 0xFFFF7B73 : 0xFFCFE8E2);
        }
    }

    private static void drawEventFeed(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                      BoardHud.Rect r, FolioSyncSnapshot.PublicView pub) {
        List<FolioSyncSnapshot.PublicEvent> events = pub.recentEvents;
        if (events.isEmpty()) return;
        int lineH = 13;
        int shown = Math.min(6, events.size());
        int startY = r.y + r.h - shown * lineH;
        for (int i = events.size() - shown; i < events.size(); i++) {
            FolioSyncSnapshot.PublicEvent ev = events.get(i);
            String line = FolioClient.formatEvent(ev, table, mc);
            if (line.isEmpty()) continue;
            c.fill(r.x, startY, r.x + r.w, startY + lineH - 1, 0xB00C1524);
            int accent = ev.eventType == FolioSyncSnapshot.EVT_DAMAGE || ev.eventType == FolioSyncSnapshot.EVT_DEATH
                    ? 0xFFE65A5A : ev.eventType == FolioSyncSnapshot.EVT_HEAL || ev.eventType == FolioSyncSnapshot.EVT_RESCUED
                    ? 0xFF4BE39E : 0xFFDAA952;
            c.fill(r.x, startY, r.x + 2, startY + lineH - 1, accent);
            drawScaledLine(mc, c, line, r.x + 5, startY + 2, r.w - 8, WHITE);
            startY += lineH;
        }
    }

    private static void drawPassiveHandStrip(MinecraftClient mc, DrawContext c,
                                             BoardHud.Layout layout, FolioSyncSnapshot.PrivateView pv) {
        List<FolioSyncSnapshot.CardEntry> hand = pv.hand;
        int n = hand.size();
        int cardW = 46;
        int cardH = 30;
        int maxRowW = layout.board.w;
        int step = n <= 1 ? cardW : Math.min(cardW + 3, Math.max(24, (maxRowW - cardW) / (n - 1)));
        int totalW = cardW + Math.max(0, n - 1) * step;
        int startX = layout.board.x + (layout.board.w - totalW) / 2;
        int y = layout.keys.y - cardH - 4;
        for (int i = 0; i < n; i++) {
            FolioSyncSnapshot.CardEntry card = hand.get(i);
            int x = startX + i * step;
            FolioId kind = card.kindId();
            int oreCol = FolioClient.oreColor(card.ore());
            c.fill(x, y, x + cardW, y + cardH, 0xE6000000 | oreCol);
            c.fill(x + 1, y + 1, x + cardW - 1, y + cardH - 1, 0xF0000000 | FolioClient.cardTint(kind));
            drawScaledLine(mc, c, "◆" + FolioClient.oreShort(card.ore()), x + 3, y + 3, cardW - 6, oreCol);
            drawScaledLine(mc, c, FolioClient.cardName(card.kindIndex), x + 3, y + 14, cardW - 6, WHITE);
        }
    }

    private static void drawKeyBar(MinecraftClient mc, DrawContext c, BoardHud.Layout layout,
                                   boolean interactivePopup, boolean canReopen) {
        String keys;
        if (interactivePopup) {
            keys = Text.translatable(TableTopDownCamera.isBoardOverhead(mc)
                    ? "folio.ballsports.keys_popup_topdown" : "folio.ballsports.keys_popup").getString();
        } else {
            keys = Text.translatable(TableTopDownCamera.boardView(mc)
                    ? "board.ballsports.keys" : "board.ballsports.view").getString();
            if (canReopen) {
                keys += "  " + Text.translatable("folio.ballsports.reopen_hint").getString();
            }
        }
        BoardHud.Rect k = layout.keys;
        int textW = Math.min(k.w - 8, mc.textRenderer.getWidth(keys));
        drawScaledLine(mc, c, keys, k.x + (k.w - textW) / 2, k.y + 5, k.w - 8, WHITE);
    }

    static void drawScaledLine(MinecraftClient mc, DrawContext c, String s, int x, int y, int maxW, int rgb) {
        if (s == null || s.isEmpty() || maxW <= 0) return;
        float k = Math.min(1.0F, maxW / (float) Math.max(1, mc.textRenderer.getWidth(s)));
        c.getMatrices().push();
        c.getMatrices().translate(x, y, 0.0F);
        c.getMatrices().scale(k, k, 1.0F);
        c.drawTextWithShadow(mc.textRenderer, s, 0, 0, 0xFF000000 | (rgb & 0xFFFFFF));
        c.getMatrices().pop();
    }
}
