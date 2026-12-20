package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MonopolyAudioAndFxTest {
    @Test void layeredAudioSafetyAndTiering() {
        for (MonopolyAudio.Event ev : MonopolyAudio.Event.values()) {
            assertTrue(ev.steps.length > 0, ev.name());
            int prevDelay = -1;
            for (MonopolyAudio.Step s : ev.steps) {
                assertNotNull(s.tone);
                assertTrue(s.delay >= prevDelay, ev.name());
                prevDelay = s.delay;
                assertTrue(s.volume > 0F && s.volume <= 0.65F, ev.name() + " vol=" + s.volume);
                assertTrue(s.pitch >= 0.5F && s.pitch <= 2.0F, ev.name() + " pitch=" + s.pitch);
            }
        }
        assertEquals(MonopolyAudio.Event.RENT_SMALL, MonopolyAudio.rentEvent(50));
        assertEquals(MonopolyAudio.Event.RENT_SMALL, MonopolyAudio.rentEvent(99));
        assertEquals(MonopolyAudio.Event.RENT_BIG, MonopolyAudio.rentEvent(100));
        assertEquals(MonopolyAudio.Event.RENT_BIG, MonopolyAudio.rentEvent(450));
        assertTrue(MonopolyAudio.Event.RENT_BIG.steps.length > MonopolyAudio.Event.RENT_SMALL.steps.length);

        assertEquals(MonopolyAudio.Event.CARD_GOOD, MonopolyAudio.cardRevealEvent(0));
        assertEquals(MonopolyAudio.Event.CARD_GOOD, MonopolyAudio.cardRevealEvent(8));
        assertEquals(MonopolyAudio.Event.CARD_BAD, MonopolyAudio.cardRevealEvent(1));
        assertEquals(MonopolyAudio.Event.CARD_BAD, MonopolyAudio.cardRevealEvent(4));
        assertEquals(MonopolyAudio.Event.CARD_BAD, MonopolyAudio.cardRevealEvent(11));

        assertTrue(MonopolyAudio.stepPitch(5) > MonopolyAudio.stepPitch(0));
        assertTrue(MonopolyAudio.stepPitch(50) <= 1.85F);
        assertTrue(MonopolyAudio.stepVolume() > 0F && MonopolyAudio.stepVolume() <= 0.65F);
    }

    @Test void particleGeometryAndCounts() {
        assertEquals(8, MonopolyFx.rentParticleCount(60));
        assertEquals(18, MonopolyFx.rentParticleCount(120));

        for (int g = 0; g < 8; g++) {
            int[] pair = MonopolyFx.colorGroupTiles(g);
            assertEquals(2, pair.length);
            assertEquals(g, Monopoly.GROUP[pair[0]]);
            assertEquals(g, Monopoly.GROUP[pair[1]]);
        }
        assertEquals(0, MonopolyFx.colorGroupTiles(8).length);

        double[] src = MonopolyFx.tileLocal(0);
        double[] dst = MonopolyFx.tileLocal(16);
        double[] mid = MonopolyFx.arcPoint(src, dst, 0.5D);
        assertTrue(mid[1] > src[1] + 0.3D);

        int[][] facings = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int[] f : facings) {
            double[] o = MonopolyFx.worldOffset(0, 1.0, 0, f[0], f[1]);
            assertEquals(0.5D, o[0], 1e-6);
            assertEquals(0.5D, o[2], 1e-6);
            double[] t = MonopolyFx.worldOffset(0.5, 1.05, 0, f[0], f[1]);
            assertEquals(0.5D * BoardMotion.SCALE, Math.hypot(t[0] - 0.5D, t[2] - 0.5D), 1e-6);
        }
    }
}
