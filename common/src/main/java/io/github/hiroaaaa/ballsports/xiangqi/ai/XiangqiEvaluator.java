package io.github.hiroaaaa.ballsports.xiangqi.ai;

import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMove;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPieceType;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;

/**
 * Classical Chinese Chess static evaluator with material values and 9x10 piece-square
 * tables (PSTs) encoding crossed-river soldiers, central cannons, active horses, and
 * river-bank chariots.
 */
public final class XiangqiEvaluator {

    // Piece-square tables indexed by [row 0..9][col 0..8] from RED perspective (row 0 = Red back rank)
    private static final int[][] PST_SOLDIER = {
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, -2, 0, 8, 0, -2, 0, 0},
            {6, 0, 8, 0, 14, 0, 8, 0, 6},
            {18, 28, 36, 42, 46, 42, 36, 28, 18},
            {28, 42, 52, 60, 66, 60, 52, 42, 28},
            {34, 52, 64, 74, 80, 74, 64, 52, 34},
            {36, 56, 68, 78, 72, 78, 68, 56, 36},
            {10, 14, 18, 20, 20, 20, 18, 14, 10}
    };

    private static final int[][] PST_CHARIOT = {
            {-6, 6, 4, 12, 0, 12, 4, 6, -6},
            {6, 10, 8, 16, 8, 16, 8, 10, 6},
            {4, 8, 8, 14, 12, 14, 8, 8, 4},
            {8, 14, 12, 18, 16, 18, 12, 14, 8},
            {14, 22, 20, 26, 24, 26, 20, 22, 14},
            {14, 22, 20, 26, 24, 26, 20, 22, 14},
            {16, 24, 24, 30, 28, 30, 24, 24, 16},
            {18, 26, 26, 34, 32, 34, 26, 26, 18},
            {20, 28, 28, 36, 34, 36, 28, 28, 20},
            {12, 18, 18, 24, 22, 24, 18, 18, 12}
    };

    private static final int[][] PST_HORSE = {
            {-12, -4, 0, 0, -4, 0, 0, -4, -12},
            {-4, 2, 6, 8, 2, 8, 6, 2, -4},
            {0, 6, 14, 14, 12, 14, 14, 6, 0},
            {2, 10, 16, 18, 16, 18, 16, 10, 2},
            {4, 12, 18, 22, 20, 22, 18, 12, 4},
            {8, 16, 22, 26, 24, 26, 22, 16, 8},
            {8, 18, 26, 30, 26, 30, 26, 18, 8},
            {10, 20, 28, 34, 30, 34, 28, 20, 10},
            {4, 14, 20, 24, 20, 24, 20, 14, 4},
            {-8, 2, 8, 10, 6, 10, 8, 2, -8}
    };

    private static final int[][] PST_CANNON = {
            {4, 4, 2, 0, -2, 0, 2, 4, 4},
            {2, 6, 6, 8, 14, 8, 6, 6, 2},
            {4, 8, 6, 12, 24, 12, 6, 8, 4},
            {4, 6, 8, 10, 20, 10, 8, 6, 4},
            {6, 8, 10, 14, 22, 14, 10, 8, 6},
            {8, 10, 12, 16, 24, 16, 12, 10, 8},
            {8, 10, 14, 18, 26, 18, 14, 10, 8},
            {10, 12, 16, 20, 28, 20, 16, 12, 10},
            {6, 8, 10, 12, 16, 12, 10, 8, 6},
            {4, 6, 6, 8, 10, 8, 6, 6, 4}
    };

    private static final int[][] PST_ADVISOR_ELEPHANT = {
            {0, 0, 4, 4, 0, 4, 4, 0, 0},
            {0, 0, 0, 0, 12, 0, 0, 0, 0},
            {4, 0, 0, 4, 8, 4, 0, 0, 4},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 8, 0, 0, 0, 8, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0}
    };

    private static final int[][] PST_GENERAL = {
            {0, 0, 0, 8, 14, 8, 0, 0, 0},
            {0, 0, 0, 2, 6, 2, 0, 0, 0},
            {0, 0, 0, -4, -2, -4, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, 0, 0, 0, 0}
    };

    private XiangqiEvaluator() {
    }

    public static int evaluate(XiangqiBoard board, XiangqiSide perspective, boolean useFullPst) {
        int redScore = 0;
        int blackScore = 0;
        int redAdvisors = 0;
        int blackAdvisors = 0;
        int redElephants = 0;
        int blackElephants = 0;

        for (int idx = 0; idx < XiangqiBoard.CELLS; idx++) {
            int p = board.pieceAtIdx(idx);
            if (p == XiangqiPiece.EMPTY) {
                continue;
            }
            int col = XiangqiMove.colOf(idx);
            int row = XiangqiMove.rowOf(idx);
            boolean red = XiangqiPiece.isRed(p);
            int rRow = red ? row : (9 - row);
            XiangqiPieceType type = XiangqiPiece.typeOf(p);
            int val = type.baseValue;
            if (useFullPst) {
                val += pstBonus(type, rRow, col);
            }
            if (type == XiangqiPieceType.ADVISOR) {
                if (red) redAdvisors++; else blackAdvisors++;
            } else if (type == XiangqiPieceType.ELEPHANT) {
                if (red) redElephants++; else blackElephants++;
            }
            if (red) {
                redScore += val;
            } else {
                blackScore += val;
            }
        }

        if (useFullPst) {
            if (redAdvisors == 2 && redElephants == 2) redScore += 24;
            if (blackAdvisors == 2 && blackElephants == 2) blackScore += 24;
        }

        int diff = redScore - blackScore;
        return perspective == XiangqiSide.RED ? diff : -diff;
    }

    private static int pstBonus(XiangqiPieceType type, int rRow, int col) {
        switch (type) {
            case SOLDIER: return PST_SOLDIER[rRow][col];
            case CHARIOT: return PST_CHARIOT[rRow][col];
            case HORSE: return PST_HORSE[rRow][col];
            case CANNON: return PST_CANNON[rRow][col];
            case ADVISOR:
            case ELEPHANT: return PST_ADVISOR_ELEPHANT[rRow][col];
            case GENERAL: return PST_GENERAL[rRow][col];
            default: return 0;
        }
    }

    public static int mvvLvaScore(XiangqiBoard board, int packedMove) {
        int toIdx = XiangqiMove.toOf(packedMove);
        int captured = board.pieceAtIdx(toIdx);
        if (captured == XiangqiPiece.EMPTY) {
            return 0;
        }
        int fromIdx = XiangqiMove.fromOf(packedMove);
        int moved = board.pieceAtIdx(fromIdx);
        XiangqiPieceType capType = XiangqiPiece.typeOf(captured);
        XiangqiPieceType movedType = XiangqiPiece.typeOf(moved);
        int capVal = capType != null ? capType.baseValue : 0;
        int atkVal = movedType != null ? movedType.baseValue : 0;
        return 10000 + capVal * 10 - (atkVal / 10);
    }
}
