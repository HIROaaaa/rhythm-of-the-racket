package io.github.hiroaaaa.ballsports.moleroulette.core;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

/** All coordinates are relative to the cabinet bottom center. */
public final class MoleFlight {
    public enum Kind { WALL_SPLAT, GROUND_FACEPLANT }
    public enum Cell { PASSABLE, SOLID, UNSAFE }
    public interface Terrain {
        Cell cell(int x, int y, int z);
        boolean clear(double x, double y, double z);
    }

    public final Kind kind;
    public final boolean faceIntoWall;
    public final double x, y, z, slide, arc;
    public final double startX, startY, startZ;
    public final int nx, nz, launchTick, landTick, impact, duration;

    public MoleFlight(double x, double y, double z, int nx, int nz, double slide, int duration, double arc) {
        this(x, y, z, nx, nz, slide, duration, arc, LAUNCH, LAND, 0.0, 3.01, 0.0);
    }

    public MoleFlight(double x, double y, double z, int nx, int nz, double slide, int duration, double arc,
                      int launchTick, int landTick, double startX, double startY, double startZ) {
        this(x,y,z,nx,nz,slide,duration,arc,launchTick,landTick,startX,startY,startZ,false);
    }

    public MoleFlight(double x, double y, double z, int nx, int nz, double slide, int duration, double arc,
                      int launchTick, int landTick, double startX, double startY, double startZ, boolean faceIntoWall) {
        this.faceIntoWall = faceIntoWall;
        this.duration = duration;
        this.arc = arc;
        this.x = x;
        this.y = y;
        this.z = z;
        this.startX = startX;
        this.startY = startY;
        this.startZ = startZ;
        this.nx = nx;
        this.nz = nz;
        this.slide = slide;
        this.launchTick = launchTick;
        kind = nx != 0 || nz != 0 ? Kind.WALL_SPLAT : Kind.GROUND_FACEPLANT;
        double span = Math.hypot(x - startX, z - startZ);
        impact = wall() ? launchTick + Math.max(2, (int)Math.ceil(span * 1.5)) : landTick;
        this.landTick = impact;
    }

    public MoleFlight oriented(AnimationVariant variant, float victimYaw) {
        double yaw = Math.toRadians(victimYaw);
        boolean face = variant == AnimationVariant.WINE_FOX_TAIL_PULL || variant == AnimationVariant.MAID_BONK
                || (variant == AnimationVariant.WINE_FOX_TAIL_WHIP
                && -Math.sin(yaw)*(x-startX) + Math.cos(yaw)*(z-startZ) >= 0);
        return new MoleFlight(x,y,z,nx,nz,slide,duration,arc,launchTick,landTick,startX,startY,startZ,face);
    }

    public int splatHold() {
        return launchTick == FLING ? FOX_SPLAT_HOLD : SPLAT_HOLD;
    }

    public int slideEnd() {
        int end = launchTick == FLING ? duration - 10 : duration - 1;
        return Math.max(impact + splatHold() + 1, end);
    }

    public float wallPitch(float tick) {
        float u = progress(tick, launchTick, impact);
        if (launchTick == FLING) {
            return 82.0F + 8.0F * u * u * (3.0F - 2.0F * u);
        }
        return foxPitch(launchTick) * (1 - u*u*(3-2*u));
    }

    // Planner endpoints already include the swept collision radius. Recover the block plane.
    public double planeGap() {
        double normal = x*nx + z*nz;
        return normal - Math.floor(normal - .5) - .5;
    }

    public double compression(double tick) {
        return 1 - .09*Math.max(0,impactBounce(tick));
    }

    public double faceOffset(float tick, MoleRouletteGeometry.FoxRig rig, double pixel) {
        return rig.reach(wallPitch(tick),pixel)*compression(tick) + .08 - planeGap();
    }

    public double slideLift(float tick, MoleRouletteGeometry.FoxRig rig, double pixel) {
        double fall = slideProgress(tick);
        double targetPitch = launchTick == FLING ? 90.0 : 30.0;
        return (rig.footDrop(targetPitch, pixel) - rig.hip * pixel) * fall * fall;
    }

    public double wallOffset(double tick) {
        return .20 + .02 * impactBounce(tick);
    }

    public float slideProgress(float tick) {
        return progress(tick, impact + splatHold(), slideEnd());
    }

    public boolean wall() { return kind == Kind.WALL_SPLAT; }

    public double[] at(double tick) {
        double u = Math.max(0, Math.min(1, (tick - launchTick) / Math.max(1, impact - launchTick)));
        // High initial launch velocity (ease-out) so knockback explodes off impact instead of drifting linearly.
        double horiz = 1.0 - Math.pow(1.0 - u, 2.25);
        double fall = slideProgress((float)tick);
        double edge = Math.min(.85, 1.9 / Math.max(0.01, Math.max(Math.abs(x), Math.abs(z))));
        double descent = y < 3 ? Math.max(0, (u - edge) / (1 - edge)) : u;
        double height = startY + (y - startY) * descent * descent + arc * u * (1 - u);
        return new double[]{startX + (x - startX) * horiz, height - slide * fall * fall, startZ + (z - startZ) * horiz};
    }

    /** Short elastic squash/rebound pulse in [0, 1] after wall splat or ground faceplant impact. */
    public double impactBounce(double tick) {
        if (tick < impact || tick >= impact + 7) return 0.0;
        double u = (tick - impact) / 7.0;
        return Math.sin(Math.PI * 2.0 * u) * Math.exp(-3.4 * u);
    }

    public float yaw() {
        double dx = x - startX, dz = z - startZ;
        return (float)Math.toDegrees(Math.atan2(wall() ? (faceIntoWall ? nx : -nx) : -dx,
                wall() ? (faceIntoWall ? -nz : nz) : dz));
    }

    public double push(double tick) {
        int span = Math.max(1, Math.min(5, impact - launchTick));
        double u = Math.max(0, Math.min(1, 1 + (tick - impact) / span));
        return u * u * (3 - 2 * u);
    }

    /** Camera offset positioned strictly on the outward normal clear side for walls, elevated for ground. */
    public double[] closeUp() {
        double dx = x - startX, dz = z - startZ;
        double d = Math.max(.01, Math.hypot(dx, dz));
        if (wall() && launchTick == FLING) return new double[]{nx*1.85 - nz*2.55, .48, nz*1.85 + nx*2.55};
        return wall() ? new double[]{nx * 2.8 - nz * 1.35, .65, nz * 2.8 + nx * 1.35}
                : new double[]{(dx * 1.6 - dz * 2.4) / d, 1.05, (dz * 1.6 + dx * 2.4) / d};
    }

    public double[] pullCamera(double x, double y, double z, java.util.function.Predicate<double[]> clear) {
        for (double length : new double[]{1, .85, .7, .55}) {
            for (int side : new int[]{1,-1}) {
                double[] offset = {length*x*(nx == 0 ? side : 1),length*y,length*z*(nz == 0 ? side : 1)};
                if (clear.test(offset)) return offset;
            }
        }
        return null;
    }

    private static int index(double v) { return (int)Math.floor(v + .5); }

    private MoleFlight clearPath(Terrain terrain) {
        for (double tick = launchTick + .5; tick < impact; tick += .5) {
            double[] p = at(tick);
            if (!terrain.clear(p[0], p[1], p[2])) {
                return arc == 0 ? null : new MoleFlight(x, y, z, nx, nz, slide, duration, 0,
                        launchTick, landTick, startX, startY, startZ).clearPath(terrain);
            }
        }
        return this;
    }

    public static MoleFlight plan(int hole, int facing, double radius, int duration, Terrain terrain) {
        double[] h = MoleRouletteGeometry.holeOffset(hole, facing);
        double d = Math.hypot(h[0], h[1]);
        return planFromDirection(-h[0] / d, -h[1] / d, radius, duration, LAUNCH, LAND, 0.0, 3.01, 0.0, terrain);
    }

    public static MoleFlight planFromDirection(double dx, double dz, double radius, int duration,
                                               int launchTick, int landTick,
                                               double startX, double startY, double startZ, Terrain terrain) {
        double len = Math.max(1e-6, Math.hypot(dx, dz));
        dx /= len;
        dz /= len;
        double limit = 6;
        // Sweep the leading corners of the body, including walls flush with the cabinet.
        outer: for (int step = 16; step <= 120; step++) {
            double dist = step * .05;
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                double px = dx * dist + i * radius, pz = dz * dist + j * radius;
                int bx = index(px), bz = index(pz);
                if (Math.abs(bx) <= 1 && Math.abs(bz) <= 1) continue;
                for (int by = 4; by >= 1; by--) {
                    if (terrain.cell(bx, by, bz) != Cell.SOLID) continue;
                    limit = dist - .06;
                    boolean side = index(px - dx * .051) != bx;
                    int nx = side ? -(int)Math.signum(dx) : 0;
                    int nz = side ? 0 : -(int)Math.signum(dz);
                    double x = dx * limit, z = dz * limit;
                    double y = Math.max(1, by - .45);
                    if (limit < 2.4) y = Math.max(3.01, y);
                    if (!terrain.clear(x, y, z)) break outer;
                    double slide = 0;
                    // Bound probes to the landing search depth and refine the last safe foot height.
                    while (slide < y + 4 && terrain.clear(x, y - slide - .125, z)) slide += .125;
                    for (double refine = .0625; refine >= .001; refine *= .5) {
                        if (terrain.clear(x, y - slide - refine, z)) slide += refine;
                    }
                    MoleFlight hit = new MoleFlight(x, y, z, nx, nz, slide, duration, 1,
                            launchTick, landTick, startX, startY, startZ).clearPath(terrain);
                    if (hit != null) return hit;
                    break outer;
                }
            }
        }
        for (double dist = limit; dist >= 2; dist -= .25) {
            double x = dx * dist, z = dz * dist;
            if (Math.max(Math.abs(x), Math.abs(z)) < 1.55 + radius) continue;
            for (int by = 2; by >= -4; by--) {
                Cell block = terrain.cell(index(x), by, index(z));
                if (block == Cell.UNSAFE) break;
                if (block != Cell.SOLID) continue;
                double y = by + 1.01;
                if (terrain.clear(x, y, z) && terrain.clear(x + dx * .75, y, z) && terrain.clear(x - dx * .75, y, z)
                        && terrain.cell(index(x + dx * radius), by, index(z + dz * radius)) == Cell.SOLID
                        && terrain.cell(index(x - dx * radius), by, index(z - dz * radius)) == Cell.SOLID) {
                    MoleFlight ground = new MoleFlight(x, y, z, 0, 0, 0, duration, 8,
                            launchTick, landTick, startX, startY, startZ).clearPath(terrain);
                    if (ground != null) return ground;
                }
                break;
            }
        }
        return new MoleFlight(dx * 1.05, Math.max(3.01, startY), dz * 1.05, 0, 0, 0, duration, 0,
                launchTick, landTick, startX, startY, startZ);
    }
}
