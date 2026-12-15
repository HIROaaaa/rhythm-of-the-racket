package io.github.hiroaaaa.ballsports.card;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Server-authoritative table host tracking and seat move/swap validation. */
public final class CardSeats {
    public enum OpResult {
        MOVED,
        SWAPPED,
        REJECT_PLAYING,
        REJECT_NOT_SEATED,
        REJECT_INVALID,
        REJECT_OCCUPIED,
        REJECT_NOT_HOST,
        REJECT_EMPTY_SOURCE
    }

    public enum RemoveResult {
        REMOVED,
        REJECT_PLAYING,
        REJECT_NOT_SEATED,
        REJECT_NOT_HOST,
        REJECT_INVALID,
        REJECT_EMPTY,
        REJECT_SELF
    }

    public static final class Transfer {
        public final UUID previous;
        public final UUID current;
        public final boolean changed;

        Transfer(UUID previous, UUID current, boolean changed) {
            this.previous = previous;
            this.current = current;
            this.changed = changed;
        }
    }

    private UUID host;
    private final List<UUID> joinOrder = new ArrayList<>();

    public UUID host() {
        return host;
    }

    public void setHost(UUID host) {
        this.host = host;
    }

    public void clear() {
        host = null;
        joinOrder.clear();
    }

    public boolean isHost(UUID player) {
        return player != null && player.equals(host);
    }

    public void recordJoin(UUID player) {
        if (player != null && !joinOrder.contains(player)) {
            joinOrder.add(player);
        }
    }

    public Transfer reconcile(UUID[] owners, int seatCount, int absentMask) {
        UUID previous = host;
        int limit = Math.min(seatCount, owners.length);
        Set<UUID> active = new HashSet<>();
        for (int i = 0; i < limit; i++) {
            UUID id = owners[i];
            if (id != null && (absentMask & (1 << i)) == 0) {
                active.add(id);
            }
        }
        joinOrder.retainAll(active);
        for (int i = 0; i < limit; i++) {
            UUID id = owners[i];
            if (id != null && active.contains(id) && !joinOrder.contains(id)) {
                joinOrder.add(id);
            }
        }
        if (host == null || !active.contains(host)) {
            host = joinOrder.isEmpty() ? null : joinOrder.get(0);
        }
        return new Transfer(previous, host, !Objects.equals(previous, host));
    }

    public OpResult validate(UUID actor, int actorSeat, boolean playing, int seatCount,
                             int from, int to, UUID[] owners, UUID[] maids) {
        if (playing) {
            return OpResult.REJECT_PLAYING;
        }
        if (actor == null || actorSeat < 0 || actorSeat >= seatCount || actorSeat >= owners.length
                || !actor.equals(owners[actorSeat])) {
            return OpResult.REJECT_NOT_SEATED;
        }
        if (from < 0 || from >= seatCount || to < 0 || to >= seatCount || from == to) {
            return OpResult.REJECT_INVALID;
        }
        boolean fromOccupied = owners[from] != null || maids[from] != null;
        boolean toOccupied = owners[to] != null || maids[to] != null;
        if (!isHost(actor)) {
            if (from != actorSeat) {
                return OpResult.REJECT_NOT_HOST;
            }
            if (toOccupied) {
                return OpResult.REJECT_OCCUPIED;
            }
            return OpResult.MOVED;
        }
        if (!fromOccupied) {
            return OpResult.REJECT_EMPTY_SOURCE;
        }
        return toOccupied ? OpResult.SWAPPED : OpResult.MOVED;
    }

    public RemoveResult validateRemove(UUID actor, int actorSeat, boolean playing, int seatCount,
                                       int target, UUID[] owners, UUID[] maids) {
        if (playing) {
            return RemoveResult.REJECT_PLAYING;
        }
        if (actor == null || actorSeat < 0 || actorSeat >= seatCount || actorSeat >= owners.length
                || !actor.equals(owners[actorSeat])) {
            return RemoveResult.REJECT_NOT_SEATED;
        }
        if (!isHost(actor)) {
            return RemoveResult.REJECT_NOT_HOST;
        }
        if (target < 0 || target >= seatCount || target >= owners.length || target >= maids.length) {
            return RemoveResult.REJECT_INVALID;
        }
        if (target == actorSeat) {
            return RemoveResult.REJECT_SELF;
        }
        if (owners[target] == null && maids[target] == null) {
            return RemoveResult.REJECT_EMPTY;
        }
        return RemoveResult.REMOVED;
    }

    public static <T> void swap(T[] array, int a, int b) {
        T tmp = array[a];
        array[a] = array[b];
        array[b] = tmp;
    }

    public static void swapInt(int[] array, int a, int b) {
        int tmp = array[a];
        array[a] = array[b];
        array[b] = tmp;
    }

    public static int swapBits(int mask, int a, int b) {
        boolean bitA = (mask & (1 << a)) != 0;
        boolean bitB = (mask & (1 << b)) != 0;
        if (bitA == bitB) {
            return mask;
        }
        mask ^= (1 << a) | (1 << b);
        return mask;
    }
}
