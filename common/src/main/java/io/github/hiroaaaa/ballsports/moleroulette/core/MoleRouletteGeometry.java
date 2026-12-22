package io.github.hiroaaaa.ballsports.moleroulette.core;

/**
 * Shared 3x3 Mole Roulette geometry in north-facing local coordinates centered at the anchor block center (0.5, 0.5).
 *
 * <p>Three holes form a nearly equilateral triangle, each sitting cleanly inside its own outer ring tile:
 * <ul>
 *   <li>Hole 0 (North apex):  (0.00, -1.00) inside part (dx=0, dz=-1)</li>
 *   <li>Hole 1 (South-West):  (-0.88, +0.56) inside part (dx=-1, dz=+1)</li>
 *   <li>Hole 2 (South-East):  (+0.88, +0.56) inside part (dx=+1, dz=+1)</li>
 * </ul>
 * Corner display pillars sit at (-1.00, -1.00) and (+1.00, -1.00) for sides A and B.
 */
public final class MoleRouletteGeometry {
    public static final int HOLE_COUNT = 3;

    public static final double FLOOR_Y = 0.1;
    public static final double CEILING_Y = 2.125;
    public static final double DECK_Y = 2.875;
    public static final double PODIUM_Y = 3.0;
    public static final double PODIUM_RADIUS = 0.52;
    public static final double ARENA_HALF_EXTENT = 1.46;

    public static final double[] HOLE_LOCAL_X = {0.0, -0.88, 0.88};
    public static final double[] HOLE_LOCAL_Z = {-1.00, 0.56, 0.56};
    public static final double HOLE_RADIUS = 0.34;
    public static final double HOLE_PICK_RADIUS = 0.52;

    public static final double PILLAR_A_X = -1.02;
    public static final double PILLAR_A_Z = -1.02;
    public static final double PILLAR_B_X = 1.02;
    public static final double PILLAR_B_Z = -1.02;

    private MoleRouletteGeometry() {
    }

    public static double holeLocalX(int holeIndex) {
        return HOLE_LOCAL_X[Math.max(0, Math.min(HOLE_COUNT - 1, holeIndex))];
    }

    public static double holeLocalZ(int holeIndex) {
        return HOLE_LOCAL_Z[Math.max(0, Math.min(HOLE_COUNT - 1, holeIndex))];
    }

    /**
     * Converts a world offset relative to the center block's center (pos.x + 0.5, pos.z + 0.5)
     * into north-facing local arena space (facing yawDeg: 0=NORTH, 90=EAST, 180=SOUTH, 270=WEST).
     */
    public static double[] worldCenterOffsetToLocal(double dx, double dz, int yawDegrees) {
        int norm = ((yawDegrees % 360) + 360) % 360;
        if (norm == 90) { // EAST: front is +X
            return new double[]{dz, -dx};
        }
        if (norm == 180) { // SOUTH: front is +Z
            return new double[]{-dx, -dz};
        }
        if (norm == 270) { // WEST: front is -X
            return new double[]{-dz, dx};
        }
        return new double[]{dx, dz};
    }

    /**
     * Converts north-facing local arena coordinates (relative to center block center)
     * into world offset relative to center block center.
     */
    public static double[] localToWorldCenterOffset(double lx, double lz, int yawDegrees) {
        int norm = ((yawDegrees % 360) + 360) % 360;
        if (norm == 90) {
            return new double[]{-lz, lx};
        }
        if (norm == 180) {
            return new double[]{-lx, -lz};
        }
        if (norm == 270) {
            return new double[]{lz, -lx};
        }
        return new double[]{lx, lz};
    }

    /**
     * Picks a hole index (0..2) within {@link #HOLE_PICK_RADIUS} of local coords, or -1 if outside.
     */
    public static int pickHoleFromLocal(double lx, double lz) {
        int best = -1;
        double bestDistSq = HOLE_PICK_RADIUS * HOLE_PICK_RADIUS;
        for (int i = 0; i < HOLE_COUNT; i++) {
            double dx = lx - HOLE_LOCAL_X[i];
            double dz = lz - HOLE_LOCAL_Z[i];
            double dSq = dx * dx + dz * dz;
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = i;
            }
        }
        return best;
    }

    /**
     * Returns true when local coords lie on the central raised attacker podium.
     */
    public static boolean isOnCenterPodium(double lx, double lz) {
        return lx * lx + lz * lz <= PODIUM_RADIUS * PODIUM_RADIUS;
    }

    /**
     * Returns the nearest hole (0..2) if local coords fall on the outer ring (not on podium).
     */
    public static int nearestHoleInArena(double lx, double lz) {
        if (Math.abs(lx) > ARENA_HALF_EXTENT || Math.abs(lz) > ARENA_HALF_EXTENT) {
            return -1;
        }
        int best = -1;
        double bestDistSq = Double.MAX_VALUE;
        for (int i = 0; i < HOLE_COUNT; i++) {
            double dx = lx - HOLE_LOCAL_X[i];
            double dz = lz - HOLE_LOCAL_Z[i];
            double dSq = dx * dx + dz * dz;
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = i;
            }
        }
        return best;
    }

    /**
     * Facing yaw angle (degrees) for a player standing at the center looking toward holeIndex.
     */
    public static float yawToFaceHole(int holeIndex, int arenaYawDegrees) {
        double[] w = localToWorldCenterOffset(holeLocalX(holeIndex), holeLocalZ(holeIndex), arenaYawDegrees);
        return (float) (Math.atan2(-w[0], w[1]) * (180.0 / Math.PI));
    }
}
