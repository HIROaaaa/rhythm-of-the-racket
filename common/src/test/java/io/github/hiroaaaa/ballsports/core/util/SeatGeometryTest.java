package io.github.hiroaaaa.ballsports.core.util;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SeatGeometryTest {
    @Test void onlyTheDestinationAndActualMountCount() {
        assertTrue(SeatGeometry.canSeat(false, true));
        assertFalse(SeatGeometry.canSeat(true, true));
        assertFalse(SeatGeometry.canSeat(false, false));
        assertFalse(SeatGeometry.canSeat(true, false));
    }

    @Test void miniFoxContactAfterChairPose() {
        for (double top : new double[]{0.590, 0.665, 0.500}) {
            double y = SeatGeometry.origin(top, 0.9);
            double hip = y + (SeatGeometry.miniRootPixels(0.9) + 4.00168) * 0.9 / 16;
            assertEquals(top, hip, 1e-6);
        }
    }

    @Test void scaledHipsMeetEachCushion() {
        for (double top : new double[]{0.590, 0.665, 0.500})
            for (double scale : new double[]{1, 0.6, 0.25}) {
                double hip = SeatGeometry.origin(top, scale) + 0.125 * scale;
                assertEquals(top, hip, 1e-9);
            }
    }
}
