package io.github.hiroaaaa.ballsports.card;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.card.StarlightParty.*;
import static org.junit.jupiter.api.Assertions.*;

class StarlightPartyBoardTest {
    private final Random r=new Random(789);
    private final StarlightParty g=new StarlightParty();
    @Test void routesAndRolls() {
        assertEquals(36,TILES.length());
        assertEquals(3,distance(1,7));
        assertEquals(3,distance(17,23));
        for (int i=0;i<36;i++) for (int j=0;j<36;j++) assertTrue(distance(i,j)<36);
        int seen=0;
        for (int i=0;i<300;i++) {
            g.start(5,r);
            assertFalse(g.act(2,6,r));
            assertTrue(g.act(0,6,r));
            assertTrue(g.d1>=1 && g.d1<=10);
            seen|=1<<g.d1;
        }
        assertEquals(2046,seen);
    }
    @Test void itemsAndStar() {
        for (int item=1;item<=5;item++) {
            g.start(3,r);
            g.bag[0]=item;
            assertTrue(g.act(0,10,r));
            assertEquals(0,g.bag[0]);
            if (item==DOUBLE) { g.act(0,6,r); assertEquals(g.d1+g.d2,g.steps); assertTrue(g.d2>0); }
            if (item==PRECISE) { assertFalse(g.act(0,7,r)); g.act(0,5,r); assertEquals(5,g.steps); }
            if (item==FLUTE) { g.act(0,1,r); assertTrue(g.coins[0]>=15 && g.coins[0]<=18); assertEquals(20,g.coins[0]+g.coins[1]); }
            if (item==GATE) assertEquals(g.star-1,g.pos[0]);
            if (item==SHIELD) { g.pos[0]=4; g.land(r); assertEquals(10,g.coins[0]); assertEquals(0,g.shield[0]); }
        }
        g.phase=BUY;
        g.coins[0]=20;
        int before=g.star;
        assertTrue(g.act(0,1,r));
        assertNotEquals(before,g.star);
        assertEquals(0,g.coins[0]);
        assertEquals(1,g.stars[0]);
    }
    @Test void sprintAndFinal() {
        g.start(7,r);
        g.round=8;
        g.land(r);
        assertEquals(16,g.coins[0]);
        g.pos[0]=4; g.land(r);
        assertEquals(10,g.coins[0]);
        g.wins[1]=3;
        g.coins[1]=11;
        g.finish();
        assertEquals(2,g.bonus[0]);
        assertEquals(1,g.bonus[1]);
        assertEquals(0,g.rank(1));
        assertEquals(2,g.rank(2));
    }
    @Test void tenRounds() {
        for (int tier=0;tier<=4;tier++) {
            g.start(15,r);
            int seen=0;
            for (int tick=0;tick<30000 && g.active();tick++) {
                g.tick(r,15,tier);
                if (g.phase==PLAY && g.age==10) {
                    seen|=1<<g.arena.game;
                    StarlightParty copy=new StarlightParty();
                    copy.restore(g.snapshot());
                    assertArrayEquals(g.snapshot(),copy.snapshot());
                }
            }
            assertEquals(10,Integer.bitCount(seen));
            assertEquals(WON,g.phase);
            assertEquals(10,g.round);
        }
        // Full 13-round game visits every minigame exactly once with zero duplicates.
        g.limit=PartyArena.GAME_COUNT;
        g.start(15,r);
        int allSeen=0;
        for (int tick=0;tick<45000 && g.active();tick++) {
            g.tick(r,15,2,true);
            if (g.phase==PLAY && g.age==10) allSeen|=1<<g.arena.game;
        }
        assertEquals((1<<PartyArena.GAME_COUNT)-1,allSeen);
        assertEquals(WON,g.phase);
        g.limit=10;
    }
    @Test void dynamicStarPriceAndAi() {
        g.start(15,r);
        assertEquals(20,g.currentStarCost());
        int[] expected={20,25,30,35,40,45,50,50,50};
        for (int k=0;k<expected.length;k++) {
            assertEquals(expected[k],g.currentStarCost());
            g.phase=BUY;
            g.turn=0;
            g.coins[0]=expected[k]-1;
            assertTrue(g.act(0,1,r));
            assertEquals(0,g.stars[0]-k);
            assertEquals(expected[k],g.currentStarCost());
            g.phase=BUY;
            g.coins[0]=expected[k];
            assertTrue(g.act(0,1,r));
            assertEquals(0,g.coins[0]);
            assertEquals(k+1,g.stars[0]);
        }
        StarlightParty copy=new StarlightParty();
        copy.restore(g.snapshot());
        assertEquals(50,copy.currentStarCost());
        assertEquals(expected.length,copy.starsSold);

        // AI adapts shop threshold to currentStarCost (50 instead of 20).
        copy.phase=SHOP;
        copy.turn=0;
        copy.coins[0]=35;
        copy.pos[0]=2;
        assertNotEquals(GATE,copy.choose(4,new Random(1)));
        assertEquals(FLUTE,copy.choose(4,new Random(1)));

        // Restart resets star price back to 20.
        g.start(15,r);
        assertEquals(20,g.currentStarCost());
        assertEquals(0,g.starsSold);
    }
}
