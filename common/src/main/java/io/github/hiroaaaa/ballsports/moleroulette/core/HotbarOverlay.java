package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.ArrayList;
import java.util.List;

/** Only the occupied prefix is borrowed. Shrinking releases slots immediately. */
public final class HotbarOverlay<T> {
    public static final int FIRST = 5;
    private final List<T> originals = new ArrayList<T>();

    public void sync(List<T> inventory, List<T> props) {
        if (props.size() > MoleRouletteEngine.MAX_ITEMS) throw new IllegalArgumentException();
        while (originals.size() < props.size()) originals.add(inventory.get(FIRST + originals.size()));
        for (int i = 0; i < props.size(); i++) inventory.set(FIRST + i, props.get(i));
        while (originals.size() > props.size()) {
            int i = originals.size() - 1;
            inventory.set(FIRST + i, originals.remove(i));
        }
    }

    public int suspendForDrops(List<T> inventory, T empty) {
        int mask = 0;
        for (int i = 0; i < originals.size(); i++) {
            inventory.set(FIRST + i, empty);
            mask |= 1 << (FIRST + i);
        }
        return mask;
    }

    public static <T> void respawn(int mask, List<T> old, List<T> fresh, T empty) {
        for (int slot = FIRST; slot < FIRST + MoleRouletteEngine.MAX_ITEMS; slot++) {
            if ((mask & (1 << slot)) != 0) fresh.set(slot, old.set(slot, empty));
        }
    }

    public void writeOriginals(java.util.function.BiConsumer<Integer, T> writer) {
        for (int i = 0; i < originals.size(); i++) writer.accept(FIRST + i, originals.get(i));
    }
}
