package io.github.hiroaaaa.ballsports.mahjong.core.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 玩家动作请求封装（不可变值对象）。
 */
public final class PlayerAction {
    private final ActionType type;
    private final int seat;
    private final int tile;
    private final List<Integer> tiles;

    public PlayerAction(ActionType type, int seat, int tile, List<Integer> tiles) {
        this.type = Objects.requireNonNull(type, "type");
        if (seat < 0 || seat > 3) {
            throw new IllegalArgumentException("Seat out of range [0..3]: " + seat);
        }
        this.seat = seat;
        this.tile = tile;
        if (tiles == null || tiles.isEmpty()) {
            this.tiles = Collections.emptyList();
        } else {
            this.tiles = Collections.unmodifiableList(new ArrayList<Integer>(tiles));
        }
    }

    public ActionType getType() {
        return type;
    }

    public int getSeat() {
        return seat;
    }

    public int getTile() {
        return tile;
    }

    public List<Integer> getTiles() {
        return tiles;
    }

    public static PlayerAction draw(int seat) {
        return new PlayerAction(ActionType.DRAW, seat, -1, null);
    }

    public static PlayerAction discard(int seat, int tile) {
        return new PlayerAction(ActionType.DISCARD, seat, tile, null);
    }

    public static PlayerAction chi(int seat, int calledTile, List<Integer> meldTiles) {
        return new PlayerAction(ActionType.CHI, seat, calledTile, meldTiles);
    }

    public static PlayerAction peng(int seat, int calledTile) {
        return new PlayerAction(ActionType.PENG, seat, calledTile, null);
    }

    public static PlayerAction gang(int seat, int calledTile) {
        return new PlayerAction(ActionType.GANG, seat, calledTile, null);
    }

    public static PlayerAction anGang(int seat, int tile) {
        return new PlayerAction(ActionType.AN_GANG, seat, tile, null);
    }

    public static PlayerAction jiaGang(int seat, int tile) {
        return new PlayerAction(ActionType.JIA_GANG, seat, tile, null);
    }

    public static PlayerAction riichi(int seat, int discardTile) {
        return new PlayerAction(ActionType.RIICHI, seat, discardTile, null);
    }

    public static PlayerAction hu(int seat) {
        return new PlayerAction(ActionType.HU, seat, -1, null);
    }

    public static PlayerAction pass(int seat) {
        return new PlayerAction(ActionType.PASS, seat, -1, null);
    }

    public static PlayerAction exchange(int seat, List<Integer> threeTiles) {
        return new PlayerAction(ActionType.EXCHANGE, seat, -1, threeTiles);
    }

    public static PlayerAction selectLack(int seat, TileSuit suit) {
        if (suit == null || !suit.isNumbered()) {
            throw new IllegalArgumentException("Lack suit must be WAN, TIAO, or BING");
        }
        return new PlayerAction(ActionType.SELECT_LACK, seat, suit.ordinal(), null);
    }

    @Override
    public String toString() {
        return "PlayerAction{type=" + type + ", seat=" + seat + ", tile=" + tile + ", tiles=" + tiles + "}";
    }
}
