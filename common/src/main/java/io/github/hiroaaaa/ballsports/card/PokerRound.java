package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;

final class PokerRound extends CardRound {
    final int[] stacks,street,actedAt;
    private int increment,aggressor=-1,callers;
    private boolean largeBet;
    private final int[][] betBoard;
    private final boolean[] shoved;
    PokerReads.Style[] reads;
    PokerRound(CardRules rules,Random random,int button,int[] stacks) {
        super(rules,random,button);
        this.stacks=stacks.clone();
        betBoard=new int[n][];
        shoved=new boolean[n];
        street=new int[n];
        actedAt=new int[n];
        phase=Phase.PREFLOP;
        shuffle(52,1);
        deal(2);
        int small=n==2?this.button:next(this.button),big=next(small);
        increment=price=rule(BLIND)*2;
        for (int i=0;i<n;i++) {
            if (stacks[i]<rule(ANTE)+price) throw new IllegalArgumentException("Insufficient stack");
            street[i]=i==small?price/2:i==big?price:0;
            reserve[i]=paid[i]=street[i]+rule(ANTE);
        }
        Arrays.fill(actedAt,-1);
        turn=big;
        advance();
    }
    @Override int min() { return price+increment; }
    @Override int max() { return street[turn]+stacks[turn]-paid[turn]; }
    @Override void publicContext(View v,int viewer) {
        if (viewer!=turn || turn<0) return;
        v.toCall=Math.min(price,max())-street[turn];
        v.chipsBehind=stacks[turn]-paid[turn];
        v.callers=callers;
        v.largeBet=largeBet;
        if (reads==null) return;
        if (aggressor>=0) v.bluffProb=reads[aggressor].estimatedBluffProb();
        for (int i=0;i<n;i++) if (i!=turn && !out[i] && paid[i]<stacks[i])
            v.tablePressure=Math.max(v.tablePressure,reads[i].estimatedBluffProb());
    }
    @Override void options(int s,Set<Action> m) {
        if (turn!=s) return;
        m.add(FOLD);
        m.add(street[s]==price?CHECK:CALL);
        boolean reopen=actedAt[s]<0 || price-actedAt[s]>=increment;
        boolean opponent=false;
        for (int i=0;i<n;i++) if (i!=s && !out[i] && paid[i]<stacks[i]) opponent=true;
        if (reopen && opponent && max()>=min()) m.add(price==0?BET:RAISE);
        if (max()<=price || reopen && opponent) m.add(ALL_IN);
    }
    @Override boolean move(int s,Action a,int value,List<Integer> cards) {
        if (a==FOLD) out[s]=true;
        else {
            if ((a==BET || a==RAISE) && (value<min() || value>max())) return false;
            int target=a==ALL_IN?max():a==BET || a==RAISE?value:Math.min(price,max());
            int total=paid[s]+target-street[s];
            if (!funding.secure(s,total)) return false;
            if (target>price) {
                int potAfterCall=Arrays.stream(paid).sum()+price-street[s];
                boolean shove=total==stacks[s];
                largeBet=shove || target-price>potAfterCall;
                if (largeBet) betBoard[s]=array(board);
                shoved[s]|=shove;
                aggressor=s;
                callers=0;
            } else if (target>street[s] && aggressor>=0) callers++;
            street[s]=target;
            paid[s]=total;
            if (target>price) {
                increment=Math.max(increment,target-price);
                price=target;
            }
            actedAt[s]=price;
            if (paid[s]==stacks[s]) flags[s]=1;
        }
        advance();
        return true;
    }
    private void advance() {
        int alive=0,active=0;
        for (int i=0;i<n;i++) if (!out[i]) {
            alive++;
            if (paid[i]<stacks[i]) active++;
            else flags[i]=1;
        }
        while (alive>1) {
            for (int j=0;j<n;j++) {
                turn=next(turn);
                if (!out[turn] && paid[turn]<stacks[turn]
                        && (street[turn]<price || active>1 && actedAt[turn]<0)) return;
            }
            if (phase==Phase.RIVER) break;
            phase=Phase.values()[phase.ordinal()+1];
            draw();
            for (int k=phase==Phase.FLOP?3:1;k>0;k--) board.add(draw());
            turn=button;
            Arrays.fill(street,0);
            Arrays.fill(actedAt,-1);
            increment=rule(BLIND)*2;
            price=0;
            aggressor=-1;
            callers=0;
            largeBet=false;
        }
        int[] ranks=new int[n];
        for (int i=0;i<n;i++) if (!out[i] && alive>1) {
            exposed[i]=true;
            ranks[i]=PokerHands.best(hands.get(i),board);
        }
        int[] won=PokerHands.pots(paid,out,ranks,button);
        for (int i=0;i<n;i++) net[i]=won[i]-paid[i];
        finish();
        if (reads!=null) {
            View shown=view(-1);
            for (int i=0;i<n;i++) reads[i].record(shoved[i],betBoard[i],shown.hands[i]);
        }
    }
    @Override void automatic() { act(turn,street[turn]==price?CHECK:FOLD,0); }
}
