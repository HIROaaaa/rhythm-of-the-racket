package io.github.hiroaaaa.ballsports.card;

import static java.lang.Math.*;

public final class BoardMotion {
    public static final double SCALE=1.04, SURFACE=1.02;
    private BoardMotion() {}
    public static double ease(double t) { return CardLayout.smooth(max(0,min(1,t))); }
    public static double swap(long start,long now,float partial) {
        return start<0 || now<start?1:ease((now-start+partial)/32.);
    }
    public static double x(int i) { return .222*(max(-4,min(4,abs(16-((i+4)&31))-8))); }
    public static double z(int i) { return x(i-8); }
    public static int pick(double x,double z) {
        for (int i=0;i<32;i++) if (abs(x-x(i))<=.111 && abs(z-z(i))<=.111) return i;
        return -1;
    }
    public static double arc(double t) { return sin(PI*max(0,min(1,t))); }
    public static double pop(double t) { return ease(t)+.24*arc(t)*ease(2*t); }
    public static double flip(double t) { return PI*ease(min(t,1-t)*3); }
    public static double[] token(Monopoly g,int p,double age) {
        boolean moving=g.turn==p && (g.phase==Monopoly.MOVE || g.phase==Monopoly.JAIL);
        boolean jump=moving && g.phase==Monopoly.JAIL;
        double step=moving?min(g.duration(),max(0,age))/(jump?22:5):0;
        int a=moving?g.from+(jump?0:(int)step):g.pos[p],b=jump?8:a+1;
        double t=jump?step:step-floor(step),u=ease(t);
        return new double[]{x(a)+(x(b)-x(a))*u+(p%2==0?-.046:.046),
                arc(t)*(jump?.65:.095),z(a)+(z(b)-z(a))*u+(p<2?-.046:.046),
                PI/2*(floor(a/8.)+(a%8==7?u:0))};
    }
}
