package io.github.hiroaaaa.ballsports.card;

import java.util.*;

/** Bounded rollouts from an independent deck containing only unknown cards. */
final class HoldemEquity {
    private HoldemEquity() {}

    static double odds(int call,int pot) {
        return call==0?0:(double)call/(pot+call);
    }

    static double opening(int a,int b) {
        int high=Math.max(a%13,b%13)+2,low=Math.min(a%13,b%13)+2;
        if (high==low) return .50+.029*(high-2);
        return .30+.021*(high-2)+.011*(low-2)+(a/13==b/13?.03:0)
                + (high-low<=2 && high<12?.025:0);
    }

    private static int draw(Random random,long used) {
        int card;
        do { card=random.nextInt(52); } while ((used & (1L<<card))!=0);
        return card;
    }

    // A larger candidate pool models a tighter range. Rank candidates before dealing future streets.
    private static List<Integer> opponent(Random rng,long used,List<Integer> board,int candidates) {
        List<Integer> best=null;
        double strength=-1;
        for (int i=0;i<candidates;i++) {
            int a=draw(rng,used),b=draw(rng,used | (1L<<a));
            List<Integer> pair=Arrays.asList(a,b);
            double score=board.isEmpty()?opening(a,b):PokerHands.best(pair,board);
            if (score>strength) {
                best=pair;
                strength=score;
            }
        }
        return best;
    }

    static double sample(List<Integer> hero,List<Integer> board,int callers,double loose,int trials,Random rng) {
        long known=0;
        for (int c:hero) known|=1L<<c;
        for (int c:board) known|=1L<<c;
        double wins=0;
        List<List<Integer>> opponents=new ArrayList<>();
        for (int t=0;t<trials;t++) {
            opponents.clear();
            long used=known;
            for (int i=0;i<=callers;i++) {
                int candidates=i>0?6:rng.nextDouble()<loose?1:8;
                List<Integer> pair=opponent(rng,used,board,candidates);
                opponents.add(pair);
                for (int c:pair) used|=1L<<c;
            }
            List<Integer> river=new ArrayList<>(board);
            while (river.size()<5) {
                int c=draw(rng,used);
                used|=1L<<c;
                river.add(c);
            }
            int rank=PokerHands.best(hero,river),ties=1;
            for (List<Integer> pair:opponents) {
                int other=PokerHands.best(pair,river);
                if (other>rank) { ties=0; break; }
                if (other==rank) ties++;
            }
            if (ties>0) wins+=1.0/ties;
        }
        return wins/trials;
    }
}
