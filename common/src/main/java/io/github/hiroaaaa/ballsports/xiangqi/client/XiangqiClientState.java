package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMove;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import java.util.List;
import net.minecraft.util.math.BlockPos;

/**
 * Shared client-side selection & legal destination cache for the active Xiangqi table,
 * read by XiangqiTableRenderer for piece elevation and target markers.
 */
public final class XiangqiClientState {

    private static BlockPos activePos;
    private static int selectedCol = -1;
    private static int selectedRow = -1;
    private static int cachedBoardHash = Integer.MIN_VALUE;
    private static int cachedSelCol = -1;
    private static int cachedSelRow = -1;
    private static int hoveredCol = -1;
    private static int hoveredRow = -1;
    private static final boolean[] LEGAL_TARGET = new boolean[XiangqiBoard.CELLS];

    private XiangqiClientState() {
    }

    public static void clear() {
        activePos = null;
        clearSelection();
        hoveredCol = -1;
        hoveredRow = -1;
    }

    public static void clearSelection() {
        selectedCol = -1;
        selectedRow = -1;
        cachedSelCol = -1;
        cachedSelRow = -1;
        cachedBoardHash = Integer.MIN_VALUE;
        for (int i = 0; i < LEGAL_TARGET.length; i++) {
            LEGAL_TARGET[i] = false;
        }
    }

    public static void ensureLegalTargets(BlockPos pos, XiangqiBoard board, int col, int row) {
        long z = board != null ? board.zobristHash() : 0L;
        int hash = (int) (z ^ (z >>> 32));
        if (isTableActive(pos) && cachedSelCol == col && cachedSelRow == row && cachedBoardHash == hash) {
            return;
        }
        activePos = pos;
        cachedSelCol = col;
        cachedSelRow = row;
        cachedBoardHash = hash;
        for (int i = 0; i < LEGAL_TARGET.length; i++) {
            LEGAL_TARGET[i] = false;
        }
        if (board != null && col >= 0 && row >= 0) {
            List<XiangqiMove> moves = board.generateLegalMoves();
            for (int i = 0; i < moves.size(); i++) {
                XiangqiMove m = moves.get(i);
                if (m.fromCol == col && m.fromRow == row) {
                    LEGAL_TARGET[XiangqiMove.index(m.toCol, m.toRow)] = true;
                }
            }
        }
    }

    public static void select(BlockPos pos, int col, int row, XiangqiBoard board) {
        activePos = pos;
        selectedCol = col;
        selectedRow = row;
        for (int i = 0; i < LEGAL_TARGET.length; i++) {
            LEGAL_TARGET[i] = false;
        }
        if (board != null && col >= 0 && row >= 0) {
            List<XiangqiMove> moves = board.generateLegalMoves();
            for (int i = 0; i < moves.size(); i++) {
                XiangqiMove m = moves.get(i);
                if (m.fromCol == col && m.fromRow == row) {
                    LEGAL_TARGET[XiangqiMove.index(m.toCol, m.toRow)] = true;
                }
            }
        }
    }

    public static void setHover(BlockPos pos, int col, int row) {
        activePos = pos;
        hoveredCol = col;
        hoveredRow = row;
    }

    public static boolean isTableActive(BlockPos pos) {
        return activePos != null && activePos.equals(pos);
    }

    public static int selectedCol(BlockPos pos) {
        return isTableActive(pos) ? selectedCol : -1;
    }

    public static int selectedRow(BlockPos pos) {
        return isTableActive(pos) ? selectedRow : -1;
    }

    public static int hoveredCol(BlockPos pos) {
        return isTableActive(pos) ? hoveredCol : -1;
    }

    public static int hoveredRow(BlockPos pos) {
        return isTableActive(pos) ? hoveredRow : -1;
    }

    public static boolean isLegalTarget(BlockPos pos, int col, int row) {
        if (!isTableActive(pos) || col < 0 || col >= XiangqiBoard.COLS || row < 0 || row >= XiangqiBoard.ROWS) {
            return false;
        }
        return LEGAL_TARGET[XiangqiMove.index(col, row)];
    }

    public static boolean hasSelectedOwnPiece(BlockPos pos, XiangqiBoard board, int seatIndex) {
        if (!isTableActive(pos) || selectedCol < 0 || selectedRow < 0 || board == null || seatIndex < 0) {
            return false;
        }
        int p = board.pieceAt(selectedCol, selectedRow);
        return !XiangqiPiece.isEmpty(p) && XiangqiPiece.sideOf(p).id == seatIndex;
    }
}
