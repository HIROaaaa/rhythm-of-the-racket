package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.UUID;

/**
 * Ball possession state machine with discrete foot-touch dribbling and sharp cutback inertia (pure Java 8).
 * Between touches the ball rolls 100% freely on inertia without any magnetic per-tick lateral pull.
 * Medium/sharp heading changes brake old momentum first, then apply a new-direction cutback impulse.
 */
public final class SoccerPossessionState {
    public enum State {
        FREE(0),
        CONTROLLED(1),
        RELEASE_GRACE(2),
        GOAL_LOCK(3),
        GK_HOLD(4);

        public final int id;

        State(int id) {
            this.id = id;
        }
    }

    public enum TouchResult {
        NONE,
        PUSH,
        CUTBACK
    }

    public enum TackleOutcome {
        OUT_OF_RANGE,
        PROTECTED,
        POKE_LOOSE,
        CLEAN_STEAL
    }

    public enum DribbleMode {
        NONE(0, 0.0, 0.0, 0.0, 0.0, 0, 0, 999.0, 1.0, 1.0, 0.0, 0.0),
        SHIELD(1, 0.56, 0.88, 8.8, 0.4, 2, 1, 35.0, 0.12, 0.90, 1.0, 0.0),
        NORMAL(2, 0.88, 0.68, 9.4, 0.6, 3, 2, 40.0, 0.24, 0.94, 1.5, 0.0),
        SPRINT_KNOCK(3, 1.42, 0.48, 12.0, 0.8, 4, 2, 42.0, 0.42, 0.96, 2.5, 0.0);

        public final int id;
        public final double leadDist;
        public final double firstTouchAbsorb;
        public final double maxPushSpeed;
        public final double minPushSpeed;
        public final int touchIntervalTicks;
        public final int minCutbackTicks;
        public final double cutbackAngleDeg;
        public final double cutbackBrakeKeep;
        public final double cutbackPushScale;
        public final double dragFeed;
        public final double knockHopVy;

        DribbleMode(int id, double leadDist, double firstTouchAbsorb,
                    double maxPushSpeed, double minPushSpeed,
                    int touchIntervalTicks, int minCutbackTicks,
                    double cutbackAngleDeg, double cutbackBrakeKeep,
                    double cutbackPushScale, double dragFeed, double knockHopVy) {
            this.id = id;
            this.leadDist = leadDist;
            this.firstTouchAbsorb = firstTouchAbsorb;
            this.maxPushSpeed = maxPushSpeed;
            this.minPushSpeed = minPushSpeed;
            this.touchIntervalTicks = touchIntervalTicks;
            this.minCutbackTicks = minCutbackTicks;
            this.cutbackAngleDeg = cutbackAngleDeg;
            this.cutbackBrakeKeep = cutbackBrakeKeep;
            this.cutbackPushScale = cutbackPushScale;
            this.dragFeed = dragFeed;
            this.knockHopVy = knockHopVy;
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
        STOP(2),
        LOB(5),
        HEADER(6);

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

    public static final double ACQUIRE_RADIUS = 1.48;
    public static final double ACQUIRE_HEIGHT = 1.55;
    public static final double STEAL_RADIUS = 1.45;
    public static final double TACKLE_REACH_DIST = 2.35;
    public static final double CUTBACK_REACH_DIST = 2.05;
    public static final double CONTROL_BREAK_DIST = 3.55;
    public static final double CONTROL_BREAK_HEIGHT = 1.95;
    public static final double CONTROL_BREAK_BELOW = -1.25;
    public static final int KICK_GRACE_TICKS = 6;
    /** Minimum protection window after any fresh reception/steal so defenders cannot strip on contact. */
    public static final int STEAL_COOLDOWN_TICKS = 18;
    /** Slightly longer shielding grace for human players receiving or regaining possession. */
    public static final int PLAYER_STEAL_PROTECTION_TICKS = 22;
    /** Brief balance protection right after completing a sharp cutback turn past a defender. */
    public static final int CUTBACK_DODGE_PROTECTION_TICKS = 18;
    public static final int RELEASE_GRACE_DURATION = 6;

    public static final double MAX_KICK_SPEED = 46.0;
    public static final double SHOOT_MIN_SPEED = 22.0;
    public static final double SHOOT_MAX_SPEED = 41.5;
    public static final double POWER_SHOT_SPEED = 45.0;
    public static final double PASS_MIN_SPEED = 11.0;
    public static final double PASS_MAX_SPEED = 25.0;
    public static final double LOB_MIN_SPEED = 9.5;
    public static final double LOB_MAX_SPEED = 19.8;
    public static final double HEADER_MIN_SPEED = 12.5;
    public static final double HEADER_MAX_SPEED = 22.0;
    public static final double GK_THROW_MIN_SPEED = 10.5;
    public static final double GK_THROW_MAX_SPEED = 20.5;
    public static final double GK_PUNT_MIN_SPEED = 24.0;
    public static final double GK_PUNT_MAX_SPEED = 33.0;
    public static final int PLAYER_GK_HOLD_MAX_TICKS = 80;
    /** Anti-rehold immunity window (~1.4s) preventing a GK from immediately re-catching their own throw/punt. */
    public static final int GK_REHOLD_IGNORE_TICKS = 28;
    /** Forward release offset (m) placing ball cleanly outside the GK body/chest anchor upon throw/punt. */
    public static final double GK_RELEASE_FORWARD_OFFSET = 0.92;
    /** Outward ball speed threshold (m/s) above which small-box active auto-pickup is skipped for own-team clearances. */
    public static final double GK_OUTWARD_FAST_SKIP_SPEED = 4.5;
    public static final double MAX_SWIPE_SPIN = 28.0;

    /** Difficulty-scaled steal-protection window (EASY 28 -> GODLIKE 18 ticks). */
    public static int stealProtectionTicksForDifficulty(int difficulty) {
        switch (difficulty) {
            case 0: return 28;
            case 2: return 22;
            case 3: return 20;
            case 4: return 18;
            default: return 25;
        }
    }

    private State state = State.FREE;
    private UUID carrierId;
    private boolean carrierIsPlayer;
    private int gkHoldTeam = SoccerFieldSpec.TEAM_NONE;
    private long gkHoldUntilTick = -1000L;
    private UUID lastKickerId;
    private DribbleMode dribbleMode = DribbleMode.NONE;
    private long stateSinceTick;
    private long graceUntilTick;
    private long lastStealTick = -1000L;
    private long protectedUntilTick = -1000L;
    private int protectionTicks = STEAL_COOLDOWN_TICKS;
    private long lastCutbackTick = -1000L;
    private long lastTouchTick = -1000L;
    private UUID lastGkReleaserId;
    private int lastGkReleaserTeam = SoccerFieldSpec.TEAM_NONE;
    private long gkReholdIgnoreUntilTick = -1000L;

    public State state() { return state; }
    public UUID carrierId() { return carrierId; }
    public boolean carrierIsPlayer() { return carrierIsPlayer; }
    public boolean isGkHeld() { return state == State.GK_HOLD && carrierId != null; }
    public int gkHoldTeam() { return state == State.GK_HOLD ? gkHoldTeam : SoccerFieldSpec.TEAM_NONE; }
    public long gkHoldUntilTick() { return gkHoldUntilTick; }
    public UUID lastKickerId() { return lastKickerId; }
    public DribbleMode dribbleMode() { return dribbleMode; }
    public long stateSinceTick() { return stateSinceTick; }
    public long protectedUntilTick() { return protectedUntilTick; }
    public long lastCutbackTick() { return lastCutbackTick; }
    public long lastTouchTick() { return lastTouchTick; }
    public UUID lastGkReleaserId() { return lastGkReleaserId; }
    public long gkReholdIgnoreUntilTick() { return gkReholdIgnoreUntilTick; }

    /** True while the releasing GK is within the 28-tick anti-rehold immunity window. */
    public boolean isGkReholdIgnored(UUID actorId, long nowTick) {
        return actorId != null
                && actorId.equals(lastGkReleaserId)
                && nowTick < gkReholdIgnoreUntilTick;
    }

    /** Records that {@code gkId} released the ball (throw / punt / timeout), opening the 28-tick anti-rehold window. */
    public void markGkReleased(UUID gkId, int gkTeam, long nowTick) {
        if (gkId == null) {
            return;
        }
        this.lastGkReleaserId = gkId;
        this.lastGkReleaserTeam = gkTeam;
        this.gkReholdIgnoreUntilTick = nowTick + GK_REHOLD_IGNORE_TICKS;
    }

    /** Clears the GK anti-rehold immunity immediately when an opponent touches/deflects the ball so GK can save rebounds! */
    public void clearGkReholdIgnoreOnOpponentTouch(int touchingTeam) {
        if (touchingTeam != SoccerFieldSpec.TEAM_NONE
                && lastGkReleaserTeam != SoccerFieldSpec.TEAM_NONE
                && touchingTeam != lastGkReleaserTeam) {
            this.lastGkReleaserId = null;
            this.lastGkReleaserTeam = SoccerFieldSpec.TEAM_NONE;
            this.gkReholdIgnoreUntilTick = -1000L;
        }
    }

    /**
     * Guard for small-box active low-speed pickup: skips auto-pickup when own team just sent the ball
     * flying fast AWAY from own goal (> 4.5 m/s outward).
     */
    public static boolean shouldSkipGkBoxPickup(double ballVu, int gkTeam, int lastTouchTeam) {
        if (gkTeam == SoccerFieldSpec.TEAM_NONE || lastTouchTeam != gkTeam) {
            return false;
        }
        double outSign = gkTeam == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
        return (ballVu * outSign) > GK_OUTWARD_FAST_SKIP_SPEED;
    }

    public boolean isCutbackProtected(long nowTick) {
        return nowTick - lastCutbackTick < Math.max(protectionTicks, CUTBACK_DODGE_PROTECTION_TICKS);
    }

    public boolean canStealNow(UUID actorId, long nowTick) {
        if (actorId == null || state != State.CONTROLLED || actorId.equals(carrierId)) {
            return false;
        }
        return nowTick >= protectedUntilTick;
    }

    public byte packedSyncMode() {
        if (state == State.GK_HOLD) return 5;
        if (state == State.GOAL_LOCK) return 4;
        if (state == State.CONTROLLED) return (byte) dribbleMode.id;
        return 0;
    }

    public void reset(long nowTick) {
        lostControl = null;
        state = State.FREE;
        carrierId = null;
        carrierIsPlayer = false;
        gkHoldTeam = SoccerFieldSpec.TEAM_NONE;
        gkHoldUntilTick = -1000L;
        lastKickerId = null;
        dribbleMode = DribbleMode.NONE;
        stateSinceTick = nowTick;
        graceUntilTick = nowTick;
        lastStealTick = -1000L;
        protectedUntilTick = -1000L;
        lastCutbackTick = -1000L;
        lastTouchTick = -1000L;
        lastGkReleaserId = null;
        lastGkReleaserTeam = SoccerFieldSpec.TEAM_NONE;
        gkReholdIgnoreUntilTick = -1000L;
    }

    public void enterGoalLock(long nowTick) {
        state = State.GOAL_LOCK;
        carrierId = null;
        carrierIsPlayer = false;
        gkHoldTeam = SoccerFieldSpec.TEAM_NONE;
        gkHoldUntilTick = -1000L;
        dribbleMode = DribbleMode.NONE;
        stateSinceTick = nowTick;
        protectedUntilTick = -1000L;
    }

    /** Enters secure goalkeeper hand-hold inside the penalty area, 100% immune to all steals/tackles/kicks. */
    public boolean enterGkHold(UUID gkId, int team, boolean gkIsPlayer, int maxHoldTicks,
                               SoccerPhysics.BallState ball, long nowTick) {
        if (gkId == null || state == State.GOAL_LOCK || ball == null || isGkReholdIgnored(gkId, nowTick)) {
            return false;
        }
        state = State.GK_HOLD;
        carrierId = gkId;
        carrierIsPlayer = gkIsPlayer;
        gkHoldTeam = team;
        gkHoldUntilTick = nowTick + Math.max(10, maxHoldTicks);
        dribbleMode = DribbleMode.NONE;
        stateSinceTick = nowTick;
        protectedUntilTick = gkHoldUntilTick;
        ball.vu = 0.0;
        ball.vy = 0.0;
        ball.vw = 0.0;
        ball.wu = 0.0;
        ball.wy = 0.0;
        ball.ww = 0.0;
        ball.onGround = false;
        return true;
    }

    public void releaseIfCarrier(UUID actorId, long nowTick) {
        if (actorId != null && actorId.equals(carrierId)) {
            state = State.FREE;
            carrierId = null;
            carrierIsPlayer = false;
            gkHoldTeam = SoccerFieldSpec.TEAM_NONE;
            gkHoldUntilTick = -1000L;
            dribbleMode = DribbleMode.NONE;
            stateSinceTick = nowTick;
            protectedUntilTick = -1000L;
        }
    }

    /** Advances RELEASE_GRACE expiry cleanly. */
    public void tickClock(long nowTick) {
        if (state == State.RELEASE_GRACE && nowTick >= graceUntilTick) {
            state = State.FREE;
            stateSinceTick = nowTick;
        }
    }

    private UUID lostControl;
    private long recoverAt;

    public static boolean inFront(double du, double dw, double bodyU, double bodyW) {
        double r = Math.hypot(du, dw);
        if (r <= 1.0e-4) return true;
        double length = Math.hypot(bodyU, bodyW);
        return length > 1.0e-5 && (du * bodyU + dw * bodyW) / (r * length) >= Math.cos(Math.toRadians(75));
    }

    public boolean allowMaidTouch(double du, double dw, double bodyU, double bodyW, long tick) {
        if (inFront(du, dw, bodyU, bodyW)) return true;
        if (Math.hypot(du, dw) > 1.35 && carrierId != null) {
            lostControl = carrierId;
            recoverAt = tick + RELEASE_GRACE_DURATION;
            releaseIfCarrier(carrierId, tick);
        }
        return false;
    }

    /** During a kick, auto-reception needs an approaching ball or actual foot contact. */
    public boolean canTrapFrom(double du, double dw, double vu, double vw) {
        if (state != State.RELEASE_GRACE || vu * vu + vw * vw < 4) return true;
        double along = du * vu + dw * vw;
        return du * du + dw * dw <= .45 * .45
                || (along < 0 && (du * vw - dw * vu) * (du * vw - dw * vu) <= .75 * .75 * (vu * vu + vw * vw));
    }

    public boolean canAcquire(UUID actorId, long nowTick) {
        if (actorId == null || state == State.GOAL_LOCK || state == State.GK_HOLD) {
            return false;
        }
        if ((actorId.equals(lostControl) && nowTick < recoverAt) || isGkReholdIgnored(actorId, nowTick)) {
            return false;
        }
        if (state == State.RELEASE_GRACE && nowTick < graceUntilTick && actorId.equals(lastKickerId)) {
            return false;
        }
        if (state == State.CONTROLLED) {
            if (actorId.equals(carrierId)) {
                return true;
            }
            return nowTick >= protectedUntilTick && (nowTick - lastStealTick >= STEAL_COOLDOWN_TICKS);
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
        return tryAcquire(actorId, actorVx, actorVz, sneaking, sprinting, false, distHoriz, ballLocalY, ball, nowTick);
    }

    public boolean tryAcquire(UUID actorId, double actorVx, double actorVz,
                              boolean sneaking, boolean sprinting, boolean actorIsPlayer,
                              double distHoriz, double ballLocalY,
                              SoccerPhysics.BallState ball, long nowTick) {
        return tryAcquire(actorId, actorVx, actorVz, sneaking, sprinting, actorIsPlayer,
                actorIsPlayer ? PLAYER_STEAL_PROTECTION_TICKS : STEAL_COOLDOWN_TICKS,
                distHoriz, ballLocalY, ball, nowTick);
    }

    public boolean tryAcquire(UUID actorId, double actorVx, double actorVz,
                              boolean sneaking, boolean sprinting, boolean actorIsPlayer,
                              int stealProtectionTicks,
                              double distHoriz, double ballLocalY,
                              SoccerPhysics.BallState ball, long nowTick) {
        if (!canAcquire(actorId, nowTick)) {
            return false;
        }
        boolean stealing = state == State.CONTROLLED && !actorId.equals(carrierId);
        double maxR = stealing ? STEAL_RADIUS : ACQUIRE_RADIUS;
        if (distHoriz > maxR || ballLocalY > (stealing ? 1.15 : ACQUIRE_HEIGHT) || ballLocalY < CONTROL_BREAK_BELOW) {
            return false;
        }

        if (state == State.CONTROLLED && actorId.equals(carrierId)) {
            dribbleMode = DribbleMode.fromInput(sneaking, sprinting);
            carrierIsPlayer = carrierIsPlayer || actorIsPlayer;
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
        carrierIsPlayer = actorIsPlayer;
        dribbleMode = nextMode;
        stateSinceTick = nowTick;
        lastTouchTick = nowTick - nextMode.touchIntervalTicks;
        protectReception(nowTick, stealProtectionTicks);
        return true;
    }

    private void protectReception(long nowTick, int ticks) {
        lastStealTick = nowTick;
        protectionTicks = Math.max(STEAL_COOLDOWN_TICKS, ticks);
        protectedUntilTick = nowTick + protectionTicks;
        lastCutbackTick = -1000L;
    }

    /**
     * Discrete foot-touch dribble update using local ball height above the carrier's feet.
     * Unbound free balls store world Y in {@code ball.y}, so callers MUST pass {@code ballLocalY}.
     */
    public TouchResult applyDribbleTouch(SoccerPhysics.BallState ball,
                                         double carrierU, double carrierW,
                                         double carrierVu, double carrierVw,
                                         double lookU, double lookW,
                                         boolean sneaking, boolean sprinting,
                                         long nowTick) {
        return applyDribbleTouch(ball, ball.y, carrierU, carrierW, carrierVu, carrierVw,
                lookU, lookW, sneaking, sprinting, nowTick);
    }

    public TouchResult applyDribbleTouch(SoccerPhysics.BallState ball,
                                         double ballLocalY,
                                         double carrierU, double carrierW,
                                         double carrierVu, double carrierVw,
                                         double lookU, double lookW,
                                         boolean sneaking, boolean sprinting,
                                         long nowTick) {
        if (state != State.CONTROLLED || carrierId == null) {
            return TouchResult.NONE;
        }
        double dist = Math.hypot(ball.u - carrierU, ball.w - carrierW);
        if (dist > CONTROL_BREAK_DIST || ballLocalY > CONTROL_BREAK_HEIGHT || ballLocalY < CONTROL_BREAK_BELOW) {
            state = State.FREE;
            carrierId = null;
            carrierIsPlayer = false;
            dribbleMode = DribbleMode.NONE;
            stateSinceTick = nowTick;
            protectedUntilTick = -1000L;
            return TouchResult.NONE;
        }

        DribbleMode mode = DribbleMode.fromInput(sneaking, sprinting);
        dribbleMode = mode;

        long sinceTouch = nowTick - lastTouchTick;
        if (sinceTouch < mode.minCutbackTicks) {
            return TouchResult.NONE;
        }

        double dirLen = Math.hypot(lookU, lookW);
        double fu = dirLen > 1.0e-5 ? lookU / dirLen : 1.0;
        double fw = dirLen > 1.0e-5 ? lookW / dirLen : 0.0;

        double bvu = ball.vu;
        double bvw = ball.vw;
        double bSpd = Math.hypot(bvu, bvw);

        double turnAngleDeg = 0.0;
        if (bSpd > 0.55) {
            double cosA = clamp((bvu * fu + bvw * fw) / bSpd, -1.0, 1.0);
            turnAngleDeg = Math.toDegrees(Math.acos(cosA));
        }

        boolean isCutback = bSpd > 0.55 && turnAngleDeg >= mode.cutbackAngleDeg;
        if (isCutback) {
            // Only cut back when the foot can realistically reach the rolling ball.
            if (dist > CUTBACK_REACH_DIST) {
                return TouchResult.NONE;
            }
            lastTouchTick = nowTick;

            // Decompose old velocity relative to new heading (f).
            double vPar = bvu * fu + bvw * fw;
            double vPerpU = bvu - vPar * fu;
            double vPerpW = bvw - vPar * fw;

            // Brake old inertia first (SHIELD snaps tight; SPRINT_KNOCK visibly skids outward).
            double keep = mode.cutbackBrakeKeep;
            double keptPerpU = vPerpU * keep;
            double keptPerpW = vPerpW * keep;
            double keptPar = Math.max(0.0, vPar) * keep;

            double carrierFwd = Math.max(0.0, carrierVu * fu + carrierVw * fw);
            double targetU = carrierU + fu * mode.leadDist;
            double targetW = carrierW + fw * mode.leadDist;
            double errAlong = (targetU - ball.u) * fu + (targetW - ball.w) * fw;

            double pushSpd = clamp((carrierFwd + Math.max(0.0, errAlong) * 2.0 + mode.dragFeed) * mode.cutbackPushScale,
                    mode.minPushSpeed, mode.maxPushSpeed);
            double newPar = Math.min(mode.maxPushSpeed, Math.max(keptPar + mode.minPushSpeed * 0.45, pushSpd));

            ball.vu = fu * newPar + keptPerpU;
            ball.vw = fw * newPar + keptPerpW;
            // Clamp total speed cleanly inside tier envelope.
            double resSpd = Math.hypot(ball.vu, ball.vw);
            double cutCap = Math.min(mode.maxPushSpeed, Math.hypot(carrierVu, carrierVw) + mode.dragFeed);
            if (resSpd > cutCap) {
                double k = cutCap / resSpd;
                ball.vu *= k;
                ball.vw *= k;
            }
            double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
            ball.wu = ball.vw / r;
            ball.ww = -ball.vu / r;
            ball.wy *= 0.45;
            lastCutbackTick = nowTick;
            protectedUntilTick = Math.max(protectedUntilTick, nowTick + Math.max(protectionTicks, CUTBACK_DODGE_PROTECTION_TICKS));
            return TouchResult.CUTBACK;
        }

        // Between regular push beats, do NOT touch velocity at all (100% pure inertial roll).
        if (sinceTouch < mode.touchIntervalTicks) {
            return TouchResult.NONE;
        }

        double targetU = carrierU + fu * mode.leadDist;
        double targetW = carrierW + fw * mode.leadDist;
        double errU = targetU - ball.u;
        double errW = targetW - ball.w;
        double errMag = Math.hypot(errU, errW);
        double errAlong = errU * fu + errW * fw;
        double carrierFwd = Math.max(0.0, carrierVu * fu + carrierVw * fw);

        // If the carrier stops, let a correctly placed ball settle instead of tapping it away.
        if (carrierFwd < 0.10 && errAlong <= 0.04 && bSpd < 0.10) {
            return TouchResult.NONE;
        }

        lastTouchTick = nowTick;

        // Forward small-angle rhythmic push aimed smoothly toward the lead point ahead of the foot.
        double aimU = fu;
        double aimW = fw;
        if (errMag > 0.18 && errAlong > -0.25) {
            double toTargetU = errU / errMag;
            double toTargetW = errW / errMag;
            double blend = mode == DribbleMode.SHIELD ? 0.50 : (mode == DribbleMode.NORMAL ? 0.38 : 0.25);
            double mixU = fu * (1.0 - blend) + toTargetU * blend;
            double mixW = fw * (1.0 - blend) + toTargetW * blend;
            double mixLen = Math.hypot(mixU, mixW);
            if (mixLen > 1.0e-5) {
                aimU = mixU / mixLen;
                aimW = mixW / mixLen;
            }
        }

        // Correct the signed lead error over one touch interval. A ball already ahead must slow down.
        double interval = mode.touchIntervalTicks * SoccerPhysics.TICK_DT;
        double rollLoss = SoccerPhysics.GROUND_ROLL_DECEL + SoccerPhysics.GROUND_ROLL_DRAG * carrierFwd;
        if (carrierFwd > SoccerPhysics.MAX_SPIN * SoccerFieldSpec.DEFAULT_BALL_RADIUS) {
            rollLoss += SoccerPhysics.GROUND_SLIDE_FRICTION;
        }
        double feed = rollLoss * interval * 0.5;
        double pushSpd = clamp(carrierFwd + feed + errAlong * 0.70 / interval, 0.0,
                Math.min(mode.maxPushSpeed, carrierFwd + mode.dragFeed));
        ball.vu = aimU * pushSpd;
        ball.vw = aimW * pushSpd;
        if (ball.onGround && mode.knockHopVy > 0.0) {
            ball.vy = Math.max(ball.vy, mode.knockHopVy);
            ball.onGround = false;
        }
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        ball.wu = ball.vw / r;
        ball.ww = -ball.vu / r;
        return TouchResult.PUSH;
    }

    /** Backwards-compatible wrapper returning true whenever a physical push or cutback touch occurred. */
    public boolean applySoftDribble(SoccerPhysics.BallState ball,
                                    double carrierU, double carrierW,
                                    double carrierVu, double carrierVw,
                                    double lookU, double lookW,
                                    boolean sneaking, boolean sprinting,
                                    long nowTick) {
        return applyDribbleTouch(ball, carrierU, carrierW, carrierVu, carrierVw,
                lookU, lookW, sneaking, sprinting, nowTick) != TouchResult.NONE;
    }

    /** Only the first trap is a reception. Repeated stops do not refresh protection. */
    public boolean trapBall(UUID actorId, boolean player, int ticks, SoccerPhysics.BallState ball, long nowTick) {
        if (!canAcquire(actorId, nowTick) || (carrierId != null && !carrierId.equals(actorId))) return false;
        if (carrierId == null) {
            protectReception(nowTick, ticks);
            carrierId = actorId;
            carrierIsPlayer = player;
            stateSinceTick = nowTick;
        }
        ball.vu *= 0.15;
        ball.vw *= 0.15;
        ball.vy = Math.min(ball.vy, 0.1);
        ball.wu *= 0.2;
        ball.ww *= 0.2;
        ball.wy *= 0.2;
        state = State.CONTROLLED;
        dribbleMode = DribbleMode.SHIELD;
        return true;
    }

    /**
     * Executes an immediate kick (no post-release delay!).
     * Side-spin (curl) is driven solely by yawSwipeDegPerTick, never by lateral A/D movement.
     */
    public boolean executeKick(UUID actorId, KickAction action, float rawCharge,
                               double lookU, double lookW, double lookPitchDeg,
                               float yawSwipeDegPerTick, SoccerPhysics.BallState ball, long nowTick) {
        return executeKick(actorId, action, rawCharge, lookU, lookW, lookPitchDeg,
                yawSwipeDegPerTick, ball, nowTick, false);
    }

    public boolean executeKick(UUID actorId, KickAction action, float rawCharge,
                               double lookU, double lookW, double lookPitchDeg,
                               float yawSwipeDegPerTick, SoccerPhysics.BallState ball,
                               long nowTick, boolean volleyBonus) {
        if (actorId == null || state == State.GOAL_LOCK || state == State.GK_HOLD) {
            return false;
        }
        if (state == State.CONTROLLED && carrierId != null && !actorId.equals(carrierId)) {
            return false;
        }
        double charge = clamp01(rawCharge);
        if (action == KickAction.STOP) {
            return trapBall(actorId, true, PLAYER_STEAL_PROTECTION_TICKS, ball, nowTick);
        }

        double dirLen = Math.hypot(lookU, lookW);
        double fu = dirLen > 1.0e-5 ? lookU / dirLen : 1.0;
        double fw = dirLen > 1.0e-5 ? lookW / dirLen : 0.0;

        double speed;
        double elevDeg;
        double topspin;
        double swipeScale;
        if (action == KickAction.PASS) {
            speed = PASS_MIN_SPEED + (PASS_MAX_SPEED - PASS_MIN_SPEED) * charge;
            // Passes hug the ground cleanly, with slight lift only when looking sharply up.
            elevDeg = Math.max(1.5, Math.min(14.0, 2.0 + Math.max(0.0, -lookPitchDeg) * 0.22));
            topspin = 4.0;
            swipeScale = 0.35;
        } else if (action == KickAction.LOB) {
            speed = LOB_MIN_SPEED + (LOB_MAX_SPEED - LOB_MIN_SPEED) * charge;
            // Lofted chip/lob arcs smoothly over defenders and checks gently with mild backspin.
            elevDeg = clamp(28.0 + Math.max(0.0, -lookPitchDeg) * 0.35 + charge * 6.0, 26.0, 44.0);
            topspin = -(5.0 + 7.0 * charge);
            swipeScale = 0.45;
        } else if (action == KickAction.HEADER) {
            speed = HEADER_MIN_SPEED + (HEADER_MAX_SPEED - HEADER_MIN_SPEED) * charge;
            if (lookPitchDeg >= 6.0) {
                elevDeg = clamp(-lookPitchDeg * 0.35, -10.0, 2.0); // Downward glancing header
            } else {
                elevDeg = clamp((-lookPitchDeg + 4.0) * 0.55, 2.0, 30.0);
            }
            topspin = 4.0 + 6.0 * charge;
            swipeScale = 0.25;
        } else {
            speed = charge <= 0.90
                    ? SHOOT_MIN_SPEED + (SHOOT_MAX_SPEED - SHOOT_MIN_SPEED) * charge / 0.90
                    : SHOOT_MAX_SPEED + (POWER_SHOT_SPEED - SHOOT_MAX_SPEED) * (charge - 0.90) / 0.10;
            speed = Math.min(POWER_SHOT_SPEED, volleyBonus ? speed * 1.10 : speed);
            // Minecraft pitch: negative = looking UP, positive = looking DOWN.
            if (lookPitchDeg >= 8.0) {
                elevDeg = 2.0; // Driven grass-cutter low shot
            } else {
                double lift = (-lookPitchDeg + 6.0) * 0.52;
                elevDeg = Math.max(3.5, Math.min(36.0, lift));
            }
            topspin = 6.0 + 10.0 * charge;
            swipeScale = 1.0;
        }

        double elevRad = Math.toRadians(elevDeg);
        double horiz = speed * Math.cos(elevRad);
        double vy = speed * Math.sin(elevRad);

        ball.vu = fu * horiz;
        ball.vy = vy;
        ball.vw = fw * horiz;
        ball.onGround = false;

        // Apply pure Magnus curve spin driven only by crosshair swipe rate at release.
        double swipeSpin = clamp(yawSwipeDegPerTick * 1.45, -MAX_SWIPE_SPIN, MAX_SWIPE_SPIN) * swipeScale;
        ball.wy = swipeSpin;
        // Axis perpendicular to forward in horizontal plane: (fw, 0, -fu) rolls forward.
        ball.wu = fw * topspin;
        ball.ww = -fu * topspin;

        lastKickerId = actorId;
        carrierId = null;
        carrierIsPlayer = false;
        gkHoldTeam = SoccerFieldSpec.TEAM_NONE;
        gkHoldUntilTick = -1000L;
        dribbleMode = DribbleMode.NONE;
        state = State.RELEASE_GRACE;
        stateSinceTick = nowTick;
        graceUntilTick = nowTick + RELEASE_GRACE_DURATION;
        protectedUntilTick = -1000L;
        return true;
    }

    /** Releases a GK_HOLD ball with a crisp directional hand throw (low/mid fast counter-attack arc). */
    public boolean executeGkThrow(UUID gkId, float rawCharge, double lookU, double lookW,
                                  double lookPitchDeg, SoccerPhysics.BallState ball, long nowTick) {
        return executeGkThrow(gkId, rawCharge, lookU, lookW, lookPitchDeg, ball, nowTick, Double.NaN, Double.NaN);
    }

    public boolean executeGkThrow(UUID gkId, float rawCharge, double lookU, double lookW,
                                  double lookPitchDeg, SoccerPhysics.BallState ball, long nowTick,
                                  double gkLocalU, double gkLocalW) {
        if (gkId == null || state != State.GK_HOLD || !gkId.equals(carrierId) || ball == null) {
            return false;
        }
        double dirLen = Math.hypot(lookU, lookW);
        double fu = dirLen > 1.0e-5 ? lookU / dirLen : 1.0;
        double fw = dirLen > 1.0e-5 ? lookW / dirLen : 0.0;
        double charge = clamp01(rawCharge);
        double speed = GK_THROW_MIN_SPEED + (GK_THROW_MAX_SPEED - GK_THROW_MIN_SPEED) * charge;
        double elevDeg = clamp(10.0 + Math.max(0.0, -lookPitchDeg) * 0.25 + charge * 6.0, 8.0, 24.0);
        double elevRad = Math.toRadians(elevDeg);
        double horiz = speed * Math.cos(elevRad);

        // Push release origin 0.92m ahead of GK center along release direction so ball clears chest/body hitbox.
        if (!Double.isNaN(gkLocalU) && !Double.isNaN(gkLocalW)) {
            ball.u = gkLocalU + fu * GK_RELEASE_FORWARD_OFFSET;
            ball.w = gkLocalW + fw * GK_RELEASE_FORWARD_OFFSET;
        } else {
            ball.u += fu * (GK_RELEASE_FORWARD_OFFSET * 0.55);
            ball.w += fw * (GK_RELEASE_FORWARD_OFFSET * 0.55);
        }
        ball.y = Math.max(ball.y, 0.95);

        ball.vu = fu * horiz;
        ball.vy = speed * Math.sin(elevRad);
        ball.vw = fw * horiz;
        ball.onGround = false;
        ball.wy = 0.0;
        ball.wu = fw * 3.5;
        ball.ww = -fu * 3.5;

        int releasedTeam = gkHoldTeam;
        markGkReleased(gkId, releasedTeam, nowTick);
        lastKickerId = gkId;
        carrierId = null;
        carrierIsPlayer = false;
        gkHoldTeam = SoccerFieldSpec.TEAM_NONE;
        gkHoldUntilTick = -1000L;
        dribbleMode = DribbleMode.NONE;
        state = State.RELEASE_GRACE;
        stateSinceTick = nowTick;
        graceUntilTick = nowTick + RELEASE_GRACE_DURATION;
        protectedUntilTick = -1000L;
        return true;
    }

    /** Releases a GK_HOLD ball with a long high-arc punt / drop-kick upfield. */
    public boolean executeGkPunt(UUID gkId, float rawCharge, double lookU, double lookW,
                                 double lookPitchDeg, SoccerPhysics.BallState ball, long nowTick) {
        return executeGkPunt(gkId, rawCharge, lookU, lookW, lookPitchDeg, ball, nowTick, Double.NaN, Double.NaN);
    }

    public boolean executeGkPunt(UUID gkId, float rawCharge, double lookU, double lookW,
                                 double lookPitchDeg, SoccerPhysics.BallState ball, long nowTick,
                                 double gkLocalU, double gkLocalW) {
        if (gkId == null || state != State.GK_HOLD || !gkId.equals(carrierId) || ball == null) {
            return false;
        }
        double dirLen = Math.hypot(lookU, lookW);
        double fu = dirLen > 1.0e-5 ? lookU / dirLen : 1.0;
        double fw = dirLen > 1.0e-5 ? lookW / dirLen : 0.0;
        double charge = clamp01(rawCharge);
        double speed = Math.min(MAX_KICK_SPEED, GK_PUNT_MIN_SPEED + (GK_PUNT_MAX_SPEED - GK_PUNT_MIN_SPEED) * charge);
        double elevDeg = clamp(28.0 + Math.max(0.0, -lookPitchDeg) * 0.28 + charge * 5.0, 24.0, 40.0);
        double elevRad = Math.toRadians(elevDeg);
        double horiz = speed * Math.cos(elevRad);

        // Push release origin 0.92m ahead of GK center along punt direction.
        if (!Double.isNaN(gkLocalU) && !Double.isNaN(gkLocalW)) {
            ball.u = gkLocalU + fu * GK_RELEASE_FORWARD_OFFSET;
            ball.w = gkLocalW + fw * GK_RELEASE_FORWARD_OFFSET;
        } else {
            ball.u += fu * (GK_RELEASE_FORWARD_OFFSET * 0.55);
            ball.w += fw * (GK_RELEASE_FORWARD_OFFSET * 0.55);
        }
        ball.y = Math.max(ball.y, 0.85);

        ball.vu = fu * horiz;
        ball.vy = speed * Math.sin(elevRad);
        ball.vw = fw * horiz;
        ball.onGround = false;
        ball.wy = 0.0;
        ball.wu = -fw * 4.0;
        ball.ww = fu * 4.0;

        int releasedTeam = gkHoldTeam;
        markGkReleased(gkId, releasedTeam, nowTick);
        lastKickerId = gkId;
        carrierId = null;
        carrierIsPlayer = false;
        gkHoldTeam = SoccerFieldSpec.TEAM_NONE;
        gkHoldUntilTick = -1000L;
        dribbleMode = DribbleMode.NONE;
        state = State.RELEASE_GRACE;
        stateSinceTick = nowTick;
        graceUntilTick = nowTick + RELEASE_GRACE_DURATION;
        protectedUntilTick = -1000L;
        return true;
    }

    /**A defender needs a clear route to the exposed foot, even at short range. */
    public static boolean maidCoversBall(double du, double dw, double bu, double bw,
                                         boolean shielding, int difficulty) {
        double reach = Math.hypot(du - bu, dw - bw);
        double lead = Math.hypot(bu, bw);
        if (lead > 1.08 || reach < .32) return false;
        double projection = (du * bu + dw * bw) / Math.max(.01, Math.hypot(du, dw));
        if (projection < -.08 && Math.abs(du * bw - dw * bu) < .42 * reach) return true;
        if (!shielding) return false;
        double tier = Math.max(0, Math.min(4, difficulty));
        return reach > 1.14 - .095 * tier || (lead < .4 + .065 * tier && reach > .68 - .06 * tier);
    }

    /**
     * Active off-ball standing tackle lunge by a defending player against an opposing carrier.
     * Respects cutback dodge windows and differentiates sneak-shielded carriers (poke loose)
     * from exposed carriers (clean steal).
     */
    public TackleOutcome tryPlayerTackle(UUID tacklerId,
                                         double tacklerU, double tacklerW,
                                         double tacklerVu, double tacklerVw,
                                         double lookU, double lookW,
                                         double ballLocalY,
                                         boolean carrierSneaking,
                                         SoccerPhysics.BallState ball,
                                         long nowTick) {
        if (tacklerId == null || state != State.CONTROLLED || carrierId == null
                || tacklerId.equals(carrierId) || state == State.GOAL_LOCK) {
            return TackleOutcome.OUT_OF_RANGE;
        }
        double dist = Math.hypot(ball.u - tacklerU, ball.w - tacklerW);
        if (dist > TACKLE_REACH_DIST || ballLocalY > 1.45 || ballLocalY < CONTROL_BREAK_BELOW) {
            return TackleOutcome.OUT_OF_RANGE;
        }
        if (!canStealNow(tacklerId, nowTick) || isCutbackProtected(nowTick)) {
            return TackleOutcome.PROTECTED;
        }

        double dirLen = Math.hypot(lookU, lookW);
        double fu = dirLen > 1.0e-5 ? lookU / dirLen : 1.0;
        double fw = dirLen > 1.0e-5 ? lookW / dirLen : 0.0;

        // Challenging a maid requires a reachable ball in the forward cone. Keep PvP reach unchanged.
        if (!carrierIsPlayer && (dist > 1.55 || dirLen < 1.0e-5
                || (ball.u - tacklerU) * fu + (ball.w - tacklerW) * fw < dist * .65)) {
            return TackleOutcome.OUT_OF_RANGE;
        }
        if (carrierSneaking || dribbleMode == DribbleMode.SHIELD) {
            if (dist > STEAL_RADIUS) return TackleOutcome.PROTECTED;
            // Shielding resists a clean strip, turning the lunge into a loose-ball poke.
            ball.vu = fu * 5.6;
            ball.vw = fw * 5.6;
            ball.vy = Math.max(ball.vy, 0.75);
            ball.onGround = false;
            lastKickerId = carrierId;
            carrierId = null;
            carrierIsPlayer = false;
            dribbleMode = DribbleMode.NONE;
            state = State.RELEASE_GRACE;
            stateSinceTick = nowTick;
            graceUntilTick = nowTick + 5;
            lastStealTick = nowTick;
            protectedUntilTick = -1000L;
            return TackleOutcome.POKE_LOOSE;
        }

        ball.vu = tacklerVu * 0.65 + fu * 2.4;
        ball.vw = tacklerVw * 0.65 + fw * 2.4;
        if (ball.vy > 0.0) {
            ball.vy *= 0.35;
        }
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        ball.wu = ball.vw / r;
        ball.ww = -ball.vu / r;
        state = State.CONTROLLED;
        carrierId = tacklerId;
        carrierIsPlayer = true;
        dribbleMode = DribbleMode.NORMAL;
        stateSinceTick = nowTick;
        lastTouchTick = nowTick - DribbleMode.NORMAL.touchIntervalTicks;
        // The tackler inherits the same match difficulty as the previous carrier.
        protectReception(nowTick, protectionTicks);
        return TackleOutcome.CLEAN_STEAL;
    }

    private static double clamp01(double v) {
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
