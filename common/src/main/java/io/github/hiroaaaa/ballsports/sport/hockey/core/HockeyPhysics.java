package io.github.hiroaaaa.ballsports.sport.hockey.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java 8 high-speed swept-sphere/capsule CCD hockey puck physics engine.
 * - Ultra-low ice sliding friction so passes and shots glide fast down the sheet.
 * - High-elasticity arena boards (0.85 restitution, 0.96 tangent keep) for crisp bank passes.
 * - Heavy flat vulcanized rubber landing damping (0.18 vertical bounce) so saucer/slap shots settle flat.
 * - Substepped continuous collision guarantees zero tunneling up to 55 m/s against boards, posts, crossbar, and nets.
 */
public final class HockeyPhysics {
    public static final double TICK_DT = 0.05;
    public static final double MAX_SPEED = 55.0;
    public static final int DEFAULT_SUBSTEPS = 10;
    public static final int MAX_SUBSTEPS = 48;

    public static final double GRAVITY = 12.2;
    public static final double AIR_DRAG_QUADRATIC = 0.012;

    public static final double ICE_SLIDE_DECEL = 1.05;
    public static final double ICE_SLIDE_DRAG = 0.032;
    public static final double ICE_BOUNCE_RESTITUTION = 0.18;
    public static final double BOUNCE_SLEEP_SPEED = 1.25;
    public static final double STOP_SPEED_EPS = 0.06;

    public static final double BOARD_RESTITUTION = 0.85;
    public static final double BOARD_TANGENT_KEEP = 0.96;
    public static final double ROOF_RESTITUTION = 0.35;
    public static final double POST_RESTITUTION = 0.80;
    public static final double POST_TANGENT_KEEP = 0.92;
    public static final double NET_RESTITUTION = 0.14;
    public static final double NET_TANGENT_KEEP = 0.25;
    public static final double NET_DRAG_DECEL = 15.0;

    /** Native MC block slipperiness for HockeyIceBlock (between stone 0.60 and vanilla ice 0.98). */
    public static final float ICE_BLOCK_SLIPPERINESS = 0.92F;
    /** Client-side horizontal velocity retention factor per tick during a sneaking Hockey Stop. */
    public static final double HOCKEY_STOP_BRAKE_FACTOR = 0.72;
    public static final double HOCKEY_STOP_MIN_SPEED = 0.05;

    private HockeyPhysics() {
    }

    public enum EventKind {
        ICE_LAND,
        BOARD_HIT,
        POST_HIT,
        NET_HIT,
        GOAL_SCORED
    }

    public static final class Event {
        public final EventKind kind;
        public final double u;
        public final double y;
        public final double w;
        public final double intensity;
        public final int goalSide;
        public final double speedAtEvent;

        public Event(EventKind kind, double u, double y, double w,
                     double intensity, int goalSide, double speedAtEvent) {
            this.kind = kind;
            this.u = u;
            this.y = y;
            this.w = w;
            this.intensity = intensity;
            this.goalSide = goalSide;
            this.speedAtEvent = speedAtEvent;
        }
    }

    public static final class PuckState {
        public double u;
        public double y;
        public double w;
        public double vu;
        public double vy;
        public double vw;
        public float yawDeg;
        public float spinYawPerSec;
        public boolean onIce;
        public boolean inNet;
        public int scoredGoalSide;

        public void setPosition(double u, double y, double w) {
            this.u = u;
            this.y = y;
            this.w = w;
        }

        public void setVelocity(double vu, double vy, double vw) {
            this.vu = vu;
            this.vy = vy;
            this.vw = vw;
        }

        public double speed() {
            return Math.sqrt(vu * vu + vy * vy + vw * vw);
        }

        public double horizontalSpeed() {
            return Math.hypot(vu, vw);
        }

        public void clampSpeed() {
            double sp = speed();
            if (sp > MAX_SPEED) {
                double k = MAX_SPEED / sp;
                vu *= k;
                vy *= k;
                vw *= k;
            }
        }
    }

    public static final class Scratch {
        boolean hasHit;
        double bestT;
        double bestNu;
        double bestNy;
        double bestNw;
        EventKind bestKind;
        int bestGoalSide;

        void resetHit() {
            hasHit = false;
            bestT = 2.0;
        }

        void consider(double t, double nu, double ny, double nw, EventKind kind, int goalSide) {
            if (t >= -1.0e-7 && t <= 1.0 + 1.0e-7 && (!hasHit || t < bestT)) {
                hasHit = true;
                bestT = Math.max(0.0, Math.min(1.0, t));
                bestNu = nu;
                bestNy = ny;
                bestNw = nw;
                bestKind = kind;
                bestGoalSide = goalSide;
            }
        }
    }

    /**
     * Client-safe pure damping helper for the sneaking Hockey Stop mechanic on {@code HockeyIceBlock}.
     * Returns [nextVx, nextVz]. Braking only reduces speed so the server never rubber-bands the player.
     */
    public static double[] applyHockeyStopDamping(double vx, double vz, boolean sneaking,
                                                  boolean onHockeyIce, double[] outPair) {
        double[] res = outPair != null && outPair.length >= 2 ? outPair : new double[2];
        double horiz = Math.hypot(vx, vz);
        if (sneaking && onHockeyIce && horiz > 1.0e-4) {
            double next = horiz * HOCKEY_STOP_BRAKE_FACTOR;
            if (next < 0.008) {
                res[0] = 0.0;
                res[1] = 0.0;
            } else {
                double k = next / horiz;
                res[0] = vx * k;
                res[1] = vz * k;
            }
        } else {
            res[0] = vx;
            res[1] = vz;
        }
        return res;
    }

    public static int computeSubsteps(double speed, double puckRadius) {
        double safeR = Math.max(0.08, puckRadius);
        int dynamic = (int) Math.ceil((speed * TICK_DT) / (safeR * 0.45));
        return Math.max(DEFAULT_SUBSTEPS, Math.min(MAX_SUBSTEPS, dynamic));
    }

    public static List<Event> stepTick(PuckState s, HockeyRinkSpec rink, boolean detectGoals) {
        List<Event> out = new ArrayList<Event>(4);
        stepTick(s, rink, detectGoals, out, new Scratch());
        return out;
    }

    public static void stepTick(PuckState s, HockeyRinkSpec rink, boolean detectGoals,
                                List<Event> outEvents, Scratch sc) {
        stepTick(s, rink, detectGoals, outEvents, sc, null);
    }

    public interface Interceptor {
        boolean intercept(PuckState puck, double dt);
    }

    public static void stepTick(PuckState s, HockeyRinkSpec rink, boolean detectGoals,
                                List<Event> outEvents, Scratch sc, Interceptor keeper) {
        outEvents.clear();
        s.clampSpeed();
        int steps = computeSubsteps(s.speed(), rink.puckRadius);
        double dt = TICK_DT / steps;
        for (int i = 0; i < steps; i++) {
            if (keeper != null && keeper.intercept(s, dt)) break;
            stepSubstep(s, rink, dt, detectGoals, outEvents, sc);
        }
    }

    /** Lightweight client-side prediction sharing exact ice slide / air drag / gravity constants. */
    public static void stepClientPrediction(PuckState s, HockeyRinkSpec rink) {
        if (rink == null) {
            double cy = HockeyRinkSpec.DEFAULT_PUCK_HEIGHT * 0.5;
            if (s.onIce) {
                applyIceFriction(s, TICK_DT);
            } else {
                applyAirForces(s, TICK_DT);
            }
            s.u += s.vu * TICK_DT;
            s.y += s.vy * TICK_DT;
            s.w += s.vw * TICK_DT;
            if (s.y <= cy) {
                s.y = cy;
                s.vy = 0.0;
                s.onIce = true;
            }
            s.yawDeg += s.spinYawPerSec * (float) TICK_DT;
            return;
        }
        Scratch sc = new Scratch();
        List<Event> sink = new ArrayList<Event>(2);
        stepTick(s, rink, false, sink, sc);
    }

    private static void stepSubstep(PuckState s, HockeyRinkSpec r, double dt,
                                    boolean detectGoals, List<Event> events, Scratch sc) {
        double pr = r.puckRadius;
        double cy = r.puckCenterY;
        double gU = r.goalPlaneAbsU();
        s.clampSpeed();

        boolean insidePocket = Math.abs(s.u) > gU && Math.abs(s.w) <= r.halfGoalWidth && s.y <= r.goalHeight;
        s.inNet = insidePocket;

        if (s.onIce && Math.abs(s.y - cy) <= 1.0e-3 && s.vy <= 0.0) {
            s.y = cy;
            s.vy = 0.0;
            applyIceFriction(s, dt);
        } else {
            s.onIce = false;
            applyAirForces(s, dt);
        }
        if (insidePocket) {
            double sp = s.speed();
            if (sp > STOP_SPEED_EPS) {
                double drop = NET_DRAG_DECEL * dt;
                double k = Math.max(0.0, sp - drop) / sp;
                s.vu *= k;
                s.vy *= k;
                s.vw *= k;
            } else {
                s.vu = 0.0;
                s.vy = 0.0;
                s.vw = 0.0;
            }
        }
        s.yawDeg += s.spinYawPerSec * (float) dt;
        s.spinYawPerSec *= (float) Math.max(0.0, 1.0 - (s.onIce ? 1.2 : 0.4) * dt);

        double remDt = dt;
        for (int bounce = 0; bounce < 4 && remDt > 1.0e-7; bounce++) {
            double du = s.vu * remDt;
            double dy = s.vy * remDt;
            double dw = s.vw * remDt;
            sc.resetHit();

            // 1. Ice surface plane
            if (dy < 0.0 && s.y + dy < cy) {
                double t = (cy - s.y) / dy;
                sc.consider(t, 0.0, 1.0, 0.0, EventKind.ICE_LAND, 0);
            }
            // 2. Arena overhead safety containment cap
            double maxY = insidePocket ? (r.goalHeight - pr) : (r.wallHeight - cy);
            if (dy > 0.0 && s.y + dy > maxY) {
                double t = (maxY - s.y) / dy;
                sc.consider(t, 0.0, -1.0, 0.0, insidePocket ? EventKind.NET_HIT : EventKind.BOARD_HIT, 0);
            }
            // 3. Side containment (boards in rink; side nets inside pocket)
            double sideLimit = insidePocket ? (r.halfGoalWidth - pr) : (r.halfWidth - pr);
            EventKind sideKind = insidePocket ? EventKind.NET_HIT : EventKind.BOARD_HIT;
            if (dw < 0.0 && s.w + dw < -sideLimit) {
                double t = (-sideLimit - s.w) / dw;
                sc.consider(t, 0.0, 0.0, 1.0, sideKind, 0);
            } else if (dw > 0.0 && s.w + dw > sideLimit) {
                double t = (sideLimit - s.w) / dw;
                sc.consider(t, 0.0, 0.0, -1.0, sideKind, 0);
            }
            // 4. Both end boards (with clean goal-mouth cutout) + goal posts/crossbar + pocket back nets
            testEndAndGoal(s, r, du, dy, dw, sc);

            if (!sc.hasHit) {
                s.u += du;
                s.y += dy;
                s.w += dw;
                break;
            }

            double hitT = sc.bestT;
            s.u += du * hitT;
            s.y += dy * hitT;
            s.w += dw * hitT;
            // Small positional skin separation prevents sticky re-collisions
            s.u += sc.bestNu * 1.0e-4;
            s.y += sc.bestNy * 1.0e-4;
            s.w += sc.bestNw * 1.0e-4;

            double vn = s.vu * sc.bestNu + s.vy * sc.bestNy + s.vw * sc.bestNw;
            double intensity = Math.abs(vn);
            if (vn < 0.0) {
                double rest;
                double tangKeep;
                if (sc.bestKind == EventKind.ICE_LAND) {
                    if (-vn <= BOUNCE_SLEEP_SPEED) {
                        s.y = cy;
                        s.vy = 0.0;
                        s.onIce = true;
                        remDt *= (1.0 - hitT);
                        continue;
                    }
                    rest = ICE_BOUNCE_RESTITUTION;
                    tangKeep = 0.94;
                } else if (sc.bestKind == EventKind.POST_HIT) {
                    rest = POST_RESTITUTION;
                    tangKeep = POST_TANGENT_KEEP;
                } else if (sc.bestKind == EventKind.NET_HIT) {
                    rest = NET_RESTITUTION;
                    tangKeep = NET_TANGENT_KEEP;
                } else {
                    rest = sc.bestNy < -0.5 ? ROOF_RESTITUTION : BOARD_RESTITUTION;
                    tangKeep = BOARD_TANGENT_KEEP;
                }
                double tu = s.vu - vn * sc.bestNu;
                double ty = s.vy - vn * sc.bestNy;
                double tw = s.vw - vn * sc.bestNw;
                s.vu = tu * tangKeep - vn * rest * sc.bestNu;
                s.vy = ty * tangKeep - vn * rest * sc.bestNy;
                s.vw = tw * tangKeep - vn * rest * sc.bestNw;
                if (sc.bestKind == EventKind.BOARD_HIT && Math.abs(sc.bestNy) < 0.5) {
                    s.spinYawPerSec += (float) ((tu * sc.bestNw - tw * sc.bestNu) * 35.0);
                }
                if (intensity > 0.85) {
                    events.add(new Event(sc.bestKind, s.u, s.y, s.w, intensity, sc.bestGoalSide, s.speed()));
                }
            }
            remDt *= (1.0 - hitT);
        }

        // Strict post-substep invariant containment clamp (zero tunneling at any velocity or angle).
        enforceContainment(s, r);

        // Goal scoring check: ENTIRE puck must have crossed the goal line inside the opening.
        if (detectGoals && s.scoredGoalSide == HockeyRinkSpec.GOAL_NONE) {
            if (Math.abs(s.u) - pr >= gU && Math.abs(s.w) <= r.halfGoalWidth - r.postRadius
                    && s.y <= r.goalHeight - r.postRadius) {
                int side = s.u > 0.0 ? HockeyRinkSpec.GOAL_BLUE_END : HockeyRinkSpec.GOAL_RED_END;
                s.scoredGoalSide = side;
                events.add(new Event(EventKind.GOAL_SCORED, s.u, s.y, s.w, s.speed(), side, s.speed()));
            }
        }
    }

    private static void testEndAndGoal(PuckState s, HockeyRinkSpec r, double du, double dy, double dw, Scratch sc) {
        double pr = r.puckRadius;
        double gU = r.goalPlaneAbsU();
        double postR = r.postRadius + pr;

        for (int side = -1; side <= 1; side += 2) {
            double ds = side;
            double goalU = ds * gU;

            // Cylindrical left & right vertical goal posts
            testVerticalPost(s.u, s.y, s.w, du, dy, dw, goalU, -r.halfGoalWidth, r.goalHeight, postR, side, sc);
            testVerticalPost(s.u, s.y, s.w, du, dy, dw, goalU, r.halfGoalWidth, r.goalHeight, postR, side, sc);
            // Cylindrical top horizontal crossbar
            testCrossbar(s.u, s.y, s.w, du, dy, dw, goalU, r.goalHeight, r.halfGoalWidth, postR, side, sc);

            // End board plane at |u| = gU - pr (solid outside the clear goal mouth!)
            double wallU = ds * (gU - pr);
            boolean movingTowardEnd = du * ds > 0.0;
            if (movingTowardEnd && s.u * ds <= gU - pr + 1.0e-4 && (s.u + du) * ds > gU - pr) {
                double t = (wallU - s.u) / du;
                if (t >= -1.0e-7 && t <= 1.0 + 1.0e-7) {
                    double hy = s.y + dy * Math.max(0.0, t);
                    double hw = s.w + dw * Math.max(0.0, t);
                    if (!r.isClearGoalMouth(hy, hw, pr * 0.15)) {
                        sc.consider(t, -ds, 0.0, 0.0, EventKind.BOARD_HIT, side);
                    }
                }
            }

            // Goal pocket back net wall
            double backU = ds * (gU + r.goalDepth - pr);
            if (movingTowardEnd && s.u * ds >= gU - pr && (s.u + du) * ds > gU + r.goalDepth - pr) {
                double t = (backU - s.u) / du;
                sc.consider(t, -ds, 0.0, 0.0, EventKind.NET_HIT, side);
            }
        }
    }

    private static void testVerticalPost(double u0, double y0, double w0, double du, double dy, double dw,
                                         double pu, double pw, double postHeight, double rad, int side, Scratch sc) {
        double ox = u0 - pu;
        double oz = w0 - pw;
        double a = du * du + dw * dw;
        if (a < 1.0e-10) {
            return;
        }
        double b = 2.0 * (ox * du + oz * dw);
        double c = ox * ox + oz * oz - rad * rad;
        double disc = b * b - 4.0 * a * c;
        if (disc < 0.0) {
            return;
        }
        double t = (-b - Math.sqrt(disc)) / (2.0 * a);
        if (t < -1.0e-7 || t > 1.0 + 1.0e-7) {
            return;
        }
        double hy = y0 + dy * Math.max(0.0, t);
        if (hy < 0.0 || hy > postHeight + rad * 0.3) {
            return;
        }
        double nu = (u0 + du * Math.max(0.0, t)) - pu;
        double nw = (w0 + dw * Math.max(0.0, t)) - pw;
        double len = Math.hypot(nu, nw);
        if (len > 1.0e-6) {
            sc.consider(t, nu / len, 0.0, nw / len, EventKind.POST_HIT, side);
        }
    }

    private static void testCrossbar(double u0, double y0, double w0, double du, double dy, double dw,
                                     double pu, double py, double halfLenW, double rad, int side, Scratch sc) {
        double ox = u0 - pu;
        double oy = y0 - py;
        double a = du * du + dy * dy;
        if (a < 1.0e-10) {
            return;
        }
        double b = 2.0 * (ox * du + oy * dy);
        double c = ox * ox + oy * oy - rad * rad;
        double disc = b * b - 4.0 * a * c;
        if (disc < 0.0) {
            return;
        }
        double t = (-b - Math.sqrt(disc)) / (2.0 * a);
        if (t < -1.0e-7 || t > 1.0 + 1.0e-7) {
            return;
        }
        double hw = w0 + dw * Math.max(0.0, t);
        if (Math.abs(hw) > halfLenW + rad * 0.3) {
            return;
        }
        double nu = (u0 + du * Math.max(0.0, t)) - pu;
        double ny = (y0 + dy * Math.max(0.0, t)) - py;
        double len = Math.hypot(nu, ny);
        if (len > 1.0e-6) {
            sc.consider(t, nu / len, ny / len, 0.0, EventKind.POST_HIT, side);
        }
    }

    private static void enforceContainment(PuckState s, HockeyRinkSpec r) {
        double pr = r.puckRadius;
        double cy = r.puckCenterY;
        double gU = r.goalPlaneAbsU();
        if (s.y < cy) {
            s.y = cy;
            if (s.vy < 0.0) s.vy = 0.0;
            s.onIce = true;
        }
        boolean inMouth = r.isClearGoalMouth(s.y, s.w, pr * 0.1);
        if (Math.abs(s.u) > gU - pr && !inMouth) {
            // Outside goal mouth: clamp firmly onto rink end wall
            if (Math.abs(s.u) <= gU + 0.01) {
                double ds = Math.signum(s.u);
                s.u = ds * (gU - pr);
                if (s.vu * ds > 0.0) s.vu = -s.vu * BOARD_RESTITUTION;
            } else {
                // Inside pocket: clamp strictly to side/top/back nets
                double sideCap = r.halfGoalWidth - pr;
                if (s.w > sideCap) { s.w = sideCap; if (s.vw > 0.0) s.vw = -s.vw * NET_RESTITUTION; }
                if (s.w < -sideCap) { s.w = -sideCap; if (s.vw < 0.0) s.vw = -s.vw * NET_RESTITUTION; }
                double topCap = r.goalHeight - pr;
                if (s.y > topCap) { s.y = topCap; if (s.vy > 0.0) s.vy = -s.vy * NET_RESTITUTION; }
            }
        }
        double backCap = gU + r.goalDepth - pr;
        if (s.u > backCap) { s.u = backCap; if (s.vu > 0.0) s.vu = -s.vu * NET_RESTITUTION; }
        if (s.u < -backCap) { s.u = -backCap; if (s.vu < 0.0) s.vu = -s.vu * NET_RESTITUTION; }
        double wCap = Math.abs(s.u) > gU ? (r.halfGoalWidth - pr) : (r.halfWidth - pr);
        if (s.w > wCap) { s.w = wCap; if (s.vw > 0.0) s.vw = -s.vw * (Math.abs(s.u) > gU ? NET_RESTITUTION : BOARD_RESTITUTION); }
        if (s.w < -wCap) { s.w = -wCap; if (s.vw < 0.0) s.vw = -s.vw * (Math.abs(s.u) > gU ? NET_RESTITUTION : BOARD_RESTITUTION); }
        double yCap = Math.abs(s.u) > gU ? (r.goalHeight - pr) : (r.wallHeight - cy);
        if (s.y > yCap) { s.y = yCap; if (s.vy > 0.0) s.vy = -s.vy * (Math.abs(s.u) > gU ? NET_RESTITUTION : ROOF_RESTITUTION); }
    }

    private static void applyIceFriction(PuckState s, double dt) {
        double h = s.horizontalSpeed();
        if (h <= STOP_SPEED_EPS) {
            s.vu = 0.0;
            s.vw = 0.0;
            return;
        }
        double decel = ICE_SLIDE_DECEL + ICE_SLIDE_DRAG * h;
        double next = Math.max(0.0, h - decel * dt);
        double k = next / h;
        s.vu *= k;
        s.vw *= k;
    }

    private static void applyAirForces(PuckState s, double dt) {
        double sp = s.speed();
        if (sp > 1.0e-5) {
            double drag = AIR_DRAG_QUADRATIC * sp * dt;
            double k = Math.max(0.0, 1.0 - drag);
            s.vu *= k;
            s.vy *= k;
            s.vw *= k;
        }
        s.vy -= GRAVITY * dt;
    }
}
