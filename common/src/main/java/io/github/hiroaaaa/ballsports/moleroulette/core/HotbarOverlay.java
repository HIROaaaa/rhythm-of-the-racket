package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.ArrayList;
import java.util.List;

/** Keep physical slots stable between deals, even for identical props. */
public final class HotbarOverlay<T> {
    public static final int FIRST = 0;
    private final List<T> originals = new ArrayList<T>();

    public void sync(List<T> inventory, List<T> props) {
        if (props.size() > MoleRouletteEngine.HOTBAR_SIZE) throw new IllegalArgumentException();
        for (int i = 0; i < originals.size(); i++) {
            if (index(i) < 0) originals.set(i, inventory.get(i));
        }
        occupied = (1 << props.size()) - 1;
        while (originals.size() < props.size()) originals.add(inventory.get(FIRST + originals.size()));
        for (int i = 0; i < props.size(); i++) inventory.set(FIRST + i, props.get(i));
        while (originals.size() > props.size()) {
            int i = originals.size() - 1;
            inventory.set(FIRST + i, originals.remove(i));
        }
    }

    private int occupied;

    public int index(int slot) {
        if (slot < FIRST || slot >= FIRST + MoleRouletteEngine.HOTBAR_SIZE || (occupied & (1 << slot)) == 0) return -1;
        return Integer.bitCount(occupied & ((1 << slot) - 1));
    }

    public void consume(List<T> inventory, int slot) {
        if (index(slot) < 0) throw new IllegalArgumentException();
        occupied &= ~(1 << slot);
        inventory.set(slot, originals.get(slot));
    }

    public static <T> void respawn(int mask, List<T> old, List<T> fresh, T empty) {
        for (int slot = FIRST; slot < 9; slot++) {
            if ((mask & (1 << slot)) != 0) fresh.set(slot, old.set(slot, empty));
        }
    }

    public void writeOriginals(java.util.function.BiConsumer<Integer, T> writer) {
        for (int i = 0; i < originals.size(); i++) if (index(i) >= 0) writer.accept(FIRST + i, originals.get(i));
    }
}
