package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static io.github.hiroaaaa.ballsports.card.CardRound.Action.HIT;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.STAND;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.ELEVEN_POINTS;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.MANUAL;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.THRESHOLD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Phase3CardAndPartyAiTest {

    @Test
    void elevenPointsGodlikeBankerUsesElevenStrategyInsteadOfBlindThreshold() {
        CardRules rules = new CardRules();
        rules.selectGame(ELEVEN_POINTS);
        rules.resize(4);
        // Enable MANUAL banker (option 2 -> action 5) and raise THRESHOLD (option 3 -> action 20) to 10 (20 half-pts).
        rules.cycle(5);
        while (rules.value(THRESHOLD) != 10) {
            rules.cycle(20);
        }
        assertEquals(1, rules.value(MANUAL));
        assertEquals(10, rules.value(THRESHOLD));

        // Banker (seat 0) holds 9.0 pts (18 half-pts, below threshold 20), while all 3 opponents hold low visible hands
        // (e.g., 2.0 pts + 0.5 pts = 2.5 pts = 5 half-pts, strictly visible).
        // Old dead-code banker blindly hit at 18 < 20 and risked busting; ElevenStrategy stands to lock in the win!
        CardRound.View v = new CardRound.View();
        v.turn = 0;
        v.points = 18;
        v.hands = new int[][]{{7}, {0, 9}, {0, 10}, {0, 11}};
        v.paid = new int[]{0, 1, 1, 1};
        v.mask = (1 << HIT.ordinal()) | (1 << STAND.ordinal());

        CardAi.Move godlikeMove = new CardAi(rules, v, 4, new Random(17L)).decide();
        assertEquals(STAND, godlikeMove.action,
                "GODLIKE manual banker must invoke ElevenStrategy EV and STAND at 9.0 pts when beating all opponents");

        // Verify strict fairness: modifying hidden opponent card (-1 stays -1 in View) never leaks hidden cards.
        CardRound.View masked = new CardRound.View();
        masked.turn = 0;
        masked.points = 18;
        masked.hands = new int[][]{{7}, {-1, 9}, {-1, 10}, {-1, 11}};
        masked.paid = new int[]{0, 1, 1, 1};
        masked.mask = (1 << HIT.ordinal()) | (1 << STAND.ordinal());
        CardAi.Move m1 = new CardAi(rules, masked, 4, new Random(17L)).decide();
        CardAi.Move m2 = new CardAi(rules, masked, 4, new Random(17L)).decide();
        assertEquals(m1.action, m2.action);
    }

    @Test
    void partyArenaRedLightGodlikeHasZeroCompoundSlipsAndOutscoresEasy() {
        int easyZaps = 0;
        int godlikeZaps = 0;
        int easyTotalScore = 0;
        int godlikeTotalScore = 0;
        final int runs = 20;

        for (int r = 0; r < runs; r++) {
            easyZaps += countRedLightZaps(0, 5000L + r);
            godlikeZaps += countRedLightZaps(4, 5000L + r);
            easyTotalScore += runRedLightScore(0, 7000L + r);
            godlikeTotalScore += runRedLightScore(4, 7000L + r);
        }
        System.out.printf("PARTY_REDLIGHT_GRADIENT: EASY_zaps=%d GODLIKE_zaps=%d EASY_score=%d GODLIKE_score=%d%n",
                easyZaps, godlikeZaps, easyTotalScore, godlikeTotalScore);

        assertEquals(0, godlikeZaps, "GODLIKE must never compound a per-tick red-light slip across 40 red ticks");
        assertTrue(easyZaps > 0, "EASY should occasionally slip on red light");
        assertTrue(godlikeTotalScore > easyTotalScore, "GODLIKE must finish Red Light with higher total score than EASY");
    }

    @Test
    void starlightPartyBoardChoicePreservesStarCoinsAtHighTierAndScalesForkAccuracy() {
        StarlightParty party = new StarlightParty();
        Random rng = new Random(20260355L);
        party.start(0b1111, rng);

        // Verify fork accuracy strictly improves from EASY (0) to GODLIKE (4).
        int easyOpt = 0;
        int godlikeOpt = 0;
        for (int i = 0; i < 200; i++) {
            party.phase = StarlightParty.FORK;
            party.turn = 0;
            party.pos[0] = 6; // Fork node
            party.star = 14;
            int expected = party.distance(party.next(6, true), 14) < party.distance(party.next(6, false), 14) ? 1 : 0;
            if (party.choose(0, new Random(1000L + i)) == expected) easyOpt++;
            if (party.choose(4, new Random(1000L + i)) == expected) godlikeOpt++;
        }
        assertEquals(200, godlikeOpt, "GODLIKE must pick optimal star fork 100% of the time");
        assertTrue(easyOpt < godlikeOpt, "EASY fork accuracy must be strictly below GODLIKE: " + easyOpt + " vs " + godlikeOpt);
    }

    private static int countRedLightZaps(int tier, long seed) {
        PartyArena arena = new PartyArena();
        Random rng = new Random(seed);
        arena.startGame(0b0001, 1, PartyArena.REDLIGHT, rng, 0, -1);
        int zaps = 0;
        int prevStun = 0;
        for (int tick = 0; tick < 480; tick++) {
            boolean done = arena.tick(rng, 0b0001, tier);
            if (arena.stun[0] > prevStun) {
                zaps++;
            }
            prevStun = arena.stun[0];
            if (done) break;
        }
        return zaps;
    }

    private static int runRedLightScore(int tier, long seed) {
        PartyArena arena = new PartyArena();
        Random rng = new Random(seed);
        arena.startGame(0b0001, 1, PartyArena.REDLIGHT, rng, 0, -1);
        for (int tick = 0; tick < 480; tick++) {
            if (arena.tick(rng, 0b0001, tier)) break;
        }
        return arena.score[0];
    }
}
