package io.github.hiroaaaa.ballsports.mahjong.core.algo;

import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 有效进张（Ukeire）与听牌等待面分析器。
 */
public final class UkeireHelper {

    public static final class UkeireResult {
        private final int shanten;
        private final List<Integer> effectiveTiles;
        private final int totalRemainingCopies;
        private final Map<Integer, Integer> remainingByTile;

        public UkeireResult(int shanten,
                            List<Integer> effectiveTiles,
                            int totalRemainingCopies,
                            Map<Integer, Integer> remainingByTile) {
            this.shanten = shanten;
            this.effectiveTiles = Collections.unmodifiableList(new ArrayList<Integer>(effectiveTiles));
            this.totalRemainingCopies = totalRemainingCopies;
            this.remainingByTile = Collections.unmodifiableMap(new LinkedHashMap<Integer, Integer>(remainingByTile));
        }

        public int getShanten() {
            return shanten;
        }

        public List<Integer> getEffectiveTiles() {
            return effectiveTiles;
        }

        public int getTotalRemainingCopies() {
            return totalRemainingCopies;
        }

        public Map<Integer, Integer> getRemainingByTile() {
            return remainingByTile;
        }
    }

    private UkeireHelper() {
    }

    /**
     * 计算 13 张（3k+1 张）手牌在当前规则下的听牌等待面（0..33）。
     */
    public static List<Integer> findTenpaiWaits(PlayerHand hand,
                                                boolean allowSevenPairs,
                                                boolean allowQuadSevenPairs,
                                                boolean allowThirteenOrphans,
                                                boolean allowAllUnrelated,
                                                boolean includeHonors) {
        int[] closed = hand.getClosedCountsCopy();
        return findTenpaiWaits(closed, hand.getMeldCount(), allowSevenPairs,
            allowQuadSevenPairs, allowThirteenOrphans, allowAllUnrelated, includeHonors);
    }

    public static List<Integer> findTenpaiWaits(int[] closedCounts13,
                                                int meldCount,
                                                boolean allowSevenPairs,
                                                boolean allowQuadSevenPairs,
                                                boolean allowThirteenOrphans,
                                                boolean allowAllUnrelated,
                                                boolean includeHonors) {
        return findTenpaiWaits(closedCounts13, meldCount, allowSevenPairs, allowQuadSevenPairs,
            allowThirteenOrphans, allowAllUnrelated, false, includeHonors);
    }

    public static List<Integer> findTenpaiWaits(int[] closedCounts13,
                                                int meldCount,
                                                boolean allowSevenPairs,
                                                boolean allowQuadSevenPairs,
                                                boolean allowThirteenOrphans,
                                                boolean allowAllUnrelated,
                                                boolean allowCombinationDragon,
                                                boolean includeHonors) {
        int maxKind = includeHonors ? MahjongTile.BASIC_TILE_KIND_COUNT : 27;
        int[] probe = Arrays.copyOf(closedCounts13, MahjongTile.BASIC_TILE_KIND_COUNT);
        List<Integer> waits = new ArrayList<Integer>();
        for (int t = 0; t < maxKind; t++) {
            if (probe[t] >= 4) {
                continue;
            }
            probe[t]++;
            if (AgariHelper.canWin(probe, meldCount, allowSevenPairs, allowQuadSevenPairs,
                allowThirteenOrphans, allowAllUnrelated, allowCombinationDragon)) {
                waits.add(t);
            }
            probe[t]--;
        }
        return waits;
    }

    /**
     * 判断 14 张牌（含 drawnTile）打出任意一张后是否可进入听牌状态。
     */
    public static boolean canTenpaiAfterAnyDiscard(PlayerHand hand,
                                                   boolean allowSevenPairs,
                                                   boolean allowQuadSevenPairs,
                                                   boolean allowThirteenOrphans) {
        int[] closed = hand.getClosedWithDrawnCopy();
        int meldCount = hand.getMeldCount();
        for (int t = 0; t < MahjongTile.BASIC_TILE_KIND_COUNT; t++) {
            if (closed[t] <= 0) {
                continue;
            }
            closed[t]--;
            int shanten = ShantenHelper.calculateShanten(closed, meldCount,
                allowSevenPairs, allowQuadSevenPairs, allowThirteenOrphans);
            closed[t]++;
            if (shanten <= 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * 对 13 张（3k+1 张）暗牌计算向听数及有效进张（结合场上已明牌数量）。
     */
    public static UkeireResult calculateUkeire(int[] closedCounts13,
                                               int meldCount,
                                               int[] visibleCounts,
                                               boolean allowSevenPairs,
                                               boolean allowQuadSevenPairs,
                                               boolean allowThirteenOrphans,
                                               boolean includeHonors) {
        int baseShanten = ShantenHelper.calculateShanten(closedCounts13, meldCount,
            allowSevenPairs, allowQuadSevenPairs, allowThirteenOrphans);
        int maxKind = includeHonors ? MahjongTile.BASIC_TILE_KIND_COUNT : 27;
        int[] probe = Arrays.copyOf(closedCounts13, MahjongTile.BASIC_TILE_KIND_COUNT);
        List<Integer> effective = new ArrayList<Integer>();
        Map<Integer, Integer> remMap = new LinkedHashMap<Integer, Integer>();
        int totalRemaining = 0;

        for (int t = 0; t < maxKind; t++) {
            if (probe[t] >= 4) {
                continue;
            }
            probe[t]++;
            int nextShanten = ShantenHelper.calculateShanten(probe, meldCount,
                allowSevenPairs, allowQuadSevenPairs, allowThirteenOrphans);
            probe[t]--;

            if (nextShanten < baseShanten) {
                int used = visibleCounts != null ? visibleCounts[t] : probe[t];
                int rem = Math.max(0, 4 - used);
                effective.add(t);
                remMap.put(t, rem);
                totalRemaining += rem;
            }
        }
        return new UkeireResult(baseShanten, effective, totalRemaining, remMap);
    }
}
