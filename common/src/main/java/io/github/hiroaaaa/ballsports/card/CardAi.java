package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import io.github.hiroaaaa.ballsports.card.CardRound.Action;
import io.github.hiroaaaa.ballsports.card.CardRound.View;

/** Decisions consume only the acting seat's masked view and independent randomness. */
final class CardAi {
    static final class Move {
        final Action action;
        final int amount;
        final int[] indices;
        Move(Action action,int amount,int... indices) {
            this.action=action;
            this.amount=amount;
            this.indices=indices;
        }
        boolean apply(CardRound round,int seat) { return round.act(seat,action,amount,indices); }
    }

    private final CardRules rules;
    private final View v;
    private final int s,n,tier;
    private final Random rng;
    private final List<Integer> hand;

    CardAi(CardRules rules,View view,Random rng) {
        this(rules,view,rules.maidTier(),rng);
    }

    CardAi(CardRules rules,View view,int tier,Random rng) {
        this.rules=rules;
        v=view;
        this.tier=Math.max(0,Math.min(4,tier));
        this.rng=rng;
        s=v.turn;
        n=v.hands.length;
        hand=list(v.hands[s]);
    }

    private static List<Integer> list(int[] cards) {
        List<Integer> result=new ArrayList<>();
        for (int c:cards) result.add(c);
        return result;
    }
    private Move choose(Action a) { return new Move(a,0); }
    private double error() { return (rng.nextDouble()-.5)*(4-tier)*.12; }
    static boolean catches(int tier,Random rng) { return rng.nextInt(100)<30+17*tier; }

    Move decide() {
        switch (rules.game()) {
            case DOU_DIZHU: return landlord();
            case UNO: return uno();
            case TEXAS_HOLDEM: return poker();
            case ZHA_JIN_HUA: return duel();
            default:
                if (v.allows(BET)) return new Move(BET,v.min*(1+(rng.nextInt(10)<6-tier?1:0)));
                return rules.game()==CardRules.Game.BLACKJACK ? blackjack() : eleven();
        }
    }

    private Move landlord() {
        int[] counts=new int[15];
        for (int c:hand) counts[LandlordPlay.rank(c)]++;
        if (v.allows(BID)) {
            double power=error()*5;
            for (int i=0;i<15;i++) {
                power+=counts[i]*(i>=13?1.6:i>=11?.75:0);
                power+=counts[i]>=4?2:counts[i]==3?.6:counts[i]==1?-.16:0;
            }
            int bid=Math.min(3,(int)(power*17/hand.size()/2));
            return bid>=v.min ? new Move(BID,bid) : choose(PASS);
        }
        int[] ids=v.hint;
        if (ids.length==0) return choose(PASS);
        if (ids.length==hand.size()) return new Move(PLAY,0,ids);
        int next=(s+1)%n;
        boolean block=tier>=2 && v.flags[next]!=v.flags[s] && v.hands[next].length<=2;
        if (v.board.length==0) {
            if (tier==0 && rng.nextInt(3)==0) return new Move(PLAY,0,ids);
            // Prefer intact groups and long runs over breaking a bomb.
            int best=-100;
            for (int width=1;width<=3; width++) for (int r=0;r<15;r++) {
                for (int end=r;end<15 && counts[end]>=width;end++) {
                    int span=end-r+1;
                    if (span>1 && (end>=12 || span<(width==1?5:width==2?3:2))) continue;
                    int score=span*width*(3+tier)-r;
                    for (int j=r;j<=end;j++) if (counts[j]>width) score-=counts[j]>=4?30:tier;
                    if (block && span*width==v.hands[next].length) score+=r*2-25;
                    if (score<=best) continue;
                    best=score;
                    List<Integer> pick=new ArrayList<>();
                    int[] used=new int[15];
                    for (int i=0;i<hand.size();i++) {
                        int rank=LandlordPlay.rank(hand.get(i));
                        if (rank>=r && rank<=end && used[rank]++<width) pick.add(i);
                    }
                    ids=CardRound.array(pick);
                }
            }
        } else {
            List<Integer> reply=new ArrayList<>();
            for (int i:ids) reply.add(hand.get(i));
            LandlordPlay play=LandlordPlay.read(reply);
            boolean partner=v.flags[v.leader]==v.flags[s];
            if (tier>=2 && partner && (!block || play.bomb() || LandlordPlay.read(list(v.board)).rank>=10))
                return choose(PASS);
            if (!block && tier>0 && v.hands[v.leader].length>3 && hand.size()>6
                    && (play.bomb() || counts[play.rank]>=4 && tier>=2)) return choose(PASS);
            if (block && play.kind==LandlordPlay.Kind.SINGLE) {
                for (int i=0;i<hand.size();i++) {
                    int r=LandlordPlay.rank(hand.get(i));
                    if (r>LandlordPlay.rank(hand.get(ids[0])) && r<=12 && counts[r]<4) ids[0]=i;
                }
            }
        }
        return new Move(PLAY,0,ids);
    }

    private Move uno() {
        if (v.allows(CATCH) && catches(tier,rng)) return choose(CATCH);
        if (!v.allows(PLAY)) return choose(DRAW);
        if (v.allows(SHOUT) && rng.nextInt(100)>=Math.max(0,24-6*tier)) return choose(SHOUT);
        int[] colors=new int[4];
        for (int c:hand) if (c<52) colors[c/13]++;
        int color=0,index=-1;
        for (int i=1;i<4;i++) if (colors[i]>colors[color]) color=i;
        boolean threat=v.hands[(s+n+v.direction)%n].length<=2;
        double best=-100;
        for (int i=0;i<hand.size();i++) {
            int c=hand.get(i);
            if (!UnoRound.playable(c,v.price,rules.value(STACK)>0,v.color,v.board[0],hand)) continue;
            double score=(c>=52?-(6+2*tier):c%13+colors[c/13])+error()*50;
            if (threat && (c==53 || c<52 && (c%13>=10 && (c%13!=11 || n==2))))
                score+=tier*(c==53?18:7);
            if (score>best) { best=score; index=i; }
        }
        return new Move(PLAY,color,index);
    }

    private Move blackjack() {
        if (v.allows(DECLINE)) return choose(tier==0 && rng.nextInt(4)==0 ? INSURE : DECLINE);
        List<Integer> h=hand.subList(v.splitOffset,hand.size());
        int total=DealerRound.total(h),up=v.hands[0][0]%13+2;
        up=up==14?11:Math.min(10,up);
        if (rng.nextInt(100)<(4-tier)*(4-tier)*3) return choose(total>=14+tier?STAND:HIT);
        if (v.allows(SPLIT)) {
            int pair=h.get(0)%13+2;
            if (pair==14 || pair==8 || pair==9 && up<=9 && up!=7 || pair==7 && up<=7
                    || pair==6 && up<=6 || pair==4 && (up==5 || up==6) || pair<=3 && up<=7)
                return choose(SPLIT);
        }
        boolean soft=DealerRound.soft(h);
        boolean twice=soft ? total>=13 && total<=18 && up<=6 && up>=(total<=14?5:total<=16?4:3)
                : total==11 && up<=10 || total==10 && up<=9 || total==9 && up>=3 && up<=6;
        if (twice && v.allows(DOUBLE_DOWN)) return choose(DOUBLE_DOWN);
        boolean stand=soft ? total>=19 || total==18 && up<=8
                : total>=17 || total>=13 && up<=6 || total==12 && up>=4 && up<=6;
        return choose(stand?STAND:HIT);
    }

    private Move eleven() {
        // A closed bank cannot assume each opponent has just one unknown card.
        if (s==0) {
            double noise=tier<=1?error()*6:0;
            return choose(v.points+noise<2*rules.value(THRESHOLD)?HIT:STAND);
        }
        if (tier==4 || tier==3 && rng.nextInt(10)<9) return choose(new ElevenStrategy(rules,v).best());
        int score=v.points;
        if (v.allows(DOUBLE_DOWN) && score>=8 && score<=10+tier && rng.nextInt(5)<tier) return choose(DOUBLE_DOWN);
        return choose(score+error()*12<14+tier ? HIT : STAND);
    }

    private Move poker() {
        int a=hand.get(0),b=hand.get(1),x=a%13+2,y=b%13+2;
        double strength=(x+y)/38.0+(x==y?.26:a/13==b/13?.08:0)-Math.abs(x-y)*.018;
        boolean draw=false;
        if (v.board.length>=3) {
            List<Integer> board=list(v.board);
            int made=PokerHands.best(hand,board)>>20;
            int[] suits=new int[4];
            int ranks=0;
            board.addAll(hand);
            for (int c:board) {
                if (++suits[c/13]==4) draw=true;
                ranks|=1<<(c%13+2);
                if (c%13==12) ranks|=2;
            }
            for (int i=1;i<=10;i++) if (Integer.bitCount((ranks>>i)&31)==4) draw=true;
            draw &= v.board.length<5 && made<4;
            strength=(made==0?.06:made==1?.32:made==2?.54:made==3?.72:.86)
                    +Math.max(x,y)*.01+(draw?.16:0);
        }
        int pot=Arrays.stream(v.paid).sum();
        double odds=(double)v.toCall/(pot+v.toCall);
        boolean late=(v.button+n-s)%n<=1;
        strength+=error()+(late?.02+.012*tier:0);
        boolean bluff=tier>=2 && draw && rng.nextDouble()<(late?.10+.04*tier:.04+.02*tier);
        if (v.allows(ALL_IN) && strength>.88 && v.max<=pot && rng.nextInt(3)==0) return choose(ALL_IN);
        Action raise=v.price==0?BET:RAISE;
        if (v.allows(raise) && (bluff || strength>.72-.025*tier && rng.nextDouble()<.45+.05*tier)
                && v.price<=4*rules.value(BLIND)) {
            int target=Math.max(v.min,v.price+pot/(bluff?3:2));
            if (target<v.max) return new Move(raise,target);
        }
        if (v.allows(CHECK)) return choose(CHECK);
        return choose(strength>odds+.04+.025*tier+Math.min(.23,v.toCall*.01)?CALL:FOLD);
    }

    private Move duel() {
        if (v.allows(LOOK)) {
            if (v.paid[s]>3 || rng.nextDouble()>.25+.09*tier) return choose(LOOK);
            if (tier>=2 && v.allows(RAISE) && rng.nextInt(5)==0) return new Move(RAISE,v.min);
            return choose(CALL);
        }
        int rank=PokerHands.rank(hand),category=rank>>20;
        double power=category==0?(rank>>8)/35.0:category==1?.45+((rank>>4)&15)*.017:.68+category*.065;
        power+=error();
        int target=-1;
        for (int i=0;i<n;i++) if (i!=s && (v.flags[i]&128)==0
                && (target<0 || v.flags[i]<v.flags[target] || v.flags[i]==v.flags[target] && v.paid[i]>v.paid[target])) target=i;
        boolean chicken=tier>=2 && v.flags[target]==0 && v.price>=2;
        if (power<.16+.03*tier+.045*v.price && !chicken) return choose(FOLD);
        if (v.allows(RAISE) && power>.72-.025*tier && v.price<4 && rng.nextBoolean())
            return new Move(RAISE,Math.min(v.max,v.min+(category>=3?1:0)));
        if (chicken || v.paid[s]>5 || rng.nextInt(4)==0) return new Move(COMPARE,target);
        return choose(CALL);
    }
}
