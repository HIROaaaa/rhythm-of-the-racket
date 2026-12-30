package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static io.github.hiroaaaa.ballsports.card.CardRound.Action.CATCH;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.JUMP;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.SHOUT;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.UNO;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HoldemEquityPerfTest {

    @Test
    void zeroAllocPokerHandsMatchesReferenceEvaluatorAcross500RandomHands() {
        Random rng = new Random(20261226L);
        int[] deck = new int[52];
        for (int i = 0; i < 52; i++) deck[i] = i;
        int[] boardArr = new int[5];
        int[] seven = new int[7];
        int[] count = new int[15];

        for (int trial = 0; trial < 500; trial++) {
            for (int i = 0; i < 7; i++) {
                int j = i + rng.nextInt(52 - i);
                int tmp = deck[i];
                deck[i] = deck[j];
                deck[j] = tmp;
            }
            int boardLen = 3 + (trial % 3); // 3, 4, or 5 board cards
            List<Integer> hole = Arrays.asList(deck[0], deck[1]);
            List<Integer> board = new ArrayList<Integer>(boardLen);
            for (int i = 0; i < boardLen; i++) {
                boardArr[i] = deck[2 + i];
                board.add(Integer.valueOf(deck[2 + i]));
            }
            int ref = PokerHands.best(hole, board);
            int fast = PokerHands.bestInt(deck[0], deck[1], boardArr, boardLen, seven, count);
            assertEquals(ref, fast, "Mismatch on trial " + trial + " boardLen=" + boardLen);
        }
    }

    @Test
    void eightSeatTier4HoldemEquityCompletesFastWithoutSpiking() {
        List<Integer> hero = Arrays.asList(12, 25); // Pocket Aces
        List<Integer> board = Arrays.asList(0, 14, 28, 41, 7); // 5-card river board
        long t0 = System.nanoTime();
        double eq = HoldemEquity.sample(hero, board, 7, 0.25, 250, new Random(77L));
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;

        assertTrue(Double.isFinite(eq) && eq >= 0.0 && eq <= 1.0, "Equity must be in [0,1], got " + eq);
        assertTrue(elapsedMs < 300L, "Primitive HoldemEquity must finish well under 300ms, took " + elapsedMs + "ms");
    }

    @Test
    void unoJumpInCannotStealAnotherSeatsShoutImmunity() {
        CardRules rules = new CardRules();
        rules.selectGame(UNO);
        rules.resize(3);
        UnoRound round = new UnoRound(rules, new Random(99L), 0);
        round.turn = 0;
        round.price = 0;
        round.challengeTarget = -1;
        round.drawnIndex = -1;
        round.board.clear();
        round.board.add(5); // Red 5
        round.color = 0;
        // Seat 0 holds 2 cards and shouts UNO cleanly.
        round.hands.set(0, new ArrayList<Integer>(Arrays.asList(1, 2)));
        // Seat 1 holds exact matching Red 5 + 1 extra card (2 cards total) and did NOT shout.
        round.hands.set(1, new ArrayList<Integer>(Arrays.asList(5, 18)));
        round.hands.set(2, new ArrayList<Integer>(Arrays.asList(10, 11, 12)));

        assertTrue(round.act(0, SHOUT, 0));
        assertEquals(0, round.announcedSeat);

        // Seat 1 jumps in with Red 5 down to 1 card: must be vulnerable, NOT protected by Seat 0's shout!
        assertTrue(round.act(1, JUMP, 0));
        assertEquals(1, round.vulnerable, "Jump-in seat must not inherit another seat's UNO shout immunity");
        assertEquals(-1, round.announcedSeat);

        // Seat 2 catches Seat 1 cleanly (+2 penalty cards -> 3 cards).
        assertTrue(round.act(2, CATCH, 0));
        assertEquals(3, round.hands.get(1).size());
        assertEquals(-1, round.vulnerable);
    }
}
