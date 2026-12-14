package io.github.hiroaaaa.ballsports.xiangqi.core;

import java.util.List;

/**
 * Pure-logic right-click selection and move decision helper shared by Xiangqi client interaction,
 * server validation, and unit tests.
 */
public final class XiangqiSelectionHelper {

    public enum ClickKind {
        NONE,
        SELECT,
        DESELECT,
        MOVE
    }

    public static final class Decision {
        public final ClickKind kind;
        public final int fromCol;
        public final int fromRow;
        public final int toCol;
        public final int toRow;

        public Decision(ClickKind kind, int fromCol, int fromRow, int toCol, int toRow) {
            this.kind = kind;
            this.fromCol = fromCol;
            this.fromRow = fromRow;
            this.toCol = toCol;
            this.toRow = toRow;
        }
    }

    private XiangqiSelectionHelper() {
    }

    public static Decision decideRightClick(XiangqiBoard board,
                                            int actorSeat,
                                            int currentSelCol,
                                            int currentSelRow,
                                            int targetCol,
                                            int targetRow) {
        if (board == null || !board.isOngoing() || actorSeat < 0 || actorSeat > 1
                || board.turn().id != actorSeat) {
            return new Decision(ClickKind.NONE, -1, -1, -1, -1);
        }
        boolean hasSelection = currentSelCol >= 0 && currentSelCol < XiangqiBoard.COLS
                && currentSelRow >= 0 && currentSelRow < XiangqiBoard.ROWS;
        if (hasSelection) {
            int selPiece = board.pieceAt(currentSelCol, currentSelRow);
            if (XiangqiPiece.isEmpty(selPiece) || XiangqiPiece.sideOf(selPiece).id != actorSeat) {
                hasSelection = false;
            }
        }
        if (targetCol < 0 || targetCol >= XiangqiBoard.COLS
                || targetRow < 0 || targetRow >= XiangqiBoard.ROWS) {
            return hasSelection
                    ? new Decision(ClickKind.DESELECT, -1, -1, -1, -1)
                    : new Decision(ClickKind.NONE, -1, -1, -1, -1);
        }

        if (hasSelection && targetCol == currentSelCol && targetRow == currentSelRow) {
            return new Decision(ClickKind.DESELECT, -1, -1, -1, -1);
        }

        int targetPiece = board.pieceAt(targetCol, targetRow);
        if (!XiangqiPiece.isEmpty(targetPiece) && XiangqiPiece.sideOf(targetPiece).id == actorSeat) {
            return new Decision(ClickKind.SELECT, targetCol, targetRow, targetCol, targetRow);
        }

        if (hasSelection) {
            List<XiangqiMove> legal = board.generateLegalMoves();
            for (int i = 0; i < legal.size(); i++) {
                XiangqiMove m = legal.get(i);
                if (m.fromCol == currentSelCol && m.fromRow == currentSelRow
                        && m.toCol == targetCol && m.toRow == targetRow) {
                    return new Decision(ClickKind.MOVE, currentSelCol, currentSelRow, targetCol, targetRow);
                }
            }
            return new Decision(ClickKind.DESELECT, -1, -1, -1, -1);
        }
        return new Decision(ClickKind.NONE, -1, -1, -1, -1);
    }
}
