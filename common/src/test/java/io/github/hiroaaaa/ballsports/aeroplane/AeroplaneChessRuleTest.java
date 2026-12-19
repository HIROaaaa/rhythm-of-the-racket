package io.github.hiroaaaa.ballsports.aeroplane;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.aeroplane.AirGame.*;

class AeroplaneChessRuleTest {
    private final AirGame game=new AirGame();

    @Test void seating() {
        for (int mask=3;mask<=15;mask++) if (Integer.bitCount(mask)>1) {
            game.start(mask,0);
            int colors=0;
            for (int s=0;s<4;s++) if ((mask>>s&1)!=0) colors|=1<<game.color(s);
            if (Integer.bitCount(mask)==2) assertTrue(colors==5 || colors==10);
            else assertEquals(mask,colors);
        }
        assertThrows(IllegalArgumentException.class,()->game.start(1,0));
    }

    private void roll(int die) {
        game.roll(die,game.since+1);
        assertFalse(game.advance(game.since+23));
        assertTrue(game.advance(game.since+24));
    }

    private void move(int i) {
        game.move(i,game.since+1);
        assertEquals(FLIGHT,game.phase);
        assertTrue(game.advance(game.since+game.duration));
    }

    @Test void launchAndPass() {
        game.start(3,0);
        roll(5);
        assertEquals(PASS,game.phase);
        game.advance(game.since+20);
        assertEquals(1,game.turn);
        game.options|=FIVE;
        roll(5);
        assertEquals(0xf00,game.legal());
        move(8);
        assertEquals(0,game.planes[8]);
        assertEquals(0,game.turn);
    }

    @Test void thirdSix() {
        game.start(15,0);
        roll(6); move(2);
        roll(6); move(2);
        assertEquals(10,game.planes[2]);
        roll(6);
        assertEquals(PASS,game.phase);
        assertEquals(-1,game.planes[2]);
        game.advance(game.since+24);
        assertEquals(1,game.turn);
    }

    @Test void jumpFlightAndCrossing() {
        game.start(15,0);
        game.planes[0]=12;
        game.planes[8]=52;
        game.planes[4]=21;
        game.planes[5]=21;
        roll(2);
        Route path=game.route(0,2);
        assertArrayEquals(new int[]{13,14,18,30,34},java.util.Arrays.copyOf(path.steps,path.count));
        assertEquals(0x130,path.hits);
        move(0);
        assertEquals(-1,game.planes[4]);
        assertEquals(-1,game.planes[5]);
        assertEquals(-1,game.planes[8]);
        game.options&=~CHAIN;
        game.planes[0]=16;
        assertEquals(30,game.route(0,2).end);
    }

    @Test void maximumRouteAndReplay() {
        game.start(15,0);
        game.planes[0]=8;
        roll(6);
        game.move(0,25);
        assertArrayEquals(new int[]{9,10,11,12,13,14,18,30,34},game.replay().steps);
        game.clear();
        assertEquals(0,game.mask);
        assertEquals(ROLL,game.phase);
        assertEquals(-1,game.planes[0]);
    }

    @Test void splitAndBlock() {
        game.start(15,0);
        game.planes[0]=8;
        game.planes[1]=9;
        game.options&=~STACK;
        assertNull(game.route(0,1));
        game.options|=STACK;
        roll(1); move(0);
        assertEquals(9,game.planes[0]);
        assertEquals(9,game.planes[1]);
        assertNotNull(game.route(1,3));
    }

    @Test void exactFinish() {
        game.start(5,0);
        java.util.Arrays.fill(game.planes,0,3,56);
        game.planes[3]=54;
        assertEquals(52,game.route(3,6).end);
        roll(2);
        assertEquals(8,game.legal());
        game.move(8,25);
        assertEquals(PICK,game.phase);
        move(3);
        assertEquals(WON,game.phase);
        assertEquals(0,game.turn);
    }
}
