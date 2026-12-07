package io.github.hiroaaaa.ballsports.mahjong.core.algo;

import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 纯无状态胡牌拆解器：
 * 1) 暗牌与副露严格隔离，绝不混拆；
 * 2) 严格满足 总面子数(副露 + 手牌拆出) == 4 且 雀头数 == 1；
 * 3) 支持七对子、十三幺(国士无双)、全不靠。
 */
public final class AgariHelper {

    public static final int[] YAOJIU_IDS = {
        0, 8, 9, 17, 18, 26, 27, 28, 29, 30, 31, 32, 33
    };

    public enum WinShape {
        STANDARD,
        SEVEN_PAIRS,
        THIRTEEN_ORPHANS,
        ALL_UNRELATED,
        COMBINATION_DRAGON
    }

    /**
     * 暗牌中拆出的单个面子（顺子或暗刻）。
     */
    public static final class ClosedGroup {
        private final boolean sequence;
        private final int startTile;

        public ClosedGroup(boolean sequence, int startTile) {
            this.sequence = sequence;
            this.startTile = startTile;
        }

        public boolean isSequence() {
            return sequence;
        }

        public int getStartTile() {
            return startTile;
        }

        public int getTile(int index) {
            return sequence ? startTile + index : startTile;
        }

        @Override
        public String toString() {
            if (sequence) {
                return "Seq(" + startTile + "," + (startTile + 1) + "," + (startTile + 2) + ")";
            }
            return "Tri(" + startTile + ")";
        }
    }

    /**
     * 完整胡牌拆解方案。
     */
    public static final class WinDecomposition {
        private final WinShape shape;
        private final int pairTile;
        private final List<ClosedGroup> closedGroups;

        public WinDecomposition(WinShape shape, int pairTile, List<ClosedGroup> closedGroups) {
            this.shape = shape;
            this.pairTile = pairTile;
            this.closedGroups = closedGroups == null
                ? Collections.<ClosedGroup>emptyList()
                : Collections.unmodifiableList(new ArrayList<ClosedGroup>(closedGroups));
        }

        public WinShape getShape() {
            return shape;
        }

        public int getPairTile() {
            return pairTile;
        }

        public List<ClosedGroup> getClosedGroups() {
            return closedGroups;
        }
    }

    private AgariHelper() {
    }

    /**
     * 判断给定手牌（含 drawnTile）在指定规则开关下是否可胡。
     */
    public static boolean canWin(PlayerHand hand,
                                 boolean allowSevenPairs,
                                 boolean allowQuadSevenPairs,
                                 boolean allowThirteenOrphans,
                                 boolean allowAllUnrelated) {
        return canWin(hand.getClosedWithDrawnCopy(), hand.getMeldCount(),
            allowSevenPairs, allowQuadSevenPairs, allowThirteenOrphans, allowAllUnrelated);
    }

    public static boolean canWin(int[] closedCounts,
                                 int meldCount,
                                 boolean allowSevenPairs,
                                 boolean allowQuadSevenPairs,
                                 boolean allowThirteenOrphans,
                                 boolean allowAllUnrelated) {
        return canWin(closedCounts, meldCount, allowSevenPairs, allowQuadSevenPairs,
            allowThirteenOrphans, allowAllUnrelated, false);
    }

    public static boolean canWin(int[] closedCounts,
                                 int meldCount,
                                 boolean allowSevenPairs,
                                 boolean allowQuadSevenPairs,
                                 boolean allowThirteenOrphans,
                                 boolean allowAllUnrelated,
                                 boolean allowCombinationDragon) {
        if (!validateClosedCounts(closedCounts, meldCount)) {
            return false;
        }
        if (isStandardWin(closedCounts, meldCount)) {
            return true;
        }
        if (allowSevenPairs && isSevenPairs(closedCounts, meldCount, allowQuadSevenPairs)) {
            return true;
        }
        if (allowThirteenOrphans && isThirteenOrphans(closedCounts, meldCount)) {
            return true;
        }
        if (allowAllUnrelated && isAllUnrelated(closedCounts, meldCount)) {
            return true;
        }
        if (allowCombinationDragon && !findCombinationDragonDecompositions(closedCounts, meldCount).isEmpty()) {
            return true;
        }
        return false;
    }

    /**
     * 标准胡牌（4 面子 + 1 雀头）。
     */
    public static boolean isStandardWin(int[] closedCounts, int meldCount) {
        if (!validateClosedCounts(closedCounts, meldCount)) {
            return false;
        }
        // 先检查 4 个区域的模 3 余数，必须恰有 1 个区域余 2（含雀头），其余 3 个区域余 0
        int pairDomain = findUniquePairDomain(closedCounts);
        if (pairDomain < 0) {
            return false;
        }
        for (int domain = 0; domain < 4; domain++) {
            if (domain == pairDomain) {
                continue;
            }
            if (!canDomainFormMeldsOnly(closedCounts, domain)) {
                return false;
            }
        }
        return canDomainFormMeldsWithPair(closedCounts, pairDomain);
    }

    /**
     * 枚举所有合法胡牌拆解方案（用于计番与算符）。
     */
    public static List<WinDecomposition> findAllDecompositions(int[] closedCounts,
                                                               int meldCount,
                                                               boolean allowSevenPairs,
                                                               boolean allowQuadSevenPairs,
                                                               boolean allowThirteenOrphans,
                                                               boolean allowAllUnrelated) {
        return findAllDecompositions(closedCounts, meldCount, allowSevenPairs, allowQuadSevenPairs,
            allowThirteenOrphans, allowAllUnrelated, false);
    }

    public static List<WinDecomposition> findAllDecompositions(int[] closedCounts,
                                                               int meldCount,
                                                               boolean allowSevenPairs,
                                                               boolean allowQuadSevenPairs,
                                                               boolean allowThirteenOrphans,
                                                               boolean allowAllUnrelated,
                                                               boolean allowCombinationDragon) {
        if (!validateClosedCounts(closedCounts, meldCount)) {
            return Collections.emptyList();
        }
        List<WinDecomposition> results = new ArrayList<WinDecomposition>();
        findStandardDecompositionsInto(closedCounts, meldCount, results);

        if (allowSevenPairs && isSevenPairs(closedCounts, meldCount, allowQuadSevenPairs)) {
            results.add(new WinDecomposition(WinShape.SEVEN_PAIRS, -1, Collections.<ClosedGroup>emptyList()));
        }
        if (allowThirteenOrphans && isThirteenOrphans(closedCounts, meldCount)) {
            int pair = -1;
            for (int y : YAOJIU_IDS) {
                if (closedCounts[y] == 2) {
                    pair = y;
                    break;
                }
            }
            results.add(new WinDecomposition(WinShape.THIRTEEN_ORPHANS, pair, Collections.<ClosedGroup>emptyList()));
        }
        if (allowAllUnrelated && isAllUnrelated(closedCounts, meldCount)) {
            results.add(new WinDecomposition(WinShape.ALL_UNRELATED, -1, Collections.<ClosedGroup>emptyList()));
        }
        if (allowCombinationDragon) {
            results.addAll(findCombinationDragonDecompositions(closedCounts, meldCount));
        }
        return results;
    }

    /**
     * 国标组合龙：万/条/饼按 147 / 258 / 369 全排列组成 9 张虚拟三面子，其余牌需构成 (1-meldCount) 面子 + 1 雀头。
     */
    private static List<WinDecomposition> findCombinationDragonDecompositions(int[] closedCounts, int meldCount) {
        if (meldCount > 1) {
            return Collections.emptyList();
        }
        int[][] perms = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
        List<WinDecomposition> out = new ArrayList<WinDecomposition>();
        for (int[] p : perms) {
            int[] rem = Arrays.copyOf(closedCounts, closedCounts.length);
            boolean ok = true;
            for (int suit = 0; suit < 3; suit++) {
                int cls = p[suit];
                int base = suit * 9;
                for (int idx = cls; idx < 9; idx += 3) {
                    if (rem[base + idx] <= 0) {
                        ok = false;
                        break;
                    }
                    rem[base + idx]--;
                }
                if (!ok) {
                    break;
                }
            }
            if (!ok) {
                continue;
            }
            List<WinDecomposition> sub = new ArrayList<WinDecomposition>();
            findStandardDecompositionsInto(rem, meldCount + 3, sub);
            for (WinDecomposition d : sub) {
                out.add(new WinDecomposition(WinShape.COMBINATION_DRAGON, d.getPairTile(), d.getClosedGroups()));
            }
        }
        return out;
    }

    /**
     * 严格七对子（默认不允许四张当两对）。
     */
    public static boolean isSevenPairs(int[] closedCounts, int meldCount) {
        return isSevenPairs(closedCounts, meldCount, false);
    }

    public static boolean isSevenPairs(int[] closedCounts, int meldCount, boolean allowQuadAsTwoPairs) {
        if (meldCount != 0 || !validateClosedCounts(closedCounts, meldCount)) {
            return false;
        }
        int pairs = 0;
        for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
            int c = closedCounts[i];
            if (c == 0) {
                continue;
            }
            if (c == 2) {
                pairs += 1;
            } else if (c == 4 && allowQuadAsTwoPairs) {
                pairs += 2;
            } else {
                return false;
            }
        }
        return pairs == 7;
    }

    /**
     * 国士无双 / 十三幺：门清无副露，包含全部 13 种幺九牌，且恰有 1 种为对子。
     */
    public static boolean isThirteenOrphans(int[] closedCounts, int meldCount) {
        if (meldCount != 0 || !validateClosedCounts(closedCounts, meldCount)) {
            return false;
        }
        int pairCount = 0;
        int yaoSum = 0;
        for (int id : YAOJIU_IDS) {
            int c = closedCounts[id];
            if (c < 1 || c > 2) {
                return false;
            }
            if (c == 2) {
                pairCount++;
            }
            yaoSum += c;
        }
        return pairCount == 1 && yaoSum == 14;
    }

    /**
     * 全不靠（国标）：门清无副露，14 张互不相同的牌，三种花色分别属于不同的 147 / 258 / 369 序列，其余为单张字牌。
     */
    public static boolean isAllUnrelated(int[] closedCounts, int meldCount) {
        if (meldCount != 0 || !validateClosedCounts(closedCounts, meldCount)) {
            return false;
        }
        for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
            if (closedCounts[i] > 1) {
                return false;
            }
        }
        // 对每个花色求它匹配的唯一余数集合掩码 (bit 0 -> 147, bit 1 -> 258, bit 2 -> 369)
        int[] suitClasses = new int[3];
        for (int s = 0; s < 3; s++) {
            int mask = 0;
            int base = s * 9;
            for (int r = 0; r < 9; r++) {
                if (closedCounts[base + r] == 1) {
                    mask |= (1 << (r % 3));
                }
            }
            if (mask == 0) {
                // 3+3+7=13 < 14，故三门花色至少各有 1 张牌才能凑够 14 张互不重复的单张
                return false;
            }
            // 同一花色内不能混合超过一种余数序列
            if (Integer.bitCount(mask) != 1) {
                return false;
            }
            suitClasses[s] = mask;
        }
        // 三门花色必须使用三种不同的序列 (1+2+4 = 7)
        return (suitClasses[0] | suitClasses[1] | suitClasses[2]) == 7;
    }

    private static boolean validateClosedCounts(int[] closedCounts, int meldCount) {
        if (closedCounts == null || closedCounts.length != MahjongTile.BASIC_TILE_KIND_COUNT) {
            return false;
        }
        if (meldCount < 0 || meldCount > 4) {
            return false;
        }
        int expectedTotal = (4 - meldCount) * 3 + 2;
        int sum = 0;
        for (int i = 0; i < MahjongTile.BASIC_TILE_KIND_COUNT; i++) {
            int c = closedCounts[i];
            if (c < 0 || c > 4) {
                return false;
            }
            sum += c;
        }
        return sum == expectedTotal;
    }

    private static int findUniquePairDomain(int[] closedCounts) {
        int pairDomain = -1;
        for (int domain = 0; domain < 4; domain++) {
            int sum = domainSum(closedCounts, domain);
            int mod = sum % 3;
            if (mod == 1) {
                return -1;
            }
            if (mod == 2) {
                if (pairDomain != -1) {
                    return -1;
                }
                pairDomain = domain;
            }
        }
        return pairDomain;
    }

    private static int domainSum(int[] closedCounts, int domain) {
        int sum = 0;
        if (domain < 3) {
            int base = domain * 9;
            for (int i = 0; i < 9; i++) {
                sum += closedCounts[base + i];
            }
        } else {
            for (int i = 27; i < 34; i++) {
                sum += closedCounts[i];
            }
        }
        return sum;
    }

    private static boolean canDomainFormMeldsOnly(int[] closedCounts, int domain) {
        if (domain == 3) {
            for (int i = 27; i < 34; i++) {
                if (closedCounts[i] != 0 && closedCounts[i] != 3) {
                    return false;
                }
            }
            return true;
        }
        int[] slice = extractSuitSlice(closedCounts, domain);
        return canSuitSliceFormMelds(slice, 0);
    }

    private static boolean canDomainFormMeldsWithPair(int[] closedCounts, int domain) {
        if (domain == 3) {
            int pairFound = 0;
            for (int i = 27; i < 34; i++) {
                int c = closedCounts[i];
                if (c == 0 || c == 3) {
                    continue;
                }
                if (c == 2) {
                    pairFound++;
                } else {
                    return false;
                }
            }
            return pairFound == 1;
        }
        int[] slice = extractSuitSlice(closedCounts, domain);
        for (int p = 0; p < 9; p++) {
            if (slice[p] < 2) {
                continue;
            }
            slice[p] -= 2;
            boolean ok = canSuitSliceFormMelds(slice, 0);
            slice[p] += 2;
            if (ok) {
                return true;
            }
        }
        return false;
    }

    private static int[] extractSuitSlice(int[] closedCounts, int suitIndex) {
        int[] slice = new int[9];
        System.arraycopy(closedCounts, suitIndex * 9, slice, 0, 9);
        return slice;
    }

    private static boolean canSuitSliceFormMelds(int[] s, int idx) {
        while (idx < 9 && s[idx] == 0) {
            idx++;
        }
        if (idx == 9) {
            return true;
        }
        if (s[idx] >= 3) {
            s[idx] -= 3;
            boolean ok = canSuitSliceFormMelds(s, idx);
            s[idx] += 3;
            if (ok) {
                return true;
            }
        }
        if (idx <= 6 && s[idx] > 0 && s[idx + 1] > 0 && s[idx + 2] > 0) {
            s[idx]--;
            s[idx + 1]--;
            s[idx + 2]--;
            boolean ok = canSuitSliceFormMelds(s, idx);
            s[idx]++;
            s[idx + 1]++;
            s[idx + 2]++;
            if (ok) {
                return true;
            }
        }
        return false;
    }

    private static void findStandardDecompositionsInto(int[] closedCounts,
                                                     int meldCount,
                                                     List<WinDecomposition> out) {
        int pairDomain = findUniquePairDomain(closedCounts);
        if (pairDomain < 0) {
            return;
        }

        // 先确保 3 个纯面子域能全部拆开
        @SuppressWarnings("unchecked")
        List<List<ClosedGroup>>[] domainOptions = new List[4];
        for (int d = 0; d < 4; d++) {
            if (d == pairDomain) {
                continue;
            }
            List<List<ClosedGroup>> opts = decomposeMeldOnlyDomain(closedCounts, d);
            if (opts.isEmpty()) {
                return;
            }
            domainOptions[d] = opts;
        }

        // 对含雀头域枚举雀头及所有无重复拆分
        List<PairAndGroups> pairOpts = decomposePairDomain(closedCounts, pairDomain);
        if (pairOpts.isEmpty()) {
            return;
        }

        int expectedClosedMelds = 4 - meldCount;
        for (PairAndGroups pg : pairOpts) {
            List<ClosedGroup> acc = new ArrayList<ClosedGroup>(pg.groups);
            combineOtherDomains(domainOptions, pairDomain, 0, pg.pairTile, acc, expectedClosedMelds, out);
        }
    }

    private static void combineOtherDomains(List<List<ClosedGroup>>[] domainOptions,
                                            int pairDomain,
                                            int domain,
                                            int pairTile,
                                            List<ClosedGroup> acc,
                                            int expectedClosedMelds,
                                            List<WinDecomposition> out) {
        while (domain == pairDomain) {
            domain++;
        }
        if (domain == 4) {
            if (acc.size() == expectedClosedMelds) {
                out.add(new WinDecomposition(WinShape.STANDARD, pairTile, acc));
            }
            return;
        }
        for (List<ClosedGroup> opt : domainOptions[domain]) {
            int prevSize = acc.size();
            acc.addAll(opt);
            combineOtherDomains(domainOptions, pairDomain, domain + 1, pairTile, acc, expectedClosedMelds, out);
            while (acc.size() > prevSize) {
                acc.remove(acc.size() - 1);
            }
        }
    }

    private static List<List<ClosedGroup>> decomposeMeldOnlyDomain(int[] closedCounts, int domain) {
        List<List<ClosedGroup>> result = new ArrayList<List<ClosedGroup>>();
        if (domain == 3) {
            List<ClosedGroup> honors = new ArrayList<ClosedGroup>();
            for (int i = 27; i < 34; i++) {
                if (closedCounts[i] == 3) {
                    honors.add(new ClosedGroup(false, i));
                } else if (closedCounts[i] != 0) {
                    return Collections.emptyList();
                }
            }
            result.add(honors);
            return result;
        }
        int[] slice = extractSuitSlice(closedCounts, domain);
        List<ClosedGroup> current = new ArrayList<ClosedGroup>();
        collectSuitDecomps(slice, domain * 9, 0, true, current, result);
        return result;
    }

    private static List<PairAndGroups> decomposePairDomain(int[] closedCounts, int domain) {
        List<PairAndGroups> result = new ArrayList<PairAndGroups>();
        if (domain == 3) {
            int pairTile = -1;
            List<ClosedGroup> honors = new ArrayList<ClosedGroup>();
            for (int i = 27; i < 34; i++) {
                int c = closedCounts[i];
                if (c == 0) {
                    continue;
                }
                if (c == 2) {
                    if (pairTile != -1) {
                        return Collections.emptyList();
                    }
                    pairTile = i;
                } else if (c == 3) {
                    honors.add(new ClosedGroup(false, i));
                } else {
                    return Collections.emptyList();
                }
            }
            if (pairTile >= 0) {
                result.add(new PairAndGroups(pairTile, honors));
            }
            return result;
        }
        int[] slice = extractSuitSlice(closedCounts, domain);
        int base = domain * 9;
        for (int p = 0; p < 9; p++) {
            if (slice[p] < 2) {
                continue;
            }
            slice[p] -= 2;
            List<List<ClosedGroup>> groupsList = new ArrayList<List<ClosedGroup>>();
            collectSuitDecomps(slice, base, 0, true, new ArrayList<ClosedGroup>(), groupsList);
            slice[p] += 2;
            for (List<ClosedGroup> groups : groupsList) {
                result.add(new PairAndGroups(base + p, groups));
            }
        }
        return result;
    }

    private static void collectSuitDecomps(int[] s,
                                           int base,
                                           int idx,
                                           boolean canTryTriplet,
                                           List<ClosedGroup> current,
                                           List<List<ClosedGroup>> out) {
        int nextIdx = idx;
        while (nextIdx < 9 && s[nextIdx] == 0) {
            nextIdx++;
        }
        if (nextIdx == 9) {
            out.add(new ArrayList<ClosedGroup>(current));
            return;
        }
        boolean allowTriplet = (nextIdx > idx) || canTryTriplet;
        if (allowTriplet && s[nextIdx] >= 3) {
            s[nextIdx] -= 3;
            current.add(new ClosedGroup(false, base + nextIdx));
            collectSuitDecomps(s, base, nextIdx, false, current, out);
            current.remove(current.size() - 1);
            s[nextIdx] += 3;
        }
        if (nextIdx <= 6 && s[nextIdx] > 0 && s[nextIdx + 1] > 0 && s[nextIdx + 2] > 0) {
            s[nextIdx]--;
            s[nextIdx + 1]--;
            s[nextIdx + 2]--;
            current.add(new ClosedGroup(true, base + nextIdx));
            collectSuitDecomps(s, base, nextIdx, false, current, out);
            current.remove(current.size() - 1);
            s[nextIdx]++;
            s[nextIdx + 1]++;
            s[nextIdx + 2]++;
        }
    }

    private static final class PairAndGroups {
        final int pairTile;
        final List<ClosedGroup> groups;

        PairAndGroups(int pairTile, List<ClosedGroup> groups) {
            this.pairTile = pairTile;
            this.groups = groups;
        }
    }
}
