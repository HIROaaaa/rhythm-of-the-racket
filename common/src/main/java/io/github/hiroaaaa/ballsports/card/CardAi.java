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
    static boolean jumps(int tier,Random rng) { return rng.nextInt(100)<25+15*tier; }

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
        if (v.allows(CHALLENGE)) {
            int offenderCards=(v.challengeFrom>=0 && v.challengeFrom<v.hands.length)?v.hands[v.challengeFrom].length:0;
            int chance=offenderCards>=6?65:(offenderCards>=3?40:(offenderCards>=1?20:10));
            if (tier==0) chance=50;
            else if (tier==1) chance=(chance+35)/2;
            return rng.nextInt(100)<chance?choose(CHALLENGE):choose(DRAW);
        }
        int[] colors=new int[4];
        for (int c:hand) if (c<52) colors[c/13]++;
        int color=0,index=-1;
        for (int i=1;i<4;i++) if (colors[i]>colors[color]) color=i;
        if (v.allows(PASS) && v.hint.length==1) {
            int drawnIdx=v.hint[0];
            if (drawnIdx>=0 && drawnIdx<hand.size() && (tier>=1 || rng.nextInt(100)<75)) {
                return new Move(PLAY,color,drawnIdx);
            }
            return choose(PASS);
        }
        if (!v.allows(PLAY)) return choose(DRAW);
        if (v.allows(SHOUT) && rng.nextInt(100)>=Math.max(0,24-6*tier)) return choose(SHOUT);
        boolean bluffOn=rules.value(BLUFF_FOUR)>0;
        boolean hasMatch=v.color>=0 && v.color<4 && colors[v.color]>0;
        boolean threat=v.hands[(s+n+v.direction)%n].length<=2;
        double best=-100;
        for (int i=0;i<hand.size();i++) {
            int c=hand.get(i);
            if (!UnoRound.playable(c,v.price,rules.value(STACK)>0,bluffOn,v.color,v.board[0],hand)) continue;
            double score=(c>=52?-(6+2*tier):c%13+colors[c/13])+error()*50;
            if (c==53 && v.price==0 && hasMatch && !threat) score-=12;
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
        int thresholdHalfPts = 2 * rules.value(THRESHOLD);
        if (s == 0) {
            if (!v.allows(HIT)) return choose(STAND);
            if (!v.allows(STAND)) return choose(HIT);
            // Unlock ElevenStrategy banker EV evaluation on high tiers (strictly using visible cards + unseen shoe).
            if (tier == 4 || (tier == 3 && rng.nextInt(10) < 9)) {
                return choose(new ElevenStrategy(rules, v).best());
            }
            if (tier == 2) {
                // Mid-tier banker checks visible opponents: stand early if already safe above majority visible scores.
                int visibleOpps = 0, beaten = 0;
                for (int i = 1; i < n; i++) {
                    int[] oh = v.hands[i];
                    if (oh == null || oh.length == 0) continue;
                    boolean allVisible = true;
                    int pts = 0;
                    for (int c : oh) {
                        if (c < 0) { allVisible = false; break; }
                        int r = c % 13 + 2;
                        pts += (r == 14 ? 2 : r > 10 ? 1 : 2 * r);
                    }
                    if (allVisible && pts <= 22) {
                        visibleOpps++;
                        if (v.points > pts || (v.points == pts && rules.value(DEALER_TIES) > 0)) beaten++;
                    }
                }
                if (visibleOpps > 0 && beaten * 2 >= visibleOpps && v.points >= Math.max(12, thresholdHalfPts - 2)) {
                    return choose(STAND);
                }
                return choose(v.points < thresholdHalfPts ? HIT : STAND);
            }
            double noise = error() * (tier == 0 ? 7.0 : 3.5);
            return choose(v.points + noise < thresholdHalfPts ? HIT : STAND);
        }
        if (tier == 4 || (tier == 3 && rng.nextInt(10) < 9)) return choose(new ElevenStrategy(rules, v).best());
        int score = v.points;
        int upVal = 0;
        if (v.hands.length > 0 && v.hands[0].length > 0 && v.hands[0][0] >= 0) {
            int r = v.hands[0][0] % 13 + 2;
            upVal = (r == 14 ? 2 : r > 10 ? 1 : 2 * r);
        }
        if (v.allows(DOUBLE_DOWN) && score >= 8 && score <= 10 + tier && (tier < 2 || upVal <= 8) && rng.nextInt(5) < tier + 1) {
            return choose(DOUBLE_DOWN);
        }
        int target = tier == 2 ? (upVal >= 12 ? 17 : 15) : (14 + tier);
        return choose(score + error() * (tier == 0 ? 12.0 : tier == 1 ? 7.0 : 3.0) < target ? HIT : STAND);
    }

    private Move poker() {
        int a=hand.get(0),b=hand.get(1),high=Math.max(a%13,b%13)+2,low=Math.min(a%13,b%13)+2;
        boolean pair=high==low,pre=v.board.length==0;
        boolean premium=pair && high>=11 || high==14 && low==13;
        List<Integer> board=list(v.board);
        int rankValue=pre?0:PokerHands.best(hand,board);
        int made=rankValue>>20;
        boolean draw=false;
        int top=0,matches=0;
        for (int c:board) {
            int rank=c%13+2;
            top=Math.max(top,rank);
            if (rank==high || rank==low) matches++;
        }
        if (!pre && board.size()<5 && made<4) {
            int[] suits=new int[4];
            int ranks=0;
            for (int c:board) {
                suits[c/13]++;
                ranks|=1<<(c%13+2);
            }
            draw=++suits[a/13]==4;
            draw|=++suits[b/13]==4;
            ranks|=(1<<high)|(1<<low);
            if ((ranks&(1<<14))!=0) ranks|=2;
            for (int i=1;i<=10;i++) if (Integer.bitCount((ranks>>i)&31)==4) draw=true;
        }
        int stack=v.chipsBehind>0?v.chipsBehind:Math.max(v.toCall,v.max-v.price+v.toCall);
        int pot=0,behind=0;
        for (int i=0;i<n;i++) {
            pot+=Math.min(v.paid[i],v.paid[s]+stack);
            if (i!=s && (v.flags==null || (v.flags[i]&129)==0) && v.paid[i]<v.paid[s]+v.toCall) behind++;
        }
        double odds=HoldemEquity.odds(v.toCall,pot);
        boolean late=(v.button+n-s)%n<=1;
        double adapt=v.bluffProb*(.12+.22*tier);
        boolean pressure=v.toCall>0 && (v.largeBet || v.toCall==stack || odds>.34);
        double equity;
        if (pressure || !pre) {
            int trials=pressure?48+24*tier:24+8*tier;
            equity=HoldemEquity.sample(hand,board,v.callers,pressure?adapt:.72,trials,new Random(rng.nextLong()));
        } else equity=HoldemEquity.opening(a,b);
        // A paired board alone does not turn two unrelated low cards into a strong hand.
        boolean topPair=high==top && low>=10 || low==top && high>=11;
        boolean strong=pre?premium:made>=4 && (board.size()<5 || rankValue>PokerHands.rank(board))
                || made==3 && matches>0 || made==2 && matches>=2
                || made>=1 && (pair && high>top || !pair && topPair);
        boolean committed=v.paid[s]>.4*(v.paid[s]+stack) || v.toCall*6<=stack;
        double style=((s*7+3)%11-5)*.003;
        double margin=(late?0:.012)+Math.min(3,behind)*.012+style+(4-tier)*.009;
        if (committed) margin-=.055;
        double estimate=equity+error()*.65;
        Action raise=v.price==0?BET:RAISE;
        boolean bluff=tier>=2 && !pressure && v.allows(raise) && draw && equity>.25
                && rng.nextDouble()<(late?.10+.04*tier:.04+.02*tier);
        if (v.toCall>0) {
            boolean protect=strong && (v.callers==0 || pre && pair && high>=12);
            // Against repeated open shoves, use the stable random-hand estimate on close preflop decisions.
            if (pre && pressure && v.callers==0 && adapt>.6)
                estimate=estimate*.35+HoldemEquity.opening(a,b)*.65;
            if (!protect && !bluff && estimate<odds+margin-.018*adapt) return choose(FOLD);
            if (pressure) return choose(CALL);
        }
        boolean trap=strong && tier>=3 && rng.nextDouble()<v.tablePressure*.45;
        int maxRaisePrice = (tier >= 3 && (strong || premium)) ? 12 * rules.value(BLIND) : 4 * rules.value(BLIND);
        if (!trap && v.allows(raise) && (bluff || (strong || (pre || made>0) && estimate>.66) && rng.nextDouble()<.45+.05*tier)
                && v.price<=maxRaisePrice) {
            int target=Math.max(v.min,v.price+pot/(bluff?3:2));
            if (target<v.max) return new Move(raise,target);
            if (strong && v.allows(ALL_IN)) return choose(ALL_IN);
        }
        return choose(v.allows(CHECK)?CHECK:CALL);
    }

    private Move duel() {
        if (v.allows(LOOK)) {
            if (v.paid[s]>3 || rng.nextDouble()>.25+.09*tier) return choose(LOOK);
            if (tier>=2 && v.allows(RAISE) && rng.nextInt(5)==0) return new Move(RAISE,v.min);
            return choose(CALL);
        }
        int rank=PokerHands.rank(hand),category=rank>>20;
        double power=PokerHands.threeCardPercentile(rank);
        power+=error();
        int target=-1;
        for (int i=0;i<n;i++) if (i!=s && (v.flags[i]&128)==0
                && (target<0 || v.flags[i]<v.flags[target] || v.flags[i]==v.flags[target] && v.paid[i]>v.paid[target])) target=i;
        boolean chicken=tier>=2 && v.flags[target]==0 && v.price>=2;
        int opponents=0;
        for (int i=0;i<n;i++) if (i!=s && (v.flags[i]&128)==0) opponents++;
        int cost=2*v.price;
        int pot=Arrays.stream(v.paid).sum();
        double odds=HoldemEquity.odds(cost,pot);
        double threshold=odds+(chicken?.02:.10)+Math.min(.18,(opponents-1)*.045);
        if (power<threshold) return choose(FOLD);
        if (v.allows(RAISE) && power>.83-.015*tier && v.price<4 && rng.nextBoolean())
            return new Move(RAISE,Math.min(v.max,v.min+(category>=3?1:0)));
        if ((chicken || v.paid[s]>5 || rng.nextInt(4)==0) && power>HoldemEquity.odds(cost*2,pot)+.06)
            return new Move(COMPARE,target);
        return choose(CALL);
    }
}
