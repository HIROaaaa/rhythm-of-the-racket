package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.MahjongWageringSession;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringFoldDistribution;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringLoanLedger;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMatchSettlement;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMode;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringSeatRole;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringStackSplitter;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 麻将下注系统核心状态机单元测试：
 * 1) 默认关闭与切换不可变性；
 * 2) 1P+3AI 无限下注、胜者双倍(2x)、败北/弃注/超时没收；
 * 3) 多人局底注标杆强一致（同种同量）校验；
 * 4) 弃注按 N=活跃人类+AI 平分、AI 份额销毁、余数滚存及弃权通吃；
 * 5) 流局滚存、终局高分独揽、绝对平分原路退回。
 */
class MahjongWageringTest {

    @Test
    void testRuleSettingsDefaultWageringOffAndToggle() {
        MahjongRuleSettings def = MahjongRuleSettings.defaults();
        assertFalse(def.isWageringEnabled());
        MahjongRuleSettings enabled = def.withWageringEnabled(true);
        assertTrue(enabled.isWageringEnabled());
        assertFalse(def.isWageringEnabled());
        assertFalse(def.equals(enabled));
    }

    @Test
    void testSoloVsAiUnlimitedBetDoublePayoutOnWinAndConfiscateOnLoss() {
        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, false, false, false}, 4);
        assertTrue(session.isMatchActive());
        assertEquals(WageringMode.SOLO_VS_AI, session.getMode());

        // Hand 1: mixed items allowed in 1P+3AI
        session.openWageringWindowForDealtHand();
        assertTrue(session.isWindowActive());
        assertTrue(session.submitBet(0, Arrays.asList(
            new WageringItemEntry("minecraft:diamond", 3),
            new WageringItemEntry("minecraft:gold_ingot", 5)
        )).isAccepted());
        assertFalse(session.isWindowActive());
        assertFalse(session.onHandAgari());

        // Hand 2..4
        for (int h = 2; h <= 4; h++) {
            session.openWageringWindowForDealtHand();
            assertTrue(session.submitBet(0, Collections.singletonList(
                new WageringItemEntry("minecraft:diamond", 2)
            )).isAccepted());
            boolean done = session.onHandAgari();
            assertEquals(h == 4, done);
        }

        // Seat 0 wins -> exact 2x payout (9+9=18 diamonds, 10 gold ingots)
        WageringMatchSettlement winRes = session.settleMatch(new int[]{38000, 22000, 21000, 19000});
        assertEquals(WageringMatchSettlement.Outcome.SOLO_WIN_DOUBLE, winRes.getOutcome());
        assertEquals(0, winRes.getWinnerSeat());
        assertEquals(Arrays.asList(
            new WageringItemEntry("minecraft:diamond", 18),
            new WageringItemEntry("minecraft:gold_ingot", 10)
        ), winRes.getPayoutsBySeat().get(Integer.valueOf(0)));
        assertTrue(session.getPotSummary().isEmpty());

        // Loss scenario: AI highest score -> confiscated
        MahjongWageringSession lossSession = new MahjongWageringSession();
        lossSession.beginMatch(new boolean[]{true, false, false, false}, 1);
        lossSession.openWageringWindowForDealtHand();
        assertTrue(lossSession.submitBet(0, Collections.singletonList(
            new WageringItemEntry("minecraft:emerald", 7)
        )).isAccepted());
        assertTrue(lossSession.onHandAgari());
        WageringMatchSettlement lossRes = lossSession.settleMatch(new int[]{15000, 35000, 25000, 25000});
        assertEquals(WageringMatchSettlement.Outcome.SOLO_LOSS_CONFISCATED, lossRes.getOutcome());
        assertTrue(lossRes.getPayoutsBySeat().isEmpty());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:emerald", 7)), lossRes.getDestroyedItems());
    }

    @Test
    void testSoloFoldAndTimeoutImmediatelyEndMatchAndConfiscate() {
        MahjongWageringSession foldSession = new MahjongWageringSession();
        foldSession.beginMatch(new boolean[]{true, false, false, false}, 4);
        foldSession.openWageringWindowForDealtHand();
        assertTrue(foldSession.submitBet(0, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 4))).isAccepted());
        foldSession.openWageringWindowForDealtHand();

        WageringFoldDistribution foldDist = foldSession.foldSeat(0);
        assertTrue(foldDist.isMatchEnded());
        assertFalse(foldSession.isMatchActive());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 4)), foldDist.getConfiscatedPot());

        // 400-tick (20s) timeout check
        MahjongWageringSession timeoutSession = new MahjongWageringSession();
        timeoutSession.beginMatch(new boolean[]{true, false, false, false}, 4);
        timeoutSession.openWageringWindowForDealtHand();
        for (int t = 1; t < MahjongWageringSession.WAGER_WINDOW_TIMEOUT_TICKS; t++) {
            assertTrue(timeoutSession.tickWindow().isEmpty());
        }
        List<Integer> timedOut = timeoutSession.tickWindow();
        assertEquals(Collections.singletonList(Integer.valueOf(0)), timedOut);
        WageringFoldDistribution timeoutDist = timeoutSession.foldSeat(0);
        assertTrue(timeoutDist.isMatchEnded());
        assertFalse(timeoutSession.isMatchActive());
    }

    @Test
    void testMultiplayerBenchmarkEnforcement() {
        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, true, false, false}, 4);
        assertEquals(WageringMode.MULTIPLAYER, session.getMode());
        session.openWageringWindowForDealtHand();

        // Mixed item types rejected even for first bettor in multiplayer
        assertFalse(session.submitBet(0, Arrays.asList(
            new WageringItemEntry("minecraft:diamond", 2),
            new WageringItemEntry("minecraft:gold_ingot", 3)
        )).isAccepted());

        // First bettor locks benchmark: minecraft:diamond x5
        assertTrue(session.submitBet(0, Collections.singletonList(
            new WageringItemEntry("minecraft:diamond", 5)
        )).isAccepted());
        assertEquals("minecraft:diamond", session.getBenchmarkItemId());
        assertEquals(5, session.getBenchmarkCount());

        // Second bettor with wrong item or wrong count rejected
        assertFalse(session.submitBet(1, Collections.singletonList(
            new WageringItemEntry("minecraft:emerald", 5)
        )).isAccepted());
        assertFalse(session.submitBet(1, Collections.singletonList(
            new WageringItemEntry("minecraft:diamond", 4)
        )).isAccepted());

        // Matching benchmark accepted (even across split stacks totaling 5)
        assertTrue(session.submitBet(1, Arrays.asList(
            new WageringItemEntry("minecraft:diamond", 2),
            new WageringItemEntry("minecraft:diamond", 3)
        )).isAccepted());
        assertFalse(session.isWindowActive());

        // Hand 2 must still match diamond x5
        session.openWageringWindowForDealtHand();
        assertFalse(session.submitBet(1, Collections.singletonList(
            new WageringItemEntry("minecraft:diamond", 10)
        )).isAccepted());
        assertTrue(session.submitBet(1, Collections.singletonList(
            new WageringItemEntry("minecraft:diamond", 5)
        )).isAccepted());
    }

    @Test
    void testMultiplayerFoldDistributionAiBurnAndRemainderConservation() {
        // Case A: 2 Humans + 2 AI -> Seat 1 folds with 10 diamonds; N = 1 + 2 = 3
        MahjongWageringSession s2h2ai = new MahjongWageringSession();
        s2h2ai.beginMatch(new boolean[]{true, true, false, false}, 4);
        s2h2ai.openWageringWindowForDealtHand();
        assertTrue(s2h2ai.submitBet(0, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))).isAccepted());
        assertTrue(s2h2ai.submitBet(1, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))).isAccepted());

        s2h2ai.openWageringWindowForDealtHand();
        WageringFoldDistribution dist = s2h2ai.foldSeat(1);
        assertFalse(dist.isMatchEnded());
        assertEquals(WageringMode.MULTIPLAYER, s2h2ai.getMode()); // NEVER switches to 2x!
        assertEquals(3, dist.getDivisorN());
        assertEquals(1, dist.getActiveHumanCount());
        assertEquals(2, dist.getAiCount());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 3)),
            dist.getHumanPayouts().get(Integer.valueOf(0)));
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6)),
            dist.getBurnedForAi());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 1)),
            dist.getRolledToPot());
        // Seat 0 still has 10 + shared carryover 1 = 11 in pot
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 11)),
            s2h2ai.getPotSummary());

        // If Seat 0 ALSO folds -> 0 humans left, remaining 11 confiscated & match ends
        WageringFoldDistribution dist2 = s2h2ai.foldSeat(0);
        assertTrue(dist2.isMatchEnded());
        assertFalse(s2h2ai.isMatchActive());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 11)), dist2.getConfiscatedPot());

        // Case B: 3 Humans + 1 AI -> Seat 2 folds with 8 emeralds; N = 2 + 1 = 3
        MahjongWageringSession s3h1ai = new MahjongWageringSession();
        s3h1ai.beginMatch(new boolean[]{true, true, true, false}, 4);
        s3h1ai.openWageringWindowForDealtHand();
        assertTrue(s3h1ai.submitBet(0, Collections.singletonList(new WageringItemEntry("minecraft:emerald", 8))).isAccepted());
        assertTrue(s3h1ai.submitBet(1, Collections.singletonList(new WageringItemEntry("minecraft:emerald", 8))).isAccepted());
        assertTrue(s3h1ai.submitBet(2, Collections.singletonList(new WageringItemEntry("minecraft:emerald", 8))).isAccepted());

        s3h1ai.openWageringWindowForDealtHand();
        WageringFoldDistribution dist3 = s3h1ai.foldSeat(2);
        assertEquals(3, dist3.getDivisorN());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:emerald", 2)),
            dist3.getHumanPayouts().get(Integer.valueOf(0)));
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:emerald", 2)),
            dist3.getHumanPayouts().get(Integer.valueOf(1)));
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:emerald", 2)),
            dist3.getBurnedForAi());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:emerald", 2)),
            dist3.getRolledToPot());
        // 2 + 2 + 2 + 2 = 8 conserved; pot now holds 8 + 8 + 2 = 18
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:emerald", 18)),
            s3h1ai.getPotSummary());
    }

    @Test
    void testMultiplayerForfeitWhenLastHumanRemainsWithZeroAi() {
        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, true, true, true}, 4);
        session.openWageringWindowForDealtHand();
        for (int s = 0; s < 4; s++) {
            assertTrue(session.submitBet(s, Collections.singletonList(new WageringItemEntry("minecraft:gold_ingot", 4))).isAccepted());
        }
        session.openWageringWindowForDealtHand();
        // Seat 1 folds -> N = 3 + 0 = 3 -> 1 to each of 0,2,3 + remainder 1 to pot (pot has 13)
        WageringFoldDistribution d1 = session.foldSeat(1);
        assertFalse(d1.isMatchEnded());
        // Seat 2 folds -> N = 2 + 0 = 2 -> 2 to each of 0,3 + remainder 0 to pot (pot has 9)
        WageringFoldDistribution d2 = session.foldSeat(2);
        assertFalse(d2.isMatchEnded());
        // Seat 3 folds -> N = 1 + 0 = 1 -> 4 to seat 0; Seat 0 is sole active human with 0 AI -> forfeit wins remaining 5!
        WageringFoldDistribution d3 = session.foldSeat(3);
        assertTrue(d3.isMatchEnded());
        assertEquals(0, d3.getForfeitWinnerSeat());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:gold_ingot", 5)),
            d3.getForfeitWinnerPayout());
        assertTrue(session.getPotSummary().isEmpty());
    }

    @Test
    void testDrawRolloverFoldedDisqualificationAndFinalWinnerTakeAll() {
        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, true, true, false}, 4);

        // Hand 1: all bet 10 diamonds -> Draw (Ryukyoku) rolls over!
        session.openWageringWindowForDealtHand();
        assertTrue(session.submitBet(0, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))).isAccepted());
        assertTrue(session.submitBet(1, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))).isAccepted());
        assertTrue(session.submitBet(2, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))).isAccepted());
        session.onHandDraw();
        assertEquals(1, session.getDrawRolloverCount());
        assertEquals(0, session.getCompletedAgariHands());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 30)), session.getPotSummary());

        // Hand 2: Seat 2 folds (10 diamonds split by N=3 -> 3 to S0, 3 to S1, 3 burned for AI, 1 to carryover)
        session.openWageringWindowForDealtHand();
        session.foldSeat(2);
        assertEquals(WageringSeatRole.HUMAN_FOLDED, session.getSeatRole(2));
        assertTrue(session.submitBet(0, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))).isAccepted());
        assertTrue(session.submitBet(1, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))).isAccepted());
        assertFalse(session.onHandAgari());

        // Hands 3, 4, 5 (Agari #2, #3, #4)
        for (int i = 0; i < 3; i++) {
            session.openWageringWindowForDealtHand();
            assertTrue(session.submitBet(0, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))).isAccepted());
            assertTrue(session.submitBet(1, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))).isAccepted());
            boolean done = session.onHandAgari();
            assertEquals(i == 2, done);
        }

        // Pot should hold: S0(50) + S1(50) + carryover(1) = 101 diamonds
        // Even if folded seat 2 has highest Mahjong points (50000), seat 2 is disqualified -> S1 (32000) wins all 101!
        WageringMatchSettlement res = session.settleMatch(new int[]{24000, 32000, 50000, 18000});
        assertEquals(WageringMatchSettlement.Outcome.MULTIPLAYER_WIN_ALL, res.getOutcome());
        assertEquals(1, res.getWinnerSeat());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 101)),
            res.getPayoutsBySeat().get(Integer.valueOf(1)));
        assertTrue(session.getPotSummary().isEmpty());
    }

    @Test
    void testAbsoluteTieRefundsOriginalContributions() {
        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, true, false, false}, 4);
        session.openWageringWindowForDealtHand();
        assertTrue(session.submitBet(0, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6))).isAccepted());
        assertTrue(session.submitBet(1, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6))).isAccepted());

        WageringMatchSettlement tieRes = session.settleMatch(new int[]{25000, 25000, 25000, 25000});
        assertEquals(WageringMatchSettlement.Outcome.TIE_REFUND, tieRes.getOutcome());
        assertEquals(-1, tieRes.getWinnerSeat());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6)),
            tieRes.getPayoutsBySeat().get(Integer.valueOf(0)));
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6)),
            tieRes.getPayoutsBySeat().get(Integer.valueOf(1)));
        assertTrue(session.getPotSummary().isEmpty());
    }

    @Test
    void testStackSplitBoundariesZeroLoss() {
        assertTrue(WageringStackSplitter.splitCountByMaxStack(0, 64).isEmpty());
        assertTrue(WageringStackSplitter.splitCountByMaxStack(-5, 64).isEmpty());
        assertEquals(Arrays.asList(64, 64), WageringStackSplitter.splitCountByMaxStack(128, 64));
        assertEquals(Arrays.asList(1, 1), WageringStackSplitter.splitCountByMaxStack(2, 1));
        assertEquals(Arrays.asList(16, 16), WageringStackSplitter.splitCountByMaxStack(32, 16));
        assertEquals(Arrays.asList(64, 64, 2), WageringStackSplitter.splitCountByMaxStack(130, 64));
        assertEquals(Arrays.asList(1, 1, 1, 1, 1), WageringStackSplitter.splitCountByMaxStack(5, 0));

        int[] totals = {1, 16, 63, 64, 65, 128, 255};
        int[] limits = {1, 16, 64};
        for (int t : totals) {
            for (int lim : limits) {
                List<Integer> parts = WageringStackSplitter.splitCountByMaxStack(t, lim);
                int sum = 0;
                for (Integer p : parts) {
                    assertTrue(p.intValue() >= 1 && p.intValue() <= lim);
                    sum += p.intValue();
                }
                assertEquals(t, sum);
            }
        }
    }

    @Test
    void testLoanWinOffsetPriorDebtAndNetProfit() {
        java.util.UUID p0 = new java.util.UUID(0L, 100L);
        WageringLoanLedger ledger = new WageringLoanLedger();
        // 历史欠款：4 颗钻石
        ledger.addDebt(p0, "minecraft:diamond", 4);

        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, false, false, false}, 1);
        session.openWageringWindowForDealtHand();
        // 本局混合投入：实物 3 钻石 + 贷款 7 钻石 = 总下注 10 钻石
        assertTrue(session.submitBetWithLoan(0,
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 3)),
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 7))
        ).isAccepted());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10)), session.getSeatEscrow(0));
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 7)), session.getSeatLoanEscrow(0));

        List<WageringItemEntry> matchLoans = session.drainSeatLoanEscrow(0);
        assertTrue(session.getSeatLoanEscrow(0).isEmpty());

        WageringMatchSettlement res = session.settleMatch(new int[]{35000, 22000, 22000, 21000});
        assertEquals(WageringMatchSettlement.Outcome.SOLO_WIN_DOUBLE, res.getOutcome());
        List<WageringItemEntry> gross = res.getPayoutsBySeat().get(Integer.valueOf(0));
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 20)), gross);

        // 赢 20 钻石：先抵本局贷款 7 -> 再抵历史欠款 4 -> 净盈利 9 钻石，且账本清零！
        WageringLoanLedger.WinOffsetResult offset = ledger.settleWinnerAndOffsetDebts(p0, gross, matchLoans);
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 7)), offset.getOffsetMatchLoans());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 4)), offset.getOffsetPriorDebts());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 9)), offset.getNetPayouts());
        assertTrue(offset.getUnpaidMatchLoans().isEmpty());
        assertFalse(ledger.hasAnyDebt(p0));
    }

    @Test
    void testLoanLossFoldAndIncrementalAutoRepayment() {
        java.util.UUID p0 = new java.util.UUID(0L, 200L);
        java.util.UUID p1 = new java.util.UUID(0L, 201L);
        WageringLoanLedger ledger = new WageringLoanLedger();

        // 多人局：P0 全额用贷款设定底注 (64 绿宝石)，P1 实物 32 + 贷款 32 跟注
        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, true, false, false}, 1);
        session.openWageringWindowForDealtHand();
        assertTrue(session.submitBetWithLoan(0,
            Collections.<WageringItemEntry>emptyList(),
            Collections.singletonList(new WageringItemEntry("minecraft:emerald", 64))
        ).isAccepted());
        assertEquals("minecraft:emerald", session.getBenchmarkItemId());
        assertEquals(64, session.getBenchmarkCount());

        // 若实物+贷款总额不等于标杆 64 则拒绝，恰好等于 64 则放行
        assertFalse(session.submitBetWithLoan(1,
            Collections.singletonList(new WageringItemEntry("minecraft:emerald", 30)),
            Collections.singletonList(new WageringItemEntry("minecraft:emerald", 32))
        ).isAccepted());
        assertTrue(session.submitBetWithLoan(1,
            Collections.singletonList(new WageringItemEntry("minecraft:emerald", 32)),
            Collections.singletonList(new WageringItemEntry("minecraft:emerald", 32))
        ).isAccepted());

        // P0 输给 P1：P0 的 64 绿宝石贷款计入持久化欠款账本
        List<WageringItemEntry> p0Loans = session.drainSeatLoanEscrow(0);
        List<WageringItemEntry> p1Loans = session.drainSeatLoanEscrow(1);
        WageringMatchSettlement res = session.settleMatch(new int[]{18000, 42000, 20000, 20000});
        assertEquals(WageringMatchSettlement.Outcome.MULTIPLAYER_WIN_ALL, res.getOutcome());
        assertEquals(1, res.getWinnerSeat());

        ledger.addDebts(p0, p0Loans);
        assertEquals(64, ledger.getDebt(p0, "minecraft:emerald"));
        WageringLoanLedger.WinOffsetResult p1Offset = ledger.settleWinnerAndOffsetDebts(
            p1, res.getPayoutsBySeat().get(Integer.valueOf(1)), p1Loans);
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:emerald", 96)), p1Offset.getNetPayouts());
        assertFalse(ledger.hasAnyDebt(p1));

        // 模拟玩家 P0 分多次获取绿宝石并自动追债扣除直至归零
        assertTrue(ledger.hasAnyDebt(p0));
        assertEquals(20, ledger.reclaimDebt(p0, "minecraft:emerald", 20));
        assertEquals(44, ledger.getDebt(p0, "minecraft:emerald"));
        assertEquals(30, ledger.reclaimDebt(p0, "minecraft:emerald", 30));
        assertEquals(14, ledger.getDebt(p0, "minecraft:emerald"));
        assertEquals(14, ledger.reclaimDebt(p0, "minecraft:emerald", 64));
        assertEquals(0, ledger.getDebt(p0, "minecraft:emerald"));
        assertFalse(ledger.hasAnyDebt(p0));
        assertFalse(ledger.hasAnyDebts());

        // 拆桌核销防刷：本局纯贷款下注若中途 reset()，贷款全部作废，绝不生成欠款或虚空物
        MahjongWageringSession breakSession = new MahjongWageringSession();
        breakSession.beginMatch(new boolean[]{true, false, false, false}, 4);
        breakSession.openWageringWindowForDealtHand();
        assertTrue(breakSession.submitBetWithLoan(0,
            Collections.<WageringItemEntry>emptyList(),
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 500))
        ).isAccepted());
        assertFalse(breakSession.getSeatLoanEscrow(0).isEmpty());
        breakSession.reset();
        assertTrue(breakSession.getSeatLoanEscrow(0).isEmpty());
        assertTrue(breakSession.getPotSummary().isEmpty());
        assertFalse(ledger.hasAnyDebts());
    }

    @Test
    void testLargeLoanAmountsAndSaturationNoOverflow() {
        java.util.UUID whale = new java.util.UUID(0L, 999L);
        WageringLoanLedger ledger = new WageringLoanLedger();

        // 放宽单次与累计上限：单次借贷 100,000 与 500,000,000，无 64/512 低封顶
        MahjongWageringSession big = new MahjongWageringSession();
        big.beginMatch(new boolean[]{true, false, false, false}, 1);
        big.openWageringWindowForDealtHand();
        assertTrue(big.submitBetWithLoan(0,
            Collections.<WageringItemEntry>emptyList(),
            Collections.singletonList(new WageringItemEntry("minecraft:gold_ingot", 100_000))
        ).isAccepted());

        ledger.addDebt(whale, "minecraft:gold_ingot", 500_000_000);
        assertEquals(500_000_000, ledger.getDebt(whale, "minecraft:gold_ingot"));
        ledger.addDebt(whale, "minecraft:gold_ingot", 500_000_000);
        assertEquals(WageringLoanLedger.MAX_SAFE_COUNT, ledger.getDebt(whale, "minecraft:gold_ingot"));
        ledger.addDebt(whale, "minecraft:gold_ingot", 999_999);
        assertEquals(WageringLoanLedger.MAX_SAFE_COUNT, ledger.getDebt(whale, "minecraft:gold_ingot"));

        // 单人 2x 超大额结算出奖亦采用饱和运算，绝不溢出为负数
        MahjongWageringSession overflowSolo = new MahjongWageringSession();
        overflowSolo.beginMatch(new boolean[]{true, false, false, false}, 1);
        overflowSolo.openWageringWindowForDealtHand();
        assertTrue(overflowSolo.submitBetWithLoan(0,
            Collections.<WageringItemEntry>emptyList(),
            Collections.singletonList(new WageringItemEntry("minecraft:iron_ingot", 700_000_000))
        ).isAccepted());
        WageringMatchSettlement satRes = overflowSolo.settleMatch(new int[]{40000, 20000, 20000, 20000});
        int doubled = satRes.getPayoutsBySeat().get(Integer.valueOf(0)).get(0).getCount();
        assertEquals(WageringLoanLedger.MAX_SAFE_COUNT, doubled);
        assertTrue(doubled > 0);
    }

    @Test
    void removalReturnsPreparationOnlyOnceAndLocksThroughRollover() {
        MahjongWageringSession session = new MahjongWageringSession();
        java.util.List<Integer> escrow = new java.util.ArrayList<Integer>(Arrays.asList(3, 7));
        assertFalse(session.blocksMining(false));
        assertEquals(Arrays.asList(3, 7), session.drainOnRemoval(escrow));
        assertTrue(session.drainOnRemoval(escrow).isEmpty());
        session.beginMatch(new boolean[]{true, false, false, false}, 4);
        session.openWageringWindowForDealtHand();
        assertTrue(session.submitBet(0, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 3))).isAccepted());
        session.onHandDraw();
        assertTrue(session.blocksMining(false));
        assertFalse(session.blocksMining(true));
        escrow.add(3);
        assertTrue(session.drainOnRemoval(escrow).isEmpty());
        assertTrue(escrow.isEmpty());
        assertTrue(session.abortMatch().getPayoutsBySeat().isEmpty());
        // An out-of-order removal may still see a physical stack after the ledger was closed.
        escrow.add(7);
        assertTrue(session.drainOnRemoval(escrow).isEmpty());
        assertTrue(escrow.isEmpty());
        session.reset();
        escrow.add(2);
        assertEquals(Collections.singletonList(2), session.drainOnRemoval(escrow));
    }

    @Test
    void testForceEndForfeitsEvenWithHighestScore() {
        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, false, false, false}, 4);
        session.openWageringWindowForDealtHand();
        assertTrue(session.submitBet(0, Collections.singletonList(
            new WageringItemEntry("minecraft:diamond", 10)
        )).isAccepted());
        assertFalse(session.isReadyForNaturalSettlement());

        // 中途哪怕误调 settleMatchIfCompleted 且玩家分最高，也绝不发放 2x或原样返还
        WageringMatchSettlement guardAbort = session.settleMatchIfCompleted(new int[]{40000, 20000, 20000, 20000});
        assertEquals(WageringMatchSettlement.Outcome.ABORTED_FORFEIT, guardAbort.getOutcome());
        assertFalse(session.isMatchActive());
        assertTrue(session.isAborted());
        assertTrue(guardAbort.getPayoutsBySeat().isEmpty());

        // 直接调用 abortMatch() 同样清空押注，且中止后不可再二次 settleMatch
        MahjongWageringSession abortDirect = new MahjongWageringSession();
        abortDirect.beginMatch(new boolean[]{true, false, false, false}, 4);
        abortDirect.openWageringWindowForDealtHand();
        assertTrue(abortDirect.submitBet(0, Arrays.asList(
            new WageringItemEntry("minecraft:emerald", 5),
            new WageringItemEntry("minecraft:gold_ingot", 12)
        )).isAccepted());
        WageringMatchSettlement abortRes = abortDirect.abortMatch();
        assertEquals(WageringMatchSettlement.Outcome.ABORTED_FORFEIT, abortRes.getOutcome());
        assertTrue(abortRes.getPayoutsBySeat().isEmpty());
        assertTrue(abortDirect.getPotSummary().isEmpty());
        WageringMatchSettlement postAbort = abortDirect.settleMatch(new int[]{50000, 10000, 10000, 10000});
        assertEquals(WageringMatchSettlement.Outcome.ABORTED_FORFEIT, postAbort.getOutcome());
        assertTrue(postAbort.getPayoutsBySeat().isEmpty());
    }

    @Test
    void testForceEndForfeitsRealAndVoidsMatchLoan() {
        java.util.UUID p0 = new java.util.UUID(0L, 501L);
        WageringLoanLedger ledger = new WageringLoanLedger();
        // 历史欠款应保留，不被本局强制结束清除或扩大
        ledger.addDebt(p0, "minecraft:diamond", 2);

        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, false, false, false}, 4);
        session.openWageringWindowForDealtHand();
        assertTrue(session.submitBetWithLoan(0,
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 3)),
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 10))
        ).isAccepted());

        WageringMatchSettlement abortRes = session.abortMatch();
        assertEquals(WageringMatchSettlement.Outcome.ABORTED_FORFEIT, abortRes.getOutcome());
        assertTrue(abortRes.getPayoutsBySeat().isEmpty());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 3)), abortRes.getDestroyedItems());
        assertTrue(session.getSeatRealEscrow(0).isEmpty());
        assertTrue(session.getSeatLoanEscrow(0).isEmpty());
        assertTrue(session.getPotSummary().isEmpty());
        assertEquals(2, ledger.getDebt(p0, "minecraft:diamond"));

        // 多人局：已弃注席位后续强制结束时绝不重复退还
        MahjongWageringSession mp = new MahjongWageringSession();
        mp.beginMatch(new boolean[]{true, true, true, false}, 4);
        mp.openWageringWindowForDealtHand();
        assertTrue(mp.submitBet(0, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 4))).isAccepted());
        assertTrue(mp.submitBet(1, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 4))).isAccepted());
        assertTrue(mp.submitBet(2, Collections.singletonList(new WageringItemEntry("minecraft:diamond", 4))).isAccepted());
        mp.foldSeat(2);
        WageringMatchSettlement mpAbort = mp.abortMatch();
        assertEquals(WageringMatchSettlement.Outcome.ABORTED_FORFEIT, mpAbort.getOutcome());
        assertTrue(mpAbort.getPayoutsBySeat().isEmpty());
        assertFalse(mpAbort.getPayoutsBySeat().containsKey(Integer.valueOf(2)));
    }

    @Test
    void testSoloNormalFinishTieWithAiRefundsOneXRealOnlyNeverDouble() {
        // 全员 1000 分（1P+3AI 四人均并列最高分）：正常完赛亦严禁发 2x，只按 1x 退还真实投入并核销本局贷款
        MahjongWageringSession allTie = new MahjongWageringSession();
        allTie.beginMatch(new boolean[]{true, false, false, false}, 1);
        allTie.openWageringWindowForDealtHand();
        assertTrue(allTie.submitBetWithLoan(0,
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6)),
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 14))
        ).isAccepted());
        assertTrue(allTie.onHandAgari());
        assertTrue(allTie.isReadyForNaturalSettlement());

        WageringMatchSettlement tieRes = allTie.settleMatchIfCompleted(new int[]{1000, 1000, 1000, 1000});
        assertEquals(WageringMatchSettlement.Outcome.TIE_REFUND, tieRes.getOutcome());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6)),
            tieRes.getPayoutsBySeat().get(Integer.valueOf(0)));
        assertTrue(allTie.getSeatLoanEscrow(0).isEmpty());
        assertTrue(allTie.getPotSummary().isEmpty());

        // 1P 与 1 名 AI 并列第一（[1500, 1500, 500, 500]）：同样禁止发 2x，只退 1x 真实物品
        MahjongWageringSession duoTie = new MahjongWageringSession();
        duoTie.beginMatch(new boolean[]{true, false, false, false}, 1);
        duoTie.openWageringWindowForDealtHand();
        assertTrue(duoTie.submitBet(0, Collections.singletonList(
            new WageringItemEntry("minecraft:emerald", 9)
        )).isAccepted());
        assertTrue(duoTie.onHandAgari());
        WageringMatchSettlement duoRes = duoTie.settleMatchIfCompleted(new int[]{1500, 1500, 500, 500});
        assertEquals(WageringMatchSettlement.Outcome.TIE_REFUND, duoRes.getOutcome());
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:emerald", 9)),
            duoRes.getPayoutsBySeat().get(Integer.valueOf(0)));

        // 两名 AI 并列最高分压过人类（[800, 1200, 1200, 800]）：应判人类失败没收，绝不可错判为 TIE_REFUND
        MahjongWageringSession aiTieLoss = new MahjongWageringSession();
        aiTieLoss.beginMatch(new boolean[]{true, false, false, false}, 1);
        aiTieLoss.openWageringWindowForDealtHand();
        assertTrue(aiTieLoss.submitBet(0, Collections.singletonList(
            new WageringItemEntry("minecraft:diamond", 8)
        )).isAccepted());
        assertTrue(aiTieLoss.onHandAgari());
        WageringMatchSettlement aiTieRes = aiTieLoss.settleMatchIfCompleted(new int[]{800, 1200, 1200, 800});
        assertEquals(WageringMatchSettlement.Outcome.SOLO_LOSS_CONFISCATED, aiTieRes.getOutcome());
        assertTrue(aiTieRes.getPayoutsBySeat().isEmpty());
    }

    @Test
    void testLoanPresetWhitelistRejectsArbitraryAndUnobtainableItems() {
        assertTrue(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId("minecraft:iron_ingot"));
        assertTrue(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId("minecraft:gold_ingot"));
        assertTrue(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId("minecraft:emerald"));
        assertTrue(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId("minecraft:diamond"));
        assertFalse(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId("minecraft:bedrock"));
        assertFalse(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId("minecraft:barrier"));
        assertFalse(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId("minecraft:netherite_block"));
        assertFalse(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId("minecraft:shulker_box"));
        assertFalse(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId(""));
        assertFalse(io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager.isPresetLoanItemId(null));
    }

    @Test
    void testMultiplayerFoldNeverMintsUnbackedLoanEntries() {
        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, true, false, false}, 4);
        session.openWageringWindowForDealtHand();
        assertTrue(session.submitBet(0, Collections.singletonList(
            new WageringItemEntry("minecraft:diamond", 64)
        )).isAccepted());
        // Seat 1 puts 0 real items and borrows 64 diamonds, then immediately folds.
        assertTrue(session.submitBetWithLoan(1,
            Collections.<WageringItemEntry>emptyList(),
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 64))
        ).isAccepted());

        WageringFoldDistribution dist = session.foldSeat(1);
        assertFalse(dist.isMatchEnded());
        assertTrue(dist.getHumanPayouts().get(Integer.valueOf(0)).isEmpty(),
            "Folded unbacked loan must never mint real items for other seats");
        assertTrue(dist.getRolledToPot().isEmpty(),
            "Folded unbacked loan must never mint real items into shared pot");
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 64)),
            session.getPotSummary());
    }

    @Test
    void testFourHumanForfeitPreFoldLoanSnapshotOffsetsWinnerLoan() {
        java.util.UUID p0 = new java.util.UUID(0L, 600L);
        WageringLoanLedger ledger = new WageringLoanLedger();
        MahjongWageringSession session = new MahjongWageringSession();
        session.beginMatch(new boolean[]{true, true, true, true}, 4);
        session.openWageringWindowForDealtHand();
        // Seat 0 puts 2 real + 6 loaned diamonds; seats 1..3 put 8 real diamonds each.
        assertTrue(session.submitBetWithLoan(0,
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 2)),
            Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6))
        ).isAccepted());
        for (int s = 1; s < 4; s++) {
            assertTrue(session.submitBet(s, Collections.singletonList(
                new WageringItemEntry("minecraft:diamond", 8)
            )).isAccepted());
        }
        session.openWageringWindowForDealtHand();
        assertFalse(session.foldSeat(1).isMatchEnded());
        assertFalse(session.foldSeat(2).isMatchEnded());
        // Snapshot seat 0 loan BEFORE final foldSeat(3) clears all loan escrows.
        List<WageringItemEntry> preFoldWinnerLoans = session.getSeatLoanEscrow(0);
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6)), preFoldWinnerLoans);

        WageringFoldDistribution d3 = session.foldSeat(3);
        assertTrue(d3.isMatchEnded());
        assertEquals(0, d3.getForfeitWinnerSeat());
        WageringLoanLedger.WinOffsetResult offset = ledger.settleWinnerAndOffsetDebts(
            p0, d3.getForfeitWinnerPayout(), preFoldWinnerLoans);
        assertEquals(Collections.singletonList(new WageringItemEntry("minecraft:diamond", 6)),
            offset.getOffsetMatchLoans());
        assertFalse(ledger.hasAnyDebt(p0));
    }
}
