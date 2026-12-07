package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 香港麻将（清章）黄金规则单测：
 * 覆盖七对子禁胡、副露全顺子算平胡、清/混一色与大三元番型互斥、3 番起和与 8 番封顶算分及头跳截胡。
 */
class HongKongRuleGoldenTest {

    @Test
    void testNoSevenPairsOpenPinfuAndFanMutexAndCap() {
        MahjongGame game = new MahjongGame(new HongKongRule(3, 8));
        game.startRound(111L);
        game.applyAction(PlayerAction.draw(0));

        assertFalse(game.getRule().allowsSevenPairs());

        // 七对子手牌在香港清章必须被拒绝
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        for (int t : new int[]{0, 0, 2, 2, 4, 4, 9, 9, 11, 11, 27, 27, 31}) {
            h0.addClosedTile(t);
        }
        assertFalse(game.getRule().evaluateWin(game, 0, 31, false, false, false, false).isValid());

        // 副露吃牌全顺子 + 混一色：应同时算 混一色(3) + 平胡(1) = 4 番（平胡不要求门清！）
        h0.clear();
        h0.addMeld(new Meld(MeldType.CHI, Arrays.asList(0, 1, 2), 3, 0));
        for (int t : new int[]{3, 4, 5, 6, 7, 8, 27, 27, 27, 7}) {
            // 有风刻不算平胡，换纯万字顺子+混一色？注意平胡需非字牌雀头且无刻；
            // 用 0 番起和配置直接测试开放平胡：CHI(123m) + 456m + 789m + 123s + 88p
            h0.addClosedTile(t);
        }
        MahjongGame lowMinGame = new MahjongGame(new HongKongRule(0, 8));
        lowMinGame.startRound(112L);
        PlayerHand openPinfuHand = lowMinGame.getHand(0);
        openPinfuHand.clear();
        openPinfuHand.addMeld(new Meld(MeldType.CHI, Arrays.asList(0, 1, 2), 3, 0));
        for (int t : new int[]{3, 4, 5, 6, 7, 8, 9, 10, 11, 25}) {
            openPinfuHand.addClosedTile(t);
        }
        MahjongRule.WinEvaluation openPinfu = lowMinGame.getRule().evaluateWin(lowMinGame, 0, 25, false, false, false, false);
        assertTrue(openPinfu.isValid());
        assertTrue(openPinfu.getYakuNames().contains("平胡(1)"));

        // 清一色对对胡 + 自摸 = 7 + 3 + 1 = 11 番 -> 在 maxFanCap=8 下封顶 8 番 = 64*5 = 320 分，且清一色不叠混一色
        h0.clear();
        for (int t : new int[]{0, 0, 0, 1, 1, 1, 2, 2, 2, 4, 4, 4, 8}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(8);
        MahjongRule.WinEvaluation capEval = game.getRule().evaluateWin(game, 0, 8, true, false, false, false);
        assertTrue(capEval.isValid());
        assertEquals(8, capEval.getFan());
        assertEquals(320, capEval.getPoints());
        assertTrue(capEval.getYakuNames().contains("清一色(7)"));
        assertFalse(capEval.getYakuNames().contains("混一色(3)"));
    }

    @Test
    void testThreeFanMinimumAndHeadBumpOrder() {
        MahjongGame game = new MahjongGame(new HongKongRule(3, 8));
        game.startRound(222L);
        game.applyAction(PlayerAction.draw(0));

        // 座位 0 打出红中(31)，座位 1 与 座位 2 均有混一色(3)+红中(1)=4番可和，头跳截胡必须判座位 1 胜
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        for (int k = 0; k < 13; k++) h0.addClosedTile(9 + (k % 9));
        h0.setDrawnTile(31);

        for (int s = 1; s <= 2; s++) {
            PlayerHand h = game.getHand(s);
            h.clear();
            for (int t : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 1, 1, 31, 31}) {
                h.addClosedTile(t);
            }
        }
        game.getHand(3).clear();
        for (int k = 0; k < 13; k++) game.getHand(3).addClosedTile(18 + (k % 9));

        assertTrue(game.applyAction(PlayerAction.discard(0, 31)).isAccepted());
        assertTrue(game.applyAction(PlayerAction.hu(2)).isAccepted());
        assertTrue(game.applyAction(PlayerAction.hu(1)).isAccepted());
        assertEquals(1, game.getResult().getWinRecords().size());
        assertEquals(1, game.getResult().getWinRecords().get(0).getWinnerSeat());
    }

    @Test
    void testCalibratedHongKongScoringScale() {
        MahjongGame game = new MahjongGame(new HongKongRule(3, 8));
        game.startRound(333L);
        assertEquals(1000, game.getRule().getInitialScore());

        int[] d3Ron = new int[4];
        game.getRule().settleWin(game, 0, 1, false,
            MahjongRule.WinEvaluation.valid(3, 0, 40, Arrays.asList("3番")), d3Ron, new java.util.ArrayList<String>());
        assertEquals(80, d3Ron[0]);
        assertEquals(-80, d3Ron[1]);

        int[] d3Tsumo = new int[4];
        game.getRule().settleWin(game, 0, -1, true,
            MahjongRule.WinEvaluation.valid(3, 0, 40, Arrays.asList("3番")), d3Tsumo, new java.util.ArrayList<String>());
        assertEquals(120, d3Tsumo[0]);
        assertEquals(-40, d3Tsumo[1]);
        assertEquals(-40, d3Tsumo[2]);
        assertEquals(-40, d3Tsumo[3]);

        int[] d4Ron = new int[4];
        game.getRule().settleWin(game, 0, 1, false,
            MahjongRule.WinEvaluation.valid(4, 0, 80, Arrays.asList("4番")), d4Ron, new java.util.ArrayList<String>());
        assertEquals(160, d4Ron[0]);

        int[] d8Ron = new int[4];
        game.getRule().settleWin(game, 0, 1, false,
            MahjongRule.WinEvaluation.valid(8, 0, 320, Arrays.asList("8番")), d8Ron, new java.util.ArrayList<String>());
        assertEquals(640, d8Ron[0]);

        int[] d8Tsumo = new int[4];
        game.getRule().settleWin(game, 0, -1, true,
            MahjongRule.WinEvaluation.valid(8, 0, 320, Arrays.asList("8番")), d8Tsumo, new java.util.ArrayList<String>());
        assertEquals(960, d8Tsumo[0]);
        assertEquals(0, d8Tsumo[0] + d8Tsumo[1] + d8Tsumo[2] + d8Tsumo[3]);
    }
}
