package io.github.hiroaaaa.ballsports.sport.hockey.core;

import java.util.UUID;

/**
 * Pure Java 8 hockey stick possession and shot/pass/deke/poke state machine.
 * Enforces normalized body-forward dot-product carry cones so pucks behind the player
 * are never magnetically snapped across the body.
 */
public final class HockeyStickState {
    public enum ActionType {
        WRIST_SHOT,
        SLAPSHOT,
        FLAT_PASS,
        SAUCER_PASS,
        DEKE,
        POKE_CHECK
    }

    public static final double FORWARD_CONE_COS = Math.cos(Math.toRadians(75.0));
    public static final double ACQUIRE_DIST = 1.65;
    public static final double ACQUIRE_HEIGHT = 0.72;
    public static final double BLADE_LEAD_DIST = 0.95;
    public static final double DETACH_DIST = 2.10;
    public static final int REACQUIRE_COOLDOWN_TICKS = 8;
    public static final int STRIPPED_COOLDOWN_TICKS = 12;

    public static final int CONTACT_TICKS = 2;

    /** Positive yaw is screen right. Keep the view free and bias only the blade sweep. */
    public static int sweepDegrees(float pressYaw, float yaw) {
        double delta = Math.IEEEremainder(yaw - pressYaw, 360.0);
        return (int) Math.round(Math.max(-18, Math.min(18, delta * .45)));
    }

    public static int boundedSweep(int degrees) {
        return Math.max(-18, Math.min(18, degrees));
    }

    public static final int WRIST_HOLD_MAX_TICKS = 5;
    public static final int SLAP_MAX_CHARGE_TICKS = 18;
    public static final int PASS_HOLD_MAX_TICKS = 6;
    public static final int SAUCER_MAX_CHARGE_TICKS = 14;
    public static final double SAUCER_PITCH_THRESHOLD_DEG = -18.0;

    public static final double WRIST_MIN_SPEED = 22.0;
    public static final double WRIST_MAX_SPEED = 32.0;
    public static final double SLAP_MIN_SPEED = 34.0;
    public static final double SLAP_MAX_SPEED = 51.0;
    public static final double PASS_MIN_SPEED = 14.0;
    public static final double PASS_MAX_SPEED = 26.0;
    public static final double SAUCER_MIN_SPEED = 13.5;
    public static final double SAUCER_MAX_SPEED = 23.5;

    public static final double POKE_REACH = 1.80;
    public static final double POKE_CONE_COS = Math.cos(Math.toRadians(38.0));
    public static final double POKE_IMPULSE_SPEED = 10.5;
    public static final int POKE_COOLDOWN_TICKS = 22;

    public static final int DEKE_COOLDOWN_TICKS = 16;
    public static final int SHOT_COOLDOWN_TICKS = 6;
    public static final int SLAP_COOLDOWN_TICKS = 10;
    public static final int PASS_COOLDOWN_TICKS = 5;

    private double previousU = Double.NaN, previousW, handlePhase;
    private UUID carrierId;
    // A second release must not cancel the first skater's reacquisition window.
    private final java.util.Map<UUID, Long> blockedUntil = new java.util.HashMap<>();
    private long lastDekeTick = -1000L;
    private long lastPokeTick = -1000L;
    private long lastShotTick = -1000L;
    private UUID lastShooter;
    private int lastDekeSide = 1;
    private boolean goalLocked;

    public UUID carrierId() { return carrierId; }
    public boolean isGoalLocked() { return goalLocked; }
    public int lastDekeSide() { return lastDekeSide; }

    public void setGoalLocked(boolean locked) {
        this.goalLocked = locked;
        if (locked) {
            this.carrierId = null;
        }
    }

    public void reset() {
        this.carrierId = null;
        blockedUntil.clear();
        this.goalLocked = false;
    }

    /** Normalized body-forward dot product check: dot(normalize(offset), normalize(bodyFacing)) >= cos(75°). */
    public static boolean isInForwardCone(double offU, double offW, double faceU, double faceW) {
        double offLen = Math.hypot(offU, offW);
        if (offLen <= 1.0e-4) {
            return true;
        }
        double fLen = Math.hypot(faceU, faceW);
        if (fLen <= 1.0e-5) {
            return false;
        }
        double dot = (offU * faceU + offW * faceW) / (offLen * fLen);
        return dot >= FORWARD_CONE_COS;
    }

    public static boolean isInPokeCone(double offU, double offW, double faceU, double faceW) {
        double offLen = Math.hypot(offU, offW);
        if (offLen > POKE_REACH) {
            return false;
        }
        if (offLen <= 1.0e-4) {
            return true;
        }
        double fLen = Math.hypot(faceU, faceW);
        if (fLen <= 1.0e-5) {
            return false;
        }
        double dot = (offU * faceU + offW * faceW) / (offLen * fLen);
        return dot >= POKE_CONE_COS;
    }

    public boolean canAcquire(UUID playerId, long nowTick) {
        if (playerId == null || goalLocked || carrierId != null) {
            return false;
        }
        Long until = blockedUntil.get(playerId);
        return until == null || nowTick >= until;
    }

    public boolean catchGlove(UUID id, long now) {
        if (!canAcquire(id, now)) return false;
        previousU = Double.NaN;
        handlePhase = 0;
        carrierId = id;
        return true;
    }

    public boolean tryAcquire(UUID playerId, double offU, double offW, double localPuckY,
                              double faceU, double faceW, long nowTick) {
        if (!canAcquire(playerId, nowTick)) {
            return false;
        }
        double dist = Math.hypot(offU, offW);
        if (dist > ACQUIRE_DIST || localPuckY > ACQUIRE_HEIGHT || localPuckY < -0.5) {
            return false;
        }
        if (!isInForwardCone(offU, offW, faceU, faceW)) {
            return false;
        }
        previousU = Double.NaN;
        handlePhase = 0;
        this.carrierId = playerId;
        return true;
    }

    /**
     * Smoothly guides a carried puck onto the stick blade anchor ahead of the player.
     * Detaches crisply with cooldown if the player spins away beyond the forward cone or moves too far.
     */
    public boolean updateBladeFollow(HockeyPhysics.PuckState puck, double playerU, double playerW,
                                     double playerVu, double playerVw, double faceU, double faceW,
                                     double localPuckY, long nowTick) {
        if (carrierId == null || goalLocked) {
            return false;
        }
        double offU = puck.u - playerU;
        double offW = puck.w - playerW;
        double dist = Math.hypot(offU, offW);
        if (dist > DETACH_DIST || localPuckY > 1.05 || !isInForwardCone(offU, offW, faceU, faceW)) {
            releaseWithCooldown(carrierId, nowTick, REACQUIRE_COOLDOWN_TICKS);
            return false;
        }
        double fLen = Math.hypot(faceU, faceW);
        double fu = fLen > 1.0e-5 ? faceU / fLen : 1.0;
        double fw = fLen > 1.0e-5 ? faceW / fLen : 0.0;
        // Server player velocity may omit client-driven skating. Follow the actual stride.
        double stride = Double.isNaN(previousU) ? 0 : Math.hypot(playerU - previousU, playerW - previousW);
        if (stride > .001 && stride <= .8) {
            playerVu = (playerU - previousU) * 20;
            playerVw = (playerW - previousW) * 20;
            handlePhase += Math.min(.36, stride * 1.5);
        }
        previousU = playerU;
        previousW = playerW;
        double weave = .18 * Math.sin(handlePhase) * Math.min(1, stride * 7);
        double anchorU = playerU + fu * BLADE_LEAD_DIST - fw * weave;
        double anchorW = playerW + fw * BLADE_LEAD_DIST + fu * weave;
        double errU = anchorU - puck.u;
        double errW = anchorW - puck.w;
        puck.vu = playerVu + errU * 8.5;
        puck.vw = playerVw + errW * 8.5;
        puck.onIce = true;
        puck.vy = 0.0;
        return true;
    }

    public void releaseWithCooldown(UUID playerId, long nowTick, int ticks) {
        if (playerId != null && playerId.equals(carrierId)) {
            carrierId = null;
        }
        blockedUntil.values().removeIf(expiry -> expiry <= nowTick);
        if (playerId != null) blockedUntil.put(playerId, nowTick + Math.max(1, ticks));
    }

    /** Executes wrist shot or charged slapshot while carrying. Returns true if fired. */
    public boolean executeShot(UUID playerId, boolean isSlapshot, float charge01,
                               double faceU, double faceW, double lookPitchDeg,
                               HockeyPhysics.PuckState puck, long nowTick) {
        if (playerId == null || goalLocked || !playerId.equals(carrierId)) {
            return false;
        }
        int cd = isSlapshot ? SLAP_COOLDOWN_TICKS : SHOT_COOLDOWN_TICKS;
        if (playerId.equals(lastShooter) && nowTick - lastShotTick < cd) {
            return false;
        }
        double c = clamp01(charge01);
        double fLen = Math.hypot(faceU, faceW);
        double fu = fLen > 1.0e-5 ? faceU / fLen : 1.0;
        double fw = fLen > 1.0e-5 ? faceW / fLen : 0.0;

        double speed;
        double elevDeg;
        if (isSlapshot) {
            speed = SLAP_MIN_SPEED + (SLAP_MAX_SPEED - SLAP_MIN_SPEED) * c;
            // Raised slapshot climbs cleanly when looking up for top-shelf corners; capped safely below CCD limit.
            elevDeg = clamp(2.0 + Math.max(0.0, -lookPitchDeg) * 0.42 + c * 4.0, 2.0, 22.0);
        } else {
            speed = WRIST_MIN_SPEED + (WRIST_MAX_SPEED - WRIST_MIN_SPEED) * c;
            // Wrist shots hug the ice flat unless player clearly looks up.
            elevDeg = lookPitchDeg <= -14.0 ? clamp((-lookPitchDeg - 10.0) * 0.45, 0.0, 12.0) : 0.6;
        }
        speed = Math.min(HockeyPhysics.MAX_SPEED - 2.0, speed);
        double rad = Math.toRadians(elevDeg);
        double horiz = speed * Math.cos(rad);
        puck.vu = fu * horiz;
        puck.vy = speed * Math.sin(rad);
        puck.vw = fw * horiz;
        puck.onIce = elevDeg <= 1.2;
        puck.spinYawPerSec = (float) (isSlapshot ? 560.0 : 320.0);
        lastShooter = playerId;
        lastShotTick = nowTick;
        releaseWithCooldown(playerId, nowTick, REACQUIRE_COOLDOWN_TICKS);
        return true;
    }

    /** Executes flat bank pass or elevated saucer pass while carrying. */
    public boolean executePass(UUID playerId, boolean isSaucer, float charge01,
                               double faceU, double faceW, double lookPitchDeg,
                               HockeyPhysics.PuckState puck, long nowTick) {
        if (playerId == null || goalLocked || !playerId.equals(carrierId)) {
            return false;
        }
        if (playerId.equals(lastShooter) && nowTick - lastShotTick < PASS_COOLDOWN_TICKS) {
            return false;
        }
        double c = clamp01(charge01);
        double fLen = Math.hypot(faceU, faceW);
        double fu = fLen > 1.0e-5 ? faceU / fLen : 1.0;
        double fw = fLen > 1.0e-5 ? faceW / fLen : 0.0;

        boolean saucer = isSaucer || lookPitchDeg <= SAUCER_PITCH_THRESHOLD_DEG;
        double speed = saucer
                ? SAUCER_MIN_SPEED + (SAUCER_MAX_SPEED - SAUCER_MIN_SPEED) * c
                : PASS_MIN_SPEED + (PASS_MAX_SPEED - PASS_MIN_SPEED) * c;
        double elevDeg = saucer ? clamp(16.0 + c * 8.0, 16.0, 24.0) : 0.0;
        double rad = Math.toRadians(elevDeg);
        double horiz = speed * Math.cos(rad);
        puck.vu = fu * horiz;
        puck.vy = speed * Math.sin(rad);
        puck.vw = fw * horiz;
        puck.onIce = !saucer;
        puck.spinYawPerSec = (float) (saucer ? 420.0 : 220.0);
        lastShooter = playerId;
        lastShotTick = nowTick;
        releaseWithCooldown(playerId, nowTick, REACQUIRE_COOLDOWN_TICKS);
        return true;
    }

    /**
     * Executes lateral Deke / Toe-Drag across the body front.
     * Returns +1 (right) or -1 (left) when executed, or 0 if on cooldown / invalid.
     */
    public int executeDeke(UUID playerId, int strafeSign, double faceU, double faceW,
                           HockeyPhysics.PuckState puck, long nowTick) {
        if (playerId == null || goalLocked || !playerId.equals(carrierId)) {
            return 0;
        }
        if (nowTick - lastDekeTick < DEKE_COOLDOWN_TICKS) {
            return 0;
        }
        double fLen = Math.hypot(faceU, faceW);
        double fu = fLen > 1.0e-5 ? faceU / fLen : 1.0;
        double fw = fLen > 1.0e-5 ? faceW / fLen : 0.0;
        // Right perpendicular vector in (u, w)
        double ru = -fw;
        double rw = fu;
        int side = strafeSign != 0 ? (strafeSign > 0 ? 1 : -1) : -lastDekeSide;
        lastDekeSide = side;
        lastDekeTick = nowTick;
        puck.u += ru * side * 0.72 + fu * 0.14;
        puck.w += rw * side * 0.72 + fw * 0.14;
        puck.vu += ru * side * 6.0 + fu * 2.2;
        puck.vw += rw * side * 6.0 + fw * 2.2;
        puck.spinYawPerSec += side * 240.0F;
        return side;
    }

    /** Executes off-puck Poke Check against a free or opponent-carried puck inside the 1.8m forward cone. */
    public boolean executePokeCheck(UUID actorId, double offU, double offW, double localPuckY,
                                    double faceU, double faceW, HockeyPhysics.PuckState puck, long nowTick) {
        if (actorId == null || goalLocked || nowTick - lastPokeTick < POKE_COOLDOWN_TICKS) {
            return false;
        }
        if (actorId.equals(carrierId)) {
            return false;
        }
        lastPokeTick = nowTick;
        if (localPuckY > 0.95 || localPuckY < -0.5 || !isInPokeCone(offU, offW, faceU, faceW)) {
            return false;
        }
        if (carrierId != null) {
            releaseWithCooldown(carrierId, nowTick, STRIPPED_COOLDOWN_TICKS);
        }
        double fLen = Math.hypot(faceU, faceW);
        double fu = fLen > 1.0e-5 ? faceU / fLen : 1.0;
        double fw = fLen > 1.0e-5 ? faceW / fLen : 0.0;
        puck.vu = fu * POKE_IMPULSE_SPEED;
        puck.vw = fw * POKE_IMPULSE_SPEED;
        puck.vy = 0.0;
        puck.onIce = true;
        return true;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double clamp01(double v) {
        return Double.isNaN(v) ? 0.0 : clamp(v, 0.0, 1.0);
    }
}
