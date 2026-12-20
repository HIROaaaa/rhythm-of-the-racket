package io.github.hiroaaaa.ballsports.card;

import java.util.Arrays;
import java.util.Random;
import static java.lang.Math.*;

/** Positions are in thousandths of the arena width. One step is one server tick. */
public final class PartyArena {
    public static final int METEOR=0,ICE=1,RACE=2,PAINT=3,ORB=4,BOSS=5;
    public static final int DASH_TICKS=8, DASH_COOLDOWN=24, FAN_COOLDOWN=30;
    public int game,mask,time,boss,angle;
    public final int[] x=new int[4],z=new int[4],team=new int[4],input=new int[4],score=new int[4],
            reward=new int[4],cool=new int[4],jump=new int[4],stun=new int[4],out=new int[4],
            grid=new int[64],ox=new int[24],oz=new int[24],vx=new int[24],vz=new int[24],kind=new int[24];
    private final int[][] rows={x,z,team,input,score,reward,cool,jump,stun,out,grid,ox,oz,vx,vz,kind};
    private static final int[] ROTATION={0,3,2,5,1,4};
    public boolean has(int i) { return (mask>>i&1)!=0; }
    public int duration() { return game==ICE || game==ORB?440:400; }
    public void start(int seats,int round) {
        mask=seats;
        game=Integer.bitCount(mask)==4?ROTATION[(round-1)%6]:(round-1)%3;
        boss=(round/6+round%6)%4;
        while (!has(boss)) boss=(boss+1)%4;
        time=angle=0;
        for (int[] row:rows) Arrays.fill(row,0);
        for (int i=0;i<4;i++) if (has(i)) {
            team[i]=game<PAINT?i:game==BOSS?(i==boss?0:1):((i+round)%4)/2;
            x[i]=game==RACE?-450:game==BOSS && i==boss?0:team[i]%2==0?-310:310;
            z[i]=game==RACE?i*240-360:game==BOSS?(i==boss?0:((i-boss+4)%4-2)*330):
                    game>=PAINT?((i+round)%2*2-1)*260:(i/2*2-1)*260;
        }
    }
    private static int bound(int a) { return min(470,max(-470,a)); }
    private static int cell(int x,int z,int n) { return (x+500)*n/1000+n*((z+500)*n/1000); }
    private static int center(int i,int n) { return (2*i+1)*500/n-500; }
    private static int axis(int v,int a,int b) { return (v>>a&1)-(v>>b&1); }
    private void spawn(int type,int a,int b,double theta,int speed) {
        for (int k=0;k<kind.length;k++) if (kind[k]==0) {
            kind[k]=type;
            ox[k]=a; oz[k]=b;
            vx[k]=(int)round(speed*cos(theta)); vz[k]=(int)round(speed*sin(theta));
            return;
        }
    }
    java.util.function.Consumer<BoardCue> audio=cue->{};
    private void wave(Random r) {
        int a=r.nextInt(861)-430,b=r.nextInt(861)-430;
        if (game==METEOR) {
            if (time%12==1) spawn(time%60==1?3:1,a,b,0,0);
            if (time%19==0) {
                int i=r.nextInt(4);
                while (!has(i)) i=(i+1)%4;
                audio.accept(BoardCue.WARNING);
                spawn(-25,x[i],z[i],0,0);
            }
        }
        if (game==PAINT && time%80==20) spawn(1,a,b,0,0);
        if (game==ORB && time%52==1) spawn(time%156==105?3:1,0,b/2,0,0);
        if (game==ICE) {
            for (int j=0;j<36;j++) if (grid[j]>0 && --grid[j]==0) { grid[j]=-1; audio.accept(BoardCue.ICE); }
            if (time%36==18) for (int j=0;j<3;j++) {
                int k=r.nextInt(36),tries=0;
                while (grid[k]!=0 && tries++<36) k=(k+1)%36;
                if (grid[k]!=0) break;
                grid[k]=27;
            }
        }
    }
    private void move(int i) {
        int keys=input[i],dx=axis(keys,1,0),dz=axis(keys,3,2);
        if (cool[i]>0) cool[i]--;
        if (jump[i]>0) jump[i]--;
        if (stun[i]>0) stun[i]--;
        boolean press=(keys&16)!=0 && cool[i]==0 && stun[i]==0;
        if (game==BOSS && i==boss) {
            if (cool[i]==6) audio.accept(BoardCue.CHARGE);
            angle=(angle+dx*7+360)%360;
            if (press) {
                for (int j=-1;j<=1;j++) spawn(1,0,0,toRadians(angle+j*12),time%3==0?27:22);
                audio.accept(BoardCue.FIRE);
                cool[i]=FAN_COOLDOWN;
            }
            return;
        }
        if (press) {
            if (game==BOSS) audio.accept(BoardCue.DASH);
            if (game==RACE) audio.accept(BoardCue.HURDLE);
            jump[i]=game==ICE?17:game==RACE?12:game==BOSS?DASH_TICKS:5;
            cool[i]=game==RACE?21:game==ICE?25:game==BOSS?DASH_COOLDOWN:32;
        }
        if (game==RACE) {
            int last=x[i];
            x[i]=min(450,last+(stun[i]>0?1:dz<0?5:4));
            z[i]=i*240-360+max(-70,min(70,z[i]-i*240+360+dx*8));
            for (int k=0;k<5;k++) {
                int h=hurdle(k);
                if (last<hurdleAt(k,time-1) && x[i]>=h && (jump[i]<2 || jump[i]>10)) { stun[i]=23; audio.accept(BoardCue.STUMBLE); }
            }
            if (x[i]>=450) { audio.accept(BoardCue.FINISH); score[i]=1000-time; out[i]=1; }
            else score[i]=x[i];
            return;
        }
        if (stun[i]==0) {
            double speed=(jump[i]>0 && game!=ICE?29:11)/max(1,hypot(dx,dz));
            x[i]=bound(x[i]+(int)round(dx*speed));
            z[i]=bound(z[i]+(int)round(dz*speed));
        }
        int tile=cell(x[i],z[i],game==ICE?6:8);
        if (game==ICE) {
            score[i]=time;
            if (jump[i]==0 && grid[tile]<0) { out[i]=1; audio.accept(BoardCue.FALL); }
            for (int j=0;j<4;j++) if (j!=i && has(j) && out[j]==0 && hypot(x[i]-x[j],z[i]-z[j])<64) {
                x[j]=bound(x[j]+dx*5); z[j]=bound(z[j]+dz*5);
            }
        }
        if (game==PAINT && grid[tile]!=team[i]+1) {
            grid[tile]=team[i]+1;
            audio.accept(BoardCue.BRUSH);
        }
        if (game==BOSS && hypot(x[i],z[i])<185) {
            double a=atan2(z[i],x[i]);
            x[i]=(int)(186*cos(a)); z[i]=(int)(186*sin(a));
        }
    }
    private static int hurdleAt(int k,int t) { return -315+k*170-(k%2)*t/5; }
    public int hurdle(int k) { return hurdleAt(k,time); }
    private void objects() {
        for (int k=0;k<kind.length;k++) if (kind[k]!=0) {
            if (kind[k]<0 && ++kind[k]<-1) continue;
            if (kind[k]<0) audio.accept(BoardCue.IMPACT);
            ox[k]+=vx[k]; oz[k]+=vz[k];
            if (game==ORB) {
                if (abs(oz[k])>470) { vz[k]*=-1; oz[k]=bound(oz[k]); }
                if (abs(ox[k])>=480) {
                    if (abs(oz[k])<185) {
                        audio.accept(BoardCue.GOAL);
                        for (int i=0;i<4;i++) if (has(i) && team[i]==(ox[k]>0?0:1)) score[i]+=kind[k];
                        kind[k]=0;
                        continue;
                    }
                    vx[k]*=-1; ox[k]=bound(ox[k]);
                }
            } else if (max(abs(ox[k]),abs(oz[k]))>510) { kind[k]=0; continue; }
            for (int i=0;i<4 && kind[k]!=0;i++) if (has(i) && out[i]==0) {
                double dx=ox[k]-x[i],dz=oz[k]-z[i],dist=hypot(dx,dz);
                if (kind[k]<0) { if (dist<115) stun[i]=25; continue; }
                if (dist>(game==BOSS?46:60)) continue;
                if (game==ORB) {
                    audio.accept(BoardCue.KICK);
                    int force=jump[i]>0?29:14;
                    vx[k]=(int)round(force*dx/max(1,dist));
                    vz[k]=(int)round(force*dz/max(1,dist));
                } else if (game==BOSS) {
                    if (i==boss || jump[i]>0) continue;
                    audio.accept(BoardCue.HIT);
                    out[i]=1; kind[k]=0;
                } else if (stun[i]==0) {
                    if (game==METEOR) {
                        audio.accept(kind[k]==3?BoardCue.BIG:BoardCue.COIN);
                        score[i]+=kind[k];
                    }
                    if (game==PAINT) audio.accept(BoardCue.PAINT);
                    if (game==PAINT) for (int j=0;j<64;j++)
                        if (hypot(center(j%8,8)-x[i],center(j/8,8)-z[i])<215) grid[j]=team[i]+1;
                    kind[k]=0;
                }
            }
            if (kind[k]<0) kind[k]=0;
        }
    }
    public int place(int i) {
        int n=0;
        for (int j=0;j<4;j++) if (has(j) && score[j]>score[i]) n++;
        return n;
    }
    public boolean tick(Random r,int bots,int tier) {
        time++;
        if (duration()-time<=100 && time<duration() && time%20==0) audio.accept(BoardCue.TICK);
        wave(r);
        for (int i=0;i<4;i++) if (has(i) && out[i]==0) {
            if ((bots>>i&1)!=0 && (time-1)%(game==BOSS && i!=boss?DASH_TICKS/2:13-tier*3)==0) input[i]=plan(i,tier,r);
            move(i);
        }
        objects();
        int alive=0;
        for (int i=0;i<4;i++) if (has(i)) {
            if (out[i]==0) alive++;
            if (game==PAINT) {
                score[i]=0;
                for (int v:grid) if (v==team[i]+1) score[i]++;
            }
        }
        if (time<duration() && !((game==ICE || game==BOSS) && alive<=1 || game==RACE && alive==0)) return false;
        int[] prizes={10,6,3,1};
        for (int i=0;i<4;i++) if (has(i)) {
            if (game==BOSS) score[i]=(i==boss)==(alive==1)?1:0;
            if (game==ICE && out[i]==0) score[i]++;
        }
        for (int i=0;i<4;i++) if (has(i)) reward[i]=(game==METEOR?score[i]:0)+
                (game<PAINT?prizes[place(i)]:place(i)>0?0:game==BOSS?(i==boss?12:8):10);
        return true;
    }
    private static int steer(double a,double b) {
        return (a<-6?1:a>6?2:0)|(b<-6?4:b>6?8:0);
    }
    int plan(int i,int tier,Random r) {
        // Sample dodges twice per invulnerability window, with a nonzero chance of a missed read.
        boolean challenger=game==BOSS && i!=boss;
        int misses=challenger?max(2,4-tier):4-tier;
        if (r.nextInt(12)<misses || challenger && r.nextInt(15)==0) return r.nextInt(32);
        if (game==RACE) {
            for (int j=0;j<5;j++) {
                int d=hurdle(j)-x[i];
                if (d>0 && d<=31+(4-tier)*6) return 20;
            }
            return 4;
        }
        double best=1e6,a=0,b=0;
        if (game==BOSS && i==boss) {
            for (int j=0;j<4;j++) if (j!=i && has(j) && out[j]==0) {
                double aim=toDegrees(atan2(z[j]+axis(input[j],3,2)*tier*25,x[j]+axis(input[j],1,0)*tier*25));
                double diff=IEEEremainder(aim-angle,360);
                if (abs(diff)<best) { best=abs(diff); a=diff; }
            }
            return best<18?16:a<0?1:2;
        }
        if (game==BOSS) {
            a=-z[i]; b=x[i];
            double radius=hypot(x[i],z[i]);
            if (radius<360) { a+=x[i]; b+=z[i]; }
            if (radius>425) { a-=x[i]*.5; b-=z[i]*.5; }
            for (int k=0;k<kind.length;k++) if (kind[k]!=0 &&
                    hypot(ox[k]+vx[k]*3-x[i],oz[k]+vz[k]*3-z[i])<85) {
                double direction=(x[i]-ox[k])*vz[k]-(z[i]-oz[k])*vx[k];
                return steer(direction>0?vz[k]:-vz[k],direction>0?-vx[k]:vx[k])|16;
            }
            return steer(a,b);
        }
        if (game==ICE || game==PAINT) {
            int n=game==ICE?6:8;
            for (int j=0;j<n*n;j++) if (game==ICE?grid[j]==0:grid[j]!=team[i]+1) {
                int dx=center(j%n,n)-x[i],dz=center(j/n,n)-z[i];
                double cost=hypot(dx,dz);
                if (game==PAINT) {
                    if ((j/8<4)!=(i%2==0)) cost+=tier*18;
                    if (grid[j]!=0) cost*=1-.08*tier;
                }
                if (cost<best) { a=dx; b=dz; best=cost; }
            }
            if (game==ICE) return steer(a,b)|(grid[cell(x[i],z[i],6)]!=0 && best>85?16:0);
        }
        for (int k=0;k<kind.length;k++) if (kind[k]!=0) {
            double dx=ox[k]-x[i],dz=oz[k]-z[i];
            if (kind[k]<0) {
                if (hypot(dx,dz)<130 && -kind[k]<6+tier*4) return steer(-dx+9,-dz+9)|16;
                continue;
            }
            double cost=hypot(dx,dz)/kind[k];
            if (game==PAINT) cost*=.2;
            if (game==ORB) {
                int sign=team[i]==0?1:-1;
                if ((i%2==0)!=(oz[k]<0)) cost+=tier*35;
                if (dx*sign<40 || abs(dz)>35) { dx-=sign*86; dz+=oz[k]*.17; }
            }
            if (cost<best) { best=cost; a=dx; b=dz; }
        }
        return steer(a,b)|(best>120 && best<1000 || game==ORB && best<70?16:0);
    }
    int size() { return 5+40+64+5*24; }
    void write(int[] data,int at) {
        data[at++]=game; data[at++]=mask; data[at++]=time; data[at++]=boss; data[at++]=angle;
        for (int[] row:rows) { System.arraycopy(row,0,data,at,row.length); at+=row.length; }
    }
    void read(int[] data,int at) {
        game=data[at++]; mask=data[at++]; time=data[at++]; boss=data[at++]; angle=data[at++];
        for (int[] row:rows) { System.arraycopy(data,at,row,0,row.length); at+=row.length; }
    }
}
