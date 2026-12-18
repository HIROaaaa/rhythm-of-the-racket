package io.github.hiroaaaa.ballsports.mahjong.core.model;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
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

    /** Stored alongside the stable type name: source seat, called tile, sorted tiles. */
    public int[] saveData() {
        int[] data = new int[tiles.size() + 2];
        data[0] = targetSeat;
        data[1] = calledTile;
        for (int i = 0; i < tiles.size(); i++) data[i + 2] = tiles.get(i);
        return data;
    }

    public static Meld restore(String name, int[] data) {
        if (name == null || data == null) return null;
        try {
            MeldType type = MeldType.valueOf(name);
            int start = data.length - type.getTileCount();
            if ((start != 1 && start != 2) || data[0] < 0 || data[0] >= 4) return null;
            List<Integer> tiles = new ArrayList<Integer>();
            for (int i = start; i < data.length; i++) tiles.add(data[i]);
            // Older records without a called tile fall back to the first tile.
            int called = start == 2 && tiles.contains(data[1]) ? data[1] : tiles.get(0);
            return new Meld(type, tiles, data[0], called);
        } catch (IllegalArgumentException invalidRecord) {
            return null;
        }
    }

    public static boolean isFaceDown(MeldType type, String ruleId, int index) {
        return type == MeldType.AN_GANG && (!MahjongMode.isRiichi(ruleId) || index == 0 || index == 3);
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
