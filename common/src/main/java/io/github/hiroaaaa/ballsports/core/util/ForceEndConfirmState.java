package io.github.hiroaaaa.ballsports.core.util;

/**
 * Deterministic two-step force-end confirmation window.
 * Armed state survives table sync packets, animation ticks, and phase transitions;
 * only explicit confirmation, timeout expiry, closing the screen, or match termination clears it.
 */
public final class ForceEndConfirmState {

    public static final long DEFAULT_TIMEOUT_MS = 10_000L;

    private final long timeoutMs;
    private long confirmUntilMs;

    public ForceEndConfirmState() {
        this(DEFAULT_TIMEOUT_MS);
    }

    public ForceEndConfirmState(long timeoutMs) {
        this.timeoutMs = Math.max(500L, timeoutMs);
    }

    public boolean isArmed(long nowMs) {
        if (confirmUntilMs > 0L && nowMs > confirmUntilMs) {
            confirmUntilMs = 0L;
        }
        return confirmUntilMs > 0L;
    }

    /**
     * Handles a force-end button press.
     *
     * @return true when this press confirms the force-end (second click inside the active window);
     *         false when this press arms the confirmation (first click).
     */
    public boolean press(long nowMs) {
        if (isArmed(nowMs)) {
            confirmUntilMs = 0L;
            return true;
        }
        confirmUntilMs = nowMs + timeoutMs;
        return false;
    }

    /** Clears an armed window only when it has expired. Returns true if it expired and cleared. */
    public boolean expireIfNeeded(long nowMs) {
        if (confirmUntilMs > 0L && nowMs > confirmUntilMs) {
            confirmUntilMs = 0L;
            return true;
        }
        return false;
    }

    public void reset() {
        confirmUntilMs = 0L;
    }
}
