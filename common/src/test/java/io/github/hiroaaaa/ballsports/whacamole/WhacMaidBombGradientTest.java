package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.whacamole.core.MoleType;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleEngine;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacGameMode;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacMaidAiPlanner;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

class WhacMaidBombGradientTest {

    @Test
    void bombAvoidanceRolledOncePerSpawnProducesTrueFiveTierGradient() {
        final int trials = 400;
        double[] hitRates = new double[5];

        for (int tier = 0; tier < 5; tier++) {
            Random rng = new Random(20260301L + tier * 97L);
            WhacMaidAiPlanner planner = new WhacMaidAiPlanner();
            WhacAMoleEngine eng = new WhacAMoleEngine(new Random(7L));
            UUID maid = new UUID(0L, 500L + tier);
            int bombHits = 0;

            for (int t = 0; t < trials; t++) {
                planner.reset();
                eng.start(WhacGameMode.SOLO);
                int hole = t % WhacAMoleEngine.GRID_SIZE;
                eng.forceSpawn(hole, MoleType.BOMB, 30, 0);

                boolean hitThisBomb = false;
                // Advance across full reaction countdown (up to 16 ticks) so any per-tick re-roll bug would collapse hitRate -> 0%.
                for (int tick = 1; tick <= 16; tick++) {
                    int chosen = planner.tickDecision(eng, tier, tick, rng);
                    if (chosen == hole) {
                        WhacAMoleEngine.HitResult res = eng.whack(maid, chosen, false, tick);
                        if (res.outcome == WhacAMoleEngine.HitOutcome.HIT_BOMB) {
                            hitThisBomb = true;
                            break;
                        }
                    }
                }
                if (hitThisBomb) {
                    bombHits++;
                }
            }
            hitRates[tier] = (double) bombHits / trials;
        }

        System.out.printf("WHAC_BOMB_MISTAKE_RATES: T0=%.3f T1=%.3f T2=%.3f T3=%.3f T4=%.3f%n",
                hitRates[0], hitRates[1], hitRates[2], hitRates[3], hitRates[4]);

        // EASY (~25% expected minus miss chance) must genuinely mis-hit bombs in [14%, 36%], never ~0.0001%.
        assertTrue(hitRates[0] >= 0.14 && hitRates[0] <= 0.36,
                "EASY bomb mistake rate should be near 25%, got " + hitRates[0]);
        // GODLIKE (~2% expected) must stay very disciplined (<= 6%).
        assertTrue(hitRates[4] <= 0.06,
                "GODLIKE bomb mistake rate should be <= 6%, got " + hitRates[4]);
        // Strict monotonic gradient from EASY -> NORMAL -> HARD -> LUNATIC -> GODLIKE.
        assertTrue(hitRates[0] > hitRates[1], "Expected EASY > NORMAL bomb mistakes");
        assertTrue(hitRates[1] > hitRates[2], "Expected NORMAL > HARD bomb mistakes");
        assertTrue(hitRates[2] > hitRates[3], "Expected HARD > LUNATIC bomb mistakes");
        assertTrue(hitRates[3] > hitRates[4], "Expected LUNATIC > GODLIKE bomb mistakes");
    }
}
