package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.rules;
import static org.junit.jupiter.api.Assertions.*;

class TexasHoldemAiBluffCatchTest {
    private final CardRules r=rules(TEXAS_HOLDEM,4);
    private final UUID[] ids={new UUID(0,1),new UUID(0,2),new UUID(0,3),new UUID(0,4)};

    private PokerRound deal(Random cards,PokerReads reads) {
        // Seat zero acts first preflop. All four seats buy back in at the same depth.
        PokerRound g=new PokerRound(r,cards,1,new int[]{64,64,64,64});
        g.reads=reads.seats(ids);
        assertEquals(0,g.actor());
        assertTrue(g.act(0,ALL_IN,0));
        return g;
    }

    private CardRound.Action decision(CardRound.View v,int tier,long seed) {
        return new CardAi(r,v,tier,new Random(seed)).decide().action;
    }

    @Test void potOddsAndStrongHands() {
        assertEquals(0,HoldemEquity.odds(0,0));
        assertEquals(64.0/131,HoldemEquity.odds(64,67));
        assertTrue(HoldemEquity.odds(10000,10001)<.50);
        CardRound.View v=deal(new Random(1),new PokerReads()).view(1);
        for (int[] hole:new int[][]{{12,25},{11,24},{10,23},{9,22},{12,11},{12,24}}) {
            v.hands[1]=hole;
            for (int tier=0;tier<=4;tier++) assertEquals(CALL,decision(v,tier,77));
        }
        v.board=new int[]{11,20,28};
        for (int[] hole:new int[][]{{24,33},{24,37},{12,24},{12,25}}) {
            v.hands[1]=hole;
            assertEquals(CALL,decision(v,4,14));
        }
        v.board=new int[]{7,8,28};
        v.hands[1]=new int[]{9,10};
        v.paid=new int[]{64,42,1,2};
        v.toCall=v.chipsBehind=22;
        assertEquals(CALL,decision(v,4,14));
    }

    @Test void actualFlopShoveAndNonAllInOverbetUsePublicActionHistory() {
        PokerReads reads=new PokerReads();
        PokerRound g=new PokerRound(r,new Random(31),1,new int[]{64,64,64,64});
        g.reads=reads.seats(ids);
        assertTrue(g.act(0,RAISE,12));
        assertTrue(g.view(1).largeBet);
        assertTrue(g.act(1,CALL,0));
        assertTrue(g.act(2,FOLD,0));
        assertTrue(g.act(3,FOLD,0));
        assertEquals(CardRound.Phase.FLOP,g.phase);
        assertEquals(0,g.actor());
        assertFalse(g.view(0).largeBet);
        assertEquals(0,g.view(0).callers);
        g.board.clear();
        g.board.addAll(Arrays.asList(11,20,28));
        g.hands.set(1,Arrays.asList(12,24));
        g.hands.set(0,Arrays.asList(0,18));
        g.deck.removeAll(Arrays.asList(11,20,28,12,24,0,18));
        assertTrue(g.act(0,ALL_IN,0));
        assertEquals(52,g.view(1).toCall);
        assertEquals(CALL,decision(g.view(1),4,22));
        assertTrue(g.act(1,CALL,0));
        assertTrue(g.done());
        assertEquals(1,g.reads[0].weakShows);
        assertEquals(1,g.reads[0].largeBets);
        assertEquals(0,g.reads[1].shoves);
        assertEquals(0,g.reads[1].largeBets);
    }

    @Test void repeatedPressureWidensCallsButAnOvercallerTightensThem() {
        CardRound.View v=deal(new Random(3),new PokerReads()).view(1);
        int cold=0,loose=0,multi=0;
        for (int seed=0;seed<12;seed++) {
            v.hands[1]=new int[]{11,22}; // KJo
            v.bluffProb=0;
            v.callers=0;
            v.paid[2]=1;
            if (decision(v,4,seed)==CALL) cold++;
            v.bluffProb=.95;
            if (decision(v,4,seed)==CALL) loose++;
            v.callers=1;
            v.paid[2]=64;
            if (decision(v,4,seed)==CALL) multi++;
        }
        assertTrue(loose>=10 && loose>cold && loose>multi);
        v.callers=0;
        v.paid[2]=1;
        v.hands[1]=new int[]{0,18};
        assertEquals(FOLD,decision(v,4,5));
        v.board=new int[]{10,23,9,35,6};
        assertEquals(FOLD,decision(v,4,5));
    }

    @Test void noPrivateOpponentCardsOrDeckOrderAffectChoices() {
        PokerRound g=deal(new Random(79),new PokerReads());
        CardRound.View before=g.view(1);
        Collections.swap(g.hands,0,3);
        Collections.reverse(g.deck);
        CardRound.View after=g.view(1);
        assertArrayEquals(new int[]{-1,-1},after.hands[0]);
        for (int seed=0;seed<12;seed++) {
            CardAi.Move a=new CardAi(r,before,4,new Random(seed)).decide();
            CardAi.Move b=new CardAi(r,after,4,new Random(seed)).decide();
            assertEquals(a.action,b.action);
            assertEquals(a.amount,b.amount);
        }
    }

    @Test void onlyShownWeakHandsCountAndReadsFollowThePlayer() {
        PokerReads reads=new PokerReads();
        PokerRound g=deal(new Random(7),reads);
        g.hands.set(0,Arrays.asList(0,18));
        while (!g.done()) assertTrue(g.act(g.actor(),FOLD,0));
        PokerReads.Style player=g.reads[0];
        assertEquals(0,player.weakShows);
        assertEquals(1,player.streak);
        g=deal(new Random(9),reads);
        assertTrue(g.view(1).bluffProb<.1);
        assertTrue(g.act(1,CALL,0));
        assertEquals(1,g.view(2).callers);
        while (!g.done()) assertTrue(g.act(g.actor(),FOLD,0));
        assertEquals(2,player.streak);
        assertTrue(player.estimatedBluffProb()>=.85);
        player.record(false,new int[]{11,20,28},new int[]{0,18});
        assertTrue(player.weakShows>=1);
        assertEquals(0,player.streak);
        assertTrue(player.estimatedBluffProb()>.5);
        for (int i=0;i<40;i++) player.record(false,null,new int[]{-1,-1});
        assertTrue(player.estimatedBluffProb()<.03);
        Collections.swap(Arrays.asList(ids),0,1);
        assertSame(player,reads.seats(ids)[1]);
        ids[1]=new UUID(1,42);
        assertEquals(0,reads.seats(ids)[1].hands);
        assertEquals(0,new PokerReads().seats(ids)[0].hands);
    }

    private static final class Stats {
        int showdowns,calls,wins,losses,net;
        void add(PokerRound g,int count) {
            if (count>0) showdowns++;
            calls+=count;
            if (g.net[0]>0) wins++;
            if (g.net[0]<0) losses++;
            net+=g.net[0];
        }
        @Override public String toString() {
            return "showdowns="+showdowns+" calls="+calls+" humanWins="+wins+" losses="+losses+" net="+net;
        }
    }

    private Stats simulate(long seed,boolean memory,int hands,int tier) {
        Stats stats=new Stats();
        PokerReads reads=new PokerReads();
        for (int i=0;i<hands;i++) {
            PokerRound g=deal(new Random(seed+104729L*i),memory?reads:new PokerReads());
            int calls=0;
            while (!g.done()) {
                int seat=g.actor();
                CardRound.Action action=decision(g.view(seat),tier,seed+31*i+seat);
                assertTrue(action==CALL || action==ALL_IN || action==FOLD);
                if (action!=FOLD) calls++;
                assertTrue(g.act(seat,action,0));
            }
            assertEquals(0,Arrays.stream(g.net).sum());
            stats.add(g,calls);
        }
        return stats;
    }

    @Test void allDifficultiesDefendAndTopTierAdaptsFastest() {
        int easy=0;
        for (int tier=0;tier<=4;tier++) {
            Stats stats=simulate(20261217,true,50,tier);
            System.out.println("tier "+tier+" "+stats);
            assertTrue(stats.showdowns>=8 && stats.calls<100);
            if (tier==0) easy=stats.calls;
            if (tier==4) assertTrue(stats.calls>easy);
        }
    }

    @Test void repeatedOpenShovesLoseTheirFoldEquity() {
        Stats cold=simulate(20261217,false,50,4);
        Stats warm=simulate(20261217,true,50,4);
        System.out.println("50 cold "+cold+" / adapted "+warm);
        assertTrue(warm.showdowns>=30);
        assertTrue(warm.showdowns>=cold.showdowns+8);
        assertTrue(warm.calls<100);
        int profit=0;
        for (int batch=0;batch<8;batch++) profit+=simulate(9017L+batch*7919L,true,50,4).net;
        System.out.println("400 hands shover profit="+profit);
        assertTrue(profit<0);
    }

    @Test void threeCardMaximumRaiseDoesNotForcePairsOutOrBlindlyCompareTrash() {
        CardRules three=rules(ZHA_JIN_HUA,3);
        ThreeRound g=new ThreeRound(three,new Random(4),2);
        assertTrue(g.act(0,RAISE,g.max()));
        CardRound.View v=g.view(1);
        v.hands[1]=new int[]{5,18,9};
        assertNotEquals(FOLD,new CardAi(three,v,4,new Random(7)).decide().action);
        v.hands[1]=new int[]{0,16,31};
        v.flags[0]=0;
        assertEquals(FOLD,new CardAi(three,v,4,new Random(7)).decide().action);
    }
}
