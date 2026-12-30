package io.github.hiroaaaa.ballsports.whacamole.core;

/**
 * Shared 3x3 hole coordinates in block-local model space (north-facing base model).
 * Deck surface sits at y = 9.4 / 16 = 0.5875 blocks.
 * Holes are centered at x = {3.6, 8.0, 12.4}/16, z = {3.6, 7.25, 10.9}/16.
 */
public final class WhacAMoleGeometry {
    public static final double DECK_Y = 9.4 / 16.0;
    public static final double[] HOLE_LOCAL_X = {3.6 / 16.0, 8.0 / 16.0, 12.4 / 16.0};
    public static final double[] HOLE_LOCAL_Z = {3.6 / 16.0, 7.25 / 16.0, 10.9 / 16.0};
    public static final double HOLE_PICK_RADIUS = 0.145;
    public static final double HOLE_RING_RADIUS = 0.112;

    private WhacAMoleGeometry() {
    }

    public static double holeLocalX(int holeIndex) {
        return HOLE_LOCAL_X[holeIndex % 3];
    }

    public static double holeLocalZ(int holeIndex) {
        return HOLE_LOCAL_Z[holeIndex / 3];
    }

    /**
     * Converts a hit offset relative to block origin (0..1, 0..1) into north-facing model space.
     * rotationSteps matches blockstate Y rotation (0=north, 90=east, 180=south, 270=west).
     */
    public static double[] worldOffsetToLocal(double dx, double dz, int yawDegrees) {
        double cx = dx - 0.5;
        double cz = dz - 0.5;
        double lx;
        double lz;
        int norm = ((yawDegrees % 360) + 360) % 360;
        if (norm == 90) { // EAST: front is +X
            lx = cz;
            lz = -cx;
        } else if (norm == 180) { // SOUTH: front is +Z
            lx = -cx;
            lz = -cz;
        } else if (norm == 270) { // WEST: front is -X
            lx = -cz;
            lz = cx;
        } else { // NORTH: front is -Z
            lx = cx;
            lz = cz;
        }
        return new double[]{lx + 0.5, lz + 0.5};
    }

    /**
     * Converts north-facing model coordinates (0..1, 0..1) into world block-origin offsets.
     */
    public static double[] localToWorldOffset(double lx, double lz, int yawDegrees) {
        double cx = lx - 0.5;
        double cz = lz - 0.5;
        double dx;
        double dz;
        int norm = ((yawDegrees % 360) + 360) % 360;
        if (norm == 90) {
            dx = -cz;
            dz = cx;
        } else if (norm == 180) {
            dx = -cx;
            dz = -cz;
        } else if (norm == 270) {
            dx = cz;
            dz = -cx;
        } else {
            dx = cx;
            dz = cz;
        }
        return new double[]{dx + 0.5, dz + 0.5};
    }

    /**
     * Picks the nearest hole index (0..8) from north-facing model coords, or -1 if outside the deck.
     */
    public static int pickHoleFromLocal(double localX, double localZ) {
        int best = -1;
        double bestDistSq = HOLE_PICK_RADIUS * HOLE_PICK_RADIUS;
        for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
            double dx = localX - holeLocalX(i);
            double dz = localZ - holeLocalZ(i);
            double dSq = dx * dx + dz * dz;
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = i;
            }
        }
        return best;
    }

    /**
     * Picks the nearest hole even if slightly outside rim (used as fallback when right-clicking deck).
     */
    public static int nearestHoleInDeck(double localX, double localZ) {
        if (localX < 0.04 || localX > 0.96 || localZ < 0.06 || localZ > 0.86) {
            return -1;
        }
        int best = -1;
        double bestDistSq = Double.MAX_VALUE;
        for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
            double dx = localX - holeLocalX(i);
            double dz = localZ - holeLocalZ(i);
            double dSq = dx * dx + dz * dz;
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = i;
            }
        }
        return best;
    }
}
