package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPuckRenderer;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyRinkBuilderItem;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HockeyRinkBuilderLayoutTest {

    @Test
    void scoreboardFacesIceAndAutoBindsInBothOrientations() {
        BlockPos origin = new BlockPos(100, 64, -40);
        boolean[] orientations = new boolean[]{true, false};
        for (int i = 0; i < orientations.length; i++) {
            boolean alongX = orientations[i];
            HockeyRinkSpec spec = HockeyRinkSpec.standard(origin.getX(), origin.getY() + 1.0, origin.getZ(), alongX);
            BlockPos board = HockeyRinkBuilderItem.scoreboardPos(origin, alongX);
            Direction facing = HockeyRinkBuilderItem.scoreboardFacing(alongX);

            // Must be inside HockeyMatchController.nearRink(margin = 4) and rink(margin = 12)
            assertTrue(spec.isInsideRinkOrGoals(board.getX(), board.getY(), board.getZ(), 4.0));
            assertTrue(spec.isInsideRinkOrGoals(board.getX(), board.getY(), board.getZ(), 12.0));

            // Must sit on the center-line sideline board, outside the 34x20 interior ice
            double u = spec.toLocalU(board.getX(), board.getZ());
            double w = spec.toLocalW(board.getX(), board.getZ());
            assertEquals(0.0, u, 1.0e-6);
            assertEquals(10.0, w, 1.0e-6);
            assertEquals(origin.getY() + 3, board.getY());

            // Facing vector must point strictly inward toward the rink center (-w, zero u)
            double fu = spec.vecToLocalU(facing.getOffsetX(), facing.getOffsetZ());
            double fw = spec.vecToLocalW(facing.getOffsetX(), facing.getOffsetZ());
            assertEquals(0.0, fu, 1.0e-6);
            assertEquals(-1.0, fw, 1.0e-6);
        }
    }

    @Test
    void buildSpecEnclosesEntireRinkAndSidelineRefereeWingInAllCardinalDirections() {
        StructureBuilderHelper.Spec spec = HockeyRinkBuilderItem.buildSpec();
        assertTrue(spec.halfWidth >= HockeyRinkBuilderItem.SIDELINE_OUTER_IW);
        assertTrue(spec.maxY >= 5);
        assertTrue(spec.minDepth <= 1);
        assertTrue(spec.maxDepth >= 42);

        Direction[] dirs = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        BlockPos base = new BlockPos(0, 64, 0);
        for (int i = 0; i < dirs.length; i++) {
            Direction forward = dirs[i];
            boolean alongX = forward.getAxis() == Direction.Axis.X;
            BlockPos origin = base.offset(forward, 22);
            BlockPos board = HockeyRinkBuilderItem.scoreboardPos(origin, alongX);
            int dProj = (board.getX() - base.getX()) * forward.getOffsetX()
                    + (board.getZ() - base.getZ()) * forward.getOffsetZ();
            assertTrue(dProj >= spec.minDepth && dProj <= spec.maxDepth);
            Direction right = forward.rotateYClockwise();
            int wProj = (board.getX() - base.getX()) * right.getOffsetX()
                    + (board.getZ() - base.getZ()) * right.getOffsetZ();
            assertTrue(Math.abs(wProj) <= spec.halfWidth);
        }
    }

    @Test
    void playerGatesAreSymmetricAndPhysicsSealsPuckAgainstEscape() {
        BlockPos origin = new BlockPos(20, 64, -10);
        boolean[] orientations = new boolean[]{true, false};
        for (int i = 0; i < orientations.length; i++) {
            boolean alongX = orientations[i];
            HockeyRinkSpec spec = HockeyRinkSpec.standard(origin.getX(), origin.getY() + 1.0, origin.getZ(), alongX);
            BlockPos redGate = HockeyRinkBuilderItem.redGatePos(origin, alongX);
            BlockPos blueGate = HockeyRinkBuilderItem.blueGatePos(origin, alongX);
            assertEquals(HockeyRinkBuilderItem.RED_GATE_IU, spec.toLocalU(redGate.getX(), redGate.getZ()), 1.0e-6);
            assertEquals(HockeyRinkBuilderItem.BLUE_GATE_IU, spec.toLocalU(blueGate.getX(), blueGate.getZ()), 1.0e-6);
            assertEquals(10.0, spec.toLocalW(redGate.getX(), redGate.getZ()), 1.0e-6);
            assertEquals(10.0, spec.toLocalW(blueGate.getX(), blueGate.getZ()), 1.0e-6);
            assertEquals(origin.getY() + 1, redGate.getY());
            assertEquals(origin.getY() + 1, blueGate.getY());

            // Fire a max-speed 54 m/s puck straight at both open gate locations -> must rebound strictly inside |w| <= 10
            double[] gateUs = new double[]{-6.5, 6.5};
            for (int g = 0; g < gateUs.length; g++) {
                HockeyPhysics.PuckState puck = new HockeyPhysics.PuckState();
                puck.setPosition(gateUs[g], spec.puckCenterY, 9.2);
                puck.setVelocity(0.0, 0.0, 54.0);
                List<HockeyPhysics.Event> events = new ArrayList<HockeyPhysics.Event>();
                HockeyPhysics.Scratch scratch = new HockeyPhysics.Scratch();
                boolean hitGateBoard = false;
                for (int t = 0; t < 3; t++) {
                    HockeyPhysics.stepTick(puck, spec, true, events, scratch);
                    assertTrue(Math.abs(puck.w) <= spec.halfWidth - spec.puckRadius + 1.0e-4,
                            "Puck escaped through gate at u=" + gateUs[g] + " w=" + puck.w);
                    for (int e = 0; e < events.size(); e++) {
                        if (events.get(e).kind == HockeyPhysics.EventKind.BOARD_HIT && events.get(e).w > 9.0) {
                            hitGateBoard = true;
                        }
                    }
                }
                assertTrue(hitGateBoard, "Puck must register a sealed board hit at open gate u=" + gateUs[g]);
                assertTrue(puck.vw < 0.0, "Puck must rebound inward off sealed gate boundary");
            }
        }
    }

    @Test
    void puckCylinderSidewallAndCapsHaveOutwardCcwWindingAndWatertightSeams() {
        int segs = HockeyPuckRenderer.segmentCount();
        assertEquals(16, segs);
        for (int i = 0; i < segs; i++) {
            float[][] q = HockeyPuckRenderer.sidewallQuad(i);
            float[] n = HockeyPuckRenderer.sidewallOutwardNormal(i);
            assertEquals(1.0F, Math.hypot(n[0], n[2]), 1.0e-4F);

            // CCW winding normal: (v1 - v0) x (v3 - v0) must align strictly with outward normal
            float e1x = q[1][0] - q[0][0], e1y = q[1][1] - q[0][1], e1z = q[1][2] - q[0][2];
            float e2x = q[3][0] - q[0][0], e2y = q[3][1] - q[0][1], e2z = q[3][2] - q[0][2];
            float cx = e1y * e2z - e1z * e2y;
            float cy = e1z * e2x - e1x * e2z;
            float cz = e1x * e2y - e1y * e2x;
            float dot = cx * n[0] + cy * n[1] + cz * n[2];
            assertTrue(dot > 0.0F, "Sidewall quad " + i + " wound inward (backface-culled): dot=" + dot);

            // Watertight seam between adjacent segments
            float[][] next = HockeyPuckRenderer.sidewallQuad((i + 1) % segs);
            assertEquals(q[3][0], next[0][0], 1.0e-5F);
            assertEquals(q[3][1], next[0][1], 1.0e-5F);
            assertEquals(q[3][2], next[0][2], 1.0e-5F);
            assertEquals(q[2][0], next[1][0], 1.0e-5F);
            assertEquals(q[2][1], next[1][1], 1.0e-5F);
            assertEquals(q[2][2], next[1][2], 1.0e-5F);

            // Top cap (+Y) and bottom cap (-Y) outward CCW checks
            float[][] top = HockeyPuckRenderer.capQuad(i, true);
            float t1x = top[1][0] - top[0][0], t1z = top[1][2] - top[0][2];
            float t2x = top[2][0] - top[0][0], t2z = top[2][2] - top[0][2];
            assertTrue(t1z * t2x - t1x * t2z > 0.0F, "Top cap " + i + " must point +Y");
            float[][] bot = HockeyPuckRenderer.capQuad(i, false);
            float b1x = bot[1][0] - bot[0][0], b1z = bot[1][2] - bot[0][2];
            float b2x = bot[2][0] - bot[0][0], b2z = bot[2][2] - bot[0][2];
            assertTrue(b1z * b2x - b1x * b2z < 0.0F, "Bottom cap " + i + " must point -Y");
        }
    }
}
