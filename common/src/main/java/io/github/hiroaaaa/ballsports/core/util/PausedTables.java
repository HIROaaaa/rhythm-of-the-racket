package io.github.hiroaaaa.ballsports.core.util;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

/** Dimension-local, in-memory ownership of paused games while their chunks are unloaded.
 * A fresh server has no live entries and uses each game's existing save recovery path. */
public final class PausedTables extends PersistentState {
    private static final Type<PausedTables> TYPE = new Type<>(PausedTables::new, (tag, lookup) -> new PausedTables(), null);
    private final Map<UUID, BlockEntity> tables = new HashMap<>();

    private static PausedTables get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(TYPE, "ballsports_paused_tables");
    }

    @Override public NbtCompound writeNbt(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        return tag;
    }

    public static final class Slot {
        private final UUID id = UUID.randomUUID();
        private UUID loaded;
        private boolean replaced;

        public void write(NbtCompound tag) {
            tag.putUuid("PausedTableId", id);
        }

        public void read(NbtCompound tag) {
            loaded = tag.containsUuid("PausedTableId") ? tag.getUuid("PausedTableId") : null;
        }

        public void park(BlockEntity table) {
            if (!replaced && table.getWorld() instanceof ServerWorld)
                get((ServerWorld) table.getWorld()).tables.put(id, table);
        }

        public boolean restore(ServerWorld world, BlockEntity shell) {
            if (loaded == null) return false;
            Map<UUID, BlockEntity> parked = get(world).tables;
            BlockEntity live = parked.get(loaded);
            UUID key = loaded;
            loaded = null;
            if (live == null || live == shell || live.getType() != shell.getType()
                    || !live.getPos().equals(shell.getPos()) || !live.isRemoved()) return false;
            replaced = true;
            parked.remove(key);
            live.cancelRemoval();
            world.addBlockEntity(live);
            live.markDirty();
            io.github.hiroaaaa.ballsports.core.BlockEntitySync.send(live);
            return true;
        }
    }
}
