package io.github.hiroaaaa.ballsports.mahjong.core.wagering;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 纯 Java 不可变下注物品条目（仅记录物品 ID 与正数数量，真实 NBT 由服务端托管列表保存）。
 */
public final class WageringItemEntry {

    private final String itemId;
    private final int count;

    public WageringItemEntry(String itemId, int count) {
        if (itemId == null || itemId.isEmpty()) {
            throw new IllegalArgumentException("itemId must not be empty");
        }
        if (count <= 0) {
            throw new IllegalArgumentException("count must be > 0: " + count);
        }
        this.itemId = itemId;
        this.count = count;
    }

    public String getItemId() {
        return itemId;
    }

    public int getCount() {
        return count;
    }

    public WageringItemEntry withCount(int nextCount) {
        return new WageringItemEntry(itemId, nextCount);
    }

    public static List<WageringItemEntry> mergeByItemId(List<WageringItemEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, Integer> totals = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < entries.size(); i++) {
            WageringItemEntry e = entries.get(i);
            if (e == null || e.getCount() <= 0) {
                continue;
            }
            Integer prev = totals.get(e.getItemId());
            int sum = WageringLoanLedger.saturatedAdd(prev == null ? 0 : prev.intValue(), e.getCount());
            totals.put(e.getItemId(), Integer.valueOf(sum));
        }
        if (totals.isEmpty()) {
            return Collections.emptyList();
        }
        List<WageringItemEntry> out = new ArrayList<WageringItemEntry>(totals.size());
        for (Map.Entry<String, Integer> entry : totals.entrySet()) {
            out.add(new WageringItemEntry(entry.getKey(), entry.getValue().intValue()));
        }
        return Collections.unmodifiableList(out);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof WageringItemEntry)) {
            return false;
        }
        WageringItemEntry o = (WageringItemEntry) obj;
        return count == o.count && itemId.equals(o.itemId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(itemId, Integer.valueOf(count));
    }

    @Override
    public String toString() {
        return itemId + " x" + count;
    }
}
