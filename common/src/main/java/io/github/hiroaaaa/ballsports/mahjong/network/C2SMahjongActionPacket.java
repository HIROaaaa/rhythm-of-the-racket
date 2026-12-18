package io.github.hiroaaaa.ballsports.mahjong.network;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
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
    public static final int OP_INVITE_MAIDS = 7;
    public static final int OP_DISMISS_MAIDS = 8;
    public static final int OP_DECLARE_TENPAI = 9;
    public static final int OP_FORCE_END_ROUND = 10;
    public static final int OP_WAGER_CONFIRM = 11;
    public static final int OP_WAGER_FOLD = 12;
    public static final int OP_OPEN_WAGER_SCREEN = 13;
    public static final int OP_TOGGLE_AUTO_DISCARD = 14;

    private final BlockPos tablePos;
    private final int operation;
    private final String ruleId;
    private final int hkMinFan;
    private final String aiDifficulty;
    private final int dealerRuleOrdinal;
    private final boolean allowTenpaiChange;
    private final boolean sichuanExchangeTiles;
    private final boolean muteMaidVoice;
    private final boolean hideHandsFromSpectators;
    private final int aiActionSpeedPercent;
    private final boolean wageringEnabled;
    private final int scoreMultiplierPercent;
    private final boolean mcrEightFanMinimum;
    private final String loanItemId;
    private final int loanCount;
    private final ActionType actionType;
    private final int tile;
    private final List<Integer> tiles;

    private C2SMahjongActionPacket(BlockPos tablePos,
                                   int operation,
                                   String ruleId,
                                   int hkMinFan,
                                   String aiDifficulty,
                                   int dealerRuleOrdinal,
                                   boolean allowTenpaiChange,
                                   boolean sichuanExchangeTiles,
                                   boolean muteMaidVoice,
                                   boolean hideHandsFromSpectators,
                                   int aiActionSpeedPercent,
                                   boolean wageringEnabled,
                                   int scoreMultiplierPercent,
                                   boolean mcrEightFanMinimum,
                                   String loanItemId,
                                   int loanCount,
                                   ActionType actionType,
                                   int tile,
                                   List<Integer> tiles) {
        this.tablePos = tablePos;
        this.operation = operation;
        this.ruleId = ruleId == null ? "" : ruleId;
        this.hkMinFan = hkMinFan;
        this.aiDifficulty = aiDifficulty == null ? "" : aiDifficulty;
        this.dealerRuleOrdinal = dealerRuleOrdinal;
        this.allowTenpaiChange = allowTenpaiChange;
        this.sichuanExchangeTiles = sichuanExchangeTiles;
        this.muteMaidVoice = muteMaidVoice;
        this.hideHandsFromSpectators = hideHandsFromSpectators;
        this.aiActionSpeedPercent = MahjongRuleSettings.clampAiActionSpeedPercent(aiActionSpeedPercent);
        this.wageringEnabled = wageringEnabled;
        this.scoreMultiplierPercent = MahjongRuleSettings.normalizeScoreMultiplierPercent(scoreMultiplierPercent);
        this.mcrEightFanMinimum = mcrEightFanMinimum;
        this.loanItemId = loanItemId == null ? "" : loanItemId;
        this.loanCount = Math.max(0, loanCount);
        this.actionType = actionType;
        this.tile = tile;
        this.tiles = tiles == null
            ? Collections.<Integer>emptyList()
            : Collections.unmodifiableList(new ArrayList<Integer>(tiles));
    }

    private static C2SMahjongActionPacket simple(BlockPos tablePos, int op, ActionType actType, int tile, List<Integer> tiles) {
        return new C2SMahjongActionPacket(
            tablePos, op, "", 3, "", 1, true, true, true, false,
            MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT, false,
            MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT,
            MahjongRuleSettings.DEFAULT_MCR_EIGHT_FAN_MIN,
            "", 0, actType, tile, tiles);
    }

    public static C2SMahjongActionPacket sit(BlockPos tablePos) {
        return simple(tablePos, OP_SIT, null, -1, null);
    }

    public static C2SMahjongActionPacket leave(BlockPos tablePos) {
        return simple(tablePos, OP_LEAVE, null, -1, null);
    }

    public static C2SMahjongActionPacket setRule(BlockPos tablePos, String ruleId, int hkMinFan, String aiDifficulty) {
        return setRule(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            MahjongRuleSettings.DealerRule.WINNER_DEALER.ordinal(), true, true, true, false,
            MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT, false);
    }

    public static C2SMahjongActionPacket setRule(BlockPos tablePos,
                                                 String ruleId,
                                                 int hkMinFan,
                                                 String aiDifficulty,
                                                 int dealerRuleOrdinal,
                                                 boolean allowTenpaiChange,
                                                 boolean sichuanExchangeTiles) {
        return setRule(tablePos, ruleId, hkMinFan, aiDifficulty, dealerRuleOrdinal,
            allowTenpaiChange, sichuanExchangeTiles, true, false, MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT);
    }

    public static C2SMahjongActionPacket setRule(BlockPos tablePos,
                                                 String ruleId,
                                                 int hkMinFan,
                                                 String aiDifficulty,
                                                 int dealerRuleOrdinal,
                                                 boolean allowTenpaiChange,
                                                 boolean sichuanExchangeTiles,
                                                 boolean muteMaidVoice) {
        return setRule(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice, false,
            MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT);
    }

    public static C2SMahjongActionPacket setRule(BlockPos tablePos,
                                                 String ruleId,
                                                 int hkMinFan,
                                                 String aiDifficulty,
                                                 int dealerRuleOrdinal,
                                                 boolean allowTenpaiChange,
                                                 boolean sichuanExchangeTiles,
                                                 boolean muteMaidVoice,
                                                 boolean hideHandsFromSpectators) {
        return setRule(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice, hideHandsFromSpectators,
            MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT);
    }

    public static C2SMahjongActionPacket setRule(BlockPos tablePos,
                                                 String ruleId,
                                                 int hkMinFan,
                                                 String aiDifficulty,
                                                 int dealerRuleOrdinal,
                                                 boolean allowTenpaiChange,
                                                 boolean sichuanExchangeTiles,
                                                 boolean muteMaidVoice,
                                                 boolean hideHandsFromSpectators,
                                                 int aiActionSpeedPercent) {
        return setRule(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice, hideHandsFromSpectators,
            aiActionSpeedPercent, false);
    }

    public static C2SMahjongActionPacket setRule(BlockPos tablePos,
                                                 String ruleId,
                                                 int hkMinFan,
                                                 String aiDifficulty,
                                                 int dealerRuleOrdinal,
                                                 boolean allowTenpaiChange,
                                                 boolean sichuanExchangeTiles,
                                                 boolean muteMaidVoice,
                                                 boolean hideHandsFromSpectators,
                                                 int aiActionSpeedPercent,
                                                 boolean wageringEnabled) {
        return setRule(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice, hideHandsFromSpectators,
            aiActionSpeedPercent, wageringEnabled,
            MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT,
            MahjongRuleSettings.DEFAULT_MCR_EIGHT_FAN_MIN);
    }

    public static C2SMahjongActionPacket setRule(BlockPos tablePos,
                                                 String ruleId,
                                                 int hkMinFan,
                                                 String aiDifficulty,
                                                 int dealerRuleOrdinal,
                                                 boolean allowTenpaiChange,
                                                 boolean sichuanExchangeTiles,
                                                 boolean muteMaidVoice,
                                                 boolean hideHandsFromSpectators,
                                                 int aiActionSpeedPercent,
                                                 boolean wageringEnabled,
                                                 int scoreMultiplierPercent,
                                                 boolean mcrEightFanMinimum) {
        return new C2SMahjongActionPacket(
            tablePos, OP_SET_RULE, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice, hideHandsFromSpectators,
            aiActionSpeedPercent, wageringEnabled, scoreMultiplierPercent, mcrEightFanMinimum,
            "", 0, null, -1, null);
    }

    public static C2SMahjongActionPacket startGame(BlockPos tablePos) {
        return simple(tablePos, OP_START_GAME, null, -1, null);
    }

    public static C2SMahjongActionPacket restartGame(BlockPos tablePos) {
        return simple(tablePos, OP_RESTART_GAME, null, -1, null);
    }

    public static C2SMahjongActionPacket gameAction(BlockPos tablePos, PlayerAction action) {
        return simple(tablePos, OP_GAME_ACTION, action.getType(), action.getTile(), action.getTiles());
    }

    /**
     * 仅同步玩家当前瞄准/选中的手牌视觉槽位索引（-1 或 0..13），绝不传输牌面 ID。
     */
    public static C2SMahjongActionPacket hoverTile(BlockPos tablePos, int slotIndex) {
        return simple(tablePos, OP_HOVER_TILE, null, slotIndex, null);
    }

    public static C2SMahjongActionPacket inviteMaids(BlockPos tablePos) {
        return simple(tablePos, OP_INVITE_MAIDS, null, -1, null);
    }

    public static C2SMahjongActionPacket dismissMaids(BlockPos tablePos) {
        return simple(tablePos, OP_DISMISS_MAIDS, null, -1, null);
    }

    public static C2SMahjongActionPacket declareTenpai(BlockPos tablePos, int tileId) {
        return simple(tablePos, OP_DECLARE_TENPAI, null, tileId, null);
    }

    public static C2SMahjongActionPacket forceEndRound(BlockPos tablePos) {
        return simple(tablePos, OP_FORCE_END_ROUND, null, -1, null);
    }

    public static C2SMahjongActionPacket wagerConfirm(BlockPos tablePos) {
        return wagerConfirm(tablePos, "", 0);
    }

    public static C2SMahjongActionPacket wagerConfirm(BlockPos tablePos, String loanItemId, int loanCount) {
        return new C2SMahjongActionPacket(
            tablePos, OP_WAGER_CONFIRM, "", 3, "", 1, true, true, true, false,
            MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT, false,
            MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT,
            MahjongRuleSettings.DEFAULT_MCR_EIGHT_FAN_MIN,
            loanItemId, loanCount, null, -1, null);
    }

    public static C2SMahjongActionPacket wagerFold(BlockPos tablePos) {
        return simple(tablePos, OP_WAGER_FOLD, null, -1, null);
    }

    public static C2SMahjongActionPacket openWagerScreen(BlockPos tablePos) {
        return simple(tablePos, OP_OPEN_WAGER_SCREEN, null, -1, null);
    }

    public static C2SMahjongActionPacket toggleAutoDiscard(BlockPos tablePos) {
        return simple(tablePos, OP_TOGGLE_AUTO_DISCARD, null, -1, null);
    }

    public static final int OP_USE_SKILL = 15;
    public static final int OP_SELECT_SKILL = 16;

    public static C2SMahjongActionPacket useSkill(BlockPos pos, int slot, int seat, int index) {
        return simple(pos, OP_USE_SKILL, null, slot, java.util.Arrays.asList(seat, index));
    }

    public static C2SMahjongActionPacket selectSkill(BlockPos pos, int seat, int id) {
        return simple(pos, OP_SELECT_SKILL, null, seat, java.util.Collections.singletonList(id));
    }

    public int skillSlot() { return tile; }
    public List<Integer> skillArgs() { return tiles; }

    public int getHoverSlot() {
        return tile;
    }

    public int getDeclaredTenpaiTile() {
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

    public int getDealerRuleOrdinal() {
        return dealerRuleOrdinal;
    }

    public boolean isAllowTenpaiChange() {
        return allowTenpaiChange;
    }

    public boolean isSichuanExchangeTiles() {
        return sichuanExchangeTiles;
    }

    public boolean isMuteMaidVoice() {
        return muteMaidVoice;
    }

    public boolean isHideHandsFromSpectators() {
        return hideHandsFromSpectators;
    }

    public int getAiActionSpeedPercent() {
        return aiActionSpeedPercent;
    }

    public boolean isWageringEnabled() {
        return wageringEnabled;
    }

    public int getScoreMultiplierPercent() {
        return scoreMultiplierPercent;
    }

    public boolean isMcrEightFanMinimum() {
        return mcrEightFanMinimum;
    }

    public String getLoanItemId() {
        return loanItemId;
    }

    public int getLoanCount() {
        return loanCount;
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
        buf.writeVarInt(dealerRuleOrdinal);
        buf.writeBoolean(allowTenpaiChange);
        buf.writeBoolean(sichuanExchangeTiles);
        buf.writeBoolean(muteMaidVoice);
        buf.writeBoolean(hideHandsFromSpectators);
        buf.writeVarInt(aiActionSpeedPercent);
        buf.writeBoolean(wageringEnabled);
        buf.writeVarInt(scoreMultiplierPercent);
        buf.writeBoolean(mcrEightFanMinimum);
        buf.writeString(loanItemId, 128);
        buf.writeVarInt(loanCount);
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
        int dealerOrd = buf.readVarInt();
        boolean allowTenpaiChg = buf.readBoolean();
        boolean scExTiles = buf.readBoolean();
        boolean muteVoice = buf.readBoolean();
        boolean hideSpectators = buf.readBoolean();
        int aiSpeedPct = buf.readVarInt();
        boolean wageringOn = buf.readBoolean();
        int scoreMultPct = buf.readVarInt();
        boolean mcrEightFan = buf.readBoolean();
        String lItemId = buf.readString(128);
        int lCount = buf.readVarInt();
        int actOrd = buf.readVarInt();
        ActionType aType = (actOrd >= 0 && actOrd < ActionType.values().length) ? ActionType.values()[actOrd] : null;
        int tile = buf.readVarInt();
        int tLen = buf.readVarInt();
        if (tLen < 0 || tLen > 14) throw new IllegalArgumentException("Mahjong action length");
        List<Integer> tiles = new ArrayList<Integer>(tLen);
        for (int i = 0; i < tLen; i++) {
            tiles.add(buf.readVarInt());
        }
        return new C2SMahjongActionPacket(
            pos, op, ruleId, hkMinFan, aiDiff, dealerOrd, allowTenpaiChg, scExTiles, muteVoice,
            hideSpectators, aiSpeedPct, wageringOn, scoreMultPct, mcrEightFan, lItemId, lCount,
            aType, tile, tiles);
    }
}
