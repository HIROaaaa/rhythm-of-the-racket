package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.util.math.BlockPos;

/**
 * Lightweight server-thread compute budget and phase-offset staggering helper.
 * Caps heavy synchronous AI evaluations to one table per server tick so
 * multi-table halls never spike TPS simultaneously, and spreads periodic
 * housekeeping evenly across ticks via deterministic position hashes.
 */
public final class ServerAiStagger {

    public static final int MAX_HEAVY_AI_PER_TICK = 1;

    private static long heavySlotTick = Long.MIN_VALUE;
    private static int heavySlotsUsed = 0;

    private ServerAiStagger() {
    }

    /**
     * Attempts to claim a heavy synchronous AI compute slot for the given server tick.
     * Returns {@code true} if the caller may run its search/evaluation now, or {@code false}
     * if this tick's budget is already spent (caller should defer by one tick).
     */
    public static boolean tryAcquireHeavyAiSlot(long worldTick) {
        if (worldTick != heavySlotTick) {
            heavySlotTick = worldTick;
            heavySlotsUsed = 1;
            return true;
        }
        if (heavySlotsUsed < MAX_HEAVY_AI_PER_TICK) {
            heavySlotsUsed++;
            return true;
        }
        return false;
    }

    /**
     * Deterministic non-negative tick phase offset in {@code [0, period - 1]} for a block position.
     */
    public static int phaseOffset(BlockPos pos, int period) {
        if (pos == null || period <= 1) {
            return 0;
        }
        return (pos.hashCode() & 0x7fffffff) % period;
    }

    /**
     * Returns {@code true} once every {@code period} ticks, staggered deterministically by {@code pos}.
     */
    public static boolean isPhaseTick(long worldTick, BlockPos pos, int period) {
        if (period <= 1) {
            return true;
        }
        long shifted = worldTick + phaseOffset(pos, period);
        return (shifted % period) == 0L;
    }

    public static void reset() {
        heavySlotTick = Long.MIN_VALUE;
        heavySlotsUsed = 0;
    }
}
