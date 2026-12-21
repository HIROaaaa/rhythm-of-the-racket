package io.github.hiroaaaa.ballsports.sport.volleyball.core;

/**
 * Pure watchdog state for an active volleyball match (singles or doubles).
 * Prevents transient chunk blips, off-court maid saves, lost/reloaded balls, or brief
 * respawns from silently aborting a long-running match, while preserving hard cleanups
 * for genuinely broken courts or permanently absent participants.
 */
public final class VolleySessionHealth {
    public static final int MAX_SEATS = 4;
    public static final int BALL_MISSING_RECOVER_TICKS = 60;
    public static final int COURT_MISSING_GRACE_TICKS = 100;
    public static final int MAID_ABSENT_GRACE_TICKS = 600;
    public static final int PLAYER_ABSENT_GRACE_TICKS = 1200;

    private int courtMissing;
    private int ballMissing;
    private final int[] seatAbsent = new int[MAX_SEATS];

    public void reset() {
        courtMissing = 0;
        ballMissing = 0;
        for (int i = 0; i < MAX_SEATS; i++) {
            seatAbsent[i] = 0;
        }
    }

    /** Returns false only when the court is missing past grace or loaded and genuinely broken. */
    public boolean tickCourt(boolean found, boolean loaded, boolean intact) {
        if (!found) {
            return ++courtMissing <= COURT_MISSING_GRACE_TICKS;
        }
        courtMissing = 0;
        if (!loaded) {
            return true;
        }
        return intact;
    }

    /**
     * Evaluates the tracked live ball entity.
     * Returns true when the stale ball reference should be cleared and re-issued to the server.
     */
    public boolean shouldRecoverBall(boolean hasLiveRef, boolean ballPresent, boolean wrongType, boolean dead) {
        if (!hasLiveRef) {
            ballMissing = 0;
            return false;
        }
        if (wrongType) {
            ballMissing = 0;
            return true;
        }
        if (ballPresent && !dead) {
            ballMissing = 0;
            return false;
        }
        if (++ballMissing > BALL_MISSING_RECOVER_TICKS) {
            ballMissing = 0;
            return true;
        }
        return false;
    }

    public boolean isWaitingForBallRecovery() {
        return ballMissing > 0;
    }

    /**
     * Updates the continuous-absence counter for one seat (0..3).
     * Returns false only if that seat remained unavailable past its grace window.
     */
    public boolean tickSeat(int slot, boolean occupied, boolean maidSeat, boolean available) {
        if (slot < 0 || slot >= MAX_SEATS) {
            return true;
        }
        if (!occupied || available) {
            seatAbsent[slot] = 0;
            return true;
        }
        int limit = maidSeat ? MAID_ABSENT_GRACE_TICKS : PLAYER_ABSENT_GRACE_TICKS;
        return ++seatAbsent[slot] <= limit;
    }

    public int seatAbsentTicks(int slot) {
        return slot >= 0 && slot < MAX_SEATS ? seatAbsent[slot] : 0;
    }

    public int courtMissingTicks() {
        return courtMissing;
    }

    public int ballMissingTicks() {
        return ballMissing;
    }
}
