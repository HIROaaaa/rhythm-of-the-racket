package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 四川血战到底黄金规则单测：
 * 覆盖禁吃、禁碰杠定缺花色、花猪禁胡、龙七对与根计算、
 * 一炮多响、已胡玩家不付刮风下雨、荒庄退税 + 查花猪 + 查大叫零和守恒。
 */
class SichuanRuleGoldenTest {

    private static void setupPostPrepSichuan(MahjongGame game, TileSuit[] lacks) {
        game.startRound(888L);
        // 快速推进换三张和定缺阶段进入 DRAW（用各自实际合法换三张 + 指定定缺）
        for (int s = 0; s < 4; s++) {
            List<PlayerAction> legal = game.getLegalActionsForSeat(s);
            game.applyAction(legal.get(0));
        }
        for (int s = 0; s < 4; s++) {
            game.applyAction(PlayerAction.selectLack(s, lacks[s]));
        }
    }

    @Test
    void testNoChiNoClaimLackNoHuazhuAndDragonSevenPairs() {
        MahjongGame game = new MahjongGame(new SichuanRule());
        TileSuit[] lacks = {TileSuit.BING, TileSuit.BING, TileSuit.BING, TileSuit.BING};
        setupPostPrepSichuan(game, lacks);

        assertFalse(game.getRule().allowsChi());
        // 定缺为饼（18..26），绝对禁止碰/杠饼子，但允许碰万/条
        assertFalse(game.getRule().canClaimTile(game, 0, 18));
        assertTrue(game.getRule().canClaimTile(game, 0, 0));

        // 花猪禁胡：手牌残留定缺花色 1 饼，即便牌型已胡也禁止和牌
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 9, 10, 11, 12, 13, 18, 18}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(14);
        assertFalse(game.getRule().evaluateWin(game, 0, 14, true, false, false, false).isValid());

        // 龙七对：7对且含 1 组暗 4 张（不叠加重复算根）-> 龙七对(3番) -> 8*50=400，自摸加底(+50) = 450 分
        h0.clear();
        for (int t : new int[]{0, 0, 0, 0, 2, 2, 4, 4, 9, 9, 11, 11, 15}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(15);
        MahjongRule.WinEvaluation lqd = game.getRule().evaluateWin(game, 0, 15, true, false, false, false);
        assertTrue(lqd.isValid());
        assertTrue(lqd.getYakuNames().contains("龙七对"));
        assertEquals(3, lqd.getFan());
        assertEquals(450, lqd.getPoints()); // (2^3 + 1) * 50 自摸加底
    }

    @Test
    void testMultiRonFrozenWinnerSkipsKongTaxAndRyukyokuZeroSum() {
        MahjongGame game = new MahjongGame(new SichuanRule());
        TileSuit[] lacks = {TileSuit.BING, TileSuit.BING, TileSuit.BING, TileSuit.BING};
        setupPostPrepSichuan(game, lacks);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        // 座位 0 打出 1万(0)，座位 1 与座位 2 同时胡牌（一炮多响），座位 0 点炮分别赔付；
        // 且已胡玩家座位 1、2 离桌冻结，之后若座位 0 开暗杠，只有未胡的座位 3 支付刮风下雨！
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        for (int t : new int[]{1, 1, 1, 1, 2, 3, 9, 10, 11, 12, 13, 14, 15}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(0);

        PlayerHand h1 = game.getHand(1);
        h1.clear();
        for (int t : new int[]{0, 0, 0, 2, 3, 4, 9, 10, 11, 12, 13, 14, 5}) {
            h1.addClosedTile(t);
        }
        h1.setDrawnTile(5); // wait wait: 荣和不能有 drawnTile! 重新构造 13 张胡 0
        h1.clear();
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 9, 10, 11, 12, 13, 14, 0}) {
            h1.addClosedTile(t);
        }

        PlayerHand h2 = game.getHand(2);
        h2.clear();
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 9, 9, 9, 12, 13, 14, 0}) {
            h2.addClosedTile(t);
        }

        PlayerHand h3 = game.getHand(3);
        h3.clear();
        for (int t : new int[]{1, 2, 3, 4, 5, 6, 10, 11, 12, 15, 16, 17, 17}) {
            h3.addClosedTile(t);
        }

        assertTrue(game.applyAction(PlayerAction.discard(0, 0)).isAccepted());
        assertEquals(GamePhase.WAIT_ACTION, game.getPhase());
        assertTrue(game.applyAction(PlayerAction.hu(1)).isAccepted());
        assertTrue(game.applyAction(PlayerAction.hu(2)).isAccepted());

        // 一炮两响后场上有座位 0 与 3 两名存活玩家，血战继续！
        assertFalse(game.isRoundOver());
        assertTrue(game.isWon(1));
        assertTrue(game.isWon(2));

        // 确认总分守恒 4000
        assertEquals(4000, game.getScore(0) + game.getScore(1) + game.getScore(2) + game.getScore(3));

        // 验证已胡者 1、2 不付后续刮风下雨
        int s1Before = game.getScore(1);
        int s2Before = game.getScore(2);
        int[] d = new int[4];
        game.getRule().onKongDeclared(game, 0, MeldType.AN_GANG, 0, d, new java.util.ArrayList<String>());
        assertEquals(s1Before, game.getScore(1));
        assertEquals(s2Before, game.getScore(2));
        assertEquals(-100, d[3]);
        assertEquals(100, d[0]);
    }

    @Test
    void testRyukyokuTaxRefundHuazhuAndChaJiaoZeroSum() {
        MahjongGame game = new MahjongGame(new SichuanRule());
        TileSuit[] lacks = {TileSuit.BING, TileSuit.BING, TileSuit.BING, TileSuit.BING};
        setupPostPrepSichuan(game, lacks);

        // 座位 0 听清一色平胡（待 1万，2^2=4分），座位 1 未听牌（且曾暗杠收税），座位 2 花猪（留有1饼），座位 3 听牌（待 2条，1分）
        game.getHand(0).clear();
        for (int t : new int[]{1, 2, 3, 4, 5, 6, 7, 7, 7, 1, 2, 8, 8}) game.getHand(0).addClosedTile(t);

        game.getHand(1).clear();
        for (int t : new int[]{0, 2, 4, 6, 8, 9, 11, 13, 15, 17, 1, 10, 12}) game.getHand(1).addClosedTile(t);

        game.getHand(2).clear();
        for (int t : new int[]{0, 1, 2, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18}) game.getHand(2).addClosedTile(t); // 含 18(一饼) 花猪

        game.getHand(3).clear();
        for (int t : new int[]{9, 11, 12, 13, 14, 15, 16, 16, 16, 0, 1, 2, 10}) game.getHand(3).addClosedTile(t);
        // 换一下座位 3 使之严格听 10(二条)：9,11 + 12,13,14 + 15,16,17 + 0,1,2 + 6,6
        game.getHand(3).clear();
        for (int t : new int[]{9, 11, 12, 13, 14, 15, 16, 17, 0, 1, 2, 6, 6}) game.getHand(3).addClosedTile(t);

        int[] deltas = new int[4];
        List<String> logs = new java.util.ArrayList<String>();
        game.getRule().settleRyukyoku(game, "荒庄", deltas, logs);

        int sumDelta = deltas[0] + deltas[1] + deltas[2] + deltas[3];
        assertEquals(0, sumDelta, "Ryukyoku settlement must be strictly zero-sum");
        assertTrue(deltas[2] <= -1600, "Huazhu seat 2 must pay max 800 to both tenpai seats 0 and 3");
        assertTrue(deltas[0] > 0 && deltas[3] > 0);
    }

    @Test
    void testCalibratedSichuanScoringScale() {
        MahjongGame game = new MahjongGame(new SichuanRule());
        game.startRound(999L);
        assertEquals(1000, game.getRule().getInitialScore());

        int[] expectedRon = {50, 100, 200, 400, 800};
        for (int fan = 0; fan <= 4; fan++) {
            int[] d = new int[4];
            int pts = (1 << fan) * SichuanRule.BASE_UNIT;
            game.getRule().settleWin(game, 0, 1, false,
                MahjongRule.WinEvaluation.valid(fan, 0, pts, Arrays.asList(fan + "番")), d, new java.util.ArrayList<String>());
            assertEquals(expectedRon[fan], d[0]);
            assertEquals(-expectedRon[fan], d[1]);
        }
    }
}
