package io.github.hiroaaaa.ballsports.card;

/** A screen may consume only the first press after all sneak keys are up. */
public final class SeatExitGuard {
    private boolean awaitShiftRelease;

    public void opened(boolean down) {
        awaitShiftRelease = down;
    }

    public void observeRelease(boolean anyDown) {
        if (!anyDown) awaitShiftRelease = false;
    }

    public boolean press(boolean mountedHere, boolean blocked) {
        // Screen.keyPressed also receives repeats. Even a rejected edge consumes the hold.
        if (awaitShiftRelease) return false;
        awaitShiftRelease = true;
        return mountedHere && !blocked;
    }
}
