package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiichiFuritenTest {

    private static void setupWaitHand(PlayerHand hand, int... tiles13) {
        hand.clear();
        for (int t : tiles13) {
            hand.addClosedTile(t);
        }
    }

    @Test
    void testDiscardFuritenBlocksRonButAllowsTsumo() {
        RiichiRule rule = new RiichiRule();
        MahjongGame game = new MahjongGame(rule);
        game.startRound(42L);

        // 座位 0 手牌：123万 456万 789万 23条 55饼 (断幺九/平和，听 1条(9)/4条(12))
        PlayerHand h0 = game.getHand(0);
        setupWaitHand(h0, 0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 11, 22, 22);

        // 未舍牌前可荣和 4条(12)
        assertTrue(rule.evaluateWin(game, 0, 12, false, false, false, false).isValid());

        // 若座位 0 曾经打过任意一张所听牌 1条(9)，则触发舍牌振听 -> 禁止荣和 4条(12)，但允许自摸！
        game.recordDiscardHistoryForTest(0, 9);
        assertTrue(game.isFuriten(0));
        assertFalse(rule.evaluateWin(game, 0, 12, false, false, false, false).isValid());

        h0.setDrawnTile(12);
        assertTrue(rule.evaluateWin(game, 0, 12, true, false, false, false).isValid());
    }

    @Test
    void testSameTurnAndRiichiFuriten() {
        RiichiRule rule = new RiichiRule();
        MahjongGame game = new MahjongGame(rule);
        game.startRound(123L);

        // 座位 0 摸牌并打出一张，模拟对局流转
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        // 构造座位 1 听 4条(12)（123万 456万 789万 23条 红中红中，役牌/平和? 用发财(32)做雀头、23条听4条且门清立直）
        PlayerHand h1 = game.getHand(1);
        setupWaitHand(h1, 1, 2, 3, 4, 5, 6, 10, 11, 12, 13, 14, 32, 32);
        // 234567万 + 23456条 + 发发 -> 听1条(9)/4条(12)? 上面 1,2,3,4,5,6 是 234567万(6张) + 10,11,12,13,14 是 23456条(5张) -> 6+5+2=13, 缺123顺?
        // 直接用 234万 567万 234饼 56条 88饼 (听4条12 / 7条15，且全断幺九有役!)
        setupWaitHand(h1, 1, 2, 3, 4, 5, 6, 19, 20, 21, 13, 14, 25, 25);
        // 上面 13,14 为 5条(13)6条(14)，听 4条(12) 与 7条(15)
        // 确保座位 0 手里有 4条(12) 可打出
        PlayerHand h0 = game.getHand(0);
        setupWaitHand(h0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 27);
        h0.setDrawnTile(12);

        // 座位 0 打出 4条(12) -> 座位 1 进入 WAIT_ACTION，座位 1 选 PASS 触发同巡振听！
        assertTrue(game.applyAction(PlayerAction.discard(0, 12)).isAccepted());
        assertEquals(GamePhase.WAIT_ACTION, game.getPhase());
        assertTrue(game.isWaitingForAction(1));

        // 座位 1 跳过胡牌 -> 同巡振听激活
        assertTrue(game.applyAction(PlayerAction.pass(1)).isAccepted());
        assertTrue(game.isSameTurnFuriten(1));
        assertFalse(rule.evaluateWin(game, 1, 15, false, false, false, false).isValid());

        // 座位 1 自己摸牌后，同巡振听解除！
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals(1, game.getCurrentSeat());
        assertTrue(game.applyAction(PlayerAction.draw(1)).isAccepted());
        assertFalse(game.isSameTurnFuriten(1));

        // 现在给座位 1 设成已立直状态，在座位 2 弃牌时再次 PASS 4条(12) -> 触发永久立直振听！
        game.setRiichiForTest(1, true);
        int junk = h1.getDrawnTile();
        assertTrue(game.applyAction(PlayerAction.discard(1, junk)).isAccepted());
        if (game.getPhase() == GamePhase.WAIT_ACTION) {
            for (int s = 0; s < 4; s++) {
                if (game.isWaitingForAction(s)) {
                    game.applyAction(PlayerAction.pass(s));
                }
            }
        }
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals(2, game.getCurrentSeat());
        assertTrue(game.applyAction(PlayerAction.draw(2)).isAccepted());
        PlayerHand h2 = game.getHand(2);
        setupWaitHand(h2, 0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 28);
        h2.setDrawnTile(12);
        assertTrue(game.applyAction(PlayerAction.discard(2, 12)).isAccepted());
        assertEquals(GamePhase.WAIT_ACTION, game.getPhase());
        assertTrue(game.isWaitingForAction(1));
        assertTrue(game.applyAction(PlayerAction.pass(1)).isAccepted());

        // 即使之后座位 1 再摸牌，立直振听永久保留！
        assertTrue(game.isRiichiFuriten(1));
        assertFalse(rule.evaluateWin(game, 1, 15, false, false, false, false).isValid());
    }

    @Test
    void testHeadBumpOrderAndSichuanAndMcrBoundsGuards() {
        // 1. 头跳顺位测试：座位 2 放铳，座位 3(下家) 与 座位 0(对家) 同时点胡，必须由 座位 3 截胡（严禁座位 0 抢胡）
        RiichiRule riichi = new RiichiRule();
        MahjongGame game = new MahjongGame(riichi);
        game.startRound(7L);

        // 让座位 0,1 打完前两手到座位 2 出牌（避免座位 0 意外打出 5万(4) 触发舍牌振听）
        game.applyAction(PlayerAction.draw(0));
        int d0 = game.getHand(0).getDrawnTile();
        if (d0 == 4) {
            for (int t : game.getHand(0).toSortedClosedList()) {
                if (t != 4) {
                    d0 = t;
                    break;
                }
            }
        }
        game.applyAction(PlayerAction.discard(0, d0));
        while (game.getPhase() == GamePhase.WAIT_ACTION) {
            for (int s = 0; s < 4; s++) {
                if (game.isWaitingForAction(s)) game.applyAction(PlayerAction.pass(s));
            }
        }
        game.applyAction(PlayerAction.draw(1));
        game.applyAction(PlayerAction.discard(1, game.getHand(1).getDrawnTile()));
        while (game.getPhase() == GamePhase.WAIT_ACTION) {
            for (int s = 0; s < 4; s++) {
                if (game.isWaitingForAction(s)) game.applyAction(PlayerAction.pass(s));
            }
        }

        // 座位 0 与 座位 3 均构造断幺九听 5万(4)
        setupWaitHand(game.getHand(0), 1, 2, 3, 10, 11, 12, 19, 20, 21, 14, 14, 3, 5); // 4万(3)6万(5)嵌张听5万(4)
        setupWaitHand(game.getHand(3), 1, 2, 3, 10, 11, 12, 19, 20, 21, 15, 15, 3, 5);
        game.applyAction(PlayerAction.draw(2));
        setupWaitHand(game.getHand(2), 0, 0, 0, 1, 1, 1, 9, 9, 9, 18, 18, 18, 27);
        game.getHand(2).setDrawnTile(4);
        assertTrue(game.applyAction(PlayerAction.discard(2, 4)).isAccepted());
        assertEquals(GamePhase.WAIT_ACTION, game.getPhase());

        assertTrue(game.applyAction(PlayerAction.hu(0)).isAccepted());
        assertTrue(game.applyAction(PlayerAction.hu(3)).isAccepted());
        assertEquals(GamePhase.AGARI, game.getPhase());
        assertEquals(1, game.getResult().getWinRecords().size());
        assertEquals(3, game.getResult().getWinRecords().get(0).getWinnerSeat());

        // 2. 越界防御 + 吃碰后禁自摸 + 四川定缺强校验
        assertFalse(game.applyAction(PlayerAction.discard(0, 999)).isAccepted());
        assertFalse(game.applyAction(PlayerAction.anGang(0, -1)).isAccepted());

        // 吃碰后 drawnTile == -1 禁自摸校验
        MahjongGame hkGame = new MahjongGame(new io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule());
        hkGame.startRound(99L);
        hkGame.applyAction(PlayerAction.draw(0));
        hkGame.getHand(0).setDrawnTile(-1); // 模拟碰/吃后未摸牌状态
        assertFalse(hkGame.applyAction(PlayerAction.hu(0)).isAccepted());

        // 四川定缺强制先打缺门校验
        MahjongGame scGame = new MahjongGame(new SichuanRule());
        scGame.startRound(11L);
        for (int s = 0; s < 4; s++) {
            scGame.applyAction(scGame.getLegalActionsForSeat(s).get(0));
        }
        assertEquals(GamePhase.LACK_SELECTION, scGame.getPhase());
        for (int s = 0; s < 4; s++) {
            scGame.applyAction(PlayerAction.selectLack(s, TileSuit.WAN));
        }
        assertEquals(GamePhase.DRAW, scGame.getPhase());
        scGame.applyAction(PlayerAction.draw(0));
        PlayerHand scH0 = scGame.getHand(0);
        scH0.clear();
        scH0.addClosedTile(0); // 万
        for (int k = 0; k < 12; k++) {
            scH0.addClosedTile(9 + (k % 9)); // 条
        }
        scH0.setDrawnTile(18); // 饼
        assertFalse(scGame.applyAction(PlayerAction.discard(0, 18)).isAccepted()); // 手里有万时打饼必须被拒！
        assertTrue(scGame.applyAction(PlayerAction.discard(0, 0)).isAccepted());

        // 国标 8 番起和校验：双面 7 番听牌(14万) + 8 花牌仍不足 8 番基本番，必须被拒
        McrRule mcr = new McrRule();
        MahjongGame mcrGame = new MahjongGame(mcr);
        mcrGame.startRound(55L);
        PlayerHand mh = mcrGame.getHand(0);
        mh.clear();
        // 23万 + 234条 + 678条 + 345饼 + 55万 + 摸 1万(0)：平和(2) + 不求人(4) + 无字(1) = 7 番 (< 8 番)
        for (int t : new int[]{1, 2, 10, 11, 12, 14, 15, 16, 20, 21, 22, 4, 4}) {
            mh.addClosedTile(t);
        }
        for (int f = 34; f <= 41; f++) {
            mh.addFlower(f);
        }
        mh.setDrawnTile(0);
        assertFalse(mcr.evaluateWin(mcrGame, 0, 0, true, false, false, false).isValid());
    }
}
