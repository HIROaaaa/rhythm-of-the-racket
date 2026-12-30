package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.HeuristicAI;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MahjongAiDefenseAndSujiTest {

    private static void setHand(PlayerHand hand, int drawnTile, int... closed13) {
        hand.clear();
        for (int t : closed13) {
            hand.addClosedTile(t);
        }
        hand.setDrawnTile(drawnTile);
    }

    @Test
    void halfSujiAndHighEndSujiAreEvaluatedWithoutCrossSuitWrap() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(101L);
        game.setRiichiForTest(1, true);

        // Opponent 1 discarded 1-man (0) and 4-pin (12).
        game.recordDiscardHistoryForTest(1, 0);  // 1-man
        game.recordDiscardHistoryForTest(1, 12); // 4-pin

        // 4-man (3) has ONLY 1-man discarded (7-man NOT discarded) -> half-suji (1), NEVER full suji (2)!
        assertEquals(1, HeuristicAI.evaluateSujiStatus(game, 0, 3));
        assertFalse(HeuristicAI.isFullSujiSafe(game, 0, 3));

        // 1-pin (9) and 7-pin (15) are BOTH full suji via 4-pin (12), without wrapping across suits!
        assertEquals(2, HeuristicAI.evaluateSujiStatus(game, 0, 9));
        assertTrue(HeuristicAI.isFullSujiSafe(game, 0, 9));
        assertEquals(2, HeuristicAI.evaluateSujiStatus(game, 0, 15));
        assertTrue(HeuristicAI.isFullSujiSafe(game, 0, 15));

        // 7-man (6) has neither 4-man nor any valid suji -> non-suji (0), must NOT read 1-pin (9) across suit boundary!
        assertEquals(0, HeuristicAI.evaluateSujiStatus(game, 0, 6));
        assertFalse(HeuristicAI.isFullSujiSafe(game, 0, 6));

        // Once 7-man (6) is also discarded, 4-man (3) becomes true full suji (2).
        game.recordDiscardHistoryForTest(1, 6);
        assertEquals(2, HeuristicAI.evaluateSujiStatus(game, 0, 3));
        assertTrue(HeuristicAI.isFullSujiSafe(game, 0, 3));
    }

    @Test
    void godlikeFoldsWithSafeGenbutsuAgainstDangerousRiichiWhileCasualPushes() {
        MahjongGame game = new MahjongGame(new RiichiRule());
        game.startRound(202L);
        assertTrue(game.applyAction(PlayerAction.draw(0)).isAccepted());

        // Seat 1 & Seat 2 are both in Riichi and have both discarded 1-man (0), making 1-man 100% genbutsu.
        game.setRiichiForTest(1, true);
        game.setRiichiForTest(2, true);
        game.recordDiscardHistoryForTest(1, 0);
        game.recordDiscardHistoryForTest(2, 0);

        // Seat 0 holds a 1-shanten hand where 1-man (0) is part of a 1-2-3 man meld (breaking it drops shanten 1 -> 2),
        // while 5-sou (22) is an isolated dangerous middle tile (discarding 5-sou keeps 1-shanten!).
        // Hand: 123m (0,1,2), 456p (12,13,14), 23p (10,11), 67s (23,24), 99s (26,26), East (27), drawn 5s (22) -> wait:
        // Use 123m(0,1,2) + 456m(3,4,5) + 23p(10,11) + 78s(24,25) + 99s(26,26) + 27(East) + 22(5s) ->
        // Actually put 5s(22) as isolated useless tile and 1m(0) inside completed 123m so discarding 1m worsens shanten!
        setHand(game.getHand(0), 22,
                0, 1, 2,      // 1-2-3m (discarding 0 breaks meld -> shanten rises!)
                3, 4, 5,      // 4-5-6m
                10, 11,       // 2-3p taatsu
                24, 25,       // 7-8s taatsu
                26, 26,       // 9-9s pair
                19            // 2s isolated
        );

        HeuristicAI ai = new HeuristicAI();
        PlayerAction casualAct = ai.decideAction(game, 0, AIDifficulty.CASUAL);
        PlayerAction godlikeAct = ai.decideAction(game, 0, AIDifficulty.GODLIKE);

        assertEquals(ActionType.DISCARD, casualAct.getType());
        assertEquals(ActionType.DISCARD, godlikeAct.getType());

        // CASUAL does not fold: keeps completed 1-2-3m and cuts isolated tile (19 or 22).
        assertTrue(casualAct.getTile() != 0,
                "CASUAL should push efficiency instead of breaking 123m to discard genbutsu 1m, got " + casualAct.getTile());
        // GODLIKE folds (betaori) against double Riichi at 1-shanten, cutting 100% safe genbutsu 1m (0)!
        assertEquals(0, godlikeAct.getTile(),
                "GODLIKE must fold with 100% safe genbutsu 1m (0) instead of dealing into double Riichi");
    }
}
