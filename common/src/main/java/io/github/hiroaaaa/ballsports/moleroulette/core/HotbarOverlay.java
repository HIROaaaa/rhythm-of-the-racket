package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.ArrayList;
import java.util.List;

/** Keep physical slots stable between deals, even for identical props. */
public final class HotbarOverlay<T> {
    public static final int FIRST = 0;
    private final List<T> originals = new ArrayList<T>();

    private final T empty;
    private final java.util.function.UnaryOperator<T> copy;

    public HotbarOverlay(T empty, java.util.function.UnaryOperator<T> copy) {
        this.empty = empty;
        this.copy = copy;
    }

    public boolean reserved(int slot) {
        return slot >= FIRST && slot < originals.size();
    }

    public void sync(List<T> inventory, List<T> props) {
        if (props.size() > MoleRouletteEngine.HOTBAR_SIZE) throw new IllegalArgumentException();
        if (originals.isEmpty()) {
            for (int i = FIRST; i < MoleRouletteEngine.HOTBAR_SIZE; i++) originals.add(copy.apply(inventory.get(i)));
        }
        occupied = (1 << props.size()) - 1;
        for (int i = FIRST; reserved(i); i++) inventory.set(i, i < props.size() ? props.get(i) : empty);
    }

    public void restore(List<T> inventory) {
        writeOriginals(inventory::set);
        originals.clear();
        occupied = 0;
    }

    private int occupied;

    public int index(int slot) {
        if (slot < FIRST || slot >= FIRST + MoleRouletteEngine.HOTBAR_SIZE || (occupied & (1 << slot)) == 0) return -1;
        return Integer.bitCount(occupied & ((1 << slot) - 1));
    }

    public void consume(List<T> inventory, int slot) {
        if (index(slot) < 0) throw new IllegalArgumentException();
        occupied &= ~(1 << slot);
        inventory.set(slot, empty);
    }

    public static <T> void respawn(int mask, List<T> old, List<T> fresh, T empty) {
        for (int slot = FIRST; slot < 9; slot++) {
            if ((mask & (1 << slot)) != 0) fresh.set(slot, old.set(slot, empty));
        }
    }

    public void writeOriginals(java.util.function.BiConsumer<Integer, T> writer) {
        for (int i = 0; i < originals.size(); i++) writer.accept(FIRST + i, originals.get(i));
    }
}
