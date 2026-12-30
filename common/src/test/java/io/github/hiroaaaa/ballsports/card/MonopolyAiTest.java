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

    @Test void convergenceUnlimitedAndDefaultLimit() {
        int[] masks={3,7,15};
        int totalBuilds=0;
        long totalUnlimitedRounds=0;
        int unlimitedGames=0;
        for (int m=0;m<masks.length;m++) {
            for (int tier=0;tier<5;tier++) {
                for (int seed=0;seed<12;seed++) {
                    Monopoly g=new Monopoly();
                    Random dice=new Random(1000+m*97+tier*17+seed);
                    Random pol=new Random(5000+m*53+tier*19+seed);
                    g.start(masks[m],0);
                    int k=0;
                    while (g.active() && ++k<40000) {
                        if (!g.advance(dice,k*200L)) {
                            int code=g.choose(tier,pol);
                            if (code>=BUILD && code<SELL) totalBuilds++;
                            assertTrue(g.act(code,dice,k*200L));
                        }
                    }
                    assertEquals(WON,g.phase);
                    assertTrue(g.round<=DEFAULT_LIMIT+1,"Default limit exceeded: "+g.round);
                    assertTrue((g.mask&1<<g.turn)!=0);
                }
                for (int seed=0;seed<8;seed++) {
                    Monopoly g=new Monopoly();
                    g.limit=0;
                    if (seed%4==0) { g.initial=2500; g.salary=300; }
                    Random dice=new Random(2000+m*89+tier*23+seed);
                    Random pol=new Random(6000+m*43+tier*29+seed);
                    g.start(masks[m],0);
                    int k=0;
                    while (g.active() && g.round<=120 && ++k<80000) {
                        if (!g.advance(dice,k*200L)) {
                            int code=g.choose(tier,pol);
                            if (code>=BUILD && code<SELL) totalBuilds++;
                            assertTrue(g.act(code,dice,k*200L));
                        }
                    }
                    assertEquals(WON,g.phase,"Unlimited stalled mask="+masks[m]+" tier="+tier+" seed="+seed+" r="+g.round);
                    assertEquals(1,Integer.bitCount(g.mask));
                    totalUnlimitedRounds+=g.round;
                    unlimitedGames++;
                }
            }
        }
        double avgRounds=(double)totalUnlimitedRounds/unlimitedGames;
        assertTrue(avgRounds<=40.0,"Average unlimited rounds too high: "+avgRounds);
        assertTrue(totalBuilds>100,"AI should actively construct houses, builds="+totalBuilds);
    }
}
