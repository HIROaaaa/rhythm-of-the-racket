package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.UUID;

/**
 * Ball possession state machine with soft-impulse dribbling (pure Java 8, zero MC imports).
 * The ball is never welded to a player's feet; instead, periodic touch impulses guide it
 * ahead of the carrier according to SHIELD (sneak), NORMAL (walk), or SPRINT_KNOCK (sprint).
 */
public final class SoccerPossessionState {
    public enum State {
        FREE(0),
        CONTROLLED(1),
        RELEASE_GRACE(2),
        GOAL_LOCK(3);

        public final int id;

        State(int id) {
            this.id = id;
        }
    }

    public enum DribbleMode {
        NONE(0, 0.0, 0.0, 0.0, 0.0, 0),
        SHIELD(1, 0.58, 0.72, 11.0, 4.5, 2),
        NORMAL(2, 1.02, 0.48, 13.0, 7.2, 3),
        SPRINT_KNOCK(3, 1.72, 0.25, 16.0, 11.0, 4);

        public final int id;
        public final double leadDist;
        public final double firstTouchAbsorb;
        public final double guideGain;
        public final double maxPushSpeed;
        public final int touchIntervalTicks;

        DribbleMode(int id, double leadDist, double firstTouchAbsorb,
                    double guideGain, double maxPushSpeed, int touchIntervalTicks) {
            this.id = id;
            this.leadDist = leadDist;
            this.firstTouchAbsorb = firstTouchAbsorb;
            this.guideGain = guideGain;
            this.maxPushSpeed = maxPushSpeed;
            this.touchIntervalTicks = touchIntervalTicks;
        }

        public static DribbleMode fromInput(boolean sneaking, boolean sprinting) {
            if (sneaking) return SHIELD;
            if (sprinting) return SPRINT_KNOCK;
            return NORMAL;
        }

        public static DribbleMode byId(int id) {
            for (DribbleMode m : values()) {
                if (m.id == id) return m;
            }
            return NONE;
        }
    }

    public enum KickAction {
        SHOOT(0),
        PASS(1),
        STOP(2);

        public final int id;

        KickAction(int id) {
            this.id = id;
        }

        public static KickAction byId(int id) {
            for (KickAction k : values()) {
                if (k.id == id) return k;
            }
            return SHOOT;
        }
    }

    public static final double ACQUIRE_RADIUS = 1.42;
    public static final double ACQUIRE_HEIGHT = 1.55;
    public static final double STEAL_RADIUS = 1.22;
    public static final double CONTROL_BREAK_DIST = 2.75;
    public static final double CONTROL_BREAK_HEIGHT = 1.90;
    public static final int KICK_GRACE_TICKS = 6;
    public static final int STEAL_COOLDOWN_TICKS = 9;
    public static final int RELEASE_GRACE_DURATION = 6;

    public static final double SHOOT_MIN_SPEED = 11.5;
    public static final double SHOOT_MAX_SPEED = 32.5;
    public static final double PASS_MIN_SPEED = 6.8;
    public static final double PASS_MAX_SPEED = 16.5;
    public static final double MAX_SWIPE_SPIN = 28.0;

    private State state = State.FREE;
    private UUID carrierId;
    private UUID lastKickerId;
    private DribbleMode dribbleMode = DribbleMode.NONE;
    private long stateSinceTick;
    private long graceUntilTick;
    private long lastStealTick = -1000L;
    private long lastTouchTick = -1000L;

    public State state() { return state; }
    public UUID carrierId() { return carrierId; }
    public UUID lastKickerId() { return lastKickerId; }
    public DribbleMode dribbleMode() { return dribbleMode; }
    public long stateSinceTick() { return stateSinceTick; }

    public byte packedSyncMode() {
        if (state == State.GOAL_LOCK) return 4;
        if (state == State.CONTROLLED) return (byte) dribbleMode.id;
        return 0;
    }

    public void reset(long nowTick) {
        state = State.FREE;
        carrierId = null;
        lastKickerId = null;
        dribbleMode = DribbleMode.NONE;
        stateSinceTick = nowTick;
        graceUntilTick = nowTick;
        lastStealTick = -1000L;
        lastTouchTick = -1000L;
    }

    public void enterGoalLock(long nowTick) {
        state = State.GOAL_LOCK;
        carrierId = null;
        dribbleMode = DribbleMode.NONE;
        stateSinceTick = nowTick;
    }

    public void releaseIfCarrier(UUID actorId, long nowTick) {
        if (actorId != null && actorId.equals(carrierId)) {
            state = State.FREE;
            carrierId = null;
            dribbleMode = DribbleMode.NONE;
            stateSinceTick = nowTick;
        }
    }

    /** Advances RELEASE_GRACE expiry cleanly. */
    public void tickClock(long nowTick) {
        if (state == State.RELEASE_GRACE && nowTick >= graceUntilTick) {
            state = State.FREE;
            stateSinceTick = nowTick;
        }
    }

    public boolean canAcquire(UUID actorId, long nowTick) {
        if (actorId == null || state == State.GOAL_LOCK) {
            return false;
        }
        if (state == State.RELEASE_GRACE && nowTick < graceUntilTick && actorId.equals(lastKickerId)) {
            return false;
        }
        if (state == State.CONTROLLED) {
            if (actorId.equals(carrierId)) {
                return true;
            }
            return nowTick - lastStealTick >= STEAL_COOLDOWN_TICKS;
        }
        return true;
    }

    /**
     * Attempts reception or steal using First-Touch kinetic damping.
     * Returns true when possession is acquired or stolen by actorId.
     */
    public boolean tryAcquire(UUID actorId, double actorVx, double actorVz,
                              boolean sneaking, boolean sprinting,
                              double distHoriz, double ballLocalY,
                              SoccerPhysics.BallState ball, long nowTick) {
        if (!canAcquire(actorId, nowTick)) {
            return false;
        }
        boolean stealing = state == State.CONTROLLED && !actorId.equals(carrierId);
        double maxR = stealing ? STEAL_RADIUS : ACQUIRE_RADIUS;
        if (distHoriz > maxR || ballLocalY > (stealing ? 1.15 : ACQUIRE_HEIGHT)) {
            return false;
        }

        if (state == State.CONTROLLED && actorId.equals(carrierId)) {
            dribbleMode = DribbleMode.fromInput(sneaking, sprinting);
            return false;
        }

        DribbleMode nextMode = DribbleMode.fromInput(sneaking, sprinting);
        // First-touch absorption relative to actor motion (sneak = soft dead trap).
        double relU = ball.vu - actorVx;
        double relW = ball.vw - actorVz;
        double keep = 1.0 - nextMode.firstTouchAbsorb;
        ball.vu = actorVx + relU * keep;
        ball.vw = actorVz + relW * keep;
        if (ball.vy > 0.0) {
            ball.vy *= (sneaking ? 0.25 : 0.45);
        }
        ball.wu *= 0.4;
        ball.ww *= 0.4;

        state = State.CONTROLLED;
        carrierId = actorId;
        dribbleMode = nextMode;
        stateSinceTick = nowTick;
        lastTouchTick = nowTick - nextMode.touchIntervalTicks;
        // Start steal-protection window on every fresh reception or steal to prevent 1-tick ping-pong.
        lastStealTick = nowTick;
        return true;
    }

    /**
     * Applies soft periodic push impulse while the ball remains inside the carrier's control envelope.
     * Returns true when a physical foot touch impulse was delivered this tick (for subtle audio/particles).
     */
    public boolean applySoftDribble(SoccerPhysics.BallState ball,
                                    double carrierU, double carrierW,
                                    double carrierVu, double carrierVw,
                                    double lookU, double lookW,
                                    boolean sneaking, boolean sprinting,
                                    long nowTick) {
        if (state != State.CONTROLLED || carrierId == null) {
            return false;
        }
        double dist = Math.hypot(ball.u - carrierU, ball.w - carrierW);
        if (dist > CONTROL_BREAK_DIST || ball.y > CONTROL_BREAK_HEIGHT) {
            state = State.FREE;
            carrierId = null;
            dribbleMode = DribbleMode.NONE;
            stateSinceTick = nowTick;
            return false;
        }

        DribbleMode mode = DribbleMode.fromInput(sneaking, sprinting);
        dribbleMode = mode;

        double dirLen = Math.hypot(lookU, lookW);
        double fu = dirLen > 1.0e-5 ? lookU / dirLen : 1.0;
        double fw = dirLen > 1.0e-5 ? lookW / dirLen : 0.0;

        // Target point floats smoothly ahead of the carrier along their look direction.
        double targetU = carrierU + fu * mode.leadDist;
        double targetW = carrierW + fw * mode.leadDist;
        double errU = targetU - ball.u;
        double errW = targetW - ball.w;
        double errMag = Math.hypot(errU, errW);

        // Gentle per-tick nudge with rolling-drag feed-forward keeps lead zones distinct without welding setPos.
        double dragComp = mode == DribbleMode.SPRINT_KNOCK ? 1.6 : (mode == DribbleMode.NORMAL ? 0.85 : 0.35);
        double gentleBlend = Math.min(1.0, SoccerPhysics.TICK_DT * mode.guideGain * 0.58);
        double desiredVu = carrierVu + errU * mode.guideGain * 0.72 + fu * dragComp;
        double desiredVw = carrierVw + errW * mode.guideGain * 0.72 + fw * dragComp;
        double desiredSpd = Math.hypot(desiredVu, desiredVw);
        if (desiredSpd > mode.maxPushSpeed) {
            double k = mode.maxPushSpeed / desiredSpd;
            desiredVu *= k;
            desiredVw *= k;
        }
        ball.vu += (desiredVu - ball.vu) * gentleBlend;
        ball.vw += (desiredVw - ball.vw) * gentleBlend;

        if (nowTick - lastTouchTick >= mode.touchIntervalTicks && errMag > 0.12) {
            lastTouchTick = nowTick;
            double burst = mode == DribbleMode.SPRINT_KNOCK ? 0.62 : (mode == DribbleMode.NORMAL ? 0.44 : 0.30);
            ball.vu += (desiredVu - ball.vu) * burst;
            ball.vw += (desiredVw - ball.vw) * burst;
            if (ball.onGround && mode == DribbleMode.SPRINT_KNOCK) {
                ball.vy = Math.max(ball.vy, 0.45);
                ball.onGround = false;
            }
            return true;
        }
        return false;
    }

    /**
     * Executes an immediate kick (no post-release delay!).
     * Side-spin (curl) is driven solely by yawSwipeDegPerTick, never by lateral A/D movement.
     */
    public boolean executeKick(UUID actorId, KickAction action, float rawCharge,
                               double lookU, double lookW, double lookPitchDeg,
                               float yawSwipeDegPerTick, SoccerPhysics.BallState ball, long nowTick) {
        if (actorId == null || state == State.GOAL_LOCK) {
            return false;
        }
        double charge = clamp01(rawCharge);
        if (action == KickAction.STOP) {
            ball.vu *= 0.15;
            ball.vw *= 0.15;
            ball.vy = Math.min(ball.vy, 0.1);
            ball.wu *= 0.2;
            ball.ww *= 0.2;
            ball.wy *= 0.2;
            state = State.CONTROLLED;
            carrierId = actorId;
            dribbleMode = DribbleMode.SHIELD;
            stateSinceTick = nowTick;
            return true;
        }

        double dirLen = Math.hypot(lookU, lookW);
        double fu = dirLen > 1.0e-5 ? lookU / dirLen : 1.0;
        double fw = dirLen > 1.0e-5 ? lookW / dirLen : 0.0;

        double speed;
        double elevDeg;
        if (action == KickAction.PASS) {
            speed = PASS_MIN_SPEED + (PASS_MAX_SPEED - PASS_MIN_SPEED) * charge;
            // Passes hug the ground cleanly, with slight lift only when looking sharply up.
            elevDeg = Math.max(1.5, Math.min(14.0, 2.0 + Math.max(0.0, -lookPitchDeg) * 0.22));
        } else {
            speed = SHOOT_MIN_SPEED + (SHOOT_MAX_SPEED - SHOOT_MIN_SPEED) * charge;
            // Minecraft pitch: negative = looking UP, positive = looking DOWN.
            if (lookPitchDeg >= 8.0) {
                elevDeg = 2.0; // Driven grass-cutter low shot
            } else {
                double lift = (-lookPitchDeg + 6.0) * 0.52;
                elevDeg = Math.max(3.5, Math.min(36.0, lift));
            }
        }

        double elevRad = Math.toRadians(elevDeg);
        double horiz = speed * Math.cos(elevRad);
        double vy = speed * Math.sin(elevRad);

        ball.vu = fu * horiz;
        ball.vy = vy;
        ball.vw = fw * horiz;
        ball.onGround = false;

        // Apply pure Magnus curve spin driven only by crosshair swipe rate at release.
        double swipeSpin = clamp(yawSwipeDegPerTick * 1.45, -MAX_SWIPE_SPIN, MAX_SWIPE_SPIN);
        if (action == KickAction.PASS) {
            swipeSpin *= 0.35;
        }
        ball.wy = swipeSpin;
        // Slight topspin on driven shots for dipping trajectories.
        double topspin = action == KickAction.SHOOT ? (6.0 + 10.0 * charge) : 4.0;
        // Axis perpendicular to forward in horizontal plane: (fw, 0, -fu) rolls forward.
        ball.wu = fw * topspin;
        ball.ww = -fu * topspin;

        lastKickerId = actorId;
        carrierId = null;
        dribbleMode = DribbleMode.NONE;
        state = State.RELEASE_GRACE;
        stateSinceTick = nowTick;
        graceUntilTick = nowTick + RELEASE_GRACE_DURATION;
        return true;
    }

    private static double clamp01(double v) {
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
