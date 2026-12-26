package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.List;

/**
 * Local world-block collision engine for unbound off-field soccer balls (pure Java 8, zero MC imports).
 * Operates strictly in world-space coordinates via BallState (u = x, y = yCenter, w = z) and queries
 * only the minimal swept AABB covering the current tick trajectory.
 */
public final class SoccerFreeBallCollision {
    public static final double SWEEP_PAD = 0.025;
    public static final double SUPPORT_PROBE_DEPTH = 0.08;
    public static final double MAX_AUTO_STEP_HEIGHT = 0.14;

    public static final double RESTITUTION_TURF = 0.54;
    public static final double ROLL_DECEL_TURF = 3.25;
    public static final double SLIDE_FRICTION_TURF = 5.8;

    public static final double RESTITUTION_DIRT = 0.50;
    public static final double ROLL_DECEL_DIRT = 3.55;
    public static final double SLIDE_FRICTION_DIRT = 6.1;

    public static final double RESTITUTION_STONE = 0.66;
    public static final double ROLL_DECEL_STONE = 2.05;
    public static final double SLIDE_FRICTION_STONE = 4.6;

    public static final double RESTITUTION_SAND = 0.34;
    public static final double ROLL_DECEL_SAND = 5.40;
    public static final double SLIDE_FRICTION_SAND = 7.4;

    public static final double RESTITUTION_WOOD = 0.60;
    public static final double ROLL_DECEL_WOOD = 2.45;
    public static final double SLIDE_FRICTION_WOOD = 5.0;

    private SoccerFreeBallCollision() {
    }

    /** World-space axis-aligned obstacle box paired with surface restitution and drag parameters. */
    public static final class ObstacleBox {
        public final double minX;
        public final double minY;
        public final double minZ;
        public final double maxX;
        public final double maxY;
        public final double maxZ;
        public final double restitution;
        public final double rollDecel;
        public final double slideFriction;

        public ObstacleBox(double minX, double minY, double minZ,
                           double maxX, double maxY, double maxZ,
                           double restitution, double rollDecel, double slideFriction) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.restitution = restitution;
            this.rollDecel = rollDecel;
            this.slideFriction = slideFriction;
        }
    }

    /** Callback returning solid block collision shapes intersecting the given tiny world AABB. */
    public interface BoxQuery {
        void collect(double minX, double minY, double minZ,
                     double maxX, double maxY, double maxZ,
                     List<ObstacleBox> out);
    }

    /** Writes [minX, minY, minZ, maxX, maxY, maxZ] of the minimal swept query AABB into {@code out}. */
    public static void computeSweepBounds(double x0, double y0, double z0,
                                          double x1, double y1, double z1,
                                          double radius, double[] out) {
        out[0] = Math.min(x0, x1) - radius - SWEEP_PAD;
        out[1] = Math.min(y0, y1) - radius - SUPPORT_PROBE_DEPTH;
        out[2] = Math.min(z0, z1) - radius - SWEEP_PAD;
        out[3] = Math.max(x0, x1) + radius + SWEEP_PAD;
        out[4] = Math.max(y0, y1) + radius + SWEEP_PAD;
        out[5] = Math.max(z0, z1) + radius + SWEEP_PAD;
    }

    public static void stepTick(SoccerPhysics.BallState s, double radius,
                                BoxQuery query, List<ObstacleBox> scratchBoxes,
                                List<SoccerPhysics.Event> outEvents) {
        stepTick(s, radius, query, scratchBoxes, outEvents, true);
    }

    public static void stepClientTick(SoccerPhysics.BallState s, double radius,
                                      BoxQuery query, List<ObstacleBox> scratchBoxes) {
        stepTick(s, radius, query, scratchBoxes, null, false);
    }

    private static void stepTick(SoccerPhysics.BallState s, double radius,
                                 BoxQuery query, List<ObstacleBox> scratchBoxes,
                                 List<SoccerPhysics.Event> outEvents, boolean emitEvents) {
        if (outEvents != null) {
            outEvents.clear();
        }
        s.clampSpeedAndSpin();
        double dtTotal = SoccerPhysics.TICK_DT;
        double estDx = s.vu * dtTotal;
        double estDy = (s.vy - SoccerPhysics.GRAVITY * dtTotal) * dtTotal;
        double estDz = s.vw * dtTotal;

        // Collect world collision boxes strictly inside the tiny swept AABB of this tick.
        scratchBoxes.clear();
        if (query != null) {
            double[] bounds = new double[6];
            computeSweepBounds(s.u, s.y, s.w,
                    s.u + estDx, s.y + estDy, s.w + estDz,
                    radius, bounds);
            query.collect(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5], scratchBoxes);
        }

        int steps = SoccerPhysics.computeSubsteps(s.speed(), radius);
        if (!emitEvents) {
            steps = Math.max(4, Math.min(10, steps));
        }
        double dt = dtTotal / steps;

        for (int i = 0; i < steps; i++) {
            ObstacleBox support = findSupport(s.u, s.y, s.w, radius, scratchBoxes);
            if (support != null && s.vy >= -SoccerPhysics.BOUNCE_SLEEP_SPEED && s.vy <= 0.05) {
                s.onGround = true;
                s.y = support.maxY + radius;
                s.vy = 0.0;
                applySurfaceRolling(s, radius, dt, support.rollDecel, support.slideFriction);
            } else {
                s.onGround = false;
                applyAirForces(s, dt);
            }

            double x0 = s.u;
            double y0 = s.y;
            double z0 = s.w;
            double x1 = x0 + s.vu * dt;
            double y1 = y0 + s.vy * dt;
            double z1 = z0 + s.vw * dt;

            Hit hit = sweepBoxes(x0, y0, z0, x1, y1, z1, radius, scratchBoxes);
            if (hit != null) {
                // Smoothly ride over very thin lips (carpets, snow layers) instead of harshly rebounding.
                if (hit.ny < 0.3 && hit.box != null
                        && (hit.box.maxY - (y0 - radius)) > 0.0
                        && (hit.box.maxY - (y0 - radius)) <= MAX_AUTO_STEP_HEIGHT
                        && !isBlockedAbove(x1, hit.box.maxY + radius, z1, radius, scratchBoxes, hit.box)) {
                    s.u = x1;
                    s.y = hit.box.maxY + radius;
                    s.w = z1;
                    s.onGround = true;
                    continue;
                }

                double hx = x0 + (x1 - x0) * hit.t;
                double hy = y0 + (y1 - y0) * hit.t;
                double hz = z0 + (z1 - z0) * hit.t;
                double vn = s.vu * hit.nx + s.vy * hit.ny + s.vw * hit.nz;
                double impactSpeed = Math.max(0.0, -vn);

                s.u = hx + hit.nx * 1.0e-4;
                s.y = hy + hit.ny * 1.0e-4;
                s.w = hz + hit.nz * 1.0e-4;

                if (vn < 0.0) {
                    resolveBoxBounce(s, hit, vn, radius);
                    if (emitEvents && outEvents != null && impactSpeed > 0.45) {
                        SoccerPhysics.EventKind kind = hit.ny > 0.65
                                ? SoccerPhysics.EventKind.GROUND_BOUNCE
                                : SoccerPhysics.EventKind.WALL_HIT;
                        outEvents.add(new SoccerPhysics.Event(kind, hx, hy, hz, impactSpeed, 0, SoccerFieldSpec.TEAM_NONE));
                    }
                }
            } else {
                s.u = x1;
                s.y = y1;
                s.w = z1;
            }
        }
    }

    private static ObstacleBox findSupport(double x, double y, double z, double r, List<ObstacleBox> boxes) {
        double ballBottom = y - r;
        ObstacleBox best = null;
        double bestTop = -Double.MAX_VALUE;
        for (int i = 0; i < boxes.size(); i++) {
            ObstacleBox b = boxes.get(i);
            if (x < b.minX - r * 0.55 || x > b.maxX + r * 0.55
                    || z < b.minZ - r * 0.55 || z > b.maxZ + r * 0.55) {
                continue;
            }
            double gap = ballBottom - b.maxY;
            if (gap >= -0.06 && gap <= 0.035 && b.maxY > bestTop) {
                bestTop = b.maxY;
                best = b;
            }
        }
        return best;
    }

    private static boolean isBlockedAbove(double x, double y, double z, double r,
                                          List<ObstacleBox> boxes, ObstacleBox ignore) {
        for (int i = 0; i < boxes.size(); i++) {
            ObstacleBox b = boxes.get(i);
            if (b == ignore) {
                continue;
            }
            if (x + r * 0.85 > b.minX && x - r * 0.85 < b.maxX
                    && y + r * 0.85 > b.minY && y - r * 0.85 < b.maxY
                    && z + r * 0.85 > b.minZ && z - r * 0.85 < b.maxZ) {
                return true;
            }
        }
        return false;
    }

    private static final class Hit {
        double t;
        double nx;
        double ny;
        double nz;
        ObstacleBox box;
    }

    private static Hit sweepBoxes(double x0, double y0, double z0,
                                  double x1, double y1, double z1,
                                  double r, List<ObstacleBox> boxes) {
        Hit best = null;
        double dx = x1 - x0;
        double dy = y1 - y0;
        double dz = z1 - z0;
        for (int i = 0; i < boxes.size(); i++) {
            ObstacleBox b = boxes.get(i);
            double minX = b.minX - r;
            double minY = b.minY - r;
            double minZ = b.minZ - r;
            double maxX = b.maxX + r;
            double maxY = b.maxY + r;
            double maxZ = b.maxZ + r;
            // Coplanar seam guard: a ball rolling flush along flat 1x1 adjacent blocks has y0 - r == b.maxY;
            // its bottom is already at or above the neighbor's top face, so never treat that horizontal edge as a wall.
            boolean bottomAtOrAboveTop = (y0 - r) >= b.maxY - 1.0e-4;

            // Check if already overlapping at start of substep -> push out along minimum penetration face.
            if (x0 >= minX && x0 <= maxX && y0 >= minY && y0 <= maxY && z0 >= minZ && z0 <= maxZ) {
                double dMinX = Math.abs(x0 - minX);
                double dMaxX = Math.abs(maxX - x0);
                double dMinY = Math.abs(y0 - minY);
                double dMaxY = Math.abs(maxY - y0);
                double dMinZ = Math.abs(z0 - minZ);
                double dMaxZ = Math.abs(maxZ - z0);
                double m = dMaxY;
                double nx = 0.0, ny = 1.0, nz = 0.0;
                if (dMinY < m) { m = dMinY; nx = 0.0; ny = -1.0; nz = 0.0; }
                if (dMinX < m) { m = dMinX; nx = -1.0; ny = 0.0; nz = 0.0; }
                if (dMaxX < m) { m = dMaxX; nx = 1.0; ny = 0.0; nz = 0.0; }
                if (dMinZ < m) { m = dMinZ; nx = 0.0; ny = 0.0; nz = -1.0; }
                if (dMaxZ < m) { nx = 0.0; ny = 0.0; nz = 1.0; }
                if (bottomAtOrAboveTop && Math.abs(ny) < 0.3) {
                    continue;
                }
                // Only resolve overlap when moving into the box to avoid jitter when sliding past corners.
                if (dx * nx + dy * ny + dz * nz < 0.0) {
                    if (best == null || 0.0 < best.t) {
                        best = best == null ? new Hit() : best;
                        best.t = 0.0;
                        best.nx = nx;
                        best.ny = ny;
                        best.nz = nz;
                        best.box = b;
                    }
                }
                continue;
            }

            // Slab ray vs expanded AABB intersection.
            double tEnter = 0.0;
            double tExit = 1.0;
            double hitNx = 0.0, hitNy = 0.0, hitNz = 0.0;

            double[] slab = new double[2];
            double[] normal = new double[3];
            if (!clipAxis(x0, dx, minX, maxX, 1.0, 0.0, 0.0, tEnter, tExit, slab, normal)) continue;
            if (slab[0] > tEnter) { tEnter = slab[0]; hitNx = normal[0]; hitNy = normal[1]; hitNz = normal[2]; }
            tExit = slab[1];

            if (!clipAxis(y0, dy, minY, maxY, 0.0, 1.0, 0.0, tEnter, tExit, slab, normal)) continue;
            if (slab[0] > tEnter) { tEnter = slab[0]; hitNx = normal[0]; hitNy = normal[1]; hitNz = normal[2]; }
            tExit = slab[1];

            if (!clipAxis(z0, dz, minZ, maxZ, 0.0, 0.0, 1.0, tEnter, tExit, slab, normal)) continue;
            if (slab[0] > tEnter) { tEnter = slab[0]; hitNx = normal[0]; hitNy = normal[1]; hitNz = normal[2]; }

            if (bottomAtOrAboveTop && Math.abs(hitNy) < 0.3) {
                continue;
            }

            if (tEnter >= 0.0 && tEnter <= 1.0 && (hitNx != 0.0 || hitNy != 0.0 || hitNz != 0.0)) {
                if (best == null || tEnter < best.t) {
                    best = best == null ? new Hit() : best;
                    best.t = tEnter;
                    best.nx = hitNx;
                    best.ny = hitNy;
                    best.nz = hitNz;
                    best.box = b;
                }
            }
        }
        return best;
    }

    private static boolean clipAxis(double p0, double d, double min, double max,
                                    double ax, double ay, double az,
                                    double tEnter, double tExit,
                                    double[] outSlab, double[] outNormal) {
        outNormal[0] = 0.0;
        outNormal[1] = 0.0;
        outNormal[2] = 0.0;
        if (Math.abs(d) < 1.0e-9) {
            if (p0 < min || p0 > max) {
                return false;
            }
            outSlab[0] = tEnter;
            outSlab[1] = tExit;
            return true;
        }
        double inv = 1.0 / d;
        double t1 = (min - p0) * inv;
        double t2 = (max - p0) * inv;
        double nSign = -1.0;
        if (t1 > t2) {
            double tmp = t1;
            t1 = t2;
            t2 = tmp;
            nSign = 1.0;
        }
        if (t1 > tEnter) {
            tEnter = t1;
            outNormal[0] = ax * nSign;
            outNormal[1] = ay * nSign;
            outNormal[2] = az * nSign;
        }
        if (t2 < tExit) {
            tExit = t2;
        }
        if (tEnter > tExit) {
            return false;
        }
        outSlab[0] = tEnter;
        outSlab[1] = tExit;
        return true;
    }

    private static void resolveBoxBounce(SoccerPhysics.BallState s, Hit hit, double vn, double r) {
        double tu = s.vu - vn * hit.nx;
        double ty = s.vy - vn * hit.ny;
        double tw = s.vw - vn * hit.nz;
        double rest = hit.box != null ? hit.box.restitution : RESTITUTION_TURF;

        if (hit.ny > 0.65) {
            double bounce = -vn > SoccerPhysics.BOUNCE_SLEEP_SPEED ? rest : 0.0;
            double slipU = tu + s.ww * r;
            double slipW = tw - s.wu * r;
            tu -= slipU * 0.16;
            tw -= slipW * 0.16;
            s.vu = tu;
            s.vy = -vn * bounce;
            s.vw = tw;
            s.onGround = (bounce == 0.0);
            s.ww = s.ww * 0.72 + (-tu / r) * 0.28;
            s.wu = s.wu * 0.72 + (tw / r) * 0.28;
        } else {
            double keep = 0.86;
            double wallRest = Math.min(0.72, rest + 0.08);
            s.vu = tu * keep - vn * wallRest * hit.nx;
            s.vy = ty * keep - vn * wallRest * hit.ny;
            s.vw = tw * keep - vn * wallRest * hit.nz;
            s.wy *= 0.84;
            // Re-align rolling spin gently toward post-rebound horizontal motion instead of spinning backwards.
            s.ww = s.ww * 0.35 + (-s.vu / r) * 0.65;
            s.wu = s.wu * 0.35 + (s.vw / r) * 0.65;
        }
    }

    private static void applyAirForces(SoccerPhysics.BallState s, double dt) {
        double speed = s.speed();
        double dragFactor = SoccerPhysics.AIR_DRAG_QUADRATIC * speed;
        double mU = SoccerPhysics.MAGNUS_COEFF * (s.wy * s.vw - s.ww * s.vy);
        double mY = SoccerPhysics.MAGNUS_COEFF * (s.ww * s.vu - s.wu * s.vw);
        double mW = SoccerPhysics.MAGNUS_COEFF * (s.wu * s.vy - s.wy * s.vu);

        s.vu += (-dragFactor * s.vu + mU) * dt;
        s.vy += (-SoccerPhysics.GRAVITY - dragFactor * s.vy + mY) * dt;
        s.vw += (-dragFactor * s.vw + mW) * dt;

        double spinKeep = Math.max(0.0, 1.0 - SoccerPhysics.SPIN_DECAY_AIR * dt);
        s.wu *= spinKeep;
        s.wy *= spinKeep;
        s.ww *= spinKeep;
    }

    private static void applySurfaceRolling(SoccerPhysics.BallState s, double r, double dt,
                                            double rollDecel, double slideFriction) {
        double slipU = s.vu + s.ww * r;
        double slipW = s.vw - s.wu * r;
        double slipMag = Math.hypot(slipU, slipW);

        if (slipMag > 0.08) {
            double dv = Math.min(slipMag * 0.45, slideFriction * dt);
            double du = -(slipU / slipMag) * dv;
            double dw = -(slipW / slipMag) * dv;
            s.vu += du;
            s.vw += dw;
            s.ww += (du / r) * 1.1;
            s.wu -= (dw / r) * 1.1;
        }

        double hSpd = s.horizontalSpeed();
        if (hSpd <= SoccerPhysics.STOP_SPEED_EPS) {
            s.vu = 0.0;
            s.vw = 0.0;
            s.wu = 0.0;
            s.ww = 0.0;
            s.wy = 0.0;
            return;
        }
        double decel = rollDecel + SoccerPhysics.GROUND_ROLL_DRAG * hSpd;
        double nextSpd = Math.max(0.0, hSpd - decel * dt);
        double scale = nextSpd / hSpd;
        s.vu *= scale;
        s.vw *= scale;

        double rollBlend = Math.min(1.0, dt * 18.0);
        s.wu = s.wu + (s.vw / r - s.wu) * rollBlend;
        s.ww = s.ww + (-s.vu / r - s.ww) * rollBlend;
        s.wy *= Math.max(0.0, 1.0 - SoccerPhysics.SPIN_DECAY_GROUND * dt);
    }
}
