package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TableTopDownMathTest {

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
}
