package io.github.hiroaaaa.ballsports.xiangqi;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiAi;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XiangqiAiGradientTest {

    @Test
    void fiveTiersHaveStrictlyDistinctSearchParametersIncludingLunaticVsGodlike() {
        MaidPingPongDifficulty[] tiers = MaidPingPongDifficulty.values();
        assertEquals(5, tiers.length);

        for (int i = 1; i < tiers.length; i++) {
            assertTrue(XiangqiAi.maxDepthFor(tiers[i]) > XiangqiAi.maxDepthFor(tiers[i - 1]),
                    "Depth must strictly increase from " + tiers[i - 1] + " to " + tiers[i]);
            assertTrue(XiangqiAi.maxNodesFor(tiers[i]) > XiangqiAi.maxNodesFor(tiers[i - 1]),
                    "Node budget must strictly increase from " + tiers[i - 1] + " to " + tiers[i]);
        }

        // Explicitly confirm LUNATIC vs GODLIKE no longer collapse.
        assertEquals(4, XiangqiAi.maxDepthFor(MaidPingPongDifficulty.LUNATIC));
        assertEquals(5, XiangqiAi.maxDepthFor(MaidPingPongDifficulty.GODLIKE));
        assertTrue(XiangqiAi.quiescenceDepthFor(MaidPingPongDifficulty.GODLIKE)
                > XiangqiAi.quiescenceDepthFor(MaidPingPongDifficulty.LUNATIC));
        assertFalse(XiangqiAi.usesCheckExtension(MaidPingPongDifficulty.LUNATIC));
        assertTrue(XiangqiAi.usesCheckExtension(MaidPingPongDifficulty.GODLIKE));
    }

    @Test
    void higherTiersOutscoreLowerTiersInDeterministicHeadToHeadMatches() {
        int hardVsEasyScore = playMiniMatch(MaidPingPongDifficulty.HARD, MaidPingPongDifficulty.EASY, 12, 20260311L);
        int godlikeVsNormalScore = playMiniMatch(MaidPingPongDifficulty.GODLIKE, MaidPingPongDifficulty.NORMAL, 10, 20260322L);
        System.out.printf("XIANGQI_GRADIENT: HARD_vs_EASY_pts=%d/24 GODLIKE_vs_NORMAL_pts=%d/20%n",
                hardVsEasyScore, godlikeVsNormalScore);

        // 2 pts per win, 1 pt per draw; higher tier must convincingly outscore lower tier (> 65%).
        assertTrue(hardVsEasyScore >= 16, "Expected HARD to dominate EASY (>=16/24), got " + hardVsEasyScore);
        assertTrue(godlikeVsNormalScore >= 13, "Expected GODLIKE to dominate NORMAL (>=13/20), got " + godlikeVsNormalScore);
    }

    private static int playMiniMatch(MaidPingPongDifficulty strong, MaidPingPongDifficulty weak, int games, long seed) {
        Random rng = new Random(seed);
        XiangqiRules rules = new XiangqiRules();
        rules.setNaturalLimitEnabled(true);
        rules.setNaturalLimitMoves(60);
        int strongPoints = 0;

        for (int g = 0; g < games; g++) {
            boolean strongIsRed = (g % 2 == 0);
            XiangqiBoard b = new XiangqiBoard();
            b.resetStandard();
            int plies = 0;
            while (b.isOngoing() && plies < 120) {
                boolean redTurn = b.turn() == XiangqiSide.RED;
                MaidPingPongDifficulty tier = (redTurn == strongIsRed) ? strong : weak;
                XiangqiAi.SearchResult res = XiangqiAi.search(b, tier, rng);
                assertNotNull(res);
                assertTrue(res.elapsedMs < 200L, "Move exceeded latency cap: " + res.elapsedMs + "ms");
                b.applyMove(res.fromCol, res.fromRow, res.toCol, res.toRow, res.goodMove, rules);
                plies++;
            }
            XiangqiBoard.Status st = b.status();
            if ((strongIsRed && st == XiangqiBoard.Status.RED_WIN)
                    || (!strongIsRed && st == XiangqiBoard.Status.BLACK_WIN)) {
                strongPoints += 2;
            } else if (st == XiangqiBoard.Status.DRAW || st == XiangqiBoard.Status.ONGOING) {
                strongPoints += 1;
            }
        }
        return strongPoints;
    }
}
