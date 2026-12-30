package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static io.github.hiroaaaa.ballsports.card.CardRules.Game.ELEVEN_POINTS;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.DOUBLE;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.FIVE;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.THRESHOLD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ElevenStrategyPerfTest {

    @Test
    void worstCaseElevenPointDecisionCompletesWithinBoundedTime() {
        CardRules rules = new CardRules();
        rules.selectGame(ELEVEN_POINTS);
        rules.resize(4);
        // Enable DOUBLE (option 0 -> action 3) and bump THRESHOLD (option 3 -> action 20) from 8 to 10.
        rules.cycle(3);
        while (rules.value(THRESHOLD) != 10) {
            rules.cycle(20);
        }
        assertEquals(1, rules.value(DOUBLE));
        assertEquals(1, rules.value(FIVE));
        assertEquals(10, rules.value(THRESHOLD));

        CardRound.View view = new CardRound.View();
        view.turn = 1;
        // Single face-card (0.5 pt = 1 half-point) against dealer hidden hole card.
        view.hands = new int[][]{{-1}, {9}, {-1}, {-1}};
        view.paid = new int[]{0, 1, 1, 1};
        view.points = 1;
        view.mask = (1 << CardRound.Action.HIT.ordinal())
                | (1 << CardRound.Action.STAND.ordinal())
                | (1 << CardRound.Action.DOUBLE_DOWN.ordinal());

        long t0 = System.nanoTime();
        CardRound.Action action = new ElevenStrategy(rules, view).best();
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;

        assertNotNull(action);
        assertTrue(action == CardRound.Action.HIT
                        || action == CardRound.Action.STAND
                        || action == CardRound.Action.DOUBLE_DOWN,
                "Expected legal Eleven-Point action, got " + action);
        assertTrue(elapsedMs < 250L,
                "Memoized ElevenStrategy must finish well under 250ms, took " + elapsedMs + "ms");

        // Also exercise CardAi tiers 3 & 4 through ElevenStrategy path for both player and banker.
        long t1 = System.nanoTime();
        for (int tier = 3; tier <= 4; tier++) {
            assertNotNull(new CardAi(rules, view, tier, new Random(42L + tier)).decide());
        }
        view.turn = 0;
        view.hands = new int[][]{{9}, {9, 10}, {8, 9}, {10}};
        view.paid = new int[]{0, 1, 1, 1};
        view.points = 1;
        view.mask = (1 << CardRound.Action.HIT.ordinal()) | (1 << CardRound.Action.STAND.ordinal());
        assertNotNull(new ElevenStrategy(rules, view).best());
        long totalMs = (System.nanoTime() - t1) / 1_000_000L;
        assertTrue(totalMs < 250L, "Banker + tier 3/4 ElevenStrategy took " + totalMs + "ms");
    }
}
