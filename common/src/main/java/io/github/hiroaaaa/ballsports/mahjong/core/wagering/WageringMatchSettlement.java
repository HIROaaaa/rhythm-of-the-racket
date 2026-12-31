package io.github.hiroaaaa.ballsports.mahjong.core.wagering;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 大局终局下注结算结果。
 */
public final class WageringMatchSettlement {

    public enum Outcome {
        SOLO_WIN_DOUBLE,
        SOLO_LOSS_CONFISCATED,
        MULTIPLAYER_WIN_ALL,
        AI_WIN_CONFISCATED,
        TIE_REFUND,
        ABORTED_FORFEIT
    }

    private final Outcome outcome;
    private final int winnerSeat;
    private final Map<Integer, List<WageringItemEntry>> payoutsBySeat;
    private final List<WageringItemEntry> destroyedItems;

    public WageringMatchSettlement(Outcome outcome,
                                   int winnerSeat,
                                   Map<Integer, List<WageringItemEntry>> payoutsBySeat,
                                   List<WageringItemEntry> destroyedItems) {
        this.outcome = outcome;
        this.winnerSeat = winnerSeat;
        Map<Integer, List<WageringItemEntry>> copyMap = new LinkedHashMap<Integer, List<WageringItemEntry>>();
        if (payoutsBySeat != null) {
            for (Map.Entry<Integer, List<WageringItemEntry>> e : payoutsBySeat.entrySet()) {
                copyMap.put(e.getKey(), Collections.unmodifiableList(new ArrayList<WageringItemEntry>(e.getValue())));
            }
        }
        this.payoutsBySeat = Collections.unmodifiableMap(copyMap);
        this.destroyedItems = destroyedItems == null
            ? Collections.<WageringItemEntry>emptyList()
            : Collections.unmodifiableList(new ArrayList<WageringItemEntry>(destroyedItems));
    }

    public Outcome getOutcome() {
        return outcome;
    }

    public int getWinnerSeat() {
        return winnerSeat;
    }

    public Map<Integer, List<WageringItemEntry>> getPayoutsBySeat() {
        return payoutsBySeat;
    }

    public List<WageringItemEntry> getDestroyedItems() {
        return destroyedItems;
    }
}
