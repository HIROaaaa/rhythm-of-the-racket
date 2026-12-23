package io.github.hiroaaaa.ballsports.moleroulette.core;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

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
    public static final class HudLayout {
        public final float scale;
        public final int width, stripY, discardY, bottom;
        public HudLayout(int w, int h) {
            scale = Math.min(1F, Math.min(w / 510F, (h - 84) / 76F));
            width = (int)(w / scale);
            int cursorY = 4;
            cursorY += 14 + 3;
            stripY = cursorY;
            cursorY += 20 + 3;
            discardY = cursorY;
            bottom = cursorY + 28;
        }
    }

    public static double[] hero(int hole, int facing) {
        double[] h = holeOffset(hole, facing);
        double side = hole == 1 ? -1 : 1;
        return new double[]{-.85*h[0]-3.5*h[1]*side, 1.85, -.85*h[1]+3.5*h[0]*side};
    }

    public static float headPitch(boolean attacker, boolean foxHit, boolean landed, float t) {
        if (landed) return 0;
        if (attacker) return t < EMERGE ? .77F : -.12F;
        return foxHit ? -.65F + .18F*(float)Math.sin(t) : -.18F;
    }

    public static float hammerReach(float tick) {
        return hammerReach(tick, false);
    }

    /** Anticipation hold [HIT_HIT..HIT_SNAP], 3-tick snap slam [HIT_SNAP..IMPACT], hitstop lock, crisp rebound. */
    public static float hammerReach(float tick, boolean heavy) {
        if (tick <= HIT_SNAP) return 0.0F;
        if (tick < IMPACT) {
            float u = (tick - HIT_SNAP) / (IMPACT - HIT_SNAP);
            return u * u * u;
        }
        int end = hitstopEnd(heavy);
        if (tick <= end) return 1.0F;
        float release = Math.min(1.0F, Math.max(0.0F, (tick - end) / 6.0F));
        return 1.0F - release * release;
    }

    public static double[] holeOffset(int hole, int yaw) {
        return localToWorldCenterOffset(holeLocalX(hole), holeLocalZ(hole), yaw);
    }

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

    public static final double PODIUM = PODIUM_Y+.01, HEAD = DECK_Y+.59, CHEST = PODIUM+1.04;
    /** Real Wine Fox tail-pull calibration (geckolib:winefox scale=0.65, MTail pivot=0.89 blocks above feet). */
    public static final double FOX_MODEL_HIPS_Y = 0.89;
    public static final double FOX_PEEK_Y = DECK_Y - 1.12;
    public static final double FOX_SPIN_RADIUS = 1.32;
    public static final double FOX_SPIN_HIPS_Y = DECK_Y + 1.14;
    public static final double FOX_SPIN_ENTITY_Y = FOX_SPIN_HIPS_Y - FOX_MODEL_HIPS_Y;

    private static double[] direction(int hole, int facing) {
        double[] h = holeOffset(hole,facing);
        double len = Math.hypot(h[0],h[1]);
        return new double[]{h[0]/len,h[1]/len};
    }

    /** Attacker facing yaw (deg) during the real-tail windmill spin (starts facing hole, accelerates 450 deg). */
    public static float spinYaw(int hole, int facing, double t) {
        return yawToFaceHole(hole, facing) + spinAngle(t);
    }

    /** Unit tangential velocity direction when the fox is flung at FLING (450 deg = +90 deg past start). */
    public static double[] spinTangent(int hole, int facing) {
        double theta = Math.toRadians(spinYaw(hole, facing, FLING));
        // Orbit position is (-sin(theta), cos(theta)); derivative w.r.t. theta is (-cos(theta), -sin(theta)).
        return new double[]{-Math.cos(theta), -Math.sin(theta)};
    }

    /** Fox entity position during tail peek, tugs, pull-out, and windmill orbit (t in [0, FLING]). */
    public static double[] foxPullPos(int hole, int facing, double t) {
        double[] h = holeOffset(hole, facing);
        if (t < POP) {
            return new double[]{h[0], FOX_PEEK_Y + tugLift(t), h[1]};
        }
        double startTheta = Math.toRadians(yawToFaceHole(hole, facing));
        double startOrbitX = -FOX_SPIN_RADIUS * Math.sin(startTheta);
        double startOrbitZ = FOX_SPIN_RADIUS * Math.cos(startTheta);
        if (t < SPIN) {
            float u = progress(t, POP, SPIN);
            float e = u * u * (3.0F - 2.0F * u);
            double fromY = FOX_PEEK_Y + 0.18;
            return new double[]{
                    h[0] + (startOrbitX - h[0]) * e,
                    fromY + (FOX_SPIN_ENTITY_Y - fromY) * e + 0.35 * Math.sin(Math.PI * u),
                    h[1] + (startOrbitZ - h[1]) * e
            };
        }
        double theta = Math.toRadians(spinYaw(hole, facing, Math.min(t, FLING)));
        return new double[]{
                -FOX_SPIN_RADIUS * Math.sin(theta),
                FOX_SPIN_ENTITY_Y,
                FOX_SPIN_RADIUS * Math.cos(theta)
        };
    }

    public static double[] step(int target, int facing, boolean pull, double t) {
        double[] v = direction(target,facing);
        if (pull) {
            double forward = 0.48 * progress(t, 4, GRAB) * (1.0 - progress(t, POP, SPIN));
            double recoil = -0.14 * tug(t) * (1.0 - progress(t, POP, SPIN));
            double reach = Math.max(0.0, forward + recoil);
            return new double[]{reach * v[0], PODIUM, reach * v[1]};
        }
        double reach = .46*progress(t,4,WINDUP)*(1-progress(t,RELEASE,COUNTER));
        return new double[]{reach*v[0],PODIUM,reach*v[1]};
    }

    /** Strike face travels from the right shoulder to the shaft center or its near wooden rim. */
    public static double[] hammer(int target, int facing, boolean hit, boolean doll, float t) {
        return hammer(target, facing, hit, doll, false, t);
    }

    public static double[] hammer(int target, int facing, boolean hit, boolean doll, boolean heavy, float t) {
        double[] v = direction(target,facing), h = holeOffset(target,facing);
        double[] foot = step(target,facing,false,t);
        double u = hammerReach(t, heavy), side = .29*(1-u), rim = hit ? 0 : .38;
        int end = hitstopEnd(heavy);
        double raise = progress(t, 0, HIT_HOLD);
        double liftAmp = heavy ? 1.42 : 1.18;
        double up = liftAmp * raise * (1 - progress(t, end, end + 6));
        double forward = .59 - (heavy ? .66 : .52) * raise;
        double y = hit ? (doll ? DECK_Y+.56 : HEAD) : DECK_Y+.05;
        return new double[]{(foot[0]+forward*v[0])*(1-u)-v[1]*side+(h[0]-rim*v[0])*u,
                (PODIUM+1.26+up)*(1-u)+y*u,
                (foot[2]+forward*v[1])*(1-u)+v[0]*side+(h[1]-rim*v[1])*u};
    }

    public static double[] peek(int hole, int facing, double height, boolean pull, boolean doll, double t) {
        if (pull) {
            return foxPullPos(hole, facing, t);
        }
        double[] h = holeOffset(hole,facing);
        double rise = progress(t,6,WINDUP), sink = progress(t,SINK,HIT_END);
        double flinch = .17*Math.sin(Math.PI*progress(t,RELEASE,RELEASE+9));
        double y = FLOOR_Y+(HEAD-height-FLOOR_Y)*rise*(1-sink)-flinch;
        return new double[]{h[0],doll ? FLOOR_Y : y,h[1]};
    }

    public static double[] counterPosition(int hole, int strike, int yaw, AnimationVariant variant, double tick) {
        boolean fox = variant.isWineFoxSpecial(), bonk = variant == AnimationVariant.MAID_BONK;
        double[] h = holeOffset(hole,yaw), v = direction(bonk ? strike : hole,yaw);
        double u = progress(tick,EMERGE,COUNTER), land = progress(tick,LAUNCH,LAND);
        double arc = (bonk ? .84 : .18)*Math.sin(Math.PI*u);
        double reach = bonk ? -.65 : fox ? 1.02 : .75;
        double x = h[0]*(1-u)+reach*v[0]*u-v[1]*arc;
        double z = h[1]*(1-u)+reach*v[1]*u+v[0]*arc;
        double y = FLOOR_Y+(PODIUM-FLOOR_Y)*progress(tick,IMPACT,EMERGE)
                + (bonk ? .13 : fox ? .25 : .29)*u+(bonk ? 1.2 : 3.8)*u*(1-u);
        return new double[]{x*(1-land),y*(1-land)+PODIUM*land,z*(1-land)};
    }

    public static double[] counterContact(int hole, int strike, int yaw, AnimationVariant variant, double tick) {
        boolean bonk = variant == AnimationVariant.MAID_BONK;
        double[] p = counterPosition(hole,strike,yaw,variant,tick), v = direction(bonk ? strike : hole,yaw);
        double distance = bonk ? .51 : variant.isWineFoxSpecial() ? -1.02 : -.75;
        return new double[]{p[0]+v[0]*distance,p[1]+(bonk ? 1.43 : variant.isWineFoxSpecial() ? .79 : .75),
                p[2]+v[1]*distance};
    }

    public static double roleHeight(MolePhase phase, int attacker, int side) {
        if (!phase.isHiderConcealed()) throw new IllegalArgumentException();
        return attacker == side ? PODIUM_Y : FLOOR_Y;
    }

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
    public static int pickRay(double x, double y, double z, double dx, double dy, double dz, int yaw, boolean below) {
        if (below ? dy <= 0 : dy >= 0) return -1;
        double distance = ((below ? CEILING_Y : DECK_Y) - y) / dy;
        if (distance < 0 || distance > 6) return -1;
        double[] local = worldCenterOffsetToLocal(x + dx * distance, z + dz * distance, yaw);
        return pickHoleFromLocal(local[0], local[1]);
    }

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
        double[] w = holeOffset(holeIndex, arenaYawDegrees);
        return (float) (Math.atan2(-w[0], w[1]) * (180.0 / Math.PI));
    }
}
