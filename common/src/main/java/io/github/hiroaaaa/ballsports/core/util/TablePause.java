package io.github.hiroaaaa.ballsports.core.util;

import java.util.UUID;
import java.util.function.IntPredicate;

/** Human seats remain reserved throughout a round. Only the last return advances the clocks. */
public final class TablePause {
    private int missing;
    private long since;
    private String waiting = "";

    public boolean paused() { return missing != 0; }
    public String waiting() { return waiting; }
    public long time(long now) { return paused() ? since : now; }

    public static int missing(UUID[] owners, int count, IntPredicate human, IntPredicate seated) {
        int mask = 0;
        for (int i = 0; i < count; i++) {
            if (owners[i] != null && human.test(i) && !seated.test(i)) mask |= 1 << i;
        }
        return mask;
    }

    /** Returns -1 for unchanged attendance, otherwise the duration to add to absolute deadlines. */
    public long update(int mask, long now, String[] names) {
        if (missing == mask) return -1;
        if (missing == 0) since = now;
        missing = mask;
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            if ((mask & (1 << i)) == 0) continue;
            if (list.length() > 0) list.append(", ");
            list.append(names[i] == null || names[i].isEmpty() ? "#" + (i + 1) : names[i]);
        }
        waiting = list.toString();
        return mask == 0 ? Math.max(0, now - since) : 0;
    }

    public void reset() {
        missing = 0;
        since = 0;
        waiting = "";
    }

    public void receive(String names, long tick) {
        waiting = names;
        missing = names.isEmpty() ? 0 : -1;
        since = tick;
    }
}
