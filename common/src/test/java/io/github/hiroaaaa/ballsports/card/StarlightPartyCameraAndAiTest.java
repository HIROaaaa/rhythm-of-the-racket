package io.github.hiroaaaa.ballsports.card;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.card.StarlightParty.*;
import static org.junit.jupiter.api.Assertions.*;

class StarlightPartyCameraAndAiTest {
    @Test void smoothRestore() {
        StarlightParty g=new StarlightParty();
        assertEquals(PartyArena.GAME_COUNT,MinigameCameraPreset.values().length);
        for (int i=1;i<=PartyArena.GAME_COUNT;i++) {
            g.arena.start(15,i);
            g.phase=INTRO; g.age=0;
            assertEquals(0,MinigameCameraPreset.blend(g,0));
            assertTrue(MinigameCameraPreset.blend(g,.5f)<.01);
            g.age=14;
            assertEquals(1,MinigameCameraPreset.blend(g,0));
            g.phase=RETURN;
            assertEquals(0,MinigameCameraPreset.blend(g,0));
            g.phase=WON;
            assertEquals(0,MinigameCameraPreset.blend(g,0));
            assertEquals(0,MinigameCameraPreset.blend(null,0));
        }
    }
    @Test void survivalAndCoinAdvantage() {
        for (int round:new int[]{1,5}) {
            int advantage=0;
            for (int seed=0;seed<40;seed++) for (int tier:new int[]{0,4}) {
                Random r=new Random(seed);
                PartyArena a=new PartyArena();
                a.start(15,round);
                while (!a.tick(r,15,tier)) assertTrue(a.time<a.duration());
                for (int score:a.score) advantage+=(tier==4?1:-1)*score;
            }
            assertTrue(advantage>0);
        }
    }
    @Test void routeAndRaceAdvantage() {
        Random r=new Random(20);
        StarlightParty g=new StarlightParty();
        g.phase=FORK; g.pos[0]=1; g.star=8;
        int routes=0,lead=0;
        for (int j=0;j<50;j++) {
            routes+=g.choose(4,r)-g.choose(0,r);
            for (int tier:new int[]{0,4}) {
                PartyArena a=new PartyArena();
                a.start(15,7);
                while (!a.tick(r,15,tier)) assertTrue(a.time<400);
                lead+=(tier==4?1:-1)*a.score[0];
            }
        }
        assertTrue(routes>10);
        assertTrue(lead>0);
    }
}
