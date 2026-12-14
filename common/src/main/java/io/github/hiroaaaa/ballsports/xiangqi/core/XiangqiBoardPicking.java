package io.github.hiroaaaa.ballsports.xiangqi.core;

import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import net.minecraft.util.math.Direction;

/**
 * Pure camera-ray to 9x10 chessboard plane intersection math supporting both
 * default first-person seated posture and rotated Red/Black U-key top-down views.
 */
public final class XiangqiBoardPicking {

    public static final double PICK_PLANE_Y_OFFSET = 0.996D;
    public static final double PICK_MARGIN_CELLS = 0.48D;

    private XiangqiBoardPicking() {
    }

    /**
     * Intersects a screen-space cursor ray against the chessboard plane and returns
     * {@code int[]{col, row}} in {@code [0..8] x [0..9]}, or {@code null} when off-board.
     */
    public static int[] pickCell(double camX,
                                 double camY,
                                 double camZ,
                                 float camYawDeg,
                                 float camPitchDeg,
                                 double verticalFovDeg,
                                 double screenW,
                                 double screenH,
                                 double mouseX,
                                 double mouseY,
                                 int tableX,
                                 int tableY,
                                 int tableZ,
                                 Direction tableFacing) {
        if (screenW <= 1.0D || screenH <= 1.0D || verticalFovDeg <= 1.0D || verticalFovDeg >= 175.0D) {
            return null;
        }
        double ndcX = (mouseX / screenW) * 2.0D - 1.0D;
        double ndcY = 1.0D - (mouseY / screenH) * 2.0D;
        double aspect = screenW / screenH;
        double tanHalfFov = Math.tan(Math.toRadians(verticalFovDeg) * 0.5D);

        double[] fwd = TableTopDownMath.lookDirectionFromYawPitch(camYawDeg, camPitchDeg);
        double yawRad = Math.toRadians(camYawDeg);
        double rx = -Math.cos(yawRad);
        double ry = 0.0D;
        double rz = -Math.sin(yawRad);

        // camUp = right x forward
        double ux = ry * fwd[2] - rz * fwd[1];
        double uy = rz * fwd[0] - rx * fwd[2];
        double uz = rx * fwd[1] - ry * fwd[0];

        double sx = ndcX * tanHalfFov * aspect;
        double sy = ndcY * tanHalfFov;
        double dx = fwd[0] + rx * sx + ux * sy;
        double dy = fwd[1] + ry * sx + uy * sy;
        double dz = fwd[2] + rz * sx + uz * sy;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-6D) {
            return null;
        }
        dx /= len;
        dy /= len;
        dz /= len;

        if (dy >= -1.0E-4D) {
            return null;
        }
        double planeY = tableY + PICK_PLANE_Y_OFFSET;
        double t = (planeY - camY) / dy;
        if (t <= 0.0D || t > 16.0D) {
            return null;
        }

        double hitX = camX + dx * t;
        double hitZ = camZ + dz * t;
        return worldHitToCell(hitX, hitZ, tableX, tableZ, tableFacing);
    }

    public static int[] worldHitToCell(double hitX,
                                       double hitZ,
                                       int tableX,
                                       int tableZ,
                                       Direction tableFacing) {
        Direction front = tableFacing == null ? Direction.SOUTH : tableFacing;
        double ox = hitX - (tableX + 0.5D);
        double oz = hitZ - (tableZ + 0.5D);

        double cosTheta = -front.getOffsetZ();
        double sinTheta = -front.getOffsetX();
        double lx = ox * cosTheta - oz * sinTheta;
        double lz = ox * sinTheta + oz * cosTheta;

        double colF = lx / XiangqiVfx.CELL_STEP_X + 4.0D;
        double rowF = 4.5D - lz / XiangqiVfx.CELL_STEP_Z;
        if (colF < -PICK_MARGIN_CELLS || colF > 8.0D + PICK_MARGIN_CELLS
                || rowF < -PICK_MARGIN_CELLS || rowF > 9.0D + PICK_MARGIN_CELLS) {
            return null;
        }
        int col = Math.max(0, Math.min(8, (int) Math.round(colF)));
        int row = Math.max(0, Math.min(9, (int) Math.round(rowF)));
        return new int[]{col, row};
    }
}
