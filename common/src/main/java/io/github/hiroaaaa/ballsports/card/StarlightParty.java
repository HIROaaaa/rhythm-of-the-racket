package io.github.hiroaaaa.ballsports.card;

import java.util.Arrays;
import java.util.Random;
import static java.lang.Math.*;

public final class StarlightParty {
    public static final int ROLL=0,DICE=1,WALK=2,FORK=3,BUY=4,SHOP=5,STAR=6,LAND=7,
            INTRO=8,PLAY=9,PRIZE=10,RETURN=11,WON=12,EXACT=13,STEAL=14,REPLACE=15;
    public int pending, stolen=-1;
    private boolean purchase;
    public static final int DOUBLE=1,PRECISE=2,FLUTE=3,GATE=4,SHIELD=5;
    public static final int BASE_STAR_COST=20,STAR_COST_STEP=5,MAX_STAR_COST=50;
    public static final int[] PRICE={0,5,6,7,12,4};
    // The two inner paths bypass opposite corners of the perimeter.
    public static final String TILES="BLSBRDBCBLBRBSLBDBRSLBCBRBLDBSBR"+"LSDB";
    public int mask,turn,phase,age,round,limit=10,initial=10,star,from,steps,d1,d2,used,event,oldStar,starsSold;
    private int gameBagSize,gameBagPos,lastGame=-1,bossHistoryMask,lastBoss=-1;
    public final int[] pos=new int[4],coins=new int[4],stars=new int[4],wins=new int[4],earned=new int[4],
            shield=new int[4],bag=new int[12],bonus=new int[4],gameBag=new int[PartyArena.GAME_COUNT];
    public final PartyArena arena=new PartyArena();
    private final int[][] rows={pos,coins,stars,wins,earned,shield,bag,bonus,gameBag};

    public static int next(int p,boolean alt) {
        if (alt && (p==1 || p==17)) return p==1?32:34;
        return p==33?7:p==35?23:p==31?0:p+1;
    }
    public static int distance(int p,int goal) {
        int[] queue=new int[36],depth=new int[36];
        Arrays.fill(depth,-1);
        queue[0]=p;
        depth[p]=0;
        int end=1;
        for (int at=0;at<end;at++) {
            int here=queue[at];
            if (here==goal) return depth[here];
            for (int path=0;path<2;path++) {
                int q=next(here,path==1);
                if (depth[q]>=0) continue;
                depth[q]=1+depth[here];
                queue[end++]=q;
            }
        }
        throw new IllegalArgumentException("Unknown tile");
    }
    public int currentStarCost() {
        return Math.min(MAX_STAR_COST,BASE_STAR_COST+starsSold*STAR_COST_STEP);
    }
    public boolean has(int i) { return (mask>>i&1)!=0; }
    public boolean active() { return mask!=0 && phase!=WON; }
    public void clear() {
        pending=0; stolen=-1; purchase=false;
        mask=phase=age=turn=round=star=from=steps=d1=d2=used=event=oldStar=starsSold=0;
        gameBagSize=gameBagPos=bossHistoryMask=0; lastGame=lastBoss=-1;
        for (int[] row:rows) Arrays.fill(row,0);
    }
    public void start(int seats,Random r) {
        clear();
        mask=seats&15;
        if (Integer.bitCount(mask)<2) { clear(); return; }
        turn=Integer.numberOfTrailingZeros(mask);
        round=1;
        Arrays.fill(coins,initial);
        refillGameBag(mask,r);
        relocate(r);
    }
    public int lastGame() { return lastGame; }
    public int lastBoss() { return lastBoss; }
    public int[] currentBagCopy() { return Arrays.copyOf(gameBag,gameBagSize); }
    private void refillGameBag(int seats,Random r) {
        int[] pool=PartyArena.eligibleGames(seats);
        gameBagSize=pool.length;
        Arrays.fill(gameBag,0);
        for (int i=0;i<pool.length;i++) gameBag[i]=pool[i];
        // Fisher-Yates shuffle with an independent match RNG.
        for (int i=gameBagSize-1;i>0;i--) {
            int j=r.nextInt(i+1);
            int tmp=gameBag[i]; gameBag[i]=gameBag[j]; gameBag[j]=tmp;
        }
        // Prevent consecutive repeats across reshuffle boundaries.
        if (lastGame>=0 && gameBagSize>1 && gameBag[0]==lastGame) {
            int swap=1+r.nextInt(gameBagSize-1);
            int tmp=gameBag[0]; gameBag[0]=gameBag[swap]; gameBag[swap]=tmp;
        }
        gameBagPos=0;
    }
    int drawNextGame(Random r) {
        if (gameBagSize<=0 || gameBagPos>=gameBagSize) refillGameBag(mask,r);
        int g=gameBag[gameBagPos++];
        lastGame=g;
        return g;
    }
    private void relocate(Random r) {
        if (round>0 && star!=0) audio.accept(BoardCue.RELOCATE);
        oldStar=star;
        do { star=2+2*r.nextInt(15); } while (star==oldStar);
    }
    java.util.function.Consumer<BoardCue> audio=cue->{};
    private void enter(int state) {
        phase=state; age=0;
        switch (state) {
            case DICE: audio.accept(BoardCue.JUMP); break;
            case WALK: audio.accept(BoardCue.STEP); break;
            case FORK: audio.accept(BoardCue.FORK); break;
            case SHOP: audio.accept(BoardCue.OPEN); break;
            case STAR: audio.accept(BoardCue.STAR); break;
            case PLAY: audio.accept(BoardCue.GO); break;
            case PRIZE: audio.accept(BoardCue.WHISTLE); break;
            case WON: audio.accept(BoardCue.BONUS); break;
            default: break;
        }
    }
    void pay(int i,int amount) {
        coins[i]=max(0,coins[i]+amount);
        earned[i]+=max(0,amount);
    }
    private void rob(int target,Random r) {
        int n=min(coins[target],5+r.nextInt(4));
        if (n>0) stolen=target;
        pay(target,-n);
        pay(turn,n);
    }
    private void roll(int n,Random r) {
        d1=n>0?n:1+r.nextInt(10);
        d2=used==DOUBLE?1+r.nextInt(10):0;
        steps=d1+d2;
        enter(DICE);
    }
    public boolean act(int seat,int code,Random r) {
        if (!active() || !has(seat)) return false;
        if (phase==PLAY && code>=64 && code<96) {
            arena.input[seat]=code-64;
            return true;
        }
        if (turn!=seat) return false;
        int slot=turn*3;
        if (phase==ROLL && code==6) roll(0,r);
        else if (phase==ROLL && used==0 && code>=10 && code<=12 && bag[slot+code-10]!=0) {
            used=bag[slot+code-10];
            audio.accept(new BoardCue[]{BoardCue.DOUBLE,BoardCue.PRECISE,BoardCue.FLUTE,BoardCue.GATE,BoardCue.SHIELD}[used-1]);
            for (int i=code-10;i<2;i++) bag[slot+i]=bag[slot+i+1];
            bag[slot+2]=0;
            if (used==PRECISE) enter(EXACT);
            if (used==FLUTE) enter(STEAL);
            if (used==GATE) pos[turn]=star-1;
            if (used==SHIELD) shield[turn]=1;
        } else if (phase==EXACT && code>=1 && code<=6) roll(code,r);
        else if (phase==STEAL && code>=0 && code<4 && has(code) && code!=turn) { rob(code,r); enter(ROLL); }
        else if (phase==FORK && (code==0 || code==1)) { audio.accept(BoardCue.CHOOSE); step(code==1); }
        else if (phase==BUY && (code==0 || code==1)) {
            int cost=currentStarCost();
            if (code==1 && coins[turn]>=cost) {
                pay(turn,-cost);
                stars[turn]++;
                starsSold++;
                relocate(r);
                enter(STAR);
            } else shop(r);
        } else if (phase==SHOP && code>=0 && code<=5 && PRICE[code]<=coins[turn]) {
            if (code>0 && bag[slot+2]!=0) {
                pending=code;
                purchase=true;
                enter(REPLACE);
                return true;
            }
            if (code>0) {
                pay(turn,-PRICE[code]);
                audio.accept(BoardCue.SALE);
                give(code);
            }
            resume(r);
        } else if (phase==REPLACE && code>=0 && code<=3) {
            if (code!=0) {
                if (purchase) {
                    pay(turn,-PRICE[pending]);
                    audio.accept(BoardCue.SALE);
                }
                bag[slot+code-1]=pending;
            }
            pending=0;
            boolean shop=purchase;
            purchase=false;
            if (shop) resume(r);
            else enter(LAND);
        } else return false;
        return true;
    }
    private void give(int item) {
        for (int i=turn*3;i<turn*3+3;i++) if (bag[i]==0) { bag[i]=item; return; }
        pending=item;
        enter(REPLACE);
    }
    private void step(boolean alt) {
        from=pos[turn];
        pos[turn]=next(from,alt);
        steps--;
        enter(WALK);
    }
    private void shop(Random r) {
        if (TILES.charAt(pos[turn])=='S' && coins[turn]>=4) enter(SHOP);
        else resume(r);
    }
    private void resume(Random r) {
        if (steps==0) land(r);
        else if (pos[turn]==1 || pos[turn]==17) enter(FORK);
        else step(false);
    }
    void land(Random r) {
        enter(LAND);
        int n=limit-round<3?6:3;
        event=0;
        switch (TILES.charAt(pos[turn])) {
            case 'B': audio.accept(BoardCue.BLUE); pay(turn,n); break;
            case 'L':
                audio.accept(BoardCue.LUCK);
                event=1+r.nextInt(3);
                if (event==1) { event=1; pay(turn,8); }
                else if (event==2) give(1+r.nextInt(5));
                break;
            case 'D': audio.accept(BoardCue.DUEL); rob(leader(),r); break;
            case 'C':
                audio.accept(BoardCue.CHAOS);
                int chaos=r.nextInt(3);
                if (chaos==0) { relocate(r); break; }
                if (chaos==1) {
                    int sum=0,count=Integer.bitCount(mask);
                    for (int i=0;i<4;i++) if (has(i)) sum+=coins[i];
                    int extra=sum%count;
                    for (int i=0;i<4;i++) if (has(i)) coins[i]=sum/count+(extra-->0?1:0);
                    break;
                }
                lose(8);
                break;
            case 'R': audio.accept(BoardCue.RED); lose(n); break;
            default: break;
        }
    }
    private void lose(int n) {
        if (shield[turn]>0) { shield[turn]=0; audio.accept(BoardCue.BLOCK); }
        else { pay(turn,-n); event=-1; }
    }
    public int rank(int i) {
        int rank=0;
        for (int j=0;j<4;j++) if (has(j) && (stars[j]>stars[i] || stars[j]==stars[i] && coins[j]>coins[i])) rank++;
        return rank;
    }
    private int leader() {
        int best=-1;
        for (int j=0;j<4;j++) if (has(j) && j!=turn && (best<0 || rank(j)<rank(best))) best=j;
        return best;
    }
    void finish() {
        for (int[] stat:new int[][]{wins,earned}) {
            int best=0;
            for (int i=0;i<4;i++) if (has(i)) best=max(best,stat[i]);
            for (int i=0;i<4;i++) if (has(i) && stat[i]==best) {
                stars[i]++;
                bonus[i]|=stat==wins?1:2;
            }
        }
        enter(WON);
    }
    private int fluteTarget() {
        int cost=currentStarCost(),best=-1,bestScore=Integer.MIN_VALUE;
        for (int j=0;j<4;j++) if (has(j) && j!=turn) {
            int score=coins[j]*2+(coins[j]>=cost?20:0)+(coins[j]+8>=cost?10:0)-rank(j)*4;
            if (score>bestScore) { bestScore=score; best=j; }
        }
        return best;
    }
    public int choose(int tier,Random r) {
        int t = max(0, min(4, tier));
        int cash=coins[turn],dist=distance(pos[turn],star),cost=currentStarCost();
        boolean preserveStarCash = t >= 3 && cash >= cost && dist <= 12;
        switch (phase) {
            case REPLACE: {
                int low=0;
                for (int i=1;i<3;i++) if (PRICE[bag[turn*3+i]]<PRICE[bag[turn*3+low]]) low=i;
                if (t == 0 && r.nextInt(100) < 35) return r.nextInt(4);
                return PRICE[pending]>PRICE[bag[turn*3+low]]?low+1:0;
            }
            case FORK: {
                int optimal = distance(next(pos[turn],true),star)<distance(next(pos[turn],false),star)?1:0;
                int forkAcc = t == 0 ? 50 : (t == 1 ? 70 : (t == 2 ? 88 : 100));
                return r.nextInt(100) < forkAcc ? optimal : r.nextInt(2);
            }
            case BUY: return t >= 1 || r.nextInt(100) < 75 ? 1 : 0;
            case SHOP: {
                if (t == 0) return cash >= PRICE[DOUBLE] && r.nextBoolean() ? DOUBLE : 0;
                if (t == 1) {
                    if (cash >= cost + PRICE[DOUBLE]) return DOUBLE;
                    return cash >= PRICE[SHIELD] && shield[turn] == 0 && r.nextBoolean() ? SHIELD : 0;
                }
                // HARD..GODLIKE prioritize star-reaching items while preserving star purchase coins at tier >= 3.
                if (cash >= cost + PRICE[GATE] && dist > (t >= 3 ? 8 : 10)) return GATE;
                if (cash >= cost + PRICE[PRECISE] && dist <= 6) return PRECISE;
                if (cash >= cost + PRICE[DOUBLE]) return DOUBLE;
                if (!preserveStarCash && cash < cost && cash >= PRICE[FLUTE]) return FLUTE;
                if (!preserveStarCash && cash >= PRICE[SHIELD] && shield[turn] == 0 && (t >= 3 || cash < PRICE[FLUTE])) return SHIELD;
                return 0;
            }
            case EXACT: {
                int exactAcc = t == 0 ? 35 : (t == 1 ? 65 : (t == 2 ? 85 : 100));
                return r.nextInt(100) < exactAcc ? min(6, max(1, dist)) : 1 + r.nextInt(6);
            }
            case STEAL: return t >= 2 ? fluteTarget() : leader();
            case ROLL:
                if (used==0 && (t >= 2 || r.nextInt(100) < 35 + t * 25)) for (int i=0;i<3;i++) {
                    int item=bag[turn*3+i];
                    if (item==GATE && cash>=cost && dist>6 || item==PRECISE && dist<=6 && cash>=cost ||
                            item==FLUTE || item==DOUBLE && (t < 3 || dist > 4) || item==SHIELD && shield[turn]==0) return 10+i;
                }
                return 6;
            default: return -1;
        }
    }
    public void tick(Random r,int bots,int tier) {
        if (!active()) return;
        tick(r,bots,tier,false);
    }
    public void tick(Random r,int bots,int tier,boolean fast) {
        if (!active()) return;
        boolean quick=fast && (bots>>turn&1)!=0;
        age++;
        if (phase==DICE && age<=12 && age%3==0) audio.accept(BoardCue.ROLL);
        if (phase==DICE && age==15) audio.accept(BoardCue.LAND);
        if (phase==STAR && age==10) audio.accept(BoardCue.BURST);
        if (phase==INTRO && (age==50 || age==70 || age==90))
            audio.accept(age==50?BoardCue.THREE:age==70?BoardCue.TWO:BoardCue.ONE);
        if (phase==PRIZE && age==6) audio.accept(BoardCue.PAYOUT);
        switch (phase) {
            case DICE: if (age>=18) resume(r); break;
            case WALK:
                if (age>=BoardHud.delay(6,quick)) {
                    if (pos[turn]==star && coins[turn]>=currentStarCost()) enter(BUY);
                    else shop(r);
                }
                break;
            case STAR: if (age>=BoardHud.delay(22,quick)) shop(r); break;
            case LAND:
                if (age<BoardHud.delay(18,quick)) break;
                used=0;
                if (event!=3) do { turn=(turn+1)%4; } while (!has(turn));
                if (event!=3 && turn==Integer.numberOfTrailingZeros(mask)) {
                    int nextGame=drawNextGame(r);
                    arena.startGame(mask,round,nextGame,r,bossHistoryMask,lastBoss);
                    if (PartyArena.isBoss(nextGame)) {
                        lastBoss=arena.boss;
                        bossHistoryMask|=1<<arena.boss;
                        if ((bossHistoryMask&mask)==mask) bossHistoryMask=0;
                    }
                    enter(INTRO);
                } else enter(ROLL);
                break;
            case INTRO: if (age>=110) enter(PLAY); break;
            case PLAY:
                arena.audio=audio;
                if (arena.tick(r,bots,tier)) {
                    for (int i=0;i<4;i++) if (has(i)) {
                        pay(i,arena.reward[i]);
                        if (arena.place(i)==0) wins[i]++;
                    }
                    enter(PRIZE);
                }
                break;
            case PRIZE: if (age>=38) enter(RETURN); break;
            case RETURN:
                if (age>=18) {
                    if (round==limit) finish();
                    else { round++; if (limit-round==2) audio.accept(BoardCue.SPRINT); enter(ROLL); }
                }
                break;
            default:
                if ((bots>>turn&1)!=0 && age>=BoardHud.delay(16,quick)) act(turn,choose(tier,r),r);
        }
    }
    public int[] snapshot() {
        int[] head={mask,turn,phase,age,round,limit,initial,star,from,steps,d1,d2,used,event,oldStar,starsSold,
                gameBagSize,gameBagPos,lastGame,bossHistoryMask,lastBoss};
        int rowLen=40+gameBag.length;
        int[] data=Arrays.copyOf(head,head.length+rowLen+(phase>=INTRO && phase<=RETURN?arena.size():0));
        int at=head.length;
        for (int[] row:rows) { System.arraycopy(row,0,data,at,row.length); at+=row.length; }
        if (at<data.length) arena.write(data,at);
        if (phase==REPLACE) {
            data=Arrays.copyOf(data,at+1);
            data[at]=purchase?-pending:pending;
        }
        return data;
    }
    public void restore(int[] a) {
        if (a.length<56) return;
        mask=a[0]; turn=a[1]; phase=a[2]; age=a[3]; round=a[4]; limit=a[5]; initial=a[6];
        star=a[7]; from=a[8]; steps=a[9]; d1=a[10]; d2=a[11]; used=a[12]; event=a[13]; oldStar=a[14];
        starsSold=Math.max(0,a[15]);
        int headLen=16,rowCount=8;
        if (a.length>=21+40+gameBag.length) {
            gameBagSize=a[16]; gameBagPos=a[17]; lastGame=a[18]; bossHistoryMask=a[19]; lastBoss=a[20];
            headLen=21; rowCount=rows.length;
        } else {
            gameBagSize=gameBagPos=bossHistoryMask=0; lastGame=lastBoss=-1; Arrays.fill(gameBag,0);
        }
        int at=headLen;
        for (int r=0;r<rowCount;r++) {
            int[] row=rows[r];
            System.arraycopy(a,at,row,0,row.length);
            at+=row.length;
        }
        purchase=phase==REPLACE && a.length>at && a[at]<0;
        pending=phase==REPLACE && a.length>at?Math.abs(a[at]):0;
        if (a.length==at+arena.size()) arena.read(a,at);
    }
}
