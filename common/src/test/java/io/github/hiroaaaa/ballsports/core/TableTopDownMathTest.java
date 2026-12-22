package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TableTopDownMathTest {
    @Test void xiangqiDragAndScrollStayIndependent() {
        TableTopDownMath.Drag drag = new TableTopDownMath.Drag();
        TableTopDownMath.ZoomState zoom = new TableTopDownMath.ZoomState();
        float base = TableTopDownMath.XIANGQI_BASE_PITCH;
        assertFalse(drag.press(false));
        assertFalse(drag.move(90, 90, base));
        assertTrue(drag.press(true));
        assertFalse(drag.move(3, 0, base));
        assertTrue(drag.release());
        drag.press(true);
        assertTrue(drag.move(4, 0, base));
        drag.move(1500, 200, base);
        for (int i = 0; i < 50; i++) {
            zoom.adjustByScroll(1);
            drag.step(.05);
            zoom.step(.05);
        }
        assertEquals(85, drag.pitch(base), .001);
        assertTrue(Math.abs(drag.yaw()) > 0 && Math.abs(drag.yaw()) <= 180);
        assertEquals(TableTopDownMath.MAX_ZOOM, zoom.targetZoom());
        assertTrue(zoom.applyToFov(70) < 70);
        drag.move(0, -800, base);
        drag.step(1);
        assertEquals(18, drag.pitch(base), .001);
        assertFalse(drag.release());
        assertFalse(drag.move(12, 12, base));
        for (int i = 0; i < 50; i++) zoom.adjustByScroll(-1);
        assertEquals(1, zoom.targetZoom());
        drag.reset();
        zoom.reset();
        assertEquals(0, drag.yaw());
        assertEquals(base, drag.pitch(base));
        assertEquals(1, zoom.currentZoom());
    }


    private static float mahjongSeatFacingYaw(int seatIndex) {
        switch (seatIndex & 3) {
            case 0: return 180.0F;
            case 1: return 90.0F;
            case 2: return 0.0F;
            default: return -90.0F;
        }
    }

    @Test
    void stateDefaultsToFirstPersonTogglesAndAutoResetsOnLeaveOrSeatChange() {
        TableTopDownMath.State state = new TableTopDownMath.State();
        assertFalse(state.isEnabled());
        assertEquals(0.0F, state.blend(), 1.0e-6F);
        assertFalse(state.toggle()); // Cannot toggle when not seated

        state.updateSession(true, 1, 10, 64, 20, 0);
        assertTrue(state.isSeated());
        assertFalse(state.isEnabled(), "Newly seated session must start in first-person");

        assertTrue(state.toggle());
        assertTrue(state.isEnabled());

        // Smooth blend completes within ~7 ticks (6..8 tick window at 20 TPS = 0.30..0.40s)
        for (int t = 0; t < 7; t++) {
            state.stepBlend(0.05D);
        }
        assertEquals(1.0F, state.blend(), 1.0e-4F);

        // Toggle back to first-person
        assertFalse(state.toggle());
        assertFalse(state.isEnabled());
        for (int t = 0; t < 7; t++) {
            state.stepBlend(0.05D);
        }
        assertEquals(0.0F, state.blend(), 1.0e-4F);

        // Seat change resets top-down state to default first-person
        assertTrue(state.toggle());
        state.updateSession(true, 1, 10, 64, 20, 1);
        assertFalse(state.isEnabled());

        // Dismount / round force-end / break table resets cleanly
        assertTrue(state.toggle());
        state.updateSession(false, 0, 0, 0, 0, -1);
        assertFalse(state.isSeated());
        assertFalse(state.isEnabled());
    }

    @Test
    void seatOrientationKeepsOwnSeatAtScreenBottomForAllSeats() {
        double cx = 10.5D;
        double cz = 20.5D;
        double feltY = 64.0D + MahjongTableLayout.FELT_TOP_Y;

        for (int seat = 0; seat < 4; seat++) {
            float seatYaw = mahjongSeatFacingYaw(seat);
            TableTopDownMath.Pose pose = TableTopDownMath.computeTopDownPose(
                    cx, feltY, cz,
                    seatYaw,
                    TableTopDownMath.MAHJONG_DESIRED_HEIGHT,
                    Double.POSITIVE_INFINITY,
                    TableTopDownMath.DEFAULT_CEILING_MARGIN,
                    TableTopDownMath.MAHJONG_BASE_PITCH,
                    0.16D,
                    0.0D, 0.0D, true);

            assertTrue(pose.pitch >= 72.0F && pose.pitch <= 82.0F,
                    "Pitch out of 72..82 range: " + pose.pitch);
            assertTrue(pose.effectiveHeight >= 2.3D && pose.effectiveHeight <= 3.2D,
                    "Height out of 2.3..3.2 range: " + pose.effectiveHeight);

            // Camera forward vector must align with the seat's forward facing toward table center
            double[] look = TableTopDownMath.lookDirectionFromYawPitch(pose.yaw, pose.pitch);
            double[] seatFwd = TableTopDownMath.lookDirectionFromYawPitch(seatYaw, 0.0F);
            double dot = look[0] * seatFwd[0] + look[2] * seatFwd[2];
            assertTrue(dot > 0.05D, "Camera does not orient player seat at bottom for seat " + seat);

            // Camera position itself must sit on the player's own side of the table center
            double toCamDotSeatBack = (pose.x - cx) * (-seatFwd[0]) + (pose.z - cz) * (-seatFwd[2]);
            assertTrue(toCamDotSeatBack > 0.2D, "Camera not behind center toward player seat " + seat);
        }
    }

    @Test
    void ceilingClampPreventsClippingInLowRoomsAndOverheadAimHitsTarget() {
        double feltY = 64.96D;
        // 3-block tall room: ceiling underside at y=67.0
        double lowCeiling = 67.0D;
        TableTopDownMath.Pose lowPose = TableTopDownMath.computeTopDownPose(
                0.5D, feltY, 0.5D, 180.0F,
                TableTopDownMath.CARD_DESIRED_HEIGHT,
                lowCeiling,
                TableTopDownMath.DEFAULT_CEILING_MARGIN,
                TableTopDownMath.CARD_BASE_PITCH,
                0.12D, 0.0D, 0.0D, false);
        assertTrue(lowPose.y <= lowCeiling - TableTopDownMath.DEFAULT_CEILING_MARGIN + 1.0e-6D);
        assertEquals(lowCeiling - TableTopDownMath.DEFAULT_CEILING_MARGIN, lowPose.y, 1.0e-6D);

        // Even tighter 2.5-block ceiling at y=66.5
        TableTopDownMath.Pose veryLowPose = TableTopDownMath.computeTopDownPose(
                0.5D, feltY, 0.5D, 90.0F,
                TableTopDownMath.MAHJONG_DESIRED_HEIGHT,
                66.5D,
                TableTopDownMath.DEFAULT_CEILING_MARGIN,
                TableTopDownMath.MAHJONG_BASE_PITCH,
                0.16D, 0.0D, 0.0D, true);
        assertTrue(veryLowPose.y <= 66.5D - TableTopDownMath.DEFAULT_CEILING_MARGIN + 1.0e-6D);

        // Verify Mahjong overhead aim ray intersects the target tile plane cleanly
        double focusX = 0.28D;
        double focusZ = 0.575D; // near HAND_Z = 0.735 with lookBias=0.16
        TableTopDownMath.Pose aimPose = TableTopDownMath.computeTopDownPose(
                0.5D, feltY, 0.5D, 180.0F,
                TableTopDownMath.MAHJONG_DESIRED_HEIGHT,
                Double.POSITIVE_INFINITY,
                TableTopDownMath.DEFAULT_CEILING_MARGIN,
                TableTopDownMath.MAHJONG_BASE_PITCH,
                0.16D, focusX, focusZ, true);
        double[] dir = TableTopDownMath.lookDirectionFromYawPitch(aimPose.yaw, aimPose.pitch);
        double targetY = feltY + 0.055D;
        double t = (targetY - aimPose.y) / dir[1];
        assertTrue(t > 0.0D);
        double hitX = aimPose.x + dir[0] * t;
        double hitZ = aimPose.z + dir[2] * t;
        assertEquals(0.5D + focusX, hitX, 0.01D);
        assertEquals(0.5D + 0.16D + focusZ, hitZ, 0.01D);
    }

    @Test
    void scrollZoomZoomsInOutClampsSmoothlyAndResets() {
        TableTopDownMath.ZoomState zoom = new TableTopDownMath.ZoomState();
        assertEquals(1.0D, zoom.targetZoom(), 1.0e-9D);
        assertEquals(1.0D, zoom.currentZoom(), 1.0e-9D);
        assertFalse(zoom.isZoomed());
        assertEquals(70.0D, zoom.applyToFov(70.0D), 1.0e-9D);

        assertFalse(zoom.adjustByScroll(0.0D));
        assertFalse(zoom.adjustByScroll(Double.NaN));

        // Scroll forward (+delta) zooms in by step and narrows FOV
        assertTrue(zoom.adjustByScroll(1.0D));
        assertEquals(1.15D, zoom.targetZoom(), 1.0e-9D);
        assertTrue(zoom.isZoomed());

        double prev = zoom.currentZoom();
        for (int i = 0; i < 60; i++) {
            double next = zoom.step(0.016D);
            assertTrue(next >= prev - 1.0e-9D && next <= zoom.targetZoom() + 1.0e-9D);
            prev = next;
        }
        assertEquals(1.15D, zoom.currentZoom(), 1.0e-3D);
        assertEquals(70.0D / 1.15D, zoom.applyToFov(70.0D), 0.05D);

        // Repeated forward scrolls clamp cleanly at MAX_ZOOM (2.2x)
        for (int i = 0; i < 20; i++) {
            zoom.adjustByScroll(1.0D);
        }
        assertEquals(TableTopDownMath.MAX_ZOOM, zoom.targetZoom(), 1.0e-9D);
        for (int i = 0; i < 80; i++) {
            zoom.step(0.016D);
        }
        assertEquals(TableTopDownMath.MAX_ZOOM, zoom.currentZoom(), 1.0e-3D);

        // Scroll backward (-delta) zooms out toward 1.0x and clamps at MIN_ZOOM
        assertTrue(zoom.adjustByScroll(-1.0D));
        assertEquals(2.05D, zoom.targetZoom(), 1.0e-9D);
        for (int i = 0; i < 20; i++) {
            zoom.adjustByScroll(-1.0D);
        }
        assertEquals(TableTopDownMath.MIN_ZOOM, zoom.targetZoom(), 1.0e-9D);

        // Reset immediately clears both target and current zoom back to 1.0x (dismount / exit top-down)
        zoom.adjustByScroll(1.0D);
        zoom.adjustByScroll(1.0D);
        zoom.step(0.05D);
        assertTrue(zoom.isZoomed());
        zoom.reset();
        assertEquals(1.0D, zoom.targetZoom(), 1.0e-9D);
        assertEquals(1.0D, zoom.currentZoom(), 1.0e-9D);
        assertFalse(zoom.isZoomed());
        assertEquals(70.0D, zoom.applyToFov(70.0D), 1.0e-9D);
    }

    @Test
    void resetClearsTableCoordinatesSoFirstFrameAfterRejoinStartsInFirstPerson() {
        TableTopDownMath.State state = new TableTopDownMath.State();
        state.updateSession(true, 1, 10, 64, 20, 0);
        assertTrue(state.toggle());
        state.stepBlend(0.2D);
        state.applyFocusDelta(0.25D, -0.15D);
        assertTrue(state.isEnabled());
        assertTrue(state.blend() > 0.0F);

        state.reset();
        assertFalse(state.isSeated());
        assertFalse(state.isEnabled());
        assertEquals(0.0F, state.blend(), 1.0e-6F);
        assertEquals(0.0F, state.smoothBlend(), 1.0e-6F);
        assertEquals(0.0D, state.focusX(), 1.0e-9D);
        assertEquals(0.0D, state.focusZ(), 1.0e-9D);

        // Re-entering the exact same table and seat starts cleanly in first-person
        state.updateSession(true, 1, 10, 64, 20, 0);
        assertTrue(state.isSeated());
        assertFalse(state.isEnabled());
        assertEquals(0.0F, state.blend(), 1.0e-6F);
    }
}
