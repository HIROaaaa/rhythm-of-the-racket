package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.BoardHud;
import io.github.hiroaaaa.ballsports.card.CardArmLayout;
import io.github.hiroaaaa.ballsports.card.CardDisplay;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

/**
 * Lightweight HUD renderer for Spirit Folios shared between passive free-look mode
 * ({@code AirClient.hud}) and the interactive {@link FolioActionScreen}.
 *
 * <p>Uses UNO-identical first-person curved fan layout ({@code breadth = width * 2 / 3},
 * mid-bottom-left aligned seamlessly to {@link CardArmLayout#leftArm}), compact multi-line
 * bottom-left keybind hints via {@link TableKeyHintBar}, and a top-layer bottom-right hover
 * card detail overlay drawn strictly above the first-person right picking arm.</p>
 */
final class FolioHudRenderer {
    private static final int GOLD = 0xFFD262;
    private static final int WHITE = 0xF5FAFF;
    private static final int MINT = 0x83EDCB;
    private static final int RED_TEAM = 0xE65A5A;
    private static final int BLUE_TEAM = 0x529BFF;
    private static final float HUD_SCALE = CardDisplay.HUD_SCALE;

    private FolioHudRenderer() {
    }

    // --- Shared UNO-identical first-person fan layout geometry ---

    static int fanCardW(int sh) {
        return Math.min(Math.round(47 * HUD_SCALE),
                Math.max(Math.round(24 * HUD_SCALE), Math.round(sh / 9.0F * HUD_SCALE)));
    }

    static int fanCardH(int sh) {
        return fanCardW(sh) * 3 / 2;
    }

    static int fanPitch() {
        return Math.max(1, Math.round(7 * HUD_SCALE));
    }

    static int fanBreadth(int sw) {
        return Math.max(120, sw * 2 / 3);
    }

    static int fanCapacity(int sw, int sh) {
        return Math.max(1, (fanBreadth(sw) - fanCardW(sh) - 14) / fanPitch() + 1);
    }

    static int fanCount(int sw, int sh, int handSize) {
        return Math.min(fanCapacity(sw, sh), handSize);
    }

    static int fanSpacing(int sw, int sh, int count) {
        int cw = fanCardW(sh);
        return count <= 1 ? cw : Math.min(cw * 2 / 3, (fanBreadth(sw) - cw - 14) / (count - 1));
    }

    static int fanLeftX(int sw, int sh, int count) {
        int cw = fanCardW(sh);
        return (fanBreadth(sw) - cw - Math.max(0, count - 1) * fanSpacing(sw, sh, count)) / 2;
    }

    static int fanCardY(int sh, int idx, int count, boolean interactive, boolean selected) {
        double f = (2.0 * idx - count + 1) / Math.max(1, count - 1);
        int bottomMargin = interactive ? 48 : 30;
        int base = sh - bottomMargin - fanCardH(sh) + (int) (fanPitch() * f * f);
        return selected ? base - Math.round(9 * HUD_SCALE) : base;
    }

    static BoardHud.Layout drawShared(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                      boolean interactivePopup, int selectableSeatMask, int selectedSeat) {
        float delta = mc.getRenderTickCounter().getTickDelta(false);
        return drawShared(mc, c, table, interactivePopup, selectableSeatMask, selectedSeat, delta);
    }

    static BoardHud.Layout drawShared(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                      boolean interactivePopup, int selectableSeatMask, int selectedSeat,
                                      float delta) {
        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        BoardHud.Layout layout = new BoardHud.Layout(sw, sh);
        FolioSyncSnapshot.PublicView pub = table.foliosPublic;
        int me = mc.player == null ? -1 : table.seat(mc.player.getUuid());
        FolioSyncSnapshot.PrivateView pv = mc.player == null ? null : table.foliosPrivate(mc.player.getUuid());

        // 1. Passive resting UNO-style handheld fan (mid-bottom-left aligned with left arm)
        if (!interactivePopup && me >= 0 && pv != null && !pv.selecting && !pv.hand.isEmpty()) {
            drawPassiveFirstPersonFan(mc, c, sw, sh, pv, delta);
        }

        // 2. Scaled HUD safe-area panels (seat cards, top header, right event feed)
        c.getMatrices().push();
        c.getMatrices().scale(layout.scale, layout.scale, 1.0F);
        if (pub == null) {
            String idle = Text.translatable("folio.ballsports.idle").getString();
            drawScaledLine(mc, c, idle, layout.top.x + 8, 12, layout.top.w - 16, GOLD);
            c.getMatrices().pop();
            drawCompactKeyHint(mc, c, sw, sh, interactivePopup, false);
            return layout;
        }

        for (int i = 0; i < 4; i++) {
            boolean targetable = (selectableSeatMask & (1 << i)) != 0;
            boolean picked = selectedSeat == i;
            drawSeatCard(mc, c, table, layout.seats[i], i, pub, pv, me, targetable, picked);
        }
        drawTopHeader(mc, c, table, layout.top, pub, pv);
        if (!pub.selecting) {
            drawEventFeed(mc, c, table, layout.feed, pub);
        }
        c.getMatrices().pop();

        // 3. Compact multi-line bottom-left keybind hints
        boolean canReopen = !interactivePopup && pv != null && pv.hasWindow();
        drawCompactKeyHint(mc, c, sw, sh, interactivePopup, canReopen);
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

    /** Shared UNO-style card face rendering (dynamic textured art + localized name & ore tag). */
    static void drawFolioCard(MinecraftClient mc, DrawContext c, int x, int y, int w, int h,
                              FolioSyncSnapshot.CardEntry card, boolean legal, boolean selected, boolean hover) {
        int oreCol = FolioClient.oreColor(card.ore());
        if (selected) {
            c.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFFFFD866);
        } else if (legal && hover) {
            c.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFF6CF2B8);
        } else if (legal) {
            c.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000 | oreCol);
        } else {
            c.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xCC2C3642);
        }
        Identifier tex = FolioCardTextures.face(card.kindIndex, card.oreIndex);
        c.drawTexture(tex, x, y, w, h, 0, 0, 96, 144, 96, 144);
        if (!legal && !selected) {
            c.fill(x, y, x + w, y + h, 0x6E0B1018);
        }
        // Top-right ore short badge inside card header band
        String oreTag = FolioClient.oreShort(card.ore());
        int oreW = Math.max(8, Math.round(w * 0.42F));
        drawScaledLine(mc, c, oreTag, x + w - oreW - 2, y + Math.max(2, h / 22), oreW,
                legal || selected ? oreCol : 0x8A97A5);

        // Card name inside lower-middle readable banner
        int nameBandY = y + Math.round(h * 0.63F);
        int nameBandH = Math.max(12, Math.round(h * 0.22F));
        c.fill(x + 2, nameBandY, x + w - 2, nameBandY + nameBandH, 0xC8101A26);
        String name = FolioClient.cardName(card.kindIndex);
        List<OrderedText> wrapped = mc.textRenderer.wrapLines(Text.literal(name), Math.max(16, w - 6));
        if (!wrapped.isEmpty()) {
            float scale = Math.min(0.92F, (w - 6.0F) / Math.max(1, mc.textRenderer.getWidth(wrapped.get(0))));
            int lineY = nameBandY + Math.max(1, (nameBandH - Math.round(mc.textRenderer.fontHeight * scale)) / 2);
            c.getMatrices().push();
            c.getMatrices().translate(x + w / 2.0F, lineY, 0.0F);
            c.getMatrices().scale(scale, scale, 1.0F);
            c.drawCenteredTextWithShadow(mc.textRenderer, wrapped.get(0), 0, 0,
                    legal || selected ? 0xFFF8FCFF : 0xFF8B98A6);
            c.getMatrices().pop();
        }
    }

    /**
     * Top-layer bottom-right card detail popup rendered strictly AFTER first-person arms and buttons
     * at a high Z offset so the right picking arm NEVER occludes the hovered card's details.
     */
    static void drawCardDetailOverlay(MinecraftClient mc, DrawContext c, int sw, int sh,
                                      FolioSyncSnapshot.CardEntry card) {
        if (mc == null || card == null) return;
        FolioId kind = card.kindId();
        int oreCol = FolioClient.oreColor(card.ore());
        String name = FolioClient.cardName(card.kindIndex);
        String cat = FolioClient.cardCategoryLabel(kind);
        String oreName = FolioClient.oreName(card.ore());
        String desc = FolioClient.cardDesc(card.kindIndex);
        String craftHint = FolioClient.oreCraftHint(card.ore());

        int boxW = Math.min(204, Math.max(156, sw * 31 / 100));
        int innerW = boxW - 14;
        List<OrderedText> descLines = mc.textRenderer.wrapLines(Text.literal(desc), innerW);
        int shownDesc = Math.min(5, descLines.size());
        List<OrderedText> craftLines = craftHint.isEmpty()
                ? java.util.Collections.<OrderedText>emptyList()
                : mc.textRenderer.wrapLines(Text.literal(craftHint), innerW);
        int shownCraft = Math.min(2, craftLines.size());

        int headerH = 40;
        int descH = shownDesc * 10;
        int craftH = shownCraft > 0 ? (shownCraft * 9 + 5) : 0;
        int boxH = headerH + descH + craftH + 10;
        int x = Math.max(8, sw - boxW - 8);
        int y = Math.max(8, sh - boxH - 8);

        // Flush prior draws and lift strictly above first-person right arm & HUD overlays.
        c.draw();
        c.getMatrices().push();
        c.getMatrices().translate(0.0F, 0.0F, 450.0F);

        c.fill(x - 1, y - 1, x + boxW + 1, y + boxH + 1, 0xF5DAA952);
        c.fill(x, y, x + boxW, y + boxH, 0xF40C1622);
        c.fill(x, y, x + boxW, y + 3, 0xFF000000 | oreCol);

        // Left miniature textured card thumbnail
        int thumbX = x + 7;
        int thumbY = y + 7;
        c.drawTexture(FolioCardTextures.face(card.kindIndex, card.oreIndex),
                thumbX, thumbY, 22, 33, 0, 0, 96, 144, 96, 144);
        c.fill(thumbX - 1, thumbY - 1, thumbX + 23, thumbY, 0xFFDAA952);
        c.fill(thumbX - 1, thumbY + 33, thumbX + 23, thumbY + 34, 0xFFDAA952);

        // Header text beside thumbnail: Name, Category + Ore pill
        int tx = thumbX + 28;
        int tw = boxW - 42;
        drawScaledLine(mc, c, name, tx, y + 8, tw, 0xFFE8A6);
        String meta = cat + "  ·  ◆ " + oreName;
        drawScaledLine(mc, c, meta, tx, y + 21, tw, oreCol);
        String catBar = Text.translatable("folio.ballsports.detail.hover_tag").getString();
        drawScaledLine(mc, c, catBar, tx, y + 32, tw, 0x8BA8B8);

        // Divider
        int divY = y + headerH + 3;
        c.fill(x + 7, divY, x + boxW - 7, divY + 1, 0x66DAA952);

        // Effect / range / condition lines
        int ly = divY + 4;
        for (int i = 0; i < shownDesc; i++) {
            c.drawTextWithShadow(mc.textRenderer, descLines.get(i), x + 7, ly, 0xFFEAF4FF);
            ly += 10;
        }
        if (shownCraft > 0) {
            ly += 2;
            for (int i = 0; i < shownCraft; i++) {
                c.getMatrices().push();
                c.getMatrices().translate(x + 7, ly, 0.0F);
                c.getMatrices().scale(0.86F, 0.86F, 1.0F);
                c.drawTextWithShadow(mc.textRenderer, craftLines.get(i), 0, 0, 0xFF000000 | oreCol);
                c.getMatrices().pop();
                ly += 9;
            }
        }
        c.getMatrices().pop();
    }

    /** Resting first-person handheld UNO fan while observing the table with free look. */
    private static void drawPassiveFirstPersonFan(MinecraftClient mc, DrawContext c, int sw, int sh,
                                                  FolioSyncSnapshot.PrivateView pv, float delta) {
        List<FolioSyncSnapshot.CardEntry> hand = pv.hand;
        int n = fanCount(sw, sh, hand.size());
        if (n <= 0) return;
        int cw = fanCardW(sh);
        int ch = fanCardH(sh);
        int spacing = fanSpacing(sw, sh, n);
        int leftX = fanLeftX(sw, sh, n);

        boolean showArm = mc.player != null && mc.options.getPerspective().isFirstPerson()
                && !mc.player.isInvisible() && !TableTopDownCamera.isTopDownOrBlending();
        if (showArm) {
            boolean slim = mc.player.getSkinTextures().model().getName().equals("slim");
            double aspect = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
            int mid = n / 2;
            int fanCenterX = leftX + ((n - 1) * spacing + cw) / 2;
            int fanBottomY = fanCardY(sh, mid, n, false, false) + ch;
            RoundScreen.drawFirstPersonArm(mc, c, true,
                    CardArmLayout.leftArm(sw, sh, aspect, fanCenterX, fanBottomY, slim), delta);
        }

        for (int i = 0; i < n; i++) {
            int x = leftX + i * spacing;
            int y = fanCardY(sh, i, n, false, false);
            float angle = (2.0F * i - n + 1) / Math.max(1, n - 1) * 0.085F;
            int pivotX = x + cw / 2;
            int pivotY = y + ch;
            c.getMatrices().push();
            c.getMatrices().translate(pivotX, pivotY, 0.0F);
            c.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation(angle));
            c.getMatrices().translate(-pivotX, -pivotY, 0.0F);
            drawFolioCard(mc, c, x, y, cw, ch, hand.get(i), true, false, false);
            c.getMatrices().pop();
        }
    }

    private static void drawCompactKeyHint(MinecraftClient mc, DrawContext c, int sw, int sh,
                                           boolean interactivePopup, boolean canReopen) {
        List<String> lines = new ArrayList<String>(3);
        lines.add(TableKeyHintBar.menuHintSegment() + " · " + TableKeyHintBar.viewHintSegment());
        if (interactivePopup) {
            if (TableTopDownCamera.isBoardOverhead(mc)) {
                lines.add(Text.translatable("folio.ballsports.hint_topdown_l2").getString());
                lines.add(Text.translatable("folio.ballsports.hint_topdown_l3").getString());
            } else {
                lines.add(Text.translatable("folio.ballsports.hint_popup_l2").getString());
                lines.add(Text.translatable("folio.ballsports.hint_popup_l3").getString());
            }
        } else {
            String line2 = TableKeyHintBar.zoomHintSegment();
            if (canReopen) {
                line2 = line2 + " · " + Text.translatable("folio.ballsports.reopen_short").getString();
            }
            lines.add(line2);
        }
        boolean hl = TableTopDownCamera.isBoardOverhead(mc) || TableTopDownCamera.isTopDownEnabled()
                || TableTopDownCamera.isZoomed() || canReopen;
        TableKeyHintBar.renderLines(c, mc.textRenderer, sw, sh, lines, hl);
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
        boolean isActor = pub.active && !pub.selecting && i == pub.actorSeat;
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

        if (pub.selecting) {
            boolean locked = (pub.draftLockedMask & (1 << i)) != 0;
            String st = Text.translatable(locked ? "folio.ballsports.draft.locked" : "folio.ballsports.draft.picking").getString();
            drawScaledLine(mc, c, st, x, y + 18, r.w - 11, locked ? MINT : GOLD);
            return;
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
        int dimColor = pub.selecting ? GOLD : FolioClient.dimensionColor(pub.dimension());
        panel(c, r, pub.active ? dimColor : GOLD);
        int x = r.x + 6;
        int y = r.y + 4;
        String title = Text.translatable("card.ballsports.spirit_folios").getString();
        if (pub.selecting) {
            String header = title + " · " + Text.translatable("folio.ballsports.draft.phase_title").getString();
            drawScaledLine(mc, c, header, x, y, r.w - 12, GOLD);
            String sub = FolioClient.windowPrompt(pub, pv, table, mc);
            drawScaledLine(mc, c, sub, x, y + 16, r.w - 42, WHITE);
        } else {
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
            drawScaledLine(mc, c, status, x, y + 16, r.w - 38, WHITE);
        }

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
            int swText = mc.textRenderer.getWidth(secText);
            c.drawTextWithShadow(mc.textRenderer, secText, r.x + r.w - swText - 6, y + 16,
                    left < 100 ? 0xFFFF7B73 : 0xFFCFE8E2);
        }
    }

    private static void drawEventFeed(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                      BoardHud.Rect r, FolioSyncSnapshot.PublicView pub) {
        List<FolioSyncSnapshot.PublicEvent> events = pub.recentEvents;
        if (events.isEmpty()) return;
        int lineH = 13;
        int shown = Math.min(6, events.size());
        // Place in upper-right band (clear of bottom-right hover card detail popup)
        int startY = Math.max(54, r.y - 34);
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
