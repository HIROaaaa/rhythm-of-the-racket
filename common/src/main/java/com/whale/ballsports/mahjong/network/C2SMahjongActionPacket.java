package com.whale.ballsports.mahjong.network;

import com.whale.ballsports.mahjong.core.model.ActionType;
import com.whale.ballsports.mahjong.core.model.PlayerAction;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * C2S 麻将操作意图包（入座/离座/改规则/开局/再开/对局动作）。
 */
public final class C2SMahjongActionPacket {

    public static final int OP_SIT = 0;
    public static final int OP_LEAVE = 1;
    public static final int OP_SET_RULE = 2;
    public static final int OP_START_GAME = 3;
    public static final int OP_RESTART_GAME = 4;
    public static final int OP_GAME_ACTION = 5;
    public static final int OP_HOVER_TILE = 6;

    private final BlockPos tablePos;
    private final int operation;
    private final String ruleId;
    private final int hkMinFan;
    private final String aiDifficulty;
    private final ActionType actionType;
    private final int tile;
    private final List<Integer> tiles;

    private C2SMahjongActionPacket(BlockPos tablePos,
                                   int operation,
                                   String ruleId,
                                   int hkMinFan,
                                   String aiDifficulty,
                                   ActionType actionType,
                                   int tile,
                                   List<Integer> tiles) {
        this.tablePos = tablePos;
        this.operation = operation;
        this.ruleId = ruleId == null ? "" : ruleId;
        this.hkMinFan = hkMinFan;
        this.aiDifficulty = aiDifficulty == null ? "" : aiDifficulty;
        this.actionType = actionType;
        this.tile = tile;
        this.tiles = tiles == null
            ? Collections.<Integer>emptyList()
            : Collections.unmodifiableList(new ArrayList<Integer>(tiles));
    }

    public static C2SMahjongActionPacket sit(BlockPos tablePos) {
        return new C2SMahjongActionPacket(tablePos, OP_SIT, "", 3, "", null, -1, null);
    }

    public static C2SMahjongActionPacket leave(BlockPos tablePos) {
        return new C2SMahjongActionPacket(tablePos, OP_LEAVE, "", 3, "", null, -1, null);
    }

    public static C2SMahjongActionPacket setRule(BlockPos tablePos, String ruleId, int hkMinFan, String aiDifficulty) {
        return new C2SMahjongActionPacket(tablePos, OP_SET_RULE, ruleId, hkMinFan, aiDifficulty, null, -1, null);
    }

    public static C2SMahjongActionPacket startGame(BlockPos tablePos) {
        return new C2SMahjongActionPacket(tablePos, OP_START_GAME, "", 3, "", null, -1, null);
    }

    public static C2SMahjongActionPacket restartGame(BlockPos tablePos) {
        return new C2SMahjongActionPacket(tablePos, OP_RESTART_GAME, "", 3, "", null, -1, null);
    }

    public static C2SMahjongActionPacket gameAction(BlockPos tablePos, PlayerAction action) {
        return new C2SMahjongActionPacket(
            tablePos, OP_GAME_ACTION, "", 3, "", action.getType(), action.getTile(), action.getTiles());
    }

    /**
     * 仅同步玩家当前瞄准/选中的手牌视觉槽位索引（-1 或 0..13），绝不传输牌面 ID。
     */
    public static C2SMahjongActionPacket hoverTile(BlockPos tablePos, int slotIndex) {
        return new C2SMahjongActionPacket(tablePos, OP_HOVER_TILE, "", 3, "", null, slotIndex, null);
    }

    public int getHoverSlot() {
        return tile;
    }

    public BlockPos getTablePos() {
        return tablePos;
    }

    public int getOperation() {
        return operation;
    }

    public String getRuleId() {
        return ruleId;
    }

    public int getHkMinFan() {
        return hkMinFan;
    }

    public String getAiDifficulty() {
        return aiDifficulty;
    }

    public PlayerAction toPlayerAction(int seat) {
        if (actionType == null || seat < 0 || seat > 3) {
            return null;
        }
        return new PlayerAction(actionType, seat, tile, tiles);
    }

    public void write(PacketByteBuf buf) {
        buf.writeBlockPos(tablePos);
        buf.writeVarInt(operation);
        buf.writeString(ruleId, 32);
        buf.writeVarInt(hkMinFan);
        buf.writeString(aiDifficulty, 32);
        buf.writeVarInt(actionType != null ? actionType.ordinal() : -1);
        buf.writeVarInt(tile);
        buf.writeVarInt(tiles.size());
        for (int t : tiles) {
            buf.writeVarInt(t);
        }
    }

    public static C2SMahjongActionPacket read(PacketByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int op = buf.readVarInt();
        String ruleId = buf.readString(32);
        int hkMinFan = buf.readVarInt();
        String aiDiff = buf.readString(32);
        int actOrd = buf.readVarInt();
        ActionType aType = (actOrd >= 0 && actOrd < ActionType.values().length) ? ActionType.values()[actOrd] : null;
        int tile = buf.readVarInt();
        int tLen = buf.readVarInt();
        List<Integer> tiles = new ArrayList<Integer>(tLen);
        for (int i = 0; i < tLen; i++) {
            tiles.add(buf.readVarInt());
        }
        return new C2SMahjongActionPacket(pos, op, ruleId, hkMinFan, aiDiff, aType, tile, tiles);
    }
}
