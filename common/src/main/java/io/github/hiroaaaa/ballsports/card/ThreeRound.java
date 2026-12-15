package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;

final class ThreeRound extends CardRound {
    int laps;
    ThreeRound(CardRules rules,Random random,int button) {
        super(rules,random,button);
        phase=Phase.DUEL;
        shuffle(52,1);
        deal(3);
        price=1;
        Arrays.fill(paid,1);
        if (!on(DARK)) Arrays.fill(flags,1);
        turn=next(this.button);
    }
    @Override void publicContext(View v,int viewer) { v.lap=Math.min(laps+1,rule(ROUNDS)); }
    @Override boolean own(int s) { return flags[s]!=0; }
    int cost(int s,int base) { return base*(own(s)?2:1); }
    @Override int min() { return price+1; }
    @Override int max() { return rule(LIMIT); }
    @Override void options(int s,Set<Action> moves) {
        if (s!=turn) return;
        if (!own(s)) moves.add(LOOK);
        moves.add(CALL);
        moves.add(FOLD);
        moves.add(COMPARE);
        if (price<max()) moves.add(RAISE);
    }
    int compare(int a,int b) {
        return PokerHands.compare(PokerHands.rank(hands.get(a)),PokerHands.rank(hands.get(b)),on(BEAT_TRIPS));
    }
    @Override boolean move(int s,Action a,int value,List<Integer> cards) {
        if (a==LOOK) { flags[s]=1; return true; }
        if (a==FOLD) out[s]=true;
        else {
            if (a==COMPARE && (value==s || value>=n || out[value])) return false;
            if (a==RAISE && (value<min() || value>max())) return false;
            int pay=cost(s,a==RAISE?value:price)*(a==COMPARE?2:1);
            if (!funding.secure(s,paid[s]+pay)) return false;
            paid[s]+=pay;
            if (a==RAISE) price=value;
            if (a==COMPARE) out[compare(s,value)>0?value:s]=true;
        }
        do {
            if (turn==button) laps++;
            turn=next(turn);
        } while (out[turn]);
        int alive=0;
        for (boolean folded:out) if (!folded) alive++;
        if (alive==1 || laps>=rule(ROUNDS)) {
            int best=0;
            int[] ranks=new int[n];
            for (int i=0;i<n;i++) if (!out[i]) {
                exposed[i]=alive>1 || a==COMPARE;
                ranks[i]=PokerHands.rank(hands.get(i));
                best=Math.max(best,ranks[i]);
            }
            if (a==COMPARE) exposed[s]=exposed[value]=true;
            // Resolve the non-transitive 235 exception against the strongest normal hand.
            if (on(BEAT_TRIPS) && best>>20==5)
                for (int rank:ranks) if (rank==0x532) best=rank;
            List<Integer> winners=new ArrayList<>();
            for (int i=0;i<n;i++) {
                int seat=(button+1+i)%n;
                if (!out[seat] && ranks[seat]==best) winners.add(seat);
                net[i]=-paid[i];
            }
            int pot=Arrays.stream(paid).sum();
            for (int i=0;i<winners.size();i++)
                net[winners.get(i)]+=pot/winners.size()+(i<pot%winners.size()?1:0);
            finish();
        }
        return true;
    }
    @Override void automatic() { act(turn,FOLD,0); }
}
