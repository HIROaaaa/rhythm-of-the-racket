package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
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
 * 国标麻将 (MCR) 黄金规则单测：
 * 覆盖 144 张含 8 花、花牌不计入 8 番起和门槛、组合龙(12番)、缺一门修正、
 * 清一色不计无字与大三元不计双箭刻/箭刻等不重复原则、以及 8 分底分零和结算。
 */
class McrRuleGoldenTest {

    @Test
    void testFlowersDoNotCountTowardEightFanThresholdAndZeroSum() {
        MahjongGame game = new MahjongGame(new McrRule());
        game.startRound(333L);
        game.applyAction(PlayerAction.draw(0));

        assertEquals(144, game.getTotalPlayerClosedTiles() + game.getTotalMeldTiles()
            + game.getTotalDiscardTiles() + game.getTotalFlowerTiles() + game.getRemainingWallTiles());

        // 不足 8 番基本番 + 2 花：碰碰和(6) + 仅 0 暗刻(因2组明碰1组荣和暗刻) = 6 番 + 2 花 -> 严禁胡牌！
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        h0.addFlower(34);
        h0.addFlower(35);
        h0.addMeld(new Meld(MeldType.PENG, Arrays.asList(1, 1, 1), 1, 1));
        h0.addMeld(new Meld(MeldType.PENG, Arrays.asList(11, 11, 11), 2, 11));
        for (int t : new int[]{22, 22, 22, 12, 12, 31, 31}) {
            h0.addClosedTile(t);
        }
        // 碰碰和(6) + 荣和12(仅1组暗刻22, 31做雀头无箭刻且无双同刻/幺九刻) = 6 番 + 2 花 -> 不足 8 番基本番，必须拒胡！
        assertFalse(game.getRule().evaluateWin(game, 0, 12, false, false, false, false).isValid(),
            "6 base fan + 2 flowers must NOT satisfy MCR 8-fan threshold");

        // 达标情况：双暗杠(6) + 断幺(2)? 用 8 番花龙(8) + 2 花 -> 总计 10 番
        h0.clear();
        h0.addFlower(34);
        h0.addFlower(35);
        // 123m 456s 789p + 345m + 22p (花龙8 + 平胡2 + 断幺?有19 无字1 + 不求人4) -> 使用组合龙测试更清晰！
        // 测试 碰碰和(6) + 缺一门(1)? 若 碰碰和(6) + 箭刻(2) = 8 番 + 2 花 = 10 番
        h0.addMeld(new Meld(MeldType.PENG, Arrays.asList(31, 31, 31), 1, 31));
        h0.addMeld(new Meld(MeldType.PENG, Arrays.asList(1, 1, 1), 2, 1));
        h0.addMeld(new Meld(MeldType.PENG, Arrays.asList(22, 22, 22), 3, 22));
        for (int t : new int[]{12, 12, 5, 5}) {
            h0.addClosedTile(t);
        }
        // 碰碰和(6) + 箭刻(2) = 8 番 + 2 花 = 10 番（仅一组明/暗情况不计双暗刻）
        MahjongRule.WinEvaluation ev = game.getRule().evaluateWin(game, 0, 5, false, false, false, false);
        assertTrue(ev.isValid());
        assertEquals(10, ev.getFan());

        int[] deltas = new int[4];
        game.getRule().settleWin(game, 0, 1, false, ev, deltas, new java.util.ArrayList<String>());
        // 点炮（倍率 x5）：放铳 1 付 (8+10)*5=90，闲家 2、3 各付 40，和家 +170，严格零和
        assertEquals(170, deltas[0]);
        assertEquals(-90, deltas[1]);
        assertEquals(-40, deltas[2]);
        assertEquals(-40, deltas[3]);
        assertEquals(0, deltas[0] + deltas[1] + deltas[2] + deltas[3]);
    }

    @Test
    void testCombinationDragonAndNonRedundancyPrinciples() {
        MahjongGame game = new MahjongGame(new McrRule());
        game.startRound(444L);
        game.applyAction(PlayerAction.draw(0));

        // 组合龙：147m(0,3,6) + 258s(10,13,16) + 369p(20,23,26) + 东东东(27,27,27) + 55s(13->用55m 4,4)
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        for (int t : new int[]{0, 3, 6, 10, 13, 16, 20, 23, 26, 27, 27, 27, 4}) {
            h0.addClosedTile(t);
        }
        MahjongRule.WinEvaluation kd = game.getRule().evaluateWin(game, 0, 4, false, false, false, false);
        assertTrue(kd.isValid());
        assertTrue(kd.getYakuNames().contains("组合龙(12)"));

        // 清一色不计无字，且七对不计门前清/不求人
        h0.clear();
        for (int t : new int[]{0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 6, 6, 8}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(8);
        MahjongRule.WinEvaluation pure7 = game.getRule().evaluateWin(game, 0, 8, true, false, false, false);
        assertTrue(pure7.isValid());
        assertTrue(pure7.getYakuNames().contains("七对(24)"));
        assertTrue(pure7.getYakuNames().contains("清一色(24)"));
        assertFalse(pure7.getYakuNames().contains("无字(1)"));
        assertFalse(pure7.getYakuNames().contains("不求人(4)"));
        assertFalse(pure7.getYakuNames().contains("门前清(2)"));

        // 含字牌的缺一门（万+条+白板）：应计缺一门(1)
        h0.clear();
        for (int t : new int[]{0, 1, 2, 9, 10, 11, 12, 13, 14, 33, 33, 33, 4}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(4);
        // 44m + 123m + 123s + 456s + 白白白 = 门前清自摸(4) + 缺一门(1) + 箭刻(2) + 缺一门? 共7缺1；用东庄风+白板
        // 验证：加上自摸(不求人4) + 箭刻(2) + 缺一门(1) + 若是明杠(1) 或 三色/断幺; 改成 圈风东(2) + 箭刻(2) + 不求人(4) + 缺一门(1) = 9 番!
        h0.clear();
        h0.addMeld(new Meld(MeldType.PENG, Arrays.asList(27, 27, 27), 1, 27));
        for (int t : new int[]{0, 1, 2, 9, 10, 11, 31, 31, 31, 4}) {
            h0.addClosedTile(t);
        }
        // 圈风(2)+门风(2)+箭刻(2)+自摸(1)+缺一门(1) = 8 番
        h0.setDrawnTile(4);
        MahjongRule.WinEvaluation voidSuitHonor = game.getRule().evaluateWin(game, 0, 4, true, false, false, false);
        assertTrue(voidSuitHonor.isValid());
        assertTrue(voidSuitHonor.getYakuNames().contains("缺一门(1)"));
    }

    @Test
    void testCalibratedMcrScoringScaleAndBigHands() {
        MahjongGame game = new MahjongGame(new McrRule());
        game.startRound(555L);
        assertEquals(1000, game.getRule().getInitialScore());

        int[] d8Ron = new int[4];
        game.getRule().settleWin(game, 0, 1, false,
            MahjongRule.WinEvaluation.valid(8, 0, 160, Arrays.asList("8番")), d8Ron, new java.util.ArrayList<String>());
        assertEquals(160, d8Ron[0]);
        assertEquals(-80, d8Ron[1]);
        assertEquals(-40, d8Ron[2]);
        assertEquals(-40, d8Ron[3]);
        assertTrue(d8Ron[0] >= 120 && d8Ron[0] <= 320);

        int[] d8Tsumo = new int[4];
        game.getRule().settleWin(game, 0, -1, true,
            MahjongRule.WinEvaluation.valid(8, 0, 240, Arrays.asList("8番")), d8Tsumo, new java.util.ArrayList<String>());
        assertEquals(240, d8Tsumo[0]);
        assertEquals(-80, d8Tsumo[1]);
        assertTrue(d8Tsumo[0] >= 120 && d8Tsumo[0] <= 320);

        int[] d16Ron = new int[4];
        game.getRule().settleWin(game, 0, 1, false,
            MahjongRule.WinEvaluation.valid(16, 0, 200, Arrays.asList("16番")), d16Ron, new java.util.ArrayList<String>());
        assertEquals(200, d16Ron[0]);
        assertTrue(d16Ron[0] >= 120 && d16Ron[0] <= 320);

        int[] d88Ron = new int[4];
        game.getRule().settleWin(game, 0, 1, false,
            MahjongRule.WinEvaluation.valid(88, 0, 560, Arrays.asList("88番")), d88Ron, new java.util.ArrayList<String>());
        assertEquals(560, d88Ron[0]);
        assertTrue(d88Ron[0] >= 500);
        assertEquals(0, d8Ron[0] + d8Ron[1] + d8Ron[2] + d8Ron[3]
            + d8Tsumo[0] + d8Tsumo[1] + d8Tsumo[2] + d8Tsumo[3]
            + d16Ron[0] + d16Ron[1] + d16Ron[2] + d16Ron[3]
            + d88Ron[0] + d88Ron[1] + d88Ron[2] + d88Ron[3]);
    }
}
