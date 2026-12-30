package io.github.hiroaaaa.ballsports.aeroplane;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.aeroplane.AirGame.*;
import java.util.Random;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;

class AeroplaneChessAiTest {
    private final Random random=new Random(42);
    private final AirGame game=new AirGame();

    @Test void fairCompleteGames() {
        assertEquals("[EASY, NORMAL, HARD, LUNATIC, GODLIKE]",java.util.Arrays.toString(MaidPingPongDifficulty.values()));
        for (MaidPingPongDifficulty tier:MaidPingPongDifficulty.values()) {
            game.start(15,0);
            for (int i=0;i<10000 && game.phase!=WON;i++) {
                if (game.phase==ROLL) game.roll(random.nextInt(6)+1,i*100L);
                else if (game.phase==PICK) {
                    int die=game.die;
                    int[] copy=game.planes.clone();
                    int id=game.choose(tier,random);
                    assertTrue(id>=0 && (game.legal()>>id&1)!=0);
                    assertEquals(die,game.die);
                    assertArrayEquals(copy,game.planes);
                    game.move(id,i*100L);
                } else assertTrue(game.advance(i*100L));
            }
            assertEquals(WON,game.phase);
        }
    }

    @Test void preferFlight() {
        game.start(15,0);
        game.planes[0]=16;
        game.planes[1]=21;
        game.die=2;
        for (int i=0;i<30;i++) assertEquals(0,game.choose(MaidPingPongDifficulty.HARD,random));
    }

    @Test void interceptLeader() {
        game.start(15,0);
        game.planes[0]=15;
        game.planes[1]=3;
        game.planes[4]=3;
        game.planes[8]=30;
        game.die=1;
        for (int i=0;i<30;i++) assertEquals(1,game.choose(MaidPingPongDifficulty.GODLIKE,random));
    }

    @Test void avoidPursuit() {
        game.start(15,0);
        game.planes[0]=27;
        game.planes[1]=11;
        game.planes[4]=13;
        game.die=1;
        for (int i=0;i<30;i++) assertEquals(1,game.choose(MaidPingPongDifficulty.LUNATIC,random));
    }

    @Test void opponentOnShortcutCrossingDoesNotIncreaseOwnLoss() {
        game.start(15,0);
        game.planes[0]=30;
        game.planes[1]=32;
        game.planes[4]=14;
        game.roll(1,1);
        assertTrue(game.advance(25));
        assertEquals(0,game.choose(MaidPingPongDifficulty.GODLIKE,new Random(42)));
        // The same reply hits our plane and a third colour's plane on the crossing.
        game.planes[12]=52;
        assertEquals(0,game.choose(MaidPingPongDifficulty.GODLIKE,new Random(42)));
        game.move(0,26);
        assertEquals((1<<0)|(1<<12),game.route(4,4).hits);
    }
}
