package io.github.hiroaaaa.ballsports.mahjong.core.wagering;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java stack count splitter respecting item maxStackSize limits so wagering
 * payouts and refunds never truncate oversized stacks or overflow unstackable items.
 */
public final class WageringStackSplitter {

    private WageringStackSplitter() {
    }

    /**
     * Splits {@code totalCount} into chunks each bounded by {@code [1, max(1, maxStackSize)]}.
     */
    public static List<Integer> splitCountByMaxStack(int totalCount, int maxStackSize) {
        if (totalCount <= 0) {
            return Collections.emptyList();
        }
        int step = Math.max(1, maxStackSize);
        List<Integer> chunks = new ArrayList<Integer>();
        int remaining = totalCount;
        while (remaining > 0) {
            int take = Math.min(remaining, step);
            chunks.add(Integer.valueOf(take));
            remaining -= take;
        }
        return chunks;
    }
}
