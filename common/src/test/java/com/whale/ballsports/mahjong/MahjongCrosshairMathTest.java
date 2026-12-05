package com.whale.ballsports.mahjong;

import com.whale.ballsports.mahjong.world.MahjongTableLayout;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 3D 准心射线拾取数学单元测试：
 * 验证 4 个座位方位旋转逆变换、13+1 立牌与摸入牌槽位拾取、以及中央骰盘命中均严格准确。
 */
class MahjongCrosshairMathTest {

    @Test
    void testClosedAndDrawnTilePickingAcrossAllFourSeats() {
        double tableCx = 10.5;
        double tableY = 64.0;
        double tableCz = 20.5;
        int closedCount = 13;
        boolean hasDrawn = true;

        int[] testIndices = {0, 6, 12};
        for (int seat = 0; seat < 4; seat++) {
            double eyeX = tableCx;
            double eyeY = tableY + MahjongTableLayout.SEATED_EYE_OFFSET_Y;
            double eyeZ = tableCz;
            double r = MahjongTableLayout.SEAT_RADIUS;
            if (seat == 0) eyeZ += r;
            else if (seat == 1) eyeX += r;
            else if (seat == 2) eyeZ -= r;
            else eyeX -= r;

            double alpha = Math.toRadians(MahjongTableLayout.HAND_TILT_DEG);
            double midLocalY = MahjongTableLayout.TILE_H * 0.5;
            double tiltedY = MahjongTableLayout.FELT_TOP_Y + 0.004 + midLocalY * Math.cos(alpha);
            double tiltedZ = MahjongTableLayout.HAND_Z + midLocalY * Math.sin(alpha);

            for (int idx : testIndices) {
                float localTileX = MahjongTableLayout.closedTileCenterX(idx, closedCount, hasDrawn);
                double[] target = seatLocalToWorld(tableCx, tableY, tableCz, seat,
                    localTileX, tiltedY, tiltedZ);

                MahjongTableLayout.RaycastHit hit = MahjongTableLayout.raycastTableTarget(
                    tableCx, tableY, tableCz, seat,
                    eyeX, eyeY, eyeZ,
                    target[0] - eyeX, target[1] - eyeY, target[2] - eyeZ,
                    closedCount, hasDrawn, false
                );
                assertTrue(hit.isHit(), "Expected hit at seat " + seat + " slot " + idx);
                assertEquals(MahjongTableLayout.HitKind.CLOSED_TILE, hit.getKind());
                assertEquals(idx, hit.getHandIndex());
            }

            float drawnX = MahjongTableLayout.drawnTileCenterX(closedCount, true);
            double[] drawnTarget = seatLocalToWorld(tableCx, tableY, tableCz, seat,
                drawnX, tiltedY, tiltedZ);

            MahjongTableLayout.RaycastHit drawnHit = MahjongTableLayout.raycastTableTarget(
                tableCx, tableY, tableCz, seat,
                eyeX, eyeY, eyeZ,
                drawnTarget[0] - eyeX, drawnTarget[1] - eyeY, drawnTarget[2] - eyeZ,
                closedCount, true, false
            );
            assertEquals(MahjongTableLayout.HitKind.DRAWN_TILE, drawnHit.getKind());
            assertEquals(closedCount, drawnHit.getHandIndex());
        }
    }

    @Test
    void testCenterConsoleHitAndSkyMiss() {
        double cx = 0.5, cy = 64.0, cz = 0.5;
        double eyeX = cx, eyeY = cy + MahjongTableLayout.SEATED_EYE_OFFSET_Y, eyeZ = cz + MahjongTableLayout.SEAT_RADIUS;

        MahjongTableLayout.RaycastHit consoleHit = MahjongTableLayout.raycastTableTarget(
            cx, cy, cz, 0,
            eyeX, eyeY, eyeZ,
            cx - eyeX, (cy + MahjongTableLayout.FELT_TOP_Y + 0.01) - eyeY, cz - eyeZ,
            0, false, true
        );
        assertEquals(MahjongTableLayout.HitKind.CENTER_CONSOLE, consoleHit.getKind());

        MahjongTableLayout.RaycastHit skyMiss = MahjongTableLayout.raycastTableTarget(
            cx, cy, cz, 0,
            eyeX, eyeY, eyeZ,
            0.0, 1.0, 0.0,
            13, true, true
        );
        assertFalse(skyMiss.isHit());
    }

    @Test
    void testErgonomicHandSpanAndOppositeDepressionAngles() {
        double eyeY = MahjongTableLayout.SEATED_EYE_OFFSET_Y;
        double eyeZ = MahjongTableLayout.SEAT_RADIUS;
        double handY = MahjongTableLayout.FELT_TOP_Y + MahjongTableLayout.TILE_H * 0.5;
        double handZ = MahjongTableLayout.HAND_Z;

        // 1. 验证本人 14 张立牌水平视角总跨度 <= 72°（避免大幅度甩鼠标）
        double leftX = MahjongTableLayout.closedTileCenterX(0, 13, true) - MahjongTableLayout.TILE_W * 0.5;
        double rightX = MahjongTableLayout.drawnTileCenterX(13, true) + MahjongTableLayout.TILE_W * 0.5;
        double dyHand = handY - eyeY;
        double dzHand = handZ - eyeZ;
        double[] vL = {leftX, dyHand, dzHand};
        double[] vR = {rightX, dyHand, dzHand};
        double lenL = Math.sqrt(vL[0] * vL[0] + vL[1] * vL[1] + vL[2] * vL[2]);
        double lenR = Math.sqrt(vR[0] * vR[0] + vR[1] * vR[1] + vR[2] * vR[2]);
        double dot = vL[0] * vR[0] + vL[1] * vR[1] + vL[2] * vR[2];
        double handSpanDeg = Math.toDegrees(Math.acos(dot / (lenL * lenR)));
        assertTrue(handSpanDeg <= 72.0, "14-tile horizontal span too wide: " + handSpanDeg + " deg");

        // 2. 验证看对家副露区俯角 >= 18°（远处吃碰杠清晰可读）
        double meldX = -0.60;
        double meldY = MahjongTableLayout.FELT_TOP_Y + 0.025;
        double meldZ = -(MahjongTableLayout.HAND_Z - 0.025);
        double distXZ = Math.hypot(meldX, eyeZ - meldZ);
        double meldDepressionDeg = Math.toDegrees(Math.atan2(eyeY - meldY, distXZ));
        assertTrue(meldDepressionDeg >= 18.0, "Opposite meld depression angle too flat: " + meldDepressionDeg + " deg");

        // 3. 验证相对台面高度差落于 0.68..0.73 黄金区间
        double eyeAboveFelt = eyeY - MahjongTableLayout.TABLE_FELT_Y;
        assertTrue(eyeAboveFelt >= 0.68 && eyeAboveFelt <= 0.73, "Eye above felt out of range: " + eyeAboveFelt);
        System.out.printf("[ERGONOMICS] eyeY=%.3f aboveFelt=%.3f handSpanDeg=%.2f oppMeldDepDeg=%.2f%n",
            eyeY, eyeAboveFelt, handSpanDeg, meldDepressionDeg);
    }

    private static double[] seatLocalToWorld(double cx, double cy, double cz, int seat, double lx, double ly, double lz) {
        double wx;
        double wz;
        switch (seat & 3) {
            case 0:
                wx = lx;
                wz = lz;
                break;
            case 1:
                wx = lz;
                wz = -lx;
                break;
            case 2:
                wx = -lx;
                wz = -lz;
                break;
            default:
                wx = -lz;
                wz = lx;
                break;
        }
        return new double[]{cx + wx, cy + ly, cz + wz};
    }
}
