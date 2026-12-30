package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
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

    /** Seat index holding the given human or maid id in either column, or -1 when it holds none. */
    public static int seatOf(UUID id, UUID[] owners, UUID[] maids, int seatCount) {
        if (id == null) return -1;
        int limit = Math.min(seatCount, Math.min(owners.length, maids.length));
        for (int i = 0; i < limit; i++) {
            if (id.equals(owners[i]) || id.equals(maids[i])) return i;
        }
        return -1;
    }

    public static int countSeatedHumans(UUID[] owners, int seatCount) {
        int n = 0;
        for (int i = 0; i < Math.min(seatCount, owners.length); i++) {
            if (owners[i] != null) n++;
        }
        return n;
    }

    public static int countSeatedMaids(UUID[] owners, UUID[] maids, int seatCount) {
        int n = 0;
        for (int i = 0; i < Math.min(seatCount, Math.min(owners.length, maids.length)); i++) {
            if (owners[i] == null && maids[i] != null) n++;
        }
        return n;
    }

    /** Zero humans seated and a legal number of maids for the selected game. */
    public static boolean canStartAllMaids(CardRules rules, UUID[] owners, UUID[] maids) {
        if (rules == null) return false;
        int seats = rules.seats();
        if (countSeatedHumans(owners, seats) != 0) return false;
        int m = countSeatedMaids(owners, maids, seats);
        return m >= rules.game().min && rules.game().accepts(m);
    }

    /**
     * Plans the virtual AI seat bitmask when starting a card or board game with empty seats.
     * - Blackjack: if at least 2 real occupants sit, skip empty seats (returns 0);
     *   if exactly 1 real occupant sits, assign 1 virtual AI seat (preferring seat 0 as dealer);
     *   if 0 real occupants sit, fill all configured seats.
     * - All other games (Dou Dizhu, Eleven Points, UNO, Texas Hold'em, Zha Jin Hua,
     *   Aeroplane, Monopoly, Starlight Party): fill every empty seat up to {@code seatCount}.
     */
    public static int planVirtualAiFill(CardRules.Game game, int seatCount, UUID[] owners, UUID[] maids) {
        if (game == null || seatCount <= 0) return 0;
        int realMask = 0;
        int realCount = 0;
        for (int i = 0; i < seatCount && i < owners.length && i < maids.length; i++) {
            if (owners[i] != null || maids[i] != null) {
                realMask |= (1 << i);
                realCount++;
            }
        }
        if (game == CardRules.Game.BLACKJACK) {
            // Seat 0 is always the dealer in DealerRound.
            if (realCount == 0) {
                int all = 0;
                for (int i = 0; i < seatCount; i++) all |= (1 << i);
                return all;
            }
            if (realCount == 1) {
                if ((realMask & 1) == 0) return 1; // Virtual AI takes dealer seat 0.
                return seatCount > 1 ? 2 : 0;      // Real occupant holds seat 0; virtual AI plays seat 1.
            }
            // >= 2 real occupants: skip all empty player seats; only fill dealer seat 0 if vacant.
            return (realMask & 1) == 0 ? 1 : 0;
        }
        int virtualMask = 0;
        for (int i = 0; i < seatCount; i++) {
            if ((realMask & (1 << i)) == 0) virtualMask |= (1 << i);
        }
        return virtualMask;
    }

    /** True when the table can start right now (with virtual AI filling any empty seats as needed). */
    public static boolean canStartWithVirtualAi(CardRules rules, UUID[] owners, UUID[] maids, int readyMask) {
        if (rules == null) return false;
        int seats = rules.seats();
        for (int i = 0; i < seats && i < owners.length; i++) {
            if (owners[i] != null && (readyMask & (1 << i)) == 0) return false;
        }
        return true;
    }

    public static int countEmptySeats(UUID[] owners, UUID[] maids, int count) {
        int empty = 0;
        for (int i = 0; i < count; i++) if (owners[i] == null && maids[i] == null) empty++;
        return empty;
    }

    public static boolean isFullAllMaids(CardRules rules, UUID[] owners, UUID[] maids) {
        return canStartAllMaids(rules, owners, maids) && countEmptySeats(owners, maids, rules.seats()) == 0;
    }

    public static TableSeatPicker.Result resolveJoinSeat(double hitX, double hitZ, double cx, double cz,
            double px, double pz, double[] xs, double[] zs, boolean[] occupied, double radius) {
        TableSeatPicker.Result pick = TableSeatPicker.pickByHitPosition(
                hitX, hitZ, cx, cz, px, pz, xs, zs, occupied, radius);
        // A click on an occupied chair still means join, never evict its occupant.
        return pick.status == TableSeatPicker.Status.OCCUPIED
                ? TableSeatPicker.pickByHitPosition(cx, cz, cx, cz, px, pz, xs, zs, occupied, radius)
                : pick;
    }

    void releaseAll(UUID[] owners, UUID[] maids, CardBindings bindings, net.minecraft.util.math.BlockPos pos,
                    java.util.function.IntConsumer dismount, java.util.function.Consumer<UUID> releaseMaid) {
        // Dismount while both UUID arrays still identify the passengers.
        for (int i = 0; i < owners.length; i++) {
            if (owners[i] != null || maids[i] != null) dismount.accept(i);
            if (maids[i] != null) releaseMaid.accept(maids[i]);
        }
        bindings.refresh(pos, maids, 0);
        clear();
    }

    /** Unseated bystanders may manage the table only while no human sits and there is no host. */
    public boolean canSpectatorControl(UUID actor, int actorSeat, UUID[] owners, int seatCount) {
        return actor != null && actorSeat < 0 && host == null && countSeatedHumans(owners, seatCount) == 0;
    }

    public boolean canStart(UUID actor, int actorSeat, boolean playing, CardRules rules,
                            UUID[] owners, UUID[] maids, int readyMask) {
        if (playing || actor == null || rules == null) return false;
        int seats = rules.seats();
        int humans = countSeatedHumans(owners, seats);
        if (humans == 0) return canStartAllMaids(rules, owners, maids);
        if (actorSeat < 0 || actorSeat >= seats || !actor.equals(owners[actorSeat])) return false;
        if (!isHost(actor) && host != null) return false;
        int count = 0;
        for (int i = 0; i < seats && i < owners.length && i < maids.length; i++) {
            if (owners[i] != null) {
                if ((readyMask & (1 << i)) == 0) return false;
                count++;
            } else if (maids[i] != null) {
                count++;
            }
        }
        boolean resize = count < seats && rules.game().min == 2 && rules.game().accepts(count);
        return count == seats || resize || (count == 1 && !rules.wagering());
    }

    public boolean canStop(UUID actor, int actorSeat, boolean playingOrLocked, UUID[] owners,
                           int seatCount, boolean isAdmin) {
        if (!playingOrLocked || actor == null) return false;
        if (countSeatedHumans(owners, seatCount) == 0) return true;
        return (actorSeat >= 0 && (isHost(actor) || host == null)) || isAdmin;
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
        boolean spectator = canSpectatorControl(actor, actorSeat, owners, seatCount);
        if (!spectator && (actor == null || actorSeat < 0 || actorSeat >= seatCount || actorSeat >= owners.length
                || !actor.equals(owners[actorSeat]))) {
            return OpResult.REJECT_NOT_SEATED;
        }
        if (from < 0 || from >= seatCount || to < 0 || to >= seatCount || from == to) {
            return OpResult.REJECT_INVALID;
        }
        boolean fromOccupied = owners[from] != null || maids[from] != null;
        boolean toOccupied = owners[to] != null || maids[to] != null;
        if (!spectator && !isHost(actor)) {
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
        boolean spectator = canSpectatorControl(actor, actorSeat, owners, seatCount);
        if (!spectator && (actor == null || actorSeat < 0 || actorSeat >= seatCount || actorSeat >= owners.length
                || !actor.equals(owners[actorSeat]))) {
            return RemoveResult.REJECT_NOT_SEATED;
        }
        if (!spectator && !isHost(actor)) {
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

    /** Returns true when a logically bound maid is alive, within reach, and needs seat mounting. */
    public static boolean shouldMountBoundMaid(UUID boundMaidId, boolean maidAlive,
                                               boolean alreadyMountedOnTable,
                                               double squaredDistance, double maxReach) {
        return boundMaidId != null && maidAlive && !alreadyMountedOnTable
                && maxReach > 0.0D && squaredDistance <= maxReach * maxReach;
    }

    /** Clears per-seat maid metadata when unbinding, kicking, or breaking a card table. */
    public static int clearMaidSeatSlot(UUID[] maids, int[] tiers, String[] names,
                                        int[] itemNet, int readyMask, int seat) {
        if (seat < 0) {
            return readyMask;
        }
        if (maids != null && seat < maids.length) maids[seat] = null;
        if (tiers != null && seat < tiers.length) tiers[seat] = 0;
        if (names != null && seat < names.length) names[seat] = "";
        if (itemNet != null && seat < itemNet.length) itemNet[seat] = 0;
        return readyMask & ~(1 << seat);
    }
}
