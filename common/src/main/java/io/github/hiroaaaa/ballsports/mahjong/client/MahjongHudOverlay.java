package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * 入座后轻量化 HUD 浮层（深墨绿/黑曜底 + 1px 淡金边线统一风格）：
 * - 顶部单行半透明状态条 + 右侧常驻当前听牌/立直等待牌迷你图标条；
 * - 准心下方精致微提示卡片：展示牌名、操作提示，以及打出该牌后的完整听牌牌对与精确余张。
 */
public final class MahjongHudOverlay {

    private static final int BG_DARK = 0xCC0D1712;
    private static final int BORDER_GOLD = 0xBBDFB958;

    private MahjongHudOverlay() {
    }

    public static void render(DrawContext ctx, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || mc.options.hudHidden || mc.currentScreen != null) {
            return;
        }
        if (!(mc.player.getVehicle() instanceof MahjongSeatEntity)) {
            return;
        }
        MahjongCrosshairController.refreshHover(mc, tickDelta);
        MahjongSeatEntity seatEnt = (MahjongSeatEntity) mc.player.getVehicle();
        BlockPos tablePos = seatEnt.getTablePos();
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        if (view != null && io.github.hiroaaaa.ballsports.core.client.TablePauseLabel.hud(ctx, view.waiting)) return;
        if (view == null || view.getPhase() == GamePhase.SKILL_SELECT) {
            return;
        }

        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        TextRenderer tr = mc.textRenderer;

        renderTopStatusBar(ctx, tr, view, sw);
        int s = view.getViewerSeat();
        if (s >= 0 && view.skill(s) != null && view.getPhase() != GamePhase.INIT) {
            MahjongSkill skill = view.skill(s);
            String label = net.minecraft.text.Text.translatable(skill.key()).getString();
            int env = view.environment();
            String info = env % 3 == 0 ? "☀" : env % 3 == 1 ? "☂" : "⚡";
            info += env % 6 >= 3 ? " ☾" + (env / 6) : " ☼";
            switch (skill) {
                case CLEAR_MIRROR:
                    info += "  " + net.minecraft.text.Text.translatable("skill.ballsports.mahjong.shanten", view.shanten()).getString();
                    if (view.recommendation() >= 0) info += " → " + MahjongTile.fromId(view.recommendation()).getDisplayName();
                    break;
                case SPIRIT_TALLY:
                case ECHO_STEP: info += "  ×" + view.stacks(); break;
                case ANVIL_REFORGE:
                case RANK_ASCEND:
                case RIVER_EXCHANGE:
                case ORBIT_SHIFT:
                case SEAL_RECLAIM:
                    info += "  " + (view.pending() ? "◎ " : view.skillAvailable() ? "✦ " : "") + view.charges();
                    break;
                case SPIRIT_SAFEGUARD:
                    info += "  " + (view.safeguardActive() ? "◎ " : view.skillAvailable() ? "✦ " : "") + view.charges()
                        + " · " + net.minecraft.text.Text.translatable("skill.ballsports.mahjong.safeguard_warn", view.safeguardWarningsLeft()).getString();
                    break;
                case CELESTIAL_GLIMPSE:
                    info += "  " + (view.glimpseTurnsLeft() > 0 ? "◉" + view.glimpseTurnsLeft() + " " : view.skillAvailable() ? "✦ " : "") + view.charges();
                    break;
                default:
                    if (view.cooldown() > 0) info += " " + net.minecraft.text.Text.translatable("skill.ballsports.mahjong.cooldown", view.cooldown()).getString();
                    else if (skill == MahjongSkill.EMBER_COMEBACK ? view.boost()
                        : skill != MahjongSkill.LUNAR_NOCTURNE || view.getRemainingWallTiles() <= MahjongSkillState.LUNAR_WALL) info += " ✦";
            }
            int panelWidth = Math.max(tr.getWidth(label), tr.getWidth(info)) + 12;
            renderPanelBox(ctx, 8, 60, panelWidth, 28, BG_DARK, BORDER_GOLD);
            SpiritFeedback.render(ctx, tr, view, panelWidth + 16, sw, 63);
            ctx.drawTextWithShadow(tr, label, 14, 65, 0xFFFFE588);
            ctx.drawTextWithShadow(tr, info, 14, 76, 0xFF9AD8B4);
            if (skill == MahjongSkill.SPIRIT_SAFEGUARD && view.dangerMask() != 0L) {
                renderDangerStrip(ctx, tr, view);
            }
            if (skill == MahjongSkill.CELESTIAL_GLIMPSE && view.glimpseTarget() >= 0) {
                renderGlimpsePanel(ctx, tr, view);
            }
        }
        renderCurrentTenpaiPill(ctx, tr, view, sw);
        renderNoticeToast(ctx, tr, view, sw);
        renderCrosshairPrompt(ctx, tr, view, sw, sh);
        int hintTopY = renderViewToggleHint(ctx, tr, sw, sh);
        renderAutoDiscardBadge(ctx, tr, view, sw, hintTopY);
    }

    private static void renderDangerStrip(DrawContext ctx, TextRenderer tr, MahjongClientView view) {
        String badge = net.minecraft.text.Text.translatable("skill.ballsports.mahjong.danger_badge").getString();
        java.util.List<Integer> tiles = new java.util.ArrayList<Integer>();
        for (int t = 0; t < 34; t++) if (view.isDangerTile(t)) tiles.add(t);
        if (tiles.isEmpty()) return;
        int w = Math.max(40, 14 + tr.getWidth(badge) + tiles.size() * 17);
        int x = 8, y = 92;
        renderPanelBox(ctx, x, y, w, 24, 0xCC2A1214, 0xFFE06A60);
        ctx.drawTextWithShadow(tr, badge, x + 5, y + 8, 0xFFFF8880);
        int tx = x + 9 + tr.getWidth(badge);
        for (int t : tiles) {
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(t), tx, y + 3, 13, 18);
            ctx.drawTextWithShadow(tr, badge, tx + 3, y - 2, 0xFFFF6860);
            tx += 17;
        }
    }

    private static void renderGlimpsePanel(DrawContext ctx, TextRenderer tr, MahjongClientView view) {
        List<Integer> hand = view.glimpseHandTiles();
        List<Integer> wall = view.glimpseWallTiles();
        String head = net.minecraft.text.Text.translatable("skill.ballsports.mahjong.glimpse_panel",
            view.glimpseTarget() + 1, view.glimpseTurnsLeft()).getString();
        String wallLbl = net.minecraft.text.Text.translatable("skill.ballsports.mahjong.glimpse_wall").getString();
        int rowW = hand.size() * 17 + (wall.isEmpty() ? 0 : tr.getWidth(wallLbl) + 8 + wall.size() * 17);
        int w = Math.max(tr.getWidth(head), rowW) + 12;
        int x = 8, y = 92;
        renderPanelBox(ctx, x, y, w, 34, 0xCC121B28, 0xFF9C86E8);
        ctx.drawTextWithShadow(tr, head, x + 6, y + 4, 0xFFCDBAFF);
        int tx = x + 6;
        for (int t : hand) {
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(t), tx, y + 14, 13, 18);
            tx += 17;
        }
        if (!wall.isEmpty()) {
            tx += 4;
            ctx.drawTextWithShadow(tr, wallLbl, tx, y + 18, 0xFF9AD8F4);
            tx += tr.getWidth(wallLbl) + 4;
            for (int t : wall) {
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(t), tx, y + 14, 13, 18);
                tx += 17;
            }
        }
    }

    private static void renderAutoDiscardBadge(DrawContext ctx, TextRenderer tr, MahjongClientView view, int sw, int hintTopY) {
        if (!MahjongCrosshairController.isAutoDiscardControlAvailable(view)) {
            return;
        }
        String keyLabel = MahjongCrosshairController.keyMahjongAutoDiscard != null
            ? MahjongCrosshairController.keyMahjongAutoDiscard.getBoundKeyLocalizedText().getString()
            : "K";
        boolean active = view.isViewerAutoDiscard();
        net.minecraft.text.Text badge = active
            ? net.minecraft.text.Text.translatable("hud.ballsports.mahjong.auto_discard_active_badge", keyLabel)
            : net.minecraft.text.Text.translatable("hud.ballsports.mahjong.auto_discard_badge", keyLabel);
        int bw = tr.getWidth(badge) + 12;
        int bx = sw - bw - 6;
        int by = Math.max(8, hintTopY - 17);
        int bg = active ? 0xDD3A2610 : BG_DARK;
        int border = active ? 0xFFFFE67A : BORDER_GOLD;
        int textColor = active ? 0xFFFFE588 : 0xFF8BEEC4;
        renderPanelBox(ctx, bx, by, bw, 15, bg, border);
        ctx.drawTextWithShadow(tr, badge, bx + 6, by + 3, textColor);
    }

    private static int renderViewToggleHint(DrawContext ctx, TextRenderer tr, int sw, int sh) {
        String hint = io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.menuHintSegment()
            + " · " + io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.viewHintSegment()
            + " · " + io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.zoomHintSegment();
        return io.github.hiroaaaa.ballsports.core.client.TableKeyHintBar.render(
            ctx, tr, sw, sh, hint,
            TableTopDownCamera.isTopDownEnabled() || TableTopDownCamera.isZoomed());
    }

    private static void renderNoticeToast(DrawContext ctx, TextRenderer tr, MahjongClientView view, int sw) {
        String msg = MahjongCrosshairController.getActiveNoticeToast();
        if (msg == null || msg.isEmpty()) {
            return;
        }
        int barW = Math.min(sw - 16, 480);
        int x0 = (sw - barW) / 2;
        int y0 = 31;
        int boxW = Math.min(barW - 20, tr.getWidth(msg) + 14);
        renderPanelBox(ctx, x0, y0, boxW, 20, BG_DARK, MahjongCrosshairController.getActiveNoticeToastColor());
        ctx.drawTextWithShadow(tr, msg, x0 + 7, y0 + 6, MahjongCrosshairController.getActiveNoticeToastColor());
    }

    private static void renderPanelBox(DrawContext ctx, int x, int y, int w, int h, int bg, int border) {
        ctx.fill(x, y, x + w, y + h, bg);
        ctx.fill(x, y, x + w, y + 1, border);
        ctx.fill(x, y + h - 1, x + w, y + h, border);
        ctx.fill(x, y, x + 1, y + h, border);
        ctx.fill(x + w - 1, y, x + w, y + h, border);
    }

    private static void renderTopStatusBar(DrawContext ctx, TextRenderer tr, MahjongClientView view, int sw) {
        int barW = Math.min(sw - 16, 480);
        int x0 = (sw - barW) / 2;
        int y0 = 6;
        renderPanelBox(ctx, x0, y0, barW, 22, BG_DARK, BORDER_GOLD);

        String ruleLabel = ruleShortName(view.getRuleId());
        if (view.getScoreMultiplierPercent() != 100) {
            ruleLabel = ruleLabel + " ×"
                + io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings
                    .formatScoreMultiplier(view.getScoreMultiplierPercent()).replace("x", "");
        }
        String windText = windShort(view.getPrevalentWind()) + " · 余" + view.getRemainingWallTiles();
        if (view.getDealerRuleOrdinal() == 0) {
            windText = windText + " · 骰庄";
        }
        if (!view.isAllowTenpaiChange() && !MahjongMode.isRiichi(view.getRuleId())) {
            windText = windText + " · 锁听";
        }
        if (view.isMuteMaidVoice()) {
            windText = windText + " · 静音";
        }
        if (view.getPot() > 0) {
            windText = windText + " · 供托" + view.getPot();
        }
        if (view.isWageringMatchActive()) {
            int potTotal = 0;
            List<WageringItemEntry> wp = view.getWageringPotSummary();
            for (int i = 0; i < wp.size(); i++) {
                potTotal += wp.get(i).getCount();
            }
            windText = windText + " · 局" + view.getWageringHandNumber() + "/" + view.getWageringTargetHands()
                + " 池" + potTotal;
        } else if (view.isWageringEnabled()) {
            windText = windText + " · 下注";
        }
        if (view.isViewerFolded()) {
            windText = windText + " · 已弃注观战";
        }
        int curX = x0 + 8;
        ctx.drawTextWithShadow(tr, ruleLabel + " " + windText, curX, y0 + 7, 0xFFEFE3A8);
        curX += tr.getWidth(ruleLabel + " " + windText) + 8;

        List<Integer> dora = view.getDoraIndicators();
        if (!dora.isEmpty()) {
            ctx.drawTextWithShadow(tr, "宝", curX, y0 + 7, 0xFF9AD8B4);
            curX += tr.getWidth("宝") + 3;
            for (int d : dora) {
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(d), curX, y0 + 2, 13, 18);
                curX += 15;
            }
            curX += 4;
        }

        int rx = x0 + barW - 8;
        for (int s = 3; s >= 0; s--) {
            boolean turn = (view.getPhase() != GamePhase.INIT && !view.getAnimState().isAnimatingStart() && s == view.getCurrentSeat());
            String tag = seatWind(s, view) + ":" + view.getScore(s);
            if (view.isRiichi(s)) {
                tag = tag + "*";
            } else if (view.isSeatTenpai(s)) {
                tag = tag + "♪";
            }
            if (view.getLackSuitOrdinal(s) >= 0) {
                tag = tag + "[" + suitChar(view.getLackSuitOrdinal(s)) + "]";
            }
            int tw = tr.getWidth(tag);
            rx -= tw;
            int col = s == view.getViewerSeat()
                ? (turn ? 0xFFFFEA70 : 0xFF7CE8B4)
                : (turn ? 0xFFF8D070 : 0xFFD4DDD8);
            ctx.drawTextWithShadow(tr, tag, rx, y0 + 7, col);
            rx -= 8;
            if (rx < curX + 4) {
                break;
            }
        }
    }

    private static void renderCurrentTenpaiPill(DrawContext ctx, TextRenderer tr, MahjongClientView view, int sw) {
        int seat = view.getViewerSeat();
        if (seat < 0 || seat >= 4 || view.getPhase() == GamePhase.INIT || view.getAnimState().isAnimatingStart()) {
            return;
        }
        MahjongCrosshairController.TenpaiPreview current = MahjongCrosshairController.computeCurrentTenpai(view, seat);
        if (current == null || current.getWaitTiles().isEmpty()) {
            return;
        }
        int barRight = (sw + Math.min(sw - 16, 480)) / 2;
        String label;
        int labelColor;
        if (view.isRiichi(seat)) {
            label = "已立直(锁定)";
            labelColor = 0xFFFFD868;
        } else if (!view.isAllowTenpaiChange() && view.isTenpaiLocked(seat)) {
            label = "已锁听(待和)";
            labelColor = 0xFFFFD868;
        } else if (MahjongMode.isRiichi(view.getRuleId())) {
            label = "默听·可改听";
            labelColor = 0xFF8BEEC4;
        } else if (!view.isAllowTenpaiChange()) {
            label = "听牌(可报听)";
            labelColor = 0xFF8BEEC4;
        } else {
            label = "听牌·可换听";
            labelColor = 0xFF8BEEC4;
        }
        int shown = Math.min(7, current.getWaitTiles().size());
        boolean allTsumoOnly = current.areAllWaitsTsumoOnly();
        String tsumoTag = allTsumoOnly
            ? net.minecraft.text.Text.translatable("hud.ballsports.mahjong.tsumo_only_tag").getString()
            : "";
        int extraW = (current.isFuritenRisk() ? 32 : 0) + (tsumoTag.isEmpty() ? 4 : tr.getWidth(tsumoTag) + 8);
        int boxW = 14 + tr.getWidth(label) + shown * 22 + extraW;
        int x0 = Math.max(8, barRight - boxW);
        int y0 = 31;
        renderPanelBox(ctx, x0, y0, boxW, 24, BG_DARK, BORDER_GOLD);

        int cx = x0 + 6;
        ctx.drawTextWithShadow(tr, label, cx, y0 + 8, labelColor);
        cx += tr.getWidth(label) + 6;

        for (int i = 0; i < shown; i++) {
            int wt = current.getWaitTiles().get(i);
            int rem = current.getRemainingCounts().get(i);
            boolean waitTsumoOnly = current.isWaitTsumoOnly(i);
            if (waitTsumoOnly) {
                ctx.fill(cx - 1, y0 + 2, cx + 21, y0 + 22, 0x44E68A20);
            }
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(wt), cx, y0 + 3, 13, 18);
            int numCol = rem <= 0 ? 0xFFFF6E6E : (waitTsumoOnly ? 0xFFFFC060 : 0xFFE8F4EC);
            ctx.drawTextWithShadow(tr, String.valueOf(rem), cx + 14, y0 + 8, numCol);
            cx += 22;
        }
        if (!tsumoTag.isEmpty()) {
            ctx.drawTextWithShadow(tr, tsumoTag, cx + 2, y0 + 8, 0xFFFFB040);
            cx += tr.getWidth(tsumoTag) + 4;
        }
        if (current.isFuritenRisk()) {
            ctx.drawTextWithShadow(tr, "振听", cx + 2, y0 + 8, 0xFFFF6666);
        }
    }

    private static void renderCrosshairPrompt(DrawContext ctx, TextRenderer tr, MahjongClientView view, int sw, int sh) {
        int cx = sw / 2;
        int cy = sh / 2;

        if (MahjongCrosshairController.isPendingRiichiMode()) {
            String msg = "立直宣言：准心瞄准听牌舍张右键打出（ESC 取消）";
            int mw = tr.getWidth(msg) + 16;
            renderPanelBox(ctx, cx - mw / 2, cy + 16, mw, 18, 0xCC3D1214, 0xFFE07060);
            ctx.drawCenteredTextWithShadow(tr, msg, cx, cy + 21, 0xFFFFC860);
            return;
        }

        if (view.getPhase() == GamePhase.EXCHANGE
            && MahjongCrosshairController.hasLegalActionType(view, ActionType.EXCHANGE)) {
            int picked = MahjongCrosshairController.getSelectedExchangeSlots().size();
            String exMsg = "换三张：准心瞄准同花色 3 张逐一右键选取 (" + picked + "/3)";
            int mw = tr.getWidth(exMsg) + 16;
            renderPanelBox(ctx, cx - mw / 2, sh - 54, mw, 18, BG_DARK, BORDER_GOLD);
            ctx.drawCenteredTextWithShadow(tr, exMsg, cx, sh - 49, 0xFF9AF0C8);
        }

        MahjongTableLayout.RaycastHit hit = MahjongCrosshairController.getCurrentHit();
        if (!hit.isHit()) {
            return;
        }

        if (hit.getKind() == MahjongTableLayout.HitKind.CENTER_CONSOLE) {
            String hint;
            if (view.isWageringWindowActive() && view.needsViewerWager()) {
                int sec = Math.max(0, (view.getWageringCountdownTicks() + 19) / 20);
                hint = "右键中央打开下注面板（剩余 " + sec + " 秒）";
            } else if (view.getPhase() == GamePhase.INIT) {
                hint = "右键按骰开始对局（Shift+右键改规则）";
            } else if (view.getPhase() == GamePhase.AGARI || view.getPhase() == GamePhase.RYUKYOKU) {
                hint = "右键按骰开始下一局";
            } else if (MahjongCrosshairController.isAutoDiscardControlAvailable(view)) {
                hint = net.minecraft.text.Text.translatable(view.isViewerAutoDiscard()
                    ? "hud.ballsports.mahjong.console_cancel_auto"
                    : "hud.ballsports.mahjong.console_open_auto").getString();
            } else {
                hint = net.minecraft.text.Text.translatable("hud.ballsports.mahjong.console_actions").getString();
            }
            int mw = tr.getWidth(hint) + 16;
            renderPanelBox(ctx, cx - mw / 2, cy + 14, mw, 18, BG_DARK, BORDER_GOLD);
            ctx.drawCenteredTextWithShadow(tr, hint, cx, cy + 19, 0xFFFFE588);
            return;
        }
        if (view.isWageringWindowActive() && view.needsViewerWager()) {
            int sec = Math.max(0, (view.getWageringCountdownTicks() + 19) / 20);
            String wMsg = "下注窗口开启中（剩余 " + sec + "s）· 请右键牌桌中央完成下注或弃注";
            int mw = tr.getWidth(wMsg) + 16;
            renderPanelBox(ctx, cx - mw / 2, cy + 16, mw, 18, 0xCC3D2810, BORDER_GOLD);
            ctx.drawCenteredTextWithShadow(tr, wMsg, cx, cy + 21, 0xFFFFE588);
            return;
        }

        int tileId = MahjongCrosshairController.getHoveredTileId();
        if (tileId < 0 || tileId >= MahjongTile.ALL_TILE_KIND_COUNT) {
            return;
        }

        MahjongTile tile = MahjongTile.fromId(tileId);
        int seat = view.getViewerSeat();
        String actionHint = "";
        int hintColor = 0xFFEFECE0;

        if (view.getPhase() == GamePhase.EXCHANGE && MahjongCrosshairController.hasLegalActionType(view, ActionType.EXCHANGE)) {
            actionHint = "[右键勾选/取消]";
            hintColor = 0xFF88F2C0;
        } else if ((view.getPhase() == GamePhase.DISCARD || view.getPhase() == GamePhase.DRAW)
            && view.getCurrentSeat() == seat) {
            if (MahjongCrosshairController.isTileLegalFor(view, ActionType.DISCARD, tileId)) {
                actionHint = "[右键打出]";
                hintColor = 0xFFFFE588;
            } else if (view.getLackSuitOrdinal(seat) >= 0) {
                actionHint = "[需先打缺门牌]";
                hintColor = 0xFFFF7A7A;
            }
        }

        MahjongCrosshairController.TenpaiPreview tp = MahjongCrosshairController.getHoveredTenpaiPreview();
        if (tp == null) {
            String title = tile.getDisplayName() + (actionHint.isEmpty() ? "" : " " + actionHint);
            int boxW = Math.max(126, tr.getWidth(title) + 34);
            int bx0 = cx - boxW / 2;
            int by0 = cy + 14;
            renderPanelBox(ctx, bx0, by0, boxW, 26, BG_DARK, BORDER_GOLD);
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(tileId), bx0 + 6, by0 + 3, 15, 20);
            ctx.drawTextWithShadow(tr, title, bx0 + 26, by0 + 9, hintColor);
            return;
        }

        // 打出可听牌时展示精致微卡片：标题 "打出 [牌名] 听牌（共 X 张）" + 横排所有听牌牌面与精确余张
        int totalRem = 0;
        for (int rem : tp.getRemainingCounts()) {
            totalRem += rem;
        }
        String tpTitle = "打出 " + tile.getDisplayName() + " 听牌（共 " + totalRem + " 张）";
        if (tp.isFuritenRisk()) {
            tpTitle = tpTitle + " [振听]";
        } else if (tp.areAllWaitsTsumoOnly()) {
            tpTitle = tpTitle + " " + net.minecraft.text.Text.translatable("hud.ballsports.mahjong.tsumo_only_tag").getString();
        }
        int shown = Math.min(9, tp.getWaitTiles().size());
        int rowW = shown * 22 + 16;
        int boxW = Math.max(tr.getWidth(tpTitle) + 36, rowW);
        int bx0 = cx - boxW / 2;
        int by0 = cy + 14;
        boolean hasTsumoOnly = tp.hasAnyTsumoOnlyWait();
        int boxH = hasTsumoOnly ? 67 : 56;
        renderPanelBox(ctx, bx0, by0, boxW, boxH, BG_DARK, tp.isFuritenRisk() ? 0xFFE86A60 : BORDER_GOLD);

        MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(tileId), bx0 + 6, by0 + 3, 14, 19);
        ctx.drawTextWithShadow(tr, tpTitle, bx0 + 24, by0 + 7, tp.isFuritenRisk() ? 0xFFFF8878 : 0xFF8BEEC4);

        int wx = cx - (shown * 22 - 4) / 2;
        int wy = by0 + 24;
        for (int i = 0; i < shown; i++) {
            int wt = tp.getWaitTiles().get(i);
            int rem = tp.getRemainingCounts().get(i);
            boolean waitTsumoOnly = tp.isWaitTsumoOnly(i);
            if (rem == 0) {
                ctx.fill(wx, wy, wx + 16, wy + 22, 0x88303030);
            } else if (waitTsumoOnly) {
                ctx.fill(wx - 1, wy, wx + 17, wy + 22, 0x44E68A20);
            }
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(wt), wx + 1, wy + 1, 14, 19);
            String remTxt = "余" + rem;
            int rw = tr.getWidth(remTxt);
            int remCol = rem <= 0 ? 0xFFFF6868 : (waitTsumoOnly ? 0xFFFFC060 : 0xFFE8F4EC);
            ctx.drawTextWithShadow(tr, remTxt, wx + 8 - rw / 2, wy + 22, remCol);
            wx += 22;
        }
        if (hasTsumoOnly) {
            String hint = net.minecraft.text.Text.translatable("hud.ballsports.mahjong.tsumo_only_hint").getString();
            ctx.drawCenteredTextWithShadow(tr, hint, cx, by0 + 55, 0xFFFFB040);
        }
    }

    private static String ruleShortName(String ruleId) {
        if ("spirit_riichi".equals(ruleId)) return net.minecraft.text.Text.translatable("screen.ballsports.mahjong.rule.spirit_riichi").getString();
        if (MahjongMode.isRiichi(ruleId)) return "立直";
        if ("guobiao".equals(ruleId)) return "国标";
        if ("hk".equals(ruleId)) return "港式";
        return "川麻";
    }

    private static String windShort(int windId) {
        switch (windId) {
            case 28: return "南场";
            case 29: return "西场";
            case 30: return "北场";
            default: return "东场";
        }
    }

    private static String seatWind(int seat, MahjongClientView view) {
        int windIdx = (view != null && view.getPhase() != GamePhase.INIT)
            ? ((seat - view.getDealerSeat() + 4) & 3)
            : (seat & 3);
        switch (windIdx) {
            case 0: return "东";
            case 1: return "南";
            case 2: return "西";
            default: return "北";
        }
    }

    private static String suitChar(int ordinal) {
        if (ordinal == TileSuit.WAN.ordinal()) return "万";
        if (ordinal == TileSuit.TIAO.ordinal()) return "条";
        if (ordinal == TileSuit.BING.ordinal()) return "饼";
        return "?";
    }
}
