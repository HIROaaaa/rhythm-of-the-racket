package io.github.hiroaaaa.ballsports.xiangqi;

import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoardPicking;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMoveEvent;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import java.util.EnumSet;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class XiangqiUiLogicTest {

    @Test
    void xiangqiVfxRoutingCoversAllPresetsWithinParticleBudgets() {
        XiangqiBoard board = new XiangqiBoard();
        board.resetStandard();

        XiangqiVfx.Event cap = XiangqiVfx.route(new XiangqiMoveEvent(
                XiangqiMoveEvent.Type.CAPTURE, EnumSet.of(XiangqiMoveEvent.Type.CAPTURE),
                XiangqiSide.RED, null, 0, 3, 0, 6,
                XiangqiPiece.RED_SOLDIER, XiangqiPiece.BLACK_SOLDIER, false, "move"), board);
        assertEquals(XiangqiVfx.Preset.CAPTURE, cap.preset);
        assertTrue(cap.preset.particleBudget <= XiangqiVfx.MAX_PARTICLES_PER_EVENT);

        XiangqiVfx.Event cannon = XiangqiVfx.route(new XiangqiMoveEvent(
                XiangqiMoveEvent.Type.CANNON_CAPTURE, EnumSet.of(XiangqiMoveEvent.Type.CANNON_CAPTURE, XiangqiMoveEvent.Type.CAPTURE),
                XiangqiSide.RED, null, 1, 2, 1, 9,
                XiangqiPiece.RED_CANNON, XiangqiPiece.BLACK_HORSE, false, "move"), board);
        assertEquals(XiangqiVfx.Preset.CANNON_CAPTURE, cannon.preset);

        XiangqiVfx.Event chk = XiangqiVfx.route(new XiangqiMoveEvent(
                XiangqiMoveEvent.Type.CHECK, EnumSet.of(XiangqiMoveEvent.Type.CHECK),
                XiangqiSide.RED, null, 4, 2, 4, 5,
                XiangqiPiece.RED_CANNON, XiangqiPiece.EMPTY, false, "check"), board);
        assertEquals(XiangqiVfx.Preset.CHECK, chk.preset);
        assertEquals(4, chk.checkCol);
        assertEquals(9, chk.checkRow);

        XiangqiVfx.Event mate = XiangqiVfx.route(new XiangqiMoveEvent(
                XiangqiMoveEvent.Type.CHECKMATE, EnumSet.of(XiangqiMoveEvent.Type.CHECKMATE, XiangqiMoveEvent.Type.WIN),
                XiangqiSide.RED, XiangqiSide.RED, 1, 7, 1, 9,
                XiangqiPiece.RED_CHARIOT, XiangqiPiece.EMPTY, true, "checkmate"), board);
        assertEquals(XiangqiVfx.Preset.CHECKMATE_STALEMATE, mate.preset);

        XiangqiVfx.Event win = XiangqiVfx.route(
                XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.RESIGN, XiangqiSide.BLACK, XiangqiSide.RED, "resign"), board);
        assertEquals(XiangqiVfx.Preset.WIN, win.preset);

        // World coordinates keep symmetry around table center (0.5, 0.982, 0.5) across all 4 facings
        for (Direction facing : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            double[] rPos = XiangqiVfx.boardCellWorldPos(10, 64, 20, facing, 0, 0);
            double[] bPos = XiangqiVfx.boardCellWorldPos(10, 64, 20, facing, 8, 9);
            assertEquals(10.5D, (rPos[0] + bPos[0]) * 0.5D, 1.0E-6D);
            assertEquals(20.5D, (rPos[2] + bPos[2]) * 0.5D, 1.0E-6D);
            assertEquals(64.0D + XiangqiVfx.BOARD_TOP_Y, rPos[1], 1.0E-6D);
        }
    }

    @Test
    void topDownYawRotates180DegreesBetweenRedAndBlackAndClampsCeiling() {
        for (Direction facing : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            float redYaw = TableTopDownMath.xiangqiSeatFacingYaw(facing.getOffsetX(), facing.getOffsetZ(), 0);
            float blackYaw = TableTopDownMath.xiangqiSeatFacingYaw(facing.getOffsetX(), facing.getOffsetZ(), 1);
            float diff = Math.abs(TableTopDownMath.normalizeYaw(blackYaw - redYaw));
            assertEquals(180.0F, diff, 1.0E-3F, "Red and Black top-down yaw must differ by 180 deg for " + facing);

            // Low room ceiling at felt + 2.2 blocks must clamp height safely leaving 0.25 margin
            TableTopDownMath.Pose pose = TableTopDownMath.computeTopDownPose(
                    0.5D, 64.98D, 0.5D, redYaw, TableTopDownMath.XIANGQI_DESIRED_HEIGHT,
                    64.98D + 2.2D, TableTopDownMath.DEFAULT_CEILING_MARGIN,
                    TableTopDownMath.XIANGQI_BASE_PITCH, 0.08D, 0.0D, 0.0D, false);
            assertTrue(pose.y <= 64.98D + 2.2D - TableTopDownMath.DEFAULT_CEILING_MARGIN + 1.0E-5D);
        }
    }

    @Test
    void boardRayPickingMatchesExactIntersectionsInTopDownAndFirstPerson() {
        int tx = 100;
        int ty = 64;
        int tz = -40;
        double fov = 70.0D;
        double w = 1280.0D;
        double h = 720.0D;

        for (Direction facing : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            // Test center cell ray directly from Red and Black top-down camera poses
            for (int seat = 0; seat < 2; seat++) {
                float yaw = TableTopDownMath.xiangqiSeatFacingYaw(facing.getOffsetX(), facing.getOffsetZ(), seat);
                TableTopDownMath.Pose pose = TableTopDownMath.computeTopDownPose(
                        tx + 0.5D, ty + 0.98D, tz + 0.5D, yaw,
                        TableTopDownMath.XIANGQI_DESIRED_HEIGHT, Double.POSITIVE_INFINITY,
                        TableTopDownMath.DEFAULT_CEILING_MARGIN,
                        TableTopDownMath.XIANGQI_BASE_PITCH, 0.08D, 0.0D, 0.0D, false);

                // Project each cell center onto camera screen coordinates and verify pickCell recovers it 1:1
                for (int row = 0; row < XiangqiBoard.ROWS; row++) {
                    for (int col = 0; col < XiangqiBoard.COLS; col++) {
                        double[] wp = XiangqiVfx.boardCellWorldPos(tx, ty, tz, facing, col, row);
                        double wx = wp[0];
                        double wy = ty + XiangqiBoardPicking.PICK_PLANE_Y_OFFSET;
                        double wz = wp[2];

                        double[] screen = projectToScreen(pose.x, pose.y, pose.z, pose.yaw, pose.pitch,
                                fov, w, h, wx, wy, wz);
                        assertNotNull(screen);
                        int[] picked = XiangqiBoardPicking.pickCell(
                                pose.x, pose.y, pose.z, pose.yaw, pose.pitch,
                                fov, w, h, screen[0], screen[1], tx, ty, tz, facing);
                        assertNotNull(picked, "Failed to pick (" + col + "," + row + ") for seat " + seat);
                        assertEquals(col, picked[0]);
                        assertEquals(row, picked[1]);
                    }
                }
            }

            // First-person seated pose looking down at board center (~38 deg pitch)
            float redYaw = TableTopDownMath.xiangqiSeatFacingYaw(facing.getOffsetX(), facing.getOffsetZ(), 0);
            double camX = (tx + 0.5D) - facing.getOffsetX() * 1.28D;
            double camY = ty + 1.85D;
            double camZ = (tz + 0.5D) - facing.getOffsetZ() * 1.28D;
            double[] sample = XiangqiVfx.boardCellWorldPos(tx, ty, tz, facing, 4, 4);
            double[] screen = projectToScreen(camX, camY, camZ, redYaw, 35.0F, fov, w, h,
                    sample[0], ty + XiangqiBoardPicking.PICK_PLANE_Y_OFFSET, sample[2]);
            int[] picked = XiangqiBoardPicking.pickCell(
                    camX, camY, camZ, redYaw, 35.0F, fov, w, h, screen[0], screen[1], tx, ty, tz, facing);
            assertNotNull(picked);
            assertEquals(4, picked[0]);
            assertEquals(4, picked[1]);
        }
    }

    private static double[] projectToScreen(double camX, double camY, double camZ,
                                            float yawDeg, float pitchDeg,
                                            double fovDeg, double w, double h,
                                            double wx, double wy, double wz) {
        double[] fwd = TableTopDownMath.lookDirectionFromYawPitch(yawDeg, pitchDeg);
        double yawRad = Math.toRadians(yawDeg);
        double rx = -Math.cos(yawRad);
        double ry = 0.0D;
        double rz = -Math.sin(yawRad);
        double ux = ry * fwd[2] - rz * fwd[1];
        double uy = rz * fwd[0] - rx * fwd[2];
        double uz = rx * fwd[1] - ry * fwd[0];

        double vx = wx - camX;
        double vy = wy - camY;
        double vz = wz - camZ;
        double depth = vx * fwd[0] + vy * fwd[1] + vz * fwd[2];
        if (depth <= 0.05D) return null;
        double rightCoord = (vx * rx + vy * ry + vz * rz) / depth;
        double upCoord = (vx * ux + vy * uy + vz * uz) / depth;

        double aspect = w / h;
        double tanHalf = Math.tan(Math.toRadians(fovDeg) * 0.5D);
        double ndcX = rightCoord / (tanHalf * aspect);
        double ndcY = upCoord / tanHalf;
        return new double[]{
                (ndcX + 1.0D) * 0.5D * w,
                (1.0D - ndcY) * 0.5D * h
        };
    }
}
