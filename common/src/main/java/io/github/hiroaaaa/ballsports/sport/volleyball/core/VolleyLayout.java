package io.github.hiroaaaa.ballsports.sport.volleyball.core;

public final class VolleyLayout {
    public static final class Rect {
        public final int left, top, right, bottom;

        Rect(int x, int y, int width, int height) {
            left = x-width/2;
            right = left+width;
            top = y;
            bottom = y+height;
        }

        public int overlap(Rect other) {
            return Math.max(0,Math.min(right,other.right)-Math.max(left,other.left))
                    * Math.max(0,Math.min(bottom,other.bottom)-Math.max(top,other.top));
        }
    }

    public final Rect power, stamina;

    public VolleyLayout(int width, int height, boolean match) {
        int y = match ? 42 : 38;
        power = new Rect(width/2,y,width,30);
        stamina = new Rect(width/2,Math.min(y+36,height/2-26),width,16);
    }
}
