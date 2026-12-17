package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;

final class UnoRound extends CardRound {
    final List<Integer> discard=new ArrayList<>();
    int direction=1, vulnerable=-1, stalled;
    boolean announced;
    int drawSeat=-1, drawCount;

    UnoRound(CardRules rules,Random random,int button) {
        super(rules,random,button);
        phase=Phase.DISCARD;
        int copies=n>=7 || on(TWO_DECKS) ? 2 : 1;
        for (int k=0;k<copies;k++) {
            for (int i=0;i<52;i++) {
                deck.add(i);
                if (i%13!=0) deck.add(i);
            }
            for (int j=0;j<4;j++) { deck.add(52); deck.add(53); }
        }
        Arrays.fill(reserve,liability(rules,0));
        Collections.shuffle(deck,random);
        deal(7);
        while (deck.get(deck.size()-1)==53) Collections.shuffle(deck,random);
        int first=draw();
        board.add(first);
        color=first==52 ? random.nextInt(4) : first/13;
        if (first<52) {
            if (first%13==10) turn=advance(turn);
            if (first%13==11) { direction=-1; turn=advance(turn); }
            if (first%13==12) price=2;
        }
    }
    int advance(int seat) { return (seat+n+direction)%n; }
    int take(int seat,int count) {
        drawSeat=seat;
        drawCount=0;
        for (int k=0;k<count;k++) {
            if (deck.isEmpty()) {
                if (discard.isEmpty()) return k;
                deck.addAll(discard);
                discard.clear();
                Collections.shuffle(deck,random);
            }
            hands.get(seat).add(draw());
            drawCount++;
        }
        return count;
    }
    boolean playable(int card) {
        return playable(card,price,on(STACK),color,board.get(0),hands.get(turn));
    }
    static boolean playable(int card,int price,boolean stack,int color,int top,List<Integer> hand) {
        if (price>0) return stack && (card==53 || card%13==12);
        if (card==53) {
            for (int other:hand) if (other/13==color) return false;
        }
        return card>=52 || card/13==color || top<52 && top%13==card%13;
    }
    @Override void publicContext(View v,int viewer) { v.direction=direction; v.vulnerable=vulnerable; }
    @Override void options(int s,Set<Action> moves) {
        if (vulnerable>=0) moves.add(s==vulnerable ? SHOUT : CATCH);
        if (s!=turn) return;
        moves.add(DRAW);
        if (hands.get(s).size()==2 && !announced) moves.add(SHOUT);
        for (int card:hands.get(s)) if (playable(card)) { moves.add(PLAY); break; }
    }
    @Override boolean move(int s,Action a,int value,List<Integer> cards) {
        drawCount=0;
        if (a==SHOUT) {
            if (s==vulnerable) vulnerable=-1;
            else announced=true;
            return true;
        }
        if (a==CATCH) {
            take(vulnerable,2);
            vulnerable=-1;
            return true;
        }
        if (a==DRAW) {
            vulnerable=-1;
            stalled=take(s,Math.max(1,price))==0 ? stalled+1 : 0;
            price=0;
            turn=advance(s);
            if (stalled>=n) {
                int best=0;
                for (int i=1;i<n;i++) if (hands.get(i).size()<hands.get(best).size()) best=i;
                settle(best);
            }
        } else {
            if (cards.size()!=1 || value>3 || !playable(cards.get(0))) return false;
            stalled=0;
            int card=cards.get(0);
            hands.get(s).remove(cards.get(0));
            vulnerable=hands.get(s).size()==1 && !announced ? s : -1;
            discard.add(board.set(0,card));
            color=card>=52 ? value : card/13;
            if (card==53) price+=4;
            if (card%13==12) price+=2;
            if (card%13==11) direction=-direction;
            turn=advance(s);
            if (card%13==10 || card%13==11 && n==2) turn=advance(turn);
            if (hands.get(s).isEmpty()) {
                if (price>0) take(turn,price);
                settle(s);
            }
        }
        announced=false;
        return true;
    }
    private void settle(int winner) {
        for (int i=0;i<n;i++) if (i!=winner) transfer(i,winner,hands.get(i).size());
        finish();
    }
    @Override void automatic() {
        List<Integer> hand=hands.get(turn);
        for (int i=0;i<hand.size();i++) if (playable(hand.get(i))) {
            act(turn,PLAY,random.nextInt(4),i);
            return;
        }
        act(turn,DRAW,0);
    }
}
