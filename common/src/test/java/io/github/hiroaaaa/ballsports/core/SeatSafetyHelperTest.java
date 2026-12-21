package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.util.SeatSafetyHelper;
import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import net.minecraft.entity.Entity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SeatSafetyHelperTest {

    @Test
    void safeExitIndexSelectsFirstFullySafeCandidateOrReturnsNegativeOne() {
        int chosen = SeatSafetyHelper.selectSafeExitIndex(
                new boolean[]{true, true, true},
                new boolean[]{false, true, true},
                new boolean[]{true, false, true});
        assertEquals(2, chosen);

        int none = SeatSafetyHelper.selectSafeExitIndex(
                new boolean[]{true, false},
                new boolean[]{true, true},
                new boolean[]{false, true});
        assertEquals(-1, none);
    }

    @Test
    void fallbackCoordsStandOutsideTableWithoutDividingByZero() {
        double[] south = SeatSafetyHelper.fallbackStandCoords(10.5, 64, 20.5, 10.5, 22.0, 1.8);
        assertEquals(10.5, south[0], 1e-4);
        assertEquals(64.05, south[1], 1e-4);
        assertTrue(south[2] > 22.0);

        double[] center = SeatSafetyHelper.fallbackStandCoords(10.5, 64, 20.5, 10.5, 20.5, 1.8);
        assertEquals(10.5, center[0], 1e-4);
        assertEquals(64.05, center[1], 1e-4);
        assertEquals(22.3, center[2], 1e-4);
    }

    @Test
    void playerOccupiedSeatAnchorsNeverSerializeIntoChunkNbt() {
        assertFalse(SeatSafetyHelper.shouldSerializeSeatEntity((Entity) null, false));
        assertFalse(SeatSafetyHelper.shouldSerializeSeatEntity((Entity) null, true));
    }

    @Test
    void tableTopDownMathResetClearsActiveCameraLock() {
        TableTopDownMath.State state = new TableTopDownMath.State();
        state.updateSession(true, 1, 10, 64, 20, 0);
        assertTrue(state.toggle());
        assertTrue(state.isEnabled());
        state.reset();
        assertFalse(state.isEnabled());
    }
}
