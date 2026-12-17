package io.github.hiroaaaa.ballsports.card;

import java.util.Arrays;
import java.util.stream.Collectors;
import io.github.hiroaaaa.ballsports.card.CardRules.Game;

public final class CardDisplay {
    private CardDisplay() {}
    public static final int PREVIEW=8;
    /** World cards and the bottom HUD fan have independent clearance constraints. */
    public static final float CARD_SCALE=1.50F, HUD_SCALE=1.25F;
    public static final double TEXAS_SCALE=1.60D;

    public static final class ResultLayout {
        public final boolean compact;
        public final int cardWidth, cardHeight, rowHeight, columnWidth, tipY, balanceY, recentY;

        public ResultLayout(int width, int height, int seats) {
            int rows=(seats+1)/2;
            columnWidth=width/2-10;
            compact=height<300 && rows>=3 || height<340 && rows==4;
            cardWidth=compact?18:22;
            cardHeight=cardWidth*3/2;
            rowHeight=cardHeight+6;
            tipY=22+rows*rowHeight;
            balanceY=tipY+12;
            recentY=compact?tipY:balanceY+20;
        }

        public int cardY(int seat) { return 22+seat/2*rowHeight; }
        public int scoreX(int scoreWidth) { return columnWidth-Math.min(56,Math.max(26,scoreWidth)); }
        public int step(int count,int scoreWidth) {
            return Math.min(cardWidth+2,(scoreX(scoreWidth)-36-cardWidth)/Math.max(1,count-1));
        }
        public int cardsX(int count,int scoreWidth) {
            return scoreX(scoreWidth)-4-(count==0?0:cardWidth+(count-1)*step(count,scoreWidth));
        }
    }

    private static final double BASE_WIDTH=.225;
    public static final double WIDTH=BASE_WIDTH*CARD_SCALE, DEPTH=WIDTH*1.5;
    /** Neighbouring table-card pitch, proportional to the enlarged face. */
    public static final double PITCH=.24*CARD_SCALE;
    /** Seat-side fan face and its pitch/row offsets. */
    public static final double HAND_W=.145*CARD_SCALE, HAND_H=.2175*CARD_SCALE;
    public static final double HAND_PITCH=.156*CARD_SCALE, HAND_ROW=.225*CARD_SCALE;
    /** Deck stack and landlord bottom row, both stacked smaller than a face. */
    public static final double STACK_W=.16*CARD_SCALE, STACK_D=.24*CARD_SCALE;
    public static final double BOTTOM_PITCH=.17*CARD_SCALE;

    public static final class Fan {
        public final java.util.BitSet picked=new java.util.BitSet();
        private int[] cards;
        private int seat=-1;
        public int offset;

        public boolean update(int nextSeat,CardRound.View view) {
            int[] incoming=view==null || nextSeat<0 || nextSeat>=view.hands.length?null:view.hands[nextSeat];
            if (nextSeat==seat && Arrays.equals(cards,incoming)) return false;
            seat=nextSeat;
            cards=incoming;
            picked.clear();
            offset=0;
            return true;
        }
    }

    public static int count(CardRound.View view,int seat) { return view.hands[seat].length; }
    public static int pot(CardRound.View view) { return Arrays.stream(view.paid).sum(); }

    public static int[] core(Game game,CardRound.View pub) {
        if (pub==null || !pub.publicOnly) return new int[0];
        if (game==Game.BLACKJACK || game==Game.ELEVEN_POINTS) return pub.hands[0].clone();
        if (game==Game.TEXAS_HOLDEM) {
            int[] slots=Arrays.copyOf(pub.board,5);
            Arrays.fill(slots,pub.board.length,5,CardRound.BACK);
            return slots;
        }
        return faces(game,pub);
    }

    public static final class Score {
        public final int halfPoints;
        public final String status;
        public Score(CardRules rules,int[] cards,boolean split) {
            java.util.List<Integer> h=Arrays.stream(cards).filter(id->id>=0).boxed().collect(Collectors.toList());
            boolean bj=rules.game()==Game.BLACKJACK;
            halfPoints=bj?2*DealerRound.total(h):DealerRound.eleven(h);
            if (h.isEmpty()) status="";
            else if (halfPoints>(bj?42:22)) status="bust";
            else if (bj) status=!split && DealerRound.natural(h)?"natural":DealerRound.soft(h)?"soft":"hard";
            else status=rules.value(CardRules.Rule.FIVE)>0 && h.size()==5?"dragon":"";
        }
    }

    // Seat space points towards the table along +Z. Local +Y is the printed side.
    public static final float FAN_PITCH=1.39f;
    public static final float SEAT_YAW=(float)Math.PI;
    public static int fanSide(int published,int own,boolean inward) {
        return inward?published:published<0?own:CardRound.BACK;
    }

    public static double boardX(Game game,int i,int count) {
        if (game==Game.TEXAS_HOLDEM) return (i-2)*(BASE_WIDTH*TEXAS_SCALE*.64*1.04+.008);
        if (game==Game.UNO) return .14;
        return (i-(count-1)*.5)*Math.min(PITCH,(1.04-WIDTH)/Math.max(1,count-1));
    }

    public static double chipX(CardLayout layout,int seat) {
        if (layout!=CardLayout.DEALER) return .305;
        return seat==0?-.62:0;
    }

    public static double chipZ(CardLayout layout,int seat,double radius) {
        if (layout!=CardLayout.DEALER) return .16-radius;
        return seat==0?-.2:-1.27;
    }

    public static double dealerX(int seat,int i,int count) {
        // The dealer hand keeps its outer edge on the felt; only the pitch absorbs the larger face.
        double span=(seat==0?.66:.32)-(WIDTH-BASE_WIDTH);
        return (seat==0?-.12:0)+(i-(count-1)*.5)*Math.min(PITCH,span/Math.max(1,count-1));
    }

    public static double dealerZ(int seat) { return seat==0?-.14:-.96; }

    public static double lift(double remaining,int index,int count) {
        if (remaining<=0 || count<=0) return 0;
        double target=remaining<PREVIEW?(count-1)/2:(count-1)*(.5+.5*Math.sin((remaining-PREVIEW)*.16));
        return Math.max(0,1-Math.abs(index-target))*(remaining<PREVIEW?.085:.034+.012*Math.cos(remaining));
    }

    public static double handWeight(boolean pickup,double elapsed) {
        return pickup ? 1-flight(elapsed) : flight(elapsed);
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
