package io.github.hiroaaaa.ballsports.xiangqi.core;

/**
 * Signed integer piece encoding: 0 = EMPTY, +1..+7 = RED, -1..-7 = BLACK.
 */
public final class XiangqiPiece {

    public static final int EMPTY = 0;

    public static final int RED_GENERAL = 1;
    public static final int RED_ADVISOR = 2;
    public static final int RED_ELEPHANT = 3;
    public static final int RED_CHARIOT = 4;
    public static final int RED_HORSE = 5;
    public static final int RED_CANNON = 6;
    public static final int RED_SOLDIER = 7;

    public static final int BLACK_GENERAL = -1;
    public static final int BLACK_ADVISOR = -2;
    public static final int BLACK_ELEPHANT = -3;
    public static final int BLACK_CHARIOT = -4;
    public static final int BLACK_HORSE = -5;
    public static final int BLACK_CANNON = -6;
    public static final int BLACK_SOLDIER = -7;

    private static final int[] ALL_FOURTEEN = {
            RED_GENERAL, RED_ADVISOR, RED_ELEPHANT, RED_CHARIOT, RED_HORSE, RED_CANNON, RED_SOLDIER,
            BLACK_GENERAL, BLACK_ADVISOR, BLACK_ELEPHANT, BLACK_CHARIOT, BLACK_HORSE, BLACK_CANNON, BLACK_SOLDIER
    };

    private XiangqiPiece() {
    }

    public static int of(XiangqiSide side, XiangqiPieceType type) {
        if (side == null || type == null) {
            return EMPTY;
        }
        return side == XiangqiSide.RED ? type.id : -type.id;
    }

    public static boolean isEmpty(int piece) {
        return piece == EMPTY;
    }

    public static boolean isValid(int piece) {
        return piece >= -7 && piece <= 7 && piece != 0;
    }

    public static boolean isRed(int piece) {
        return piece > 0 && piece <= 7;
    }

    public static boolean isBlack(int piece) {
        return piece < 0 && piece >= -7;
    }

    public static boolean isSide(int piece, XiangqiSide side) {
        if (side == XiangqiSide.RED) {
            return isRed(piece);
        }
        if (side == XiangqiSide.BLACK) {
            return isBlack(piece);
        }
        return false;
    }

    public static XiangqiSide sideOf(int piece) {
        if (piece > 0) {
            return XiangqiSide.RED;
        }
        if (piece < 0) {
            return XiangqiSide.BLACK;
        }
        return null;
    }

    public static XiangqiPieceType typeOf(int piece) {
        return XiangqiPieceType.byId(Math.abs(piece));
    }

    public static int zobristSlot(int piece) {
        if (piece < -7 || piece > 7) {
            return 7;
        }
        return piece + 7; // 0..14
    }

    /**
     * Maps valid signed piece codes (-7..-1, +1..+7) into dense array indices 0..14
     * (with slot 7 unused for EMPTY), returning -1 for empty or out-of-range values.
     */
    public static int slotOf(int piece) {
        return isValid(piece) ? (piece + 7) : -1;
    }

    public static String textureKey(int piece) {
        XiangqiSide side = sideOf(piece);
        XiangqiPieceType type = typeOf(piece);
        if (side == null || type == null) {
            return "";
        }
        return side.key + "_" + type.key;
    }

    public static String texturePath(int piece) {
        if (!isValid(piece)) {
            return null;
        }
        String key = textureKey(piece);
        return key.isEmpty() ? null : "textures/xiangqi/piece_" + key + ".png";
    }

    public static String glyph(int piece) {
        XiangqiSide side = sideOf(piece);
        XiangqiPieceType type = typeOf(piece);
        return (side != null && type != null) ? type.glyph(side) : "";
    }

    public static int[] allFourteenPieces() {
        return ALL_FOURTEEN.clone();
    }
}
