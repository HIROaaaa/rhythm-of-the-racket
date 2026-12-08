package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringLoanLedger;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 主世界持久化麻将贷款欠款账本（随存档保存，跨玩家死亡/重登/切维度/服务器重启永久生效）。
 */
public final class MahjongLoanState extends PersistentState {

    public static final String STORAGE_KEY = "ballsports_mahjong_loans";

    public static final Type<MahjongLoanState> TYPE = new Type<>(
        MahjongLoanState::new,
        MahjongLoanState::fromNbt,
        null
    );

    private final WageringLoanLedger ledger = new WageringLoanLedger();
    private final Map<UUID, List<WageringItemEntry>> pendingDeliveries = new LinkedHashMap<UUID, List<WageringItemEntry>>();

    public MahjongLoanState() {
    }

    public static MahjongLoanState get(MinecraftServer server) {
        if (server == null || server.getOverworld() == null) {
            return new MahjongLoanState();
        }
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, STORAGE_KEY);
    }

    public static MahjongLoanState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        MahjongLoanState state = new MahjongLoanState();
        if (nbt != null && nbt.contains("Players", NbtElement.LIST_TYPE)) {
            NbtList players = nbt.getList("Players", NbtElement.COMPOUND_TYPE);
            Map<UUID, List<WageringItemEntry>> loaded = new LinkedHashMap<UUID, List<WageringItemEntry>>();
            for (int i = 0; i < players.size(); i++) {
                NbtCompound pc = players.getCompound(i);
                if (!pc.containsUuid("Uuid")) {
                    continue;
                }
                UUID uuid = pc.getUuid("Uuid");
                List<WageringItemEntry> entries = readEntryList(pc.getList("Debts", NbtElement.COMPOUND_TYPE));
                if (!entries.isEmpty()) {
                    loaded.put(uuid, entries);
                }
            }
            state.ledger.loadSnapshot(loaded);
        }
        if (nbt != null && nbt.contains("PendingDeliveries", NbtElement.LIST_TYPE)) {
            NbtList list = nbt.getList("PendingDeliveries", NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < list.size(); i++) {
                NbtCompound pc = list.getCompound(i);
                if (!pc.containsUuid("Uuid")) {
                    continue;
                }
                UUID uuid = pc.getUuid("Uuid");
                List<WageringItemEntry> items = readEntryList(pc.getList("Items", NbtElement.COMPOUND_TYPE));
                if (!items.isEmpty()) {
                    state.pendingDeliveries.put(uuid, new ArrayList<WageringItemEntry>(items));
                }
            }
        }
        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        NbtList players = new NbtList();
        for (Map.Entry<UUID, List<WageringItemEntry>> e : ledger.snapshotAllDebts().entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) {
                continue;
            }
            NbtCompound pc = new NbtCompound();
            pc.putUuid("Uuid", e.getKey());
            pc.put("Debts", writeEntryList(e.getValue()));
            players.add(pc);
        }
        nbt.put("Players", players);

        NbtList pending = new NbtList();
        for (Map.Entry<UUID, List<WageringItemEntry>> e : pendingDeliveries.entrySet()) {
            List<WageringItemEntry> merged = WageringItemEntry.mergeByItemId(e.getValue());
            if (merged.isEmpty()) {
                continue;
            }
            NbtCompound pc = new NbtCompound();
            pc.putUuid("Uuid", e.getKey());
            pc.put("Items", writeEntryList(merged));
            pending.add(pc);
        }
        nbt.put("PendingDeliveries", pending);
        return nbt;
    }

    public boolean hasAnyDebts() {
        return ledger.hasAnyDebts();
    }

    public boolean hasAnyDebt(UUID playerId) {
        return ledger.hasAnyDebt(playerId);
    }

    public int getDebt(UUID playerId, String itemId) {
        return ledger.getDebt(playerId, itemId);
    }

    public List<WageringItemEntry> getDebts(UUID playerId) {
        return ledger.getDebts(playerId);
    }

    public int addDebt(UUID playerId, String itemId, int amount) {
        int added = ledger.addDebt(playerId, itemId, amount);
        if (added > 0) {
            markDirty();
        }
        return added;
    }

    public void addDebts(UUID playerId, List<WageringItemEntry> entries) {
        if (playerId == null || entries == null || entries.isEmpty()) {
            return;
        }
        ledger.addDebts(playerId, entries);
        markDirty();
    }

    public int reclaimDebt(UUID playerId, String itemId, int availableCount) {
        int taken = ledger.reclaimDebt(playerId, itemId, availableCount);
        if (taken > 0) {
            markDirty();
        }
        return taken;
    }

    public WageringLoanLedger.WinOffsetResult settleWinnerAndOffsetDebts(UUID winnerId,
                                                                         List<WageringItemEntry> grossWinnings,
                                                                         List<WageringItemEntry> winnerMatchLoans) {
        WageringLoanLedger.WinOffsetResult res = ledger.settleWinnerAndOffsetDebts(
            winnerId, grossWinnings, winnerMatchLoans);
        if (!res.getOffsetPriorDebts().isEmpty() || !res.getUnpaidMatchLoans().isEmpty()) {
            markDirty();
        }
        return res;
    }

    public boolean hasAnyPendingDeliveries() {
        return !pendingDeliveries.isEmpty();
    }

    public List<WageringItemEntry> getPendingDeliveries(UUID playerId) {
        if (playerId == null) {
            return Collections.emptyList();
        }
        List<WageringItemEntry> list = pendingDeliveries.get(playerId);
        return list == null ? Collections.<WageringItemEntry>emptyList() : WageringItemEntry.mergeByItemId(list);
    }

    public void addPendingDelivery(UUID playerId, String itemId, int count) {
        if (playerId == null || itemId == null || itemId.isEmpty() || count <= 0) {
            return;
        }
        List<WageringItemEntry> list = pendingDeliveries.get(playerId);
        if (list == null) {
            list = new ArrayList<WageringItemEntry>();
            pendingDeliveries.put(playerId, list);
        }
        list.add(new WageringItemEntry(itemId, count));
        List<WageringItemEntry> merged = WageringItemEntry.mergeByItemId(list);
        list.clear();
        list.addAll(merged);
        markDirty();
    }

    public void consumePendingDelivery(UUID playerId, String itemId, int deliveredCount) {
        if (playerId == null || itemId == null || deliveredCount <= 0) {
            return;
        }
        List<WageringItemEntry> list = pendingDeliveries.get(playerId);
        if (list == null || list.isEmpty()) {
            return;
        }
        List<WageringItemEntry> next = new ArrayList<WageringItemEntry>(list.size());
        for (int i = 0; i < list.size(); i++) {
            WageringItemEntry e = list.get(i);
            if (e.getItemId().equals(itemId)) {
                int rem = e.getCount() - deliveredCount;
                if (rem > 0) {
                    next.add(e.withCount(rem));
                }
            } else {
                next.add(e);
            }
        }
        if (next.isEmpty()) {
            pendingDeliveries.remove(playerId);
        } else {
            pendingDeliveries.put(playerId, next);
        }
        markDirty();
    }

    private static NbtList writeEntryList(List<WageringItemEntry> entries) {
        NbtList list = new NbtList();
        for (int i = 0; i < entries.size(); i++) {
            WageringItemEntry e = entries.get(i);
            NbtCompound c = new NbtCompound();
            c.putString("Item", e.getItemId());
            c.putInt("Count", e.getCount());
            list.add(c);
        }
        return list;
    }

    private static List<WageringItemEntry> readEntryList(NbtList list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        List<WageringItemEntry> out = new ArrayList<WageringItemEntry>(list.size());
        for (int i = 0; i < list.size(); i++) {
            NbtCompound c = list.getCompound(i);
            String itemId = c.getString("Item");
            int cnt = c.getInt("Count");
            if (!itemId.isEmpty() && cnt > 0) {
                out.add(new WageringItemEntry(itemId, Math.min(cnt, WageringLoanLedger.MAX_SAFE_COUNT)));
            }
        }
        return WageringItemEntry.mergeByItemId(out);
    }
}
