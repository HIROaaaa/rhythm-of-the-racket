package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.BoardHud;
import io.github.hiroaaaa.ballsports.card.CardArmLayout;
import io.github.hiroaaaa.ballsports.card.CardDisplay;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.FolioSyncSnapshot;
import io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;

/**
 * Phase 3B HUD renderer for Spirit Folios shared between passive free-look mode
 * ({@code AirClient.hud}) and the interactive {@link FolioActionScreen}.
 *
 * <ul>
 *   <li>Completely removes the legacy top-left 4-seat panel to free the left viewport;</li>
 *   <li>Renders crisp 3D-&gt;2D screen-space compact floating overhead seat plaques with Minecraft
 *       vanilla heart sprites ({@code hud/heart/container} &amp; {@code hud/heart/full}),
 *       2-3 dynamic rows (auto-collapsing row 3 when gear &amp; status are empty), and distance scale clamping;</li>
 *   <li>Renders a matching compact self status capsule above the bottom-left keybind hints in first-person,
 *       while showing all 4 seat plaques overhead in {@code U} top-down view;</li>
 *   <li>Provides enlarged (+28%) first-person hand fan geometry and top-layer ({@code z = 450})
 *       bottom-right card &amp; creature detail overlays strictly above the first-person right arm.</li>
 * </ul>
 */
final class FolioHudRenderer {
    private static final int GOLD = 0xFFD262;
    private static final int WHITE = 0xF5FAFF;
    private static final int MINT = 0x83EDCB;
    private static final int RED_TEAM = 0xE65A5A;
    private static final int BLUE_TEAM = 0x529BFF;
    private static final float HUD_SCALE = CardDisplay.HUD_SCALE;
    /** Phase 3B +28% hand enlargement over the UNO-aligned 3A baseline. */
    private static final float FAN_SCALE = HUD_SCALE * 1.28F;

    private static final Identifier GUI_ICONS = new Identifier("minecraft", "textures/gui/icons.png");

    private static final float PLAQUE_TEXT_SCALE = 0.75F;
    private static final float PLAQUE_HEART_SCALE = 0.78F;
    private static final int PLAQUE_MIN_W = 98;
    private static final int PLAQUE_MAX_W = 122;

    static final class PlaqueHit {
        final int seat;
        final float x, y, w, h;
        final float centerX, centerY;
        final boolean selfCapsule;

        PlaqueHit(int seat, float x, float y, float w, float h, boolean selfCapsule) {
            this.seat = seat;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.centerX = x + w * 0.5F;
            this.centerY = y + h * 0.5F;
            this.selfCapsule = selfCapsule;
        }

        boolean contains(double mx, double my, float pad) {
            return mx >= x - pad && mx <= x + w + pad && my >= y - pad && my <= y + h + pad;
        }
    }

    static final class HudState {
        final BoardHud.Layout layout;
        final List<PlaqueHit> plaques;
        final int keyHintTopY;

        HudState(BoardHud.Layout layout, List<PlaqueHit> plaques, int keyHintTopY) {
            this.layout = layout;
            this.plaques = plaques;
            this.keyHintTopY = keyHintTopY;
        }

        PlaqueHit plaqueAt(double mx, double my, float pad) {
            for (int i = plaques.size() - 1; i >= 0; i--) {
                PlaqueHit hit = plaques.get(i);
                if (hit.contains(mx, my, pad)) return hit;
            }
            return null;
        }

        PlaqueHit plaqueForSeat(int seat) {
            for (int i = 0; i < plaques.size(); i++) {
                if (plaques.get(i).seat == seat) return plaques.get(i);
            }
            return null;
        }
    }

    private FolioHudRenderer() {
    }

    // --- Enlarged (+28%) Phase 3B first-person curved fan layout geometry ---

    static int fanCardW(int sh) {
        return Math.min(Math.round(60 * HUD_SCALE),
                Math.max(Math.round(31 * HUD_SCALE), Math.round(sh / 9.0F * FAN_SCALE)));
    }

    static int fanCardH(int sh) {
        return fanCardW(sh) * 3 / 2;
    }

    static int fanPitch() {
        return Math.max(1, Math.round(6 * HUD_SCALE));
    }

    static int fanCenterX(int sw) {
        return Math.round(sw * 0.49F);
    }

    static int fanSpanMax(int sw) {
        // Leaves left bottom clear for key hints + self capsule and right bottom clear for detail popup
        int safe = Math.max(148, sw - 236);
        return Math.min(Math.round(sw * 0.58F), safe);
    }

    static int fanBreadth(int sw) {
        return fanSpanMax(sw);
    }

    static int fanCapacity(int sw, int sh) {
        int cw = fanCardW(sh);
        int minStep = Math.max(16, Math.round(cw * 0.34F));
        return Math.max(1, (fanSpanMax(sw) - cw) / minStep + 1);
    }

    static int fanCount(int sw, int sh, int handSize) {
        return Math.min(fanCapacity(sw, sh), handSize);
    }

    static int fanSpacing(int sw, int sh, int count) {
        int cw = fanCardW(sh);
        if (count <= 1) return cw;
        int span = fanSpanMax(sw);
        // Spacious spread for 1-5 cards; smoothly increases overlap for 6+ without shrinking card size
        int ideal = count <= 5 ? Math.round(cw * 0.80F) : Math.round(cw * 0.66F);
        return Math.max(14, Math.min(ideal, (span - cw) / (count - 1)));
    }

    static int fanLeftX(int sw, int sh, int count) {
        int cw = fanCardW(sh);
        int totalW = cw + Math.max(0, count - 1) * fanSpacing(sw, sh, count);
        int cx = fanCenterX(sw);
        int raw = cx - totalW / 2;
        return Math.max(8, Math.min(sw - totalW - 8, raw));
    }

    static int fanCardY(int sh, int idx, int count, boolean interactive, boolean selected) {
        double f = (2.0 * idx - count + 1) / Math.max(1, count - 1);
        int bottomMargin = interactive ? 18 : 14;
        int base = sh - bottomMargin - fanCardH(sh) + (int) (fanPitch() * f * f);
        return selected ? base - Math.round(12 * HUD_SCALE) : base;
    }

    static HudState drawShared(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                               boolean interactivePopup, int selectableSeatMask, int selectedSeat) {
        float delta = mc.getTickDelta();
        return drawShared(mc, c, table, interactivePopup, selectableSeatMask, selectedSeat, true, -1, delta);
    }

    static HudState drawShared(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                               boolean interactivePopup, int selectableSeatMask, int selectedSeat,
                               boolean offensiveAim, int hoveredSeat, float delta) {
        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        BoardHud.Layout layout = new BoardHud.Layout(sw, sh);
        FolioSyncSnapshot.PublicView pub = table.foliosPublic;
        int me = mc.player == null ? -1 : table.seat(mc.player.getUuid());
        FolioSyncSnapshot.PrivateView pv = (me < 0 || mc.player == null) ? null : table.foliosPrivate(mc.player.getUuid());
        boolean topDown = TableTopDownCamera.isTopDownOrBlending() || TableTopDownCamera.isBoardOverhead(mc);

        List<PlaqueHit> plaques = new ArrayList<PlaqueHit>(4);

        // 1. Compact multi-line bottom-left keybind hints (seated players only; spectators have dedicated bar)
        boolean canReopen = !interactivePopup && pv != null && pv.hasWindow();
        int keyHintTopY = me >= 0 ? drawCompactKeyHint(mc, c, sw, sh, interactivePopup, canReopen) : sh - 26;

        // 2. Top-center streamlined header + live action ticker (ZERO top-left 4-seat HUD!)
        c.getMatrices().push();
        c.getMatrices().scale(layout.scale, layout.scale, 1.0F);
        if (pub == null) {
            String idle = Text.translatable("folio.ballsports.idle").getString();
            drawScaledLine(mc, c, idle, layout.top.x + 8, 12, layout.top.w - 16, GOLD);
            c.getMatrices().pop();
            return new HudState(layout, plaques, keyHintTopY);
        }
        drawTopHeader(mc, c, table, layout.top, pub, pv);
        if (!pub.selecting) {
            drawLiveActionTicker(mc, c, table, layout.top, pub);
        }
        c.getMatrices().pop();

        // Compute screen-space bounding box of the upper-right event feed so overhead plaques avoid colliding with it
        boolean feedVisible = !pub.selecting && !pub.recentEvents.isEmpty();
        int feedLogicalW = 176;
        int feedLogicalX = Math.max(layout.top.x + layout.top.w + 6,
                Math.round(sw / Math.max(0.25F, layout.scale)) - feedLogicalW - 6);
        int feedLogicalY = 52;
        int feedShownCount = feedVisible ? Math.min(5, pub.recentEvents.size()) : 0;
        int feedLogicalH = feedShownCount * 14 + 4;
        float feedScreenLeft = feedLogicalX * layout.scale;
        float feedScreenTop = feedLogicalY * layout.scale;
        float feedScreenBottom = (feedLogicalY + feedLogicalH) * layout.scale;

        // 3. 3D->2D Overhead Floating Compact Seat Plaques (MC vanilla hearts)
        boolean selfShownOverhead = false;
        for (int i = 0; i < 4; i++) {
            boolean isSelf = (i == me);
            if (isSelf && !topDown) {
                continue;
            }
            Vec3d anchor = FolioWorldProjector.seatHeadWorldPos(mc, table, i, delta, topDown);
            FolioWorldProjector.ScreenPos sp = FolioWorldProjector.project(mc, anchor, sw, sh);
            if (!sp.visible) {
                continue;
            }
            float pScale = FolioWorldProjector.plaqueScale(sp.depth, topDown);
            boolean targetable = (selectableSeatMask & (1 << i)) != 0;
            boolean picked = selectedSeat == i;
            boolean hovered = hoveredSeat == i;
            PlaqueHit hit = drawCompactSeatPlaque(mc, c, table, i, pub, pv, me,
                    sp.sx, sp.sy, pScale, true, targetable, picked, hovered, offensiveAim, false,
                    feedVisible, feedScreenLeft, feedScreenTop, feedScreenBottom);
            if (hit != null) {
                plaques.add(hit);
                if (isSelf) selfShownOverhead = true;
            }
        }

        // 4. First-person self status capsule fallback (directly above bottom-left keybind hints)
        if (me >= 0 && (!topDown || !selfShownOverhead)) {
            boolean targetable = (selectableSeatMask & (1 << me)) != 0;
            boolean picked = selectedSeat == me;
            boolean hovered = hoveredSeat == me;
            PlaqueHit selfHit = drawCompactSeatPlaque(mc, c, table, me, pub, pv, me,
                    6.0F, keyHintTopY - 3.0F, 1.0F, false, targetable, picked, hovered, offensiveAim, true,
                    false, 0.0F, 0.0F, 0.0F);
            if (selfHit != null) {
                plaques.add(selfHit);
            }
        }

        // 5. Right-side event feed rendered at z = 80 (strictly above overhead seat plaques, below modals & details)
        if (feedVisible) {
            c.getMatrices().push();
            c.getMatrices().translate(0.0F, 0.0F, 80.0F);
            c.getMatrices().scale(layout.scale, layout.scale, 1.0F);
            drawEventFeed(mc, c, table, feedLogicalX, feedLogicalY, feedLogicalW, pub);
            c.getMatrices().pop();
        }

        // 6. Passive resting enlarged first-person handheld fan while observing with free look
        if (!interactivePopup && me >= 0 && pv != null && !pv.selecting && !pv.hand.isEmpty()) {
            drawPassiveFirstPersonFan(mc, c, sw, sh, pv, delta);
        }

        return new HudState(layout, plaques, keyHintTopY);
    }

    /**
     * Renders a crisp, compact 2-to-3 row seat plaque (logical width 98..122px) either anchored above
     * a projected head point ({@code centeredAbove = true}) or bottom-left above keybind hints
     * ({@code centeredAbove = false}). Uses Minecraft 1.21.1 vanilla heart textures.
     */
    private static PlaqueHit drawCompactSeatPlaque(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                                   int seat, FolioSyncSnapshot.PublicView pub,
                                                   FolioSyncSnapshot.PrivateView pv, int me,
                                                   float anchorX, float anchorY, float scale,
                                                   boolean centeredAbove, boolean targetable,
                                                   boolean picked, boolean hovered,
                                                   boolean offensiveAim, boolean selfCapsule,
                                                   boolean avoidFeed, float feedLeft,
                                                   float feedTop, float feedBottom) {
        FolioSyncSnapshot.PublicSeat s = pub.seats[seat];
        boolean isActor = pub.active && !pub.selecting && seat == pub.actorSeat;
        int teamColor = s.team == 0 ? RED_TEAM : BLUE_TEAM;
        boolean hasRow3 = !pub.selecting && s.alive && (!s.gear.isEmpty() || !s.status.isEmpty());

        int padX = 3;
        int padY = 2;
        int row1H = 9;
        int row2H = 9;
        int row3H = hasRow3 ? 9 : 0;
        int gap = 1;
        int logicalH = padY * 2 + row1H + gap + row2H + (hasRow3 ? (gap + row3H) : 0);

        // Compute tight logical width strictly clamped within [98, 122]px
        String teamShort = Text.translatable(s.team == 0
                ? "folio.ballsports.team.red_short" : "folio.ballsports.team.blue_short").getString();
        String badge = teamShort + (seat + 1);
        String mobName = pub.selecting
                ? Text.translatable((pub.draftLockedMask & (1 << seat)) != 0
                        ? "folio.ballsports.draft.locked" : "folio.ballsports.draft.picking").getString()
                : FolioClient.traitName(s.trait());
        String handStr = pub.selecting ? "" : ("\u25AE" + s.handCount);
        String distStr = (!pub.selecting && pv != null && seat != me && s.alive && pv.distances[seat] > 0)
                ? Text.translatable("folio.ballsports.dist_short", pv.distances[seat]).getString() : "";
        boolean hasAi = table.aiSeat(seat);
        String aiTag = hasAi ? (table.folios != null && table.folios.settings.llmEnabled() ? "L" : "AI") : "";

        int estW = 108;
        if (hasRow3 && (s.gear.size() + s.status.size() >= 3)) estW = 120;
        else if (s.maxHealth >= 5 || !distStr.isEmpty()) estW = 116;
        int logicalW = MathHelper.clamp(estW, PLAQUE_MIN_W, PLAQUE_MAX_W);

        float effectiveScale = scale * (hovered || picked ? 1.05F : 1.0F);
        float drawW = logicalW * effectiveScale;
        float drawH = logicalH * effectiveScale;
        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();

        float leftX;
        float topY;
        if (centeredAbove) {
            leftX = MathHelper.clamp(anchorX - drawW * 0.5F, 4.0F, Math.max(4.0F, sw - drawW - 4.0F));
            topY = MathHelper.clamp(anchorY - drawH, 36.0F, Math.max(36.0F, sh - drawH - 22.0F));
            // Keep right-edge overhead seat plaques from colliding with the upper-right event feed
            if (avoidFeed && leftX + drawW > feedLeft - 4.0F
                    && topY < feedBottom + 3.0F && topY + drawH > feedTop - 3.0F) {
                float shiftLeft = Math.max(4.0F, feedLeft - drawW - 6.0F);
                float pushDown = Math.min(sh - drawH - 24.0F, feedBottom + 5.0F);
                if (leftX - shiftLeft <= pushDown - topY + 28.0F && shiftLeft >= 4.0F) {
                    leftX = shiftLeft;
                } else {
                    topY = pushDown;
                }
            }
        } else {
            leftX = anchorX;
            topY = Math.max(36.0F, anchorY - drawH);
        }

        // Border pulse color: active gold / legal target pulsing red or green / team border
        double pulse = 0.5D + 0.5D * Math.sin((System.nanoTime() * 1.0e-9D) * 6.5D);
        int borderRgb;
        if (picked || (hovered && targetable)) {
            borderRgb = offensiveAim ? 0xFF3529 : 0x38FF97;
        } else if (targetable) {
            borderRgb = offensiveAim
                    ? blendRgb(0xC63434, 0xFF725A, pulse)
                    : blendRgb(0x2EA878, 0x76FFBC, pulse);
        } else if (isActor) {
            borderRgb = blendRgb(0xC9983A, 0xFFF098, pulse);
        } else {
            borderRgb = s.alive ? teamColor : 0x4A5462;
        }

        c.getMatrices().push();
        c.getMatrices().translate(leftX, topY, 0.0F);
        c.getMatrices().scale(effectiveScale, effectiveScale, 1.0F);

        // Outer pulse halo for targeted/hovered plaques
        if (picked || targetable || hovered) {
            int haloA = picked || hovered ? 0x88 : (int) (0x38 + 0x40 * pulse);
            c.fill(-1, -1, logicalW + 1, logicalH + 1, (haloA << 24) | borderRgb);
        }
        // Semi-transparent dark backdrop + 1px crisp border
        c.fill(0, 0, logicalW, logicalH, 0xFF000000 | borderRgb);
        c.fill(1, 1, logicalW - 1, logicalH - 1, s.alive ? 0xD60C1520 : 0xCC161A20);
        // Subtle 2px team stripe along inner left edge
        c.fill(1, 1, 3, logicalH - 1, 0xFF000000 | (s.alive ? teamColor : 0x46505C));

        // --- Row 1: Team badge + Creature name + Hand count + Distance + AI tag ---
        int rx = padX + 2;
        int ry = padY;
        int badgeW = Math.round(mc.textRenderer.getWidth(badge) * PLAQUE_TEXT_SCALE) + 4;
        c.fill(rx, ry, rx + badgeW, ry + 8, (s.team == 0 ? 0xCC8E262A : 0xCC204E8A));
        drawTinyText(mc, c, badge, rx + 2, ry + 1, PLAQUE_TEXT_SCALE, 0xFFF8FCFF);
        rx += badgeW + 2;

        // Right-aligned compact info: [AI] [dist] [hand]
        int rightEdge = logicalW - padX;
        if (!aiTag.isEmpty()) {
            int aw = Math.round(mc.textRenderer.getWidth(aiTag) * 0.68F) + 2;
            rightEdge -= aw;
            drawTinyText(mc, c, aiTag, rightEdge + 1, ry + 1, 0.68F, 0xFF83EDCB);
            rightEdge -= 2;
        }
        if (!distStr.isEmpty()) {
            int dw = Math.round(mc.textRenderer.getWidth(distStr) * 0.70F) + 2;
            rightEdge -= dw;
            drawTinyText(mc, c, distStr, rightEdge + 1, ry + 1, 0.70F, 0xFFB8D4EC);
            rightEdge -= 2;
        }
        if (!handStr.isEmpty()) {
            int hw = Math.round(mc.textRenderer.getWidth(handStr) * PLAQUE_TEXT_SCALE) + 1;
            rightEdge -= hw;
            drawTinyText(mc, c, handStr, rightEdge, ry + 1, PLAQUE_TEXT_SCALE, 0xFFFFE599);
            rightEdge -= 2;
        }

        int nameAvail = Math.max(16, rightEdge - rx);
        int nameColor = isActor ? GOLD : s.alive ? WHITE : 0x8A94A0;
        drawTinyFit(mc, c, mobName, rx, ry + 1, nameAvail, PLAQUE_TEXT_SCALE, nameColor);

        // --- Row 2: Minecraft Vanilla Hearts + Creature Markers / XP ---
        int r2y = padY + row1H + gap;
        int hx = padX + 2;
        if (pub.selecting) {
            String seatWho = FolioClient.seatName(table, mc, seat);
            drawTinyFit(mc, c, seatWho, hx, r2y + 1, logicalW - hx - padX, PLAQUE_TEXT_SCALE, 0xFFB6CCE0);
        } else {
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            int maxHearts = Math.max(1, Math.min(6, s.maxHealth));
            int heartStep = maxHearts >= 5 ? 7 : 8;
            for (int h = 0; h < maxHearts; h++) {
                c.getMatrices().push();
                c.getMatrices().translate(hx + h * heartStep, r2y, 0.0F);
                c.getMatrices().scale(PLAQUE_HEART_SCALE, PLAQUE_HEART_SCALE, 1.0F);
                c.drawTexture(GUI_ICONS, 0, 0, 16, 0, 9, 9, 256, 256);
                if (s.alive && h < s.hp) {
                    c.drawTexture(GUI_ICONS, 0, 0, 52, 0, 9, 9, 256, 256);
                }
                c.getMatrices().pop();
            }
            int mxStart = hx + maxHearts * heartStep + 3;
            int mxAvail = logicalW - padX - mxStart;
            if (!s.alive) {
                String dead = Text.translatable("folio.ballsports.dead").getString();
                drawTinyFit(mc, c, dead, mxStart, r2y + 1, mxAvail, PLAQUE_TEXT_SCALE, 0xFF8C96A4);
            } else if (mxAvail > 8) {
                String markerStr = buildCompactMarkers(pub, s);
                if (!markerStr.isEmpty()) {
                    drawTinyFit(mc, c, markerStr, mxStart, r2y + 1, mxAvail, 0.72F, 0xFFFFDC7E);
                }
            }
        }

        // --- Row 3 (dynamic): Ultra-compact colored micro-capsules for Gear & Delayed Status ---
        if (hasRow3) {
            int r3y = padY + row1H + gap + row2H + gap;
            int px = padX + 2;
            int maxRight = logicalW - padX;
            for (int g = 0; g < s.gear.size(); g++) {
                String label = FolioClient.cardShortName(s.gear.get(g).kindIndex);
                int oreCol = FolioClient.oreColor(s.gear.get(g).ore());
                px = drawMicroCapsule(mc, c, label, px, r3y, maxRight, 0xCC183B3E, oreCol, 0xFFE8FFF8);
                if (px >= maxRight - 6) break;
            }
            for (int st = 0; st < s.status.size() && px < maxRight - 6; st++) {
                String label = FolioClient.cardShortName(s.status.get(st).kindIndex);
                FolioId kid = s.status.get(st).kindId();
                int edge = (kid != null && kid.equals(Card.STORM)) ? 0xFFE066 : 0xBA72FF;
                px = drawMicroCapsule(mc, c, label, px, r3y, maxRight, 0xCC351C4A, edge, 0xFFFFDCFF);
            }
        }

        c.getMatrices().pop();
        return new PlaqueHit(seat, leftX, topY, drawW, drawH, selfCapsule);
    }

    private static String buildCompactMarkers(FolioSyncSnapshot.PublicView pub, FolioSyncSnapshot.PublicSeat s) {
        StringBuilder sb = new StringBuilder();
        if (s.charge > 0) sb.append(Text.translatable("folio.ballsports.mark.charge", s.charge).getString()).append(' ');
        if (s.vibration > 0) sb.append(Text.translatable("folio.ballsports.mark.vibration", s.vibration).getString()).append(' ');
        if (s.rage > 0) sb.append(Text.translatable("folio.ballsports.mark.rage", s.rage).getString()).append(' ');
        if (s.coins > 0) sb.append(Text.translatable("folio.ballsports.mark.coins", s.coins).getString()).append(' ');
        if (pub.xpEnchantEnabled && s.xp > 0) {
            sb.append(Text.translatable("folio.ballsports.mark.xp", s.xp).getString()).append(' ');
        }
        if (s.enchantShield > 0) {
            sb.append(Text.translatable("folio.ballsports.mark.protect").getString()).append(' ');
        }
        if (s.spent) sb.append(Text.translatable("folio.ballsports.mark.spent").getString());
        return sb.toString().trim();
    }

    private static int drawMicroCapsule(MinecraftClient mc, DrawContext c, String text,
                                        int x, int y, int maxRight, int bgArgb, int edgeRgb, int textArgb) {
        float sc = 0.68F;
        int tw = Math.round(mc.textRenderer.getWidth(text) * sc);
        int w = tw + 4;
        if (x + w > maxRight) {
            int avail = maxRight - x - 4;
            if (avail < 8) return maxRight;
            text = mc.textRenderer.trimToWidth(text, Math.round(avail / sc));
            w = Math.round(mc.textRenderer.getWidth(text) * sc) + 4;
        }
        c.fill(x, y, x + w, y + 8, 0xFF000000 | edgeRgb);
        c.fill(x + 1, y + 1, x + w - 1, y + 7, bgArgb);
        drawTinyText(mc, c, text, x + 2, y + 1, sc, textArgb);
        return x + w + 2;
    }

    private static void drawTinyText(MinecraftClient mc, DrawContext c, String s, int x, int y, float scale, int argb) {
        if (s == null || s.isEmpty()) return;
        c.getMatrices().push();
        c.getMatrices().translate(x, y, 0.0F);
        c.getMatrices().scale(scale, scale, 1.0F);
        c.drawTextWithShadow(mc.textRenderer, s, 0, 0, argb);
        c.getMatrices().pop();
    }

    private static void drawTinyFit(MinecraftClient mc, DrawContext c, String s, int x, int y,
                                    int maxW, float maxScale, int rgb) {
        if (s == null || s.isEmpty() || maxW <= 0) return;
        int rawW = Math.max(1, mc.textRenderer.getWidth(s));
        float sc = Math.min(maxScale, maxW / (float) rawW);
        if (sc < 0.58F) {
            sc = 0.58F;
            s = mc.textRenderer.trimToWidth(s, Math.round(maxW / sc));
        }
        drawTinyText(mc, c, s, x, y, sc, 0xFF000000 | (rgb & 0xFFFFFF));
    }

    /** Shared Phase 3B layered card face rendering (256x384 layered PNG + crisp bilingual card title). */
    static void drawFolioCard(MinecraftClient mc, DrawContext c, int x, int y, int w, int h,
                              FolioSyncSnapshot.CardEntry card, boolean legal, boolean selected, boolean hover) {
        int oreCol = FolioClient.oreColor(card.ore());
        if (selected) {
            c.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFFFFD866);
        } else if (legal && hover) {
            c.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFF6CF2B8);
        } else if (legal) {
            double breathe = 0.5D + 0.5D * Math.sin(System.nanoTime() * 4.5e-9D);
            int rim = blendRgb(oreCol, 0xFFF2B6, breathe * 0.45D);
            c.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000 | rim);
        } else {
            c.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xCC2C3642);
        }
        Identifier tex = FolioCardTextures.face(card.kindIndex, card.oreIndex);
        c.drawTexture(tex, x, y, w, h, 0, 0, FolioCardTextures.TEX_W, FolioCardTextures.TEX_H,
                FolioCardTextures.TEX_W, FolioCardTextures.TEX_H);
        if (!legal && !selected) {
            c.fill(x, y, x + w, y + h, 0x620A0F16);
        }

        // Card title centered cleanly inside the layered frame's lower scroll banner (y: 78%..94%)
        int nameBandY = y + Math.round(h * 0.765F);
        int nameBandH = Math.max(12, Math.round(h * 0.16F));
        String name = FolioClient.cardName(card.kindIndex);
        int rawW = Math.max(1, mc.textRenderer.getWidth(name));
        float scale = Math.min(0.92F, (w - 10.0F) / rawW);
        int lineY = nameBandY + Math.max(1, (nameBandH - Math.round(mc.textRenderer.fontHeight * scale)) / 2);
        c.getMatrices().push();
        c.getMatrices().translate(x + w / 2.0F, lineY, 0.0F);
        c.getMatrices().scale(scale, scale, 1.0F);
        c.drawCenteredTextWithShadow(mc.textRenderer, name, 0, 0,
                legal || selected ? 0xFFF8FCFF : 0xFF9AA7B4);
        c.getMatrices().pop();

    }

    /**
     * Top-layer bottom-right card detail popup rendered strictly AFTER first-person arms and buttons
     * at {@code z = 450} so the right picking arm NEVER occludes hovered card details.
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

        int boxW = Math.min(208, Math.max(158, sw * 31 / 100));
        int innerW = boxW - 14;
        List<OrderedText> descLines = mc.textRenderer.wrapLines(Text.literal(desc), innerW);
        int shownDesc = Math.min(5, descLines.size());
        List<OrderedText> craftLines = craftHint.isEmpty()
                ? Collections.<OrderedText>emptyList()
                : mc.textRenderer.wrapLines(Text.literal(craftHint), innerW);
        int shownCraft = Math.min(2, craftLines.size());

        int headerH = 44;
        int descH = shownDesc * 10;
        int craftH = shownCraft > 0 ? (shownCraft * 9 + 5) : 0;
        int boxH = headerH + descH + craftH + 10;
        int x = Math.max(8, sw - boxW - 8);
        int y = Math.max(8, sh - boxH - 8);

        c.draw();
        c.getMatrices().push();
        c.getMatrices().translate(0.0F, 0.0F, 450.0F);

        c.fill(x - 1, y - 1, x + boxW + 1, y + boxH + 1, 0xF5DAA952);
        c.fill(x, y, x + boxW, y + boxH, 0xF40C1622);
        c.fill(x, y, x + boxW, y + 3, 0xFF000000 | oreCol);

        // Left miniature 256x384 layered card thumbnail
        int thumbX = x + 7;
        int thumbY = y + 7;
        c.drawTexture(FolioCardTextures.face(card.kindIndex, card.oreIndex),
                thumbX, thumbY, 24, 36, 0, 0, FolioCardTextures.TEX_W, FolioCardTextures.TEX_H,
                FolioCardTextures.TEX_W, FolioCardTextures.TEX_H);
        c.fill(thumbX - 1, thumbY - 1, thumbX + 25, thumbY, 0xFFDAA952);
        c.fill(thumbX - 1, thumbY + 36, thumbX + 25, thumbY + 37, 0xFFDAA952);

        int tx = thumbX + 30;
        int tw = boxW - 44;
        drawScaledLine(mc, c, name, tx, y + 8, tw, 0xFFE8A6);
        // Crisp 64x64 ore badge icon + category/ore meta
        c.drawTexture(FolioCardTextures.oreBadge(card.ore()), tx, y + 20, 9, 9, 0, 0, 64, 64, 64, 64);
        drawScaledLine(mc, c, cat + " · " + oreName, tx + 11, y + 21, tw - 11, oreCol);
        String catBar = Text.translatable("folio.ballsports.detail.hover_tag").getString();
        drawScaledLine(mc, c, catBar, tx, y + 33, tw, 0x8BA8B8);

        int divY = y + headerH + 3;
        c.fill(x + 7, divY, x + boxW - 7, divY + 1, 0x66DAA952);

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

    /**
     * Top-layer bottom-right workbench craft recipe detail popup ({@code z = 450}) displayed when
     * hovering any of the four quick-reference ore recipe pills inside the crafting popup.
     */
    static void drawCraftRecipeOverlay(MinecraftClient mc, DrawContext c, int sw, int sh, Card.Ore ore) {
        if (mc == null || ore == null) return;
        int oreCol = FolioClient.oreColor(ore);
        String title = FolioClient.craftRecipeName(ore);
        String oreLabel = "2× " + FolioClient.oreName(ore);
        String desc = FolioClient.oreCraftHint(ore);
        String scope = Text.translatable("folio.ballsports.craft.target_scope_all").getString();

        int boxW = Math.min(208, Math.max(158, sw * 31 / 100));
        int innerW = boxW - 14;
        List<OrderedText> descLines = mc.textRenderer.wrapLines(Text.literal(desc), innerW);
        int shownDesc = Math.min(4, descLines.size());
        List<OrderedText> scopeLines = mc.textRenderer.wrapLines(Text.literal(scope), innerW);
        int shownScope = Math.min(2, scopeLines.size());

        int headerH = 34;
        int boxH = headerH + shownDesc * 10 + shownScope * 9 + 14;
        int x = Math.max(8, sw - boxW - 8);
        int y = Math.max(8, sh - boxH - 8);

        c.draw();
        c.getMatrices().push();
        c.getMatrices().translate(0.0F, 0.0F, 450.0F);

        c.fill(x - 1, y - 1, x + boxW + 1, y + boxH + 1, 0xF5000000 | oreCol);
        c.fill(x, y, x + boxW, y + boxH, 0xF40C1622);
        c.fill(x, y, x + boxW, y + 3, 0xFF000000 | oreCol);

        c.drawTexture(FolioCardTextures.oreBadge(ore), x + 8, y + 9, 20, 20, 0, 0, 16, 16, 16, 16);
        int tx = x + 34;
        int tw = boxW - 42;
        drawScaledLine(mc, c, title, tx, y + 9, tw, 0xFFE8A6);
        drawScaledLine(mc, c, oreLabel, tx, y + 21, tw, oreCol);

        int divY = y + headerH;
        c.fill(x + 7, divY, x + boxW - 7, divY + 1, 0x66DAA952);

        int ly = divY + 5;
        for (int i = 0; i < shownDesc; i++) {
            c.drawTextWithShadow(mc.textRenderer, descLines.get(i), x + 7, ly, 0xFFEAF4FF);
            ly += 10;
        }
        ly += 2;
        for (int i = 0; i < shownScope; i++) {
            c.getMatrices().push();
            c.getMatrices().translate(x + 7, ly, 0.0F);
            c.getMatrices().scale(0.86F, 0.86F, 1.0F);
            c.drawTextWithShadow(mc.textRenderer, scopeLines.get(i), 0, 0, 0xFF83EDCB);
            c.getMatrices().pop();
            ly += 9;
        }
        c.getMatrices().pop();
    }

    /**
     * Top-layer bottom-right creature &amp; seat detail popup ({@code z = 450}) displayed when
     * hovering any seat's overhead floating plaque, self capsule, or 3D tabletop hero card.
     */
    static void drawCreatureDetailOverlay(MinecraftClient mc, DrawContext c, int sw, int sh,
                                          CardTableBlockEntity table, FolioSyncSnapshot.PublicView pub, int seat) {
        if (mc == null || pub == null || seat < 0 || seat >= 4) return;
        FolioSyncSnapshot.PublicSeat s = pub.seats[seat];
        MatchConfig.Trait trait = s.trait();
        int teamCol = s.team == 0 ? RED_TEAM : BLUE_TEAM;
        String teamTag = Text.translatable(s.team == 0
                ? "folio.ballsports.team.red_short" : "folio.ballsports.team.blue_short").getString();
        String title = "[" + teamTag + (seat + 1) + "] " + FolioClient.traitName(trait);
        String who = FolioClient.seatName(table, mc, seat);
        String role = FolioClient.traitRole(trait);
        String desc = pub.selecting
                ? Text.translatable("folio.ballsports.draft.phase_title").getString()
                : FolioClient.traitDesc(trait);

        int boxW = Math.min(212, Math.max(162, sw * 32 / 100));
        int innerW = boxW - 14;
        List<OrderedText> descLines = mc.textRenderer.wrapLines(Text.literal(desc), innerW);
        int shownDesc = Math.min(5, descLines.size());

        StringBuilder zoneLine = new StringBuilder();
        for (int g = 0; g < s.gear.size(); g++) {
            zoneLine.append("[").append(FolioClient.cardName(s.gear.get(g).kindIndex)).append("] ");
        }
        for (int st = 0; st < s.status.size(); st++) {
            zoneLine.append("!").append(FolioClient.cardName(s.status.get(st).kindIndex)).append(" ");
        }
        String zones = zoneLine.toString().trim();
        int extraH = zones.isEmpty() ? 0 : 12;

        int headerH = 46;
        int boxH = headerH + shownDesc * 10 + extraH + 12;
        int x = Math.max(8, sw - boxW - 8);
        int y = Math.max(8, sh - boxH - 8);

        c.draw();
        c.getMatrices().push();
        c.getMatrices().translate(0.0F, 0.0F, 450.0F);

        c.fill(x - 1, y - 1, x + boxW + 1, y + boxH + 1, 0xF5DAA952);
        c.fill(x, y, x + boxW, y + boxH, 0xF40C1622);
        c.fill(x, y, x + boxW, y + 3, 0xFF000000 | teamCol);

        // Left miniature 3B creature portrait thumbnail
        int thumbX = x + 7;
        int thumbY = y + 7;
        Identifier portrait = (!pub.selecting && trait != MatchConfig.Trait.NONE)
                ? FolioCardTextures.creature(trait, s.team) : FolioCardTextures.back();
        c.drawTexture(portrait, thumbX, thumbY, 26, 39, 0, 0,
                FolioCardTextures.TEX_W, FolioCardTextures.TEX_H,
                FolioCardTextures.TEX_W, FolioCardTextures.TEX_H);

        int tx = thumbX + 32;
        int tw = boxW - 46;
        drawScaledLine(mc, c, title, tx, y + 8, tw, 0xFFE8A6);
        drawScaledLine(mc, c, who + (role.isEmpty() ? "" : (" · " + role)), tx, y + 20, tw, 0x83EDCB);

        // Vanilla hearts inside detail card
        if (!pub.selecting) {
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            int maxH = Math.max(1, Math.min(6, s.maxHealth));
            for (int h = 0; h < maxH; h++) {
                c.drawTexture(GUI_ICONS, tx + h * 9, y + 32, 16, 0, 9, 9, 256, 256);
                if (s.alive && h < s.hp) {
                    c.drawTexture(GUI_ICONS, tx + h * 9, y + 32, 52, 0, 9, 9, 256, 256);
                }
            }
            String marks = buildCompactMarkers(pub, s);
            if (!marks.isEmpty()) {
                drawScaledLine(mc, c, marks, tx + maxH * 9 + 4, y + 33, Math.max(16, tw - maxH * 9 - 4), 0xFFD97D);
            }
        }

        int divY = y + headerH + 3;
        c.fill(x + 7, divY, x + boxW - 7, divY + 1, 0x66DAA952);

        int ly = divY + 4;
        for (int i = 0; i < shownDesc; i++) {
            c.drawTextWithShadow(mc.textRenderer, descLines.get(i), x + 7, ly, 0xFFEAF4FF);
            ly += 10;
        }
        if (!zones.isEmpty()) {
            ly += 2;
            drawScaledLine(mc, c, zones, x + 7, ly, innerW, s.status.isEmpty() ? MINT : 0xFF9C72);
        }
        c.getMatrices().pop();
    }

    /** Resting enlarged first-person handheld fan while observing the table with free look. */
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
            boolean slim = "slim".equals(mc.player.getModel());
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
            float angle = (2.0F * i - n + 1) / Math.max(1, n - 1) * 0.080F;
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

    private static int drawCompactKeyHint(MinecraftClient mc, DrawContext c, int sw, int sh,
                                          boolean interactivePopup, boolean canReopen) {
        List<String> lines = new ArrayList<String>(3);
        lines.add(TableKeyHintBar.menuHintSegment() + " · " + TableKeyHintBar.viewHintSegment());
        if (canReopen) lines.add(Text.translatable("folio.ballsports.reopen_short").getString());
        boolean hl = TableTopDownCamera.isBoardOverhead(mc) || TableTopDownCamera.isTopDownEnabled()
                || TableTopDownCamera.isZoomed() || canReopen;
        return TableKeyHintBar.renderLines(c, mc.textRenderer, sw, sh, lines, hl);
    }

    private static void panel(DrawContext c, BoardHud.Rect r, int edge) {
        c.fill(r.x, r.y, r.x + r.w, r.y + r.h, 0xD0000000 | edge);
        c.fill(r.x + 1, r.y + 1, r.x + r.w - 1, r.y + r.h - 1, 0xE6111B2B);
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
            String sub = pv != null ? FolioClient.windowPrompt(pub, pv, table, mc)
                    : Text.translatable("folio.ballsports.draft.spectate_wait").getString();
            drawScaledLine(mc, c, sub, x, y + 16, r.w - 42, WHITE);
        } else {
            String dim = FolioClient.dimensionName(pub.dimension());
            String weatherSeg = pub.weatherEnabled
                    ? (" · " + FolioClient.weatherIcon(pub.weather()) + " " + FolioClient.weatherName(pub.weather()))
                    : "";
            String headerLeft = dim + weatherSeg + " · " + Text.translatable("folio.ballsports.round", pub.round).getString();
            int leftColor = pub.weatherEnabled && pub.weather() != FolioContent.Weather.CLEAR
                    ? FolioClient.weatherColor(pub.weather()) : GOLD;
            drawScaledLine(mc, c, headerLeft, x, y, 224, leftColor);

            String piles = Text.translatable("folio.ballsports.piles", pub.drawPileSize, pub.discardPileSize).getString();
            int pw = mc.textRenderer.getWidth(piles);
            drawScaledLine(mc, c, piles, r.x + r.w - Math.min(82, pw) - 6, y, 82, 0xB8D4E8);

            String status;
            if (!pub.active && pub.result() != GameMode.Result.PLAYING) {
                status = Text.translatable("folio.ballsports.result." + pub.result().name().toLowerCase(java.util.Locale.ROOT)).getString();
            } else if (pv != null && pv.hasWindow()) {
                status = FolioClient.windowPrompt(pub, pv, table, mc);
            } else {
                String live = FolioClient.liveResolutionText(pub, table, mc);
                if (!live.isEmpty()) {
                    status = live;
                } else if (pub.actorSeat >= 0 && pub.actorSeat < 4) {
                    status = Text.translatable("folio.ballsports.waiting_actor",
                            pub.actorSeat + 1, FolioClient.seatName(table, mc, pub.actorSeat)).getString();
                } else {
                    status = "";
                }
            }
            drawScaledLine(mc, c, status, x, y + 16, r.w - 38, WHITE);
        }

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

    private static void drawLiveActionTicker(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                             BoardHud.Rect topRect, FolioSyncSnapshot.PublicView pub) {
        if (mc.world == null || !pub.active || pub.lastActionTick < 0L) return;
        long age = table.pause.time(mc.world.getTime()) - pub.lastActionTick;
        if (age < 0L || age > 72L) return;
        FolioSyncSnapshot.PublicEvent latest = io.github.hiroaaaa.ballsports.card.FolioTextFormatter.latestActionBannerEvent(pub);
        if (latest == null) return;
        String text = FolioClient.formatEvent(latest, table, mc);
        if (text.isEmpty()) return;

        int maxW = Math.min(topRect.w, 300);
        int textW = Math.min(maxW - 14, mc.textRenderer.getWidth(text));
        int pillW = Math.max(120, textW + 16);
        int px = topRect.x + (topRect.w - pillW) / 2;
        int py = topRect.y + topRect.h + 3;
        int accent = latest.eventType == FolioSyncSnapshot.EVT_COUNTER ? 0xFF74D4FF
                : latest.eventType == FolioSyncSnapshot.EVT_CRAFT ? 0xFF53E3A7
                : latest.eventType == FolioSyncSnapshot.EVT_RESCUED || latest.eventType == FolioSyncSnapshot.EVT_TOTEM ? 0xFF4BE39E
                : 0xFFFFD262;
        c.fill(px - 1, py - 1, px + pillW + 1, py + 14, 0xCC000000 | (accent & 0xFFFFFF));
        c.fill(px, py, px + pillW, py + 13, 0xDF0B1422);
        c.fill(px, py, px + 2, py + 13, accent);
        drawScaledLine(mc, c, text, px + 6, py + 2, pillW - 10, WHITE);
    }

    private static void drawEventFeed(MinecraftClient mc, DrawContext c, CardTableBlockEntity table,
                                      int fx, int fy, int fw, FolioSyncSnapshot.PublicView pub) {
        List<FolioSyncSnapshot.PublicEvent> events = pub.recentEvents;
        if (events.isEmpty()) return;
        int lineH = 14;
        int shown = Math.min(5, events.size());
        int totalH = shown * lineH + 2;
        c.fill(fx - 1, fy - 1, fx + fw + 1, fy + totalH + 1, 0xAA3A5068);
        c.fill(fx, fy, fx + fw, fy + totalH, 0xDD09111E);
        int startY = fy + 2;
        for (int i = events.size() - shown; i < events.size(); i++) {
            FolioSyncSnapshot.PublicEvent ev = events.get(i);
            String line = FolioClient.formatEvent(ev, table, mc);
            if (line.isEmpty()) continue;
            c.fill(fx + 1, startY, fx + fw - 1, startY + lineH - 2, 0xCC0F1A2C);
            int accent = ev.eventType == FolioSyncSnapshot.EVT_DAMAGE || ev.eventType == FolioSyncSnapshot.EVT_DEATH
                    ? 0xFFE65A5A : ev.eventType == FolioSyncSnapshot.EVT_HEAL || ev.eventType == FolioSyncSnapshot.EVT_RESCUED
                    || ev.eventType == FolioSyncSnapshot.EVT_TOTEM
                    ? 0xFF4BE39E : ev.eventType == FolioSyncSnapshot.EVT_WEATHER
                    ? 0xFF70E6FF : ev.eventType == FolioSyncSnapshot.EVT_CRAFT
                    ? 0xFF53E3A7 : 0xFFDAA952;
            c.fill(fx + 1, startY, fx + 3, startY + lineH - 2, accent);
            drawScaledLine(mc, c, line, fx + 6, startY + 2, fw - 9, WHITE);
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

    static int blendRgb(int a, int b, double t) {
        double k = Math.max(0.0D, Math.min(1.0D, t));
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) Math.round(ar + (br - ar) * k);
        int g = (int) Math.round(ag + (bg - ag) * k);
        int bl = (int) Math.round(ab + (bb - ab) * k);
        return (r << 16) | (g << 8) | bl;
    }
}
