package io.github.hiroaaaa.ballsports.xiangqi.ai;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMove;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import java.util.Random;

/**
 * 5-tier Chinese Chess Negamax + Alpha-Beta + Quiescence search engine with strict
 * node and wall-clock budgets so server ticks never stall.
 */
public final class XiangqiAi {

    private static final int INF = 1_000_000;
    private static final int MATE_SCORE = 50_000;

    public static final class SearchResult {
        public final int packedMove;
        public final int fromCol;
        public final int fromRow;
        public final int toCol;
        public final int toRow;
        public final int scoreCp;
        public final int depthReached;
        public final int nodes;
        public final long elapsedMs;
        public final boolean goodMove;

        public SearchResult(int packedMove, int scoreCp, int depthReached, int nodes, long elapsedMs, boolean goodMove) {
            this.packedMove = packedMove;
            int f = XiangqiMove.fromOf(packedMove);
            int t = XiangqiMove.toOf(packedMove);
            this.fromCol = XiangqiMove.colOf(f);
            this.fromRow = XiangqiMove.rowOf(f);
            this.toCol = XiangqiMove.colOf(t);
            this.toRow = XiangqiMove.rowOf(t);
            this.scoreCp = scoreCp;
            this.depthReached = depthReached;
            this.nodes = nodes;
            this.elapsedMs = elapsedMs;
            this.goodMove = goodMove;
        }
    }

    private static final class SearchContext {
        final XiangqiBoard board;
        final MaidPingPongDifficulty tier;
        final int maxNodes;
        final long deadlineNanos;
        final boolean useQuiescence;
        final boolean useFullPst;
        final int[][] killers = new int[16][2];
        final int[][] movePool = new int[20][XiangqiBoard.MAX_LEGAL_MOVES];
        final int[][] scorePool = new int[20][XiangqiBoard.MAX_LEGAL_MOVES];
        final long[] pathHashes = new long[24];
        int nodes;
        boolean aborted;

        SearchContext(XiangqiBoard board,
                      MaidPingPongDifficulty tier,
                      int maxNodes,
                      long deadlineNanos,
                      boolean useQuiescence,
                      boolean useFullPst) {
            this.board = board;
            this.tier = tier;
            this.maxNodes = maxNodes;
            this.deadlineNanos = deadlineNanos;
            this.useQuiescence = useQuiescence;
            this.useFullPst = useFullPst;
        }

        boolean shouldStop() {
            if (aborted) {
                return true;
            }
            if ((nodes & 255) == 0 && (nodes >= maxNodes || System.nanoTime() >= deadlineNanos)) {
                aborted = true;
                return true;
            }
            return false;
        }
    }

    private XiangqiAi() {
    }

    public static SearchResult search(XiangqiBoard sourceBoard, MaidPingPongDifficulty difficulty, Random rng) {
        if (sourceBoard == null || !sourceBoard.isOngoing()) {
            return null;
        }
        MaidPingPongDifficulty tier = difficulty == null ? MaidPingPongDifficulty.NORMAL : difficulty;
        XiangqiBoard board = sourceBoard.copy();
        int[] rootMoves = new int[XiangqiBoard.MAX_LEGAL_MOVES];
        int rootCount = board.generateLegalMovesPacked(rootMoves);
        if (rootCount <= 0) {
            return null;
        }

        long startNanos = System.nanoTime();
        int maxDepth = maxDepthFor(tier);
        int maxNodes = maxNodesFor(tier);
        long budgetMs = maxMsFor(tier);
        boolean useQuiescence = tier.id >= MaidPingPongDifficulty.HARD.id;
        boolean useFullPst = tier.id >= MaidPingPongDifficulty.NORMAL.id;
        long deadlineNanos = startNanos + budgetMs * 1_000_000L;

        int beforeEval = XiangqiEvaluator.evaluate(board, board.turn(), true);
        SearchContext ctx = new SearchContext(board, tier, maxNodes, deadlineNanos, useQuiescence, useFullPst);
        ctx.pathHashes[0] = board.zobristHash();

        int bestMove = rootMoves[0];
        int bestScore = -INF;
        int depthReached = 0;
        int[] rootScores = new int[rootCount];
        int[] completedMoves = new int[rootCount];
        int[] completedScores = new int[rootCount];
        int[] iterScores = new int[rootCount];
        int[] sortScratch = new int[rootCount];

        // Depth 1 always completes so we always have a valid fallback
        for (int depth = 1; depth <= maxDepth; depth++) {
            int iterBestMove = rootMoves[0];
            int iterBestScore = -INF;
            int alpha = -INF;
            int beta = INF;
            orderMoves(board, rootMoves, sortScratch, rootCount, 0, bestMove, ctx.killers[0]);

            boolean completedDepth = true;
            for (int i = 0; i < rootCount; i++) {
                int m = rootMoves[i];
                board.makeMovePacked(m);
                int score = -negamax(ctx, depth - 1, -beta, -alpha, 1);
                board.unmakeMove();

                if (ctx.aborted && depth > 1) {
                    completedDepth = false;
                    break;
                }
                iterScores[i] = score;
                if (score > iterBestScore) {
                    iterBestScore = score;
                    iterBestMove = m;
                }
                if (score > alpha) {
                    alpha = score;
                }
            }
            if (!completedDepth) {
                break;
            }
            bestMove = iterBestMove;
            bestScore = iterBestScore;
            depthReached = depth;
            System.arraycopy(rootMoves, 0, completedMoves, 0, rootCount);
            System.arraycopy(iterScores, 0, completedScores, 0, rootCount);

            // Mate found: no need to waste cycles deeper
            if (bestScore >= MATE_SCORE - 32) {
                break;
            }
            if (ctx.nodes >= maxNodes || System.nanoTime() >= deadlineNanos) {
                break;
            }
        }
        rootMoves = completedMoves;
        rootScores = completedScores;

        // Apply controlled randomness for EASY / NORMAL so lower tiers feel distinct and beatable
        if (rng != null && rootCount > 1 && (tier == MaidPingPongDifficulty.EASY || tier == MaidPingPongDifficulty.NORMAL)) {
            int noiseAmp = tier == MaidPingPongDifficulty.EASY ? 165 : 40;
            int noisyBest = bestMove;
            int noisyBestScore = -INF;
            for (int i = 0; i < rootCount; i++) {
                // Never skip an immediate checkmate on NORMAL
                if (tier == MaidPingPongDifficulty.NORMAL && rootScores[i] >= MATE_SCORE - 32) {
                    noisyBest = rootMoves[i];
                    noisyBestScore = rootScores[i];
                    break;
                }
                int jittered = rootScores[i] + rng.nextInt(noiseAmp * 2 + 1) - noiseAmp;
                if (jittered > noisyBestScore) {
                    noisyBestScore = jittered;
                    noisyBest = rootMoves[i];
                }
            }
            if (tier == MaidPingPongDifficulty.EASY && rng.nextInt(100) < 30) {
                noisyBest = rootMoves[rng.nextInt(rootCount)];
            }
            bestMove = noisyBest;
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        boolean goodMove = bestScore >= MATE_SCORE - 64 || (bestScore - beforeEval >= 240);
        return new SearchResult(bestMove, bestScore, depthReached, ctx.nodes, elapsedMs, goodMove);
    }

    private static int negamax(SearchContext ctx, int depth, int alpha, int beta, int ply) {
        ctx.nodes++;
        if (ply >= 2 && ctx.tier.id >= MaidPingPongDifficulty.LUNATIC.id) {
            long h = ctx.board.zobristHash();
            for (int p = ply - 2; p >= 0; p -= 2) {
                if (ctx.pathHashes[p] == h) {
                    int staticEval = XiangqiEvaluator.evaluate(ctx.board, ctx.board.turn(), ctx.useFullPst);
                    return staticEval > 40 ? -80 : (staticEval < -40 ? 40 : 0);
                }
            }
        }
        if (ply < ctx.pathHashes.length) {
            ctx.pathHashes[ply] = ctx.board.zobristHash();
        }
        if (ply >= 15 || depth <= 0) {
            if (ctx.tier.id >= MaidPingPongDifficulty.NORMAL.id
                    && ctx.board.isInCheck(ctx.board.turn())
                    && !ctx.board.hasAnyLegalMove()) {
                return -(MATE_SCORE - ply);
            }
            if (ctx.useQuiescence && ply < 15) {
                return quiescence(ctx, alpha, beta, ply, 4);
            }
            return XiangqiEvaluator.evaluate(ctx.board, ctx.board.turn(), ctx.useFullPst);
        }
        if (ply > 1 && ctx.shouldStop()) {
            return XiangqiEvaluator.evaluate(ctx.board, ctx.board.turn(), ctx.useFullPst);
        }

        int[] moves = ctx.movePool[ply];
        int count = ctx.board.generateLegalMovesPacked(moves);
        if (count == 0) {
            // In Chinese Chess both checkmate and stalemate are a loss for the side with no legal moves
            return -(MATE_SCORE - ply);
        }

        int[] scores = ctx.scorePool[ply];
        orderMoves(ctx.board, moves, scores, count, ply, 0, ctx.killers[ply]);

        int best = -INF;
        for (int i = 0; i < count; i++) {
            int m = moves[i];
            ctx.board.makeMovePacked(m);
            int score = -negamax(ctx, depth - 1, -beta, -alpha, ply + 1);
            ctx.board.unmakeMove();

            if (ctx.aborted) {
                return alpha;
            }
            if (score > best) {
                best = score;
            }
            if (score > alpha) {
                alpha = score;
                if (alpha >= beta) {
                    if (ctx.board.pieceAtIdx(XiangqiMove.toOf(m)) == XiangqiPiece.EMPTY) {
                        recordKiller(ctx.killers[ply], m);
                    }
                    break;
                }
            }
        }
        return best;
    }

    private static int quiescence(SearchContext ctx, int alpha, int beta, int ply, int qDepthLeft) {
        ctx.nodes++;
        int standPat = XiangqiEvaluator.evaluate(ctx.board, ctx.board.turn(), ctx.useFullPst);
        if (standPat >= beta || qDepthLeft <= 0 || ply >= 19 || ctx.shouldStop()) {
            return standPat;
        }
        if (standPat > alpha) {
            alpha = standPat;
        }

        int[] moves = ctx.movePool[ply];
        int count = ctx.board.generateCaptureMovesPacked(moves);
        if (count == 0) {
            return alpha;
        }
        int[] scores = ctx.scorePool[ply];
        orderMoves(ctx.board, moves, scores, count, ply, 0, null);

        for (int i = 0; i < count; i++) {
            int m = moves[i];
            ctx.board.makeMovePacked(m);
            int score = -quiescence(ctx, -beta, -alpha, ply + 1, qDepthLeft - 1);
            ctx.board.unmakeMove();
            if (ctx.aborted) {
                return alpha;
            }
            if (score > alpha) {
                alpha = score;
                if (alpha >= beta) {
                    break;
                }
            }
        }
        return alpha;
    }

    private static void orderMoves(XiangqiBoard board,
                                   int[] moves,
                                   int[] scores,
                                   int count,
                                   int ply,
                                   int ttMove,
                                   int[] killers) {
        for (int i = 0; i < count; i++) {
            int m = moves[i];
            int s = 0;
            if (m == ttMove && ttMove != 0) {
                s = 1_000_000;
            } else {
                int cap = XiangqiEvaluator.mvvLvaScore(board, m);
                if (cap > 0) {
                    s = cap;
                } else if (killers != null) {
                    if (m == killers[0]) s = 8000;
                    else if (m == killers[1]) s = 7000;
                }
            }
            scores[i] = s;
        }
        // Simple insertion sort (N <= ~60 moves)
        for (int i = 1; i < count; i++) {
            int m = moves[i];
            int s = scores[i];
            int j = i - 1;
            while (j >= 0 && scores[j] < s) {
                moves[j + 1] = moves[j];
                scores[j + 1] = scores[j];
                j--;
            }
            moves[j + 1] = m;
            scores[j + 1] = s;
        }
    }

    private static void recordKiller(int[] slot, int move) {
        if (slot[0] != move) {
            slot[1] = slot[0];
            slot[0] = move;
        }
    }

    private static int maxDepthFor(MaidPingPongDifficulty tier) {
        switch (tier) {
            case EASY: return 1;
            case NORMAL: return 2;
            case HARD: return 3;
            case LUNATIC: return 4;
            case GODLIKE: return 4;
            default: return 2;
        }
    }

    private static int maxNodesFor(MaidPingPongDifficulty tier) {
        switch (tier) {
            case EASY: return 800;
            case NORMAL: return 3500;
            case HARD: return 12000;
            case LUNATIC: return 26000;
            case GODLIKE: return 45000;
            default: return 3500;
        }
    }

    private static long maxMsFor(MaidPingPongDifficulty tier) {
        switch (tier) {
            case EASY: return 4L;
            case NORMAL: return 8L;
            case HARD: return 14L;
            case LUNATIC: return 18L;
            case GODLIKE: return 22L;
            default: return 8L;
        }
    }
}
