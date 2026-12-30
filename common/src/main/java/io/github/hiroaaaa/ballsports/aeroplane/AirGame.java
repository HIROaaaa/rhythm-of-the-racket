package io.github.hiroaaaa.ballsports.aeroplane;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import java.util.Arrays;
import java.util.Random;

/** Relative progress: hangar -1, apron 0, circuit 1..50, protected runway 51..56. */
public final class AirGame {
    public static final int FIVE=1, PENALTY=2, STACK=4, CHAIN=8;
    public static final int ROLL=0, DICE=1, PICK=2, FLIGHT=3, PASS=4, WON=5;
    public int options=PENALTY|STACK|CHAIN, mask, turn, phase, die, sixes, last=-1;
    public int round=1;
    public int moving=-1, victims, from, duration;
    public long since;
    public final int[] planes=new int[16], before=new int[16];

    public AirGame() { Arrays.fill(planes,-1); }

    public void clear() {
        mask=phase=die=turn=victims=0;
        moving=last=-1;
        Arrays.fill(planes,-1);
    }

    public void start(int seats,long now) {
        if (Integer.bitCount(seats)<2 || (seats&15)!=seats) throw new IllegalArgumentException();
        round=1;
        mask=seats;
        turn=Integer.numberOfTrailingZeros(mask);
        Arrays.fill(planes,-1);
        die=sixes=victims=0;
        moving=last=-1;
        enter(ROLL,now,0);
    }

    // With two adjacent chairs assign opposite colours without moving either rider.
    public int color(int seat) {
        return Integer.bitCount(mask)==2 && seat!=Integer.numberOfTrailingZeros(mask)
                ? (Integer.numberOfTrailingZeros(mask)+2)%4 : seat;
    }

    public boolean active(int color) {
        for (int s=0;s<4;s++) if ((mask>>s&1)!=0 && color(s)==color) return true;
        return false;
    }

    public static int square(int color,int progress) {
        return (progress+2+13*color)%52;
    }

    public static final class Route {
        // Six pips plus a jump, flight and landing jump.
        public final int[] steps=new int[9];
        public int count, end, hits;
        public boolean fly;
        void add(int p) { steps[count++]=end=p; }
        public int ticks() { return count*4+(fly?10:0); }
    }

    public Route route(int id,int roll) {
        if (roll<1 || roll>6) return null;
        int p=planes[id], c=id/4;
        if (p==56 || p<0 && roll<((options&FIVE)!=0?5:6)) return null;
        Route r=new Route();
        if (p<0) r.add(0);
        else {
            for (int i=1;i<=roll;i++) r.add(56-Math.abs(56-p-i));
            boolean jumped=false;
            if (r.end<=46 && r.end%4==2 && r.end!=18) {
                r.add(r.end+4);
                jumped=true;
            }
            if (r.end==18) {
                r.fly=true;
                r.add(30);
                // Allow at most one same-color hop per turn (either into or out of the shortcut).
                if (!jumped && (options&CHAIN)!=0) r.add(34);
            }
        }
        for (int j=0;j<16;j++) {
            int q=planes[j], other=j/4;
            if (other==c) {
                if (j!=id && q==r.end && q!=56 && (options&STACK)==0) return null;
                continue;
            }
            if (r.fly && other==(c+2)%4 && q==52) r.hits|=1<<j;
            if (q<=0 || q>50) continue;
            for (int k=Math.min(roll,r.count)-1;k<r.count;k++) {
                int landing=r.steps[k];
                if (landing>0 && landing<=50 && square(c,landing)==square(other,q)) r.hits|=1<<j;
            }
        }
        return r;
    }

    public Route replay() {
        AirGame copy=new AirGame();
        copy.options=options;
        System.arraycopy(before,0,copy.planes,0,16);
        return copy.route(moving,die);
    }

    public int legal() {
        int bits=0;
        for (int i=color(turn)*4;i<color(turn)*4+4;i++) if (route(i,die)!=null) bits|=1<<i;
        return bits;
    }

    private void enter(int state,long now,int ticks) {
        phase=state;
        since=now;
        duration=ticks;
    }

    public void roll(int value,long now) {
        if (phase!=ROLL || value<1 || value>6) return;
        die=value;
        sixes=die==6?sixes+1:0;
        moving=-1;
        victims=0;
        enter(DICE,now,24);
    }

    public void move(int id,long now) {
        if (phase!=PICK || id<0 || id>=16 || (legal()>>id&1)==0) return;
        Route r=route(id,die);
        System.arraycopy(planes,0,before,0,16);
        moving=id;
        from=planes[id];
        planes[id]=r.end;
        if (r.end!=56) last=id;
        victims=r.hits;
        for (int j=0;j<16;j++) if ((victims>>j&1)!=0) planes[j]=-1;
        enter(FLIGHT,now,r.ticks()+(victims!=0 || r.end==56?14:0));
    }

    public boolean advance(long now) {
        return advance(now,duration);
    }
    public boolean advance(long now,int ticks) {
        if (now-since<ticks) return false;
        if (phase==DICE) {
            if (sixes==3 && (options&PENALTY)!=0) {
                System.arraycopy(planes,0,before,0,16);
                if (last>=0 && planes[last]!=56) {
                    victims=1<<last;
                    planes[last]=-1;
                }
                enter(PASS,now,24);
            } else if (legal()==0) enter(PASS,now,20);
            else enter(PICK,now,0);
        } else if (phase==PASS || phase==FLIGHT) {
            boolean won=true;
            for (int i=4*color(turn);i<4*color(turn)+4;i++) won&=planes[i]==56;
            if (won) enter(WON,now,0);
            else {
                if (die!=6 || phase==PASS && sixes==3 && (options&PENALTY)!=0) {
                    do { turn=(turn+1)%4; } while ((mask>>turn&1)==0);
                    if (turn==Integer.numberOfTrailingZeros(mask)) round++;
                    last=-1;
                    sixes=0;
                }
                enter(ROLL,now,0);
            }
        } else return false;
        return true;
    }

    public int choose(MaidPingPongDifficulty level,Random random) {
        int best=-1, tier=level.id, bits=legal();
        double high=Double.NEGATIVE_INFINITY;
        for (int i=0;i<16;i++) if ((bits>>i&1)!=0) {
            Route r=route(i,die);
            double score=random.nextDouble()*(tier==0?100:3);
            if (tier>0) {
                score+=Integer.bitCount(r.hits)*24+(planes[i]<0?11:0)+(r.end==56?32:r.end>50?10:0);
                if (tier>=2) score+=r.end-planes[i]+(r.fly?14:0)-riskAfter(i,r,tier);
                if (tier>=3) {
                    for (int j=0;j<16;j++) {
                        if ((r.hits>>j&1)!=0) score+=planes[j]*.85;
                        if (i!=j && j/4==i/4 && planes[j]==r.end && r.end<51) score+=2;
                    }
                    if (tier==4) score+=finishOptions(i,r);
                }
            }
            if (score>high) { high=score; best=i; }
        }
        return best;
    }

    private AirGame after(int i,Route r) {
        AirGame next=new AirGame();
        next.options=options;
        for (int j=0;j<16;j++) next.planes[j]=(r.hits>>j&1)!=0?-1:planes[j];
        next.planes[i]=r.end;
        return next;
    }

    private double riskAfter(int i,Route r,int tier) {
        AirGame next=after(i,r);
        int ownPlanes=0xF<<((i/4)*4);
        double risk=0;
        for (int c=0;c<4;c++) if (c!=i/4 && active(c)) {
            for (int d=1;d<=6;d++) {
                double loss=0;
                for (int j=c*4;j<c*4+4;j++) {
                    if (next.planes[j]<0) continue;
                    Route reply=next.route(j,d);
                    if (reply!=null && (reply.hits>>i&1)!=0)
                        loss=Math.max(loss,tier==2?24:(18+r.end)*Integer.bitCount(reply.hits & ownPlanes));
                }
                risk+=loss/6;
            }
        }
        return risk;
    }

    private double finishOptions(int i,Route r) {
        AirGame next=after(i,r);
        double total=0;
        for (int d=1;d<=6;d++) {
            int best=-6;
            for (int j=i/4*4;j<i/4*4+4;j++) {
                Route follow=next.route(j,d);
                if (follow!=null) best=Math.max(best,follow.end==56?20:follow.end-next.planes[j]);
            }
            total+=best/6.0;
        }
        return total;
    }
}
