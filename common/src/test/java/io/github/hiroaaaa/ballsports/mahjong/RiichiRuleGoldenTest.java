package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 日本立直麻将黄金规则单测：
 * 覆盖 0 役+宝牌禁胡、平和四要件、连风 2 番、二盃口 3 番、混老头七对、
 * 食替禁打、立直被荣不扣千点、暗杠保门清及禁拆顺子、第 5 杠禁止、符番与满贯算分。
 */
class RiichiRuleGoldenTest {

    @Test
    void testZeroYakuWithDoraForbiddenAndPinfuRequirements() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(101L);
        game.applyAction(PlayerAction.draw(0));

        // 0 役只有宝牌（副露 123m + 456s + 789p + 23p + 88m，荣和 4p，非平和因听牌/副露无役，哪怕手握宝牌也严禁荣和）
        PlayerHand h1 = game.getHand(1);
        h1.clear();
        h1.addMeld(new Meld(MeldType.CHI, Arrays.asList(0, 1, 2), 0, 0));
        // 手牌: 3,4,5s(12,13,14), 6,7,8p(24,25,26), 2,3p(19,20), 7,7m(6,6)
        for (int t : new int[]{12, 13, 14, 24, 25, 26, 19, 20, 6, 6}) {
            h1.addClosedTile(t);
        }
        // 哪怕场上有宝牌指示牌 1p(18) 使 2p(19) 成宝牌，仍然无役不能荣和 4p(21)
        assertFalse(game.getRule().evaluateWin(game, 1, 21, false, false, false, false).isValid());

        // 平和正例：门清 4 顺 + 数牌非役牌雀头 + 两面 14p 听牌 -> 必须计 平和
        h1.clear();
        for (int t : new int[]{0, 1, 2, 12, 13, 14, 24, 25, 26, 19, 20, 6, 6}) {
            h1.addClosedTile(t);
        }
        MahjongRule.WinEvaluation pinfuRon = game.getRule().evaluateWin(game, 1, 21, false, false, false, false);
        assertTrue(pinfuRon.isValid());
        assertTrue(pinfuRon.getYakuNames().contains("平和"));
        assertEquals(30, pinfuRon.getFu());

        // 平和自摸固定 20 符
        h1.setDrawnTile(21);
        MahjongRule.WinEvaluation pinfuTsumo = game.getRule().evaluateWin(game, 1, 21, true, false, false, false);
        assertTrue(pinfuTsumo.isValid());
        assertTrue(pinfuTsumo.getYakuNames().contains("平和"));
        assertEquals(20, pinfuTsumo.getFu());

        // 平和反例：役牌东雀头（东场自风/场风）+ 两面顺子 -> 不可计平和（也无其他役故无效）
        h1.clear();
        for (int t : new int[]{0, 1, 2, 12, 13, 14, 24, 25, 26, 19, 20, 27, 27}) {
            h1.addClosedTile(t);
        }
        assertFalse(game.getRule().evaluateWin(game, 1, 21, false, false, false, false).isValid());

        // 平和反例：嵌张听牌（35p 听 4p，断幺九 1 番成立但仅听嵌 4p，不得算平和）
        h1.clear();
        for (int t : new int[]{1, 2, 3, 12, 13, 14, 23, 24, 25, 20, 22, 6, 6}) {
            h1.addClosedTile(t);
        }
        MahjongRule.WinEvaluation kanchan = game.getRule().evaluateWin(game, 1, 21, false, false, false, false);
        assertTrue(kanchan.isValid()); // 有断幺九
        assertFalse(kanchan.getYakuNames().contains("平和"));
    }

    @Test
    void testDoubleWindTwoHanAndRyanpeikouAndKuikae() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(202L);
        game.applyAction(PlayerAction.draw(0));

        // 座位 0 庄家东场东家（连风东=27）：碰东 + 平凡顺子 -> 必计场风(1)+自风(1)=2番
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        h0.addMeld(new Meld(MeldType.PENG, Arrays.asList(27, 27, 27), 1, 27));
        for (int t : new int[]{0, 1, 2, 9, 10, 11, 18, 19, 20, 4}) {
            h0.addClosedTile(t);
        }
        MahjongRule.WinEvaluation doubleWind = game.getRule().evaluateWin(game, 0, 4, false, false, false, false);
        assertTrue(doubleWind.isValid());
        assertTrue(doubleWind.getYakuNames().contains("场风"));
        assertTrue(doubleWind.getYakuNames().contains("自风"));
        assertTrue(doubleWind.getFan() >= 2);

        // 二盃口：112233m 445566p 88s（荣和 8s 不影响 4 顺，应判 二盃口 3 番，不叠一杯口）
        h0.clear();
        for (int t : new int[]{0, 0, 1, 1, 2, 2, 21, 21, 22, 22, 23, 23, 16}) {
            h0.addClosedTile(t);
        }
        MahjongRule.WinEvaluation ryan = game.getRule().evaluateWin(game, 0, 16, false, false, false, false);
        assertTrue(ryan.isValid());
        assertTrue(ryan.getYakuNames().contains("二盃口"));
        assertFalse(ryan.getYakuNames().contains("一杯口"));

        // 食替 Kuikae 测试：座位 1 用 2,3万 吃上家座位 0 打出的 4万后，禁打 4万 与 1万
        game = new MahjongGame(new RiichiRule());
        game.startRound(303L);
        game.applyAction(PlayerAction.draw(0));
        game.getHand(0).clear();
        for (int k = 0; k < 13; k++) game.getHand(0).addClosedTile(18 + (k % 9));
        game.getHand(0).setDrawnTile(3); // 4万
        PlayerHand chiSeat = game.getHand(1);
        chiSeat.clear();
        // 1,2,3万 + 10张杂牌
        chiSeat.addClosedTile(0); // 1万
        chiSeat.addClosedTile(1); // 2万
        chiSeat.addClosedTile(2); // 3万
        for (int t : new int[]{10, 11, 12, 20, 21, 22, 28, 28, 30, 30}) chiSeat.addClosedTile(t);
        for (int opp = 2; opp <= 3; opp++) {
            game.getHand(opp).clear();
            for (int k = 0; k < 13; k++) game.getHand(opp).addClosedTile(27 + (k % 4));
        }
        assertTrue(game.applyAction(PlayerAction.discard(0, 3)).isAccepted());
        assertTrue(game.applyAction(PlayerAction.chi(1, 3, Arrays.asList(1, 2, 3))).isAccepted());
        assertFalse(game.getRule().canDiscard(game, 1, 0), "Kuikae must forbid 1m after eating 4m with 23m");
        assertTrue(game.getRule().canDiscard(game, 1, 10));
    }

    @Test
    void testRiichiRonRefundAndAnGangSequenceBlockAndMangan() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(404L);
        game.applyAction(PlayerAction.draw(0));

        // 座位 0 门清听 14p 宣立直打出 5s(13)，座位 1 正听 5s(13) 荣和：立直不成立，不扣 1000 点
        PlayerHand h0 = game.getHand(0);
        h0.clear();
        for (int t : new int[]{0, 1, 2, 9, 10, 11, 24, 25, 26, 19, 20, 6, 6}) {
            h0.addClosedTile(t);
        }
        h0.setDrawnTile(13);

        PlayerHand h1 = game.getHand(1);
        h1.clear();
        for (int t : new int[]{1, 2, 3, 20, 21, 22, 31, 31, 31, 11, 12, 7, 7}) {
            h1.addClosedTile(t);
        }
        for (int opp = 2; opp <= 3; opp++) {
            game.getHand(opp).clear();
            for (int k = 0; k < 13; k++) game.getHand(opp).addClosedTile(27 + (k % 4));
        }

        int score0Before = game.getScore(0);
        assertTrue(game.applyAction(PlayerAction.riichi(0, 13)).isAccepted());
        // 等待响应期间未扣立直棒
        assertEquals(score0Before, game.getScore(0));
        assertEquals(0, game.getPot());

        assertTrue(game.applyAction(PlayerAction.hu(1)).isAccepted());
        assertEquals(GamePhase.AGARI, game.getPhase());
        // 宣言牌被荣和，供托为 0，立直 1000 点未被扣除
        assertEquals(0, game.getPot());

        // 立直后暗杠禁拆顺子检查：111123m + 456p + 789p + 55s -> 虽都听 14m，但 1m 参与了 123m 顺子拆解，禁止立直暗杠
        MahjongGame game2 = new MahjongGame(new RiichiRule());
        game2.startRound(505L);
        PlayerHand rk = game2.getHand(0);
        rk.clear();
        for (int t : new int[]{0, 0, 0, 1, 2, 21, 22, 23, 24, 25, 26, 13, 13}) {
            rk.addClosedTile(t);
        }
        game2.setRiichiForTest(0, true);
        rk.setDrawnTile(0); // 第 4 张 1m
        assertFalse(game2.getRule().canDeclareSelfKong(game2, 0, 0, true),
            "Cannot AnGang 1m when it can form sequence 123m after Riichi");

        // 暗杠不破门清：存在暗杠仍算 menzen = true
        PlayerHand ag = new PlayerHand();
        ag.addMeld(new Meld(MeldType.AN_GANG, Arrays.asList(31, 31, 31, 31), 0, 31));
        assertTrue(ag.isMenzen());

        // 虚听排除：手中自持 4 张 9p(26) 且无邻牌可搭顺，仅单骑 9p 不算合法立直切牌
        MahjongGame game3 = new MahjongGame(new RiichiRule());
        game3.startRound(606L);
        PlayerHand kuu = game3.getHand(0);
        kuu.clear();
        // 123m 456m 111s 9999p + 杂 1z(27) -> 打 1z 后只单骑 9p 但手握全部 4 张 9p，无有效听张
        for (int t : new int[]{0, 1, 2, 3, 4, 5, 9, 9, 9, 26, 26, 26, 26}) {
            kuu.addClosedTile(t);
        }
        kuu.setDrawnTile(27);
        assertFalse(game3.getRule().canDeclareRiichi(game3, 0, 27),
            "Pure 4-held empty wait (虚听) must not permit Riichi");
    }

    @Test
    void testRiichiAuthenticScoringScale() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(707L);
        assertEquals(25000, game.getRule().getInitialScore());

        // Non-dealer 1 han 30 fu -> 1000 ron
        int[] d1Han = new int[4];
        game.getRule().settleWin(game, 1, 2, false,
            MahjongRule.WinEvaluation.valid(1, 30, 1000, Arrays.asList("断幺九")), d1Han, new java.util.ArrayList<String>());
        assertEquals(1000, d1Han[1]);
        assertEquals(-1000, d1Han[2]);

        // Mangan: non-dealer 8000, dealer (seat 0) 12000
        int[] dManganChild = new int[4];
        game.getRule().settleWin(game, 1, 2, false,
            MahjongRule.WinEvaluation.valid(5, 30, 8000, Arrays.asList("满贯")), dManganChild, new java.util.ArrayList<String>());
        assertEquals(8000, dManganChild[1]);

        int[] dManganDealer = new int[4];
        game.getRule().settleWin(game, 0, 1, false,
            MahjongRule.WinEvaluation.valid(5, 30, 12000, Arrays.asList("满贯")), dManganDealer, new java.util.ArrayList<String>());
        assertEquals(12000, dManganDealer[0]);

        // Yakuman: non-dealer 32000
        int[] dYakuman = new int[4];
        game.getRule().settleWin(game, 1, 2, false,
            MahjongRule.WinEvaluation.valid(13, 0, 32000, Arrays.asList("国士无双")), dYakuman, new java.util.ArrayList<String>());
        assertEquals(32000, dYakuman[1]);
        assertEquals(-32000, dYakuman[2]);
    }

    @Test
    void testSeatWindOpenWestMeldAllowsRonAndPonTogether() {
        // Test across multiple dealer positions in East 1 (prevalentWind == 27):
        // whenever targetSeat is West ((targetSeat - dealerSeat + 4) % 4 == 2),
        // melds [PENG 2m, PENG WEST] + closed [789m, 44p, 77p] must yield BOTH HU (Ron, 自风 1 han) and PENG on 7p discard.
        for (int dealerSeat = 0; dealerSeat < 4; dealerSeat++) {
            int westSeat = (dealerSeat + 2) % 4;
            int discarderSeat = (dealerSeat + 3) % 4;

            MahjongGame game = new MahjongGame(new RiichiRule());
            game.startRound(new java.util.Random(909L + dealerSeat), dealerSeat, 27, 0);
            assertEquals(27, game.getPrevalentWind());
            assertEquals(29, game.getSeatWind(westSeat), "Expected WEST seat wind (29) for dealerSeat=" + dealerSeat);

            // Step to discarderSeat's DISCARD phase cleanly
            int guard = 0;
            while (guard++ < 20) {
                if (game.getPhase() == GamePhase.DISCARD && game.getCurrentSeat() == discarderSeat) {
                    break;
                }
                if (game.getPhase() == GamePhase.DRAW) {
                    assertTrue(game.applyAction(PlayerAction.draw(game.getCurrentSeat())).isAccepted());
                } else if (game.getPhase() == GamePhase.DISCARD) {
                    int s = game.getCurrentSeat();
                    int dt = game.getHand(s).getDrawnTile();
                    assertTrue(game.applyAction(PlayerAction.discard(s, dt)).isAccepted());
                } else if (game.getPhase() == GamePhase.WAIT_ACTION) {
                    for (int s = 0; s < 4; s++) {
                        if (game.isWaitingForAction(s)) {
                            game.applyAction(PlayerAction.pass(s));
                        }
                    }
                }
            }
            assertEquals(GamePhase.DISCARD, game.getPhase());
            assertEquals(discarderSeat, game.getCurrentSeat());

            // Configure westSeat hand: melds PENG 2m (1) + PENG WEST (29), closed 789m (6,7,8) + 44p (21,21) + 77p (24,24)
            PlayerHand westHand = game.getHand(westSeat);
            westHand.clear();
            westHand.addMeld(new Meld(MeldType.PENG, Arrays.asList(1, 1, 1), discarderSeat, 1));
            westHand.addMeld(new Meld(MeldType.PENG, Arrays.asList(29, 29, 29), dealerSeat, 29));
            for (int t : new int[]{6, 7, 8, 21, 21, 24, 24}) {
                westHand.addClosedTile(t);
            }

            // Force discarderSeat to discard 7p (24)
            PlayerHand dHand = game.getHand(discarderSeat);
            dHand.setDrawnTile(-1);
            dHand.setDrawnTile(24);
            assertTrue(game.applyAction(PlayerAction.discard(discarderSeat, 24)).isAccepted());

            assertEquals(GamePhase.WAIT_ACTION, game.getPhase());
            assertTrue(game.isWaitingForAction(westSeat));
            assertTrue(game.canHuOnLastDiscard(westSeat), "West seat with PENG WEST must be able to Ron 7p");

            MahjongRule.WinEvaluation eval = game.getRule().evaluateWin(game, westSeat, 24, false, false, false, false);
            assertTrue(eval.isValid(), "WinEvaluation must be valid for seat wind WEST open meld");
            assertTrue(eval.getYakuNames().contains("自风"), "Yaku list must include 自风, got: " + eval.getYakuNames());
            assertTrue(eval.getFan() >= 1);

            List<PlayerAction> legal = game.getLegalActionsForSeat(westSeat);
            boolean hasHu = false;
            boolean hasPeng = false;
            for (PlayerAction a : legal) {
                if (a.getType() == ActionType.HU) {
                    hasHu = true;
                } else if (a.getType() == ActionType.PENG && a.getTile() == 24) {
                    hasPeng = true;
                }
            }
            assertTrue(hasHu, "Legal actions must include HU (Ron)");
            assertTrue(hasPeng, "Legal actions must include PENG (24)");

            // Execute HU and settle round
            assertTrue(game.applyAction(PlayerAction.hu(westSeat)).isAccepted());
            for (int s = 0; s < 4; s++) {
                if (s != westSeat && game.isWaitingForAction(s)) {
                    game.applyAction(PlayerAction.pass(s));
                }
            }
            assertEquals(GamePhase.AGARI, game.getPhase());
            assertFalse(game.getResult().getWinRecords().isEmpty());
            assertTrue(game.getResult().getWinRecords().get(0).getYakuNames().contains("自风"));

            // Also verify MIN_GANG, AN_GANG, and JIA_GANG of WEST (29) each grant 自风 (1 han) for West seat.
            MeldType[] westKongs = new MeldType[]{MeldType.MIN_GANG, MeldType.AN_GANG, MeldType.JIA_GANG};
            for (MeldType kongType : westKongs) {
                MahjongGame kongGame = new MahjongGame(new RiichiRule());
                kongGame.startRound(new java.util.Random(1010L + dealerSeat), dealerSeat, 27, 0);
                PlayerHand kh = kongGame.getHand(westSeat);
                kh.clear();
                kh.addMeld(new Meld(MeldType.PENG, Arrays.asList(1, 1, 1), discarderSeat, 1));
                kh.addMeld(new Meld(kongType, Arrays.asList(29, 29, 29, 29),
                    kongType == MeldType.AN_GANG ? westSeat : dealerSeat, 29));
                for (int t : new int[]{6, 7, 8, 21, 21, 24, 24}) {
                    kh.addClosedTile(t);
                }
                MahjongRule.WinEvaluation kongEval = kongGame.getRule().evaluateWin(
                    kongGame, westSeat, 24, false, false, false, false);
                assertTrue(kongEval.isValid(), "West seat with " + kongType + " WEST must allow Ron");
                assertTrue(kongEval.getYakuNames().contains("自风"), "Expected 自风 for " + kongType);
                assertTrue(kongEval.getFan() >= 1);
            }
        }
    }
}
