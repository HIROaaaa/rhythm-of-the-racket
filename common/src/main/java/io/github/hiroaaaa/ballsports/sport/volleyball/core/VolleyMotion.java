package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import net.minecraft.util.math.Vec3d;
import static io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.*;

public final class VolleyMotion {
    public Vec3d previous, position, velocity, reception, landing;
    private Vec3d tracked;
    private Vec3d projectedFrom, projectedVelocity;
    private double projectedFloor, projectedWind;
    private float prevSpin, spin;

    public void project(Vec3d start, Vec3d initialVelocity, double floor, double wind) {
        // Both defenders see the same flight unless it is deflected between their turns.
        if (start.equals(projectedFrom) && initialVelocity.equals(projectedVelocity)
                && floor == projectedFloor && wind == projectedWind) return;
        projectedFrom = start;
        projectedVelocity = initialVelocity;
        projectedFloor = floor;
        projectedWind = wind;
        double x = start.x, y = start.y, z = start.z;
        double vx = initialVelocity.x, vy = initialVelocity.y, vz = initialVelocity.z;
        double receiveY = floor + 1.65;
        double landY = floor + 0.13;
        Vec3d rec = null;
        Vec3d land = null;
        for (int t = 0; t < 80; t++) {
            double nx = x + vx;
            double ny = y + vy;
            double nz = z + vz;
            if (rec == null && vy < 0 && ny <= receiveY) {
                double f = Math.max(0.0, Math.min(1.0, (receiveY - y) / vy));
                rec = new Vec3d(x + vx * f, receiveY, z + vz * f);
            }
            if (vy < 0 && ny <= landY) {
                double f = Math.max(0.0, Math.min(1.0, (landY - y) / vy));
                land = new Vec3d(x + vx * f, landY, z + vz * f);
                break;
            }
            x = nx;
            y = ny;
            z = nz;
            vx = vx * DRAG + wind;
            vy = vy * DRAG - GRAVITY;
            vz *= DRAG;
        }
        this.reception = rec != null ? rec : new Vec3d(x, y, z);
        this.landing = land != null ? land : new Vec3d(x, y, z);
    }

    public void track(Vec3d target) {
        tracked = target;
    }

    public float spin(float delta) {
        return prevSpin+(spin-prevSpin)*delta;
    }

    public void tick(Vec3d start, Vec3d motion, Shot shot, boolean bouncing, boolean hold, double wind) {
        previous = position = start;
        prevSpin = spin;
        spin += shot==Shot.SPIKE ? 49 : shot==Shot.SET ? 9 : shot==Shot.SERVE ? 2 : 6;
        if (tracked!=null) {
            position = start.squaredDistanceTo(tracked)>9 ? tracked : start.lerp(tracked,.35);
            tracked = null;
        }
        velocity = motion;
        if (hold) return;
        int steps = substeps(motion.length());
        Vec3d step = motion.multiply(1.0/steps);
        for (int i=0;i<steps;i++) position = position.add(step);
        velocity = motion.multiply(bouncing ? .94 : DRAG).add(bouncing ? 0 : wind,-GRAVITY,0);
    }
}
