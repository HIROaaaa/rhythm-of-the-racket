package io.github.hiroaaaa.ballsports.mahjong.core.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 玩家手牌实体：严格隔离暗牌计数（int[34]）、当前摸入牌（drawnTile）、已锁定副露（melds）与花牌（flowers）。
 */
public final class PlayerHand {
    private final int[] closedCounts = new int[MahjongTile.BASIC_TILE_KIND_COUNT];
    private final List<Meld> melds = new ArrayList<Meld>();
    private final List<Integer> flowers = new ArrayList<Integer>();
    private int drawnTile = -1;

    public void clear() {
        Arrays.fill(closedCounts, 0);
        melds.clear();
        flowers.clear();
        drawnTile = -1;
    }

    public void addClosedTile(int tileId) {
        validateBasicId(tileId);
        if (closedCounts[tileId] >= 4) {
            throw new IllegalStateException("Tile count exceeds 4 for id: " + tileId);
        }
        closedCounts[tileId]++;
    }

    public void removeClosedTile(int tileId) {
        validateBasicId(tileId);
        if (closedCounts[tileId] <= 0) {
            throw new IllegalStateException("Player does not hold closed tile: " + tileId);
        }
        closedCounts[tileId]--;
    }

    public int getClosedCount(int tileId) {
        validateBasicId(tileId);
        return closedCounts[tileId];
    }

    public int getTotalHeldCount(int tileId) {
        validateBasicId(tileId);
        return closedCounts[tileId] + (drawnTile == tileId ? 1 : 0);
    }

    /**
     * 仅返回暗牌副本（不含副露、不含 drawnTile）。
     */
    public int[] getClosedCountsCopy() {
        return Arrays.copyOf(closedCounts, closedCounts.length);
    }

    /**
     * 返回包含当前摸牌 drawnTile 的暗牌副本（绝不包含副露）。
     */
    public int[] getClosedWithDrawnCopy() {
        int[] copy = Arrays.copyOf(closedCounts, closedCounts.length);
        if (drawnTile >= 0) {
            copy[drawnTile]++;
        }
        return copy;
    }

    public int getDrawnTile() {
        return drawnTile;
    }

    public void setDrawnTile(int tileId) {
        if (tileId != -1) {
            validateBasicId(tileId);
        }
        if (this.drawnTile >= 0 && tileId >= 0) {
            throw new IllegalStateException("Drawn tile slot already occupied by " + this.drawnTile);
        }
        this.drawnTile = tileId;
    }

    /**
     * 打出一张牌：若打出的正是 drawnTile 则清空；否则将 drawnTile 纳入暗牌并移除目标牌。
     */
    public void discardTile(int tileId) {
        validateBasicId(tileId);
        if (drawnTile == tileId) {
            drawnTile = -1;
            return;
        }
        if (drawnTile >= 0) {
            addClosedTile(drawnTile);
            drawnTile = -1;
        }
        removeClosedTile(tileId);
    }

    /**
     * 将当前 drawnTile 收进暗牌（例如进入立直或暗杠整理）。
     */
    public void absorbDrawnTile() {
        if (drawnTile >= 0) {
            addClosedTile(drawnTile);
            drawnTile = -1;
        }
    }

    public void addMeld(Meld meld) {
        if (meld == null) {
            throw new IllegalArgumentException("meld cannot be null");
        }
        melds.add(meld);
    }

    public void reclaimMeld(int index) {
        if (melds.get(index).isGang()) throw new IllegalArgumentException("Kan");
        for (int tile : melds.remove(index).getTiles()) addClosedTile(tile);
    }

    public void replaceMeld(int index, Meld newMeld) {
        if (newMeld == null) {
            throw new IllegalArgumentException("newMeld cannot be null");
        }
        melds.set(index, newMeld);
    }

    public List<Meld> getMelds() {
        return Collections.unmodifiableList(melds);
    }

    public int getMeldCount() {
        return melds.size();
    }

    public void addFlower(int flowerTileId) {
        if (!MahjongTile.isValidAnyId(flowerTileId) || !MahjongTile.fromId(flowerTileId).isFlower()) {
            throw new IllegalArgumentException("Invalid flower tile id: " + flowerTileId);
        }
        flowers.add(flowerTileId);
    }

    public List<Integer> getFlowers() {
        return Collections.unmodifiableList(flowers);
    }

    public int getFlowerCount() {
        return flowers.size();
    }

    /**
     * 暗牌总张数（含当前刚摸到的 drawnTile）。
     */
    public int getClosedTileCount() {
        int total = drawnTile >= 0 ? 1 : 0;
        for (int c : closedCounts) {
            total += c;
        }
        return total;
    }

    /**
     * 副露牌总张数（吃/碰 3 张，杠 4 张）。
     */
    public int getMeldTileCount() {
        int total = 0;
        for (Meld m : melds) {
            total += m.getTiles().size();
        }
        return total;
    }

    /**
     * 是否门前清（所有明副露均不存在；暗杠不破坏门前清）。
     */
    public boolean isMenzen() {
        for (Meld m : melds) {
            if (m.isOpen()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 手牌暗牌（含 drawnTile）中是否还持有指定花色。
     */
    public boolean hasClosedSuit(TileSuit suit) {
        if (suit == null || !suit.isNumbered()) {
            return false;
        }
        int start = suit.getStartId();
        for (int i = start; i < start + 9; i++) {
            if (closedCounts[i] > 0) {
                return true;
            }
        }
        return drawnTile >= start && drawnTile < start + 9;
    }

    public boolean hasAnySuit(TileSuit suit) {
        if (hasClosedSuit(suit)) {
            return true;
        }
        for (Meld m : melds) {
            for (int t : m.getTiles()) {
                if (MahjongTile.suitOf(t) == suit) {
                    return true;
                }
            }
        }
        return false;
    }

    public List<Integer> toSortedClosedList() {
        List<Integer> list = new ArrayList<Integer>();
        for (int i = 0; i < closedCounts.length; i++) {
            for (int k = 0; k < closedCounts[i]; k++) {
                list.add(i);
            }
        }
        return list;
    }

    private static void validateBasicId(int tileId) {
        if (!MahjongTile.isValidBasicId(tileId)) {
            throw new IllegalArgumentException("Tile id out of range [0..33]: " + tileId);
        }
    }
}
