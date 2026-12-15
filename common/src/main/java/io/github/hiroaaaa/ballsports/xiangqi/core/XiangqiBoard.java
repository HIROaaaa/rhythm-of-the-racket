package io.github.hiroaaaa.ballsports.xiangqi.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import net.minecraft.nbt.NbtCompound;

/**
 * Authoritative 9x10 Chinese Chess board, legal move generator, Zobrist repetition/perpetual-check
 * detector, natural limit draw tracker, and zero-allocation search make/unmake stack.
 */
public final class XiangqiBoard {

    public static final int COLS = 9;
    public static final int ROWS = 10;
    public static final int CELLS = COLS * ROWS;
    public static final int MAX_LEGAL_MOVES = 128;

    public enum Status {
        ONGOING,
        RED_WIN,
        BLACK_WIN,
        DRAW
    }

    public enum EndReason {
        NONE("none"),
        CHECKMATE("checkmate"),
        STALEMATE("stalemate"),
        PERPETUAL_CHECK_LOSS("perpetual_check"),
        THREEFOLD_DRAW("threefold_repetition"),
        NATURAL_LIMIT_DRAW("natural_limit"),
        AGREED_DRAW("agreed_draw"),
        RESIGN("resign"),
        TIMEOUT("timeout");

        public final String key;

        EndReason(String key) {
            this.key = key;
        }

        public static EndReason byOrdinal(int ord) {
            EndReason[] vals = values();
            return ord >= 0 && ord < vals.length ? vals[ord] : NONE;
        }
    }

    private static final class SearchUndo {
        int packedMove;
        int captured;
        int noCaptureHalfMoves;
        long prevHash;
        int prevRedGeneral;
        int prevBlackGeneral;
    }

    private static final class HistoryEntry {
        final int packedMove;
        final int capturedPiece;
        final int prevNoCaptureHalfMoves;
        final long hashBefore;
        final long hashAfter;
        final XiangqiSide mover;
        final boolean deliveredCheck;

        HistoryEntry(int packedMove,
                     int capturedPiece,
                     int prevNoCaptureHalfMoves,
                     long hashBefore,
                     long hashAfter,
                     XiangqiSide mover,
                     boolean deliveredCheck) {
            this.packedMove = packedMove;
            this.capturedPiece = capturedPiece;
            this.prevNoCaptureHalfMoves = prevNoCaptureHalfMoves;
            this.hashBefore = hashBefore;
            this.hashAfter = hashAfter;
            this.mover = mover;
            this.deliveredCheck = deliveredCheck;
        }
    }

    private static final long[][] ZOBRIST_PIECES = new long[CELLS][15];
    private static final long ZOBRIST_BLACK_TURN;

    static {
        Random rng = new Random(0x5849414E475149L);
        for (int sq = 0; sq < CELLS; sq++) {
            for (int p = 0; p < 15; p++) {
                ZOBRIST_PIECES[sq][p] = rng.nextLong();
            }
        }
        ZOBRIST_BLACK_TURN = rng.nextLong();
    }

    private static final int[] HORSE_DX = {1, 2, 2, 1, -1, -2, -2, -1};
    private static final int[] HORSE_DY = {2, 1, -1, -2, -2, -1, 1, 2};
    private static final int[] HORSE_LEG_DX = {0, 1, 1, 0, 0, -1, -1, 0};
    private static final int[] HORSE_LEG_DY = {1, 0, 0, -1, -1, 0, 0, 1};
    private static final int[] ELEPHANT_DX = {2, 2, -2, -2};
    private static final int[] ELEPHANT_DY = {2, -2, -2, 2};
    private static final int[] ADVISOR_DX = {1, 1, -1, -1};
    private static final int[] ADVISOR_DY = {1, -1, -1, 1};
    private static final int[] ORTHO_DX = {1, -1, 0, 0};
    private static final int[] ORTHO_DY = {0, 0, 1, -1};

    private final int[] cells = new int[CELLS];
    private int redGeneralIdx = -1;
    private int blackGeneralIdx = -1;
    private XiangqiSide turn = XiangqiSide.RED;
    private long zobristHash;
    private long initialHash;
    private int noCaptureHalfMoves;
    private Status status = Status.ONGOING;
    private EndReason endReason = EndReason.NONE;
    private int lastFromCol = -1;
    private int lastFromRow = -1;
    private int lastToCol = -1;
    private int lastToRow = -1;

    private final List<HistoryEntry> history = new ArrayList<HistoryEntry>();
    private final SearchUndo[] searchStack = new SearchUndo[128];
    private int searchPly;

    public XiangqiBoard() {
        for (int i = 0; i < searchStack.length; i++) {
            searchStack[i] = new SearchUndo();
        }
        resetStandard();
    }

    public XiangqiBoard copy() {
        XiangqiBoard clone = new XiangqiBoard();
        System.arraycopy(this.cells, 0, clone.cells, 0, CELLS);
        clone.redGeneralIdx = this.redGeneralIdx;
        clone.blackGeneralIdx = this.blackGeneralIdx;
        clone.turn = this.turn;
        clone.zobristHash = this.zobristHash;
        clone.initialHash = this.initialHash;
        clone.noCaptureHalfMoves = this.noCaptureHalfMoves;
        clone.status = this.status;
        clone.endReason = this.endReason;
        clone.lastFromCol = this.lastFromCol;
        clone.lastFromRow = this.lastFromRow;
        clone.lastToCol = this.lastToCol;
        clone.lastToRow = this.lastToRow;
        clone.history.clear();
        clone.history.addAll(this.history);
        return clone;
    }

    public void clear() {
        Arrays.fill(cells, XiangqiPiece.EMPTY);
        redGeneralIdx = -1;
        blackGeneralIdx = -1;
        turn = XiangqiSide.RED;
        noCaptureHalfMoves = 0;
        status = Status.ONGOING;
        endReason = EndReason.NONE;
        lastFromCol = lastFromRow = lastToCol = lastToRow = -1;
        history.clear();
        searchPly = 0;
        recomputeHash();
        initialHash = zobristHash;
    }

    public void resetStandard() {
        clear();
        // Red back rank (row 0)
        setRaw(0, 0, XiangqiPiece.RED_CHARIOT);
        setRaw(1, 0, XiangqiPiece.RED_HORSE);
        setRaw(2, 0, XiangqiPiece.RED_ELEPHANT);
        setRaw(3, 0, XiangqiPiece.RED_ADVISOR);
        setRaw(4, 0, XiangqiPiece.RED_GENERAL);
        setRaw(5, 0, XiangqiPiece.RED_ADVISOR);
        setRaw(6, 0, XiangqiPiece.RED_ELEPHANT);
        setRaw(7, 0, XiangqiPiece.RED_HORSE);
        setRaw(8, 0, XiangqiPiece.RED_CHARIOT);
        // Red cannons (row 2) & soldiers (row 3)
        setRaw(1, 2, XiangqiPiece.RED_CANNON);
        setRaw(7, 2, XiangqiPiece.RED_CANNON);
        for (int c = 0; c <= 8; c += 2) {
            setRaw(c, 3, XiangqiPiece.RED_SOLDIER);
        }

        // Black back rank (row 9)
        setRaw(0, 9, XiangqiPiece.BLACK_CHARIOT);
        setRaw(1, 9, XiangqiPiece.BLACK_HORSE);
        setRaw(2, 9, XiangqiPiece.BLACK_ELEPHANT);
        setRaw(3, 9, XiangqiPiece.BLACK_ADVISOR);
        setRaw(4, 9, XiangqiPiece.BLACK_GENERAL);
        setRaw(5, 9, XiangqiPiece.BLACK_ADVISOR);
        setRaw(6, 9, XiangqiPiece.BLACK_ELEPHANT);
        setRaw(7, 9, XiangqiPiece.BLACK_HORSE);
        setRaw(8, 9, XiangqiPiece.BLACK_CHARIOT);
        // Black cannons (row 7) & soldiers (row 6)
        setRaw(1, 7, XiangqiPiece.BLACK_CANNON);
        setRaw(7, 7, XiangqiPiece.BLACK_CANNON);
        for (int c = 0; c <= 8; c += 2) {
            setRaw(c, 6, XiangqiPiece.BLACK_SOLDIER);
        }

        recomputeHash();
        initialHash = zobristHash;
    }

    private void setRaw(int col, int row, int piece) {
        int idx = XiangqiMove.index(col, row);
        cells[idx] = piece;
        if (piece == XiangqiPiece.RED_GENERAL) {
            redGeneralIdx = idx;
        } else if (piece == XiangqiPiece.BLACK_GENERAL) {
            blackGeneralIdx = idx;
        }
    }

    public void setPiece(int col, int row, int piece) {
        if (!inBounds(col, row)) {
            return;
        }
        int idx = XiangqiMove.index(col, row);
        int old = cells[idx];
        if (old == XiangqiPiece.RED_GENERAL) {
            redGeneralIdx = -1;
        } else if (old == XiangqiPiece.BLACK_GENERAL) {
            blackGeneralIdx = -1;
        }
        cells[idx] = piece;
        if (piece == XiangqiPiece.RED_GENERAL) {
            redGeneralIdx = idx;
        } else if (piece == XiangqiPiece.BLACK_GENERAL) {
            blackGeneralIdx = idx;
        }
        recomputeHash();
    }

    public void setTurn(XiangqiSide turn) {
        if (turn != null && this.turn != turn) {
            this.turn = turn;
            recomputeHash();
        }
    }

    public void recomputeHash() {
        long h = 0L;
        redGeneralIdx = -1;
        blackGeneralIdx = -1;
        for (int i = 0; i < CELLS; i++) {
            int p = cells[i];
            if (p != XiangqiPiece.EMPTY) {
                h ^= ZOBRIST_PIECES[i][XiangqiPiece.zobristSlot(p)];
                if (p == XiangqiPiece.RED_GENERAL) {
                    redGeneralIdx = i;
                } else if (p == XiangqiPiece.BLACK_GENERAL) {
                    blackGeneralIdx = i;
                }
            }
        }
        if (turn == XiangqiSide.BLACK) {
            h ^= ZOBRIST_BLACK_TURN;
        }
        zobristHash = h;
        if (history.isEmpty()) {
            initialHash = h;
        }
    }

    public static boolean inBounds(int col, int row) {
        return col >= 0 && col < COLS && row >= 0 && row < ROWS;
    }

    public static boolean inPalace(int col, int row, XiangqiSide side) {
        if (col < 3 || col > 5) {
            return false;
        }
        return side == XiangqiSide.RED ? (row >= 0 && row <= 2) : (row >= 7 && row <= 9);
    }

    public static boolean onOwnSide(int row, XiangqiSide side) {
        return side == XiangqiSide.RED ? (row >= 0 && row <= 4) : (row >= 5 && row <= 9);
    }

    public int pieceAt(int col, int row) {
        return inBounds(col, row) ? cells[XiangqiMove.index(col, row)] : XiangqiPiece.EMPTY;
    }

    public int pieceAtIdx(int idx) {
        return idx >= 0 && idx < CELLS ? cells[idx] : XiangqiPiece.EMPTY;
    }

    public int[] copyCells() {
        return cells.clone();
    }

    public XiangqiSide turn() {
        return turn;
    }

    public long zobristHash() {
        return zobristHash;
    }

    public int getNoCaptureHalfMoves() {
        return noCaptureHalfMoves;
    }

    public int getPlyCount() {
        return history.size();
    }

    public Status status() {
        return status;
    }

    public boolean isOngoing() {
        return status == Status.ONGOING;
    }

    public EndReason endReason() {
        return endReason;
    }

    public XiangqiSide winner() {
        if (status == Status.RED_WIN) return XiangqiSide.RED;
        if (status == Status.BLACK_WIN) return XiangqiSide.BLACK;
        return null;
    }

    public int lastFromCol() { return lastFromCol; }
    public int lastFromRow() { return lastFromRow; }
    public int lastToCol() { return lastToCol; }
    public int lastToRow() { return lastToRow; }

    public int generalIndex(XiangqiSide side) {
        return side == XiangqiSide.RED ? redGeneralIdx : blackGeneralIdx;
    }

    public boolean generalsFaceEachOther() {
        if (redGeneralIdx < 0 || blackGeneralIdx < 0) {
            return false;
        }
        int rCol = XiangqiMove.colOf(redGeneralIdx);
        int bCol = XiangqiMove.colOf(blackGeneralIdx);
        if (rCol != bCol) {
            return false;
        }
        int rRow = XiangqiMove.rowOf(redGeneralIdx);
        int bRow = XiangqiMove.rowOf(blackGeneralIdx);
        int minR = Math.min(rRow, bRow) + 1;
        int maxR = Math.max(rRow, bRow);
        for (int r = minR; r < maxR; r++) {
            if (cells[XiangqiMove.index(rCol, r)] != XiangqiPiece.EMPTY) {
                return false;
            }
        }
        return true;
    }

    public boolean isInCheck(XiangqiSide side) {
        int gIdx = generalIndex(side);
        if (gIdx < 0) {
            return false;
        }
        if (generalsFaceEachOther()) {
            return true;
        }
        int gx = XiangqiMove.colOf(gIdx);
        int gy = XiangqiMove.rowOf(gIdx);
        XiangqiSide opp = side.opposite();
        int oppChariot = XiangqiPiece.of(opp, XiangqiPieceType.CHARIOT);
        int oppCannon = XiangqiPiece.of(opp, XiangqiPieceType.CANNON);
        int oppHorse = XiangqiPiece.of(opp, XiangqiPieceType.HORSE);
        int oppSoldier = XiangqiPiece.of(opp, XiangqiPieceType.SOLDIER);

        // 1. Orthogonal Chariot & Cannon attacks
        for (int dir = 0; dir < 4; dir++) {
            int dx = ORTHO_DX[dir];
            int dy = ORTHO_DY[dir];
            int cx = gx + dx;
            int cy = gy + dy;
            boolean jumped = false;
            while (inBounds(cx, cy)) {
                int p = cells[XiangqiMove.index(cx, cy)];
                if (p != XiangqiPiece.EMPTY) {
                    if (!jumped) {
                        if (p == oppChariot) {
                            return true;
                        }
                        jumped = true;
                    } else {
                        if (p == oppCannon) {
                            return true;
                        }
                        break;
                    }
                }
                cx += dx;
                cy += dy;
            }
        }

        // 2. Opposing Horse attacks (horse leg sits at (gx + sign(dx), gy + sign(dy)))
        for (int i = 0; i < 8; i++) {
            int hx = gx + HORSE_DX[i];
            int hy = gy + HORSE_DY[i];
            if (!inBounds(hx, hy)) {
                continue;
            }
            if (cells[XiangqiMove.index(hx, hy)] == oppHorse) {
                int legX = gx + (HORSE_DX[i] > 0 ? 1 : -1);
                int legY = gy + (HORSE_DY[i] > 0 ? 1 : -1);
                if (cells[XiangqiMove.index(legX, legY)] == XiangqiPiece.EMPTY) {
                    return true;
                }
            }
        }

        // 3. Opposing Soldier attacks
        int fwdRow = side == XiangqiSide.RED ? gy + 1 : gy - 1;
        if (inBounds(gx, fwdRow) && cells[XiangqiMove.index(gx, fwdRow)] == oppSoldier) {
            return true;
        }
        if (onOwnSide(gy, side)) {
            if (inBounds(gx - 1, gy) && cells[XiangqiMove.index(gx - 1, gy)] == oppSoldier) {
                return true;
            }
            if (inBounds(gx + 1, gy) && cells[XiangqiMove.index(gx + 1, gy)] == oppSoldier) {
                return true;
            }
        }
        return false;
    }

    public List<XiangqiMove> generateLegalMoves() {
        int[] packed = new int[MAX_LEGAL_MOVES];
        int count = generateLegalMovesPacked(packed);
        List<XiangqiMove> list = new ArrayList<XiangqiMove>(count);
        for (int i = 0; i < count; i++) {
            int p = packed[i];
            int fromIdx = XiangqiMove.fromOf(p);
            int toIdx = XiangqiMove.toOf(p);
            list.add(new XiangqiMove(
                    XiangqiMove.colOf(fromIdx), XiangqiMove.rowOf(fromIdx),
                    XiangqiMove.colOf(toIdx), XiangqiMove.rowOf(toIdx),
                    cells[fromIdx], cells[toIdx]));
        }
        return list;
    }

    public int generateLegalMovesPacked(int[] out) {
        return generateMovesInternal(out, false);
    }

    public int generateCaptureMovesPacked(int[] out) {
        return generateMovesInternal(out, true);
    }

    private int generateMovesInternal(int[] out, boolean capturesOnly) {
        int[] pseudo = new int[MAX_LEGAL_MOVES];
        int pseudoCount = generatePseudoMoves(turn, pseudo, capturesOnly);
        int count = 0;
        XiangqiSide mover = turn;
        for (int i = 0; i < pseudoCount; i++) {
            int pm = pseudo[i];
            makeMovePacked(pm);
            boolean illegal = isInCheck(mover);
            unmakeMove();
            if (!illegal && count < out.length) {
                out[count++] = pm;
            }
        }
        return count;
    }

    public boolean hasAnyLegalMove() {
        int[] pseudo = new int[MAX_LEGAL_MOVES];
        int pseudoCount = generatePseudoMoves(turn, pseudo, false);
        XiangqiSide mover = turn;
        for (int i = 0; i < pseudoCount; i++) {
            makeMovePacked(pseudo[i]);
            boolean illegal = isInCheck(mover);
            unmakeMove();
            if (!illegal) {
                return true;
            }
        }
        return false;
    }

    public boolean isLegalMove(int fromCol, int fromRow, int toCol, int toRow) {
        if (!isOngoing() || !inBounds(fromCol, fromRow) || !inBounds(toCol, toRow)) {
            return false;
        }
        if (fromCol == toCol && fromRow == toRow) {
            return false;
        }
        int fromIdx = XiangqiMove.index(fromCol, fromRow);
        int toIdx = XiangqiMove.index(toCol, toRow);
        int piece = cells[fromIdx];
        if (!XiangqiPiece.isSide(piece, turn)) {
            return false;
        }
        int target = cells[toIdx];
        if (XiangqiPiece.isSide(target, turn)) {
            return false;
        }
        if (!isPieceGeometryValid(piece, fromCol, fromRow, toCol, toRow, target != XiangqiPiece.EMPTY)) {
            return false;
        }
        int pm = XiangqiMove.pack(fromIdx, toIdx);
        XiangqiSide mover = turn;
        makeMovePacked(pm);
        boolean illegal = isInCheck(mover);
        unmakeMove();
        return !illegal;
    }

    private boolean isPieceGeometryValid(int piece, int fc, int fr, int tc, int tr, boolean capture) {
        XiangqiSide side = XiangqiPiece.sideOf(piece);
        XiangqiPieceType type = XiangqiPiece.typeOf(piece);
        int dc = tc - fc;
        int dr = tr - fr;
        int adc = Math.abs(dc);
        int adr = Math.abs(dr);

        switch (type) {
            case GENERAL:
                return inPalace(tc, tr, side) && (adc + adr == 1);
            case ADVISOR:
                return inPalace(tc, tr, side) && adc == 1 && adr == 1;
            case ELEPHANT:
                if (!onOwnSide(tr, side) || adc != 2 || adr != 2) {
                    return false;
                }
                return cells[XiangqiMove.index(fc + dc / 2, fr + dr / 2)] == XiangqiPiece.EMPTY;
            case HORSE:
                if (!((adc == 1 && adr == 2) || (adc == 2 && adr == 1))) {
                    return false;
                }
                int legCol = fc + (adc == 2 ? Integer.signum(dc) : 0);
                int legRow = fr + (adr == 2 ? Integer.signum(dr) : 0);
                return cells[XiangqiMove.index(legCol, legRow)] == XiangqiPiece.EMPTY;
            case CHARIOT:
                return (fc == tc || fr == tr) && countBetween(fc, fr, tc, tr) == 0;
            case CANNON:
                if (fc != tc && fr != tr) {
                    return false;
                }
                int between = countBetween(fc, fr, tc, tr);
                return capture ? (between == 1) : (between == 0);
            case SOLDIER:
                int fwd = side == XiangqiSide.RED ? 1 : -1;
                if (dr == fwd && dc == 0) {
                    return true;
                }
                return !onOwnSide(fr, side) && dr == 0 && adc == 1;
            default:
                return false;
        }
    }

    private int countBetween(int fc, int fr, int tc, int tr) {
        int stepC = Integer.compare(tc, fc);
        int stepR = Integer.compare(tr, fr);
        int c = fc + stepC;
        int r = fr + stepR;
        int count = 0;
        while (c != tc || r != tr) {
            if (cells[XiangqiMove.index(c, r)] != XiangqiPiece.EMPTY) {
                count++;
            }
            c += stepC;
            r += stepR;
        }
        return count;
    }

    private int generatePseudoMoves(XiangqiSide side, int[] out, boolean capturesOnly) {
        int count = 0;
        for (int idx = 0; idx < CELLS; idx++) {
            int piece = cells[idx];
            if (!XiangqiPiece.isSide(piece, side)) {
                continue;
            }
            int col = XiangqiMove.colOf(idx);
            int row = XiangqiMove.rowOf(idx);
            XiangqiPieceType type = XiangqiPiece.typeOf(piece);
            switch (type) {
                case GENERAL:
                    for (int d = 0; d < 4; d++) {
                        int nc = col + ORTHO_DX[d];
                        int nr = row + ORTHO_DY[d];
                        if (inBounds(nc, nr) && inPalace(nc, nr, side)) {
                            count = tryAddStep(idx, nc, nr, side, capturesOnly, out, count);
                        }
                    }
                    break;
                case ADVISOR:
                    for (int d = 0; d < 4; d++) {
                        int nc = col + ADVISOR_DX[d];
                        int nr = row + ADVISOR_DY[d];
                        if (inBounds(nc, nr) && inPalace(nc, nr, side)) {
                            count = tryAddStep(idx, nc, nr, side, capturesOnly, out, count);
                        }
                    }
                    break;
                case ELEPHANT:
                    for (int d = 0; d < 4; d++) {
                        int nc = col + ELEPHANT_DX[d];
                        int nr = row + ELEPHANT_DY[d];
                        if (inBounds(nc, nr) && onOwnSide(nr, side)) {
                            int eyeIdx = XiangqiMove.index(col + ELEPHANT_DX[d] / 2, row + ELEPHANT_DY[d] / 2);
                            if (cells[eyeIdx] == XiangqiPiece.EMPTY) {
                                count = tryAddStep(idx, nc, nr, side, capturesOnly, out, count);
                            }
                        }
                    }
                    break;
                case HORSE:
                    for (int d = 0; d < 8; d++) {
                        int nc = col + HORSE_DX[d];
                        int nr = row + HORSE_DY[d];
                        if (inBounds(nc, nr)) {
                            int legIdx = XiangqiMove.index(col + HORSE_LEG_DX[d], row + HORSE_LEG_DY[d]);
                            if (cells[legIdx] == XiangqiPiece.EMPTY) {
                                count = tryAddStep(idx, nc, nr, side, capturesOnly, out, count);
                            }
                        }
                    }
                    break;
                case CHARIOT:
                    for (int d = 0; d < 4; d++) {
                        int nc = col + ORTHO_DX[d];
                        int nr = row + ORTHO_DY[d];
                        while (inBounds(nc, nr)) {
                            int targetIdx = XiangqiMove.index(nc, nr);
                            int target = cells[targetIdx];
                            if (target == XiangqiPiece.EMPTY) {
                                if (!capturesOnly && count < out.length) {
                                    out[count++] = XiangqiMove.pack(idx, targetIdx);
                                }
                            } else {
                                if (!XiangqiPiece.isSide(target, side) && count < out.length) {
                                    out[count++] = XiangqiMove.pack(idx, targetIdx);
                                }
                                break;
                            }
                            nc += ORTHO_DX[d];
                            nr += ORTHO_DY[d];
                        }
                    }
                    break;
                case CANNON:
                    for (int d = 0; d < 4; d++) {
                        int nc = col + ORTHO_DX[d];
                        int nr = row + ORTHO_DY[d];
                        boolean jumped = false;
                        while (inBounds(nc, nr)) {
                            int targetIdx = XiangqiMove.index(nc, nr);
                            int target = cells[targetIdx];
                            if (!jumped) {
                                if (target == XiangqiPiece.EMPTY) {
                                    if (!capturesOnly && count < out.length) {
                                        out[count++] = XiangqiMove.pack(idx, targetIdx);
                                    }
                                } else {
                                    jumped = true;
                                }
                            } else if (target != XiangqiPiece.EMPTY) {
                                if (!XiangqiPiece.isSide(target, side) && count < out.length) {
                                    out[count++] = XiangqiMove.pack(idx, targetIdx);
                                }
                                break;
                            }
                            nc += ORTHO_DX[d];
                            nr += ORTHO_DY[d];
                        }
                    }
                    break;
                case SOLDIER:
                    int fwd = side == XiangqiSide.RED ? 1 : -1;
                    if (inBounds(col, row + fwd)) {
                        count = tryAddStep(idx, col, row + fwd, side, capturesOnly, out, count);
                    }
                    if (!onOwnSide(row, side)) {
                        if (inBounds(col - 1, row)) {
                            count = tryAddStep(idx, col - 1, row, side, capturesOnly, out, count);
                        }
                        if (inBounds(col + 1, row)) {
                            count = tryAddStep(idx, col + 1, row, side, capturesOnly, out, count);
                        }
                    }
                    break;
                default:
                    break;
            }
        }
        return count;
    }

    private int tryAddStep(int fromIdx, int tc, int tr, XiangqiSide side, boolean capturesOnly, int[] out, int count) {
        int toIdx = XiangqiMove.index(tc, tr);
        int target = cells[toIdx];
        if (XiangqiPiece.isSide(target, side)) {
            return count;
        }
        if (capturesOnly && target == XiangqiPiece.EMPTY) {
            return count;
        }
        if (count < out.length) {
            out[count++] = XiangqiMove.pack(fromIdx, toIdx);
        }
        return count;
    }

    /** Fast stack-based move execution for AI search (no history mutation). */
    public void makeMovePacked(int packedMove) {
        int fromIdx = XiangqiMove.fromOf(packedMove);
        int toIdx = XiangqiMove.toOf(packedMove);
        int moved = cells[fromIdx];
        int captured = cells[toIdx];

        SearchUndo undo = searchStack[searchPly++];
        undo.packedMove = packedMove;
        undo.captured = captured;
        undo.noCaptureHalfMoves = noCaptureHalfMoves;
        undo.prevHash = zobristHash;
        undo.prevRedGeneral = redGeneralIdx;
        undo.prevBlackGeneral = blackGeneralIdx;

        long h = zobristHash;
        h ^= ZOBRIST_PIECES[fromIdx][XiangqiPiece.zobristSlot(moved)];
        if (captured != XiangqiPiece.EMPTY) {
            h ^= ZOBRIST_PIECES[toIdx][XiangqiPiece.zobristSlot(captured)];
            noCaptureHalfMoves = 0;
        } else {
            noCaptureHalfMoves++;
        }
        h ^= ZOBRIST_PIECES[toIdx][XiangqiPiece.zobristSlot(moved)];
        h ^= ZOBRIST_BLACK_TURN;
        zobristHash = h;

        cells[fromIdx] = XiangqiPiece.EMPTY;
        cells[toIdx] = moved;
        if (moved == XiangqiPiece.RED_GENERAL) {
            redGeneralIdx = toIdx;
        } else if (moved == XiangqiPiece.BLACK_GENERAL) {
            blackGeneralIdx = toIdx;
        }
        if (captured == XiangqiPiece.RED_GENERAL) {
            redGeneralIdx = -1;
        } else if (captured == XiangqiPiece.BLACK_GENERAL) {
            blackGeneralIdx = -1;
        }
        turn = turn.opposite();
    }

    public void unmakeMove() {
        SearchUndo undo = searchStack[--searchPly];
        int fromIdx = XiangqiMove.fromOf(undo.packedMove);
        int toIdx = XiangqiMove.toOf(undo.packedMove);
        int moved = cells[toIdx];

        cells[fromIdx] = moved;
        cells[toIdx] = undo.captured;
        noCaptureHalfMoves = undo.noCaptureHalfMoves;
        zobristHash = undo.prevHash;
        redGeneralIdx = undo.prevRedGeneral;
        blackGeneralIdx = undo.prevBlackGeneral;
        turn = turn.opposite();
    }

    public XiangqiMoveEvent applyMove(int fromCol, int fromRow, int toCol, int toRow, boolean goodMove, XiangqiRules rules) {
        if (!isLegalMove(fromCol, fromRow, toCol, toRow)) {
            return null;
        }
        int fromIdx = XiangqiMove.index(fromCol, fromRow);
        int toIdx = XiangqiMove.index(toCol, toRow);
        int moved = cells[fromIdx];
        int captured = cells[toIdx];
        int prevNoCap = noCaptureHalfMoves;
        long hashBefore = zobristHash;
        XiangqiSide mover = turn;

        int packed = XiangqiMove.pack(fromIdx, toIdx);
        makeMovePacked(packed);
        searchPly--; // keep search stack empty for normal game progression

        lastFromCol = fromCol;
        lastFromRow = fromRow;
        lastToCol = toCol;
        lastToRow = toRow;

        boolean deliveredCheck = isInCheck(turn);
        history.add(new HistoryEntry(packed, captured, prevNoCap, hashBefore, zobristHash, mover, deliveredCheck));

        boolean defenderHasMove = hasAnyLegalMove();
        if (!defenderHasMove) {
            status = mover == XiangqiSide.RED ? Status.RED_WIN : Status.BLACK_WIN;
            endReason = deliveredCheck ? EndReason.CHECKMATE : EndReason.STALEMATE;
        } else {
            int repeatCount = countRepetitions(zobristHash);
            if (repeatCount >= 3) {
                boolean perpetualCheck = rules != null && rules.isPerpetualCheckLoss();
                if (perpetualCheck && isPerpetualCheckingInCycle(mover, zobristHash)) {
                    status = mover == XiangqiSide.RED ? Status.BLACK_WIN : Status.RED_WIN;
                    endReason = EndReason.PERPETUAL_CHECK_LOSS;
                } else if (perpetualCheck && isPerpetualCheckingInCycle(mover.opposite(), zobristHash)) {
                    status = mover == XiangqiSide.RED ? Status.RED_WIN : Status.BLACK_WIN;
                    endReason = EndReason.PERPETUAL_CHECK_LOSS;
                } else {
                    status = Status.DRAW;
                    endReason = EndReason.THREEFOLD_DRAW;
                }
            } else if (rules != null && rules.isNaturalLimitEnabled()
                    && noCaptureHalfMoves >= rules.getNaturalLimitMoves() * 2) {
                status = Status.DRAW;
                endReason = EndReason.NATURAL_LIMIT_DRAW;
            }
        }

        return buildMoveEvent(mover, fromCol, fromRow, toCol, toRow, moved, captured, deliveredCheck, goodMove);
    }

    private XiangqiMoveEvent buildMoveEvent(XiangqiSide mover,
                                            int fromCol,
                                            int fromRow,
                                            int toCol,
                                            int toRow,
                                            int moved,
                                            int captured,
                                            boolean deliveredCheck,
                                            boolean goodMove) {
        EnumSet<XiangqiMoveEvent.Type> tags = EnumSet.noneOf(XiangqiMoveEvent.Type.class);
        XiangqiMoveEvent.Type primary = XiangqiMoveEvent.Type.MOVE;

        if (captured != XiangqiPiece.EMPTY) {
            tags.add(XiangqiMoveEvent.Type.CAPTURE);
            primary = XiangqiMoveEvent.Type.CAPTURE;
            XiangqiPieceType movedType = XiangqiPiece.typeOf(moved);
            XiangqiPieceType capType = XiangqiPiece.typeOf(captured);
            if (movedType == XiangqiPieceType.CANNON) {
                tags.add(XiangqiMoveEvent.Type.CANNON_CAPTURE);
                primary = XiangqiMoveEvent.Type.CANNON_CAPTURE;
            }
            if (capType != null && capType.isMajor()) {
                tags.add(XiangqiMoveEvent.Type.CAPTURE_MAJOR);
                if (primary != XiangqiMoveEvent.Type.CANNON_CAPTURE) {
                    primary = XiangqiMoveEvent.Type.CAPTURE_MAJOR;
                }
            }
        } else {
            tags.add(XiangqiMoveEvent.Type.MOVE);
        }

        if (deliveredCheck) {
            tags.add(XiangqiMoveEvent.Type.CHECK);
            primary = XiangqiMoveEvent.Type.CHECK;
        }
        if (goodMove) {
            tags.add(XiangqiMoveEvent.Type.GOOD_MOVE);
        }

        if (status == Status.RED_WIN || status == Status.BLACK_WIN) {
            tags.add(XiangqiMoveEvent.Type.WIN);
            tags.add(XiangqiMoveEvent.Type.LOSE);
            if (endReason == EndReason.CHECKMATE) {
                tags.add(XiangqiMoveEvent.Type.CHECKMATE);
                primary = XiangqiMoveEvent.Type.CHECKMATE;
            } else if (endReason == EndReason.STALEMATE) {
                tags.add(XiangqiMoveEvent.Type.STALEMATE);
                primary = XiangqiMoveEvent.Type.STALEMATE;
            } else {
                primary = XiangqiMoveEvent.Type.WIN;
            }
        } else if (status == Status.DRAW) {
            tags.add(XiangqiMoveEvent.Type.DRAW);
            primary = XiangqiMoveEvent.Type.DRAW;
        }

        return new XiangqiMoveEvent(primary, tags, mover, winner(),
                fromCol, fromRow, toCol, toRow, moved, captured, goodMove, endReason.key);
    }

    public int countRepetitions(long hash) {
        int count = (initialHash == hash) ? 1 : 0;
        for (int i = 0; i < history.size(); i++) {
            if (history.get(i).hashAfter == hash) {
                count++;
            }
        }
        return count;
    }

    private boolean isPerpetualCheckingInCycle(XiangqiSide suspect, long targetHash) {
        int firstCycleIdx = -1;
        for (int i = history.size() - 1; i >= 0; i--) {
            if (history.get(i).hashBefore == targetHash || (i == 0 && initialHash == targetHash)) {
                firstCycleIdx = i;
                break;
            }
        }
        if (firstCycleIdx < 0) {
            return false;
        }
        int suspectMoves = 0;
        for (int i = firstCycleIdx; i < history.size(); i++) {
            HistoryEntry e = history.get(i);
            if (e.mover == suspect) {
                suspectMoves++;
                if (!e.deliveredCheck) {
                    return false;
                }
            }
        }
        return suspectMoves >= 2;
    }

    public boolean canUndo(int plies) {
        return isOngoing() && plies > 0 && history.size() >= plies;
    }

    public XiangqiMoveEvent undoPlies(int plies, XiangqiSide requester) {
        if (!canUndo(plies)) {
            return null;
        }
        for (int k = 0; k < plies; k++) {
            HistoryEntry last = history.remove(history.size() - 1);
            int fromIdx = XiangqiMove.fromOf(last.packedMove);
            int toIdx = XiangqiMove.toOf(last.packedMove);
            int moved = cells[toIdx];
            cells[fromIdx] = moved;
            cells[toIdx] = last.capturedPiece;
            noCaptureHalfMoves = last.prevNoCaptureHalfMoves;
            zobristHash = last.hashBefore;
            turn = last.mover;
        }
        recomputeHash();
        if (history.isEmpty()) {
            lastFromCol = lastFromRow = lastToCol = lastToRow = -1;
        } else {
            HistoryEntry top = history.get(history.size() - 1);
            int f = XiangqiMove.fromOf(top.packedMove);
            int t = XiangqiMove.toOf(top.packedMove);
            lastFromCol = XiangqiMove.colOf(f);
            lastFromRow = XiangqiMove.rowOf(f);
            lastToCol = XiangqiMove.colOf(t);
            lastToRow = XiangqiMove.rowOf(t);
        }
        return XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.UNDO, requester, null, "undo");
    }

    public XiangqiMoveEvent resign(XiangqiSide side) {
        if (!isOngoing() || side == null) {
            return null;
        }
        status = side == XiangqiSide.RED ? Status.BLACK_WIN : Status.RED_WIN;
        endReason = EndReason.RESIGN;
        return XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.RESIGN, side, winner(), endReason.key);
    }

    public XiangqiMoveEvent timeout(XiangqiSide side) {
        if (!isOngoing() || side == null) {
            return null;
        }
        status = side == XiangqiSide.RED ? Status.BLACK_WIN : Status.RED_WIN;
        endReason = EndReason.TIMEOUT;
        return XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.LOSE, side, winner(), endReason.key);
    }

    public XiangqiMoveEvent agreeDraw(XiangqiSide requester) {
        if (!isOngoing()) {
            return null;
        }
        status = Status.DRAW;
        endReason = EndReason.AGREED_DRAW;
        return XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.DRAW, requester, null, endReason.key);
    }

    public void writeNbt(NbtCompound tag) {
        tag.putIntArray("xqCells", cells);
        tag.putInt("xqTurn", turn.id);
        tag.putInt("xqNoCap", noCaptureHalfMoves);
        tag.putInt("xqStatus", status.ordinal());
        tag.putInt("xqReason", endReason.ordinal());
        tag.putInt("xqLastFromCol", lastFromCol);
        tag.putInt("xqLastFromRow", lastFromRow);
        tag.putInt("xqLastToCol", lastToCol);
        tag.putInt("xqLastToRow", lastToRow);
    }

    public void readNbt(NbtCompound tag) {
        if (tag == null || !tag.contains("xqCells")) {
            return;
        }
        int[] loaded = tag.getIntArray("xqCells");
        if (loaded.length == CELLS) {
            System.arraycopy(loaded, 0, cells, 0, CELLS);
        }
        turn = XiangqiSide.byId(tag.getInt("xqTurn"));
        noCaptureHalfMoves = tag.getInt("xqNoCap");
        Status[] st = Status.values();
        int stOrd = tag.getInt("xqStatus");
        status = stOrd >= 0 && stOrd < st.length ? st[stOrd] : Status.ONGOING;
        endReason = EndReason.byOrdinal(tag.getInt("xqReason"));
        lastFromCol = tag.contains("xqLastFromCol") ? tag.getInt("xqLastFromCol") : -1;
        lastFromRow = tag.contains("xqLastFromRow") ? tag.getInt("xqLastFromRow") : -1;
        lastToCol = tag.contains("xqLastToCol") ? tag.getInt("xqLastToCol") : -1;
        lastToRow = tag.contains("xqLastToRow") ? tag.getInt("xqLastToRow") : -1;
        history.clear();
        searchPly = 0;
        recomputeHash();
        initialHash = zobristHash;
    }
}
