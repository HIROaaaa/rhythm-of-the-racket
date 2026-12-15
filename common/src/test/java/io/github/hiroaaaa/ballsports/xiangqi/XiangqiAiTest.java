package io.github.hiroaaaa.ballsports.xiangqi;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.xiangqi.ai.XiangqiAi;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPieceType;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class XiangqiAiTest {

    @Test
    void allFiveTiersOutputStrictlyLegalMovesWithinBudget() {
        XiangqiBoard board = new XiangqiBoard();
        board.resetStandard();
        Random rng = new Random(12345L);

        for (MaidPingPongDifficulty tier : MaidPingPongDifficulty.values()) {
            XiangqiAi.SearchResult res = XiangqiAi.search(board, tier, rng);
            assertNotNull(res, "Search failed for tier " + tier);
            assertTrue(board.isLegalMove(res.fromCol, res.fromRow, res.toCol, res.toRow),
                    "Illegal move returned by tier " + tier);
            assertTrue(res.elapsedMs <= 200L, "Search time excessive for tier " + tier + ": " + res.elapsedMs);
        }
    }

    @Test
    void higherTiersFindCheckmateInOneAndEscapeMateThreat() {
        XiangqiBoard mateInOne = new XiangqiBoard();
        mateInOne.clear();
        mateInOne.setPiece(3, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        mateInOne.setPiece(4, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        mateInOne.setPiece(0, 8, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        mateInOne.setPiece(1, 7, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        mateInOne.setTurn(XiangqiSide.RED);
        mateInOne.recomputeHash();

        Random rng = new Random(77L);
        for (MaidPingPongDifficulty tier : new MaidPingPongDifficulty[]{
                MaidPingPongDifficulty.NORMAL,
                MaidPingPongDifficulty.HARD,
                MaidPingPongDifficulty.LUNATIC,
                MaidPingPongDifficulty.GODLIKE
        }) {
            XiangqiBoard copy = mateInOne.copy();
            XiangqiAi.SearchResult res = XiangqiAi.search(copy, tier, rng);
            assertNotNull(res);
            copy.applyMove(res.fromCol, res.fromRow, res.toCol, res.toRow, res.goodMove, new XiangqiRules());
            assertEquals(XiangqiBoard.Status.RED_WIN, copy.status(), "Tier " + tier + " missed mate in 1");
        }

        // Also verify HARD/LUNATIC/GODLIKE find defensive move to survive opponent mate-in-1
        // Black General at (3,9) threatened with Red Chariot checkmate at (1,9) guarded by (0,8);
        // Red General is at (5,0) so Black Chariot (1,3) cannot mate Red, and only capturing (1,7) stops mate.
        XiangqiBoard defend = new XiangqiBoard();
        defend.clear();
        defend.setPiece(5, 0, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.GENERAL));
        defend.setPiece(3, 9, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.GENERAL));
        defend.setPiece(0, 8, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        defend.setPiece(1, 7, XiangqiPiece.of(XiangqiSide.RED, XiangqiPieceType.CHARIOT));
        defend.setPiece(1, 3, XiangqiPiece.of(XiangqiSide.BLACK, XiangqiPieceType.CHARIOT));
        defend.setTurn(XiangqiSide.BLACK);
        defend.recomputeHash();

        for (MaidPingPongDifficulty tier : new MaidPingPongDifficulty[]{
                MaidPingPongDifficulty.HARD,
                MaidPingPongDifficulty.LUNATIC,
                MaidPingPongDifficulty.GODLIKE
        }) {
            XiangqiBoard copy = defend.copy();
            XiangqiAi.SearchResult res = XiangqiAi.search(copy, tier, rng);
            assertNotNull(res);
            copy.applyMove(res.fromCol, res.fromRow, res.toCol, res.toRow, res.goodMove, new XiangqiRules());
            // Next Red move should NOT immediately checkmate Black (e.g. Black captured Chariot at (1,7))
            assertTrue(copy.isOngoing());
            XiangqiAi.SearchResult redFollowup = XiangqiAi.search(copy, MaidPingPongDifficulty.GODLIKE, rng);
            assertNotNull(redFollowup);
            copy.applyMove(redFollowup.fromCol, redFollowup.fromRow, redFollowup.toCol, redFollowup.toRow, false, new XiangqiRules());
            assertTrue(copy.isOngoing(), "Tier " + tier + " failed to neutralize mate threat");
        }
    }

    @Test
    void hundredGameFastSelfPlayZeroExceptionsAndZeroInfiniteLoops() {
        Random rng = new Random(20260405L);
        XiangqiRules rules = new XiangqiRules();
        rules.setNaturalLimitEnabled(true);
        rules.setNaturalLimitMoves(80);

        // Warmup JIT
        XiangqiBoard warmup = new XiangqiBoard();
        warmup.resetStandard();
        XiangqiAi.search(warmup, MaidPingPongDifficulty.GODLIKE, rng);

        int completedGames = 0;
        int totalMoves = 0;
        long totalMs = 0L;
        long maxSingleMoveMs = 0L;
        MaidPingPongDifficulty[] tiers = MaidPingPongDifficulty.values();

        for (int game = 0; game < 100; game++) {
            XiangqiBoard b = new XiangqiBoard();
            b.resetStandard();
            MaidPingPongDifficulty redTier = tiers[game % tiers.length];
            MaidPingPongDifficulty blackTier = tiers[(game + 1) % tiers.length];
            int plies = 0;
            while (b.isOngoing() && plies < 160) {
                MaidPingPongDifficulty tier = b.turn() == XiangqiSide.RED ? redTier : blackTier;
                XiangqiAi.SearchResult res = XiangqiAi.search(b, tier, rng);
                assertNotNull(res, "Unexpected null AI result on game " + game + " ply " + plies);
                totalMoves++;
                totalMs += res.elapsedMs;
                if (res.elapsedMs > maxSingleMoveMs) {
                    maxSingleMoveMs = res.elapsedMs;
                }
                assertNotNull(b.applyMove(res.fromCol, res.fromRow, res.toCol, res.toRow, res.goodMove, rules));
                plies++;
            }
            if (!b.isOngoing() || plies == 160) {
                completedGames++;
            }
        }
        System.out.printf("XIANGQI_AI_BENCHMARK: games=%d moves=%d avgMs=%.3f maxMs=%d%n",
                completedGames, totalMoves, totalMoves > 0 ? (double) totalMs / totalMoves : 0.0, maxSingleMoveMs);
        assertEquals(100, completedGames);
        assertTrue(maxSingleMoveMs < 250L, "Slowest move exceeded safety cap: " + maxSingleMoveMs + " ms");
    }
}
