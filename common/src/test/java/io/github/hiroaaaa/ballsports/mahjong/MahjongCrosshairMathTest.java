package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout.MeldGroup;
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

        // 3. 验证相对台面高度差落于 0.68..0.73 黄金区间，且坐姿基准严格下沉 -0.020F 贴合坐垫（零悬空）
        double eyeAboveFelt = eyeY - MahjongTableLayout.TABLE_FELT_Y;
        assertTrue(eyeAboveFelt >= 0.68 && eyeAboveFelt <= 0.73, "Eye above felt out of range: " + eyeAboveFelt);
        assertEquals(MahjongTableLayout.CHAIR_SEAT_Y - 0.020F, MahjongTableLayout.SEAT_ENTITY_OFFSET_Y, 1.0E-5F);
        System.out.printf("[ERGONOMICS] eyeY=%.3f aboveFelt=%.3f handSpanDeg=%.2f oppMeldDepDeg=%.2f%n",
            eyeY, eyeAboveFelt, handSpanDeg, meldDepressionDeg);
    }

    @Test
    void testMeldsRimProximityZeroOverlapAndShiftedHandRaycast() {
        double tableCx = 4.5;
        double tableY = 64.0;
        double tableCz = -8.5;

        // 站立倾斜手牌在局部 Z 方向的包络区间（绕 bottomPivot HAND_Z 向 +Z 倾角 -20°）
        double alpha = Math.toRadians(Math.abs(MahjongTableLayout.HAND_TILT_DEG));
        double handZMin = MahjongTableLayout.HAND_Z - MahjongTableLayout.TILE_D * 0.5 * Math.cos(alpha);
        double handZMax = MahjongTableLayout.HAND_Z
            + MahjongTableLayout.TILE_H * Math.sin(alpha)
            + MahjongTableLayout.TILE_D * 0.5 * Math.cos(alpha);

        for (int n = 1; n <= 4; n++) {
            MeldGroup[] kongs = new MeldGroup[n];
            java.util.Arrays.fill(kongs, new MeldGroup(MeldType.MIN_GANG, 0, 2, 0));
            int closedCount = 13 - kongs.length * 3;
            boolean hasDrawn = true;
            MahjongTableLayout.MeldLayoutResult layout = MahjongTableLayout.computeMeldLayout(kongs);
            float shiftX = MahjongTableLayout.computeHandShiftX(closedCount, hasDrawn, layout);

            assertEquals(kongs.length * 4, layout.getTiles().size());
            double handMinX = MahjongTableLayout.closedTileCenterX(0, closedCount, hasDrawn, shiftX) - MahjongTableLayout.TILE_W * 0.5;
            double handMaxX = MahjongTableLayout.drawnTileCenterX(closedCount, true, shiftX) + MahjongTableLayout.TILE_W * 0.5;

            for (MahjongTableLayout.MeldTilePlacement mp : layout.getTiles()) {
                double mMinX = mp.getCenterX() - mp.getSizeX() * 0.5;
                double mMaxX = mp.getCenterX() + mp.getSizeX() * 0.5;
                double mMinZ = mp.getCenterZ() - mp.getSizeZ() * 0.5;
                double mMaxZ = mp.getCenterZ() + mp.getSizeZ() * 0.5;

                // 严格处于绒布区域且紧贴内木框边缘（距 INNER_WOOD_EDGE <= 0.015F）
                assertTrue(mMaxX <= MahjongTableLayout.INNER_WOOD_EDGE + 1.0E-4, "Meld exceeded inner right rim");
                assertTrue(mMaxZ <= MahjongTableLayout.INNER_WOOD_EDGE + 1.0E-4, "Meld exceeded inner front rim");
                if (!mp.isCornerWrapped()) {
                    double frontRimGap = MahjongTableLayout.INNER_WOOD_EDGE - mMaxZ;
                    assertTrue(frontRimGap >= 0.008 && frontRimGap <= 0.015,
                        "Front meld rim gap out of spec: " + frontRimGap);
                } else {
                    double rightRimGap = MahjongTableLayout.INNER_WOOD_EDGE - mMaxX;
                    assertTrue(rightRimGap >= 0.008 && rightRimGap <= 0.015,
                        "Wrapped meld rim gap out of spec: " + rightRimGap);
                }

                // 验证手牌（含摸牌）与副露 AABB 在 XZ 平面 100% 零相交，且至少保留 0.045F 安全间隙
                boolean overlapX = handMaxX > mMinX - 0.045 && handMinX < mMaxX + 0.045;
                boolean overlapZ = handZMax > mMinZ && handZMin < mMaxZ;
                assertFalse(overlapX && overlapZ,
                    "Hand and meld overlapped or lacked 0.045F clearance for meldCount=" + kongs.length);
            }

            // 验证偏移后的所有手牌槽位与摸牌依然被准心 OBB 精确命中
            for (int seat = 0; seat < 4; seat++) {
                double eyeX = tableCx;
                double eyeY = tableY + MahjongTableLayout.SEATED_EYE_OFFSET_Y;
                double eyeZ = tableCz;
                double r = MahjongTableLayout.SEAT_RADIUS;
                if (seat == 0) eyeZ += r;
                else if (seat == 1) eyeX += r;
                else if (seat == 2) eyeZ -= r;
                else eyeX -= r;

                double tiltA = Math.toRadians(MahjongTableLayout.HAND_TILT_DEG);
                double midLocalY = MahjongTableLayout.TILE_H * 0.5;
                double tiltedY = MahjongTableLayout.FELT_TOP_Y + 0.004 + midLocalY * Math.cos(tiltA);
                double tiltedZ = MahjongTableLayout.HAND_Z + midLocalY * Math.sin(tiltA);

                for (int i = 0; i < closedCount; i++) {
                    float lx = MahjongTableLayout.closedTileCenterX(i, closedCount, true, shiftX);
                    double[] target = seatLocalToWorld(tableCx, tableY, tableCz, seat, lx, tiltedY, tiltedZ);
                    MahjongTableLayout.RaycastHit hit = MahjongTableLayout.raycastTableTarget(
                        tableCx, tableY, tableCz, seat,
                        eyeX, eyeY, eyeZ,
                        target[0] - eyeX, target[1] - eyeY, target[2] - eyeZ,
                        closedCount, true, shiftX, false
                    );
                    assertEquals(MahjongTableLayout.HitKind.CLOSED_TILE, hit.getKind());
                    assertEquals(i, hit.getHandIndex());
                }

                float dx = MahjongTableLayout.drawnTileCenterX(closedCount, true, shiftX);
                double[] drawnTarget = seatLocalToWorld(tableCx, tableY, tableCz, seat, dx, tiltedY, tiltedZ);
                MahjongTableLayout.RaycastHit dHit = MahjongTableLayout.raycastTableTarget(
                    tableCx, tableY, tableCz, seat,
                    eyeX, eyeY, eyeZ,
                    drawnTarget[0] - eyeX, drawnTarget[1] - eyeY, drawnTarget[2] - eyeZ,
                    closedCount, true, shiftX, false
                );
                assertEquals(MahjongTableLayout.HitKind.DRAWN_TILE, dHit.getKind());
                assertEquals(closedCount, dHit.getHandIndex());
            }
        }
    }

    @Test
    void testViewerFacingTextAngleAndPartSeatMapping() {
        assertEquals(0.0F,
            io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer.computeViewerFacingAngleDeg(0, 0.5, 0.5, 0.0, 0.0), 0.01F);
        assertEquals(90.0F,
            io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer.computeViewerFacingAngleDeg(1, 0.5, 0.5, 0.0, 0.0), 0.01F);
        assertEquals(180.0F,
            io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer.computeViewerFacingAngleDeg(2, 0.5, 0.5, 0.0, 0.0), 0.01F);
        assertEquals(270.0F,
            io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer.computeViewerFacingAngleDeg(3, 0.5, 0.5, 0.0, 0.0), 0.01F);

        assertEquals(0.0F,
            io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer.computeViewerFacingAngleDeg(-1, 0.5, 0.5, 0.5, 2.5), 0.01F);
        assertEquals(90.0F,
            io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer.computeViewerFacingAngleDeg(-1, 0.5, 0.5, 2.5, 0.5), 0.01F);
        assertEquals(180.0F,
            io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer.computeViewerFacingAngleDeg(-1, 0.5, 0.5, 0.5, -1.5), 0.01F);
        assertEquals(-90.0F,
            io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer.computeViewerFacingAngleDeg(-1, 0.5, 0.5, -1.5, 0.5), 0.01F);

        assertEquals(0, io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock.seatForOffset(1, 2));
        assertEquals(1, io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock.seatForOffset(2, 1));
        assertEquals(2, io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock.seatForOffset(1, 0));
        assertEquals(3, io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock.seatForOffset(0, 1));
        assertEquals(-1, io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock.seatForOffset(0, 0));
        assertEquals(-1, io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock.seatForOffset(2, 2));
        assertEquals(-1, io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock.seatForOffset(1, 1));
    }

    @Test
    void testDealerBadgeAndSeatLabelsHaveZeroOverlapWithAll24RiverTiles() {
        float tileMaxHalf = Math.max(MahjongTableLayout.TILE_W * 0.985F, MahjongTableLayout.TILE_H * 0.94F) * 0.5F;
        float badgeHalf = MahjongTableLayout.DEALER_BADGE_SIZE * 0.5F;
        float labelRadius = MahjongTableLayout.SEAT_LABEL_BOUND_RADIUS;
        float tenpaiHalfW = MahjongTableLayout.TENPAI_BAR_W * 0.5F;
        float tenpaiHalfD = MahjongTableLayout.TENPAI_BAR_D * 0.5F;

        float[] badgeXZ = new float[2];
        float[] labelXZ = new float[2];
        float[] tenpaiXZ = new float[2];
        float[] riverXZ = new float[2];

        for (int markerSeat = 0; markerSeat < 4; markerSeat++) {
            MahjongTableLayout.seatLocalToWorldXZ(
                markerSeat, MahjongTableLayout.DEALER_BADGE_LOCAL_X, MahjongTableLayout.DEALER_BADGE_LOCAL_Z, badgeXZ);
            MahjongTableLayout.seatLocalToWorldXZ(
                markerSeat, MahjongTableLayout.SEAT_LABEL_LOCAL_X, MahjongTableLayout.SEAT_LABEL_LOCAL_Z, labelXZ);
            MahjongTableLayout.seatLocalToWorldXZ(
                markerSeat, MahjongTableLayout.TENPAI_BAR_LOCAL_X, MahjongTableLayout.TENPAI_BAR_LOCAL_Z, tenpaiXZ);

            double labelToBadgeDist = Math.hypot(labelXZ[0] - badgeXZ[0], labelXZ[1] - badgeXZ[1]);
            assertTrue(labelToBadgeDist > labelRadius + badgeHalf,
                "Seat label and dealer badge must stay separated for seat " + markerSeat);

            for (int riverSeat = 0; riverSeat < 4; riverSeat++) {
                for (int idx = 0; idx < 24; idx++) {
                    float rx = MahjongTableLayout.riverTileCenterX(idx);
                    float rz = MahjongTableLayout.riverTileCenterZ(idx);
                    MahjongTableLayout.seatLocalToWorldXZ(riverSeat, rx, rz, riverXZ);

                    boolean badgeOverlap = Math.abs(badgeXZ[0] - riverXZ[0]) < (badgeHalf + tileMaxHalf + 0.015F)
                        && Math.abs(badgeXZ[1] - riverXZ[1]) < (badgeHalf + tileMaxHalf + 0.015F);
                    assertFalse(badgeOverlap,
                        "Dealer badge seat " + markerSeat + " overlaps river seat " + riverSeat + " tile " + idx);

                    boolean labelOverlap = Math.abs(labelXZ[0] - riverXZ[0]) < (labelRadius + tileMaxHalf + 0.035F)
                        && Math.abs(labelXZ[1] - riverXZ[1]) < (labelRadius + tileMaxHalf + 0.035F);
                    assertFalse(labelOverlap,
                        "Seat status label " + markerSeat + " overlaps river seat " + riverSeat + " tile " + idx);

                    float thX = (markerSeat % 2 == 0) ? tenpaiHalfW : tenpaiHalfD;
                    float thZ = (markerSeat % 2 == 0) ? tenpaiHalfD : tenpaiHalfW;
                    boolean tenpaiOverlap = Math.abs(tenpaiXZ[0] - riverXZ[0]) < (thX + tileMaxHalf + 0.010F)
                        && Math.abs(tenpaiXZ[1] - riverXZ[1]) < (thZ + tileMaxHalf + 0.010F);
                    assertFalse(tenpaiOverlap,
                        "Tenpai bar " + markerSeat + " overlaps river seat " + riverSeat + " tile " + idx);
                }
            }
        }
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
