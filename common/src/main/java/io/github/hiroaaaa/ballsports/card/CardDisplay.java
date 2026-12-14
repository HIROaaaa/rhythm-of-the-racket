package io.github.hiroaaaa.ballsports.card;

import java.util.Arrays;
import java.util.stream.Collectors;
import io.github.hiroaaaa.ballsports.card.CardRules.Game;

public final class CardDisplay {
    private CardDisplay() {}
    public static final int PREVIEW=8;
    public static final double WIDTH=.225, DEPTH=WIDTH*1.5;

    public static double boardX(Game game,int i,int count) {
        if (game==Game.TEXAS_HOLDEM) return (i-2)*.24;
        if (game==Game.UNO) return .14;
        return (i-(count-1)*.5)*Math.min(.24,.94/Math.max(1,count-1));
    }

    public static double chipX(CardLayout layout,int seat) {
        if (layout!=CardLayout.DEALER) return .305;
        return seat==0?-.62:0;
    }

    public static double chipZ(CardLayout layout,int seat,double radius) {
        if (layout!=CardLayout.DEALER) return .32-radius;
        return seat==0?-.2:-1.19;
    }

    public static double dealerX(int seat,int i,int count) {
        double span=seat==0?.66:.26;
        return (seat==0?-.12:0)+(i-(count-1)*.5)*Math.min(.24,span/Math.max(1,count-1));
    }

    public static double dealerZ(int seat) { return seat==0?-.14:-.91; }

    public static double lift(double remaining,int index,int count) {
        if (remaining<=0 || count<=0) return 0;
        double target=remaining<PREVIEW?(count-1)/2:(count-1)*(.5+.5*Math.sin((remaining-PREVIEW)*.16));
        return Math.max(0,1-Math.abs(index-target))*(remaining<PREVIEW?.085:.034+.012*Math.cos(remaining));
    }

    public static double flight(double elapsed) {
        return elapsed<0?0:1-CardLayout.smooth(elapsed/9);
    }

    public static int[] faces(Game game,CardRound.View view) {
        if (view==null || !view.publicOnly) return new int[0];
        switch (game) {
            case ELEVEN_POINTS:
            case BLACKJACK: return Arrays.stream(view.hands[0]).filter(id->id>=0).toArray();
            case ZHA_JIN_HUA:
                if (view.phase!=CardRound.Phase.RESULT) return new int[0];
                return Arrays.stream(view.hands).flatMapToInt(Arrays::stream).filter(id->id>=0).toArray();
            default: return view.board.clone();
        }
    }

    public static String pattern(int[] cards) {
        LandlordPlay play=LandlordPlay.read(Arrays.stream(cards).boxed().collect(Collectors.toList()));
        return play==null?"play":"pattern_"+play.kind;
    }
}
