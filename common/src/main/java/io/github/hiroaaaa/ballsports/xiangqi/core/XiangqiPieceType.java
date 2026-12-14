package io.github.hiroaaaa.ballsports.xiangqi.core;

/**
 * The seven Chinese Chess piece types with canonical material value and glyphs.
 */
public enum XiangqiPieceType {
    GENERAL(1, 10000, "general", "帥", "將"),
    ADVISOR(2, 200, "advisor", "仕", "士"),
    ELEPHANT(3, 200, "elephant", "相", "象"),
    CHARIOT(4, 900, "chariot", "俥", "車"),
    HORSE(5, 400, "horse", "傌", "馬"),
    CANNON(6, 450, "cannon", "炮", "砲"),
    SOLDIER(7, 100, "soldier", "兵", "卒");

    public final int id;
    public final int baseValue;
    public final String key;
    public final String redGlyph;
    public final String blackGlyph;

    XiangqiPieceType(int id, int baseValue, String key, String redGlyph, String blackGlyph) {
        this.id = id;
        this.baseValue = baseValue;
        this.key = key;
        this.redGlyph = redGlyph;
        this.blackGlyph = blackGlyph;
    }

    public boolean isMajor() {
        return this == CHARIOT || this == HORSE || this == CANNON;
    }

    public String glyph(XiangqiSide side) {
        return side == XiangqiSide.BLACK ? blackGlyph : redGlyph;
    }

    public static XiangqiPieceType byId(int id) {
        switch (id) {
            case 1: return GENERAL;
            case 2: return ADVISOR;
            case 3: return ELEPHANT;
            case 4: return CHARIOT;
            case 5: return HORSE;
            case 6: return CANNON;
            case 7: return SOLDIER;
            default: return null;
        }
    }
}
