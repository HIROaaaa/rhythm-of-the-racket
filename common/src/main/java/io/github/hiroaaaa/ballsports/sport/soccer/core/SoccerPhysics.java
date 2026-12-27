package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Authoritative server-side soccer physics engine (pure Java 8, zero MC imports).
 * Units: 1 block = 1 meter, seconds. Runs high-frequency substepping (default 8 substeps/tick)
 * with continuous swept-sphere CCD against the ground, pitch walls, goalposts/crossbar capsules,
 * and damped goal nets so high-speed shots (up to 50 m/s) cannot tunnel through geometry.
 */
public final class SoccerPhysics {
    public static final double TICK_DT = 0.05;
    public static final int DEFAULT_SUBSTEPS = 8;
    public static final int MAX_SUBSTEPS = 24;
    public static final double GRAVITY = 11.5;
    public static final double AIR_DRAG_QUADRATIC = 0.022;
    public static final double MAGNUS_COEFF = 0.026;
    public static final double SPIN_DECAY_AIR = 0.35;
    public static final double SPIN_DECAY_GROUND = 2.6;
    public static final double MAX_SPIN = 36.0;
    public static final double MAX_SPEED = 50.0;

    public static final double GROUND_RESTITUTION = 0.56;
    public static final double GROUND_SLIDE_FRICTION = 5.6;
    public static final double GROUND_ROLL_DECEL = 3.1;
    public static final double GROUND_ROLL_DRAG = 0.24;
    public static final double BOUNCE_SLEEP_SPEED = 0.90;
    public static final double STOP_SPEED_EPS = 0.07;

    public static final double WALL_RESTITUTION = 0.62;
    public static final double WALL_TANGENT_KEEP = 0.88;
    public static final double POST_RESTITUTION = 0.78;
    public static final double POST_TANGENT_KEEP = 0.90;
    public static final double NET_RESTITUTION = 0.14;
    public static final double NET_TANGENT_KEEP = 0.26;
    public static final double NET_DRAG_DECEL = 14.0;

    private SoccerPhysics() {
    }

    public enum EventKind {
        GROUND_BOUNCE,
        WALL_HIT,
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
        public final int scoringTeam;

        public Event(EventKind kind, double u, double y, double w,
                     double intensity, int goalSide, int scoringTeam) {
            this.kind = kind;
            this.u = u;
            this.y = y;
            this.w = w;
            this.intensity = intensity;
            this.goalSide = goalSide;
            this.scoringTeam = scoringTeam;
        }
    }

    /** Ball state in field-local coordinates (u, y, w). */
    public static final class BallState {
        public double u;
        public double y;
        public double w;
        public double vu;
        public double vy;
        public double vw;
        public double wu;
        public double wy;
        public double ww;
        public boolean onGround;
        public boolean inNet;
        public int scoringTeam;

        public BallState() {
        }

        public BallState copy() {
            BallState c = new BallState();
            c.u = this.u;
            c.y = this.y;
            c.w = this.w;
            c.vu = this.vu;
            c.vy = this.vy;
            c.vw = this.vw;
            c.wu = this.wu;
            c.wy = this.wy;
            c.ww = this.ww;
            c.onGround = this.onGround;
            c.inNet = this.inNet;
            c.scoringTeam = this.scoringTeam;
            return c;
        }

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

        public void setSpin(double wu, double wy, double ww) {
            this.wu = wu;
            this.wy = wy;
            this.ww = ww;
        }

        public double speed() {
            return Math.sqrt(vu * vu + vy * vy + vw * vw);
        }

        public double horizontalSpeed() {
            return Math.hypot(vu, vw);
        }

        public void clampSpeedAndSpin() {
            clampSpeedAndSpin(MAX_SPEED);
        }

        public void clampKickSpeedAndSpin() {
            clampSpeedAndSpin(SoccerPossessionState.MAX_KICK_SPEED);
        }

        private void clampSpeedAndSpin(double limit) {
            double sp = speed();
            if (sp > limit) {
                double k = limit / sp;
                vu *= k;
                vy *= k;
                vw *= k;
            }
            double wsp = Math.sqrt(wu * wu + wy * wy + ww * ww);
            if (wsp > MAX_SPIN) {
                double k = MAX_SPIN / wsp;
                wu *= k;
                wy *= k;
                ww *= k;
            }
        }
    }

    /** Reusable zero-allocation scratch state for substep swept-sphere CCD queries. */
    public static final class Scratch {
        boolean hasHit;
        double bestT;
        double bestNu;
        double bestNy;
        double bestNw;
        EventKind bestKind;
        int bestGoalSide;

        double segDistSq;
        double segS;
        double px;
        double py;
        double pz;

        void resetHit() {
            hasHit = false;
            bestT = 2.0;
        }

        void consider(double t, double nu, double ny, double nw, EventKind kind, int goalSide) {
            if (!hasHit || t < bestT) {
                hasHit = true;
                bestT = t;
                bestNu = nu;
                bestNy = ny;
                bestNw = nw;
                bestKind = kind;
                bestGoalSide = goalSide;
            }
        }
    }

    public static int computeSubsteps(double speed, double radius) {
        double safeR = Math.max(0.08, radius);
        // Swept-sphere CCD handles exact continuous intersection; substeps stay <= ~1 radius/step.
        int dynamic = (int) Math.ceil((speed * TICK_DT) / (safeR * 0.90));
        return Math.max(DEFAULT_SUBSTEPS, Math.min(MAX_SUBSTEPS, dynamic));
    }

    /** Advances the ball by one 50ms server tick using dynamic substepping and swept-sphere CCD. */
    public static List<Event> stepTick(BallState state, SoccerFieldSpec field, boolean detectGoals) {
        List<Event> events = new ArrayList<Event>();
        stepTick(state, field, detectGoals, events, new Scratch());
        return events;
    }

    /** Zero-allocation overload reusing caller-owned event list and CCD scratch buffer. */
    public static void stepTick(BallState state, SoccerFieldSpec field, boolean detectGoals,
                                List<Event> outEvents, Scratch scratch) {
        stepTick(state, field, detectGoals, false, outEvents, scratch);
    }

    /**
     * Advances the ball by one 50ms tick. When {@code allowOutOfBounds} is true, physical rebound
     * walls sit at the outer perimeter fence beyond the 4-block turf buffer so balls naturally cross
     * the white boundary lines for throw-in / corner / goal-kick adjudication.
     */
    public static void stepTick(BallState state, SoccerFieldSpec field, boolean detectGoals,
                                boolean allowOutOfBounds, List<Event> outEvents, Scratch scratch) {
        stepTickScaled(state, field, detectGoals, allowOutOfBounds, 1.0, outEvents, scratch);
    }

    /**
     * Time-scaled authoritative server tick supporting ball-only local slow-motion during
     * guaranteed-goal closeups without modifying global server TPS / ServerTickRateManager.
     */
    public static void stepTickScaled(BallState state, SoccerFieldSpec field, boolean detectGoals,
                                      boolean allowOutOfBounds, double timeScale,
                                      List<Event> outEvents, Scratch scratch) {
        stepTickScaled(state, field, detectGoals, allowOutOfBounds, timeScale, outEvents, scratch, null);
    }

    /** Test moving contacts on the same substeps as the posts, before a goal becomes irreversible. */
    public interface Interceptor {
        boolean intercept(BallState ball, double dt);
    }

    public static void stepTickScaled(BallState state, SoccerFieldSpec field, boolean detectGoals,
                                      boolean allowOutOfBounds, double timeScale,
                                      List<Event> outEvents, Scratch scratch, Interceptor interceptor) {
        outEvents.clear();
        double safeScale = Math.max(0.05, Math.min(2.0, timeScale));
        int steps = Math.max(4, computeSubsteps(state.speed() * safeScale, field.ballRadius));
        double dt = (TICK_DT * safeScale) / steps;
        if (interceptor != null && interceptor.intercept(state, 0.0)) return;
        for (int i = 0; i < steps; i++) {
            stepSubstep(state, field, dt, detectGoals, allowOutOfBounds, outEvents, scratch);
            if (interceptor != null && state.scoringTeam == SoccerFieldSpec.TEAM_NONE
                    && interceptor.intercept(state, dt)) return;
        }
    }

    /**
     * Zero-allocation fast forward step sharing exact air drag, Magnus curve, gravity, ground bounce,
     * and rolling deceleration constants for AI trajectory OOB validation.
     */
    public static void stepFastForward(BallState s, SoccerFieldSpec field, double dt) {
        double r = field.ballRadius;
        s.clampSpeedAndSpin();
        if (s.onGround && Math.abs(s.y - r) <= 1.0e-3 && s.vy <= 0.0) {
            s.y = r;
            s.vy = 0.0;
            applyGroundRolling(s, r, dt);
        } else {
            s.onGround = false;
            applyAirForces(s, dt);
        }
        double u1 = s.u + s.vu * dt;
        double y1 = s.y + s.vy * dt;
        double w1 = s.w + s.vw * dt;
        s.u = u1;
        s.w = w1;
        if (y1 < r) {
            s.y = r;
            if (s.vy < -BOUNCE_SLEEP_SPEED) {
                double vn = s.vy;
                double tu = s.vu;
                double tw = s.vw;
                double slipU = tu + s.ww * r;
                double slipW = tw - s.wu * r;
                tu -= slipU * 0.16;
                tw -= slipW * 0.16;
                s.vu = tu;
                s.vy = -vn * GROUND_RESTITUTION;
                s.vw = tw;
                s.onGround = false;
                s.ww = s.ww * 0.72 + (-tu / r) * 0.28;
                s.wu = s.wu * 0.72 + (tw / r) * 0.28;
            } else {
                s.vy = 0.0;
                s.onGround = true;
            }
        } else {
            s.y = y1;
        }
    }

    /** Lightweight client-side prediction step sharing the same drag/gravity/rolling constants. */
    public static void stepClientPrediction(BallState state, SoccerFieldSpec field, boolean groundedMode) {
        stepClientPrediction(state, field, groundedMode, 1.0);
    }

    /** Time-scaled client-side prediction step supporting visual slow-motion replay without server TPS changes. */
    public static void stepClientPrediction(BallState state, SoccerFieldSpec field, boolean groundedMode,
                                            double timeScale) {
        double safeScale = Math.max(0.05, Math.min(2.0, timeScale));
        int steps = computeSubsteps(state.speed() * safeScale, field.ballRadius);
        double dt = (TICK_DT * safeScale) / steps;
        double r = field.ballRadius;
        for (int i = 0; i < steps; i++) {
            if (groundedMode || state.onGround) {
                state.y = r;
                state.vy = 0.0;
                applyGroundRolling(state, r, dt);
                state.u += state.vu * dt;
                state.w += state.vw * dt;
            } else {
                applyAirForces(state, dt);
                state.u += state.vu * dt;
                state.y += state.vy * dt;
                state.w += state.vw * dt;
                if (state.y < r) {
                    state.y = r;
                    if (state.vy < -BOUNCE_SLEEP_SPEED) {
                        state.vy = -state.vy * GROUND_RESTITUTION;
                    } else {
                        state.vy = 0.0;
                        state.onGround = true;
                    }
                }
            }
        }
    }

    private static void stepSubstep(BallState s, SoccerFieldSpec field, double dt,
                                    boolean detectGoals, boolean allowOutOfBounds,
                                    List<Event> events, Scratch sc) {
        double r = field.ballRadius;
        s.clampSpeedAndSpin();

        boolean insideGoalPocket = Math.abs(s.u) > field.halfLength && isInsidePocketSpan(s.u, s.y, s.w, field);
        s.inNet = insideGoalPocket;

        if (s.onGround && Math.abs(s.y - r) <= 1.0e-3 && s.vy <= 0.0) {
            s.y = r;
            s.vy = 0.0;
            applyGroundRolling(s, r, dt);
        } else {
            s.onGround = false;
            applyAirForces(s, dt);
        }

        if (insideGoalPocket) {
            // Heavy air/mesh damping once past the goal line inside the net cage.
            double damp = Math.max(0.0, 1.0 - NET_DRAG_DECEL * dt);
            s.vu *= damp;
            s.vy *= damp;
            s.vw *= damp;
        }

        double u0 = s.u;
        double y0 = s.y;
        double w0 = s.w;
        double u1 = u0 + s.vu * dt;
        double y1 = y0 + s.vy * dt;
        double w1 = w0 + s.vw * dt;

        sc.resetHit();
        double minU = Math.min(u0, u1) - r;
        double maxU = Math.max(u0, u1) + r;
        double goalBroadphase = field.halfLength - field.postRadius - 0.05;

        // Broadphase: skip all 6 goal-frame capsule sweeps and net planes while mid-pitch.
        boolean nearPlusGoal = maxU >= goalBroadphase;
        boolean nearMinusGoal = minU <= -goalBroadphase;
        if (nearPlusGoal || nearMinusGoal) {
            double gwL = -field.halfGoalWidth;
            double gwR = field.halfGoalWidth;
            double gh = field.goalHeight;
            double sumR = r + field.postRadius;
            if (nearMinusGoal) {
                double gu = -field.halfLength;
                sweepCapsule(u0, y0, w0, u1, y1, w1, gu, 0.0, gwL, gu, gh, gwL, sumR, EventKind.POST_HIT, -1, sc);
                sweepCapsule(u0, y0, w0, u1, y1, w1, gu, 0.0, gwR, gu, gh, gwR, sumR, EventKind.POST_HIT, -1, sc);
                sweepCapsule(u0, y0, w0, u1, y1, w1, gu, gh, gwL, gu, gh, gwR, sumR, EventKind.POST_HIT, -1, sc);
                sweepGoalNet(u0, y0, w0, u1, y1, w1, field, -1, sc);
            }
            if (nearPlusGoal) {
                double gu = field.halfLength;
                sweepCapsule(u0, y0, w0, u1, y1, w1, gu, 0.0, gwL, gu, gh, gwL, sumR, EventKind.POST_HIT, 1, sc);
                sweepCapsule(u0, y0, w0, u1, y1, w1, gu, 0.0, gwR, gu, gh, gwR, sumR, EventKind.POST_HIT, 1, sc);
                sweepCapsule(u0, y0, w0, u1, y1, w1, gu, gh, gwL, gu, gh, gwR, sumR, EventKind.POST_HIT, 1, sc);
                sweepGoalNet(u0, y0, w0, u1, y1, w1, field, 1, sc);
            }
        }

        // Sweep against pitch boundary fences (either white-line sandbox wall or outer buffered perimeter fence).
        sweepPitchWalls(u0, y0, w0, u1, y1, w1, field, allowOutOfBounds, sc);

        // Sweep against ground plane y = r.
        if (y1 < r && y0 >= r - 1.0e-5 && s.vy < 0.0) {
            double denom = y0 - y1;
            double t = denom > 1.0e-9 ? clamp01((y0 - r) / denom) : 0.0;
            sc.consider(t, 0.0, 1.0, 0.0, EventKind.GROUND_BOUNCE, 0);
        }

        if (sc.hasHit) {
            double hitU = u0 + (u1 - u0) * sc.bestT;
            double hitY = y0 + (y1 - y0) * sc.bestT;
            double hitW = w0 + (w1 - w0) * sc.bestT;
            double vn = s.vu * sc.bestNu + s.vy * sc.bestNy + s.vw * sc.bestNw;
            double impactSpeed = Math.max(0.0, -vn);

            s.u = hitU + sc.bestNu * 1.0e-4;
            s.y = hitY + sc.bestNy * 1.0e-4;
            s.w = hitW + sc.bestNw * 1.0e-4;

            resolveCollision(s, sc.bestKind, sc.bestNu, sc.bestNy, sc.bestNw, vn, r);
            if (impactSpeed > 0.25 || sc.bestKind == EventKind.NET_HIT || sc.bestKind == EventKind.POST_HIT) {
                events.add(new Event(sc.bestKind, hitU, hitY, hitW, impactSpeed, sc.bestGoalSide, SoccerFieldSpec.TEAM_NONE));
            }
        } else {
            s.u = u1;
            s.y = y1;
            s.w = w1;
        }

        if (s.y < r) {
            s.y = r;
            if (s.vy < -BOUNCE_SLEEP_SPEED) {
                s.vy = -s.vy * GROUND_RESTITUTION;
                s.onGround = false;
            } else {
                s.vy = 0.0;
                s.onGround = true;
            }
        }

        // Strict goal-line check after resolving post/net motion.
        if (detectGoals && s.scoringTeam == SoccerFieldSpec.TEAM_NONE) {
            int scored = field.checkGoalScored(s.u, s.y, s.w);
            if (scored != SoccerFieldSpec.TEAM_NONE) {
                s.scoringTeam = scored;
                int goalSide = scored == SoccerFieldSpec.TEAM_RED ? 1 : -1;
                events.add(new Event(EventKind.GOAL_SCORED, s.u, s.y, s.w, s.speed(), goalSide, scored));
            }
        }
    }

    static void applyAirForces(BallState s, double dt) {
        double speed = s.speed();
        // Preserve low-speed chips and let driven shots carry through the final third.
        double highSpeed = clamp01((speed - 18.0) / 12.0);
        double dragFactor = (AIR_DRAG_QUADRATIC - 0.009 * highSpeed) * speed;
        // Magnus acceleration: MAGNUS_COEFF * (omega x v)
        double mU = MAGNUS_COEFF * (s.wy * s.vw - s.ww * s.vy);
        double mY = MAGNUS_COEFF * (s.ww * s.vu - s.wu * s.vw);
        double mW = MAGNUS_COEFF * (s.wu * s.vy - s.wy * s.vu);

        s.vu += (-dragFactor * s.vu + mU) * dt;
        s.vy += (-GRAVITY - dragFactor * s.vy + mY) * dt;
        s.vw += (-dragFactor * s.vw + mW) * dt;

        double spinKeep = Math.max(0.0, 1.0 - SPIN_DECAY_AIR * dt);
        s.wu *= spinKeep;
        s.wy *= spinKeep;
        s.ww *= spinKeep;
    }

    private static void applyGroundRolling(BallState s, double r, double dt) {
        // Compute contact-point slip velocity: v_horiz + omega x (0, -r, 0).
        // (wu, wy, ww) x (0, -r, 0) = (ww * r, 0, -wu * r)
        double slipU = s.vu + s.ww * r;
        double slipW = s.vw - s.wu * r;
        double slipMag = Math.hypot(slipU, slipW);

        if (slipMag > 0.08) {
            double dv = Math.min(slipMag * 0.45, GROUND_SLIDE_FRICTION * dt);
            double du = -(slipU / slipMag) * dv;
            double dw = -(slipW / slipMag) * dv;
            s.vu += du;
            s.vw += dw;
            // Torque coupling pushes spin toward pure rolling.
            s.ww += (du / r) * 1.1;
            s.wu -= (dw / r) * 1.1;
        }

        double hSpd = s.horizontalSpeed();
        if (hSpd <= STOP_SPEED_EPS) {
            s.vu = 0.0;
            s.vw = 0.0;
            s.wu = 0.0;
            s.ww = 0.0;
            s.wy = 0.0;
            return;
        }
        double decel = GROUND_ROLL_DECEL + GROUND_ROLL_DRAG * hSpd;
        double nextSpd = Math.max(0.0, hSpd - decel * dt);
        double scale = nextSpd / hSpd;
        s.vu *= scale;
        s.vw *= scale;

        // Pure rolling angular velocity: (0, 1, 0) x (vu, 0, vw) / r = (vw / r, 0, -vu / r).
        double rollBlend = Math.min(1.0, dt * 18.0);
        s.wu = s.wu + (s.vw / r - s.wu) * rollBlend;
        s.ww = s.ww + (-s.vu / r - s.ww) * rollBlend;
        s.wy *= Math.max(0.0, 1.0 - SPIN_DECAY_GROUND * dt);
    }

    private static void resolveCollision(BallState s, EventKind kind, double nu, double ny, double nw,
                                         double vn, double r) {
        if (vn >= 0.0) {
            return;
        }
        double tu = s.vu - vn * nu;
        double ty = s.vy - vn * ny;
        double tw = s.vw - vn * nw;

        if (kind == EventKind.GROUND_BOUNCE) {
            double bounce = -vn > BOUNCE_SLEEP_SPEED ? GROUND_RESTITUTION : 0.0;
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
        } else if (kind == EventKind.POST_HIT) {
            s.vu = tu * POST_TANGENT_KEEP - vn * POST_RESTITUTION * nu;
            s.vy = ty * POST_TANGENT_KEEP - vn * POST_RESTITUTION * ny;
            s.vw = tw * POST_TANGENT_KEEP - vn * POST_RESTITUTION * nw;
            s.onGround = false;
            s.wu *= 0.80;
            s.wy *= 0.80;
            s.ww *= 0.80;
        } else if (kind == EventKind.WALL_HIT) {
            s.vu = tu * WALL_TANGENT_KEEP - vn * WALL_RESTITUTION * nu;
            s.vy = ty * WALL_TANGENT_KEEP - vn * WALL_RESTITUTION * ny;
            s.vw = tw * WALL_TANGENT_KEEP - vn * WALL_RESTITUTION * nw;
            s.wy *= 0.85;
        } else if (kind == EventKind.NET_HIT) {
            s.vu = tu * NET_TANGENT_KEEP - vn * NET_RESTITUTION * nu;
            s.vy = ty * NET_TANGENT_KEEP - vn * NET_RESTITUTION * ny;
            s.vw = tw * NET_TANGENT_KEEP - vn * NET_RESTITUTION * nw;
            s.inNet = true;
            s.wu *= 0.35;
            s.wy *= 0.35;
            s.ww *= 0.35;
        }
    }

    private static boolean isInsidePocketSpan(double u, double y, double w, SoccerFieldSpec field) {
        return Math.abs(u) <= field.halfLength + field.goalDepth + field.ballRadius
                && Math.abs(w) <= field.halfGoalWidth + field.ballRadius
                && y <= field.goalHeight + field.ballRadius;
    }

    private static void sweepPitchWalls(double u0, double y0, double w0,
                                        double u1, double y1, double w1,
                                        SoccerFieldSpec field, boolean allowOutOfBounds, Scratch sc) {
        double r = field.ballRadius;
        double wallHalfU = allowOutOfBounds ? field.outerWallHalfLength() : field.halfLength;
        double wallHalfW = allowOutOfBounds ? field.outerWallHalfWidth() : field.halfWidth;
        double limU = wallHalfU - r;
        double limW = wallHalfW - r;
        double maxWallY = field.wallHeight + r;

        // Lateral sidelines (w = ±wallHalfW)
        if (w1 > limW && w0 <= limW + 1.0e-5) {
            double t = (w1 - w0) > 1.0e-9 ? clamp01((limW - w0) / (w1 - w0)) : 0.0;
            double hy = y0 + (y1 - y0) * t;
            double hu = u0 + (u1 - u0) * t;
            if (hy <= maxWallY && Math.abs(hu) <= wallHalfU + 0.05) {
                sc.consider(t, 0.0, 0.0, -1.0, EventKind.WALL_HIT, 0);
            }
        }
        if (w1 < -limW && w0 >= -limW - 1.0e-5) {
            double t = (w0 - w1) > 1.0e-9 ? clamp01((w0 + limW) / (w0 - w1)) : 0.0;
            double hy = y0 + (y1 - y0) * t;
            double hu = u0 + (u1 - u0) * t;
            if (hy <= maxWallY && Math.abs(hu) <= wallHalfU + 0.05) {
                sc.consider(t, 0.0, 0.0, 1.0, EventKind.WALL_HIT, 0);
            }
        }

        // End lines outside goal opening (u = ±wallHalfU)
        if (u1 > limU && u0 <= limU + 1.0e-5) {
            double t = (u1 - u0) > 1.0e-9 ? clamp01((limU - u0) / (u1 - u0)) : 0.0;
            double hy = y0 + (y1 - y0) * t;
            double hw = w0 + (w1 - w0) * t;
            if (hy <= maxWallY && (allowOutOfBounds || !field.isInsideGoalOpening(hy, hw))) {
                sc.consider(t, -1.0, 0.0, 0.0, EventKind.WALL_HIT, 0);
            }
        }
        if (u1 < -limU && u0 >= -limU - 1.0e-5) {
            double t = (u0 - u1) > 1.0e-9 ? clamp01((u0 + limU) / (u0 - u1)) : 0.0;
            double hy = y0 + (y1 - y0) * t;
            double hw = w0 + (w1 - w0) * t;
            if (hy <= maxWallY && (allowOutOfBounds || !field.isInsideGoalOpening(hy, hw))) {
                sc.consider(t, 1.0, 0.0, 0.0, EventKind.WALL_HIT, 0);
            }
        }
    }

    private static void sweepGoalNet(double u0, double y0, double w0,
                                     double u1, double y1, double w1,
                                     SoccerFieldSpec field, int g, Scratch sc) {
        double r = field.ballRadius;
        double frontU = g * field.halfLength;
        double topLimit = field.goalHeight - r;

        boolean couldEnter = (g > 0 ? Math.max(u0, u1) >= frontU - r : Math.min(u0, u1) <= frontU + r);
        if (!couldEnter) {
            return;
        }

        // Both faces are solid. A shot from behind the goal must not enter the scoring volume.
        if (Math.abs(u1 - u0) > 1.0e-9) {
            double normal = u1 > u0 ? -1.0 : 1.0;
            double back = g * (field.halfLength + field.goalDepth) + normal * r;
            double t = (back - u0) / (u1 - u0);
            if (t >= 0.0 && t <= 1.0 && y0 + (y1 - y0) * t <= field.goalHeight + r
                    && Math.abs(w0 + (w1 - w0) * t) <= field.halfGoalWidth + r) {
                sc.consider(t, normal, 0.0, 0.0, EventKind.NET_HIT, g);
            }
        }

        if (g > 0 ? u0 > frontU - 0.02 || u1 > frontU : u0 < frontU + 0.02 || u1 < frontU) {
            if (Math.abs(w1 - w0) > 1.0e-9) {
                double normal = w1 > w0 ? -1.0 : 1.0;
                for (int side = -1; side <= 1; side += 2) {
                    double limit = side * field.halfGoalWidth + normal * r;
                    double t = (limit - w0) / (w1 - w0);
                    if (t >= 0.0 && t <= 1.0 && withinGoalDepth(u0 + (u1 - u0) * t, field, g)
                            && y0 + (y1 - y0) * t <= field.goalHeight + r) {
                        sc.consider(t, 0.0, 0.0, normal, EventKind.NET_HIT, g);
                    }
                }
            }
            // Roof net (both inner underside and outer top surface so shots flying over the crossbar bounce off the roof)
            if (y1 > topLimit && y0 <= topLimit + 1.0e-5) {
                double t = (y1 - y0) > 1.0e-9 ? clamp01((topLimit - y0) / (y1 - y0)) : 0.0;
                double hu = u0 + (u1 - u0) * t;
                double hw = w0 + (w1 - w0) * t;
                if (withinGoalDepth(hu, field, g) && Math.abs(hw) <= field.halfGoalWidth + r) {
                    sc.consider(t, 0.0, -1.0, 0.0, EventKind.NET_HIT, g);
                }
            }
            double topOuter = field.goalHeight + r;
            if (y1 < topOuter && y0 >= topOuter - 1.0e-5) {
                double t = (y0 - y1) > 1.0e-9 ? clamp01((y0 - topOuter) / (y0 - y1)) : 0.0;
                double hu = u0 + (u1 - u0) * t;
                double hw = w0 + (w1 - w0) * t;
                if (withinGoalDepth(hu, field, g) && Math.abs(hw) <= field.halfGoalWidth + r) {
                    sc.consider(t, 0.0, 1.0, 0.0, EventKind.NET_HIT, g);
                }
            }
        }
    }

    private static boolean withinGoalDepth(double u, SoccerFieldSpec field, int g) {
        if (g > 0) {
            return u >= field.halfLength - 0.02 && u <= field.halfLength + field.goalDepth + field.ballRadius;
        }
        return u <= -field.halfLength + 0.02 && u >= -field.halfLength - field.goalDepth - field.ballRadius;
    }

    /**
     * Swept-sphere vs finite capsule segment test via high-precision bisection after segment-segment check.
     * Guarantees zero tunneling even for 50 m/s shots grazing or striking goalposts straight-on,
     * with zero heap allocations.
     */
    private static void sweepCapsule(double p0u, double p0y, double p0w,
                                     double p1u, double p1y, double p1w,
                                     double au, double ay, double aw,
                                     double bu, double by, double bw,
                                     double sumR, EventKind kind, int goalSide, Scratch sc) {
        double sumRSq = sumR * sumR;
        closestDistSqSegments(p0u, p0y, p0w, p1u, p1y, p1w, au, ay, aw, bu, by, bw, sc);
        if (sc.segDistSq >= sumRSq) {
            return;
        }
        double hi = clamp01(sc.segS);
        double lo = 0.0;
        if (distSqPointToSeg(p0u, p0y, p0w, au, ay, aw, bu, by, bw, sc) <= sumRSq) {
            double nx = p0u - sc.px;
            double ny = p0y - sc.py;
            double nz = p0w - sc.pz;
            double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (nl < 1.0e-7) {
                nx = -(p1u - p0u);
                ny = -(p1y - p0y);
                nz = -(p1w - p0w);
                nl = Math.max(1.0e-7, Math.sqrt(nx * nx + ny * ny + nz * nz));
            }
            sc.consider(0.0, nx / nl, ny / nl, nz / nl, kind, goalSide);
            return;
        }
        for (int it = 0; it < 14; it++) {
            double mid = (lo + hi) * 0.5;
            double mu = p0u + (p1u - p0u) * mid;
            double my = p0y + (p1y - p0y) * mid;
            double mw = p0w + (p1w - p0w) * mid;
            if (distSqPointToSeg(mu, my, mw, au, ay, aw, bu, by, bw, sc) <= sumRSq) {
                hi = mid;
            } else {
                lo = mid;
            }
        }
        double hu = p0u + (p1u - p0u) * hi;
        double hy = p0y + (p1y - p0y) * hi;
        double hw = p0w + (p1w - p0w) * hi;
        distSqPointToSeg(hu, hy, hw, au, ay, aw, bu, by, bw, sc);
        double nx = hu - sc.px;
        double ny = hy - sc.py;
        double nz = hw - sc.pz;
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1.0e-7) {
            return;
        }
        sc.consider(hi, nx / nl, ny / nl, nz / nl, kind, goalSide);
    }

    private static double distSqPointToSeg(double px, double py, double pz,
                                           double ax, double ay, double az,
                                           double bx, double by, double bz, Scratch sc) {
        double abx = bx - ax;
        double aby = by - ay;
        double abz = bz - az;
        double abLenSq = abx * abx + aby * aby + abz * abz;
        double qx;
        double qy;
        double qz;
        if (abLenSq < 1.0e-12) {
            qx = ax;
            qy = ay;
            qz = az;
        } else {
            double t = clamp01(((px - ax) * abx + (py - ay) * aby + (pz - az) * abz) / abLenSq);
            qx = ax + abx * t;
            qy = ay + aby * t;
            qz = az + abz * t;
        }
        sc.px = qx;
        sc.py = qy;
        sc.pz = qz;
        double dx = px - qx;
        double dy = py - qy;
        double dz = pz - qz;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Writes closest squared distance and s on first segment into {@code sc}. */
    private static void closestDistSqSegments(double p1x, double p1y, double p1z,
                                              double q1x, double q1y, double q1z,
                                              double p2x, double p2y, double p2z,
                                              double q2x, double q2y, double q2z, Scratch sc) {
        double d1x = q1x - p1x, d1y = q1y - p1y, d1z = q1z - p1z;
        double d2x = q2x - p2x, d2y = q2y - p2y, d2z = q2z - p2z;
        double rx = p1x - p2x, ry = p1y - p2y, rz = p1z - p2z;
        double a = d1x * d1x + d1y * d1y + d1z * d1z;
        double e = d2x * d2x + d2y * d2y + d2z * d2z;
        double f = d2x * rx + d2y * ry + d2z * rz;
        double s;
        double t;
        if (a <= 1.0e-12 && e <= 1.0e-12) {
            sc.segDistSq = rx * rx + ry * ry + rz * rz;
            sc.segS = 0.0;
            return;
        }
        if (a <= 1.0e-12) {
            s = 0.0;
            t = clamp01(f / e);
        } else {
            double c = d1x * rx + d1y * ry + d1z * rz;
            if (e <= 1.0e-12) {
                t = 0.0;
                s = clamp01(-c / a);
            } else {
                double b = d1x * d2x + d1y * d2y + d1z * d2z;
                double denom = a * e - b * b;
                s = denom != 0.0 ? clamp01((b * f - c * e) / denom) : 0.0;
                t = (b * s + f) / e;
                if (t < 0.0) {
                    t = 0.0;
                    s = clamp01(-c / a);
                } else if (t > 1.0) {
                    t = 1.0;
                    s = clamp01((b - c) / a);
                }
            }
        }
        double cx = p1x + d1x * s - (p2x + d2x * t);
        double cy = p1y + d1y * s - (p2y + d2y * t);
        double cz = p1z + d1z * s - (p2z + d2z * t);
        sc.segDistSq = cx * cx + cy * cy + cz * cz;
        sc.segS = s;
    }

    private static double clamp01(double v) {
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }
}
