package io.github.hiroaaaa.ballsports.sport.volleyball.core;

public final class VolleyHall {
    public static final int DEPTH = 16, WIDTH = 16, HEIGHT = 22;

    public enum Part {
        PAD, PANEL, FRAME, WINDOW, WALL, ROOF, BEAM, STEEL, CHAIN, LAMP,
        SEAT, STEP, RAIL, PLATFORM, CHAIR, BENCH, MARK, TACTICS, CART, BALL, BACKING
    }

    public interface Sink {
        void put(int u, int w, int y, Part part);
    }

    private VolleyHall() {}

    public static void build(Sink sink) {
        for (int i=-DEPTH;i<=DEPTH;i++) for (int j=-WIDTH;j<=WIDTH;j++) {
            int u=Math.abs(i), w=Math.abs(j);
            int roof=HEIGHT-w/6;
            if (u==DEPTH || w==WIDTH) {
                for (int y=1;y<roof;y++) {
                    if (u==DEPTH && w<=1 && y<=4) continue;
                    boolean frame = (u==DEPTH ? w : u)%4==0 || u==DEPTH && (w==2 || w<2 && y==5);
                    sink.put(i,j,y,frame ? Part.FRAME : y<=2 ? Part.PAD : y<=5 ? Part.PANEL :
                            y>=10 && y<=16 ? Part.WINDOW : Part.WALL);
                }
            } else if (u%4==0) {
                sink.put(i,j,17,Part.BEAM);
                for (int y=18;y<roof;y++) {
                    if (w%6==0 || y==18+Math.min(w%6,6-w%6)) sink.put(i,j,y,Part.STEEL);
                }
            } else if (u%4==2 && (w==4 || w==11)) {
                int lamp=w==4 ? 18 : 16;
                for (int y=roof-1;y>lamp;y--) sink.put(i,j,y,Part.CHAIN);
                sink.put(i,j,lamp,Part.LAMP);
            }
            sink.put(i,j,roof,u%4!=0 && (w<=1 || w==7 || w==8) ? Part.WINDOW : Part.ROOF);

            if (u<=12 && w>=11 && w<=14) {
                int row=w-11;
                for (int y=1;y<=row;y++) sink.put(i,j,y,Part.PANEL);
                sink.put(i,j,row+1,u==0 || u==7 ? Part.STEP : Part.SEAT);
                if (u==12 || w==14) sink.put(i,j,row+2,Part.RAIL);
            }
            if (w==8 && u>=4 && u<=9) sink.put(i,j,1,Part.MARK);
            if (w==9 && u>=4 && u<=8) sink.put(i,j,1,Part.BENCH);
            if (w==9 && u==9) {
                sink.put(i,j,1,Part.FRAME);
                sink.put(i,j,2,Part.TACTICS);
            }
            if (w==9 && u==3) {
                sink.put(i,j,1,Part.CART);
                sink.put(i,j,2,Part.BALL);
            }
            if (j==9 && u<=2) for (int y=1;y<=4;y++)
                sink.put(i,j,y,u==2 || y==4 ? Part.FRAME : Part.BACKING);
        }
        for (int i=-1;i<=1;i++) {
            sink.put(i,-7,1,Part.STEEL);
            sink.put(i,-7,2,Part.PLATFORM);
            sink.put(i,-7,3,i==0 ? Part.CHAIR : Part.RAIL);
        }
        sink.put(0,-8,1,Part.PLATFORM);
    }
}
