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
                assertEquals(SeatGeometry.origin(top, scale), SeatGeometry.origin(top, scale, false), 1e-9);
            }
    }

    @Test void ysmModelsLowerToPlayerRidingBaselineAcrossAllTabletopSeats() throws Exception {
        double[] cushions = {0.020, 0.020, 0.000}; // Card/Board games, Mahjong, Xiangqi
        double[] anchors = {0.570, 0.645, 0.500};
        for (int i = 0; i < cushions.length; i++) {
            double normalTlm = SeatGeometry.origin(cushions[i], 1.0, false);
            double winefoxTlm = SeatGeometry.origin(cushions[i], 0.65, false);
            double ysm = SeatGeometry.origin(cushions[i], 1.0, true);
            assertEquals(cushions[i] - 0.125, normalTlm, 1e-9);
            assertEquals(cushions[i] - 0.08125, winefoxTlm, 1e-9);
            assertEquals(cushions[i] - SeatGeometry.YSM_SEAT_DROP, ysm, 1e-9);
            assertEquals(anchors[i] + cushions[i] - 0.60, anchors[i] + ysm, 1e-9);
            assertTrue(ysm < normalTlm - 0.45 && ysm > normalTlm - 0.50, "YSM drop vs normal scale=1.0");
            assertTrue(ysm < winefoxTlm - 0.50, "YSM drop vs winefox fallback scale=0.65");
        }
        assertEquals(SeatGeometry.origin(0.020, 1.0, true), SeatGeometry.origin(0.020, 1.5, true), 1e-9);
        assertEquals(0.020, SeatGeometry.origin(0.020, -0.2, true), 1e-9);

        java.nio.file.Path seatHelper = java.nio.file.Paths.get("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidSeatHeight.java");
        if (!java.nio.file.Files.exists(seatHelper)) {
            seatHelper = java.nio.file.Paths.get("..").resolve(seatHelper);
        }
        String src = new String(java.nio.file.Files.readAllBytes(seatHelper), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(src.contains("maid.isYsmModel()"), "MaidSeatHeight must branch on TLM public isYsmModel()");
        assertTrue(src.contains("SeatGeometry.ysmMaidOrigin(cushionAboveAnchor, entityScale, customOffset)"));
        assertFalse(src.contains("yes_steve_model"), "No hard dependency on YSM classes allowed");
    }
}
