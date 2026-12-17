package io.github.hiroaaaa.ballsports.card;

import java.util.*;

/** Table-local, completed hands only. Seat changes follow the occupant, never the chair. */
final class PokerReads {
    private final Map<UUID,Style> players=new HashMap<>();

    Style[] seats(UUID[] ids) {
        players.keySet().retainAll(Arrays.asList(ids));
        Style[] result=new Style[ids.length];
        for (int i=0;i<ids.length;i++)
            result[i]=ids[i]==null?new Style():players.computeIfAbsent(ids[i],id->new Style());
        return result;
    }

    static final class Style {
        double hands,shoves,largeBets,weakShows;
        int streak;

        void record(boolean shove,int[] betBoard,int[] shown) {
            hands=hands*.90+1;
            shoves=shoves*.90+(shove?1:0);
            largeBets=largeBets*.90+(betBoard!=null?1:0);
            streak=shove?streak+1:0;
            weakShows*=.90;
            if (betBoard==null || shown.length!=2 || shown[0]<0 || shown[1]<0) return;
            int a=shown[0]%13+2,b=shown[1]%13+2;
            if (betBoard.length==0) {
                if (a!=b && Math.max(a,b)<=11 && Math.min(a,b)<=7) weakShows++;
                return;
            }
            List<Integer> board=new ArrayList<>();
            int top=0;
            for (int c:betBoard) {
                board.add(c);
                top=Math.max(top,c%13+2);
            }
            int made=PokerHands.best(Arrays.asList(shown[0],shown[1]),board)>>20;
            if (made==0 || made==1 && a!=top && b!=top && (a!=b || a<top)) weakShows++;
        }

        double estimatedBluffProb() {
            double frequency=hands<1.8?0:largeBets/hands;
            return Math.min(1,Math.max(streak>=2?.85:0,Math.max(0,frequency-.25)*1.2)
                    +.55*Math.min(1,weakShows)+.05*shoves/Math.max(1,hands));
        }
    }
}
