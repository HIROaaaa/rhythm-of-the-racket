package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.Monopoly.*;

import java.util.Random;

class MonopolyAiTest {
    @Test void mixedSeatsAndAllDifficulties() {
        for (int seed=0;seed<120;seed++) {
            Monopoly g=new Monopoly();
            Random dice=new Random(seed),policy=new Random(317+seed);
            g.limit=seed%3==0?0:seed%2==0?30:50;
            g.start(new int[]{5,11,15}[seed%3],0);
            int k=0;
            while (g.active() && ++k<30000) {
                int tier=(seed+g.turn)%5;
                if (!g.advance(dice,k*200L)) {
                    int[] before=g.snapshot();
                    int code=g.choose(tier,policy);
                    assertArrayEquals(before,g.snapshot());
                    assertTrue(g.act(code,dice,k*200L),"seed "+seed+" phase "+g.phase+" code "+code);
                }
                for (int p=0;p<4;p++) assertTrue(g.cash[p]>=0 && g.assets(p)>=0);
            }
            assertEquals(WON,g.phase);
        }
    }

    @Test void policyNeverConsumesDice() {
        for (int tier=0;tier<5;tier++) {
            Monopoly g=new Monopoly();
            g.start(3,0);
            Random oracle=new Random(900);
            assertTrue(g.act(g.choose(tier,new Random(tier)),new Random(900),1));
            assertEquals(oracle.nextInt(6)+1,g.d1);
            assertEquals(oracle.nextInt(6)+1,g.d2);
        }
    }
}
