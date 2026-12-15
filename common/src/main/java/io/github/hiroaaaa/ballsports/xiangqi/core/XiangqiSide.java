package io.github.hiroaaaa.ballsports.xiangqi.core;

/**
 * Side in Chinese Chess (Xiangqi): Red moves first at rows 0..4, Black at rows 5..9.
 */
public enum XiangqiSide {
    RED(0, "red"),
    BLACK(1, "black");

    public final int id;
    public final String key;

    XiangqiSide(int id, String key) {
        this.id = id;
        this.key = key;
    }

    public XiangqiSide opposite() {
        return this == RED ? BLACK : RED;
    }

    public static XiangqiSide byId(int id) {
        return id == 1 ? BLACK : RED;
    }
}
