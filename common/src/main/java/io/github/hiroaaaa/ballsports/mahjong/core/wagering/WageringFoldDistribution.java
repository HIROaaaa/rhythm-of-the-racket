package io.github.hiroaaaa.ballsports.mahjong.core.wagering;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 弃注（Fold）时的分配与没收结果快照。
 */
public final class WageringFoldDistribution {

    private final int foldedSeat;
    private final int divisorN;
    private final int activeHumanCount;
    private final int aiCount;
    private final Map<Integer, List<WageringItemEntry>> humanPayouts;
    private final List<WageringItemEntry> burnedForAi;
    private final List<WageringItemEntry> rolledToPot;
    private final boolean matchEnded;
    private final int forfeitWinnerSeat;
    private final List<WageringItemEntry> forfeitWinnerPayout;
    private final List<WageringItemEntry> confiscatedPot;

    public WageringFoldDistribution(int foldedSeat,
                                    int divisorN,
                                    int activeHumanCount,
                                    int aiCount,
                                    Map<Integer, List<WageringItemEntry>> humanPayouts,
                                    List<WageringItemEntry> burnedForAi,
                                    List<WageringItemEntry> rolledToPot,
                                    boolean matchEnded,
                                    int forfeitWinnerSeat,
                                    List<WageringItemEntry> forfeitWinnerPayout,
                                    List<WageringItemEntry> confiscatedPot) {
        this.foldedSeat = foldedSeat;
        this.divisorN = divisorN;
        this.activeHumanCount = activeHumanCount;
        this.aiCount = aiCount;
        Map<Integer, List<WageringItemEntry>> copyMap = new LinkedHashMap<Integer, List<WageringItemEntry>>();
        if (humanPayouts != null) {
            for (Map.Entry<Integer, List<WageringItemEntry>> e : humanPayouts.entrySet()) {
                copyMap.put(e.getKey(), Collections.unmodifiableList(new ArrayList<WageringItemEntry>(e.getValue())));
            }
        }
        this.humanPayouts = Collections.unmodifiableMap(copyMap);
        this.burnedForAi = burnedForAi == null
            ? Collections.<WageringItemEntry>emptyList()
            : Collections.unmodifiableList(new ArrayList<WageringItemEntry>(burnedForAi));
        this.rolledToPot = rolledToPot == null
            ? Collections.<WageringItemEntry>emptyList()
            : Collections.unmodifiableList(new ArrayList<WageringItemEntry>(rolledToPot));
        this.matchEnded = matchEnded;
        this.forfeitWinnerSeat = forfeitWinnerSeat;
        this.forfeitWinnerPayout = forfeitWinnerPayout == null
            ? Collections.<WageringItemEntry>emptyList()
            : Collections.unmodifiableList(new ArrayList<WageringItemEntry>(forfeitWinnerPayout));
        this.confiscatedPot = confiscatedPot == null
            ? Collections.<WageringItemEntry>emptyList()
            : Collections.unmodifiableList(new ArrayList<WageringItemEntry>(confiscatedPot));
    }

    public int getFoldedSeat() {
        return foldedSeat;
    }

    public int getDivisorN() {
        return divisorN;
    }

    public int getActiveHumanCount() {
        return activeHumanCount;
    }

    public int getAiCount() {
        return aiCount;
    }

    public Map<Integer, List<WageringItemEntry>> getHumanPayouts() {
        return humanPayouts;
    }

    public List<WageringItemEntry> getBurnedForAi() {
        return burnedForAi;
    }

    public List<WageringItemEntry> getRolledToPot() {
        return rolledToPot;
    }

    public boolean isMatchEnded() {
        return matchEnded;
    }

    public int getForfeitWinnerSeat() {
        return forfeitWinnerSeat;
    }

    public List<WageringItemEntry> getForfeitWinnerPayout() {
        return forfeitWinnerPayout;
    }

    public List<WageringItemEntry> getConfiscatedPot() {
        return confiscatedPot;
    }
}
