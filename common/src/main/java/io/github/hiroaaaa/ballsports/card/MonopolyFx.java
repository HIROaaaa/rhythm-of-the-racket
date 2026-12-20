package io.github.hiroaaaa.ballsports.card;

/**
 * Pure geometry and particle-count specifications for Monopoly 3D tabletop effects.
 * Coordinates are rotated into world space relative to the card table center and facing.
 */
public final class MonopolyFx {
    public static final int[] SEAT_RGB = {0xEB414D, 0xFFC537, 0x3384EB, 0x1AB589};
    public static final int GOLD_RGB = 0xFFD25A;
    public static final int WOOD_RGB = 0xB87D4B;
    public static final int EMERALD_RGB = 0x38D47C;
    public static final int CRIMSON_RGB = 0xD93832;
    public static final int FATE_RGB = 0x9C6BFF;
    public static final int SMOKE_RGB = 0x9EA6B0;
    public static final int BANKRUPT_RGB = 0xC6CCD4;

    private MonopolyFx() {}

    /** Transforms board-local (lx, ly, lz) into world offsets relative to block bottom-center. */
    public static double[] worldOffset(double lx, double ly, double lz, int facingOffsetX, int facingOffsetZ) {
        double angle = -Math.atan2(facingOffsetX, -facingOffsetZ);
        double sx = lx * BoardMotion.SCALE;
        double sz = lz * BoardMotion.SCALE;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        // Matches MatrixStack RotationAxis.POSITIVE_Y rotation around (0.5, 0, 0.5).
        return new double[]{
                0.5D + sx * cos + sz * sin,
                BoardMotion.SURFACE + (ly - 0.985D),
                0.5D - sx * sin + sz * cos
        };
    }

    public static double[] tileLocal(int tile) {
        return new double[]{BoardMotion.x(tile), 1.03D, BoardMotion.z(tile)};
    }

    public static double[] tokenLocal(Monopoly g, int seat) {
        double px = BoardMotion.x(g.pos[seat]) + (seat % 2 == 0 ? -0.046D : 0.046D);
        double pz = BoardMotion.z(g.pos[seat]) + (seat < 2 ? -0.046D : 0.046D);
        return new double[]{px, 1.12D, pz};
    }

    /** Returns the two tile indices belonging to a standard Monopoly color group (0..7). */
    public static int[] colorGroupTiles(int group) {
        if (group < 0 || group >= 8) return new int[0];
        int[] out = new int[2];
        int n = 0;
        for (int i = 0; i < 32 && n < 2; i++) {
            if (Monopoly.GROUP[i] == group) out[n++] = i;
        }
        return n == 2 ? out : new int[0];
    }

    public static int rentParticleCount(int amountAbs) {
        return amountAbs >= MonopolyAudio.BIG_RENT_THRESHOLD ? 18 : 8;
    }

    /** Computes a point along the elevated arc transferring rent between src and dst. */
    public static double[] arcPoint(double[] src, double[] dst, double t) {
        double u = Math.max(0.0D, Math.min(1.0D, t));
        return new double[]{
                src[0] + (dst[0] - src[0]) * u,
                src[1] + (dst[1] - src[1]) * u + 0.36D * BoardMotion.arc(u),
                src[2] + (dst[2] - src[2]) * u
        };
    }

    public static int seatColor(int seat) {
        return SEAT_RGB[Math.max(0, Math.min(3, seat))];
    }
}
