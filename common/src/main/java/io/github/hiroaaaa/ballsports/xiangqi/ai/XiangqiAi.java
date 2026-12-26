package io.github.hiroaaaa.ballsports.xiangqi.ai;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMove;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import java.util.Random;

/**
 * 5-tier Chinese Chess Negamax + Alpha-Beta + Quiescence + per-search Zobrist TT engine
 * with distinct search depths, quiescence limits, check extensions, and bounded budgets
 * so all 5 tiers are clearly differentiated without stalling server ticks.
 */
public final class XiangqiAi {

    private static final int INF = 1_000_000;
    private static final int MATE_SCORE = 50_000;

    private static final byte TT_NONE = 0;
    private static final byte TT_EXACT = 1;
    private static final byte TT_LOWER = 2;
    private static final byte TT_UPPER = 3;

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
        final int qDepthMax;
        final boolean useFullPst;
        final boolean useCheckExtension;
        final int ttMask;
        final long[] ttKey;
        final int[] ttMove;
        final int[] ttScore;
        final byte[] ttDepth;
        final byte[] ttFlag;
        final int[][] killers = new int[20][2];
        final int[][] movePool = new int[24][XiangqiBoard.MAX_LEGAL_MOVES];
        final int[][] scorePool = new int[24][XiangqiBoard.MAX_LEGAL_MOVES];
        final long[] pathHashes = new long[28];
        int nodes;
        boolean aborted;

        SearchContext(XiangqiBoard board,
                      MaidPingPongDifficulty tier,
                      int maxNodes,
                      long deadlineNanos,
                      int qDepthMax,
                      boolean useFullPst,
                      boolean useCheckExtension,
                      int ttSize) {
            this.board = board;
            this.tier = tier;
            this.maxNodes = maxNodes;
            this.deadlineNanos = deadlineNanos;
            this.qDepthMax = qDepthMax;
            this.useFullPst = useFullPst;
            this.useCheckExtension = useCheckExtension;
            if (ttSize > 0) {
                this.ttMask = ttSize - 1;
                this.ttKey = new long[ttSize];
                this.ttMove = new int[ttSize];
                this.ttScore = new int[ttSize];
                this.ttDepth = new byte[ttSize];
                this.ttFlag = new byte[ttSize];
            } else {
                this.ttMask = 0;
                this.ttKey = null;
                this.ttMove = null;
                this.ttScore = null;
                this.ttDepth = null;
                this.ttFlag = null;
            }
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
        int qDepthMax = quiescenceDepthFor(tier);
        boolean useFullPst = tier.id >= MaidPingPongDifficulty.NORMAL.id;
        boolean useCheckExt = usesCheckExtension(tier);
        int ttSize = ttSizeFor(tier);
        long deadlineNanos = startNanos + budgetMs * 1_000_000L;

        int beforeEval = XiangqiEvaluator.evaluate(board, board.turn(), true);
        SearchContext ctx = new SearchContext(board, tier, maxNodes, deadlineNanos,
                qDepthMax, useFullPst, useCheckExt, ttSize);
        ctx.pathHashes[0] = board.zobristHash();

        int bestMove = rootMoves[0];
        int bestScore = -INF;
        int depthReached = 0;
        int[] rootScores = new int[rootCount];
        int[] completedMoves = new int[rootCount];
        int[] completedScores = new int[rootCount];
        int[] iterScores = new int[rootCount];
        int[] sortScratch = new int[rootCount];

        // Depth 1 always completes so we always have a valid fallback.
        for (int depth = 1; depth <= maxDepth; depth++) {
            int iterBestMove = rootMoves[0];
            int iterBestScore = -INF;
            int alpha = -INF;
            int beta = INF;
            orderMoves(board, rootMoves, sortScratch, rootCount, 0, bestMove, ctx.killers[0]);

            boolean completedDepth = true;
            // On EASY/NORMAL, keep root search window wide enough around bestScore so alternative moves
            // receive exact scores instead of fail-low alpha-beta upper bounds before controlled selection.
            int rootSlop = tier == MaidPingPongDifficulty.EASY ? INF
                    : (tier == MaidPingPongDifficulty.NORMAL && depth == maxDepth ? 90 : 0);
            for (int i = 0; i < rootCount; i++) {
                int m = rootMoves[i];
                int searchAlpha = rootSlop >= INF ? -INF : Math.max(-INF, alpha - rootSlop);
                board.makeMovePacked(m);
                int score = -negamax(ctx, depth - 1, -beta, -searchAlpha, 1);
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

            // Mate found: stop deepening early once forced mate is proven.
            if (bestScore >= MATE_SCORE - 32) {
                break;
            }
            if (ctx.nodes >= maxNodes || System.nanoTime() >= deadlineNanos) {
                break;
            }
        }
        rootMoves = completedMoves;
        rootScores = completedScores;

        // Controlled human-like inaccuracy for EASY / NORMAL using exact root evaluations (never fail-low bounds).
        if (rng != null && rootCount > 1 && (tier == MaidPingPongDifficulty.EASY || tier == MaidPingPongDifficulty.NORMAL)) {
            boolean skipNoise = tier == MaidPingPongDifficulty.NORMAL && bestScore >= MATE_SCORE - 32;
            if (!skipNoise) {
                int noiseAmp = tier == MaidPingPongDifficulty.EASY ? 145 : 32;
                int noisyBest = bestMove;
                int noisyBestScore = -INF;
                for (int i = 0; i < rootCount; i++) {
                    if (tier == MaidPingPongDifficulty.NORMAL && rootScores[i] < bestScore - 80) {
                        continue;
                    }
                    int jittered = rootScores[i] + rng.nextInt(noiseAmp * 2 + 1) - noiseAmp;
                    if (jittered > noisyBestScore) {
                        noisyBestScore = jittered;
                        noisyBest = rootMoves[i];
                    }
                }
                if (tier == MaidPingPongDifficulty.EASY && rng.nextInt(100) < 20) {
                    int pool = Math.min(rootCount, 6);
                    noisyBest = rootMoves[rng.nextInt(pool)];
                }
                bestMove = noisyBest;
            }
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        boolean goodMove = bestScore >= MATE_SCORE - 64 || (bestScore - beforeEval >= 240);
        return new SearchResult(bestMove, bestScore, depthReached, ctx.nodes, elapsedMs, goodMove);
    }

    private static int negamax(SearchContext ctx, int depth, int alpha, int beta, int ply) {
        ctx.nodes++;
        long hash = ctx.board.zobristHash();
        if (ply >= 2 && ctx.tier.id >= MaidPingPongDifficulty.LUNATIC.id) {
            for (int p = ply - 2; p >= 0; p -= 2) {
                if (ctx.pathHashes[p] == hash) {
                    int staticEval = XiangqiEvaluator.evaluate(ctx.board, ctx.board.turn(), ctx.useFullPst);
                    return staticEval > 40 ? -80 : (staticEval < -40 ? 40 : 0);
                }
            }
        }
        if (ply < ctx.pathHashes.length) {
            ctx.pathHashes[ply] = hash;
        }

        int origAlpha = alpha;
        int ttMove = 0;
        if (ctx.ttKey != null) {
            int slot = (int) (hash & ctx.ttMask);
            if (ctx.ttKey[slot] == hash && ctx.ttFlag[slot] != TT_NONE) {
                ttMove = ctx.ttMove[slot];
                if (ctx.ttDepth[slot] >= depth) {
                    int ttVal = ctx.ttScore[slot];
                    if (Math.abs(ttVal) < MATE_SCORE - 128) {
                        byte flag = ctx.ttFlag[slot];
                        if (flag == TT_EXACT) return ttVal;
                        if (flag == TT_LOWER && ttVal > alpha) alpha = ttVal;
                        else if (flag == TT_UPPER && ttVal < beta) beta = ttVal;
                        if (alpha >= beta) return ttVal;
                    }
                }
            }
        }

        boolean inCheck = ctx.tier.id >= MaidPingPongDifficulty.NORMAL.id && ctx.board.isInCheck(ctx.board.turn());
        if (ctx.useCheckExtension && inCheck && depth == 0 && ply < 10) {
            depth = 1;
        }

        if (ply >= 18 || depth <= 0) {
            if (inCheck && !ctx.board.hasAnyLegalMove()) {
                return -(MATE_SCORE - ply);
            }
            if (ctx.qDepthMax > 0 && ply < 18) {
                return quiescence(ctx, alpha, beta, ply, ctx.qDepthMax);
            }
            return XiangqiEvaluator.evaluate(ctx.board, ctx.board.turn(), ctx.useFullPst);
        }
        if (ply > 1 && ctx.shouldStop()) {
            return XiangqiEvaluator.evaluate(ctx.board, ctx.board.turn(), ctx.useFullPst);
        }

        int[] moves = ctx.movePool[ply];
        int count = ctx.board.generateLegalMovesPacked(moves);
        if (count == 0) {
            // In Chinese Chess both checkmate and stalemate are a loss for the side with no legal moves.
            return -(MATE_SCORE - ply);
        }

        int[] scores = ctx.scorePool[ply];
        orderMoves(ctx.board, moves, scores, count, ply, ttMove, ctx.killers[ply]);

        int best = -INF;
        int bestLocalMove = moves[0];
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
                bestLocalMove = m;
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

        if (ctx.ttKey != null && !ctx.aborted) {
            int slot = (int) (hash & ctx.ttMask);
            if (ctx.ttFlag[slot] == TT_NONE || depth >= ctx.ttDepth[slot] || ctx.ttKey[slot] != hash) {
                ctx.ttKey[slot] = hash;
                ctx.ttMove[slot] = bestLocalMove;
                ctx.ttScore[slot] = best;
                ctx.ttDepth[slot] = (byte) Math.min(127, depth);
                ctx.ttFlag[slot] = best <= origAlpha ? TT_UPPER : (best >= beta ? TT_LOWER : TT_EXACT);
            }
        }
        return best;
    }

    private static int quiescence(SearchContext ctx, int alpha, int beta, int ply, int qDepthLeft) {
        ctx.nodes++;
        int standPat = XiangqiEvaluator.evaluate(ctx.board, ctx.board.turn(), ctx.useFullPst);
        if (standPat >= beta || qDepthLeft <= 0 || ply >= 23 || ctx.shouldStop()) {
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

    public static int maxDepthFor(MaidPingPongDifficulty tier) {
        if (tier == null) return 2;
        switch (tier) {
            case EASY: return 1;
            case NORMAL: return 2;
            case HARD: return 3;
            case LUNATIC: return 4;
            case GODLIKE: return 5;
            default: return 2;
        }
    }

    public static int maxNodesFor(MaidPingPongDifficulty tier) {
        if (tier == null) return 2800;
        switch (tier) {
            case EASY: return 600;
            case NORMAL: return 2800;
            case HARD: return 10000;
            case LUNATIC: return 22000;
            case GODLIKE: return 55000;
            default: return 2800;
        }
    }

    public static int quiescenceDepthFor(MaidPingPongDifficulty tier) {
        if (tier == null) return 0;
        switch (tier) {
            case EASY:
            case NORMAL: return 0;
            case HARD: return 3;
            case LUNATIC: return 4;
            case GODLIKE: return 6;
            default: return 0;
        }
    }

    public static boolean usesCheckExtension(MaidPingPongDifficulty tier) {
        return tier == MaidPingPongDifficulty.GODLIKE;
    }

    private static int ttSizeFor(MaidPingPongDifficulty tier) {
        if (tier == MaidPingPongDifficulty.GODLIKE) return 8192;
        if (tier == MaidPingPongDifficulty.LUNATIC) return 4096;
        return 0;
    }

    private static long maxMsFor(MaidPingPongDifficulty tier) {
        switch (tier) {
            case EASY: return 3L;
            case NORMAL: return 6L;
            case HARD: return 11L;
            case LUNATIC: return 15L;
            case GODLIKE: return 26L;
            default: return 6L;
        }
    }
}
