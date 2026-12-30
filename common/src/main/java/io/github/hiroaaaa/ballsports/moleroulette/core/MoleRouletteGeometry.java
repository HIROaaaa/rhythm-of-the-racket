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
    public static final int SEGMENTS = 32;
    private static final float[] CIRCLE_X = new float[SEGMENTS+1];
    private static final float[] CIRCLE_Z = new float[SEGMENTS+1];
    private static final float[] SQUARE_SCALE = new float[SEGMENTS+1];
    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double angle = (i % SEGMENTS)*2*Math.PI/SEGMENTS;
            CIRCLE_X[i] = (float)Math.cos(angle);
            CIRCLE_Z[i] = (float)Math.sin(angle);
            SQUARE_SCALE[i] = 1 / Math.max(Math.abs(CIRCLE_X[i]), Math.abs(CIRCLE_Z[i]));
        }
    }

    public static float circleX(int i) { return CIRCLE_X[i]; }
    public static float circleZ(int i) { return CIRCLE_Z[i]; }
    public static float squareScale(int i) { return SQUARE_SCALE[i]; }

    public static float settingsScale(int width, int height, int panelWidth, int panelHeight) {
        return Math.min(1F, Math.min((width - 4F) / panelWidth, (height - 4F) / panelHeight));
    }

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
    public static final double CEILING_Y = 2.1875;
    public static final double RETURN_LIMIT = 1.28;

    public static boolean outsideBasement(double x, double y, double z) {
        return Math.abs(x) > RETURN_LIMIT || Math.abs(z) > RETURN_LIMIT || y < -.15 || y > 2.05;
    }

    public static final double DECK_Y = 2.875;
    public static final double PODIUM_Y = 3.0;
    public static final double PODIUM_RADIUS = 0.49;
    public static final float BASE = .003F, OUTER = 1.495F, WALL = 1.375F, FRAME = 1.46F;
    public static final float RIM = .389F, HALO = .414F, BOARD = .35F, TRAY = .22F;
    public static final float AIM_Y = 2.883F, RIM_Y = 2.912F, CROSS_Y = 2.928F;
    public static final float BOARD_Y = 3.001F, PREVIEW_Y = 3.154F, BELL_Y = 3.565F;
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
    public static final double FOX_PEEK_Y = DECK_Y - FOX_MODEL_HIPS_Y - .47;
    /** Rest pivots, face depth and lowest toe in model pixels. Compact the concealed rig
     * about the tail attachment, restoring its natural scale as it clears the shaft. */
    public enum FoxRig {
        WINE(21.93221, 31.7, 3.5, .1, 4.2, .021, 1.80, new double[]{0, -.402, -1.522, -1.096, -.322, 0, .18, .27}),
        FOX(22.725, 29.4, 3.5, -.4, 2.9, .021, 1.46, new double[]{-.335, -.915, -1.175, -.477, .189, 1.01, 1.8}),
        BEDROCK(10, 18, 4.2, 0, 1.5, .032, 3.08, new double[]{-Math.PI/6});

        public final double hip, neck, face, sole, toe, hiddenPixel, tailScale;
        private final double[] slopes;

        FoxRig(double hip, double neck, double face, double sole, double toe, double pixel, double scale, double[] slopes) {
            this.hip = hip;
            this.neck = neck;
            this.face = face;
            this.sole = sole;
            this.toe = toe;
            hiddenPixel = pixel;
            tailScale = scale;
            this.slopes = slopes;
        }

        // Align each sloping link with world up after the dispatcher hip rotation.
        public float tailPitch(int depth) {
            if (depth >= slopes.length) return 0;
            return (float)((depth == 0 ? Math.toRadians(90 - foxPitch(0)) : slopes[depth-1]) - slopes[depth]);
        }

        public double concealScale(double pixel, double amount) {
            return 1 + (hiddenPixel/pixel-1)*amount;
        }

        public double reach(double pitch, double pixel) {
            return pixel * (face + (neck - hip) * Math.sin(Math.toRadians(pitch)));
        }

        public double footDrop(double pitch, double pixel) {
            double r = Math.toRadians(pitch);
            return pixel * ((hip - sole)*Math.cos(r) + toe*Math.sin(r));
        }
    }

    public static final double FOX_SPIN_RADIUS = 1.32;
    public static final double FOX_SPIN_HIPS_Y = DECK_Y + 1.14;
    public static final double FOX_SPIN_ENTITY_Y = FOX_SPIN_HIPS_Y - FOX_MODEL_HIPS_Y;

    private static double[] direction(int hole, int facing) {
        double[] h = holeOffset(hole,facing);
        double len = Math.hypot(h[0],h[1]);
        return new double[]{h[0]/len,h[1]/len};
    }

    /** Attacker facing yaw (deg) during the real-tail windmill spin (starts facing hole, accelerates 2250 deg). */
    public static float spinYaw(int hole, int facing, double t) {
        return yawToFaceHole(hole, facing) + spinAngle(t);
    }

    /** Unit tangential velocity direction when the fox is flung at FLING (2250 deg ≡ +90 deg past start). */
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
            double fromY = FOX_PEEK_Y + .025;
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

    /**
     * Attacker leaping body offset (relative to cabinet bottom center) for WINE_FOX_TAIL_SLAM:
     * 0..16t leap & rear-arch rise (+0.56 / heavy +0.64), 16..18t apex hang, 18..22t explosive dive,
     * 22..28t grounded impact hold, 28..38t settle back on podium.
     */
    public static double[] tailSlamPos(int targetHole, int facing, boolean heavy, double t) {
        double[] v = direction(targetHole, facing);
        double peak = heavy ? 0.64 : 0.56;
        double reach;
        double y;
        if (t < SLAM_RISE_END) {
            float u = progress(t, 0, SLAM_RISE_END);
            float e = (float) Math.sin(u * Math.PI * 0.5);
            reach = 0.24 * e;
            y = PODIUM + peak * e;
        } else if (t < SLAM_APEX_END) {
            reach = 0.24;
            y = PODIUM + peak;
        } else if (t < IMPACT) {
            float u = tailSlamSweepProgress(t);
            reach = 0.24 + 0.30 * u;
            y = PODIUM + peak * (1.0 - u);
        } else if (t < slamHitstopEnd(heavy)) {
            reach = 0.54;
            y = PODIUM + 0.02;
        } else {
            float back = progress(t, slamHitstopEnd(heavy), SLAM_RELEASE_HEAVY + 12);
            float e = back * back * (3.0F - 2.0F * back);
            reach = 0.54 * (1.0 - e);
            y = PODIUM;
        }
        return new double[]{reach * v[0], y, reach * v[1]};
    }

    /**
     * Low 3/4 side power-angle camera candidates for WINE_FOX_TAIL_SLAM (0..28t):
     * height DECK_Y + 1.25..1.55, flipping across perpendicular sides to avoid walls for all 12 hole×facing pairs.
     */
    public static double[][] slamCameraCandidates(int targetHole, int facing) {
        double[] v = direction(targetHole, facing);
        double perpX = -v[1], perpZ = v[0];
        double side = targetHole == 1 ? -1.0 : 1.0;
        double fx = v[0] * 0.45;
        double fy = DECK_Y + 1.12;
        double fz = v[1] * 0.45;
        double[][] specs = {
                {12, 3.85, DECK_Y + 1.42},
                {-15, 3.85, DECK_Y + 1.40},
                {28, 3.70, DECK_Y + 1.50},
                {0, 3.30, DECK_Y + 1.30}
        };
        double[][] out = new double[1 + specs.length * 2][3];
        out[0] = new double[]{fx, fy, fz};
        int idx = 1;
        for (double[] sp : specs) {
            double rad = Math.toRadians(sp[0]);
            double c = Math.cos(rad), sn = Math.sin(rad);
            double dist = sp[1], camY = sp[2];
            for (int flip = 0; flip < 2; flip++) {
                double sgn = side * (flip == 0 ? 1.0 : -1.0);
                double vx = perpX * c * sgn + v[0] * sn;
                double vz = perpZ * c * sgn + v[1] * sn;
                out[idx++] = new double[]{fx + vx * dist, camY, fz + vz * dist};
            }
        }
        return out;
    }

    /**
     * High oblique god-view camera candidates for Spectator Mode:
     * distance 5.8..6.8 blocks diagonally above cabinet center, pitch 42..52 deg, honoring orbit yaw.
     */
    public static double[][] spectatorGodCameraCandidates(double orbitYawDeg, int facingYawDeg) {
        double fx = 0.0;
        double fy = DECK_Y - 0.15;
        double fz = 0.0;
        double baseAngle = facingYawDeg + 35.0 + orbitYawDeg;
        double[] offsets = {0.0, 45.0, -45.0, 90.0, -90.0, 135.0, -135.0, 180.0};
        double[] dists = {6.3, 6.0, 5.85};
        double pitchRad = Math.toRadians(46.0);
        double[][] out = new double[1 + offsets.length * dists.length][3];
        out[0] = new double[]{fx, fy, fz};
        int idx = 1;
        for (double d : dists) {
            double horiz = d * Math.cos(pitchRad);
            double vert = d * Math.sin(pitchRad);
            for (double off : offsets) {
                double rad = Math.toRadians(baseAngle + off);
                out[idx++] = new double[]{fx - Math.sin(rad) * horiz, fy + vert, fz + Math.cos(rad) * horiz};
            }
        }
        return out;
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

    private static final double WHIP_REACH = 1.04, WHIP_SIDE = .42;

    public static float whipYaw(int hole, int facing, double t) {
        return yawToFaceHole(hole, facing) + 180
                + (float)Math.toDegrees(Math.atan2(WHIP_SIDE, WHIP_REACH)) * progress(t, WHIP_EMERGE, WHIP_PLANT)
                * (1 - progress(t, WHIP_LAUNCH, WHIP_LAND)) + whipBodyYaw(t);
    }

    // Winefox pivot deltas in model pixels, MTail through Tail7. The last point is the
    // center of the distal cube face after its -14.5 degree Gecko X rotation.
    private static final double[][] TAIL_LINKS = {
            {0,0}, {-2.02479,4.75917}, {-3.575,.175}, {-11.225,5.775},
            {-.5,1.5}, {0,3}, {.49998,2.75004},
            {.50002 + .11851*Math.cos(Math.toRadians(14.5)) - .81952*Math.sin(Math.toRadians(14.5)),
             2.24996 - .11851*Math.sin(Math.toRadians(14.5)) - .81952*Math.cos(Math.toRadians(14.5))}
    };

    /** World-axis tip offset from the planted fox's feet. Fold child transforms into parents. */
    public static double[] whipTip(int hole, int facing, float tick) {
        double[] result = new double[3];
        whipTip(hole, facing, tick, result);
        return result;
    }

    private static void whipTip(int hole, int facing, float tick, double[] result) {
        double x = 0, y = 0, z = 0;
        for (int i = TAIL_LINKS.length - 1; i >= 0; i--) {
            y += TAIL_LINKS[i][0];
            z += TAIL_LINKS[i][1];
            double pitch = -MoleMaidAnimHook.whipPitch(i, tick);
            double yaw = -tailWhipLocalYaw(i, tick);
            double forward = y*Math.sin(pitch) + z*Math.cos(pitch);
            y = y*Math.cos(pitch) - z*Math.sin(pitch);
            z = forward*Math.cos(yaw) - x*Math.sin(yaw);
            x = x*Math.cos(yaw) + forward*Math.sin(yaw);
        }
        double angle = Math.toRadians(180 - whipYaw(hole, facing, tick));
        double scale = .65 / 16;
        z += 1.63069;
        result[0] = scale*(x*Math.cos(angle) + z*Math.sin(angle));
        result[1] = scale*(y+21.93221);
        result[2] = scale*(z*Math.cos(angle) - x*Math.sin(angle));
    }

    public static double[] whipTangent(int hole, int facing) {
        double[] before = whipTip(hole, facing, WHIP_CONTACT-1);
        double[] contact = whipTip(hole, facing, WHIP_CONTACT);
        double dx = contact[0]-before[0], dz = contact[2]-before[2];
        double length = Math.hypot(dx, dz);
        return new double[]{dx/length, dz/length};
    }

    public static double[] whipTrail(int hole, int facing, float tick, float fraction) {
        double[] result = new double[3];
        whipTrail(hole, facing, tick, fraction, result);
        return result;
    }

    public static void whipTrail(int hole, int facing, float tick, float fraction, double[] result) {
        float past = Math.max(WHIP_SNAP, Math.min(WHIP_CONTACT, tick) - .65F - 1.45F*fraction);
        whipTip(hole, facing, past, result);
    }

    /**
     * Unit horizontal strike vector pointing from {@code realHole} toward the central podium (0, 0).
     */
    public static double[] strikeAxis(int realHole, int facing) {
        double[] h = holeOffset(realHole, facing);
        double len = Math.max(1e-6, Math.hypot(h[0], h[1]));
        return new double[]{-h[0] / len, -h[1] / len};
    }

    /**
     * Slightly low front-side two-shot framing the celebrating attacker on the podium
     * with the star-spinning victim visible in the foreground hole: {focus, eyeA, eyeB}.
     */
    public static double[][] hitCelebrateCamera(int targetHole, int facing) {
        double[] h = holeOffset(targetHole, facing);
        double len = Math.max(1e-6, Math.hypot(h[0], h[1]));
        double hx = h[0] / len, hz = h[1] / len;
        double px = -hz, pz = hx;
        double side = targetHole == 1 ? -1.0 : 1.0;
        double fx = hx * 0.25;
        double fy = DECK_Y + 1.08;
        double fz = hz * 0.25;
        double camY = DECK_Y + 1.48;
        double fwd = 2.05;
        double off = 2.60;
        return new double[][]{
                {fx, fy, fz},
                {hx * fwd + px * off * side, camY, hz * fwd + pz * off * side},
                {hx * fwd - px * off * side, camY, hz * fwd - pz * off * side}
        };
    }

    /**
     * Pure geometric camera candidates for the DODGE_TAUNT 90-degree side-scrolling fighting view:
     * returns {focus[3], eyeSideA[3], eyeSideB[3]} relative to cabinet bottom center.
     * Height is kept low (DECK_Y + 1.34) for a crisp 6..12 deg eye-level side silhouette.
     */
    public static double[][] kickSideCamera(int realHole, int facing, double[] kickerLocalPos, double distance) {
        double[] s = strikeAxis(realHole, facing);
        double ax = -s[1], az = s[0];
        double bx = s[1], bz = -s[0];
        double kx = kickerLocalPos != null ? kickerLocalPos[0] : -s[0] * 0.55;
        double kz = kickerLocalPos != null ? kickerLocalPos[2] : -s[1] * 0.55;
        double fx = kx * 0.50;
        double fy = DECK_Y + 0.90;
        double fz = kz * 0.50;
        double camY = DECK_Y + 1.34;
        return new double[][]{
                {fx, fy, fz},
                {fx + ax * distance, camY, fz + az * distance},
                {fx + bx * distance, camY, fz + bz * distance}
        };
    }

    /**
     * Extended low-pitch side-view candidate list for DODGE_TAUNT (strictly horizontal flips &
     * modest azimuth/distance tweaks; never escalates into an overhead God view).
     */
    public static double[][] kickCameraCandidates(int realHole, int facing, double[] kickerLocalPos) {
        double[] s = strikeAxis(realHole, facing);
        double kx = kickerLocalPos != null ? kickerLocalPos[0] : -s[0] * 0.55;
        double kz = kickerLocalPos != null ? kickerLocalPos[2] : -s[1] * 0.55;
        double fx = kx * 0.50;
        double fy = DECK_Y + 0.90;
        double fz = kz * 0.50;
        double[] perpR = {-s[1], s[0]};
        double[] angles = {0, 15, -15};
        double[][] out = new double[1 + angles.length * 2 + 2][3];
        out[0] = new double[]{fx, fy, fz};
        int idx = 1;
        for (int i = 0; i < angles.length; i++) {
            double dist = i == 0 ? 3.65 : 3.55;
            double camY = i == 0 ? DECK_Y + 1.34 : DECK_Y + 1.36;
            double rad = Math.toRadians(angles[i]);
            double c = Math.cos(rad), sn = Math.sin(rad);
            // Primary perpendicular side, then mirrored opposite side.
            double rdx = perpR[0] * c + s[0] * sn;
            double rdz = perpR[1] * c + s[1] * sn;
            double ldx = -perpR[0] * c + s[0] * sn;
            double ldz = -perpR[1] * c + s[1] * sn;
            out[idx++] = new double[]{fx + rdx * dist, camY, fz + rdz * dist};
            out[idx++] = new double[]{fx + ldx * dist, camY, fz + ldz * dist};
        }
        out[idx++] = new double[]{fx + perpR[0] * 3.05, DECK_Y + 1.28, fz + perpR[1] * 3.05};
        out[idx++] = new double[]{fx - perpR[0] * 3.05, DECK_Y + 1.28, fz - perpR[1] * 3.05};
        return out;
    }

    /**
     * Low oblique rear-side camera candidates for MAID_BONK: framed 35..55 deg off the attacker's
     * back so the maid sneaking behind and slamming the mallet vertically is unmistakably clear.
     */
    public static double[][] bonkCameraCandidates(int realHole, int strikeHole, int facing) {
        double[] hAtk = holeOffset(strikeHole, facing);
        double aLen = Math.max(1e-6, Math.hypot(hAtk[0], hAtk[1]));
        double atkFwdX = hAtk[0] / aLen, atkFwdZ = hAtk[1] / aLen;
        double rearX = -atkFwdX, rearZ = -atkFwdZ;
        double sideR_X = -atkFwdZ, sideR_Z = atkFwdX;
        double side = realHole == 1 ? -1.0 : 1.0;
        double fx = rearX * 0.28;
        double fy = DECK_Y + 0.96;
        double fz = rearZ * 0.28;
        double[][] specs = {
                {45, 3.50, DECK_Y + 1.50},
                {35, 3.40, DECK_Y + 1.48},
                {55, 3.40, DECK_Y + 1.54},
                {45, 2.85, DECK_Y + 1.42}
        };
        double[][] out = new double[1 + specs.length * 2][3];
        out[0] = new double[]{fx, fy, fz};
        int idx = 1;
        for (double[] sp : specs) {
            double rad = Math.toRadians(sp[0]);
            double c = Math.cos(rad), sn = Math.sin(rad);
            double dist = sp[1], camY = sp[2];
            for (int flip = 0; flip < 2; flip++) {
                double sgn = side * (flip == 0 ? 1.0 : -1.0);
                double vx = rearX * c + sideR_X * sn * sgn;
                double vz = rearZ * c + sideR_Z * sn * sgn;
                out[idx++] = new double[]{fx + vx * dist, camY, fz + vz * dist};
            }
        }
        return out;
    }

    /**
     * Picks the clearest low-pitch eye-level camera from {@code candidates[1..n]} around {@code candidates[0]}.
     * Always tries mirrored opposite sides and angled low candidates first; never escalates to an overhead view.
     */
    public static double[] chooseSideCamera(double[][] candidates, java.util.function.Predicate<double[]> isClear) {
        if (candidates == null || candidates.length < 2) {
            return new double[]{0, DECK_Y + 1.4, 3.6};
        }
        if (isClear == null) {
            return candidates[1];
        }
        for (int i = 1; i < candidates.length; i++) {
            if (isClear.test(candidates[i])) {
                return candidates[i];
            }
        }
        double[] focus = candidates[0];
        double[] sideA = candidates[1];
        double[] sideB = candidates.length > 2 ? candidates[2] : sideA;
        for (double[] side : new double[][]{sideA, sideB}) {
            double rx = side[0] - focus[0], ry = side[1] - focus[1], rz = side[2] - focus[2];
            for (double scale : new double[]{0.78, 0.62}) {
                double[] closer = new double[]{focus[0] + rx * scale, focus[1] + ry * 0.90, focus[2] + rz * scale};
                if (isClear.test(closer)) {
                    return closer;
                }
            }
        }
        return sideA;
    }

    /**
     * Stage 1 WINE_FOX_TAIL_WHIP front 3/4 eye-level portrait candidates (WHIP_EMERGE .. WHIP_COIL):
     * framed cleanly in front of the smug fox showing hands-on-hips, chest out, and perked tail.
     */
    public static double[][] whipFrontCameraCandidates(int realHole, int facing) {
        double[] fox = counterPosition(realHole, realHole, facing, AnimationVariant.WINE_FOX_TAIL_WHIP, WHIP_PLANT);
        double yawRad = Math.toRadians(whipYaw(realHole, facing, WHIP_PROUD));
        double fwdX = -Math.sin(yawRad), fwdZ = Math.cos(yawRad);
        double rightX = -fwdZ, rightZ = fwdX;
        double fx = fox[0] * 0.92;
        double fy = DECK_Y + 0.92;
        double fz = fox[2] * 0.92;
        // Prefer the front oblique side away from the central attacker so nothing obscures the fox.
        double cross = fwdX * (-fox[2]) - fwdZ * (-fox[0]);
        double open = cross >= 0 ? -1.0 : 1.0;
        double[][] specs = {
                {28, 3.10, DECK_Y + 1.32},
                {42, 3.15, DECK_Y + 1.34},
                {14, 3.00, DECK_Y + 1.30},
                {32, 2.80, DECK_Y + 1.26}
        };
        double[][] shots = new double[1 + specs.length * 2][3];
        shots[0] = new double[]{fx, fy, fz};
        int idx = 1;
        for (double[] sp : specs) {
            double rad = Math.toRadians(sp[0]);
            double c = Math.cos(rad), sn = Math.sin(rad);
            double dist = sp[1], camY = sp[2];
            for (int flip = 0; flip < 2; flip++) {
                double sgn = open * (flip == 0 ? 1.0 : -1.0);
                double vx = fwdX * c + rightX * sn * sgn;
                double vz = fwdZ * c + rightZ * sn * sgn;
                shots[idx++] = new double[]{fx + vx * dist, camY, fz + vz * dist};
            }
        }
        return shots;
    }

    private static final int[] WHIP_ANGLES = {80, 115, 50, 145};

    /**
     * Stage 2 WINE_FOX_TAIL_WHIP sweep candidates (WHIP_COIL .. WHIP_LAUNCH):
     * low 3/4 side view (dist 4.05, height DECK_Y + 1.80, ~13.2 deg pitch) framing the full tail arc & victim.
     */
    public static double[][] whipCameraCandidates(int realHole, int facing) {
        double[] fox = counterPosition(realHole, realHole, facing, AnimationVariant.WINE_FOX_TAIL_WHIP, WHIP_HOLD);
        double[] along = whipTangent(realHole, facing);
        double[] fan = whipTip(realHole, facing, (WHIP_SNAP + WHIP_CONTACT) * .5F);
        double fx = .48*fox[0] + .14*fan[0], fz = .48*fox[2] + .14*fan[2];
        double[] hold = whipTip(realHole, facing, WHIP_HOLD);
        double open = Math.copySign(1, along[0]*(hold[2]+fan[2]) - along[1]*(hold[0]+fan[0]));
        double[][] shots = new double[9][3];
        shots[0] = new double[]{fx, DECK_Y + 0.85, fz};
        for (int i = 0; i < 8; i++) {
            double angle = Math.toRadians(open * (i%2 == 0 ? 1 : -1) * WHIP_ANGLES[i/2]);
            double dist = 4.05 - 0.05 * (i / 2);
            double side = Math.sin(angle) * dist, forward = Math.cos(angle) * dist;
            shots[i+1][0] = fx + along[0]*forward - along[1]*side;
            shots[i+1][1] = DECK_Y + 1.80 - 0.04 * (i / 2);
            shots[i+1][2] = fz + along[1]*forward + along[0]*side;
        }
        return shots;
    }

    public static int clearWhipCamera(double[][] shots, java.util.function.IntPredicate clear) {
        for (int i = 1; i < shots.length; i++) {
            if (Math.hypot(shots[i][0]-shots[0][0], shots[i][2]-shots[0][2]) > 2.2 && clear.test(i)) return i;
        }
        return -1;
    }

    public static double[] counterPosition(int hole, int strike, int yaw, AnimationVariant variant, double tick) {
        boolean fox = variant.isTailWhip(), bonk = variant == AnimationVariant.MAID_BONK;
        double[] h = holeOffset(hole,yaw), v = direction(bonk ? strike : hole,yaw);
        if (fox) {
            // Clear the rim before stepping sideways, then plant through the pose and sweep.
            double u = progress(tick, WHIP_EMERGE, WHIP_PLANT);
            double stride = progress(tick, WHIP_EMERGE + 6, WHIP_PLANT);
            double ease = stride * stride * (3.0 - 2.0 * stride);
            double land = progress(tick, WHIP_LAUNCH, WHIP_LAND);
            double landEase = land * land * (3.0 - 2.0 * land);
            double sideShift = WHIP_SIDE * (1.0 - landEase);
            double reach = WHIP_REACH;
            double x = h[0] * (1.0 - ease) + (reach * v[0] - v[1] * sideShift) * ease;
            double z = h[1] * (1.0 - ease) + (reach * v[1] + v[0] * sideShift) * ease;
            double y = FLOOR_Y + (PODIUM - FLOOR_Y) * u + 5.6 * u * (1.0 - u);
            return new double[]{x * (1.0 - landEase), y * (1.0 - landEase) + PODIUM * landEase, z * (1.0 - landEase)};
        }
        if (!bonk) {
            // DODGE_TAUNT Rider Kick:
            // [IMPACT..KICK_CROUCH_END]: crouch & leap high up to attacker chest height.
            // [KICK_SNAP..KICK_CONTACT]: clear 10-tick horizontal flying kick dash toward attacker chest.
            // [KICK_CONTACT..KICK_LAUNCH]: hold foot planted flush against attacker chest (8-tick hitstop).
            // [KICK_LAUNCH..KICK_LAND]: stylish rebound back onto central podium.
            double rise = progress(tick, IMPACT, KICK_CROUCH_END);
            double dash = progress(tick, KICK_SNAP, KICK_CONTACT);
            double dashEase = 1.0 - Math.pow(1.0 - dash, 2.1);
            double land = progress(tick, KICK_LAUNCH, KICK_LAND);
            double landEase = land * land * (3.0 - 2.0 * land);
            double holdDist = 0.90; // hip 0.90 from center -> straight right leg (~0.72) touches chest flush
            double leapX = h[0] * (1.0 - 0.12 * rise);
            double leapZ = h[1] * (1.0 - 0.12 * rise);
            double kickX = leapX * (1.0 - dashEase) + (holdDist * v[0]) * dashEase;
            double kickZ = leapZ * (1.0 - dashEase) + (holdDist * v[1]) * dashEase;
            double kickY;
            if (tick < KICK_CROUCH_END) {
                double emergeU = progress(tick, IMPACT, EMERGE);
                double leapU = progress(tick, EMERGE, KICK_CROUCH_END);
                kickY = FLOOR_Y + (DECK_Y - 0.25 - FLOOR_Y) * emergeU
                        + (PODIUM + 0.30 - (DECK_Y - 0.25)) * (leapU * leapU * (3.0 - 2.0 * leapU));
            } else {
                kickY = PODIUM + 0.30 + 0.18 * Math.sin(Math.PI * dash);
            }
            if (land > 0) {
                double backHop = 0.72 * Math.sin(Math.PI * land);
                double arc = 0.45 * Math.sin(Math.PI * land);
                double rx = kickX * (1.0 - landEase) + (backHop * v[0]) * (1.0 - landEase * 0.3);
                double rz = kickZ * (1.0 - landEase) + (backHop * v[1]) * (1.0 - landEase * 0.3);
                // Smoothly finish cleanly at podium center.
                return new double[]{
                        rx * (1.0 - landEase),
                        kickY * (1.0 - landEase) + PODIUM * landEase + arc,
                        rz * (1.0 - landEase)
                };
            }
            return new double[]{kickX, Math.max(FLOOR_Y, kickY), kickZ};
        }
        double u = progress(tick,EMERGE,COUNTER), land = progress(tick,LAUNCH,LAND);
        double arc = .84*Math.sin(Math.PI*u);
        double reach = -.65;
        double x = h[0]*(1-u)+reach*v[0]*u-v[1]*arc;
        double z = h[1]*(1-u)+reach*v[1]*u+v[0]*arc;
        double y = FLOOR_Y+(PODIUM-FLOOR_Y)*progress(tick,IMPACT,EMERGE)
                + .13*u+1.2*u*(1-u);
        return new double[]{x*(1-land),y*(1-land)+PODIUM*land,z*(1-land)};
    }

    public static double[] counterContact(int hole, int strike, int yaw, AnimationVariant variant, double tick) {
        boolean bonk = variant == AnimationVariant.MAID_BONK;
        boolean fox = variant.isTailWhip();
        double[] p = counterPosition(hole,strike,yaw,variant,tick), v = direction(bonk ? strike : hole,yaw);
        if (bonk) {
            return new double[]{p[0]+v[0]*.51, p[1]+1.43, p[2]+v[1]*.51};
        }
        if (fox) {
            return new double[]{0.0, CHEST, 0.0};
        }
        // Flying kick contact is right at the central attacker's chest center.
        return new double[]{v[0] * 0.16, CHEST, v[1] * 0.16};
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
