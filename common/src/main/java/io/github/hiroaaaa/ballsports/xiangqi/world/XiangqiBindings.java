package io.github.hiroaaaa.ballsports.xiangqi.world;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

/**
 * Dimension-scoped persistent maid seat bindings for Xiangqi tables (Stage-2 TLM bridge ready).
 */
public final class XiangqiBindings extends PersistentState {

    private static final Type<XiangqiBindings> TYPE = new Type<XiangqiBindings>(XiangqiBindings::new, XiangqiBindings::read, null);
    private final Map<BlockPos, UUID[]> tables = new HashMap<BlockPos, UUID[]>();
    private final Map<UUID, BlockPos> index = new HashMap<UUID, BlockPos>();
    private final Map<UUID, UUID> keepers = new HashMap<UUID, UUID>();

    public static XiangqiBindings get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE, "ballsports_xiangqi_seats");
    }

    public boolean mayRelease(UUID maidId, UUID playerId) {
        return playerId != null && playerId.equals(keepers.get(maidId));
    }

    public boolean bind(BlockPos pos, int seat, UUID maidId, UUID keeper) {
        if (pos == null || maidId == null || seat < 0 || seat >= 2) {
            return false;
        }
        UUID[] seats = tables.get(pos);
        if (seats == null) {
            seats = new UUID[2];
            tables.put(pos, seats);
        }
        if (seats[seat] != null && !maidId.equals(seats[seat])) {
            return false;
        }
        BlockPos old = index.get(maidId);
        if (old != null && !old.equals(pos)) {
            remove(old, maidId);
        }
        for (int i = 0; i < 2; i++) {
            if (maidId.equals(seats[i])) {
                seats[i] = null;
            }
        }
        seats[seat] = maidId;
        index.put(maidId, pos);
        keepers.put(maidId, keeper);
        markDirty();
        return true;
    }

    public void remove(BlockPos pos, UUID maidId) {
        UUID[] seats = tables.get(pos);
        if (seats != null) {
            for (int i = 0; i < 2; i++) {
                if (maidId.equals(seats[i])) {
                    seats[i] = null;
                }
            }
            if (seats[0] == null && seats[1] == null) {
                tables.remove(pos);
            }
        }
        if (index.remove(maidId, pos)) {
            keepers.remove(maidId);
        }
        markDirty();
    }

    public void swapSeats(BlockPos pos, int a, int b) {
        if (a == b || a < 0 || a >= 2 || b < 0 || b >= 2) {
            return;
        }
        UUID[] seats = tables.get(pos);
        if (seats == null) {
            return;
        }
        UUID t = seats[a];
        seats[a] = seats[b];
        seats[b] = t;
        markDirty();
    }

    public boolean refresh(BlockPos pos, UUID[] maids) {
        UUID[] saved = tables.get(pos);
        boolean changed = false;
        if (saved != null) {
            for (int i = 0; i < 2; i++) {
                if (saved[i] != null && maids[i] == null) {
                    maids[i] = saved[i];
                    changed = true;
                }
            }
        }
        return changed;
    }

    public static XiangqiTableBlockEntity find(ServerWorld world, UUID maidId) {
        if (world == null || maidId == null) {
            return null;
        }
        BlockPos pos = get(world).index.get(maidId);
        if (pos == null || !world.isChunkLoaded(pos)) {
            return null;
        }
        net.minecraft.block.entity.BlockEntity be = world.getBlockEntity(pos);
        return be instanceof XiangqiTableBlockEntity ? (XiangqiTableBlockEntity) be : null;
    }

    public static void died(ServerWorld world, UUID maidId) {
        XiangqiTableBlockEntity table = find(world, maidId);
        if (table != null) {
            int seat = table.seatOf(maidId);
            if (seat >= 0 && table.isMaidSeat(seat)) {
                table.unbindMaid(seat);
            }
        }
    }

    public void clearTable(BlockPos pos) {
        UUID[] seats = tables.remove(pos);
        if (seats != null) {
            for (UUID id : seats) {
                if (id != null) {
                    index.remove(id);
                    keepers.remove(id);
                }
            }
            markDirty();
        }
    }

    @Override
    public NbtCompound writeNbt(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        NbtList list = new NbtList();
        for (Map.Entry<BlockPos, UUID[]> e : tables.entrySet()) {
            NbtCompound item = new NbtCompound();
            item.putInt("x", e.getKey().getX());
            item.putInt("y", e.getKey().getY());
            item.putInt("z", e.getKey().getZ());
            UUID[] seats = e.getValue();
            for (int i = 0; i < 2; i++) {
                if (seats[i] != null) {
                    item.putUuid("s" + i, seats[i]);
                    UUID keeper = keepers.get(seats[i]);
                    if (keeper != null) {
                        item.putUuid("k" + i, keeper);
                    }
                }
            }
            list.add(item);
        }
        tag.put("tables", list);
        return tag;
    }

    private static XiangqiBindings read(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        XiangqiBindings state = new XiangqiBindings();
        NbtList list = tag.getList("tables", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound item = list.getCompound(i);
            BlockPos pos = new BlockPos(item.getInt("x"), item.getInt("y"), item.getInt("z"));
            UUID[] seats = new UUID[2];
            boolean any = false;
            for (int s = 0; s < 2; s++) {
                if (item.containsUuid("s" + s)) {
                    UUID id = item.getUuid("s" + s);
                    seats[s] = id;
                    state.index.put(id, pos);
                    if (item.containsUuid("k" + s)) {
                        state.keepers.put(id, item.getUuid("k" + s));
                    }
                    any = true;
                }
            }
            if (any) {
                state.tables.put(pos, seats);
            }
        }
        return state;
    }
}
