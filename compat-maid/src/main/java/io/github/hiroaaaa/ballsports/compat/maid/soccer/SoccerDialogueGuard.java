package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Anti-spam guard for soccer maid callouts (pure Java 8, zero MC/TLM imports).
 * Enforces:
 * - Stale event discard (drops dialogue events older than maxAgeTicks)
 * - Per-maid cooldown so the same maid never spams lines
 * - Per-event-key cooldown so teammates never shout the same line simultaneously
 */
public final class SoccerDialogueGuard {
    public static final int DEFAULT_MAX_AGE_TICKS = 20;
    public static final int DEFAULT_PER_MAID_COOLDOWN_TICKS = 90;
    public static final int DEFAULT_TEAM_EVENT_COOLDOWN_TICKS = 60;
    public static final int GOAL_PER_MAID_COOLDOWN_TICKS = 40;
    private static final int MAX_ENTRIES = 64;

    private final Map<UUID, Long> lastSpeakByMaid = new HashMap<UUID, Long>();
    private final Map<String, Long> lastSpeakByEvent = new HashMap<String, Long>();

    public void clear() {
        lastSpeakByMaid.clear();
        lastSpeakByEvent.clear();
    }

    public boolean tryAcquire(UUID maidId, String eventKey, long eventTick, long nowTick) {
        return tryAcquire(maidId, eventKey, eventTick, nowTick,
                DEFAULT_MAX_AGE_TICKS, DEFAULT_PER_MAID_COOLDOWN_TICKS, DEFAULT_TEAM_EVENT_COOLDOWN_TICKS);
    }

    public boolean tryAcquire(UUID maidId, String eventKey, long eventTick, long nowTick,
                              int maxAgeTicks, int perMaidCooldownTicks, int eventCooldownTicks) {
        if (maidId == null || eventKey == null || eventKey.isEmpty()) {
            return false;
        }
        // Discard expired events silently so delayed reactions never fire out of context.
        if (nowTick - eventTick > maxAgeTicks || eventTick > nowTick + 2L) {
            return false;
        }
        Long maidPrev = lastSpeakByMaid.get(maidId);
        if (maidPrev != null && nowTick - maidPrev.longValue() < perMaidCooldownTicks) {
            return false;
        }
        Long eventPrev = lastSpeakByEvent.get(eventKey);
        if (eventPrev != null && nowTick - eventPrev.longValue() < eventCooldownTicks) {
            return false;
        }
        pruneIfLarge(nowTick);
        lastSpeakByMaid.put(maidId, Long.valueOf(nowTick));
        lastSpeakByEvent.put(eventKey, Long.valueOf(nowTick));
        return true;
    }

    private void pruneIfLarge(long nowTick) {
        if (lastSpeakByMaid.size() > MAX_ENTRIES) {
            Iterator<Map.Entry<UUID, Long>> it = lastSpeakByMaid.entrySet().iterator();
            while (it.hasNext()) {
                if (nowTick - it.next().getValue().longValue() > 600L) {
                    it.remove();
                }
            }
        }
        if (lastSpeakByEvent.size() > MAX_ENTRIES) {
            Iterator<Map.Entry<String, Long>> it = lastSpeakByEvent.entrySet().iterator();
            while (it.hasNext()) {
                if (nowTick - it.next().getValue().longValue() > 600L) {
                    it.remove();
                }
            }
        }
    }
}
