package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SeatExitGuardTest {
    private final SeatExitGuard guard = new SeatExitGuard();

    @Test void openingSettingsWhileSneakingDoesNotLeave() {
        guard.opened(true);
        for (int tick = 0; tick < 40; tick++) {
            guard.observeRelease(true);
            assertFalse(guard.press(false, true));
        }
        guard.observeRelease(false);
        assertFalse(guard.press(true, true));
    }

    @Test void logicalSeatWithoutVehicleCannotLeave() {
        guard.opened(false);
        assertFalse(guard.press(false, false));
        assertFalse(guard.press(true, false));
    }

    @Test void bothShiftsMustBeReleasedBeforeLeaving() {
        guard.opened(true);
        assertFalse(guard.press(true, false));
        guard.observeRelease(true);
        assertFalse(guard.press(true, false));
        guard.observeRelease(false);
        assertTrue(guard.press(true, false));
    }

    @Test void oneExitPerFreshPressEvenWithRepeats() {
        guard.opened(false);
        assertTrue(guard.press(true, false));
        for (int repeat = 0; repeat < 20; repeat++) assertFalse(guard.press(true, false));
        guard.observeRelease(false);
        assertTrue(guard.press(true, false));
    }

    @Test void changingFocusOrReopeningCannotReuseAPress() {
        guard.opened(false);
        assertFalse(guard.press(true, true));
        assertFalse(guard.press(true, false));
        guard.opened(true);
        assertFalse(guard.press(true, false));
        guard.opened(false);
        assertTrue(guard.press(true, false));
    }
}
