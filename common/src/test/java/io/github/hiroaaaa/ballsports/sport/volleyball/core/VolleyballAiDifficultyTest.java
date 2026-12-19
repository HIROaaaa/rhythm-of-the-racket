package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import io.github.hiroaaaa.ballsports.core.match.volleyball.*;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import static io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig.*;

class VolleyballAiDifficultyTest {

    @Test void repeatedTicksDoNotRerollAttackDecision() {
        for (MaidPingPongDifficulty level : MaidPingPongDifficulty.values()) {
            VolleyballAiDifficulty ai = new VolleyballAiDifficulty(level);
            boolean attack = ai.attacks(42,18,100);
            for (int i=0; i<50; i++) assertEquals(attack,ai.attacks(42,18,100));
        }
    }

    @Test void variedLegalSpikes() {
        double previous = 0;
        int max = 0;
        for (MaidPingPongDifficulty d : MaidPingPongDifficulty.values()) {
            VolleyballAiDifficulty ai = new VolleyballAiDifficulty(d);
            java.util.Random seeds = new java.util.Random(112);
            int[] counts = new int[10];
            double sum = 0;
            int peak = 0;
            for (int i=0;i<10000;i++) {
                long seed = seeds.nextLong();
                int tier = ai.tier(seed,1.6,1);
                assertEquals(tier,ai.tier(seed,1.6,1));
                assertTrue(ai.tier(seed,.3,1)<=5 && ai.tier(seed,1.6,3)<=7);
                counts[tier]++;
                peak = Math.max(peak,tier);
                VolleyballMatchLogic.Flight shot = VolleyballAiDifficulty.aim(tier,4,INDOOR.top,1,tier<=4 ? 5 : 8.56,9.7);
                assertNotNull(shot);
                assertTrue(shot.lift<0);
                double speed = Math.hypot(shot.speed,shot.lift);
                assertEquals(.305+.215*tier,speed,1e-9);
                sum += speed;
                double x = -1, y = 4, vx = shot.speed, vy = shot.lift;
                boolean over = false;
                while (y>.13) {
                    if (x<0 && x+vx>=0) over = INDOOR.sweep(true,0,x,y,0,x+vx,y+vy,0)==Result.OVER;
                    if (y+vy<=.13) assertTrue(INDOOR.inside(x+vx*(.13-y)/vy,0));
                    x += vx;
                    y += vy;
                    vx *= VolleyballMatchLogic.DRAG;
                    vy = vy*VolleyballMatchLogic.DRAG-VolleyballMatchLogic.GRAVITY;
                }
                assertTrue(over);
            }
            assertTrue(sum>previous && peak>=max);
            if (d.id>=3) {
                int soft = counts[2]+counts[3]+counts[4], hard = counts[8]+counts[9];
                assertTrue(soft>=1500 && soft<=2500 && hard>=2000 && hard<=3500);
                assertTrue(counts[9]>0 && counts[9]<3500 && counts[6]>0);
            }
            previous = sum;
            max = peak;
        }
    }

    @Test void unsafeGeometryRejectsSpike() {
        assertNull(VolleyballAiDifficulty.aim(9,4,2.4,-.01,6,8));
        assertNull(VolleyballAiDifficulty.aim(9,2.55,2.4,1,6,8));
        assertNull(VolleyballAiDifficulty.aim(9,4,2.4,1,2,2.1));
    }

    @Test void legalProgression() {
        VolleyballAiDifficulty prev = null;
        assertArrayEquals(new String[]{"EASY","NORMAL","HARD","LUNATIC","GODLIKE"},
                java.util.Arrays.stream(MaidPingPongDifficulty.values()).map(Enum::name).toArray(String[]::new));
        for (MaidPingPongDifficulty d : MaidPingPongDifficulty.values()) {
            VolleyballAiDifficulty ai = new VolleyballAiDifficulty(d);
            assertTrue(ai.reaction>0 && ai.error>0 && ai.speed<.35 && ai.spike<=1 && ai.combination<=1);
            if (prev!=null) {
                assertTrue(prev.speed<ai.speed && prev.reaction>ai.reaction && prev.error>ai.error);
                assertTrue(prev.spike<ai.spike && prev.combination<ai.combination);
            }
            prev = ai;
        }
    }
}
