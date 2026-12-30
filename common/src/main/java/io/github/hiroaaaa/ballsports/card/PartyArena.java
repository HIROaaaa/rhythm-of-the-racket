package io.github.hiroaaaa.ballsports.card;

import java.util.Arrays;
import java.util.Random;
import static java.lang.Math.*;

/** Positions are in thousandths of the arena width. One step is one server tick. */
public final class PartyArena {
    public static final int METEOR=0,ICE=1,RACE=2,PAINT=3,ORB=4,BOSS=5,
            REDLIGHT=6,MEMORY=7,RELAY=8,HAMMER=9,ZONE=10,CROWN=11,LASER=12;
    public static final int GAME_COUNT=13;
    public static final int ACTION_BUFFER=4;
    public static final int DASH_TICKS=8, DASH_COOLDOWN=24, FAN_COOLDOWN=30;
    public static final int RED_YELLOW_TICKS=13, RED_STUN_TICKS=16, RED_DASH_TICKS=8, RED_DASH_COOLDOWN=34;
    public static final int MEM_ROUNDS=4, MEM_DROP_TICKS=20;
    public static final int[] MEM_SHOW_TICKS={56,48,42,36};
    public static final int[] MEM_HIDE_TICKS={76,68,60,54};
    public static final int RELAY_BASE_X=380, RELAY_BASE_Z=380, RELAY_BASE_R=155;
    public static final int RELAY_PILLAR_OFF=145, RELAY_PILLAR_R=58;
    public static final int RELAY_PASS_TICKS=11, RELAY_BOOST_TICKS=28;
    public static final int HAMMER_CHARGE_TICKS=9, HAMMER_COOLDOWN=22, HAMMER_DIRECT_R=96;
    public static final int HAMMER_SHOCK_SPEED=22, HAMMER_RING_HALF=32;
    public static final int HAMMER_JUMP_TICKS=13, HAMMER_JUMP_COOLDOWN=19, HAMMER_JUMP_BUFFER=ACTION_BUFFER;
    public static final int HAMMER_STUN_TICKS=20;
    public static final int ZONE_R=165, ZONE_WARN_TICKS=30, ZONE_STAY_MIN=100, ZONE_STAY_MAX=120;
    public static final int ZONE_SHOVE_COOLDOWN=20, ZONE_SHOVE_RANGE=115, ZONE_SHOVE_FORCE=130;
    public static final int CROWN_PICKUP_R=66, CROWN_STEAL_COOLDOWN=20;
    public static final int CROWN_BASE_SPEED16=176, CROWN_CARRY_SPEED16=155; // ~88.1% carry speed
    public static final int CROWN_DASH_TICKS=6, CROWN_DASH_COOLDOWN=28;
    public static final int LASER_R=450, LASER_CENTER_R=72, LASER_HALF_WIDTH=28;
    public static final int LASER_JUMP_TICKS=13, LASER_JUMP_COOLDOWN=20, LASER_STUN_TICKS=18, LASER_WARN_TICKS=24;

    public int game,mask,time,boss,angle;
    public int subPhase,subTimer,subRound,target,beamTarget=-1,beamTimer,charge,auxTimer,zoneMode,lastBoss=-1;
    public final int[] x=new int[4],z=new int[4],team=new int[4],input=new int[4],score=new int[4],
            reward=new int[4],cool=new int[4],jump=new int[4],stun=new int[4],out=new int[4],
            hp=new int[4],carry=new int[4],boost=new int[4],memSeen=new int[4],jumpBuf=new int[4],extra=new int[4],
            pvx=new int[4],pvz=new int[4],remX=new int[4],remZ=new int[4],
            lastX=new int[4],lastZ=new int[4],stuck=new int[4],escape=new int[4],escapeKey=new int[4],
            grid=new int[64],ox=new int[24],oz=new int[24],vx=new int[24],vz=new int[24],kind=new int[24],oaux=new int[24];
    private final int[][] rows={x,z,team,input,score,reward,cool,jump,stun,out,hp,carry,boost,memSeen,jumpBuf,extra,
            pvx,pvz,remX,remZ,lastX,lastZ,stuck,escape,escapeKey,grid,ox,oz,vx,vz,kind,oaux};
    private static final int STUCK_THRESHOLD=10,ESCAPE_TICKS=8;
    private static final int[] MISS_DIRS={1,2,4,8,5,6,9,10};
    // Slots 0..9 preserve existing deterministic round mappings; slots 10..12 append CROWN, ZONE, LASER.
    private static final int[] ROTATION={0,3,6,5,1,8,2,9,7,4,11,10,12};
    private static final int[] SOLO_ROTATION={0,1,2,6,7,10,11,12};

    public static int[] eligibleGames(int seats) {
        if (Integer.bitCount(seats)==4) {
            int[] all=new int[GAME_COUNT];
            for (int i=0;i<GAME_COUNT;i++) all[i]=i;
            return all;
        }
        return Arrays.copyOf(SOLO_ROTATION,SOLO_ROTATION.length);
    }

    public static boolean isFfa(int g) {
        return g==METEOR || g==ICE || g==RACE || g==REDLIGHT || g==MEMORY || g==CROWN || g==LASER;
    }
    public static boolean isBoss(int g) { return g==BOSS || g==HAMMER; }
    public static boolean isTeam(int g) { return !isFfa(g) && !isBoss(g); }
    public boolean ffa() { return isFfa(game) || game==ZONE && (zoneMode!=0 || Integer.bitCount(mask)<4); }

    /** Control scheme for compact HUD key guidance: 0=WASD, 1=A/D, 2=W, 3=Auto-run(W+A/D). */
    public int controlScheme(int seat) {
        if (game==BOSS && seat==boss) return 1;
        if (game==REDLIGHT) return 2;
        if (game==RACE) return 3;
        return 0;
    }

    /** Action cooldown ceiling for rendering the seat's cooldown progress bar. */
    public int maxCooldown(int seat) {
        switch (game) {
            case ICE: return 25;
            case RACE: return 21;
            case BOSS: return seat==boss?FAN_COOLDOWN:DASH_COOLDOWN;
            case REDLIGHT: return RED_DASH_COOLDOWN;
            case MEMORY: return 22;
            case RELAY: return carry[seat]>0?16:28;
            case HAMMER: return seat==boss?HAMMER_COOLDOWN:HAMMER_JUMP_COOLDOWN;
            case ZONE: return ZONE_SHOVE_COOLDOWN;
            case CROWN: return CROWN_DASH_COOLDOWN;
            case LASER: return LASER_JUMP_COOLDOWN;
            default: return 32;
        }
    }

    public boolean has(int i) { return (mask>>i&1)!=0; }
    public int duration() {
        if (game==ICE || game==ORB || game==CROWN) return 440;
        if (game==REDLIGHT || game==RELAY || game==ZONE || game==LASER) return 480;
        if (game==MEMORY) return 520;
        return 400;
    }

    public void start(int seats,int round) {
        int picked=Integer.bitCount(seats)==4?ROTATION[(round-1)%ROTATION.length]:SOLO_ROTATION[(round-1)%SOLO_ROTATION.length];
        startGame(seats,round,picked,null,0,-1);
    }

    public void startGame(int seats,int round,int gameId,Random r,int bossHistoryMask,int prevBoss) {
        mask=seats;
        game=gameId;
        time=angle=subPhase=subTimer=subRound=target=beamTimer=charge=auxTimer=zoneMode=0;
        beamTarget=-1;
        for (int[] row:rows) Arrays.fill(row,0);
        int activeCount=Integer.bitCount(mask);
        int[] activeSeats=new int[activeCount];
        int ap=0;
        for (int i=0;i<4;i++) if (has(i)) activeSeats[ap++]=i;

        if (isBoss(game)) {
            if (r!=null && activeCount>0) {
                int[] cand=new int[activeCount];
                int n=0;
                for (int s:activeSeats) if ((bossHistoryMask>>s&1)==0 && s!=prevBoss) cand[n++]=s;
                if (n==0) for (int s:activeSeats) if (s!=prevBoss) cand[n++]=s;
                if (n==0) { cand=activeSeats; n=activeCount; }
                boss=cand[r.nextInt(n)];
                lastBoss=boss;
            } else {
                boss=(round/ROTATION.length+round%ROTATION.length)%4;
                while (!has(boss)) boss=(boss+1)%4;
                lastBoss=boss;
            }
        } else {
            boss=(round/ROTATION.length+round%ROTATION.length)%4;
            while (!has(boss)) boss=(boss+1)%4;
        }

        if (game==ZONE) {
            zoneMode=activeCount<4?1:(r!=null?(r.nextBoolean()?1:0):(round%2==0?1:0));
        }
        boolean freeForAll=ffa();
        if (!freeForAll && !isBoss(game)) {
            if (r!=null) {
                int[] shuffled=Arrays.copyOf(activeSeats,activeCount);
                for (int i=activeCount-1;i>0;i--) {
                    int j=r.nextInt(i+1);
                    int tmp=shuffled[i]; shuffled[i]=shuffled[j]; shuffled[j]=tmp;
                }
                for (int i=0;i<activeCount;i++) team[shuffled[i]]=i<activeCount/2?0:1;
            } else {
                for (int s:activeSeats) team[s]=((s+round)%4)/2;
            }
        } else {
            for (int s:activeSeats) team[s]=freeForAll?s:(s==boss?0:1);
        }

        for (int i=0;i<4;i++) if (has(i)) {
            if (game==RACE || game==REDLIGHT) {
                x[i]=-450;
                z[i]=i*240-360;
            } else if (isBoss(game)) {
                if (i==boss) { x[i]=0; z[i]=0; }
                else {
                    int idx=(i-boss+4)%4-1;
                    if (game==HAMMER) {
                        double a=idx*2*PI/3;
                        x[i]=(int)round(330*cos(a));
                        z[i]=(int)round(330*sin(a));
                        hp[i]=2;
                    } else {
                        x[i]=310;
                        z[i]=(idx-1)*330;
                    }
                }
            } else if (game==RELAY) {
                int slot=0;
                for (int j=0;j<i;j++) if (has(j) && team[j]==team[i]) slot++;
                int sign=team[i]==0?-1:1;
                x[i]=sign*(slot==0?300:220);
                z[i]=sign*(slot==0?220:300);
            } else if (game==MEMORY) {
                x[i]=(i%2*2-1)*180;
                z[i]=(i/2*2-1)*180;
            } else if (game==ZONE) {
                int slot=0;
                for (int j=0;j<i;j++) if (has(j)) slot++;
                double a=slot*2*PI/max(1,activeCount)+PI/4;
                x[i]=(int)round(300*cos(a));
                z[i]=(int)round(300*sin(a));
            } else if (game==CROWN) {
                x[i]=(i%2*2-1)*290;
                z[i]=(i/2*2-1)*290;
            } else if (game==LASER) {
                int slot=0;
                for (int j=0;j<i;j++) if (has(j)) slot++;
                double a=slot*2*PI/max(1,activeCount)+PI/4;
                x[i]=(int)round(290*cos(a));
                z[i]=(int)round(290*sin(a));
            } else {
                x[i]=team[i]%2==0?-310:310;
                z[i]=!freeForAll?((i+round)%2*2-1)*260:(i/2*2-1)*260;
            }
        }
        if (game==REDLIGHT) {
            subPhase=0;
            subTimer=44;
        } else if (game==MEMORY) {
            shuffleMemory(r!=null?r:new Random(round*9973L+seats*31L+17L));
        } else if (game==RELAY) {
            spawn(3,0,0,0,0);
            spawn(1,-220,220,0,0);
            spawn(1,220,-220,0,0);
            spawn(1,0,-300,0,0);
            spawn(1,0,300,0,0);
        } else if (game==ZONE) {
            kind[0]=1; ox[0]=0; oz[0]=0;
            subTimer=ZONE_STAY_MIN+(r!=null?r.nextInt(ZONE_STAY_MAX-ZONE_STAY_MIN+1):10);
        } else if (game==CROWN) {
            kind[0]=1; ox[0]=0; oz[0]=0;
            beamTarget=-1; beamTimer=0;
        } else if (game==LASER) {
            angle=r!=null?r.nextInt(3600):0;
            subPhase=0;
            subRound=r!=null?(r.nextBoolean()?1:-1):1;
            subTimer=110+(r!=null?r.nextInt(41):20);
            charge=0;
            beamTarget=0;
        }
        System.arraycopy(x,0,lastX,0,4);
        System.arraycopy(z,0,lastZ,0,4);
    }

    private void shuffleMemory(Random r) {
        int[] deck=new int[16];
        for (int j=0;j<16;j++) deck[j]=j/4;
        for (int j=15;j>0;j--) {
            int k=r.nextInt(j+1);
            int tmp=deck[j]; deck[j]=deck[k]; deck[k]=tmp;
        }
        for (int j=0;j<16;j++) {
            grid[j]=deck[j];
            grid[16+j]=deck[j];
        }
        target=r.nextInt(4);
        subPhase=0;
        subTimer=MEM_SHOW_TICKS[min(MEM_ROUNDS-1,subRound)];
        Arrays.fill(memSeen,0);
        Arrays.fill(extra,-1);
        audio.accept(BoardCue.FLIP);
    }

    private static int bound(int a) { return min(470,max(-470,a)); }
    private static int cell(int x,int z,int n) {
        int cx=max(0,min(n-1,(x+500)*n/1000));
        int cz=max(0,min(n-1,(z+500)*n/1000));
        return cx+n*cz;
    }
    private static int center(int i,int n) { return (2*i+1)*500/n-500; }
    private static int axis(int v,int a,int b) { return (v>>a&1)-(v>>b&1); }
    private void spawn(int type,int a,int b,double theta,int speed) {
        spawn(type,a,b,theta,speed,0);
    }
    private void spawn(int type,int a,int b,double theta,int speed,int aux) {
        for (int k=0;k<kind.length;k++) if (kind[k]==0) {
            kind[k]=type;
            ox[k]=a; oz[k]=b;
            vx[k]=(int)round(speed*cos(theta)); vz[k]=(int)round(speed*sin(theta));
            oaux[k]=aux;
            return;
        }
    }
    private void spawnRaw(int type,int a,int b,int velX,int velZ,int aux) {
        for (int k=0;k<kind.length;k++) if (kind[k]==0) {
            kind[k]=type;
            ox[k]=a; oz[k]=b;
            vx[k]=velX; vz[k]=velZ;
            oaux[k]=aux;
            return;
        }
    }
    java.util.function.Consumer<BoardCue> audio=cue->{};

    private void clampCircle(int i,int radius) {
        double d=hypot(x[i],z[i]);
        if (d>radius) {
            double nx=x[i]/d,nz=z[i]/d;
            x[i]=(int)round(nx*radius);
            z[i]=(int)round(nz*radius);
            // Strip only outward radial velocity so players glide smoothly along the ring.
            double dot=pvx[i]*nx+pvz[i]*nz;
            if (dot>0) {
                pvx[i]=(int)round(pvx[i]-dot*nx);
                pvz[i]=(int)round(pvz[i]-dot*nz);
            }
            double rdot=remX[i]*nx+remZ[i]*nz;
            if (rdot>0) {
                remX[i]=(int)round(remX[i]-rdot*nx);
                remZ[i]=(int)round(remZ[i]-rdot*nz);
            }
        }
    }

    private void pushRelayPillars(int i) {
        int[][] pillars={{-RELAY_PILLAR_OFF,RELAY_PILLAR_OFF},{RELAY_PILLAR_OFF,-RELAY_PILLAR_OFF}};
        double minD=RELAY_PILLAR_R+28;
        for (int[] p:pillars) {
            double dx=x[i]-p[0],dz=z[i]-p[1],d=hypot(dx,dz);
            if (d<minD) {
                double ang=d<1?0:atan2(dz,dx);
                double nx=cos(ang),nz=sin(ang);
                x[i]=bound((int)round(p[0]+minD*nx));
                z[i]=bound((int)round(p[1]+minD*nz));
                double dot=pvx[i]*nx+pvz[i]*nz;
                if (dot<0) {
                    pvx[i]=(int)round(pvx[i]-dot*nx);
                    pvz[i]=(int)round(pvz[i]-dot*nz);
                }
            }
        }
    }

    private void moveWithFeel(int i,int dx,int dz,int maxSpeed16,int accelPct,int decelPct,
                              boolean circleArena,int radius,boolean innerPillar,int pillarR,boolean relayPillars) {
        if (dx!=0 || dz!=0) {
            double len=hypot(dx,dz);
            double tvx=dx/len*maxSpeed16,tvz=dz/len*maxSpeed16;
            pvx[i]=(int)round(pvx[i]+(tvx-pvx[i])*accelPct/100.0);
            pvz[i]=(int)round(pvz[i]+(tvz-pvz[i])*accelPct/100.0);
        } else {
            pvx[i]=(int)round(pvx[i]*(100-decelPct)/100.0);
            pvz[i]=(int)round(pvz[i]*(100-decelPct)/100.0);
            if (abs(pvx[i])<12 && abs(pvz[i])<12) { pvx[i]=pvz[i]=0; remX[i]=remZ[i]=0; }
        }
        remX[i]+=pvx[i];
        remZ[i]+=pvz[i];
        int stepX=remX[i]/16,stepZ=remZ[i]/16;
        remX[i]-=stepX*16;
        remZ[i]-=stepZ*16;
        int nx=x[i]+stepX,nz=z[i]+stepZ;
        if (!circleArena) {
            if (nx>470 || nx<-470) {
                if ((nx>470 && pvx[i]>0) || (nx<-470 && pvx[i]<0)) pvx[i]=0;
                nx=bound(nx);
                remX[i]=0;
            }
            if (nz>470 || nz<-470) {
                if ((nz>470 && pvz[i]>0) || (nz<-470 && pvz[i]<0)) pvz[i]=0;
                nz=bound(nz);
                remZ[i]=0;
            }
            x[i]=nx; z[i]=nz;
        } else {
            x[i]=nx; z[i]=nz;
            clampCircle(i,radius);
        }
        if (innerPillar) {
            double d=hypot(x[i],z[i]);
            if (d<pillarR) {
                double rx=d<1?1:x[i]/d,rz=d<1?0:z[i]/d;
                x[i]=(int)round((pillarR+1)*rx);
                z[i]=(int)round((pillarR+1)*rz);
                double dot=pvx[i]*rx+pvz[i]*rz;
                if (dot<0) {
                    pvx[i]=(int)round(pvx[i]-dot*rx);
                    pvz[i]=(int)round(pvz[i]-dot*rz);
                }
            }
        }
        if (relayPillars) pushRelayPillars(i);
    }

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
        if (game==REDLIGHT) {
            if (beamTimer>0) beamTimer--;
            if (subPhase==0 && time%8==1) audio.accept(BoardCue.GREEN_BEAT);
            if (subPhase==1 && subTimer%4==0) audio.accept(BoardCue.YELLOW_WARN);
            if (--subTimer<=0) {
                if (subPhase==0) {
                    subPhase=1;
                    subTimer=RED_YELLOW_TICKS;
                    auxTimer=0;
                    for (int i=0;i<4;i++) extra[i]=-1;
                    audio.accept(BoardCue.YELLOW_WARN);
                } else if (subPhase==1) {
                    subPhase=2;
                    subTimer=28+r.nextInt(17);
                    auxTimer=0;
                    audio.accept(BoardCue.STATUE_TURN);
                } else {
                    subPhase=0;
                    subTimer=40+r.nextInt(25);
                    subRound++;
                    auxTimer=0;
                }
            } else auxTimer++;
        }
        if (game==MEMORY) {
            if (subPhase==1 && subTimer<=30 && subTimer>0) {
                int step=subTimer<=10?4:subTimer<=20?6:10;
                if (subTimer%step==0) audio.accept(BoardCue.TICK);
            }
            if (--subTimer<=0) {
                if (subPhase==0) {
                    subPhase=1;
                    subTimer=MEM_HIDE_TICKS[min(MEM_ROUNDS-1,subRound)];
                    // Sample what each seat remembers from the exposed board.
                    audio.accept(BoardCue.REVEAL);
                } else if (subPhase==1) {
                    subPhase=2;
                    subTimer=MEM_DROP_TICKS;
                    for (int j=0;j<16;j++) if (grid[j]!=target) grid[j]=-1;
                    audio.accept(BoardCue.SHATTER);
                    boolean anySaved=false;
                    for (int i=0;i<4;i++) if (has(i) && out[i]==0) {
                        int tile=cell(x[i],z[i],4);
                        if (grid[tile]<0) { out[i]=1; audio.accept(BoardCue.FALL); }
                        else { score[i]=subRound+1; anySaved=true; }
                    }
                    if (anySaved) audio.accept(BoardCue.ADVANCE);
                } else {
                    subRound++;
                    if (subRound<MEM_ROUNDS) shuffleMemory(r);
                }
            }
        }
        if (game==RELAY) {
            if (auxTimer>0) auxTimer--;
            int small=0,big=0;
            for (int k=0;k<kind.length;k++) {
                if (kind[k]==1 || kind[k]==11) small++;
                if (kind[k]==3 || kind[k]==13) big++;
            }
            if (small<5 && time%22==1) {
                int sx=r.nextInt(541)-270,sz=r.nextInt(541)-270;
                if (hypot(sx+RELAY_PILLAR_OFF,sz-RELAY_PILLAR_OFF)>RELAY_PILLAR_R+30 &&
                        hypot(sx-RELAY_PILLAR_OFF,sz+RELAY_PILLAR_OFF)>RELAY_PILLAR_R+30 &&
                        hypot(sx+RELAY_BASE_X,sz+RELAY_BASE_Z)>RELAY_BASE_R+40 &&
                        hypot(sx-RELAY_BASE_X,sz-RELAY_BASE_Z)>RELAY_BASE_R+40)
                    spawn(1,sx,sz,0,0);
            }
            if (big<2 && time%75==20) {
                int sx=r.nextInt(181)-90,sz=r.nextInt(181)-90;
                spawn(3,sx,sz,0,0);
            }
        }
        if (game==HAMMER) {
            if (auxTimer>0) auxTimer--;
        }
        if (game==ZONE) {
            subTimer--;
            if (subTimer==ZONE_WARN_TICKS) {
                int nx=0,nz=0;
                for (int tries=0;tries<24;tries++) {
                    nx=r.nextInt(521)-260;
                    nz=r.nextInt(521)-260;
                    if (hypot(nx-ox[0],nz-oz[0])>=220) break;
                }
                ox[1]=nx; oz[1]=nz; kind[1]=1;
                subPhase=1;
                audio.accept(BoardCue.YELLOW_WARN);
            } else if (subTimer<=0) {
                ox[0]=ox[1]; oz[0]=oz[1]; kind[1]=0;
                subPhase=0;
                subRound++;
                subTimer=ZONE_STAY_MIN+r.nextInt(ZONE_STAY_MAX-ZONE_STAY_MIN+1);
                beamTarget=-1;
                audio.accept(BoardCue.REVEAL);
            }
            if (ffa()) {
                int best=-1,cnt=0;
                for (int i=0;i<4;i++) if (has(i) && out[i]==0 && stun[i]==0 && hypot(x[i]-ox[0],z[i]-oz[0])<=ZONE_R) {
                    if (time%4==0) score[i]++;
                    best=i; cnt++;
                }
                beamTarget=cnt==1?best:-1;
            } else {
                int c0=0,c1=0;
                for (int i=0;i<4;i++) if (has(i) && out[i]==0 && stun[i]==0 && hypot(x[i]-ox[0],z[i]-oz[0])<=ZONE_R) {
                    if (team[i]==0) c0++; else c1++;
                }
                beamTarget=c0>c1?0:c1>c0?1:-1;
                if (time%4==0 && beamTarget>=0) {
                    for (int i=0;i<4;i++) if (has(i) && team[i]==beamTarget) score[i]++;
                }
            }
        }
        if (game==CROWN) {
            if (beamTimer>0) beamTimer--;
            if (beamTarget<0) {
                int pick=-1;
                double bestD=CROWN_PICKUP_R+1;
                for (int i=0;i<4;i++) if (has(i) && out[i]==0 && stun[i]==0) {
                    double d=hypot(x[i]-ox[0],z[i]-oz[0]);
                    if (d<=CROWN_PICKUP_R && d<bestD) { bestD=d; pick=i; }
                }
                if (pick>=0) {
                    beamTarget=pick; carry[pick]=1; beamTimer=CROWN_STEAL_COOLDOWN; auxTimer=0;
                    audio.accept(BoardCue.PASS_CATCH);
                }
            } else {
                ox[0]=x[beamTarget]; oz[0]=z[beamTarget];
                if (++auxTimer>=10) {
                    auxTimer=0;
                    score[beamTarget]++;
                    if (time%20==0) audio.accept(BoardCue.COIN);
                }
                if (beamTimer==0) {
                    int thief=-1;
                    double bestD=CROWN_PICKUP_R+1;
                    for (int i=0;i<4;i++) if (i!=beamTarget && has(i) && out[i]==0 && stun[i]==0) {
                        double d=hypot(x[i]-x[beamTarget],z[i]-z[beamTarget]);
                        if (d<=CROWN_PICKUP_R && d<bestD) { bestD=d; thief=i; }
                    }
                    if (thief>=0) {
                        int prev=beamTarget;
                        carry[prev]=0; beamTarget=thief; carry[thief]=1;
                        beamTimer=CROWN_STEAL_COOLDOWN; auxTimer=0;
                        double dx=x[prev]-x[thief],dz=z[prev]-z[thief],d=hypot(dx,dz);
                        double ang=d<1?r.nextDouble()*PI*2:atan2(dz,dx);
                        x[prev]=bound((int)round(x[prev]+85*cos(ang)));
                        z[prev]=bound((int)round(z[prev]+85*sin(ang)));
                        stun[prev]=6;
                        pvx[prev]=pvz[prev]=remX[prev]=remZ[prev]=0;
                        audio.accept(BoardCue.HIT);
                    }
                }
            }
        }
        if (game==LASER) {
            if (auxTimer>0) auxTimer--;
            int angSpeed=32+(time*44)/max(1,duration());
            angle=(angle+subRound*angSpeed+3600)%3600;
            if (charge>0) {
                if (charge%6==0) audio.accept(BoardCue.YELLOW_WARN);
                if (--charge==0) {
                    if (beamTarget==1) { subPhase=1; beamTarget=0; }
                    else subRound=-subRound;
                    audio.accept(BoardCue.STATUE_TURN);
                    subTimer=100+r.nextInt(45);
                }
            } else if (--subTimer<=0 || (subPhase==0 && time>=170)) {
                beamTarget=subPhase==0?1:0;
                charge=LASER_WARN_TICKS;
                audio.accept(BoardCue.WARNING);
            }
            if (time%10==0) {
                for (int i=0;i<4;i++) if (has(i) && out[i]==0 && stun[i]==0) score[i]++;
            }
            if (time>20) {
                int beams=subPhase==1?2:1;
                for (int bi=0;bi<beams;bi++) {
                    double rad=toRadians((angle+bi*1800)/10.0);
                    double bx=cos(rad),bz=sin(rad);
                    for (int i=0;i<4;i++) if (has(i) && out[i]==0 && oaux[i]==0) {
                        double proj=x[i]*bx+z[i]*bz;
                        double perp=abs(-x[i]*bz+z[i]*bx);
                        if (proj>=LASER_CENTER_R-10 && proj<=LASER_R+10 && perp<=LASER_HALF_WIDTH) {
                            if (jump[i]>0) {
                                score[i]+=2;
                                oaux[i]=16;
                                audio.accept(BoardCue.PASS_CATCH);
                            } else {
                                score[i]=max(0,score[i]-3);
                                stun[i]=LASER_STUN_TICKS+1;
                                oaux[i]=28;
                                auxTimer=8;
                                double tx=-bz*subRound,tz=bx*subRound;
                                double d=max(1,hypot(x[i],z[i]));
                                x[i]=(int)round(x[i]+tx*65+x[i]/d*25);
                                z[i]=(int)round(z[i]+tz*65+z[i]/d*25);
                                clampCircle(i,LASER_R);
                                pvx[i]=pvz[i]=remX[i]=remZ[i]=0;
                                audio.accept(BoardCue.ZAP);
                            }
                        }
                    }
                }
            }
        }
    }

    private void memorySnapshot(int tier,Random r) {
        int[] pct={28,48,68,84,95};
        int chance=pct[max(0,min(4,tier))];
        for (int i=0;i<4;i++) if (has(i) && out[i]==0) {
            int seen=0;
            for (int j=0;j<16;j++) if (r.nextInt(100)<chance) seen|=1<<j;
            memSeen[i]=seen;
            extra[i]=-1;
        }
    }

    private void move(int i,Random r) {
        int keys=input[i],dx=axis(keys,1,0),dz=axis(keys,3,2);
        if (cool[i]>0) cool[i]--;
        if (jump[i]>0) jump[i]--;
        if (stun[i]>0) stun[i]--;
        if (boost[i]>0) boost[i]--;
        if (jumpBuf[i]>0) jumpBuf[i]--;
        if (game==RELAY && extra[i]>0) extra[i]--;
        if (game==LASER && oaux[i]>0) oaux[i]--;
        if (stun[i]>0) {
            pvx[i]=pvz[i]=remX[i]=remZ[i]=0;
            jumpBuf[i]=0;
        } else if ((keys&16)!=0 && !(game==REDLIGHT && subPhase!=0) && !(game==MEMORY && subPhase!=1)) {
            jumpBuf[i]=ACTION_BUFFER;
        }
        if (game==REDLIGHT && subPhase!=0) jumpBuf[i]=0;
        boolean press=jumpBuf[i]>0 && cool[i]==0 && stun[i]==0;

        if (game==BOSS && i==boss) {
            if (cool[i]==6) audio.accept(BoardCue.CHARGE);
            angle=(angle+dx*7+360)%360;
            if (press) {
                jumpBuf[i]=0;
                for (int j=-1;j<=1;j++) spawn(1,0,0,toRadians(angle+j*12),time%3==0?27:22);
                audio.accept(BoardCue.FIRE);
                cool[i]=FAN_COOLDOWN;
            }
            return;
        }

        if (game==HAMMER && i==boss) {
            if (charge>0) {
                moveWithFeel(i,dx,dz,32,88,72,true,420,false,0,false);
                if (--charge==0) {
                    audio.accept(BoardCue.HAMMER_SLAM);
                    auxTimer=12;
                    cool[i]=HAMMER_COOLDOWN;
                    spawnRaw(1,x[i],z[i],0,0,58);
                    for (int j=0;j<4;j++) if (j!=boss && has(j) && out[j]==0) {
                        double d=hypot(x[j]-x[i],z[j]-z[i]);
                        if (d<=HAMMER_DIRECT_R) {
                            hp[j]=0; out[j]=1; stun[j]=HAMMER_STUN_TICKS;
                            double a=d<1?j*PI/2:atan2(z[j]-z[i],x[j]-x[i]);
                            x[j]=(int)round(x[j]+90*cos(a));
                            z[j]=(int)round(z[j]+90*sin(a));
                            clampCircle(j,450);
                            audio.accept(BoardCue.HIT);
                        }
                    }
                }
            } else {
                moveWithFeel(i,dx,dz,144,86,66,true,420,false,0,false);
                if (press) {
                    jumpBuf[i]=0;
                    charge=HAMMER_CHARGE_TICKS;
                    audio.accept(BoardCue.HAMMER_CHARGE);
                }
            }
            return;
        }

        if (game==HAMMER) {
            if (press && jump[i]==0) {
                jumpBuf[i]=0;
                jump[i]=HAMMER_JUMP_TICKS;
                cool[i]=HAMMER_JUMP_COOLDOWN;
                audio.accept(BoardCue.WAVE_JUMP);
            }
            if (stun[i]==0) moveWithFeel(i,dx,dz,192,86,66,true,450,false,0,false);
            return;
        }

        if (game==ZONE) {
            if (press) {
                jumpBuf[i]=0;
                jump[i]=5;
                cool[i]=ZONE_SHOVE_COOLDOWN;
                audio.accept(BoardCue.DASH);
                for (int j=0;j<4;j++) if (j!=i && has(j) && out[j]==0 && (ffa() || team[j]!=team[i])) {
                    double d=hypot(x[j]-x[i],z[j]-z[i]);
                    if (d<=ZONE_SHOVE_RANGE) {
                        double ux=d<1?(dx!=0 || dz!=0?dx/hypot(dx,dz):cos(j*PI/2)):(x[j]-x[i])/d;
                        double uz=d<1?(dx!=0 || dz!=0?dz/hypot(dx,dz):sin(j*PI/2)):(z[j]-z[i])/d;
                        x[j]=bound((int)round(x[j]+ux*ZONE_SHOVE_FORCE));
                        z[j]=bound((int)round(z[j]+uz*ZONE_SHOVE_FORCE));
                        stun[j]=5;
                        pvx[j]=pvz[j]=remX[j]=remZ[j]=0;
                        audio.accept(BoardCue.HIT);
                    }
                }
            }
            if (stun[i]==0) moveWithFeel(i,dx,dz,176,86,66,false,470,false,0,false);
            return;
        }

        if (game==CROWN) {
            if (press) {
                jumpBuf[i]=0;
                jump[i]=CROWN_DASH_TICKS;
                cool[i]=CROWN_DASH_COOLDOWN;
                audio.accept(BoardCue.DASH);
            }
            if (stun[i]==0) {
                boolean holding=beamTarget==i;
                int maxSp16=jump[i]>0?(holding?352:400):(holding?CROWN_CARRY_SPEED16:CROWN_BASE_SPEED16);
                moveWithFeel(i,dx,dz,maxSp16,jump[i]>0?95:86,66,false,470,false,0,false);
            }
            return;
        }

        if (game==LASER) {
            if (press && jump[i]==0) {
                jumpBuf[i]=0;
                jump[i]=LASER_JUMP_TICKS;
                cool[i]=LASER_JUMP_COOLDOWN;
                audio.accept(BoardCue.WAVE_JUMP);
            }
            if (stun[i]==0) moveWithFeel(i,dx,dz,184,86,66,true,LASER_R,true,LASER_CENTER_R+18,false);
            return;
        }

        if (game==REDLIGHT) {
            int moved=0;
            if (press) {
                jumpBuf[i]=0;
                jump[i]=RED_DASH_TICKS;
                cool[i]=RED_DASH_COOLDOWN;
                audio.accept(BoardCue.DASH);
            }
            if (stun[i]==0) {
                if (jump[i]>0) moved=13;
                else if (dz<0) moved=7;
                x[i]=min(450,x[i]+moved);
            }
            // Judge velocity on red light after 2 ticks of turning grace.
            if (subPhase==2 && auxTimer>=2 && stun[i]==0 && moved>2 && x[i]<450) {
                stun[i]=RED_STUN_TICKS;
                jump[i]=0;
                x[i]=max(-450,x[i]-85);
                beamTarget=i;
                beamTimer=14;
                audio.accept(BoardCue.ZAP);
            }
            if (x[i]>=450) {
                audio.accept(BoardCue.FINISH);
                score[i]=1000+(duration()-time);
                out[i]=1;
            } else score[i]=x[i]+450;
            return;
        }

        if (game==RELAY) {
            if (press) {
                jumpBuf[i]=0;
                if (carry[i]>0) {
                    int mate=-1;
                    for (int j=0;j<4;j++) if (j!=i && has(j) && team[j]==team[i]) mate=j;
                    double tx=mate>=0?x[mate]-x[i]:(team[i]==0?-300:300);
                    double tz=mate>=0?z[mate]-z[i]:(team[i]==0?-300:300);
                    double dist=max(1,hypot(tx,tz));
                    double range=min(340,dist);
                    int vxPass=(int)round((tx/dist)*range/RELAY_PASS_TICKS);
                    int vzPass=(int)round((tz/dist)*range/RELAY_PASS_TICKS);
                    spawnRaw(10+carry[i],x[i],z[i],vxPass,vzPass,RELAY_PASS_TICKS);
                    carry[i]=0;
                    extra[i]=14;
                    cool[i]=16;
                    audio.accept(BoardCue.PASS_THROW);
                } else {
                    jump[i]=DASH_TICKS;
                    cool[i]=28;
                    audio.accept(BoardCue.DASH);
                }
            }
            if (stun[i]==0) {
                int base=jump[i]>0?28:boost[i]>0?16:carry[i]>0?11:13;
                moveWithFeel(i,dx,dz,base*16,jump[i]>0?95:86,66,false,470,false,0,true);
            }
            // Dash lunge steals carried star from enemy.
            if (jump[i]>0 && carry[i]==0) {
                for (int j=0;j<4;j++) if (j!=i && has(j) && team[j]!=team[i] && carry[j]>0 && stun[j]==0) {
                    double d=hypot(x[j]-x[i],z[j]-z[i]);
                    if (d<85) {
                        int val=carry[j];
                        carry[j]=0;
                        stun[j]=16;
                        extra[j]=20;
                        double a=d<1?r.nextDouble()*PI*2:atan2(z[j]-z[i],x[j]-x[i]);
                        int sx=bound((int)round(x[j]-55*cos(a)));
                        int sz=bound((int)round(z[j]-55*sin(a)));
                        spawn(val,sx,sz,0,0);
                        audio.accept(BoardCue.HIT);
                        break;
                    }
                }
            }
            // Deposit star at own base vault.
            if (carry[i]>0) {
                int bx=team[i]==0?-RELAY_BASE_X:RELAY_BASE_X;
                int bz=team[i]==0?-RELAY_BASE_Z:RELAY_BASE_Z;
                if (hypot(x[i]-bx,z[i]-bz)<RELAY_BASE_R) {
                    int val=carry[i];
                    carry[i]=0;
                    boost[i]=0;
                    for (int j=0;j<4;j++) if (has(j) && team[j]==team[i]) score[j]+=val;
                    beamTarget=team[i];
                    auxTimer=18;
                    audio.accept(BoardCue.DEPOSIT);
                }
            }
            return;
        }

        if (press) {
            jumpBuf[i]=0;
            if (game==BOSS) audio.accept(BoardCue.DASH);
            if (game==RACE) audio.accept(BoardCue.HURDLE);
            jump[i]=game==ICE?17:game==RACE?12:game==BOSS?DASH_TICKS:game==MEMORY?6:5;
            cool[i]=game==RACE?21:game==ICE?25:game==BOSS?DASH_COOLDOWN:game==MEMORY?22:32;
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
            int base=jump[i]>0 && game!=ICE?(game==MEMORY?23:29):11;
            moveWithFeel(i,dx,dz,base*16,jump[i]>0?95:86,66,false,470,game==BOSS,185,false);
        }
        if (game==MEMORY) {
            // Normalized light shove lets rivals contest safe tiles without diagonal bias.
            double dlen=hypot(dx,dz);
            for (int j=0;j<4;j++) if (j!=i && has(j) && out[j]==0 && hypot(x[i]-x[j],z[i]-z[j])<68) {
                int push=jump[i]>0?11:5;
                if (dlen>0) {
                    x[j]=bound(x[j]+(int)round(dx/dlen*push));
                    z[j]=bound(z[j]+(int)round(dz/dlen*push));
                }
            }
            return;
        }
        int tile=cell(x[i],z[i],game==ICE?6:8);
        if (game==ICE) {
            score[i]=time;
            if (jump[i]==0 && grid[tile]<0) { out[i]=1; audio.accept(BoardCue.FALL); }
            double dlen=hypot(dx,dz);
            for (int j=0;j<4;j++) if (j!=i && has(j) && out[j]==0 && hypot(x[i]-x[j],z[i]-z[j])<64) {
                if (dlen>0) {
                    x[j]=bound(x[j]+(int)round(dx/dlen*5));
                    z[j]=bound(z[j]+(int)round(dz/dlen*5));
                }
            }
        }
        if (game==PAINT && grid[tile]!=team[i]+1) {
            grid[tile]=team[i]+1;
            audio.accept(BoardCue.BRUSH);
        }
    }

    private static int hurdleAt(int k,int t) { return -315+k*170-(k%2)*t/5; }
    public int hurdle(int k) { return hurdleAt(k,time); }

    private void objects() {
        if (game==ZONE || game==CROWN || game==LASER) return;
        for (int k=0;k<kind.length;k++) if (kind[k]!=0) {
            if (game==HAMMER) {
                oaux[k]+=HAMMER_SHOCK_SPEED;
                if ((oaux[k]-58)%(HAMMER_SHOCK_SPEED*6)==0 && oaux[k]<720) audio.accept(BoardCue.WAVE_HUM);
                for (int i=0;i<4;i++) if (i!=boss && has(i) && out[i]==0 && (vx[k]&(1<<i))==0) {
                    if (jump[i]>0 || stun[i]>0) continue;
                    double dx=x[i]-ox[k],dz=z[i]-oz[k],dist=hypot(dx,dz);
                    if (abs(dist-oaux[k])<=HAMMER_RING_HALF) {
                        vx[k]|=1<<i;
                        hp[i]--;
                        stun[i]=HAMMER_STUN_TICKS;
                        double a=dist<1?0:atan2(dz,dx);
                        x[i]=(int)round(x[i]+55*cos(a));
                        z[i]=(int)round(z[i]+55*sin(a));
                        clampCircle(i,450);
                        audio.accept(BoardCue.HIT);
                        if (hp[i]<=0) out[i]=1;
                    }
                }
                if (oaux[k]>960) kind[k]=0;
                continue;
            }
            if (game==RELAY) {
                if (kind[k]>10) {
                    ox[k]=bound(ox[k]+vx[k]);
                    oz[k]=bound(oz[k]+vz[k]);
                    oaux[k]--;
                    boolean caught=false;
                    for (int i=0;i<4;i++) if (has(i) && out[i]==0 && carry[i]==0 && extra[i]==0 && stun[i]==0) {
                        if (hypot(ox[k]-x[i],oz[k]-z[i])<72) {
                            carry[i]=kind[k]-10;
                            boost[i]=RELAY_BOOST_TICKS;
                            jumpBuf[i]=0;
                            audio.accept(BoardCue.PASS_CATCH);
                            kind[k]=0;
                            caught=true;
                            break;
                        }
                    }
                    if (!caught && oaux[k]<=0) {
                        kind[k]-=10;
                        vx[k]=vz[k]=0;
                    }
                    continue;
                }
                for (int i=0;i<4;i++) if (has(i) && out[i]==0 && carry[i]==0 && extra[i]==0 && stun[i]==0) {
                    if (hypot(ox[k]-x[i],oz[k]-z[i])<68) {
                        carry[i]=kind[k];
                        jumpBuf[i]=0;
                        audio.accept(kind[k]==3?BoardCue.BIG:BoardCue.COIN);
                        kind[k]=0;
                        break;
                    }
                }
                continue;
            }
            if (kind[k]<0 && ++kind[k]<-1) continue;
            if (kind[k]<0) audio.accept(BoardCue.IMPACT);
            ox[k]+=vx[k]; oz[k]+=vz[k];
            if (game==ORB) {
                if (abs(oz[k])>470) { vz[k]=-vz[k]; if (vz[k]==0) vz[k]=oz[k]>0?-4:4; oz[k]=bound(oz[k]); }
                if (abs(ox[k])>=480) {
                    if (abs(oz[k])<185) {
                        audio.accept(BoardCue.GOAL);
                        for (int i=0;i<4;i++) if (has(i) && team[i]==(ox[k]>0?0:1)) score[i]+=kind[k];
                        kind[k]=0;
                        continue;
                    }
                    vx[k]=-vx[k]; if (vx[k]==0) vx[k]=ox[k]>0?-4:4; ox[k]=bound(ox[k]);
                }
                if (abs(ox[k])>=465 && abs(oz[k])>=465 && vx[k]==0 && vz[k]==0) {
                    vx[k]=ox[k]>0?-4:4;
                    vz[k]=oz[k]>0?-4:4;
                }
            } else if (max(abs(ox[k]),abs(oz[k]))>510) { kind[k]=0; continue; }
            for (int i=0;i<4 && kind[k]!=0;i++) if (has(i) && out[i]==0) {
                double dx=ox[k]-x[i],dz=oz[k]-z[i],dist=hypot(dx,dz);
                if (kind[k]<0) { if (dist<115) stun[i]=25; continue; }
                if (dist>(game==BOSS?46:60)) continue;
                if (game==ORB) {
                    audio.accept(BoardCue.KICK);
                    int force=jump[i]>0?29:14;
                    double kx=dx,kz=dz;
                    if (dist<1) {
                        int ix=axis(input[i],1,0),iz=axis(input[i],3,2);
                        if (ix!=0 || iz!=0) { kx=ix; kz=iz; }
                        else {
                            kx=team[i]==0?1:-1;
                            kz=oz[k]>0?-0.4:oz[k]<0?0.4:(i%2==0?-0.2:0.2);
                        }
                        dist=hypot(kx,kz);
                    }
                    vx[k]=(int)round(force*kx/max(1e-6,dist));
                    vz[k]=(int)round(force*kz/max(1e-6,dist));
                    if (abs(ox[k])>=465 && abs(oz[k])>=465) {
                        if (ox[k]>0 && vx[k]>=0) vx[k]=-force;
                        else if (ox[k]<0 && vx[k]<=0) vx[k]=force;
                        if (oz[k]>0 && vz[k]>=0) vz[k]=-max(6,force/2);
                        else if (oz[k]<0 && vz[k]<=0) vz[k]=max(6,force/2);
                    }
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
        int prevSub=subPhase;
        wave(r);
        if (game==MEMORY && prevSub==0 && subPhase==1) memorySnapshot(tier,r);
        for (int i=0;i<4;i++) if (has(i) && out[i]==0) {
            boolean bot=(bots>>i&1)!=0;
            boolean exempt=!bot || isStuckExempt(i);
            if (bot) {
                if (exempt) {
                    stuck[i]=escape[i]=0;
                    if (game==REDLIGHT || game==MEMORY) input[i]=plan(i,tier,r);
                    else if (game==HAMMER || game==LASER) {
                        if ((time-1)%2==0) input[i]=plan(i,tier,r);
                    } else if (game==RELAY || game==ZONE || game==CROWN) {
                        if ((time-1)%max(2,9-tier*2)==0) input[i]=plan(i,tier,r);
                    } else if ((time-1)%(game==BOSS && i!=boss?DASH_TICKS/2:13-tier*3)==0) {
                        input[i]=plan(i,tier,r);
                    }
                } else if (escape[i]>0) {
                    input[i]=escapeKey[i];
                    if (--escape[i]==0) input[i]=plan(i,tier,r);
                } else {
                    boolean replan;
                    if (game==REDLIGHT || game==MEMORY) replan=true;
                    else if (game==HAMMER || game==LASER) replan=(time-1)%2==0;
                    else if (game==RELAY || game==ZONE || game==CROWN) replan=(time-1)%max(2,9-tier*2)==0 || (input[i]&15)==0;
                    else replan=(time-1)%(game==BOSS && i!=boss?DASH_TICKS/2:13-tier*3)==0
                            || (input[i]&15)==0 && (game==ORB || game==PAINT || game==METEOR);
                    if (replan) input[i]=plan(i,tier,r);
                }
            }
            int px=x[i],pz=z[i];
            move(i,r);
            if (bot) {
                if (exempt) {
                    stuck[i]=escape[i]=0;
                } else if (escape[i]==0) {
                    int moved=abs(x[i]-px)+abs(z[i]-pz);
                    if (moved<=2) {
                        if (++stuck[i]>=STUCK_THRESHOLD) {
                            stuck[i]=0;
                            escape[i]=ESCAPE_TICKS;
                            escapeKey[i]=escapeDirection(i,r);
                            input[i]=escapeKey[i];
                        }
                    } else stuck[i]=0;
                }
                lastX[i]=x[i]; lastZ[i]=z[i];
            }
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
        boolean memDone=game==MEMORY && (subRound>=MEM_ROUNDS || subPhase==2 && subTimer<=1 && alive<=1);
        boolean ended=time>=duration() || memDone
                || (game==ICE || isBoss(game)) && alive<=1
                || (game==RACE || game==REDLIGHT) && alive==0;
        if (!ended) return false;
        int[] prizes={10,6,3,1};
        for (int i=0;i<4;i++) if (has(i)) {
            if (isBoss(game)) score[i]=(i==boss)==(alive==1)?1:0;
            if (game==ICE && out[i]==0) score[i]++;
        }
        for (int i=0;i<4;i++) if (has(i)) reward[i]=(game==METEOR?score[i]:0)+
                (ffa()?prizes[place(i)]:place(i)>0?0:isBoss(game)?(i==boss?12:8):10);
        return true;
    }

    private static int steer(double a,double b) {
        return (a<-6?1:a>6?2:0)|(b<-6?4:b>6?8:0);
    }

    private static int validMissKey(Random r) {
        return MISS_DIRS[r.nextInt(MISS_DIRS.length)]|(r.nextInt(3)==0?16:0);
    }

    private boolean isStuckExempt(int i) {
        if (stun[i]>0 || game==RACE) return true;
        if (game==BOSS && i==boss) return true;
        if (game==REDLIGHT && subPhase!=0) return true;
        if (game==MEMORY) {
            if (subPhase!=1) return true;
            int myTile=cell(x[i],z[i],4);
            boolean safeKnown=(memSeen[i]>>myTile&1)!=0 && grid[myTile]==target;
            if (safeKnown || extra[i]==myTile) return true;
        }
        if (game==ICE && grid[cell(x[i],z[i],6)]==0) return true;
        return game==HAMMER && i==boss && charge>0;
    }

    private int escapeDirection(int i,Random r) {
        int gx=x[i]>=440?-1:x[i]<=-440?1:0;
        int gz=z[i]>=440?-1:z[i]<=-440?1:0;
        double ex,ez;
        if (gx!=0 || gz!=0) {
            if (gx!=0 && gz!=0) {
                ex=r.nextBoolean()?gx:gx*0.4;
                ez=r.nextBoolean()?gz:gz*0.4;
                if (abs(ex)<0.5 && abs(ez)<0.5) { ex=gx; ez=gz; }
            } else if (gx!=0) {
                ex=gx;
                ez=r.nextBoolean()?1:-1;
            } else {
                ex=r.nextBoolean()?1:-1;
                ez=gz;
            }
        } else if (game==RELAY && (hypot(x[i]+RELAY_PILLAR_OFF,z[i]-RELAY_PILLAR_OFF)<RELAY_PILLAR_R+50
                || hypot(x[i]-RELAY_PILLAR_OFF,z[i]+RELAY_PILLAR_OFF)<RELAY_PILLAR_R+50)) {
            int pSign=hypot(x[i]+RELAY_PILLAR_OFF,z[i]-RELAY_PILLAR_OFF)<hypot(x[i]-RELAY_PILLAR_OFF,z[i]+RELAY_PILLAR_OFF)?-1:1;
            double rx=x[i]-pSign*RELAY_PILLAR_OFF,rz=z[i]+pSign*RELAY_PILLAR_OFF;
            double flip=r.nextBoolean()?1:-1;
            ex=-rz*flip+rx*0.35;
            ez=rx*flip+rz*0.35;
        } else {
            int cx=axis(input[i],1,0),cz=axis(input[i],3,2);
            if (cx!=0 || cz!=0) {
                double flip=r.nextBoolean()?1:-1;
                ex=-cz*flip;
                ez=cx*flip;
            } else if (hypot(x[i],z[i])>35) {
                ex=-x[i]; ez=-z[i];
            } else {
                int dir=MISS_DIRS[r.nextInt(MISS_DIRS.length)];
                return dir|(game==ORB && cool[i]==0?16:0);
            }
        }
        int keys=steer(ex*40,ez*40);
        if ((keys&15)==0) keys=MISS_DIRS[r.nextInt(MISS_DIRS.length)];
        if (game==ORB && cool[i]==0) keys|=16;
        return keys;
    }

    private int[] avoidRelayPillar(int i,double dx,double dz) {
        int[][] pillars={{-RELAY_PILLAR_OFF,RELAY_PILLAR_OFF},{RELAY_PILLAR_OFF,-RELAY_PILLAR_OFF}};
        double len=hypot(dx,dz);
        if (len<1) return new int[]{0,0};
        for (int[] p:pillars) {
            double rx=p[0]-x[i],rz=p[1]-z[i];
            double proj=(rx*dx+rz*dz)/len;
            if (proj>0 && proj<len) {
                double perp=abs(rx*dz-rz*dx)/len;
                if (perp<RELAY_PILLAR_R+34) {
                    double cross=rx*dz-rz*dx;
                    double s=cross>=0?1:-1;
                    return new int[]{(int)round(dx*0.35-dz*s),(int)round(dz*0.35+dx*s)};
                }
            }
        }
        return null;
    }

    int plan(int i,int tier,Random r) {
        if (game==REDLIGHT) {
            if (stun[i]>0) return 0;
            if (subPhase==0) {
                // Higher tiers dash earlier in green so cooldown/dash never spills into red.
                boolean canDash=cool[i]==0 && subTimer>10+(4-tier)*4 && r.nextInt(100)<18+tier*6;
                return canDash?20:4;
            }
            if (subPhase==1) {
                // Yellow warning lasts RED_YELLOW_TICKS (13) ticks and movement is still legal:
                // skilled tiers squeeze closer to the yellow->red boundary before braking,
                // while low tiers brake unevenly/timidly on yellow yet still mistime red.
                if (extra[i]<0) {
                    int base = tier >= 4 ? 11 : tier == 3 ? 10 : tier == 2 ? 8 : tier == 1 ? 6 : 4;
                    int jitter = tier >= 3 ? 2 : tier == 2 ? 3 : 4;
                    extra[i] = base + r.nextInt(jitter);
                }
                if (auxTimer < extra[i]) return 4;
                return 0;
            }
            // RED (zap activates at auxTimer >= 2): LUNATIC/GODLIKE hold full discipline;
            // lower tiers only risk an early braking slip without compounding across all 40 red ticks.
            if (tier >= 3) return 0;
            if (tier == 2) return auxTimer == 2 && r.nextInt(100) < 4 ? 4 : 0;
            if (tier == 1) return auxTimer >= 2 && auxTimer <= 6 && r.nextInt(100) < 4 ? 4 : 0;
            return auxTimer >= 2 && auxTimer <= 10 && r.nextInt(100) < 6 ? 4 : 0;
        }
        if (game==MEMORY) {
            if (subPhase!=1) return 0;
            int myTile=cell(x[i],z[i],4);
            int seen=memSeen[i];
            int bestTile=-1;
            double bestDist=1e9;
            for (int j=0;j<16;j++) if ((seen>>j&1)!=0 && grid[j]==target) {
                double d=hypot(center(j%4,4)-x[i],center(j/4,4)-z[i]);
                if (d<bestDist) { bestDist=d; bestTile=j; }
            }
            if (bestTile<0) {
                if (extra[i]<0) {
                    // Low tiers tend to follow the crowd; higher tiers pick an unruled-out tile.
                    if (tier<=1 && r.nextInt(100)<65) {
                        int pick=-1;
                        for (int j=0;j<4;j++) if (j!=i && has(j) && out[j]==0) { pick=cell(x[j],z[j],4); break; }
                        extra[i]=pick>=0?pick:r.nextInt(16);
                    } else {
                        int[] cand=new int[16];
                        int n=0;
                        for (int j=0;j<16;j++) if ((seen>>j&1)==0 || grid[j]==target) cand[n++]=j;
                        extra[i]=n>0?cand[r.nextInt(n)]:r.nextInt(16);
                    }
                }
                bestTile=extra[i];
            }
            double tx=center(bestTile%4,4),tz=center(bestTile/4,4);
            double dx=tx-x[i],dz=tz-z[i],dist=hypot(dx,dz);
            int keys=dist>28?steer(dx,dz):0;
            // Higher tiers shove rivals near the same tile.
            if (cool[i]==0 && dist<65 && tier>=2) {
                for (int j=0;j<4;j++) if (j!=i && has(j) && out[j]==0 && hypot(x[j]-x[i],z[j]-z[i])<72) {
                    keys|=16; break;
                }
            } else if (cool[i]==0 && dist>170 && myTile!=bestTile && tier>=1) {
                keys|=16;
            }
            return keys;
        }
        if (game==RELAY) {
            int bx=team[i]==0?-RELAY_BASE_X:RELAY_BASE_X;
            int bz=team[i]==0?-RELAY_BASE_Z:RELAY_BASE_Z;
            int mate=-1;
            for (int j=0;j<4;j++) if (j!=i && has(j) && team[j]==team[i]) mate=j;
            if (carry[i]>0) {
                if (mate>=0 && cool[i]==0 && tier>=1) {
                    double myD=hypot(bx-x[i],bz-z[i]);
                    double mateD=hypot(bx-x[mate],bz-z[mate]);
                    double gap=hypot(x[mate]-x[i],z[mate]-z[i]);
                    if (mateD+75<myD && gap>=120 && gap<=340 && r.nextInt(100)<22+tier*18) return 16;
                }
                return steer(bx-x[i],bz-z[i]);
            }
            double bestCost=1e9,a=0,b=0;
            boolean intercept=false;
            // Higher tiers intercept enemy carriers (especially 3-pt rainbow star!).
            if (tier>=1) for (int j=0;j<4;j++) if (has(j) && team[j]!=team[i] && carry[j]>0) {
                double d=hypot(x[j]-x[i],z[j]-z[i]);
                double cost=d/(carry[j]==3?2.4+tier*.4:1.3+tier*.2);
                if (cost<bestCost) { bestCost=cost; a=x[j]-x[i]; b=z[j]-z[i]; intercept=true; }
            }
            for (int k=0;k<kind.length;k++) if (kind[k]>0) {
                int val=kind[k]>10?kind[k]-10:kind[k];
                double d=hypot(ox[k]-x[i],oz[k]-z[i]);
                double weight=val==3?2.0+tier*.35:1.0;
                double cost=d/weight;
                if (cost<bestCost) { bestCost=cost; a=ox[k]-x[i]; b=oz[k]-z[i]; intercept=false; }
            }
            if (bestCost>1e8) {
                double ang=time*0.09+i*1.57;
                double tx=180*cos(ang),tz=180*sin(ang);
                return steer(tx-x[i],tz-z[i]);
            }
            int[] detour=avoidRelayPillar(i,a,b);
            if (detour!=null) { a=detour[0]; b=detour[1]; }
            int keys=steer(a,b);
            if (cool[i]==0 && (intercept && hypot(a,b)<170 || !intercept && hypot(a,b)>160 && tier>=1)) keys|=16;
            return keys;
        }
        if (game==HAMMER && i==boss) {
            double bestD=1e9;
            int tx=0,tz=0;
            int lead=3+tier*3;
            for (int j=0;j<4;j++) if (j!=boss && has(j) && out[j]==0) {
                double px=x[j]+axis(input[j],1,0)*lead;
                double pz=z[j]+axis(input[j],3,2)*lead;
                double d=hypot(px-x[i],pz-z[i]);
                if (d<bestD) { bestD=d; tx=(int)round(px); tz=(int)round(pz); }
            }
            if (bestD>1e8) return 0;
            int keys=steer(tx-x[i],tz-z[i]);
            if (cool[i]==0 && charge==0 && (bestD<185 || bestD<340 && r.nextInt(100)<35+tier*6))
                keys|=16;
            return keys;
        }
        if (game==HAMMER) {
            // Kite around the boss inside the circular ring.
            double dx=x[i]-x[boss],dz=z[i]-z[boss],bd=hypot(dx,dz);
            double a=-dz,b=dx;
            double rad=hypot(x[i],z[i]);
            if (bd<250) { a+=dx*1.5; b+=dz*1.5; }
            if (rad>380) { a-=x[i]*1.1; b-=z[i]*1.1; }
            int keys=steer(a,b);
            // Compute time until nearest expanding shockwave ring hits this challenger.
            int[] missPct={28,25,23,21,20};
            for (int k=0;k<kind.length;k++) if (kind[k]==1 && (vx[k]&(1<<i))==0) {
                double dist=hypot(x[i]-ox[k],z[i]-oz[k]);
                double gap=dist-oaux[k];
                int triggerLo=-20;
                int triggerHi=HAMMER_RING_HALF+55;
                if (gap>=triggerLo && gap<=triggerHi) {
                    if (jump[i]==0 && cool[i]==0 && r.nextInt(100)>=missPct[tier]) keys|=16;
                    break;
                }
            }
            return keys;
        }
        if (game==ZONE) {
            boolean goNext=subPhase==1 && kind[1]!=0 && (subTimer<=16 || (tier>=2 && subTimer<=24 && beamTarget>=0));
            double zx=goNext?ox[1]:ox[0],zz=goNext?oz[1]:oz[0];
            double dx=zx-x[i],dz=zz-z[i],dist=hypot(dx,dz);
            double a=dx,b=dz;
            int enemy=-1;
            double nearD=1e9;
            for (int j=0;j<4;j++) if (j!=i && has(j) && out[j]==0 && (ffa() || team[j]!=team[i])) {
                double d=hypot(x[j]-x[i],z[j]-z[i]);
                if (d<nearD) { nearD=d; enemy=j; }
            }
            if (dist<=ZONE_R-30) {
                // Orbit inside the ring away from the nearest enemy so bots hold zone without freezing.
                double orbAng=time*0.14+i*1.57;
                a=(zx+58*cos(orbAng))-x[i];
                b=(zz+58*sin(orbAng))-z[i];
                if (enemy>=0 && nearD<120) {
                    a+=(x[i]-x[enemy])*0.65;
                    b+=(z[i]-z[enemy])*0.65;
                }
            }
            int keys=steer(a,b);
            if ((keys&15)==0) {
                double ang=time*0.2+i*1.57;
                keys=steer(cos(ang)*30,sin(ang)*30);
            }
            if (cool[i]==0 && enemy>=0 && nearD<=ZONE_SHOVE_RANGE-8 && r.nextInt(100)<35+tier*15) {
                keys|=16;
            }
            return keys;
        }
        if (game==CROWN) {
            if (beamTarget==i) {
                // Holding crown: inverse-square threat repulsion + wall/corner avoidance.
                double rx=0,rz=0,minThreat=1e9;
                int nearest=-1;
                for (int j=0;j<4;j++) if (j!=i && has(j) && out[j]==0) {
                    double dx=x[i]-x[j],dz=z[i]-z[j],d=max(35,hypot(dx,dz));
                    if (d<minThreat) { minThreat=d; nearest=j; }
                    double w=10000.0/(d*d);
                    rx+=dx/d*w; rz+=dz/d*w;
                }
                if (abs(x[i])>300) rx-=Math.signum(x[i])*(abs(x[i])-300)*0.035;
                if (abs(z[i])>300) rz-=Math.signum(z[i])*(abs(z[i])-300)*0.035;
                if (abs(x[i])>340 && abs(z[i])>340) {
                    rx-=x[i]*0.015; rz-=z[i]*0.015;
                }
                // Tangent wrap when pushed into a side wall.
                if (abs(x[i])>370 && x[i]*rx>0 && nearest>=0) {
                    rx=-Math.signum(x[i])*2.5;
                    rz+=(z[i]>=z[nearest]?1:-1)*4.0;
                }
                if (abs(z[i])>370 && z[i]*rz>0 && nearest>=0) {
                    rz=-Math.signum(z[i])*2.5;
                    rx+=(x[i]>=x[nearest]?1:-1)*4.0;
                }
                double scale=100.0/max(0.01,hypot(rx,rz));
                int keys=steer(rx*scale,rz*scale);
                if ((keys&15)==0) keys=steer(-x[i]+(i%2==0?40:-40),-z[i]+(i<2?40:-40));
                if (cool[i]==0 && minThreat<145 && r.nextInt(100)<30+tier*16) keys|=16;
                return keys;
            }
            double tx=ox[0],tz=oz[0];
            if (beamTarget>=0) {
                int h=beamTarget;
                int lead=2+tier*3;
                tx=bound(x[h]+pvx[h]*lead/16);
                tz=bound(z[h]+pvz[h]*lead/16);
            }
            double dx=tx-x[i],dz=tz-z[i],d=hypot(dx,dz);
            int keys=steer(dx,dz);
            if ((keys&15)==0) {
                double ang=time*0.18+i*1.57;
                keys=steer(cos(ang)*30,sin(ang)*30);
            }
            if (cool[i]==0 && d>85 && d<230 && (beamTarget<0 || beamTimer<=6) && r.nextInt(100)<25+tier*17) {
                keys|=16;
            }
            return keys;
        }
        if (game==LASER) {
            double pa=atan2(z[i],x[i]),pr=hypot(x[i],z[i]);
            double angSpeedRad=toRadians((32+(time*44)/max(1,duration()))/10.0);
            double minTti=1e9;
            int beams=subPhase==1?2:1;
            for (int b=0;b<beams;b++) {
                double ba=toRadians((angle+b*1800)/10.0);
                double diff=atan2(sin(pa-ba),cos(pa-ba));
                double approach=diff*subRound;
                if (approach>=-0.08) {
                    double tti=(approach<0?0:approach)/max(0.005,angSpeedRad);
                    if (tti<minTti) minTti=tti;
                }
            }
            // Orbit around safe mid-radius ring (280), running counter when ready to jump for bonus points.
            int dir=(cool[i]==0 && tier>=2)?-subRound:subRound;
            double tx=-sin(pa)*dir,tz=cos(pa)*dir;
            double targetR=285;
            double radial=(targetR-pr)*0.015;
            double a=tx*60+cos(pa)*radial*60;
            double b=tz*60+sin(pa)*radial*60;
            int keys=steer(a,b);
            if ((keys&15)==0) keys=steer(-sin(pa)*dir*40,cos(pa)*dir*40);
            int[] jumpChance={40,56,72,86,95};
            if (jump[i]==0 && cool[i]==0 && minTti<=4.8 && minTti>=0.4 && r.nextInt(100)<jumpChance[tier]) {
                keys|=16;
            }
            return keys;
        }
        // Existing 6 minigames: keep behavior identical except eliminating self-canceling/stuck outputs.
        boolean challenger=game==BOSS && i!=boss;
        int misses=challenger?max(2,4-tier):4-tier;
        if (r.nextInt(12)<misses || challenger && r.nextInt(15)==0) {
            return game==RACE?4:game==BOSS?r.nextInt(32):validMissKey(r);
        }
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
            int n=game==ICE?6:8,myTile=cell(x[i],z[i],n);
            for (int j=0;j<n*n;j++) if (game==ICE?grid[j]==0:grid[j]!=team[i]+1 && j!=myTile) {
                int dx=center(j%n,n)-x[i],dz=center(j/n,n)-z[i];
                double cost=hypot(dx,dz);
                if (game==PAINT) {
                    if ((j/8<4)!=(i%2==0)) cost+=tier*18;
                    if (grid[j]!=0) cost*=1-.08*tier;
                }
                if (cost<best) { a=dx; b=dz; best=cost; }
            }
            if (game==ICE) {
                if (best>=1e5) {
                    int bestLife=0;
                    for (int j=0;j<36;j++) if (grid[j]>bestLife) {
                        bestLife=grid[j];
                        a=center(j%6,6)-x[i];
                        b=center(j/6,6)-z[i];
                        best=hypot(a,b);
                    }
                    if (best>=1e5) { a=-x[i]; b=-z[i]; best=hypot(a,b); }
                }
                return steer(a,b)|(grid[myTile]!=0 && (best>85 || grid[myTile]<0)?16:0);
            }
        }
        boolean foundObj=false;
        for (int k=0;k<kind.length;k++) if (kind[k]!=0) {
            double dx=ox[k]-x[i],dz=oz[k]-z[i];
            if (kind[k]<0) {
                if (hypot(dx,dz)<130 && -kind[k]<6+tier*4) {
                    double ex=abs(x[i])>=420?-x[i]:-dx+9;
                    double ez=abs(z[i])>=420?-z[i]:-dz+9;
                    return steer(ex,ez)|16;
                }
                continue;
            }
            double cost=hypot(dx,dz)/kind[k];
            if (game==PAINT) {
                if (hypot(dx,dz)<=10) continue;
                cost*=.2;
            }
            if (game==ORB) {
                int sign=team[i]==0?1:-1;
                if ((i%2==0)!=(oz[k]<0)) cost+=tier*35;
                double tx=ox[k],tz=oz[k];
                boolean aligned=dx*sign>=32 && abs(dz)<=42;
                if (!aligned) {
                    tx=max(-430,min(430,ox[k]-sign*80));
                    tz=max(-430,min(430,oz[k]+oz[k]*.16));
                    if (hypot(tx-x[i],tz-z[i])<45) {
                        // Ball is pinned near wall/corner: drive through the ball toward the open field.
                        tx=ox[k];
                        tz=oz[k];
                        if (hypot(tx-x[i],tz-z[i])<=8) {
                            tx=sign*480;
                            tz=0;
                        }
                    }
                }
                dx=tx-x[i]; dz=tz-z[i];
            }
            if (cost<best) { best=cost; a=dx; b=dz; foundObj=true; }
        }
        if (best>=1e5 && (game==ORB || game==PAINT || game==METEOR)) {
            if (game==ORB) {
                int sign=team[i]==0?1:-1;
                double tx=-sign*160,tz=(i%2==0?-120:120)+60*sin(time*0.09+i);
                a=tx-x[i]; b=tz-z[i];
            } else if (game==PAINT) {
                double oppD=1e9;
                for (int j=0;j<4;j++) if (has(j) && team[j]!=team[i]) {
                    double dx=x[j]-x[i],dz=z[j]-z[i],d=hypot(dx,dz);
                    if (d>70 && d<oppD) { oppD=d; a=dx; b=dz; }
                }
                if (oppD>=1e8) {
                    double ang=time*0.1+i*1.57;
                    a=200*cos(ang)-x[i]; b=200*sin(ang)-z[i];
                }
            } else {
                double ang=time*0.08+i*1.57;
                a=160*cos(ang)-x[i]; b=160*sin(ang)-z[i];
            }
            return steer(a,b);
        }
        int keys=steer(a,b);
        if ((keys&15)==0 && (game==ORB || game==PAINT)) {
            double ang=time*0.15+i*1.57;
            keys=steer(cos(ang)*30,sin(ang)*30);
        }
        boolean dash=(foundObj && game==ORB && hypot(a,b)<70)
                || (game!=ORB && best>120 && best<1000);
        return keys|(dash?16:0);
    }

    int size() {
        int total=15;
        for (int[] row:rows) total+=row.length;
        return total;
    }
    void write(int[] data,int at) {
        data[at++]=game; data[at++]=mask; data[at++]=time; data[at++]=boss; data[at++]=angle;
        data[at++]=subPhase; data[at++]=subTimer; data[at++]=subRound; data[at++]=target;
        data[at++]=beamTarget; data[at++]=beamTimer; data[at++]=charge; data[at++]=auxTimer;
        data[at++]=zoneMode; data[at++]=lastBoss;
        for (int[] row:rows) { System.arraycopy(row,0,data,at,row.length); at+=row.length; }
    }
    void read(int[] data,int at) {
        game=data[at++]; mask=data[at++]; time=data[at++]; boss=data[at++]; angle=data[at++];
        subPhase=data[at++]; subTimer=data[at++]; subRound=data[at++]; target=data[at++];
        beamTarget=data[at++]; beamTimer=data[at++]; charge=data[at++]; auxTimer=data[at++];
        zoneMode=data[at++]; lastBoss=data[at++];
        for (int[] row:rows) { System.arraycopy(data,at,row,0,row.length); at+=row.length; }
    }
}
