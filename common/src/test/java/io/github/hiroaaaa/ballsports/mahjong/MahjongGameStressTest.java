package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.ai.AIDifficulty;
import io.github.hiroaaaa.ballsports.mahjong.core.ai.HeuristicAI;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GameResult;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.HongKongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.McrRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.RiichiRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.rules.SichuanRule;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 1200 局无头压测套件：每套规则各 300 局（4 AI 自对弈），
 * 逐回合断言牌张守恒、防死锁（<=350步）、零和分值守恒与零异常。
 */
class MahjongGameStressTest {

    private static final int GAMES_PER_RULE = 300;
    private static final int MAX_STEPS_PER_GAME = 350;

    @Test
    void testSichuanBloodbathBatch() {
        runBatch(new SichuanRule(), 10000L);
    }

    @Test
    void testRiichiBatch() {
        runBatch(new RiichiRule(), 20000L);
    }

    @Test
    void testMcrBatch() {
        runBatch(new McrRule(), 30000L);
    }

    @Test
    void testHongKongBatch() {
        runBatch(new HongKongRule(), 40000L);
    }

    private void runBatch(MahjongRule rule, long seedBase) {
        HeuristicAI ai = new HeuristicAI();
        AIDifficulty[] seatsDiff = {
            AIDifficulty.CASUAL,
            AIDifficulty.NORMAL,
            AIDifficulty.HARD,
            AIDifficulty.GODLIKE
        };

        int agariGames = 0;
        int ryukyokuGames = 0;
        int totalWinRecords = 0;
        long totalSteps = 0;
        long startNanos = System.nanoTime();

        for (int g = 0; g < GAMES_PER_RULE; g++) {
            MahjongGame game = new MahjongGame(rule);
            Random rng = new Random(seedBase + g);
            game.startRound(rng, g % 4, 27 + (g / 4) % 4, 0);

            int initialTotalScore = 4 * rule.getInitialScore();
            assertTileConservation(game, rule.getTotalTileCount());

            int steps = 0;
            while (!game.isRoundOver()) {
                assertTrue(steps <= MAX_STEPS_PER_GAME,
                    rule.getRuleId() + " game #" + g + " exceeded " + MAX_STEPS_PER_GAME + " steps (deadlock!)");

                GamePhase phase = game.getPhase();
                if (phase == GamePhase.EXCHANGE || phase == GamePhase.LACK_SELECTION) {
                    for (int s = 0; s < 4; s++) {
                        if (!game.getLegalActionsForSeat(s).isEmpty()) {
                            PlayerAction act = ai.decideAction(game, s, seatsDiff[s]);
                            MahjongGame.ActionResult res = game.applyAction(act);
                            assertTrue(res.isAccepted(),
                                rule.getRuleId() + " rejected action: " + res.getError());
                            assertTileConservation(game, rule.getTotalTileCount());
                            steps++;
                        }
                    }
                } else if (phase == GamePhase.WAIT_ACTION) {
                    for (int s = 0; s < 4; s++) {
                        if (game.isWaitingForAction(s)) {
                            PlayerAction act = ai.decideAction(game, s, seatsDiff[s]);
                            MahjongGame.ActionResult res = game.applyAction(act);
                            assertTrue(res.isAccepted(),
                                rule.getRuleId() + " wait rejected: " + res.getError());
                            assertTileConservation(game, rule.getTotalTileCount());
                            steps++;
                            if (game.getPhase() != GamePhase.WAIT_ACTION) {
                                break;
                            }
                        }
                    }
                } else {
                    int seat = game.getCurrentSeat();
                    PlayerAction act = ai.decideAction(game, seat, seatsDiff[seat]);
                    MahjongGame.ActionResult res = game.applyAction(act);
                    assertTrue(res.isAccepted(),
                        rule.getRuleId() + " turn rejected " + act + ": " + res.getError());
                    assertTileConservation(game, rule.getTotalTileCount());
                    steps++;
                }
            }

            totalSteps += steps;
            GameResult result = game.getResult();
            assertNotNull(result, "GameResult must not be null at round end");
            if (result.getEndPhase() == GamePhase.AGARI) {
                agariGames++;
            } else {
                ryukyokuGames++;
            }
            totalWinRecords += result.getWinRecords().size();

            // 严格零和分值校验（含立直供托）
            int finalTotal = game.getPot();
            for (int s = 0; s < 4; s++) {
                finalTotal += game.getScore(s);
            }
            assertEquals(initialTotalScore, finalTotal,
                rule.getRuleId() + " game #" + g + " broke zero-sum score conservation!");
            assertTileConservation(game, rule.getTotalTileCount());
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        double avgMs = elapsedMs / (double) GAMES_PER_RULE;
        System.out.printf(
            "[STRESS %s] games=%d agari=%d ryukyoku=%d totalWins=%d avgSteps=%.1f totalMs=%d avgMs=%.3f%n",
            rule.getRuleId(), GAMES_PER_RULE, agariGames, ryukyokuGames,
            totalWinRecords, totalSteps / (double) GAMES_PER_RULE, elapsedMs, avgMs);
    }

    private static void assertTileConservation(MahjongGame game, int expectedTotal) {
        int remaining = game.getRemainingWallTiles();
        int playerClosed = game.getTotalPlayerClosedTiles();
        int melds = game.getTotalMeldTiles();
        int discards = game.getTotalDiscardTiles();
        int flowers = game.getTotalFlowerTiles();
        int actual = remaining + playerClosed + melds + discards + flowers;
        assertEquals(expectedTotal, actual,
            String.format("Tile conservation broken! wall=%d closed=%d meld=%d river=%d flower=%d sum=%d expected=%d",
                remaining, playerClosed, melds, discards, flowers, actual, expectedTotal));
    }
}
