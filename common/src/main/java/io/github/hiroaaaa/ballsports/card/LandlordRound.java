package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;

final class LandlordRound extends CardRound {
    boolean springWin;
    private int bids,leader,bombs=1,bid;
    private final int[] plays;
    private LandlordPlay last;

    LandlordRound(CardRules rules,Random random,int button) {
        super(rules,random,button);
        phase=Phase.AUCTION;
        plays=new int[n];
        shuffle(54,n==3?1:n==4?2:3);
        deal(n==3?17:25);
        Arrays.fill(reserve,liability(rules,0));
    }
    @Override int min() { return bid+1; }
    @Override int max() { return 3; }
    @Override void publicContext(View v,int viewer) { v.leader=leader; }
    @Override void options(int s,Set<Action> moves) {
        if (s!=turn) return;
        if (phase==Phase.AUCTION) {
            moves.add(BID);
            moves.add(PASS);
        } else {
            moves.add(PLAY);
            if (last!=null) moves.add(PASS);
            if (on(OPEN) && plays[s]==0 && !exposed[s]) moves.add(REVEAL);
        }
    }
    @Override boolean move(int s,Action a,int amount,List<Integer> cards) {
        if (phase==Phase.AUCTION) {
            if (a==BID) {
                if (amount<min() || amount>3) return false;
                price=bid=amount;
                button=s;
            }
            turn=next(s);
            if (++bids==n || bid==3) {
                phase=Phase.TRICK;
                turn=leader=button;
                int ally=n==6 && on(PARTNERS) ? (button+3)%6 : button;
                flags[button]=flags[ally]=1;
                while (!deck.isEmpty()) {
                    bottom.add(draw());
                    hands.get(bottom.size()%2==0 ? ally : button).add(bottom.get(bottom.size()-1));
                }
                price=Math.max(1,bid)*rule(BASE);
            }
            return true;
        }
        if (a==REVEAL) {
            if (!anyOpen()) price*=2;
            exposed[s]=true;
            return true;
        }
        if (a==PLAY) {
            LandlordPlay p=LandlordPlay.read(cards);
            if (p==null || !p.beats(last)) return false;
            last=p;
            leader=s;
            board.clear();
            board.addAll(cards);
            for (Integer c:cards) hands.get(s).remove(c);
            plays[s]++;
            if (p.bomb()) {
                int factor=Math.min(bombs*2,rule(BOMB_CAP));
                price=price/bombs*factor;
                bombs=factor;
            }
            if (hands.get(s).isEmpty()) {
                springWin=spring(flags,plays,flags[s]);
                if (springWin) price*=2;
                for (int i=0;i<n;i++) if (flags[i]!=flags[s])
                    for (int j=0;j<n;j++) if (flags[j]==flags[s]) transfer(i,j,price);
                finish();
                return true;
            }
        }
        turn=next(s);
        if (turn==leader) {
            last=null;
            board.clear();
        }
        return true;
    }
    private boolean anyOpen() {
        for (boolean b:exposed) if (b) return true;
        return false;
    }
    static boolean spring(int[] sides,int[] plays,int winner) {
        int count=0;
        for (int i=0;i<sides.length;i++) if (sides[i]!=winner) count+=plays[i];
        return count==(winner==1?0:1);
    }
    @Override int[] hint(int seat) {
        return phase==Phase.TRICK ? LandlordPlay.suggest(hands.get(seat),last) : new int[0];
    }
    @Override void automatic() {
        if (phase==Phase.AUCTION || last!=null) act(turn,PASS,0);
        else act(turn,PLAY,0,hint(turn));
    }
}
