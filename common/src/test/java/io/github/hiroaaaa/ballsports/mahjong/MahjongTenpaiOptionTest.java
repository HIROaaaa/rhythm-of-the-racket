package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.TenpaiCutCandidate;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame.TenpaiCutOption;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.S2CMahjongTableSyncPacket;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 四套规则统一「听牌 / 立直」候选枚举测试：
 * 验证 Riichi / Sichuan / HongKong / MCR 在出牌阶段均能正确给出听牌切牌选项与牌对列表，
 * 并验证川麻定缺残留阻断与国标组合龙听牌识别。
 */
class MahjongTenpaiOptionTest {

    private static MahjongClientView toClientView(MahjongGame game, int viewerSeat) {
        boolean[] occ = {true, true, true, true};
        boolean[] human = {true, false, false, false};
        String[] names = {"P0", "AI-1", "AI-2", "AI-3"};
        return S2CMahjongTableSyncPacket.createForSeat(
            new BlockPos(0, 64, 0), game, viewerSeat, 3, "NORMAL", occ, human, names, false).getView();
    }

    private static TenpaiCutCandidate findCandidate(List<TenpaiCutCandidate> list, int cutTile) {
        for (TenpaiCutCandidate c : list) {
            if (c.getCutTile() == cutTile) {
                return c;
            }
        }
        return null;
    }

    private static TenpaiCutOption findCoreOption(List<TenpaiCutOption> list, int cutTile) {
        for (TenpaiCutOption o : list) {
            if (o.getDiscardTile() == cutTile) {
                return o;
            }
        }
        return null;
    }

    @Test
    void testRiichiTenpaiAndRiichiActionAvailability() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(101L);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        PlayerHand h0 = game.getHand(0);
        h0.clear();
        // 123万 456条 789条 23筒 55中 + 摸 9万（打 9万 听 1/4筒，同时可立直）
        for (int t : new int[]{0, 1, 2, 12, 13, 14, 15, 16, 17, 19, 20, 31, 31}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(8);

        List<TenpaiCutOption> core = game.getTenpaiDiscardCandidates(0);
        TenpaiCutOption cut9m = findCoreOption(core, 8);
        assertNotNull(cut9m);
        assertTrue(cut9m.getWaits().contains(18));
        assertTrue(cut9m.getWaits().contains(21));

        MahjongClientView view = toClientView(game, 0);
        List<TenpaiCutCandidate> uiOpts = MahjongCrosshairController.computeAllTenpaiCutOptions(view, 0);
        TenpaiCutCandidate cand = findCandidate(uiOpts, 8);
        assertNotNull(cand);
        assertNotNull(cand.getRiichiAction());
        assertNotNull(cand.getDiscardAction());
        assertTrue(cand.getPreview().getWaitTiles().contains(18));
        assertTrue(cand.getPreview().getWaitTiles().contains(21));
    }

    @Test
    void testSichuanTenpaiRespectsLackSuitExclusion() {
        MahjongGame game = new MahjongGame(new SichuanRule());
        game.startRound(202L);
        for (int s = 0; s < 4; s++) {
            game.applyAction(game.getLegalActionsForSeat(s).get(0));
        }
        for (int s = 0; s < 4; s++) {
            game.applyAction(PlayerAction.selectLack(s, TileSuit.BING));
        }
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        PlayerHand h0 = game.getHand(0);
        h0.clear();
        // 缺门=饼：123万 456万 234条 78条 55条 + 摸 1饼(18) -> 只有打掉最后的 1饼 才合法听 6/9条，打其他牌仍留花猪绝不算听牌
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 10, 11, 12, 15, 16, 13, 13}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(18);

        List<TenpaiCutOption> core = game.getTenpaiDiscardCandidates(0);
        assertEquals(1, core.size());
        assertEquals(18, core.get(0).getDiscardTile());
        assertTrue(core.get(0).getWaits().contains(14));
        assertTrue(core.get(0).getWaits().contains(17));

        MahjongClientView view = toClientView(game, 0);
        List<TenpaiCutCandidate> uiOpts = MahjongCrosshairController.computeAllTenpaiCutOptions(view, 0);
        assertEquals(1, uiOpts.size());
        assertEquals(18, uiOpts.get(0).getCutTile());
        assertNull(uiOpts.get(0).getRiichiAction());
        assertNotNull(uiOpts.get(0).getDiscardAction());
    }

    @Test
    void testHongKongAndMcrTenpaiOptions() {
        // 香港清章：无立直动作但同样必须给出清晰听牌入口与牌对
        MahjongGame hk = new MahjongGame(new HongKongRule());
        hk.startRound(303L);
        assertTrue(hk.applyAction(PlayerAction.draw(0)).isAccepted());
        PlayerHand hkHand = hk.getHand(0);
        hkHand.clear();
        for (int t : new int[]{0, 0, 0, 1, 2, 3, 9, 9, 9, 31, 31, 31, 4}) {
            hkHand.addClosedTile(t);
        }
        hkHand.setDrawnTile(33); // 打白板(33) -> 4万单骑 / 或打5万(4) -> 听白板

        List<TenpaiCutOption> hkCore = hk.getTenpaiDiscardCandidates(0);
        assertFalse(hkCore.isEmpty());
        TenpaiCutCandidate hkCut = findCandidate(
            MahjongCrosshairController.computeAllTenpaiCutOptions(toClientView(hk, 0), 0), 33);
        assertNotNull(hkCut);
        assertNull(hkCut.getRiichiAction());
        assertNotNull(hkCut.getDiscardAction());
        assertTrue(hkCut.getPreview().getWaitTiles().contains(4));

        // 国标麻将（含组合龙）：147万 258筒 36条 + 123条 + 22东 + 9条 -> 打22东听9条组合龙？改构造打28万(西)听9条组合龙
        MahjongGame mcr = new MahjongGame(new McrRule());
        mcr.startRound(404L);
        assertTrue(mcr.applyAction(PlayerAction.draw(0)).isAccepted());
        PlayerHand mcrHand = mcr.getHand(0);
        mcrHand.clear();
        // 147万(0,3,6) + 258筒(19,22,25) + 36条(11,14) + 123条(9,10,11) + 东东(27,27) + 闲牌西(29)
        for (int t : new int[]{0, 3, 6, 19, 22, 25, 11, 14, 9, 10, 11, 27, 27}) {
            mcrHand.addClosedTile(t);
        }
        mcrHand.setDrawnTile(29); // 打 西(29) 听 9条(17) 形成组合龙 + 顺子 + 雀头

        List<TenpaiCutOption> mcrCore = mcr.getTenpaiDiscardCandidates(0);
        TenpaiCutOption cutWestCore = findCoreOption(mcrCore, 29);
        assertNotNull(cutWestCore);
        assertTrue(cutWestCore.getWaits().contains(17));

        List<TenpaiCutCandidate> mcrUi = MahjongCrosshairController.computeAllTenpaiCutOptions(toClientView(mcr, 0), 0);
        TenpaiCutCandidate cutWestUi = findCandidate(mcrUi, 29);
        assertNotNull(cutWestUi);
        assertNull(cutWestUi.getRiichiAction());
        assertNotNull(cutWestUi.getDiscardAction());
        assertTrue(cutWestUi.getPreview().getWaitTiles().contains(17));
    }

    @Test
    void testSwitchWaitAllowedForNonRiichiButLockedAfterRiichi() {
        // 1. 四川血战：听牌后摸入新牌可自由切其他牌换听（绝不锁定手牌）
        MahjongGame sc = new MahjongGame(new SichuanRule());
        sc.startRound(505L);
        for (int s = 0; s < 4; s++) {
            sc.applyAction(sc.getLegalActionsForSeat(s).get(0));
        }
        for (int s = 0; s < 4; s++) {
            sc.applyAction(PlayerAction.selectLack(s, TileSuit.BING));
        }
        assertTrue(sc.applyAction(PlayerAction.draw(0)).isAccepted());
        PlayerHand sch0 = sc.getHand(0);
        sch0.clear();
        // 123万 456万 234条 78条 55条 + 摸入 9条(17)？构造摸 6条(14)？改为摸 6万(5) 后可选择打 7条(15)或 8条(16)改听！
        // 原 13 张：123万 456万 234条 78条 55条（听 6/9条）；摸入 7条(15) -> 形成 778条 + 55条 -> 可打 5条 改听单骑，或打 8条 改听 7条/5条对倒！
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 10, 11, 12, 15, 16, 13, 13}) {
            sch0.addClosedTile(t);
        }
        sch0.setDrawnTile(15); // 7条

        List<PlayerAction> scLegal = sc.getLegalActionsForSeat(0);
        boolean canDiscardNonDrawn8t = false;
        for (PlayerAction a : scLegal) {
            if (a.getType() == ActionType.DISCARD && a.getTile() == 16) {
                canDiscardNonDrawn8t = true;
                break;
            }
        }
        assertTrue(canDiscardNonDrawn8t, "Sichuan tenpai must allow discarding hand tiles to switch waits");
        assertTrue(sc.applyAction(PlayerAction.discard(0, 16)).isAccepted());
        assertEquals(Arrays.asList(13, 15), sc.getRule().getValidTenpaiWaits(sc, 0, sch0));

        // 2. 国标麻将（关闭8番门槛测纯听牌换听） & 香港清章同样在听牌后保持完全自由换听
        MahjongGame mcrFree = new MahjongGame(
            new McrRule(),
            MahjongRuleSettings.defaults().withMcrEightFanMinimum(false)
        );
        for (MahjongGame g : new MahjongGame[]{mcrFree, new MahjongGame(new HongKongRule())}) {
            g.startRound(606L);
            assertTrue(g.applyAction(PlayerAction.draw(0)).isAccepted());
            PlayerHand h = g.getHand(0);
            h.clear();
            // 111万 456万 234条 78条 55中 + 摸 7条(15) -> 允许切 8条(16) 自由改听 7条/中 对倒
            for (int t : new int[]{0, 0, 0, 3, 4, 5, 10, 11, 12, 15, 16, 31, 31}) {
                h.addClosedTile(t);
            }
            h.setDrawnTile(15);
            assertTrue(g.applyAction(PlayerAction.discard(0, 16)).isAccepted(),
                g.getRule().getRuleId() + " must allow wait switching in Tenpai");
            assertEquals(Arrays.asList(15, 31), g.getRule().getValidTenpaiWaits(g, 0, h));
        }

        // 3. 日本立直：一旦宣言立直后，必须锁定手牌，仅允许模切所摸牌（或安全暗杠）
        MahjongGame ri = new MahjongGame(new RiichiRule());
        ri.startRound(707L);
        assertTrue(ri.applyAction(PlayerAction.draw(0)).isAccepted());
        PlayerHand rh0 = ri.getHand(0);
        rh0.clear();
        for (int t : new int[]{0, 1, 2, 12, 13, 14, 15, 16, 17, 19, 20, 31, 31}) {
            rh0.addClosedTile(t);
        }
        rh0.setDrawnTile(8); // 打 9万 立直
        for (int s = 1; s <= 3; s++) {
            ri.getHand(s).clear();
            for (int k = 0; k < 13; k++) ri.getHand(s).addClosedTile(27 + (k % 4));
        }
        assertTrue(ri.applyAction(PlayerAction.riichi(0, 8)).isAccepted());
        assertTrue(ri.isRiichi(0));

        // 为座位 0 人工推进到下一次摸入非和张 7万(6) 的弃牌阶段：校验非摸牌 1万(0) 严格禁止打出！
        ri.getHand(0).setDrawnTile(6);
        assertFalse(ri.getRule().canDiscard(ri, 0, 0), "Riichi must forbid discarding closed non-drawn tiles");
        assertTrue(ri.getRule().canDiscard(ri, 0, 6), "Riichi must allow tsumogiri of drawn tile");
    }

    @Test
    void testLockedTenpaiPromptSuppressesAfterConfirmation() {
        MahjongCrosshairController.reset();
        MahjongGame hk = new MahjongGame(
            new HongKongRule(),
            MahjongRuleSettings.defaults().withHkMinFan(0).withAllowTenpaiChange(false)
        );
        hk.startRound(808L);
        assertTrue(hk.applyAction(PlayerAction.draw(0)).isAccepted());
        PlayerHand h0 = hk.getHand(0);
        h0.clear();
        for (int t : new int[]{0, 0, 0, 1, 2, 3, 4, 5, 6, 8, 8, 8, 27}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(28);

        // 尚未锁听前：禁止换听模式下应触发一次性「报听」弹窗键
        MahjongClientView beforeLock = toClientView(hk, 0);
        assertFalse(beforeLock.isAllowTenpaiChange());
        assertFalse(beforeLock.isTenpaiLocked(0));
        assertNotNull(MahjongCrosshairController.buildSpecialPromptKey(beforeLock));

        // 确认报听锁牌打出 27 并推进回自己摸入非和张 29(西) 的弃牌回合
        assertTrue(hk.applyLockedTenpaiDiscard(0, 27).isAccepted());
        while (!(hk.getPhase() == io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.DISCARD && hk.getCurrentSeat() == 0)
            && !hk.isRoundOver()) {
            int cs = hk.getCurrentSeat();
            if (hk.getPhase() == io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.WAIT_ACTION) {
                for (int s = 0; s < 4; s++) {
                    if (!hk.getLegalActionsForSeat(s).isEmpty()) {
                        hk.applyAction(PlayerAction.pass(s));
                    }
                }
            } else if (hk.getPhase() == io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.DRAW) {
                hk.applyAction(PlayerAction.draw(cs));
            } else if (hk.getPhase() == io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase.DISCARD) {
                int drawn = hk.getHand(cs).getDrawnTile();
                hk.applyAction(PlayerAction.discard(cs, drawn >= 0 ? drawn : 27));
            }
        }
        if (h0.getDrawnTile() >= 0) {
            h0.setDrawnTile(-1);
        }
        h0.setDrawnTile(29);

        // 已锁听后：后续摸牌回合绝不再弹出听牌/换听选择面板
        MahjongClientView afterLock = toClientView(hk, 0);
        assertTrue(afterLock.isTenpaiLocked(0));
        assertNull(MahjongCrosshairController.buildSpecialPromptKey(afterLock));
        MahjongCrosshairController.reset();
    }

    @Test
    void silentCutAndHuSurviveViewerSync() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(42L);
        game.applyAction(PlayerAction.draw(0));
        for (int seat = 0; seat < 4; seat++) game.getHand(seat).clear();
        PlayerHand hand = game.getHand(0);
        for (int t : new int[]{0,1,2,3,4,5,6,7,8,10,11,22,22}) hand.addClosedTile(t);
        hand.setDrawnTile(12);
        MahjongClientView view = toClientView(game, 0);
        assertTrue(view.isLegalHuTsumo());
        assertNotNull(MahjongCrosshairController.buildSpecialPromptKey(view));
        TenpaiCutCandidate cut = findCandidate(MahjongCrosshairController.computeAllTenpaiCutOptions(view, 0), 12);
        assertNotNull(cut);
        assertNotNull(cut.getRiichiAction());
        assertEquals(ActionType.DISCARD, cut.getDiscardAction().getType());
        assertTrue(cut.getPreview().isFuritenRisk());
        hand.setDrawnTile(-1);
        hand.setDrawnTile(33);
        assertTrue(game.applyAction(PlayerAction.discard(0, 33)).isAccepted());
        assertTrue(game.applyAction(PlayerAction.draw(1)).isAccepted());
        game.getHand(1).setDrawnTile(-1);
        game.getHand(1).setDrawnTile(12);
        assertTrue(game.applyAction(PlayerAction.discard(1, 12)).isAccepted());
        view = toClientView(game, 0);
        assertFalse(view.isRiichi(0));
        assertFalse(view.isLegalHuTsumo());
        assertEquals(12, view.getLegalHuTile());
        assertTrue(view.getLegalActions().stream().anyMatch(a -> a.getType() == ActionType.HU));
        assertNotNull(MahjongCrosshairController.buildSpecialPromptKey(view));
    }
}
