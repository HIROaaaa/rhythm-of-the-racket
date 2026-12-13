package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.HeuristicAI;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class MahjongAuditTest {
    private static MahjongGame deal(MahjongRule rule) {
        MahjongGame game = new MahjongGame(rule);
        game.startRound(42L);
        play(game, PlayerAction.draw(0));
        for (int seat = 0; seat < 4; seat++) game.getHand(seat).clear();
        return game;
    }

    private static void play(MahjongGame game, PlayerAction action) {
        assertTrue(game.applyAction(action).isAccepted(), action.getType().name());
    }

    private static PlayerHand hand(MahjongGame game, int seat, int... tiles) {
        PlayerHand h = game.getHand(seat);
        h.clear();
        for (int tile : tiles) h.addClosedTile(tile);
        return h;
    }

    private static void checkHu(MahjongGame game, int seat) {
        assertFalse(game.isRiichi(seat));
        assertTrue(game.getLegalActionsForSeat(seat).stream().anyMatch(a -> a.getType() == ActionType.HU));
        assertEquals(ActionType.HU, new HeuristicAI().decideAction(game, seat, AIDifficulty.values()[0]).getType());
        play(game, PlayerAction.hu(seat));
    }

    @Test
    void silentRonCanAssignFourthCopyToSequenceForSanankou() {
        MahjongGame game = deal(new RiichiRule());
        hand(game, 1, 1,1,1,2,3,13,13,13,26,26,26,28,28);
        game.getHand(0).setDrawnTile(1);
        play(game, PlayerAction.discard(0, 1));
        assertTrue(game.getRule().evaluateWin(game, 1, 1, false, false, false, false)
            .getYakuNames().contains("三暗刻"));
        checkHu(game, 1);
    }

    @Test
    void silentTsumoOverridesFuritenAndDiscardChoice() {
        MahjongGame game = deal(new RiichiRule());
        hand(game, 0, 0,1,2,12,13,14,24,25,26,3,5,28,28).setDrawnTile(4);
        game.recordDiscardHistoryForTest(0, 4);
        assertTrue(game.isFuriten(0));
        checkHu(game, 0);
    }

    @Test
    void riichiAndSilentDiscardBothLeadToLegalPlay() {
        MahjongGame game = deal(new RiichiRule());
        hand(game, 0, 0,1,2,3,4,5,6,7,8,10,11,22,22).setDrawnTile(33);
        assertTrue(game.getLegalActionsForSeat(0).stream().anyMatch(a -> a.getType() == ActionType.RIICHI && a.getTile() == 33));
        play(game, PlayerAction.discard(0, 33));
        assertFalse(game.isTenpaiLocked(0));
        play(game, PlayerAction.draw(1));
        game.getHand(1).setDrawnTile(-1);
        game.getHand(1).setDrawnTile(12);
        hand(game, 2, 12,12);
        play(game, PlayerAction.discard(1, 12));
        play(game, PlayerAction.peng(2, 12));
        checkHu(game, 0);
        assertTrue(game.isRoundOver());
    }

    @Test
    void doubleRiichiAndIppatsuLastThroughFirstDraw() {
        MahjongGame game = deal(new RiichiRule());
        hand(game, 0, 0,1,2,3,4,5,6,7,8,10,11,22,22).setDrawnTile(33);
        play(game, PlayerAction.riichi(0, 33));
        for (int s = 1; s <= 3; s++) {
            play(game, PlayerAction.draw(s));
            game.getHand(s).setDrawnTile(-1);
            game.getHand(s).setDrawnTile(27 + s);
            play(game, PlayerAction.discard(s, 27 + s));
        }
        play(game, PlayerAction.draw(0));
        game.getHand(0).setDrawnTile(-1);
        game.getHand(0).setDrawnTile(12);
        assertTrue(game.isIppatsuEligible(0));
        assertTrue(game.getRule().evaluateWin(game, 0, 12, true, false, false, false)
            .getYakuNames().containsAll(Arrays.asList("两立直", "一发")));
        play(game, PlayerAction.discard(0, 12));
        assertFalse(game.isIppatsuEligible(0));
    }

    @Test
    void addedKongCommitsOnlyAfterRobWindow() {
        for (boolean rob : new boolean[]{false, true}) {
            MahjongGame game = deal(new RiichiRule());
            PlayerHand h = game.getHand(0);
            h.addMeld(new Meld(MeldType.PENG, Arrays.asList(12,12,12), 2, 12));
            h.setDrawnTile(12);
            hand(game, 1, 0,1,2,3,4,5,6,7,8,10,11,22,22);
            play(game, PlayerAction.jiaGang(0, 12));
            assertTrue(game.isWaitingForAction(1));
            assertEquals(12, h.getDrawnTile());
            assertEquals(MeldType.PENG, h.getMelds().get(0).getType());
            play(game, rob ? PlayerAction.hu(1) : PlayerAction.pass(1));
            assertEquals(rob ? MeldType.PENG : MeldType.JIA_GANG, h.getMelds().get(0).getType());
            assertEquals(-1, game.getPendingKongTile());
            assertEquals(rob ? 1 : 0, game.getRiver(0).size());
        }
    }

    @Test
    void mcrFourIdenticalTilesCanSupplyTwoPairs() {
        MahjongGame game = deal(new McrRule());
        hand(game, 1, 0,0,0,0,4,4,12,12,17,17,22,22,30);
        assertTrue(game.getRule().evaluateWin(game, 1, 30, false, false, false, false)
            .getYakuNames().containsAll(Arrays.asList("七对(24)", "四归一(2)")));
    }

    @Test
    void orphansRobConcealedKongOnlyInRiichi() {
        for (MahjongRule rule : Arrays.<MahjongRule>asList(new RiichiRule(), new McrRule())) {
            MahjongGame game = deal(rule);
            PlayerHand h = hand(game, 0, 0,0,0);
            h.setDrawnTile(0);
            hand(game, 1, 8,8,9,17,18,26,27,28,29,30,31,32,33);
            play(game, PlayerAction.anGang(0, 0));
            if (rule.supportsRiichi()) {
                assertTrue(game.isWaitRobAnGang());
                checkHu(game, 1);
                assertEquals(3, h.getClosedCount(0));
                assertEquals(0, h.getMeldCount());
            } else {
                assertFalse(game.isWaitRobAnGang());
                assertEquals(1, h.getMeldCount());
                assertTrue(h.isMenzen());
            }
        }
    }

    @Test
    void sevenHonorPairsAndMixedTripletsScoreWithoutRiichi() {
        MahjongGame game = deal(new RiichiRule());
        hand(game, 1, 27,27,28,28,29,29,30,30,31,31,32,32,33);
        assertTrue(game.getRule().evaluateWin(game, 1, 33, false, false, false, false)
            .getYakuNames().contains("字一色"));
        hand(game, 1, 1,1,1,10,10,10,19,19,0,1,2,29,29);
        assertTrue(game.getRule().evaluateWin(game, 1, 19, false, false, false, false)
            .getYakuNames().contains("三色同刻"));
    }

    @Test
    void lastVisibleCopyCountsOnlyPreviouslyExposedTiles() {
        MahjongGame game = deal(new McrRule());
        hand(game, 1, 0,1,2,3,4,5,6,7,8,10,11,22,22);
        assertFalse(game.getRule().evaluateWin(game, 1, 12, false, false, false, false)
            .getYakuNames().contains("和绝张(4)"));
        game.getHand(2).addMeld(new Meld(MeldType.PENG, Arrays.asList(12,12,12), 3, 12));
        game.getHand(0).setDrawnTile(12);
        play(game, PlayerAction.discard(0, 12));
        assertTrue(game.getRule().evaluateWin(game, 1, 12, false, false, false, false)
            .getYakuNames().contains("和绝张(4)"));
        assertFalse(game.getRule().evaluateWin(game, 1, 12, false, true, false, false)
            .getYakuNames().contains("和绝张(4)"));
    }

    @Test
    void mcrAllSequencesDoNotAlsoEarnNoHonors() {
        MahjongGame game = deal(new McrRule());
        hand(game, 1, 0,1,2,3,4,5,6,7,8,10,11,22,22);
        MahjongRule.WinEvaluation ev = game.getRule().evaluateWin(game, 1, 12, false, false, false, false);
        assertTrue(ev.getYakuNames().contains("平和(2)"));
        assertFalse(ev.getYakuNames().contains("无字(1)"));
    }

    @Test
    void fourthKongAllowsReplacementAndRonBeforeAbort() {
        for (boolean win : new boolean[]{true, false}) {
            MahjongGame game = deal(new RiichiRule());
            for (int s = 1; s < 4; s++) {
                int t = 30 + s;
                game.getHand(s).addMeld(new Meld(MeldType.AN_GANG, Arrays.asList(t,t,t,t), s, t));
            }
            PlayerHand h = hand(game, 0, 27,27,27);
            h.setDrawnTile(27);
            play(game, PlayerAction.anGang(0, 27));
            assertTrue(game.isLastDrawWasRinshan());
            assertTrue(h.getDrawnTile() >= 0);
            h.setDrawnTile(-1);
            h.setDrawnTile(12);
            for (int t : new int[]{0,1,2,3,4,5,10,11,22,22}) game.getHand(1).addClosedTile(t);
            play(game, PlayerAction.discard(0, 12));
            assertTrue(game.isWaitingForAction(1));
            play(game, win ? PlayerAction.hu(1) : PlayerAction.pass(1));
            assertTrue(game.isRoundOver());
            assertEquals(win ? 1 : 0, game.getResult().getWinRecords().size());
            if (!win) assertTrue(game.getResult().getReason().contains("四杠"));
        }
    }

    @Test
    void choosingChiOverRonStillCountsAsPassWhenAnotherSeatPongs() {
        MahjongGame game = deal(new RiichiRule());
        hand(game, 1, 0,1,2,3,4,5,6,7,8,10,11,22,22);
        hand(game, 2, 12,12);
        game.getHand(0).setDrawnTile(12);
        play(game, PlayerAction.discard(0, 12));
        assertTrue(game.canHuOnLastDiscard(1));
        play(game, PlayerAction.chi(1, 12, Arrays.asList(10,11,12)));
        play(game, PlayerAction.peng(2, 12));
        assertTrue(game.isSameTurnFuriten(1));
    }
}
