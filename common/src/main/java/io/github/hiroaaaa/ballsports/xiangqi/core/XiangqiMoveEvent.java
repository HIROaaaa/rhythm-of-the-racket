package io.github.hiroaaaa.ballsports.xiangqi.core;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Structured transition event emitted on moves, captures, checks, end-of-game states,
 * undo, draw, and resignation for downstream Stage-2 voices, particles, and sounds.
 */
public final class XiangqiMoveEvent {

    public enum Type {
        START,
        MOVE,
        CAPTURE,
        CAPTURE_MAJOR,
        CANNON_CAPTURE,
        CHECK,
        CHECKMATE,
        STALEMATE,
        GOOD_MOVE,
        UNDO,
        DRAW,
        RESIGN,
        WIN,
        LOSE
    }

    public final Type primaryType;
    public final Set<Type> tags;
    public final XiangqiSide actor;
    public final XiangqiSide winner;
    public final int fromCol;
    public final int fromRow;
    public final int toCol;
    public final int toRow;
    public final int movedPiece;
    public final int capturedPiece;
    public final boolean goodMove;
    public final String reasonKey;

    public XiangqiMoveEvent(Type primaryType,
                            EnumSet<Type> tags,
                            XiangqiSide actor,
                            XiangqiSide winner,
                            int fromCol,
                            int fromRow,
                            int toCol,
                            int toRow,
                            int movedPiece,
                            int capturedPiece,
                            boolean goodMove,
                            String reasonKey) {
        this.primaryType = primaryType;
        this.tags = tags == null ? Collections.<Type>emptySet() : Collections.unmodifiableSet(EnumSet.copyOf(tags));
        this.actor = actor;
        this.winner = winner;
        this.fromCol = fromCol;
        this.fromRow = fromRow;
        this.toCol = toCol;
        this.toRow = toRow;
        this.movedPiece = movedPiece;
        this.capturedPiece = capturedPiece;
        this.goodMove = goodMove;
        this.reasonKey = reasonKey == null ? "" : reasonKey;
    }

    public boolean hasTag(Type type) {
        return tags.contains(type);
    }

    public static XiangqiMoveEvent simple(Type type, XiangqiSide actor, XiangqiSide winner, String reasonKey) {
        EnumSet<Type> set = EnumSet.of(type);
        if (winner != null) {
            set.add(Type.WIN);
            set.add(Type.LOSE);
        }
        return new XiangqiMoveEvent(type, set, actor, winner, -1, -1, -1, -1,
                XiangqiPiece.EMPTY, XiangqiPiece.EMPTY, false, reasonKey);
    }
}
