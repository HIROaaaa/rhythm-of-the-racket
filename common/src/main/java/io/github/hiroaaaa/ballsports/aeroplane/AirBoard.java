package io.github.hiroaaaa.ballsports.aeroplane;

public final class AirBoard {
    private AirBoard() {}
    public static final int[] COLORS={0xd83945,0xe9ad22,0x237adb,0x16a478};
    public static final double UNIT=.119, TOP=.985;
    public static final double[] DIE_X={0,0,90,0,0,-90,180}, DIE_Z={0,0,0,90,-90,0,0};

    /** Center position on the 52-square outer circuit for square index {@code 0..51}. */
    public static double[] ringPoint(int square) {
        int sq=((square%52)+52)%52;
        double a=sq*Math.PI/26;
        return new double[]{-6.8*UNIT*Math.cos(a),-6.8*UNIT*Math.sin(a)};
    }

    public static double[] point(int id,int p) {
        int c=id/4;
        double x,z;
        if (p<0) {
            x=-6.95+(id%2)*1.36;
            z=-6.95+(id%4/2)*1.36;
        } else if (p==0) {
            x=-7.22; z=-2.72;
        } else if (p<=50) {
            return ringPoint(AirGame.square(c,p));
        } else {
            x=p-57;
            z=0;
        }
        while (c-->0) { double t=x; x=-z; z=t; }
        return new double[]{x*UNIT,z*UNIT};
    }

    public static double[] slot(int[] planes,int id) {
        int p=planes[id], n=0, rank=0;
        double[] xy=point(id,p);
        if (p>=0) for (int j=id/4*4;j<id/4*4+4;j++) if (planes[j]==p) {
            n++;
            if (j<id) rank++;
        }
        if (n>1) {
            xy[0]+=.031*Math.cos(rank*2*Math.PI/n);
            xy[1]+=.031*Math.sin(rank*2*Math.PI/n);
        }
        return new double[]{xy[0],TOP+.032*rank,xy[1]};
    }

    public static double smooth(double t) {
        t=Math.min(1,Math.max(0,t));
        return t*t*(3-2*t);
    }

    public static double bounce(double t) {
        double u=t<.55?t/.55:t<.8?(t-.55)/.25:(t-.8)/.2;
        return 4*u*(1-u)*(t<.55?.46:t<.8?.13:.04);
    }

    public static int pick(int[] planes,int legal,double[] origin,double[] direction) {
        double nearest=10;
        int hit=-1;
        for (int i=0;i<16;i++) if ((legal>>i&1)!=0) {
            double[] center=slot(planes,i);
            center[1]+=.032;
            double near=0, far=nearest;
            for (int axis=0;axis<3;axis++) {
                double d=direction[axis], gap=center[axis]-origin[axis], r=axis==1?.042:.054;
                if (Math.abs(d)<1e-9) {
                    if (Math.abs(gap)>r) far=-1;
                } else {
                    near=Math.max(near,gap/d-r/Math.abs(d));
                    far=Math.min(far,gap/d+r/Math.abs(d));
                }
            }
            if (near<=far) { nearest=near; hit=i; }
        }
        return hit;
    }

    public static final class View {
        public int mode;
        public double raised,vertical,yaw,zoom=1;
        private double origin,target,elapsed=8,goal=1;
        private boolean dragging;
        /** Maps GLFW key codes for Q (81), E (69), and R (82) to 90-degree yaw steps (+1 left, -1 right, 0 reset). */
        public static int quarterForKey(int glfwKey) {
            return glfwKey==81?1:glfwKey==69?-1:0;
        }
        public void rotate(int quarter) {
            dragging=false;
            origin=yaw;
            target=quarter==0?yaw-Math.IEEEremainder(yaw,360):target+90*quarter;
            elapsed=0;
        }
        public void drag(double dx) {
            if (!dragging) target=yaw;
            dragging=true;
            target+=dx*.24;
        }
        public void scroll(double amount) { goal=Math.max(.48,Math.min(6,goal*Math.pow(1.16,amount))); }
        public void cycle() { mode=(mode+1)%3; }
        public void step(double dt) {
            double f=1-Math.exp(-12*dt);
            zoom+=(goal-zoom)*f;
            elapsed=Math.min(8,elapsed+20*dt);
            double t=elapsed/8;
            yaw=dragging?yaw+(target-yaw)*(1-Math.exp(-28*dt)):origin+(target-origin)*t*t*(3-2*t);
            raised+=((mode==0?0:1)-raised)*f;
            vertical+=((mode==2?1:0)-vertical)*f;
        }
        public void reset() { mode=0; dragging=false; raised=vertical=yaw=origin=target=0; elapsed=8; zoom=goal=1; }
    }
}
