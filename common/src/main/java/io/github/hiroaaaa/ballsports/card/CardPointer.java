package io.github.hiroaaaa.ballsports.card;

/** Relative mouse movement in scaled GUI units. */
public final class CardPointer {
    private double x,y;
    public int x() { return (int)x; }
    public int y() { return (int)y; }

    public void move(double dx,double dy,int width,int height,double sensitivity) {
        double gain=Math.max(.5,Math.min(2,sensitivity));
        x=Math.max(0,Math.min(width-1,x+dx*gain));
        y=Math.max(0,Math.min(height-1,y+dy*gain));
    }

    public static int hit(double mx,double my,int count,int left,int step,int size,java.util.function.IntUnaryOperator top) {
        if (mx<left || step<=0) return -1;
        for (int i=Math.min(count-1,(int)((mx-left)/step));i>=0;i--) {
            if (mx>=left+i*step+size) break;
            int y=top.applyAsInt(i);
            if (my>=y-3 && my<y+size*1.5) return i;
        }
        return -1;
    }
}
