package io.github.hiroaaaa.ballsports.mahjong.core.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 不可变副露数据结构。副露一旦落地即与暗牌物理隔离。
 */
public final class Meld {
    private final MeldType type;
    private final List<Integer> tiles;
    private final int targetSeat;
    private final int calledTile;

    public Meld(MeldType type, List<Integer> tiles, int targetSeat) {
        this(type, tiles, targetSeat, tiles != null && !tiles.isEmpty() ? tiles.get(0) : -1);
    }

    public Meld(MeldType type, List<Integer> tiles, int targetSeat, int calledTile) {
        this.type = Objects.requireNonNull(type, "type");
        Objects.requireNonNull(tiles, "tiles");
        if (tiles.size() != type.getTileCount()) {
            throw new IllegalArgumentException("Meld " + type + " requires " + type.getTileCount() + " tiles, got " + tiles.size());
        }
        List<Integer> sorted = new ArrayList<Integer>(tiles.size());
        for (Integer t : tiles) {
            if (t == null || !MahjongTile.isValidBasicId(t)) {
                throw new IllegalArgumentException("Invalid tile in meld: " + t);
            }
            sorted.add(t);
        }
        Collections.sort(sorted);
        this.tiles = Collections.unmodifiableList(sorted);
        this.targetSeat = targetSeat;
        this.calledTile = calledTile;
    }

    public MeldType getType() {
        return type;
    }

    public List<Integer> getTiles() {
        return tiles;
    }

    public int getTargetSeat() {
        return targetSeat;
    }

    public int getCalledTile() {
        return calledTile;
    }

    public int getFirstTile() {
        return tiles.get(0);
    }

    public boolean isOpen() {
        return type.isOpen();
    }

    public boolean isGang() {
        return type.isGang();
    }

    public Meld upgradeToJiaGang() {
        if (type != MeldType.PENG) {
            throw new IllegalStateException("Only PENG can be upgraded to JIA_GANG");
        }
        int base = tiles.get(0);
        List<Integer> upgraded = new ArrayList<Integer>(4);
        upgraded.add(base);
        upgraded.add(base);
        upgraded.add(base);
        upgraded.add(base);
        return new Meld(MeldType.JIA_GANG, upgraded, targetSeat, base);
    }

    @Override
    public String toString() {
        return "Meld{type=" + type + ", tiles=" + tiles + ", targetSeat=" + targetSeat + "}";
    }
}
