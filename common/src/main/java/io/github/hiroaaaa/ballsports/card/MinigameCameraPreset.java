package io.github.hiroaaaa.ballsports.card;

public enum MinigameCameraPreset {
    METEOR(45,2.18), ICE(86,2.05), RACE(34,2.35), PAINT(90,1.98), ORB(45,2.1), BOSS(45,2.25);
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
    public double track(PartyArena a) {
        if (this!=RACE) return 0;
        int sum=0;
        for (int i=0;i<4;i++) if (a.has(i)) sum+=a.x[i];
        return sum*.00045/Integer.bitCount(a.mask);
    }
}
