package io.github.hiroaaaa.ballsports.xiangqi.core;

/**
 * Immutable Chinese Chess move plus compact 16-bit packed index helpers for zero-allocation search.
 */
public final class XiangqiMove {

    public final int fromCol;
    public final int fromRow;
    public final int toCol;
    public final int toRow;
    public final int movedPiece;
    public final int capturedPiece;

    public XiangqiMove(int fromCol, int fromRow, int toCol, int toRow, int movedPiece, int capturedPiece) {
        this.fromCol = fromCol;
        this.fromRow = fromRow;
        this.toCol = toCol;
        this.toRow = toRow;
        this.movedPiece = movedPiece;
        this.capturedPiece = capturedPiece;
    }

    public int packed() {
        return pack(index(fromCol, fromRow), index(toCol, toRow));
    }

    public static int index(int col, int row) {
        return row * 9 + col;
    }

    public static int colOf(int index) {
        return index % 9;
    }

    public static int rowOf(int index) {
        return index / 9;
    }

    public static int pack(int fromIdx, int toIdx) {
        return ((fromIdx & 0xFF) << 8) | (toIdx & 0xFF);
    }

    public static int fromOf(int packed) {
        return (packed >>> 8) & 0xFF;
    }

    public static int toOf(int packed) {
        return packed & 0xFF;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof XiangqiMove)) return false;
        XiangqiMove other = (XiangqiMove) o;
        return fromCol == other.fromCol && fromRow == other.fromRow
                && toCol == other.toCol && toRow == other.toRow
                && movedPiece == other.movedPiece && capturedPiece == other.capturedPiece;
    }

    @Override
    public int hashCode() {
        int h = fromCol;
        h = 31 * h + fromRow;
        h = 31 * h + toCol;
        h = 31 * h + toRow;
        h = 31 * h + movedPiece;
        h = 31 * h + capturedPiece;
        return h;
    }

    @Override
    public String toString() {
        return "(" + fromCol + "," + fromRow + ")->(" + toCol + "," + toRow + ")";
    }
}
