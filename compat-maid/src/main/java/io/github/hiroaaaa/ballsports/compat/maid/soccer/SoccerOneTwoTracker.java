package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import java.util.UUID;

/**
 * Give-and-go ("one-two" wall pass) state tracker (pure Java 8, zero MC/TLM imports).
 * When a player passes to a teammate maid and actively sprints forward into open space,
 * the maid recognizes the run and triggers a leading ground return pass before the window expires.
 */
public final class SoccerOneTwoTracker {
    public static final int WINDOW_TICKS = 60; // 3.0s
    public static final int MIN_SETTLE_TICKS = 6;
    public static final double MIN_FORWARD_RUN_DIST = 2.8;
    public static final double MIN_OPEN_SPACE_OPP_DIST = 2.0;

    private boolean active;
    private UUID passerId;
    private UUID receiverId;
    private int team;
    private double attackDir;
    private double startU;
    private double startW;
    private long startTick;
    private boolean confirmedReceived;

    public boolean isActive() {
        return active;
    }

    public UUID passerId() {
        return passerId;
    }

    public UUID receiverId() {
        return receiverId;
    }

    public boolean isConfirmedReceived() {
        return confirmedReceived;
    }

    public void clear() {
        active = false;
        passerId = null;
        receiverId = null;
        team = 0;
        attackDir = 1.0;
        startU = 0.0;
        startW = 0.0;
        startTick = 0L;
        confirmedReceived = false;
    }

    /** Records a player pass so the next teammate maid reception arms the wall-pass window. */
    public void recordPass(UUID passerId, int team, double attackDir,
                           double startU, double startW, long nowTick) {
        if (passerId == null) {
            return;
        }
        this.active = true;
        this.passerId = passerId;
        this.receiverId = null;
        this.team = team;
        this.attackDir = attackDir >= 0.0 ? 1.0 : -1.0;
        this.startU = startU;
        this.startW = startW;
        this.startTick = nowTick;
        this.confirmedReceived = false;
    }

    /** Called when an actor gains possession. Confirms teammate reception or discards on turnover. */
    public void onPossessionChanged(UUID newCarrierId, int newCarrierTeam, long nowTick) {
        if (!active) {
            return;
        }
        if (nowTick - startTick > WINDOW_TICKS) {
            clear();
            return;
        }
        if (newCarrierId == null) {
            return;
        }
        if (newCarrierTeam != team || newCarrierId.equals(passerId)) {
            clear();
            return;
        }
        this.receiverId = newCarrierId;
        this.confirmedReceived = true;
    }

    /** Discards expired window cleanly. Returns true if an active record expired and was cleared. */
    public boolean expireIfStale(long nowTick) {
        if (active && nowTick - startTick > WINDOW_TICKS) {
            clear();
            return true;
        }
        return false;
    }

    /**
     * Checks whether the designated receiving maid should immediately play the return through-ball.
     * Consumes and clears the active window on success or expiry.
     */
    public boolean shouldTriggerReturnPass(UUID maidId, long nowTick,
                                           double passerU, double passerW,
                                           double nearestOpponentDist) {
        if (!active || expireIfStale(nowTick)) {
            return false;
        }
        if (!confirmedReceived || maidId == null || !maidId.equals(receiverId)) {
            return false;
        }
        if (nowTick - startTick < MIN_SETTLE_TICKS) {
            return false;
        }
        double forwardAdvance = (passerU - startU) * attackDir;
        if (forwardAdvance >= MIN_FORWARD_RUN_DIST && nearestOpponentDist >= MIN_OPEN_SPACE_OPP_DIST) {
            return true;
        }
        return false;
    }
}
