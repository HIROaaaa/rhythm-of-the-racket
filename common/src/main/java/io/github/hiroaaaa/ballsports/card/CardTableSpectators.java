package io.github.hiroaaaa.ballsports.card;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Pure Java 8 server-side spectator set, lifecycle timer, permission gate, and privacy sanitizer
 * for {@link CardTableBlockEntity}.
 *
 * <p>Completely independent of seated human/maid slots ({@code owners}/{@code maids}). Spectators
 * are strictly read-only and may only ever observe public table snapshots — never concealed hands,
 * dealer hole cards, poker hole cards, or Amethyst scry previews.</p>
 */
public final class CardTableSpectators {
    /** Maximum distance (blocks) a spectator may stand from the table center before auto-exiting. */
    public static final double MAX_SPECTATE_DIST = 14.0D;
    public static final double MAX_SPECTATE_DIST_SQ = MAX_SPECTATE_DIST * MAX_SPECTATE_DIST;
    /** Brief linger window (ticks) after natural match completion so spectators can read final results. */
    public static final int RESULT_LINGER_TICKS = 160;

    public static final int REASON_ENTER = 0;
    public static final int REASON_LEFT = 1;
    public static final int REASON_OUT_OF_RANGE = 2;
    public static final int REASON_MATCH_ENDED = 3;
    public static final int REASON_TABLE_RESET = 4;
    public static final int REASON_SWITCHED = 5;

    private final Set<UUID> spectators = new LinkedHashSet<UUID>();
    private long resultDeadlineTick = -1L;

    public boolean contains(UUID id) {
        return id != null && spectators.contains(id);
    }

    public int count() {
        return spectators.size();
    }

    public boolean isEmpty() {
        return spectators.isEmpty();
    }

    public List<UUID> snapshot() {
        return new ArrayList<UUID>(spectators);
    }

    /**
     * Adds a player as a read-only spectator when they are not seated at this table and a match is active.
     */
    public boolean add(UUID id, boolean seatedHere, boolean matchActive) {
        if (id == null || seatedHere || !matchActive) {
            return false;
        }
        resultDeadlineTick = -1L;
        return spectators.add(id);
    }

    public boolean remove(UUID id) {
        if (id == null) return false;
        boolean removed = spectators.remove(id);
        if (spectators.isEmpty()) {
            resultDeadlineTick = -1L;
        }
        return removed;
    }

    public List<UUID> clearAll() {
        List<UUID> previous = new ArrayList<UUID>(spectators);
        spectators.clear();
        resultDeadlineTick = -1L;
        return previous;
    }

    public void onMatchActive() {
        resultDeadlineTick = -1L;
    }

    public void onMatchFinished(long nowTick) {
        if (spectators.isEmpty()) {
            resultDeadlineTick = -1L;
            return;
        }
        if (resultDeadlineTick < 0L) {
            resultDeadlineTick = nowTick + RESULT_LINGER_TICKS;
        }
    }

    public long resultDeadlineTick() {
        return resultDeadlineTick;
    }

    public boolean shouldAutoClearAfterResult(long nowTick) {
        return !spectators.isEmpty() && resultDeadlineTick >= 0L && nowTick >= resultDeadlineTick;
    }

    public static boolean isWithinRange(double squaredDistance) {
        return Double.isFinite(squaredDistance) && squaredDistance <= MAX_SPECTATE_DIST_SQ;
    }

    /** Spectators may ONLY submit the leave-spectate action; every gameplay/config/stop code is rejected. */
    public static boolean isAllowedSpectatorAction(int actionCode) {
        return actionCode == CardTableBlockEntity.ACTION_SPECTATE_LEAVE;
    }

    /**
     * Produces the strictly redacted card-game view for spectators: every concealed player hand,
     * dealer hole card, Texas Hold'em hole card, and Zha Jin Hua concealed hand is masked as
     * {@link CardRound#BACK} ({@code -1}). Never invokes open-hand {@code recipient(-1)}.
     */
    public static CardRound.View sanitizeCardViewForSpectator(CardRound round) {
        if (round == null) return null;
        return round.view(-1);
    }

    /**
     * Produces the strictly public Spirit Folios view for spectators: zero private hand IDs,
     * zero draw-pile IDs, zero draft candidate pools, and zero Amethyst scry previews.
     */
    public static FolioSyncSnapshot.PublicView sanitizeFolioViewForSpectator(FolioTableSession session) {
        if (session == null) return null;
        return session.publicSnapshot();
    }
}
