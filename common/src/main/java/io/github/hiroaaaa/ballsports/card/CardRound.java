package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;

/** A round owns all secret state. Moves use hand indices, never client-supplied faces. */
public abstract class CardRound {
    public enum Action {
        BID, PASS, PLAY, REVEAL, DRAW, SHOUT, CATCH, BET, HIT, STAND, DOUBLE_DOWN, SPLIT,
        INSURE, DECLINE, CHECK, CALL, RAISE, FOLD, ALL_IN, LOOK, COMPARE, CHALLENGE, JUMP
    }
    public enum Phase { AUCTION, TRICK, DISCARD, WAGER, COVER, PLAYER, BANK, PREFLOP, FLOP, TURN, RIVER, DUEL, RESULT }
    public interface Funding {
        boolean secure(int seat, int total);
    }
    public static final int BACK = -1;
    public static final int STOOD=4, BUST=8;
    final CardRules rules;
    final Random random;
    final int n;
    final List<List<Integer>> hands = new ArrayList<>();
    final List<Integer> deck = new ArrayList<>(), board = new ArrayList<>(), bottom = new ArrayList<>();
    final int[] paid, net, flags, reserve;
    final boolean[] exposed, out;
    private int lastSeat=-1;
    private Action lastAction;
    int turn, button, price, color = -1, steps;
    Phase phase;
    Funding funding = (seat, total) -> true;

    CardRound(CardRules rules, Random random, int button) {
        this.rules = rules;
        this.random = random;
        n = rules.seats();
        turn = this.button = Math.floorMod(button,n);
        paid = new int[n];
        net = new int[n];
        flags = new int[n];
        reserve = new int[n];
        Arrays.fill(reserve,1);
        exposed = new boolean[n];
        out = new boolean[n];
        for (int i=0;i<n;i++) hands.add(new ArrayList<>());
    }

    public static int liability(CardRules r,int seat) {
        int n=r.seats();
        switch (r.game()) {
            case DOU_DIZHU: return r.value(BASE)*3*(n-1)*r.value(BOMB_CAP)*2*(r.value(OPEN)>0?2:1);
            case UNO: return n>=7 || r.value(TWO_DECKS)>0 ? 215 : 107;
            case BLACKJACK: return seat==0 ? (n-1)*(r.value(DOUBLE)>0?32:16) : 2;
            case ELEVEN_POINTS: return seat==0 ? (n-1)*(r.value(DOUBLE)>0?16:8) : 1;
            case TEXAS_HOLDEM: return 2*r.value(BLIND)+r.value(ANTE);
            default: return 1;
        }
    }

    public static CardRound create(CardRules rules, Random random, int button, int[] stacks) {
        return create(rules, random, button, stacks, -1);
    }

    public static CardRound create(CardRules rules, Random random, int button, int[] stacks, int activeMask) {
        switch (rules.game()) {
            case DOU_DIZHU: return new LandlordRound(rules,random,button);
            case UNO: return new UnoRound(rules,random,button);
            case TEXAS_HOLDEM: return new PokerRound(rules,random,button,stacks);
            case ZHA_JIN_HUA: return new ThreeRound(rules,random,button);
            default: return new DealerRound(rules,random,activeMask);
        }
    }

    int rule(CardRules.Rule option) { return rules.value(option); }
    boolean on(CardRules.Rule option) { return rule(option)>0; }
    int next(int seat) { return (seat+1)%n; }
    void shuffle(int size, int copies) {
        for (int i=0;i<size*copies;i++) deck.add(i%size);
        Collections.shuffle(deck,random);
    }
    int draw() { return deck.remove(deck.size()-1); }
    void deal(int count) {
        for (int j=0;j<count;j++) for (List<Integer> h:hands) h.add(draw());
    }
    void transfer(int from,int to,int amount) {
        net[from]-=amount;
        net[to]+=amount;
    }
    void finish() {
        if (Arrays.stream(net).sum()!=0) throw new IllegalStateException("Unbalanced round");
        phase=Phase.RESULT;
        turn=-1;
    }
    public final boolean done() { return phase==Phase.RESULT; }
    public final int actor() { return turn; }
    public final Set<Action> legal(int seat) {
        Set<Action> moves=EnumSet.noneOf(Action.class);
        if (!done() && seat>=0 && seat<n && !out[seat]) options(seat,moves);
        return moves;
    }
    abstract void options(int seat,Set<Action> moves);
    abstract boolean move(int seat,Action action,int amount,List<Integer> cards);
    abstract void automatic();
    public final void timeout() { if (!done()) automatic(); }

    public final boolean act(int seat,Action action,int amount,int... indices) {
        if (!legal(seat).contains(action) || amount<0 || amount>1024 || indices.length>40
                || (action!=PLAY && indices.length!=0)) return false;
        List<Integer> hand=hands.get(seat), cards=new ArrayList<>();
        BitSet seen=new BitSet();
        for (int index:indices) {
            if (index<0 || index>=hand.size() || seen.get(index)) return false;
            seen.set(index);
            cards.add(hand.get(index));
        }
        if (!move(seat,action,amount,cards)) return false;
        lastSeat=seat;
        lastAction=action;
        steps++;
        return true;
    }
    void publicContext(View view,int viewer) {}
    int[] hint(int seat) { return new int[0]; }
    int min() { return 0; }
    int max() { return 0; }
    int points(int seat) { return -1; }
    boolean own(int seat) { return true; }
    List<Integer> visible(int seat,boolean self) {
        List<Integer> hand=hands.get(seat);
        return exposed[seat] || (self && own(seat)) ? hand : Collections.nCopies(hand.size(),BACK);
    }
    static int[] array(List<Integer> cards) { return cards.stream().mapToInt(Integer::intValue).toArray(); }

    /** Only the server resolves the seat. Never use this projection for chunk data or AI. */
    final View recipient(int seat) {
        View v=view(seat);
        if (seat<0 && rules.spectators()) {
            v.publicOnly=false;
            v.spectator=true;
            for (int i=0;i<n;i++) v.hands[i]=array(fullHand(i));
        }
        return v;
    }

    List<Integer> fullHand(int seat) { return hands.get(seat); }

    /** Negative viewer is the public (chunk) view. No reference to the round escapes. */
    public final View view(int viewer) {
        View v=new View();
        v.publicOnly=viewer<0;
        v.lastSeat=lastSeat;
        v.lastAction=lastAction;
        v.phase=phase;
        v.turn=turn;
        v.button=button;
        v.price=price;
        v.color=color;
        v.remaining=deck.size();
        v.board=array(board);
        v.bottom=array(bottom);
        v.paid=paid.clone();
        v.net=done() ? net.clone() : new int[n];
        v.flags=flags.clone();
        v.hands=new int[n][];
        for (int i=0;i<n;i++) {
            v.hands[i]=array(visible(i,i==viewer));
            if (out[i]) v.flags[i]|=128;
        }
        if (viewer>=0 && viewer<n) {
            v.points=points(viewer);
            for (Action a:legal(viewer)) v.mask|=1<<a.ordinal();
            if (viewer==turn) {
                v.hint=hint(viewer);
                v.min=min();
                v.max=max();
            }
        }
        publicContext(v,viewer);
        return v;
    }

    public static final class View {
        boolean publicOnly,spectator;
        // Server decision context only. Never included in CardSnapshot.
        int callers, chipsBehind;
        boolean largeBet;
        double bluffProb, tablePressure;
        public int lastSeat=-1;
        public Action lastAction;
        public int leader=-1,direction=1,toCall,splitOffset,lap=1,vulnerable=-1;
        public int challengeFrom=-1,challengeTarget=-1,challengeColor=-1;
        public Phase phase;
        public int turn,button,price,color,remaining,mask,min,max,points=-1;
        public int[][] hands;
        public int[] board,bottom,paid,net,flags,hint=new int[0];
        public boolean allows(Action a) { return (mask & (1<<a.ordinal()))!=0; }
    }
}
