package io.github.hiroaaaa.ballsports.core.util;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One physical ledger for the lobby and all later increases. A live round can
 * also be entirely virtual, in which case there is no property to protect. */
public abstract class TableEscrow {
    protected final Map<UUID, Integer> deposits = new LinkedHashMap<>();
    protected boolean playing;

    public final boolean committed() { return playing && !deposits.isEmpty(); }
    public final boolean locked() { return playing || !deposits.isEmpty(); }
    public final boolean blocksMining(boolean creative) { return !creative && committed(); }
    public final boolean contains(UUID id) { return deposits.containsKey(id); }
    public final int size() { return deposits.size(); }
    public final int amount(UUID id) { return deposits.getOrDefault(id, 0); }

    public final Map<UUID, Integer> snapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(deposits));
    }

    public final boolean start(int required) {
        if (playing || size() != required) return false;
        playing = true;
        return true;
    }

    public final int refundOne(UUID id) {
        if (playing || id == null) return 0;
        Integer count = deposits.remove(id);
        return count == null ? 0 : count;
    }

    /** Consume the ledger before any inventory or world callback can re-enter.
     * Only a lobby cancellation is refundable. Normal settlement is separate. */
    public final Map<UUID, Integer> refund() {
        Map<UUID, Integer> claims = playing ? Collections.emptyMap() : snapshot();
        clearLedger();
        return claims;
    }

    protected final void clearLedger() {
        deposits.clear();
        playing = false;
    }
}
