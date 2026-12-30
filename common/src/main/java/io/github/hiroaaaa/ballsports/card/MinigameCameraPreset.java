package io.github.hiroaaaa.ballsports.card;

public enum MinigameCameraPreset {
    METEOR(45,2.18), ICE(86,2.05), RACE(34,2.35), PAINT(90,1.98), ORB(45,2.1), BOSS(45,2.25),
    REDLIGHT(36,2.38), MEMORY(86,2.05), RELAY(48,2.20), HAMMER(46,2.22),
    ZONE(58,2.15), CROWN(52,2.18), LASER(50,2.24);
    public final double pitch,height,distance;
    MinigameCameraPreset(double pitch,double radius) {
        this.pitch=pitch;
        height=radius*Math.sin(Math.toRadians(pitch));
        distance=radius*Math.cos(Math.toRadians(pitch));
    }
    public static double blend(StarlightParty g,float partial) {
        if (g==null || g.phase<8 || g.phase>11) return 0;
        double t=BoardMotion.ease((g.age+partial)/14.);
        return g.phase==8?t:g.phase==11?1-t:1;
    }
    public static double yaw(double rotation) { return 180+Math.toDegrees(rotation); }
    public static int project(int bits,double yaw,double rotation) {
        double a=Math.toRadians(yaw-yaw(rotation));
        int x=(bits>>1&1)-(bits&1),z=(bits>>3&1)-(bits>>2&1);
        long dx=Math.round(x*Math.cos(a)-z*Math.sin(a)),dz=Math.round(x*Math.sin(a)+z*Math.cos(a));
        return (bits&16)|(dx<0?1:dx>0?2:0)|(dz<0?4:dz>0?8:0);
    }
    public double track(PartyArena a) {
        if (this!=RACE && this!=REDLIGHT) return 0;
        int sum=0,count=0;
        for (int i=0;i<4;i++) if (a.has(i)) { sum+=a.x[i]; count++; }
        if (count==0) return 0;
        if (this==REDLIGHT) return Math.max(-.16,Math.min(.22,sum*.00036/count+.06));
        return sum*.00045/count;
    }
}
