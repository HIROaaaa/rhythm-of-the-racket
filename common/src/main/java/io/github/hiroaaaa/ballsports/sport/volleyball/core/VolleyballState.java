package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import java.util.UUID;

public final class VolleyballState {
    private boolean finished;

    public static int tier(int current, boolean active, int key, double scroll) {
        if (!active) return current;
        if (key >= 1 && key <= 9) return key;
        return Math.max(1, Math.min(9, current + (int)Math.signum(scroll)));
    }
    public boolean active(boolean onCourt, boolean eligible) {
        return !finished && onCourt && eligible;
    }

    public UUID finish(UUID owner, UUID nextServer) {
        if (finished) return null;
        finished = true;
        return nextServer == null ? owner : nextServer;
    }

    public static boolean mustDrop(boolean inserted, int remaining) {
        return !inserted && remaining > 0;
    }
}
