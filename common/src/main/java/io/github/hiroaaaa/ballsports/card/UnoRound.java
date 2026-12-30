package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;

final class UnoRound extends CardRound {
    final List<Integer> discard=new ArrayList<>();
    int direction=1, vulnerable=-1, stalled;
    int announcedSeat=-1;
    int drawSeat=-1, drawCount;
    int drawnIndex=-1, drawnCard=-1;
    int challengeFrom=-1, challengeTarget=-1, challengeColor=-1;
    boolean challengeBluffed;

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
        if (drawnIndex>=0) {
            return card==drawnCard && playable(card,0,on(STACK),on(BLUFF_FOUR),color,board.get(0),hands.get(turn));
        }
        return playable(card,price,on(STACK),on(BLUFF_FOUR),color,board.get(0),hands.get(turn));
    }
    static boolean playable(int card,int price,boolean stack,int color,int top,List<Integer> hand) {
        return playable(card,price,stack,false,color,top,hand);
    }
    static boolean playable(int card,int price,boolean stack,boolean bluffFour,int color,int top,List<Integer> hand) {
        if (price>0) return stack && (card==53 || card%13==12);
        if (card==53 && !bluffFour) {
            for (int other:hand) if (other<52 && other/13==color) return false;
        }
        return card>=52 || card/13==color || top<52 && top%13==card%13;
    }
    boolean canJumpIn(int s) {
        if (!on(JUMP_IN) || done() || s<0 || s>=n || s==turn || price>0 || challengeTarget>=0 || drawnIndex>=0) return false;
        if (board.isEmpty()) return false;
        int top=board.get(0);
        return top>=0 && top<52 && hands.get(s).contains(top);
    }
    @Override int[] hint(int seat) {
        return seat==turn && drawnIndex>=0 ? new int[]{drawnIndex} : new int[0];
    }
    @Override void publicContext(View v,int viewer) {
        v.direction=direction;
        v.vulnerable=vulnerable;
        v.challengeFrom=challengeFrom;
        v.challengeTarget=challengeTarget;
        v.challengeColor=challengeColor;
    }
    @Override void options(int s,Set<Action> moves) {
        if (vulnerable>=0) moves.add(s==vulnerable ? SHOUT : CATCH);
        if (challengeTarget>=0) {
            if (s==challengeTarget) {
                moves.add(CHALLENGE);
                moves.add(DRAW);
            }
            return;
        }
        if (drawnIndex>=0) {
            if (s==turn) {
                moves.add(PLAY);
                moves.add(PASS);
                if (hands.get(s).size()==2 && announcedSeat!=s) moves.add(SHOUT);
            }
            return;
        }
        if (s!=turn) {
            if (canJumpIn(s)) moves.add(JUMP);
            return;
        }
        moves.add(DRAW);
        if (hands.get(s).size()==2 && announcedSeat!=s) moves.add(SHOUT);
        for (int card:hands.get(s)) if (playable(card)) { moves.add(PLAY); break; }
    }
    @Override boolean move(int s,Action a,int value,List<Integer> cards) {
        drawCount=0;
        if (a==SHOUT) {
            if (s==vulnerable) vulnerable=-1;
            else announcedSeat=s;
            return true;
        }
        if (a==CATCH) {
            take(vulnerable,2);
            vulnerable=-1;
            return true;
        }
        if (a==PASS) {
            if (drawnIndex<0 || s!=turn) return false;
            drawnIndex=-1;
            drawnCard=-1;
            announcedSeat=-1;
            turn=advance(s);
            return true;
        }
        if (a==CHALLENGE) {
            if (challengeTarget<0 || s!=challengeTarget) return false;
            int offender=challengeFrom;
            boolean bluffed=challengeBluffed;
            challengeFrom=-1;
            challengeTarget=-1;
            challengeColor=-1;
            challengeBluffed=false;
            price=0;
            if (bluffed) {
                take(offender,4);
                if (vulnerable==offender) vulnerable=-1;
                turn=s;
            } else {
                take(s,6);
                if (hands.get(offender).isEmpty()) settle(offender);
                else turn=advance(s);
            }
            announcedSeat=-1;
            return true;
        }
        if (a==JUMP) {
            if (!canJumpIn(s)) return false;
            int card=board.get(0);
            hands.get(s).remove(Integer.valueOf(card));
            stalled=0;
            vulnerable=hands.get(s).size()==1 && announcedSeat!=s ? s : -1;
            discard.add(board.set(0,card));
            color=card/13;
            if (card%13==12) price+=2;
            if (card%13==11) direction=-direction;
            turn=advance(s);
            if (card%13==10 || card%13==11 && n==2) turn=advance(turn);
            if (hands.get(s).isEmpty()) {
                if (price>0) take(turn,price);
                settle(s);
            }
            announcedSeat=-1;
            return true;
        }
        if (a==DRAW) {
            if (challengeTarget>=0 && s==challengeTarget) {
                int offender=challengeFrom;
                challengeFrom=-1;
                challengeTarget=-1;
                challengeColor=-1;
                challengeBluffed=false;
                take(s,4);
                price=0;
                if (hands.get(offender).isEmpty()) settle(offender);
                else turn=advance(s);
                announcedSeat=-1;
                return true;
            }
            vulnerable=-1;
            int prevPrice=price;
            int drew=take(s,Math.max(1,prevPrice));
            stalled=drew==0 ? stalled+1 : 0;
            price=0;
            if (on(DRAW_PLAY) && prevPrice==0 && drew==1 && !hands.get(s).isEmpty()) {
                int idx=hands.get(s).size()-1;
                int c=hands.get(s).get(idx);
                if (playable(c,0,on(STACK),on(BLUFF_FOUR),color,board.get(0),hands.get(s))) {
                    drawnIndex=idx;
                    drawnCard=c;
                    announcedSeat=-1;
                    return true;
                }
            }
            turn=advance(s);
            if (stalled>=n) {
                int best=0;
                for (int i=1;i<n;i++) if (hands.get(i).size()<hands.get(best).size()) best=i;
                settle(best);
            }
        } else {
            if (cards.size()!=1 || value>3 || !playable(cards.get(0))) return false;
            if (drawnIndex>=0) {
                if (cards.get(0)!=drawnCard) return false;
                drawnIndex=-1;
                drawnCard=-1;
            }
            stalled=0;
            int card=cards.get(0);
            int prevColor=color;
            int prevPrice=price;
            hands.get(s).remove(cards.get(0));
            vulnerable=hands.get(s).size()==1 && announcedSeat!=s ? s : -1;
            discard.add(board.set(0,card));
            color=card>=52 ? value : card/13;
            if (card==53 && prevPrice==0 && on(BLUFF_FOUR)) {
                boolean hasMatch=false;
                for (int other:hands.get(s)) if (other<52 && other/13==prevColor) { hasMatch=true; break; }
                challengeFrom=s;
                challengeTarget=advance(s);
                challengeColor=prevColor;
                challengeBluffed=hasMatch;
                price=4;
                turn=challengeTarget;
                announcedSeat=-1;
                return true;
            }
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
        announcedSeat=-1;
        return true;
    }
    private void settle(int winner) {
        for (int i=0;i<n;i++) if (i!=winner) transfer(i,winner,hands.get(i).size());
        finish();
    }
    @Override void automatic() {
        if (challengeTarget>=0) {
            act(turn,DRAW,0);
            return;
        }
        if (drawnIndex>=0) {
            act(turn,PASS,0);
            return;
        }
        List<Integer> hand=hands.get(turn);
        for (int i=0;i<hand.size();i++) if (playable(hand.get(i))) {
            act(turn,PLAY,random.nextInt(4),i);
            return;
        }
        act(turn,DRAW,0);
    }
}
