package io.github.hiroaaaa.ballsports.mahjong.core.wagering;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 纯 Java 麻将下注贷款与欠款账本：
 * - 不设低额度人为封顶，采用基于 long 中间值的饱和运算防止 int 溢出；
 * - 负责跨局永久欠款登记、赢牌先抵扣本局贷款与历史欠款、以及按背包可用数量分批追债回收。
 */
public final class WageringLoanLedger {

    public static final int MAX_SAFE_COUNT = 1_000_000_000;

    public static final class WinOffsetResult {
        private final List<WageringItemEntry> netPayouts;
        private final List<WageringItemEntry> offsetMatchLoans;
        private final List<WageringItemEntry> offsetPriorDebts;
        private final List<WageringItemEntry> unpaidMatchLoans;

        public WinOffsetResult(List<WageringItemEntry> netPayouts,
                               List<WageringItemEntry> offsetMatchLoans,
                               List<WageringItemEntry> offsetPriorDebts,
                               List<WageringItemEntry> unpaidMatchLoans) {
            this.netPayouts = Collections.unmodifiableList(new ArrayList<WageringItemEntry>(netPayouts));
            this.offsetMatchLoans = Collections.unmodifiableList(new ArrayList<WageringItemEntry>(offsetMatchLoans));
            this.offsetPriorDebts = Collections.unmodifiableList(new ArrayList<WageringItemEntry>(offsetPriorDebts));
            this.unpaidMatchLoans = Collections.unmodifiableList(new ArrayList<WageringItemEntry>(unpaidMatchLoans));
        }

        public List<WageringItemEntry> getNetPayouts() {
            return netPayouts;
        }

        public List<WageringItemEntry> getOffsetMatchLoans() {
            return offsetMatchLoans;
        }

        public List<WageringItemEntry> getOffsetPriorDebts() {
            return offsetPriorDebts;
        }

        public List<WageringItemEntry> getUnpaidMatchLoans() {
            return unpaidMatchLoans;
        }

        public boolean hasAnyOffset() {
            return !offsetMatchLoans.isEmpty() || !offsetPriorDebts.isEmpty();
        }
    }

    private final Map<UUID, Map<String, Integer>> debts = new LinkedHashMap<UUID, Map<String, Integer>>();

    public static int saturatedAdd(int a, int b) {
        long safeA = Math.max(0L, a);
        long safeB = Math.max(0L, b);
        long sum = safeA + safeB;
        if (sum >= MAX_SAFE_COUNT) {
            return MAX_SAFE_COUNT;
        }
        return (int) sum;
    }

    public static int saturatedMultiply(int a, int factor) {
        if (a <= 0 || factor <= 0) {
            return 0;
        }
        long prod = (long) a * (long) factor;
        if (prod >= MAX_SAFE_COUNT) {
            return MAX_SAFE_COUNT;
        }
        return (int) prod;
    }

    public boolean hasAnyDebts() {
        return !debts.isEmpty();
    }

    public boolean hasAnyDebt(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        Map<String, Integer> map = debts.get(playerId);
        return map != null && !map.isEmpty();
    }

    public int getDebt(UUID playerId, String itemId) {
        if (playerId == null || itemId == null || itemId.isEmpty()) {
            return 0;
        }
        Map<String, Integer> map = debts.get(playerId);
        if (map == null) {
            return 0;
        }
        Integer v = map.get(itemId);
        return v == null ? 0 : v.intValue();
    }

    public List<WageringItemEntry> getDebts(UUID playerId) {
        if (playerId == null) {
            return Collections.emptyList();
        }
        Map<String, Integer> map = debts.get(playerId);
        if (map == null || map.isEmpty()) {
            return Collections.emptyList();
        }
        List<WageringItemEntry> out = new ArrayList<WageringItemEntry>(map.size());
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (e.getValue() != null && e.getValue().intValue() > 0) {
                out.add(new WageringItemEntry(e.getKey(), e.getValue().intValue()));
            }
        }
        return Collections.unmodifiableList(out);
    }

    public Map<UUID, List<WageringItemEntry>> snapshotAllDebts() {
        Map<UUID, List<WageringItemEntry>> out = new LinkedHashMap<UUID, List<WageringItemEntry>>();
        for (UUID id : debts.keySet()) {
            List<WageringItemEntry> list = getDebts(id);
            if (!list.isEmpty()) {
                out.put(id, list);
            }
        }
        return out;
    }

    public void loadSnapshot(Map<UUID, List<WageringItemEntry>> data) {
        debts.clear();
        if (data == null || data.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, List<WageringItemEntry>> e : data.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                addDebts(e.getKey(), e.getValue());
            }
        }
    }

    public int addDebt(UUID playerId, String itemId, int amount) {
        if (playerId == null || itemId == null || itemId.isEmpty() || amount <= 0) {
            return 0;
        }
        Map<String, Integer> map = debts.get(playerId);
        if (map == null) {
            map = new LinkedHashMap<String, Integer>();
            debts.put(playerId, map);
        }
        Integer prev = map.get(itemId);
        int cur = prev == null ? 0 : prev.intValue();
        int next = saturatedAdd(cur, amount);
        map.put(itemId, Integer.valueOf(next));
        return next - cur;
    }

    public void addDebts(UUID playerId, List<WageringItemEntry> entries) {
        if (playerId == null || entries == null || entries.isEmpty()) {
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            WageringItemEntry entry = entries.get(i);
            if (entry != null && entry.getCount() > 0) {
                addDebt(playerId, entry.getItemId(), entry.getCount());
            }
        }
    }

    public int reclaimDebt(UUID playerId, String itemId, int availableCount) {
        if (playerId == null || itemId == null || itemId.isEmpty() || availableCount <= 0) {
            return 0;
        }
        Map<String, Integer> map = debts.get(playerId);
        if (map == null) {
            return 0;
        }
        Integer curObj = map.get(itemId);
        int cur = curObj == null ? 0 : curObj.intValue();
        if (cur <= 0) {
            map.remove(itemId);
            if (map.isEmpty()) {
                debts.remove(playerId);
            }
            return 0;
        }
        int taken = Math.min(cur, availableCount);
        int rem = cur - taken;
        if (rem <= 0) {
            map.remove(itemId);
            if (map.isEmpty()) {
                debts.remove(playerId);
            }
        } else {
            map.put(itemId, Integer.valueOf(rem));
        }
        return taken;
    }

    public WinOffsetResult settleWinnerAndOffsetDebts(UUID winnerId,
                                                      List<WageringItemEntry> grossWinnings,
                                                      List<WageringItemEntry> winnerMatchLoans) {
        List<WageringItemEntry> mergedGross = WageringItemEntry.mergeByItemId(grossWinnings);
        List<WageringItemEntry> mergedMatchLoans = WageringItemEntry.mergeByItemId(winnerMatchLoans);

        Map<String, Integer> remainingMatchLoan = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < mergedMatchLoans.size(); i++) {
            WageringItemEntry e = mergedMatchLoans.get(i);
            remainingMatchLoan.put(e.getItemId(), Integer.valueOf(e.getCount()));
        }

        List<WageringItemEntry> netPayouts = new ArrayList<WageringItemEntry>();
        List<WageringItemEntry> offsetMatchLoans = new ArrayList<WageringItemEntry>();
        List<WageringItemEntry> offsetPriorDebts = new ArrayList<WageringItemEntry>();
        List<WageringItemEntry> unpaidMatchLoans = new ArrayList<WageringItemEntry>();

        for (int i = 0; i < mergedGross.size(); i++) {
            WageringItemEntry gross = mergedGross.get(i);
            String itemId = gross.getItemId();
            int rem = gross.getCount();

            Integer matchLoanObj = remainingMatchLoan.get(itemId);
            if (matchLoanObj != null && matchLoanObj.intValue() > 0 && rem > 0) {
                int takeMatch = Math.min(rem, matchLoanObj.intValue());
                rem -= takeMatch;
                int leftLoan = matchLoanObj.intValue() - takeMatch;
                if (leftLoan > 0) {
                    remainingMatchLoan.put(itemId, Integer.valueOf(leftLoan));
                } else {
                    remainingMatchLoan.remove(itemId);
                }
                offsetMatchLoans.add(new WageringItemEntry(itemId, takeMatch));
            }

            if (rem > 0 && winnerId != null) {
                int takePrior = reclaimDebt(winnerId, itemId, rem);
                if (takePrior > 0) {
                    rem -= takePrior;
                    offsetPriorDebts.add(new WageringItemEntry(itemId, takePrior));
                }
            }

            if (rem > 0) {
                netPayouts.add(new WageringItemEntry(itemId, rem));
            }
        }

        for (Map.Entry<String, Integer> e : remainingMatchLoan.entrySet()) {
            int unpaid = e.getValue() == null ? 0 : e.getValue().intValue();
            if (unpaid > 0) {
                unpaidMatchLoans.add(new WageringItemEntry(e.getKey(), unpaid));
                if (winnerId != null) {
                    addDebt(winnerId, e.getKey(), unpaid);
                }
            }
        }

        return new WinOffsetResult(netPayouts, offsetMatchLoans, offsetPriorDebts, unpaidMatchLoans);
    }
}
