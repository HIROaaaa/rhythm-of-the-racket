package io.github.hiroaaaa.ballsports.sport.badminton.physics;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonNetCrossing.*;
import static io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonNetCrossing.Result.*;

class BadmintonNetCrossingTest {
    @Test void bothAxesAndSides() {
        for (boolean x : new boolean[]{false, true}) for (int h : new int[]{-1, 1}) {
            double a = x ? h : 0, b = x ? 0 : h;
            assertEquals(UNDER, sweep(x, 64, a, 64.3, b, -3*a, 65.5, -3*b));
            assertEquals(MESH, sweep(x, 64, 8*a, 64.75, 8*b, -8*a, 64.75, -8*b));
            assertEquals(OVER, sweep(x, 64, a, 65.8, b, -a, 65.8, -b));
            assertEquals(-h, winner(h, true, false, true));
            assertEquals(-h, winner(h, true, true, true));
            assertEquals(-h, winner(h, false, false, true));
            assertEquals(h, winner(h, false, true, true));
            assertEquals(-h, winner(h, false, true, false));
        }
    }

    @Test void serveAndRallyUseTheSameNetGate() {
        for (boolean x : new boolean[]{false, true}) for (int h : new int[]{-1, 1}) {
            BadmintonCourtGeometry.CourtSpec court = new BadmintonCourtGeometry.CourtSpec(
                    null, net.minecraft.util.math.Vec3d.ZERO, x);
            net.minecraft.util.math.Vec3d drop = court.uAxis().multiply(-6 * h);
            for (boolean doubles : new boolean[]{false, true}) {
                boolean serve = BadmintonCourtGeometry.judgeServeLanding(court, drop, h, true, doubles, 0).inBounds;
                boolean rally = court.isInBounds(drop, doubles, 0) && court.sideSignOf(drop) == -h;
                for (boolean valid : new boolean[]{serve, rally}) {
                    assertTrue(valid);
                    assertEquals(-h, winner(h, true, false, valid));
                    assertEquals(-h, winner(h, false, false, valid));
                    assertEquals(h, winner(h, false, true, valid));
                }
            }
        }
    }

    @Test void tapeRollAndNoCrossing() {
        assertEquals(OVER, sweep(true, 0, -0.2, 1.8, 0, 0, 1.8, 0));
        assertEquals(OVER, sweep(true, 0, 0, 1.8, 0, 0.2, 1.65, 0));
        assertEquals(NONE, sweep(true, 0, 0, 1, 2, 0, 1, 3));
        assertEquals(NONE, sweep(true, 0, 1, 1, 0, 2, 1, 0));
        assertEquals(NONE, sweep(true, 0, -1, 1, 8, 3, 1, 4));
        assertEquals(MESH, sweep(true, 0, -1, 1, 8, 3, 1, 2));
    }
}
