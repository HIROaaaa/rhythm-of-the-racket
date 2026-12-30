package io.github.hiroaaaa.ballsports.xiangqi.world;

import java.util.UUID;

/**
 * Pure-logic 2-seat host manager and seat-swap / removal validator for Xiangqi tables.
 */
public final class XiangqiSeats {

    public enum OpResult {
        MOVED,
        SWAPPED,
        REJECT_PLAYING,
        REJECT_INVALID,
        REJECT_OCCUPIED,
        REJECT_NOT_HOST
    }

    public enum RemoveResult {
        REMOVED,
        REJECT_PLAYING,
        REJECT_NOT_HOST,
        REJECT_INVALID,
        REJECT_SELF
    }

    public static final class Transfer {
        public final boolean changed;
        public final UUID previous;
        public final UUID current;

        Transfer(boolean changed, UUID previous, UUID current) {
            this.changed = changed;
            this.previous = previous;
            this.current = current;
        }
    }

    private UUID host;
    private final long[] joinedAt = new long[2];
    private long seq;

    public UUID host() {
        return host;
    }

    public boolean isHost(UUID id) {
        return id != null && id.equals(host);
    }

    public static int countSeatedHumans(UUID[] owners) {
        int n = 0;
        for (int i = 0; i < 2 && i < owners.length; i++) {
            if (owners[i] != null) n++;
        }
        return n;
    }

    public static int countSeatedMaids(UUID[] owners, UUID[] maids) {
        int n = 0;
        for (int i = 0; i < 2 && i < owners.length && i < maids.length; i++) {
            if (owners[i] == null && maids[i] != null) n++;
        }
        return n;
    }

    public static boolean canStartAllMaids(UUID[] owners, UUID[] maids) {
        return countSeatedHumans(owners) == 0 && countSeatedMaids(owners, maids) == 2;
    }

    public boolean canSpectatorControl(UUID actor, int actorSeat, UUID[] owners) {
        return actor != null && actorSeat < 0 && host == null && countSeatedHumans(owners) == 0;
    }

    /** Plans the virtual AI seat bitmask for Xiangqi (fills any empty seat in 0..1). */
    public static int planVirtualAiFill(UUID[] owners, UUID[] maids) {
        int mask = 0;
        for (int i = 0; i < 2; i++) {
            boolean occ = (i < owners.length && owners[i] != null) || (i < maids.length && maids[i] != null);
            if (!occ) mask |= (1 << i);
        }
        return mask;
    }

    public static boolean canStartWithVirtualAi(UUID[] owners, int readyMask) {
        for (int i = 0; i < 2 && i < owners.length; i++) {
            if (owners[i] != null && (readyMask & (1 << i)) == 0) return false;
        }
        return true;
    }

    public boolean canStart(UUID actor, int actorSeat, boolean playing, UUID[] owners, UUID[] maids, int readyMask) {
        if (playing || actor == null) return false;
        for (int i = 0; i < 2; i++) {
            if (owners[i] == null && maids[i] == null) return false;
        }
        if (countSeatedHumans(owners) == 0) return canStartAllMaids(owners, maids);
        if (actorSeat < 0 || actorSeat >= 2 || !actor.equals(owners[actorSeat])) return false;
        if (!isHost(actor) && host != null) return false;
        for (int i = 0; i < 2; i++) {
            if (owners[i] != null && (readyMask & (1 << i)) == 0) return false;
        }
        return true;
    }

    public boolean canStop(UUID actor, int actorSeat, boolean playingOrLocked, UUID[] owners, boolean isAdmin) {
        if (!playingOrLocked || actor == null) return false;
        if (countSeatedHumans(owners) == 0) return true;
        return (actorSeat >= 0 && (isHost(actor) || host == null)) || isAdmin;
    }

    public void clear() {
        host = null;
        joinedAt[0] = 0L;
        joinedAt[1] = 0L;
    }

    public void setHost(UUID id) {
        host = id;
    }

    public void recordJoin(int seat, UUID id) {
        if (id != null && seat >= 0 && seat < 2) {
            joinedAt[seat] = ++seq;
        }
    }

    public Transfer reconcile(UUID[] owners, int absentMask) {
        UUID prev = host;
        int hostSeat = seatOf(owners, host);
        if (hostSeat >= 0 && (absentMask & (1 << hostSeat)) == 0) {
            return new Transfer(false, prev, host);
        }
        int bestSeat = -1;
        long bestSeq = Long.MAX_VALUE;
        for (int i = 0; i < 2; i++) {
            if (owners[i] != null && (absentMask & (1 << i)) == 0) {
                long order = joinedAt[i] > 0 ? joinedAt[i] : (Long.MAX_VALUE - 2 + i);
                if (bestSeat < 0 || order < bestSeq) {
                    bestSeat = i;
                    bestSeq = order;
                }
            }
        }
        host = bestSeat >= 0 ? owners[bestSeat] : null;
        boolean changed = (prev == null ? host != null : !prev.equals(host));
        return new Transfer(changed, prev, host);
    }

    public OpResult validateSwap(UUID actor,
                                 int actorSeat,
                                 boolean playing,
                                 int fromSeat,
                                 int toSeat,
                                 UUID[] owners,
                                 UUID[] maids) {
        if (playing) {
            return OpResult.REJECT_PLAYING;
        }
        boolean spectator = canSpectatorControl(actor, actorSeat, owners);
        if (actor == null || actorSeat >= 2 || (actorSeat < 0 && !spectator)
                || fromSeat < 0 || fromSeat >= 2 || toSeat < 0 || toSeat >= 2 || fromSeat == toSeat) {
            return OpResult.REJECT_INVALID;
        }
        boolean isHost = isHost(actor) || spectator;
        if (!isHost && fromSeat != actorSeat) {
            return OpResult.REJECT_NOT_HOST;
        }
        boolean fromOccupied = owners[fromSeat] != null || maids[fromSeat] != null;
        if (!fromOccupied) {
            return OpResult.REJECT_INVALID;
        }
        boolean toOccupied = owners[toSeat] != null || maids[toSeat] != null;
        if (toOccupied && !isHost) {
            return OpResult.REJECT_OCCUPIED;
        }
        return toOccupied ? OpResult.SWAPPED : OpResult.MOVED;
    }

    public RemoveResult validateRemove(UUID actor,
                                       int actorSeat,
                                       boolean playing,
                                       int targetSeat,
                                       UUID[] owners,
                                       UUID[] maids) {
        if (playing) {
            return RemoveResult.REJECT_PLAYING;
        }
        boolean spectator = canSpectatorControl(actor, actorSeat, owners);
        if (actor == null || actorSeat >= 2 || (actorSeat < 0 && !spectator) || (!spectator && !isHost(actor))) {
            return RemoveResult.REJECT_NOT_HOST;
        }
        if (targetSeat < 0 || targetSeat >= 2) {
            return RemoveResult.REJECT_INVALID;
        }
        if (targetSeat == actorSeat) {
            return RemoveResult.REJECT_SELF;
        }
        if (owners[targetSeat] == null && maids[targetSeat] == null) {
            return RemoveResult.REJECT_INVALID;
        }
        return RemoveResult.REMOVED;
    }

    public static void swap(UUID[] arr, int a, int b) {
        UUID t = arr[a];
        arr[a] = arr[b];
        arr[b] = t;
    }

    public static void swapStrings(String[] arr, int a, int b) {
        String t = arr[a];
        arr[a] = arr[b];
        arr[b] = t;
    }

    public static int swapBits(int mask, int a, int b) {
        boolean ba = (mask & (1 << a)) != 0;
        boolean bb = (mask & (1 << b)) != 0;
        int out = mask & ~((1 << a) | (1 << b));
        if (ba) out |= (1 << b);
        if (bb) out |= (1 << a);
        return out;
    }

    private static int seatOf(UUID[] owners, UUID id) {
        if (id == null || owners == null) {
            return -1;
        }
        for (int i = 0; i < 2 && i < owners.length; i++) {
            if (id.equals(owners[i])) {
                return i;
            }
        }
        return -1;
    }
}
