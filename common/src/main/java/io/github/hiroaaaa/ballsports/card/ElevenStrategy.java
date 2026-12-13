package io.github.hiroaaaa.ballsports.card;

import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;

/** Enumerate draws without replacement in half-points. Unknown holes are exchangeable
 * with the unseen shoe. A manual opposing bank is modeled by the table threshold. */
final class ElevenStrategy {
    private final int[] unseen=new int[21];
    private final CardRules rules;
    private final CardRound.View view;
    private final boolean bank;
    private int remaining=52;

    ElevenStrategy(CardRules rules,CardRound.View v) {
        this.rules=rules;
        view=v;
        bank=v.turn==0;
        for (int c=0;c<52;c++) unseen[value(c)]++;
        for (int[] h:v.hands) for (int c:h) if (c>=0) {
            unseen[value(c)]--;
            remaining--;
        }
    }

    private static int value(int c) {
        int r=c%13+2;
        return r==14?2:r>10?1:2*r;
    }

    private int score(int points,int count) {
        return points>22?0:count==5 && rules.value(FIVE)>0?23:points;
    }

    private double opponent(int own,int points,int count) {
        if (!bank && own>0 && count<5 && points<2*rules.value(THRESHOLD)) {
            double ev=0;
            for (int p=1;p<=20;p++) if (unseen[p]>0) {
                double chance=(double)unseen[p]--/remaining--;
                ev+=chance*opponent(own,points+p,count+1);
                remaining++;
                unseen[p]++;
            }
            return ev;
        }
        int other=score(points,count);
        if (bank && other==0) return 1;
        if (own==0) return -1;
        if (own!=other) return Integer.compare(own,other);
        return rules.value(DEALER_TIES)==0?0:bank?1:-1;
    }

    private double stand(int points,int count) {
        int own=score(points,count);
        if (!bank && own==0) return -1;
        double result=0;
        for (int i=0;i<view.hands.length;i++) if (bank!=(i==0)) {
            int[] hand=view.hands[i];
            int visible=0;
            for (int c:hand) if (c>=0) visible+=value(c);
            int units=bank?view.paid[i]:1;
            if (hand[0]>=0) result+=units*opponent(own,visible,hand.length);
            else for (int p=1;p<=20;p++) if (unseen[p]>0) {
                double chance=(double)unseen[p]--/remaining--;
                result+=units*chance*opponent(own,visible+p,hand.length);
                remaining++;
                unseen[p]++;
            }
        }
        return result;
    }

    private double draw(int points,int count,boolean stop) {
        double ev=0;
        for (int p=1;p<=20;p++) if (unseen[p]>0) {
            double chance=(double)unseen[p]--/remaining--;
            int next=points+p;
            double value=stand(next,count+1);
            if (!stop && next<22 && count<4) value=Math.max(value,draw(next,count+1,false));
            ev+=chance*value;
            remaining++;
            unseen[p]++;
        }
        return ev;
    }

    CardRound.Action best() {
        int count=view.hands[view.turn].length;
        double stand=stand(view.points,count),hit=draw(view.points,count,false);
        if (view.allows(DOUBLE_DOWN) && 2*draw(view.points,count,true)>Math.max(stand,hit)) return DOUBLE_DOWN;
        return hit>stand?HIT:STAND;
    }
}
