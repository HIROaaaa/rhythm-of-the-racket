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
    public final double x, y, z, slide, arc;
    public final int nx, nz, impact, duration;

    public MoleFlight(double x, double y, double z, int nx, int nz, double slide, int duration, double arc) {
        this.duration = duration;
        this.arc = arc;
        this.x = x;
        this.y = y;
        this.z = z;
        this.nx = nx;
        this.nz = nz;
        this.slide = slide;
        kind = nx != 0 || nz != 0 ? Kind.WALL_SPLAT : Kind.GROUND_FACEPLANT;
        impact = wall() ? LAUNCH + (int)Math.ceil(Math.hypot(x,z)*1.5) : LAND;
    }

    public boolean wall() { return kind == Kind.WALL_SPLAT; }

    public double[] at(double tick) {
        double u = Math.max(0, Math.min(1, (tick-LAUNCH)/(impact-LAUNCH)));
        double fall = Math.max(0, Math.min(1, (tick-impact-SPLAT_HOLD)/Math.max(1, duration-impact-SPLAT_HOLD-1)));
        double edge = Math.min(.85, 1.9/Math.max(Math.abs(x),Math.abs(z)));
        double descent = y < 3 ? Math.max(0, (u-edge)/(1-edge)) : u;
        double height = 3.01 + (y-3.01)*descent*descent + arc*u*(1-u);
        return new double[]{x*u, height-slide*fall*fall, z*u};
    }

    public float yaw() {
        return (float)Math.toDegrees(Math.atan2(wall() ? -nx : -x, wall() ? nz : z));
    }

    public double push(double tick) {
        int duration = Math.min(5,impact-LAUNCH);
        double u = Math.max(0, Math.min(1, 1+(tick-impact)/duration));
        return u*u*(3-2*u);
    }

    public double[] closeUp() {
        double d = Math.max(.01, Math.hypot(x,z));
        return wall() ? new double[]{nx*2.7-nz*1.25, .35, nz*2.7+nx*1.25}
                : new double[]{(x*1.5-z*2.2)/d, .69, (z*1.5+x*2.2)/d};
    }

    private static int index(double v) { return (int)Math.floor(v+.5); }

    private MoleFlight clearPath(Terrain terrain) {
        for (double tick = LAUNCH+.5; tick < impact; tick += .5) {
            double[] p = at(tick);
            if (!terrain.clear(p[0],p[1],p[2])) {
                return arc == 0 ? null : new MoleFlight(x,y,z,nx,nz,slide,duration,0).clearPath(terrain);
            }
        }
        return this;
    }

    public static MoleFlight plan(int hole, int facing, double radius, int duration, Terrain terrain) {
        double[] h = MoleRouletteGeometry.holeOffset(hole, facing);
        double d = Math.hypot(h[0],h[1]), dx = -h[0]/d, dz = -h[1]/d;
        double limit = 6;
        // Sweep the leading corners of the body, including walls flush with the cabinet.
        outer: for (int step = 16; step <= 120; step++) {
            double dist = step*.05;
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                double px = dx*dist+i*radius, pz = dz*dist+j*radius;
                int bx = index(px), bz = index(pz);
                if (Math.abs(bx)<=1 && Math.abs(bz)<=1) continue;
                for (int by = 4; by >= 1; by--) {
                    if (terrain.cell(bx,by,bz) != Cell.SOLID) continue;
                    limit = dist-.06;
                    boolean side = index(px-dx*.051) != bx;
                    int nx = side ? -(int)Math.signum(dx) : 0;
                    int nz = side ? 0 : -(int)Math.signum(dz);
                    double x = dx*limit, z = dz*limit;
                    double y = Math.max(1,by-.45);
                    if (limit < 2.4) y = Math.max(3.01,y);
                    if (!terrain.clear(x,y,z)) break outer;
                    double slide = 0;
                    while (slide < 1.4 && terrain.clear(x,y-slide-.1,z)) slide += .1;
                    MoleFlight hit = new MoleFlight(x,y,z,nx,nz,slide,duration,1).clearPath(terrain);
                    if (hit != null) return hit;
                    break outer;
                }
            }
        }
        for (double dist = limit; dist >= 2; dist -= .25) {
            double x = dx*dist, z = dz*dist;
            if (Math.max(Math.abs(x),Math.abs(z)) < 1.55+radius) continue;
            for (int by = 2; by >= -4; by--) {
                Cell block = terrain.cell(index(x),by,index(z));
                if (block == Cell.UNSAFE) break;
                if (block != Cell.SOLID) continue;
                double y = by+1.01;
                if (terrain.clear(x,y,z) && terrain.clear(x+dx*.75,y,z) && terrain.clear(x-dx*.75,y,z)
                        && terrain.cell(index(x+dx*radius),by,index(z+dz*radius)) == Cell.SOLID
                        && terrain.cell(index(x-dx*radius),by,index(z-dz*radius)) == Cell.SOLID) {
                    MoleFlight ground = new MoleFlight(x,y,z,0,0,0,duration,8).clearPath(terrain);
                    if (ground != null) return ground;
                }
                break;
            }
        }
        return new MoleFlight(dx*1.05,3.01,dz*1.05,0,0,0,duration,0);
    }
}
