package io.github.hiroaaaa.ballsports.card;

import java.util.Arrays;
import java.util.Random;

/** Only the server resolves dice and cards. Timed phases expose the previous pose to renderers. */
public final class Monopoly {
    public static final int ROLL=0,DICE=1,MOVE=2,BUY=3,DRAW=4,JAIL=5,DEBT=6,END=7,WON=8,OUT=9;
    public static final int THROW=6,PAY=7,PASS=8,CLAIM=9,SKIP=10,BUILD=32,SELL=64,LOAN=96,REDEEM=128;
    public static final int DEFAULT_LIMIT=30,INFLATION_START=16,INFLATION_STEP=5,MAX_INFLATION_MULT=5;
    public static final int TAX_INCOME_MIN=100,TAX_LUXURY_MIN=150,TAX_INCOME_CAP=400,TAX_LUXURY_CAP=500,
            TAX_CASH_DIVISOR=10,UNLIMITED_TAX_START=50,UNLIMITED_TAX_STEP=50,UNLIMITED_TAX_MAX_BONUS=2000;
    public static final int[] HOUSE_RENT_MULT={0,5,14,32,52,72};
    public static final int[] GROUP={-1,0,-2,0,8,1,-3,1,-1,2,9,2,8,3,-4,3,
            -1,4,-2,4,8,5,9,5,-1,6,-3,6,8,7,-4,7};
    public final int[] cash=new int[4],pos=new int[4],jail=new int[4],passes=new int[4],
            owner=new int[32],houses=new int[32],loan=new int[32];
    public int initial=1500,salary=200,limit=DEFAULT_LIMIT,round,mask,turn,phase,d1=1,d2=1,doubles,from,steps,
            card,owed,creditor=-1,next,mark=-1,action,amount,recipient=-1;
    public long since,changed=-100;
    public Monopoly() { Arrays.fill(owner,-1); }
    public void clear() {
        Arrays.fill(owner,-1);
        Arrays.fill(pos,0);
        Arrays.fill(houses,0);
        Arrays.fill(loan,0);
        mask=phase=round=amount=0;
        d1=d2=1;
        mark=-1;
    }
    public void start(int seats,long now) {
        if ((seats&15)!=seats || Integer.bitCount(seats)<2) throw new IllegalArgumentException();
        mask=seats;
        d1=d2=1;
        round=1;
        turn=Integer.numberOfTrailingZeros(mask);
        for (int[] a:new int[][]{pos,jail,passes,houses,loan}) Arrays.fill(a,0);
        Arrays.fill(owner,-1);
        Arrays.fill(cash,initial);
        doubles=owed=amount=0;
        mark=-1;
        changed=-100;
        enter(ROLL,now);
    }
    public boolean active() { return mask!=0 && phase!=WON; }
    public int price(int i) {
        int g=GROUP[i];
        return g<0?0:g==8?200:g==9?150:60+40*g;
    }
    public int cost(int i) { return 50*(1+GROUP[i]/2); }
    public int assets(int p) {
        int total=cash[p];
        for (int i=0;i<32;i++) if (owner[i]==p) total+=price(i)*(2-loan[i])/2+houses[i]*cost(i);
        return total;
    }
    private int count(int i,int p) {
        int n=0;
        for (int j=0;j<32;j++) if (GROUP[j]==GROUP[i] && owner[j]==p) n++;
        return n;
    }
    public boolean monopoly(int i) {
        return owner[i]>=0 && GROUP[i]>=0 && GROUP[i]<8 && count(i,owner[i])==2;
    }
    public boolean danger(int i) {
        int ahead=(i-pos[turn]+32)%32;
        return active() && phase==ROLL && ahead>=2 && ahead<=12 && owner[i]>=0 &&
                owner[i]!=turn && loan[i]==0 && houses[i]>0;
    }
    public static int rentMultiplier(int roundNumber) {
        if (roundNumber<INFLATION_START) return 1;
        return Math.min(MAX_INFLATION_MULT,2+(roundNumber-INFLATION_START)/INFLATION_STEP);
    }
    public int rentMultiplier() { return rentMultiplier(round); }
    public int rent(int i,int dice) {
        int p=owner[i];
        if (p<0 || loan[i]!=0) return 0;
        int n=count(i,p),mult=rentMultiplier();
        if (GROUP[i]==8) return (25<<(n-1))*mult;
        if (GROUP[i]==9) return dice*(n==2?10:4)*mult;
        int base=price(i)/10;
        return (houses[i]==0?base*n:base*HOUSE_RENT_MULT[houses[i]])*mult;
    }
    public boolean legal(int code) {
        int i=code&31, op=code-i;
        if (owner[i]!=turn || mask==0) return false;
        if (op==REDEEM) return loan[i]!=0 && cash[turn]>=price(i)*55/100;
        if (loan[i]!=0) return false;
        if (op==BUILD && (GROUP[i]>=8 || houses[i]>=5 || cash[turn]<cost(i))) return false;
        if (op==SELL && houses[i]==0) return false;
        for (int j=0;j<32;j++) if (GROUP[j]==GROUP[i]) {
            if (op==BUILD && (owner[j]!=turn || loan[j]!=0 || houses[j]<houses[i])) return false;
            if (op==SELL && houses[j]>houses[i] || op==LOAN && houses[j]>0) return false;
        }
        return op==BUILD || op==SELL || op==LOAN;
    }
    private void enter(int state,long now) { phase=state; since=now; }
    private void event(int op,int i,int delta,int other,long now) {
        action=op; mark=i; amount=delta; recipient=other; changed=now;
    }
    private void charge(int value,int to,int after,long now) {
        owed=value;
        creditor=to;
        next=after;
        settle(now);
    }
    private void settle(long now) {
        if (cash[turn]<owed) {
            for (int i=SELL;i<REDEEM;i++) if (legal(i)) { enter(DEBT,now); return; }
            if (creditor>=0) {
                cash[creditor]+=cash[turn];
                passes[creditor]+=passes[turn];
            }
            event(OUT,-1,-cash[turn],creditor,now);
            cash[turn]=owed=0;
            enter(OUT,now);
            return;
        }
        cash[turn]-=owed;
        if (creditor>=0) cash[creditor]+=owed;
        event(END,-1,-owed,creditor,now);
        owed=0;
        if (next==MOVE) move(d1+d2,now);
        else enter(next,now);
    }
    private void prison(long now) {
        from=pos[turn]; pos[turn]=8; jail[turn]=3; doubles=0;
        enter(JAIL,now);
    }
    private void move(int n,long now) {
        from=pos[turn]; steps=n; pos[turn]=(from+n)%32;
        enter(MOVE,now);
    }
    // Split colour groups can leave an unlimited game with no construction and growing cash.
    public int tax(int i) {
        int min=i==14?TAX_INCOME_MIN:TAX_LUXURY_MIN;
        int cap=i==14?TAX_INCOME_CAP:TAX_LUXURY_CAP;
        int base=Math.min(cap,Math.max(min,cash[turn]/TAX_CASH_DIVISOR));
        int extra=limit==0?Math.min(UNLIMITED_TAX_MAX_BONUS,Math.max(0,round-UNLIMITED_TAX_START)*UNLIMITED_TAX_STEP):0;
        return base+extra;
    }
    private void land(Random rng,long now) {
        int i=pos[turn],g=GROUP[i];
        if (i==24) prison(now);
        else if (g==-2 || g==-3) {
            card=(g==-2?0:6)+rng.nextInt(6);
            enter(DRAW,now);
        } else if (g==-4) charge(tax(i),-1,END,now);
        else if (g>=0 && owner[i]<0) enter(BUY,now);
        else if (owner[i]>=0 && owner[i]!=turn && loan[i]==0) charge(rent(i,d1+d2),owner[i],END,now);
        else enter(END,now);
    }
    private void draw(long now) {
        switch (card) {
            case 0: case 6: charge(card==0?-100:-150,-1,END,now); break;
            case 1: case 7: charge(card==1?50:100,-1,END,now); break;
            case 2: case 8: passes[turn]++; enter(END,now); break;
            case 3: case 9: move(((card==3?32:60)-pos[turn])%32,now); break;
            case 4: case 10: prison(now); break;
            default:
                int fee=0;
                for (int i=0;i<32;i++) if (owner[i]==turn) fee+=houses[i]==5?120:25*houses[i];
                charge(fee,-1,END,now);
        }
    }
    public int duration() {
        switch (phase) {
            case DICE:return 24;
            case MOVE:return steps*5;
            case DRAW:return 56;
            case OUT:case JAIL:case END:return 22;
            default:return 0;
        }
    }
    public boolean advance(Random rng,long now) { return advance(rng,now,false); }
    public boolean advance(Random rng,long now,boolean fast) {
        if (!active() || duration()==0) return false;
        if (phase==MOVE && from+steps>=32 && now-since>=BoardHud.delay((32-from)*5,fast) && changed<since) {
            cash[turn]+=salary;
            event(MOVE,-1,salary,-1,now);
            return true;
        }
        if (now-since<BoardHud.delay(duration(),fast)) return false;
        switch (phase) {
            case DICE:
                if (jail[turn]>0) {
                    if (d1==d2) { jail[turn]=0; move(d1+d2,now); }
                    else if (--jail[turn]==0) charge(50,-1,MOVE,now);
                    else enter(END,now);
                } else if (d1==d2 && ++doubles==3) prison(now);
                else { if (d1!=d2) doubles=0; move(d1+d2,now); }
                break;
            case MOVE: land(rng,now); break;
            case DRAW: draw(now); break;
            case JAIL: enter(END,now); break;
            case OUT:
                for (int i=0;i<32;i++) if (owner[i]==turn) {
                    owner[i]=creditor;
                    if (creditor<0) loan[i]=houses[i]=0;
                }
                mask&=~(1<<turn);
                doubles=0;
                finish(now);
                break;
            default: finish(now);
        }
        return true;
    }
    private void finish(long now) {
        if (doubles==0) {
            do {
                turn=(turn+1)%4;
                if (turn==0) round++;
            } while ((mask&1<<turn)==0);
        }
        if (Integer.bitCount(mask)==1 || limit>0 && round>limit) {
            for (int p=0;p<4;p++) if ((mask&1<<p)!=0 && assets(p)>assets(turn)) turn=p;
            enter(WON,now);
        } else enter(ROLL,now);
    }
    public boolean act(int code,Random rng,long now) {
        if (!active() || duration()!=0) return false;
        int i=pos[turn];
        if (phase==ROLL && code==THROW) {
            d1=1+rng.nextInt(6); d2=1+rng.nextInt(6);
            enter(DICE,now);
        } else if (phase==ROLL && jail[turn]>0 && code==PASS && passes[turn]>0) {
            passes[turn]--; jail[turn]=0;
        } else if (phase==ROLL && jail[turn]>0 && code==PAY && cash[turn]>=50) {
            jail[turn]=0; charge(50,-1,ROLL,now);
        } else if (phase==BUY && code==CLAIM && cash[turn]>=price(i)) {
            owner[i]=turn; cash[turn]-=price(i);
            event(CLAIM,i,-price(i),-1,now);
            enter(END,now);
        } else if (phase==BUY && code==SKIP) enter(END,now);
        else if (legal(code) && (phase!=DEBT || code>=SELL && code<REDEEM)) {
            i=code&31;
            int op=code-i,delta;
            if (op==BUILD) { houses[i]++; delta=-cost(i); }
            else if (op==SELL) { houses[i]--; delta=cost(i)/2; }
            else if (op==LOAN) { loan[i]=1; delta=price(i)/2; }
            else { loan[i]=0; delta=-price(i)*55/100; }
            cash[turn]+=delta;
            event(op,i,delta,-1,now);
            if (phase==DEBT) settle(now);
        } else return false;
        return true;
    }

    public int[] funding() {
        java.util.List<Integer> ops=new java.util.ArrayList<Integer>();
        for (int i=SELL;i<REDEEM;i++) if (legal(i)) ops.add(i);
        ops.sort(java.util.Comparator.comparingInt(op->op>=LOAN?price(op&31)/20:cost(op&31)/2));
        return ops.stream().mapToInt(Integer::intValue).toArray();
    }
    public int choose(int tier,Random policy) {
        int i=pos[turn],money=cash[turn],risk=0,free=0;
        for (int j=0;j<32;j++) if (owner[j]<0 && GROUP[j]>=0) free++;
        for (int d=2;d<=12;d++) {
            int k=(i+d)%32;
            if (owner[k]!=turn) risk+=rent(k,d)*(6-Math.abs(7-d));
        }
        int reserve=Math.min(200,tier<2?20*tier:60+(tier-2)*risk/48);
        if (phase==BUY) {
            boolean pair=count(i,turn)>0;
            boolean priority=GROUP[i]<8 && count(i,-1)==1;
            int need=pair || priority?0:reserve;
            if (tier>=2) return money>=price(i)+need?CLAIM:SKIP;
            if (pair || priority) return money>=price(i)?CLAIM:SKIP;
            return money>=price(i)+need && policy.nextInt(10)<8+tier?CLAIM:SKIP;
        }
        int best=THROW,score=Integer.MIN_VALUE;
        for (int j=0;j<32;j++) if (owner[j]==turn) {
            int op=phase==DEBT?(houses[j]>0?SELL:LOAN):(loan[j]!=0?REDEEM:BUILD);
            if (!legal(op+j)) continue;
            int opCost=op==BUILD?cost(j):price(j)*55/100;
            int buildReserve=op==BUILD && money>=opCost*2?0:reserve/2;
            if (phase!=DEBT && (money-buildReserve<opCost
                    || tier==0 && policy.nextInt(4)==0)) continue;
            int value=tier<2?policy.nextInt(100):price(j)+count(j,turn)*100;
            if (op==BUILD && phase!=DEBT) value+=200;
            if (tier>=3 && (houses[j]==2 && phase!=DEBT || houses[j]==3 && phase==DEBT)) value+=600;
            if (tier==4 && op==BUILD) value+=price(j)*100/cost(j);
            if (phase==DEBT) value=-value;
            if (value>score) { score=value; best=op+j; }
        }
        if (best!=THROW) return best;
        if (jail[turn]>0 && (tier<3 || free>=6 && risk<3600)) {
            if (passes[turn]>0) return PASS;
            if (money>=reserve+50) return PAY;
        }
        return THROW;
    }

    public int[] snapshot() {
        int[] data=new int[22+16+96];
        int[] head={initial,salary,limit,round,mask,turn,phase,d1,d2,doubles,from,steps,card,owed,creditor,next,
                mark,action,amount,recipient,(int)since,(int)changed};
        int offset=0;
        for (int[] a:new int[][]{head,cash,pos,jail,passes,owner,houses,loan}) {
            System.arraycopy(a,0,data,offset,a.length); offset+=a.length;
        }
        return data;
    }
    public void restore(int[] a) {
        if (a.length!=134) return;
        initial=a[0]; salary=a[1]; limit=a[2]; round=a[3]; mask=a[4]; turn=a[5]; phase=a[6];
        d1=a[7]; d2=a[8]; doubles=a[9]; from=a[10]; steps=a[11]; card=a[12]; owed=a[13];
        creditor=a[14]; next=a[15]; mark=a[16]; action=a[17]; amount=a[18]; recipient=a[19];
        since=a[20]; changed=a[21];
        int offset=22;
        for (int[] dest:new int[][]{cash,pos,jail,passes,owner,houses,loan}) {
            System.arraycopy(a,offset,dest,0,dest.length); offset+=dest.length;
        }
    }
}
