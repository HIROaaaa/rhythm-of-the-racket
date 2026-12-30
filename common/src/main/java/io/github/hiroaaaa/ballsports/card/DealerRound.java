package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;

final class DealerRound extends CardRound {
    final boolean blackjack;
    final int[] bets, insurance, firstBet;
    final List<List<Integer>> first=new ArrayList<>();

    DealerRound(CardRules rules,Random random) {
        this(rules,random,-1);
    }

    DealerRound(CardRules rules,Random random,int activeMask) {
        super(rules,random,0);
        blackjack=rules.game()==CardRules.Game.BLACKJACK;
        bets=new int[n];
        insurance=new int[n];
        firstBet=new int[n];
        for (int i=0;i<n;i++) first.add(new ArrayList<>());
        if (blackjack && activeMask != -1) {
            for (int i=1;i<n;i++) {
                if ((activeMask & (1<<i)) == 0) out[i]=true;
            }
        }
        phase=Phase.WAGER;
        turn=nextActivePlayer(1);
        shuffle(52,blackjack?6:1);
        reserve[0]=liability(rules,0);
        for (int i=1;i<n;i++) reserve[i]=out[i]?0:(blackjack?2:1);
    }

    private int nextActivePlayer(int from) {
        int i=from;
        while (i<n && out[i]) i++;
        return i;
    }

    @Override void deal(int count) {
        for (int j=0;j<count;j++) {
            for (int i=0;i<n;i++) {
                if (!out[i]) hands.get(i).add(draw());
            }
        }
    }

    // Half points keep the face cards exact. Blackjack wagers are even for 3:2.
    static int eleven(List<Integer> h) {
        int total=0;
        for (int c:h) {
            int r=c%13+2;
            total+=r==14?2:r>10?1:r*2;
        }
        return total;
    }
    static int hard(List<Integer> h) {
        int total=0;
        for (int c:h) total+=c%13==12?1:Math.min(10,c%13+2);
        return total;
    }
    static boolean soft(List<Integer> h) {
        if (hard(h)>11) return false;
        for (int c:h) if (c%13==12) return true;
        return false;
    }
    static int total(List<Integer> h) { return hard(h)+(soft(h)?10:0); }
    static boolean natural(List<Integer> h) { return h.size()==2 && total(h)==21; }
    int score(List<Integer> h,boolean split) {
        if (blackjack) return total(h)>21 ? -1 : !split && natural(h) ? 22 : total(h);
        int value=eleven(h);
        if (value>22) return -1;
        return on(FIVE) && h.size()==5 ? 23 : value;
    }
    @Override int points(int seat) {
        List<Integer> h=hands.get(seat);
        if (blackjack && seat==0 && !exposed[0]) return -1;
        return blackjack?2*total(h):eleven(h);
    }
    @Override List<Integer> visible(int seat,boolean self) {
        List<Integer> h=hands.get(seat);
        if (blackjack && seat==0 && !exposed[0] && !h.isEmpty()) {
            List<Integer> up=new ArrayList<>(Collections.nCopies(h.size(),BACK));
            up.set(0,h.get(0));
            return up;
        }
        List<Integer> result=fullHand(seat);
        if (!self && !exposed[seat] && !result.isEmpty()) {
            if (seat!=0) return Collections.nCopies(result.size(),BACK);
            result.set(0,BACK);
        }
        return result;
    }
    @Override List<Integer> fullHand(int seat) {
        List<Integer> result=new ArrayList<>(first.get(seat));
        result.addAll(hands.get(seat));
        return result;
    }
    @Override int min() { return blackjack?2:1; }
    @Override int max() { return 8; }
    @Override void publicContext(View v,int viewer) {
        if (viewer>=0 && viewer<n) v.splitOffset=first.get(viewer).size();
        for (int i=1;i<n;i++) if (!out[i] && (phase==Phase.BANK || done() || phase==Phase.PLAYER && i<turn))
            v.flags[i]|=score(hands.get(i),flags[i]!=0)<0?BUST:STOOD;
    }
    @Override void options(int s,Set<Action> m) {
        if (s!=turn) return;
        if (phase==Phase.WAGER) { m.add(BET); return; }
        if (phase==Phase.COVER) { m.add(INSURE); m.add(DECLINE); return; }
        m.add(STAND);
        m.add(HIT);
        List<Integer> h=hands.get(s);
        if (s==0 || h.size()!=(blackjack?2:1)) return;
        if (on(DOUBLE)) m.add(DOUBLE_DOWN);
        if (blackjack && flags[s]==0 && h.get(0)%13==h.get(1)%13) m.add(SPLIT);
    }
    @Override boolean move(int s,Action a,int amount,List<Integer> cards) {
        List<Integer> h=hands.get(s);
        if (a==BET) {
            if (amount<min() || amount>max() || amount%min()!=0 || !funding.secure(s,amount)) return false;
            paid[s]=bets[s]=amount;
            if ((turn=nextActivePlayer(turn+1))==n) {
                deal(blackjack?2:1);
                turn=nextActivePlayer(1);
                if (blackjack && on(INSURANCE) && hands.get(0).get(0)%13==12) phase=Phase.COVER;
                else beginHands();
            }
        } else if (phase==Phase.COVER) {
            if (a==INSURE) {
                int cost=bets[s]/2;
                if (!funding.secure(s,paid[s]+cost)) return false;
                paid[s]+=cost;
                insurance[s]=cost;
            }
            if ((turn=nextActivePlayer(turn+1))==n) beginHands();
        } else if (a==SPLIT) {
            if (!funding.secure(s,paid[s]+bets[s])) return false;
            paid[s]+=bets[s];
            flags[s]=1;
            first.get(s).add(h.remove(1));
            h.add(draw());
            advance(false);
        } else {
            if (a==DOUBLE_DOWN) {
                if (!funding.secure(s,paid[s]+bets[s])) return false;
                paid[s]+=bets[s];
                bets[s]*=2;
            }
            if (a!=STAND) h.add(draw());
            advance(a!=HIT);
        }
        return true;
    }
    private void beginHands() {
        turn=nextActivePlayer(1);
        phase=Phase.PLAYER;
        if (turn>=n || blackjack && natural(hands.get(0))) settle();
        else advance(false);
    }
    private boolean complete(List<Integer> h) {
        return blackjack ? total(h)>=21 : eleven(h)>=22 || h.size()>=5;
    }
    private void advance(boolean stop) {
        if (turn==0) {
            if (stop || complete(hands.get(0))) settle();
            return;
        }
        while (turn<n && (out[turn] || stop || complete(hands.get(turn)))) {
            if (out[turn]) { turn++; continue; }
            stop=false;
            if (flags[turn]==1) {
                List<Integer> saved=first.set(turn,hands.get(turn));
                firstBet[turn]=bets[turn];
                bets[turn]=paid[turn]-insurance[turn]-bets[turn];
                hands.set(turn,saved);
                saved.add(draw());
                flags[turn]=2;
            } else turn=nextActivePlayer(turn+1);
        }
        if (turn<n) return;
        phase=Phase.BANK;
        turn=0;
        exposed[0]=true;
        List<Integer> dealer=hands.get(0);
        if (!blackjack && on(MANUAL) && !complete(dealer)) return;
        while (dealerHits(dealer)) dealer.add(draw());
        settle();
    }
    boolean dealerHits(List<Integer> h) {
        return blackjack ? total(h)<17 || total(h)==17 && soft(h) && on(SOFT_17)
                : h.size()<5 && eleven(h)<2*rule(THRESHOLD);
    }
    private void settle() {
        Arrays.fill(exposed,true);
        int bank=score(hands.get(0),false);
        for (int i=1;i<n;i++) {
            if (out[i]) continue;
            if (insurance[i]>0) transfer(0,i,bank==22?2*insurance[i]:-insurance[i]);
            pay(i,bank,hands.get(i),bets[i]);
            if (firstBet[i]>0) pay(i,bank,first.get(i),firstBet[i]);
        }
        finish();
    }
    private void pay(int seat,int bank,List<Integer> h,int bet) {
        int value=score(h,flags[seat]!=0);
        if (value<0 || value<bank || value==bank && !blackjack && on(DEALER_TIES)) transfer(seat,0,bet);
        else if (value>bank) transfer(0,seat,blackjack && value==22 ? bet*3/2 : bet);
    }
    @Override void automatic() {
        if (phase==Phase.WAGER) act(turn,BET,min());
        else if (phase==Phase.COVER) act(turn,DECLINE,0);
        else act(turn,turn==0 && dealerHits(hands.get(0)) ? HIT : STAND,0);
    }
}
