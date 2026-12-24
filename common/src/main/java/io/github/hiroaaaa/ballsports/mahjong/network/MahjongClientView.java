package io.github.hiroaaaa.ballsports.mahjong.network;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GameResult;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRule;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.Meld;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerHand;
import io.github.hiroaaaa.ballsports.mahjong.core.model.TileSuit;
import io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.MahjongWageringSession;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMode;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringSeatRole;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongMaidBridge;
import io.github.hiroaaaa.ballsports.mahjong.world.TableAnimState;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 客户端牌桌视图 DTO：
 * 严格按接收玩家座位裁剪，非本人且未到结算摊牌阶段时，他家暗牌与摸牌全部脱敏为 -1；
 * 仅在当前观察者本人存在合法和牌动作时，附带其本人的胡牌张与预估番数/役种概览。
 */
public final class MahjongClientView {
    public String waiting = "";

    public static final int NOTICE_NONE = 0;
    public static final int NOTICE_RIICHI = 1;
    public static final int NOTICE_DAMATEN = 2;
    public static final int NOTICE_TENPAI_FIRST = 3;
    public static final int NOTICE_WAIT_SWITCH = 5;

    public static final class MeldView {
        private final MeldType type;
        private final int targetSeat;
        private final List<Integer> tiles;

        private final int calledTile;

        public MeldView(MeldType type, int targetSeat, List<Integer> tiles, int calledTile) {
            this.calledTile = type == MeldType.AN_GANG ? -1 : calledTile;
            this.type = type;
            this.targetSeat = targetSeat;
            this.tiles = Collections.unmodifiableList(new ArrayList<Integer>(tiles));
        }

        public int getCalledTile() { return calledTile; }

        public MeldType getType() {
            return type;
        }

        public int getTargetSeat() {
            return targetSeat;
        }

        public List<Integer> getTiles() {
            return tiles;
        }
    }

    private final BlockPos tablePos;
    private final String ruleId;
    private final int hkMinFan;
    private final String aiDifficulty;
    private final int dealerRuleOrdinal;
    private final boolean allowTenpaiChange;
    private final boolean sichuanExchangeTiles;
    private final boolean muteMaidVoice;
    private final boolean hideHandsFromSpectators;
    private final int aiActionSpeedPercent;
    private final boolean maidCompatAvailable;
    private final int viewerSeat;
    private final GamePhase phase;
    private final int currentSeat;
    private final int dealerSeat;
    private final int prevalentWind;
    private final int remainingWallTiles;
    private final int pot;
    private final int honba;
    private final int lastDiscardSeat;
    private final int lastDiscardTile;
    private final List<Integer> doraIndicators;

    private final boolean[] seatOccupied;
    private final boolean[] seatIsHuman;
    private final String[] seatNames;
    private final int[] scores;
    private final boolean[] riichiFlags;
    private final boolean[] tenpaiLockedFlags;
    private final boolean[] seatTenpai;
    private final boolean[] wonFlags;
    private final int[] lackSuitOrdinals;
    private final int[] closedCounts;
    private final boolean[] hasDrawnTile;
    private final int[] drawnTiles;
    private final int[] flowerCounts;
    private final int[] riichiDiscardIndices;
    private final int[] hoveredHandIndices;
    private final List<List<Integer>> closedTiles;
    private final List<List<Integer>> rivers;
    private final List<List<MeldView>> melds;
    private final MahjongTableLayout.MeldLayoutResult[] layouts = new MahjongTableLayout.MeldLayoutResult[4];
    private final List<PlayerAction> legalActions;

    private final int legalHuTile;
    private final int legalHuFan;
    private final boolean legalHuTsumo;
    private final List<String> legalHuYaku;

    private final String resultReason;
    private final List<GameResult.WinRecord> winRecords;
    private final int[] scoreDeltas;
    private final List<String> settlementLogs;

    private final TableAnimState animState;
    private final int animElapsedTicks;
    private final int animDurationTicks;
    private final int dice1;
    private final int dice2;
    private final int animTriggerSeat;
    private final int actionEventSeq;
    private final int lastEventTypeOrdinal;
    private final int publicNoticeSeq;
    private final int publicNoticeKind;
    private final int publicNoticeSeat;
    private final int privateNoticeSeq;
    private final int privateNoticeKind;
    private final List<MahjongVfxCatalog.VfxEvent> recentVfxEvents;
    private final boolean wageringEnabled;
    private final boolean wageringMatchActive;
    private final int wageringModeOrdinal;
    private final int wageringHandNumber;
    private final int wageringTargetHands;
    private final boolean wageringWindowActive;
    private final int wageringCountdownTicks;
    private final String wageringBenchmarkItemId;
    private final int wageringBenchmarkCount;
    private final int[] wageringSeatRoles;
    private final boolean[] wageringSeatConfirmed;
    private final List<WageringItemEntry> wageringPotSummary;
    private final String wageringStatusBanner;
    private final int scoreMultiplierPercent;
    private final boolean mcrEightFanMinimum;
    private final List<WageringItemEntry> viewerLoanDebts;
    private final boolean viewerAutoDiscard;
    private final boolean viewerAutoDiscardEligible;
    private final long clientReceiveTimeMs;

    public MahjongClientView(BlockPos tablePos,
                             String ruleId,
                             int hkMinFan,
                             String aiDifficulty,
                             int viewerSeat,
                             GamePhase phase,
                             int currentSeat,
                             int dealerSeat,
                             int prevalentWind,
                             int remainingWallTiles,
                             int pot,
                             int honba,
                             int lastDiscardSeat,
                             int lastDiscardTile,
                             List<Integer> doraIndicators,
                             boolean[] seatOccupied,
                             boolean[] seatIsHuman,
                             String[] seatNames,
                             int[] scores,
                             boolean[] riichiFlags,
                             boolean[] seatTenpai,
                             boolean[] wonFlags,
                             int[] lackSuitOrdinals,
                             int[] closedCounts,
                             boolean[] hasDrawnTile,
                             int[] drawnTiles,
                             int[] flowerCounts,
                             int[] riichiDiscardIndices,
                             int[] hoveredHandIndices,
                             List<List<Integer>> closedTiles,
                             List<List<Integer>> rivers,
                             List<List<MeldView>> melds,
                             List<PlayerAction> legalActions,
                             int legalHuTile,
                             int legalHuFan,
                             boolean legalHuTsumo,
                             List<String> legalHuYaku,
                             String resultReason,
                             List<GameResult.WinRecord> winRecords,
                             int[] scoreDeltas,
                             List<String> settlementLogs,
                             TableAnimState animState,
                             int animElapsedTicks,
                             int animDurationTicks,
                             int dice1,
                             int dice2,
                             int animTriggerSeat,
                             int actionEventSeq,
                             int lastEventTypeOrdinal,
                             int publicNoticeSeq,
                             int publicNoticeKind,
                             int publicNoticeSeat,
                             int privateNoticeSeq,
                             int privateNoticeKind) {
        this(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            MahjongRuleSettings.DealerRule.WINNER_DEALER.ordinal(), true, true, true, false, false,
            viewerSeat, phase, currentSeat, dealerSeat, prevalentWind, remainingWallTiles, pot, honba,
            lastDiscardSeat, lastDiscardTile, doraIndicators,
            seatOccupied, seatIsHuman, seatNames, scores, riichiFlags, riichiFlags, seatTenpai, wonFlags,
            lackSuitOrdinals, closedCounts, hasDrawnTile, drawnTiles, flowerCounts,
            riichiDiscardIndices, hoveredHandIndices, closedTiles, rivers, melds, legalActions,
            legalHuTile, legalHuFan, legalHuTsumo, legalHuYaku,
            resultReason, winRecords, scoreDeltas, settlementLogs,
            animState, animElapsedTicks, animDurationTicks, dice1, dice2,
            animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            Collections.<MahjongVfxCatalog.VfxEvent>emptyList()
        );
    }

    public MahjongClientView(BlockPos tablePos,
                             String ruleId,
                             int hkMinFan,
                             String aiDifficulty,
                             int dealerRuleOrdinal,
                             boolean allowTenpaiChange,
                             boolean sichuanExchangeTiles,
                             boolean maidCompatAvailable,
                             int viewerSeat,
                             GamePhase phase,
                             int currentSeat,
                             int dealerSeat,
                             int prevalentWind,
                             int remainingWallTiles,
                             int pot,
                             int honba,
                             int lastDiscardSeat,
                             int lastDiscardTile,
                             List<Integer> doraIndicators,
                             boolean[] seatOccupied,
                             boolean[] seatIsHuman,
                             String[] seatNames,
                             int[] scores,
                             boolean[] riichiFlags,
                             boolean[] seatTenpai,
                             boolean[] wonFlags,
                             int[] lackSuitOrdinals,
                             int[] closedCounts,
                             boolean[] hasDrawnTile,
                             int[] drawnTiles,
                             int[] flowerCounts,
                             int[] riichiDiscardIndices,
                             int[] hoveredHandIndices,
                             List<List<Integer>> closedTiles,
                             List<List<Integer>> rivers,
                             List<List<MeldView>> melds,
                             List<PlayerAction> legalActions,
                             int legalHuTile,
                             int legalHuFan,
                             boolean legalHuTsumo,
                             List<String> legalHuYaku,
                             String resultReason,
                             List<GameResult.WinRecord> winRecords,
                             int[] scoreDeltas,
                             List<String> settlementLogs,
                             TableAnimState animState,
                             int animElapsedTicks,
                             int animDurationTicks,
                             int dice1,
                             int dice2,
                             int animTriggerSeat,
                             int actionEventSeq,
                             int lastEventTypeOrdinal,
                             int publicNoticeSeq,
                             int publicNoticeKind,
                             int publicNoticeSeat,
                             int privateNoticeSeq,
                             int privateNoticeKind) {
        this(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, true, false, maidCompatAvailable,
            viewerSeat, phase, currentSeat, dealerSeat, prevalentWind, remainingWallTiles, pot, honba,
            lastDiscardSeat, lastDiscardTile, doraIndicators,
            seatOccupied, seatIsHuman, seatNames, scores, riichiFlags, riichiFlags, seatTenpai, wonFlags,
            lackSuitOrdinals, closedCounts, hasDrawnTile, drawnTiles, flowerCounts,
            riichiDiscardIndices, hoveredHandIndices, closedTiles, rivers, melds, legalActions,
            legalHuTile, legalHuFan, legalHuTsumo, legalHuYaku,
            resultReason, winRecords, scoreDeltas, settlementLogs,
            animState, animElapsedTicks, animDurationTicks, dice1, dice2,
            animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            Collections.<MahjongVfxCatalog.VfxEvent>emptyList()
        );
    }

    public MahjongClientView(BlockPos tablePos,
                             String ruleId,
                             int hkMinFan,
                             String aiDifficulty,
                             int dealerRuleOrdinal,
                             boolean allowTenpaiChange,
                             boolean sichuanExchangeTiles,
                             boolean muteMaidVoice,
                             boolean maidCompatAvailable,
                             int viewerSeat,
                             GamePhase phase,
                             int currentSeat,
                             int dealerSeat,
                             int prevalentWind,
                             int remainingWallTiles,
                             int pot,
                             int honba,
                             int lastDiscardSeat,
                             int lastDiscardTile,
                             List<Integer> doraIndicators,
                             boolean[] seatOccupied,
                             boolean[] seatIsHuman,
                             String[] seatNames,
                             int[] scores,
                             boolean[] riichiFlags,
                             boolean[] tenpaiLockedFlags,
                             boolean[] seatTenpai,
                             boolean[] wonFlags,
                             int[] lackSuitOrdinals,
                             int[] closedCounts,
                             boolean[] hasDrawnTile,
                             int[] drawnTiles,
                             int[] flowerCounts,
                             int[] riichiDiscardIndices,
                             int[] hoveredHandIndices,
                             List<List<Integer>> closedTiles,
                             List<List<Integer>> rivers,
                             List<List<MeldView>> melds,
                             List<PlayerAction> legalActions,
                             int legalHuTile,
                             int legalHuFan,
                             boolean legalHuTsumo,
                             List<String> legalHuYaku,
                             String resultReason,
                             List<GameResult.WinRecord> winRecords,
                             int[] scoreDeltas,
                             List<String> settlementLogs,
                             TableAnimState animState,
                             int animElapsedTicks,
                             int animDurationTicks,
                             int dice1,
                             int dice2,
                             int animTriggerSeat,
                             int actionEventSeq,
                             int lastEventTypeOrdinal,
                             int publicNoticeSeq,
                             int publicNoticeKind,
                             int publicNoticeSeat,
                             int privateNoticeSeq,
                             int privateNoticeKind) {
        this(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice,
            false, MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT, maidCompatAvailable,
            viewerSeat, phase, currentSeat, dealerSeat, prevalentWind, remainingWallTiles, pot, honba,
            lastDiscardSeat, lastDiscardTile, doraIndicators,
            seatOccupied, seatIsHuman, seatNames, scores, riichiFlags, tenpaiLockedFlags, seatTenpai, wonFlags,
            lackSuitOrdinals, closedCounts, hasDrawnTile, drawnTiles, flowerCounts,
            riichiDiscardIndices, hoveredHandIndices, closedTiles, rivers, melds, legalActions,
            legalHuTile, legalHuFan, legalHuTsumo, legalHuYaku,
            resultReason, winRecords, scoreDeltas, settlementLogs,
            animState, animElapsedTicks, animDurationTicks, dice1, dice2,
            animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            Collections.<MahjongVfxCatalog.VfxEvent>emptyList()
        );
    }

    public MahjongClientView(BlockPos tablePos,
                             String ruleId,
                             int hkMinFan,
                             String aiDifficulty,
                             int dealerRuleOrdinal,
                             boolean allowTenpaiChange,
                             boolean sichuanExchangeTiles,
                             boolean muteMaidVoice,
                             boolean maidCompatAvailable,
                             int viewerSeat,
                             GamePhase phase,
                             int currentSeat,
                             int dealerSeat,
                             int prevalentWind,
                             int remainingWallTiles,
                             int pot,
                             int honba,
                             int lastDiscardSeat,
                             int lastDiscardTile,
                             List<Integer> doraIndicators,
                             boolean[] seatOccupied,
                             boolean[] seatIsHuman,
                             String[] seatNames,
                             int[] scores,
                             boolean[] riichiFlags,
                             boolean[] tenpaiLockedFlags,
                             boolean[] seatTenpai,
                             boolean[] wonFlags,
                             int[] lackSuitOrdinals,
                             int[] closedCounts,
                             boolean[] hasDrawnTile,
                             int[] drawnTiles,
                             int[] flowerCounts,
                             int[] riichiDiscardIndices,
                             int[] hoveredHandIndices,
                             List<List<Integer>> closedTiles,
                             List<List<Integer>> rivers,
                             List<List<MeldView>> melds,
                             List<PlayerAction> legalActions,
                             int legalHuTile,
                             int legalHuFan,
                             boolean legalHuTsumo,
                             List<String> legalHuYaku,
                             String resultReason,
                             List<GameResult.WinRecord> winRecords,
                             int[] scoreDeltas,
                             List<String> settlementLogs,
                             TableAnimState animState,
                             int animElapsedTicks,
                             int animDurationTicks,
                             int dice1,
                             int dice2,
                             int animTriggerSeat,
                             int actionEventSeq,
                             int lastEventTypeOrdinal,
                             int publicNoticeSeq,
                             int publicNoticeKind,
                             int publicNoticeSeat,
                             int privateNoticeSeq,
                             int privateNoticeKind,
                             List<MahjongVfxCatalog.VfxEvent> recentVfxEvents) {
        this(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice,
            false, MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT, maidCompatAvailable,
            viewerSeat, phase, currentSeat, dealerSeat, prevalentWind, remainingWallTiles, pot, honba,
            lastDiscardSeat, lastDiscardTile, doraIndicators,
            seatOccupied, seatIsHuman, seatNames, scores, riichiFlags, tenpaiLockedFlags, seatTenpai, wonFlags,
            lackSuitOrdinals, closedCounts, hasDrawnTile, drawnTiles, flowerCounts,
            riichiDiscardIndices, hoveredHandIndices, closedTiles, rivers, melds, legalActions,
            legalHuTile, legalHuFan, legalHuTsumo, legalHuYaku,
            resultReason, winRecords, scoreDeltas, settlementLogs,
            animState, animElapsedTicks, animDurationTicks, dice1, dice2,
            animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            recentVfxEvents
        );
    }

    public MahjongClientView(BlockPos tablePos,
                             String ruleId,
                             int hkMinFan,
                             String aiDifficulty,
                             int dealerRuleOrdinal,
                             boolean allowTenpaiChange,
                             boolean sichuanExchangeTiles,
                             boolean muteMaidVoice,
                             boolean hideHandsFromSpectators,
                             boolean maidCompatAvailable,
                             int viewerSeat,
                             GamePhase phase,
                             int currentSeat,
                             int dealerSeat,
                             int prevalentWind,
                             int remainingWallTiles,
                             int pot,
                             int honba,
                             int lastDiscardSeat,
                             int lastDiscardTile,
                             List<Integer> doraIndicators,
                             boolean[] seatOccupied,
                             boolean[] seatIsHuman,
                             String[] seatNames,
                             int[] scores,
                             boolean[] riichiFlags,
                             boolean[] tenpaiLockedFlags,
                             boolean[] seatTenpai,
                             boolean[] wonFlags,
                             int[] lackSuitOrdinals,
                             int[] closedCounts,
                             boolean[] hasDrawnTile,
                             int[] drawnTiles,
                             int[] flowerCounts,
                             int[] riichiDiscardIndices,
                             int[] hoveredHandIndices,
                             List<List<Integer>> closedTiles,
                             List<List<Integer>> rivers,
                             List<List<MeldView>> melds,
                             List<PlayerAction> legalActions,
                             int legalHuTile,
                             int legalHuFan,
                             boolean legalHuTsumo,
                             List<String> legalHuYaku,
                             String resultReason,
                             List<GameResult.WinRecord> winRecords,
                             int[] scoreDeltas,
                             List<String> settlementLogs,
                             TableAnimState animState,
                             int animElapsedTicks,
                             int animDurationTicks,
                             int dice1,
                             int dice2,
                             int animTriggerSeat,
                             int actionEventSeq,
                             int lastEventTypeOrdinal,
                             int publicNoticeSeq,
                             int publicNoticeKind,
                             int publicNoticeSeat,
                             int privateNoticeSeq,
                             int privateNoticeKind,
                             List<MahjongVfxCatalog.VfxEvent> recentVfxEvents) {
        this(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice,
            hideHandsFromSpectators, MahjongRuleSettings.DEFAULT_AI_ACTION_SPEED_PERCENT, maidCompatAvailable,
            viewerSeat, phase, currentSeat, dealerSeat, prevalentWind, remainingWallTiles, pot, honba,
            lastDiscardSeat, lastDiscardTile, doraIndicators,
            seatOccupied, seatIsHuman, seatNames, scores, riichiFlags, tenpaiLockedFlags, seatTenpai, wonFlags,
            lackSuitOrdinals, closedCounts, hasDrawnTile, drawnTiles, flowerCounts,
            riichiDiscardIndices, hoveredHandIndices, closedTiles, rivers, melds, legalActions,
            legalHuTile, legalHuFan, legalHuTsumo, legalHuYaku,
            resultReason, winRecords, scoreDeltas, settlementLogs,
            animState, animElapsedTicks, animDurationTicks, dice1, dice2,
            animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            recentVfxEvents
        );
    }

    public MahjongClientView(BlockPos tablePos,
                             String ruleId,
                             int hkMinFan,
                             String aiDifficulty,
                             int dealerRuleOrdinal,
                             boolean allowTenpaiChange,
                             boolean sichuanExchangeTiles,
                             boolean muteMaidVoice,
                             boolean hideHandsFromSpectators,
                             int aiActionSpeedPercent,
                             boolean maidCompatAvailable,
                             int viewerSeat,
                             GamePhase phase,
                             int currentSeat,
                             int dealerSeat,
                             int prevalentWind,
                             int remainingWallTiles,
                             int pot,
                             int honba,
                             int lastDiscardSeat,
                             int lastDiscardTile,
                             List<Integer> doraIndicators,
                             boolean[] seatOccupied,
                             boolean[] seatIsHuman,
                             String[] seatNames,
                             int[] scores,
                             boolean[] riichiFlags,
                             boolean[] tenpaiLockedFlags,
                             boolean[] seatTenpai,
                             boolean[] wonFlags,
                             int[] lackSuitOrdinals,
                             int[] closedCounts,
                             boolean[] hasDrawnTile,
                             int[] drawnTiles,
                             int[] flowerCounts,
                             int[] riichiDiscardIndices,
                             int[] hoveredHandIndices,
                             List<List<Integer>> closedTiles,
                             List<List<Integer>> rivers,
                             List<List<MeldView>> melds,
                             List<PlayerAction> legalActions,
                             int legalHuTile,
                             int legalHuFan,
                             boolean legalHuTsumo,
                             List<String> legalHuYaku,
                             String resultReason,
                             List<GameResult.WinRecord> winRecords,
                             int[] scoreDeltas,
                             List<String> settlementLogs,
                             TableAnimState animState,
                             int animElapsedTicks,
                             int animDurationTicks,
                             int dice1,
                             int dice2,
                             int animTriggerSeat,
                             int actionEventSeq,
                             int lastEventTypeOrdinal,
                             int publicNoticeSeq,
                             int publicNoticeKind,
                             int publicNoticeSeat,
                             int privateNoticeSeq,
                             int privateNoticeKind,
                             List<MahjongVfxCatalog.VfxEvent> recentVfxEvents) {
        this(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice,
            hideHandsFromSpectators, aiActionSpeedPercent, maidCompatAvailable,
            viewerSeat, phase, currentSeat, dealerSeat, prevalentWind, remainingWallTiles, pot, honba,
            lastDiscardSeat, lastDiscardTile, doraIndicators,
            seatOccupied, seatIsHuman, seatNames, scores, riichiFlags, tenpaiLockedFlags, seatTenpai, wonFlags,
            lackSuitOrdinals, closedCounts, hasDrawnTile, drawnTiles, flowerCounts,
            riichiDiscardIndices, hoveredHandIndices, closedTiles, rivers, melds, legalActions,
            legalHuTile, legalHuFan, legalHuTsumo, legalHuYaku,
            resultReason, winRecords, scoreDeltas, settlementLogs,
            animState, animElapsedTicks, animDurationTicks, dice1, dice2,
            animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            recentVfxEvents,
            false, false, WageringMode.NONE.ordinal(), 0, MahjongWageringSession.DEFAULT_TARGET_HANDS,
            false, 0, "", 0, new int[4], new boolean[4], Collections.<WageringItemEntry>emptyList(), "",
            MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT, MahjongRuleSettings.DEFAULT_MCR_EIGHT_FAN_MIN,
            Collections.<WageringItemEntry>emptyList()
        );
    }

    public MahjongClientView(BlockPos tablePos,
                             String ruleId,
                             int hkMinFan,
                             String aiDifficulty,
                             int dealerRuleOrdinal,
                             boolean allowTenpaiChange,
                             boolean sichuanExchangeTiles,
                             boolean muteMaidVoice,
                             boolean hideHandsFromSpectators,
                             int aiActionSpeedPercent,
                             boolean maidCompatAvailable,
                             int viewerSeat,
                             GamePhase phase,
                             int currentSeat,
                             int dealerSeat,
                             int prevalentWind,
                             int remainingWallTiles,
                             int pot,
                             int honba,
                             int lastDiscardSeat,
                             int lastDiscardTile,
                             List<Integer> doraIndicators,
                             boolean[] seatOccupied,
                             boolean[] seatIsHuman,
                             String[] seatNames,
                             int[] scores,
                             boolean[] riichiFlags,
                             boolean[] tenpaiLockedFlags,
                             boolean[] seatTenpai,
                             boolean[] wonFlags,
                             int[] lackSuitOrdinals,
                             int[] closedCounts,
                             boolean[] hasDrawnTile,
                             int[] drawnTiles,
                             int[] flowerCounts,
                             int[] riichiDiscardIndices,
                             int[] hoveredHandIndices,
                             List<List<Integer>> closedTiles,
                             List<List<Integer>> rivers,
                             List<List<MeldView>> melds,
                             List<PlayerAction> legalActions,
                             int legalHuTile,
                             int legalHuFan,
                             boolean legalHuTsumo,
                             List<String> legalHuYaku,
                             String resultReason,
                             List<GameResult.WinRecord> winRecords,
                             int[] scoreDeltas,
                             List<String> settlementLogs,
                             TableAnimState animState,
                             int animElapsedTicks,
                             int animDurationTicks,
                             int dice1,
                             int dice2,
                             int animTriggerSeat,
                             int actionEventSeq,
                             int lastEventTypeOrdinal,
                             int publicNoticeSeq,
                             int publicNoticeKind,
                             int publicNoticeSeat,
                             int privateNoticeSeq,
                             int privateNoticeKind,
                             List<MahjongVfxCatalog.VfxEvent> recentVfxEvents,
                             boolean wageringEnabled,
                             boolean wageringMatchActive,
                             int wageringModeOrdinal,
                             int wageringHandNumber,
                             int wageringTargetHands,
                             boolean wageringWindowActive,
                             int wageringCountdownTicks,
                             String wageringBenchmarkItemId,
                             int wageringBenchmarkCount,
                             int[] wageringSeatRoles,
                             boolean[] wageringSeatConfirmed,
                             List<WageringItemEntry> wageringPotSummary,
                             String wageringStatusBanner) {
        this(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice,
            hideHandsFromSpectators, aiActionSpeedPercent, maidCompatAvailable,
            viewerSeat, phase, currentSeat, dealerSeat, prevalentWind, remainingWallTiles, pot, honba,
            lastDiscardSeat, lastDiscardTile, doraIndicators,
            seatOccupied, seatIsHuman, seatNames, scores, riichiFlags, tenpaiLockedFlags, seatTenpai, wonFlags,
            lackSuitOrdinals, closedCounts, hasDrawnTile, drawnTiles, flowerCounts,
            riichiDiscardIndices, hoveredHandIndices, closedTiles, rivers, melds, legalActions,
            legalHuTile, legalHuFan, legalHuTsumo, legalHuYaku,
            resultReason, winRecords, scoreDeltas, settlementLogs,
            animState, animElapsedTicks, animDurationTicks, dice1, dice2,
            animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            recentVfxEvents,
            wageringEnabled, wageringMatchActive, wageringModeOrdinal, wageringHandNumber, wageringTargetHands,
            wageringWindowActive, wageringCountdownTicks, wageringBenchmarkItemId, wageringBenchmarkCount,
            wageringSeatRoles, wageringSeatConfirmed, wageringPotSummary, wageringStatusBanner,
            MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT, MahjongRuleSettings.DEFAULT_MCR_EIGHT_FAN_MIN,
            Collections.<WageringItemEntry>emptyList()
        );
    }

    public MahjongClientView(BlockPos tablePos,
                             String ruleId,
                             int hkMinFan,
                             String aiDifficulty,
                             int dealerRuleOrdinal,
                             boolean allowTenpaiChange,
                             boolean sichuanExchangeTiles,
                             boolean muteMaidVoice,
                             boolean hideHandsFromSpectators,
                             int aiActionSpeedPercent,
                             boolean maidCompatAvailable,
                             int viewerSeat,
                             GamePhase phase,
                             int currentSeat,
                             int dealerSeat,
                             int prevalentWind,
                             int remainingWallTiles,
                             int pot,
                             int honba,
                             int lastDiscardSeat,
                             int lastDiscardTile,
                             List<Integer> doraIndicators,
                             boolean[] seatOccupied,
                             boolean[] seatIsHuman,
                             String[] seatNames,
                             int[] scores,
                             boolean[] riichiFlags,
                             boolean[] tenpaiLockedFlags,
                             boolean[] seatTenpai,
                             boolean[] wonFlags,
                             int[] lackSuitOrdinals,
                             int[] closedCounts,
                             boolean[] hasDrawnTile,
                             int[] drawnTiles,
                             int[] flowerCounts,
                             int[] riichiDiscardIndices,
                             int[] hoveredHandIndices,
                             List<List<Integer>> closedTiles,
                             List<List<Integer>> rivers,
                             List<List<MeldView>> melds,
                             List<PlayerAction> legalActions,
                             int legalHuTile,
                             int legalHuFan,
                             boolean legalHuTsumo,
                             List<String> legalHuYaku,
                             String resultReason,
                             List<GameResult.WinRecord> winRecords,
                             int[] scoreDeltas,
                             List<String> settlementLogs,
                             TableAnimState animState,
                             int animElapsedTicks,
                             int animDurationTicks,
                             int dice1,
                             int dice2,
                             int animTriggerSeat,
                             int actionEventSeq,
                             int lastEventTypeOrdinal,
                             int publicNoticeSeq,
                             int publicNoticeKind,
                             int publicNoticeSeat,
                             int privateNoticeSeq,
                             int privateNoticeKind,
                             List<MahjongVfxCatalog.VfxEvent> recentVfxEvents,
                             boolean wageringEnabled,
                             boolean wageringMatchActive,
                             int wageringModeOrdinal,
                             int wageringHandNumber,
                             int wageringTargetHands,
                             boolean wageringWindowActive,
                             int wageringCountdownTicks,
                             String wageringBenchmarkItemId,
                             int wageringBenchmarkCount,
                             int[] wageringSeatRoles,
                             boolean[] wageringSeatConfirmed,
                             List<WageringItemEntry> wageringPotSummary,
                             String wageringStatusBanner,
                             int scoreMultiplierPercent,
                             boolean mcrEightFanMinimum,
                             List<WageringItemEntry> viewerLoanDebts) {
        this(
            tablePos, ruleId, hkMinFan, aiDifficulty,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice,
            hideHandsFromSpectators, aiActionSpeedPercent, maidCompatAvailable,
            viewerSeat, phase, currentSeat, dealerSeat, prevalentWind, remainingWallTiles, pot, honba,
            lastDiscardSeat, lastDiscardTile, doraIndicators,
            seatOccupied, seatIsHuman, seatNames, scores, riichiFlags, tenpaiLockedFlags, seatTenpai, wonFlags,
            lackSuitOrdinals, closedCounts, hasDrawnTile, drawnTiles, flowerCounts,
            riichiDiscardIndices, hoveredHandIndices, closedTiles, rivers, melds, legalActions,
            legalHuTile, legalHuFan, legalHuTsumo, legalHuYaku,
            resultReason, winRecords, scoreDeltas, settlementLogs,
            animState, animElapsedTicks, animDurationTicks, dice1, dice2,
            animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            recentVfxEvents,
            wageringEnabled, wageringMatchActive, wageringModeOrdinal, wageringHandNumber, wageringTargetHands,
            wageringWindowActive, wageringCountdownTicks, wageringBenchmarkItemId, wageringBenchmarkCount,
            wageringSeatRoles, wageringSeatConfirmed, wageringPotSummary, wageringStatusBanner,
            scoreMultiplierPercent, mcrEightFanMinimum, viewerLoanDebts, false, false
        );
    }

    public MahjongClientView(BlockPos tablePos,
                             String ruleId,
                             int hkMinFan,
                             String aiDifficulty,
                             int dealerRuleOrdinal,
                             boolean allowTenpaiChange,
                             boolean sichuanExchangeTiles,
                             boolean muteMaidVoice,
                             boolean hideHandsFromSpectators,
                             int aiActionSpeedPercent,
                             boolean maidCompatAvailable,
                             int viewerSeat,
                             GamePhase phase,
                             int currentSeat,
                             int dealerSeat,
                             int prevalentWind,
                             int remainingWallTiles,
                             int pot,
                             int honba,
                             int lastDiscardSeat,
                             int lastDiscardTile,
                             List<Integer> doraIndicators,
                             boolean[] seatOccupied,
                             boolean[] seatIsHuman,
                             String[] seatNames,
                             int[] scores,
                             boolean[] riichiFlags,
                             boolean[] tenpaiLockedFlags,
                             boolean[] seatTenpai,
                             boolean[] wonFlags,
                             int[] lackSuitOrdinals,
                             int[] closedCounts,
                             boolean[] hasDrawnTile,
                             int[] drawnTiles,
                             int[] flowerCounts,
                             int[] riichiDiscardIndices,
                             int[] hoveredHandIndices,
                             List<List<Integer>> closedTiles,
                             List<List<Integer>> rivers,
                             List<List<MeldView>> melds,
                             List<PlayerAction> legalActions,
                             int legalHuTile,
                             int legalHuFan,
                             boolean legalHuTsumo,
                             List<String> legalHuYaku,
                             String resultReason,
                             List<GameResult.WinRecord> winRecords,
                             int[] scoreDeltas,
                             List<String> settlementLogs,
                             TableAnimState animState,
                             int animElapsedTicks,
                             int animDurationTicks,
                             int dice1,
                             int dice2,
                             int animTriggerSeat,
                             int actionEventSeq,
                             int lastEventTypeOrdinal,
                             int publicNoticeSeq,
                             int publicNoticeKind,
                             int publicNoticeSeat,
                             int privateNoticeSeq,
                             int privateNoticeKind,
                             List<MahjongVfxCatalog.VfxEvent> recentVfxEvents,
                             boolean wageringEnabled,
                             boolean wageringMatchActive,
                             int wageringModeOrdinal,
                             int wageringHandNumber,
                             int wageringTargetHands,
                             boolean wageringWindowActive,
                             int wageringCountdownTicks,
                             String wageringBenchmarkItemId,
                             int wageringBenchmarkCount,
                             int[] wageringSeatRoles,
                             boolean[] wageringSeatConfirmed,
                             List<WageringItemEntry> wageringPotSummary,
                             String wageringStatusBanner,
                             int scoreMultiplierPercent,
                             boolean mcrEightFanMinimum,
                             List<WageringItemEntry> viewerLoanDebts,
                             boolean viewerAutoDiscard,
                             boolean viewerAutoDiscardEligible) {
        this.tablePos = tablePos;
        this.ruleId = ruleId;
        this.hkMinFan = hkMinFan;
        this.aiDifficulty = aiDifficulty;
        this.dealerRuleOrdinal = dealerRuleOrdinal;
        this.allowTenpaiChange = allowTenpaiChange;
        this.sichuanExchangeTiles = sichuanExchangeTiles;
        this.muteMaidVoice = muteMaidVoice;
        this.hideHandsFromSpectators = hideHandsFromSpectators;
        this.aiActionSpeedPercent = MahjongRuleSettings.clampAiActionSpeedPercent(aiActionSpeedPercent);
        this.maidCompatAvailable = maidCompatAvailable;
        this.viewerSeat = viewerSeat;
        this.phase = phase;
        this.currentSeat = currentSeat;
        this.dealerSeat = dealerSeat;
        this.prevalentWind = prevalentWind;
        this.remainingWallTiles = remainingWallTiles;
        this.pot = pot;
        this.honba = honba;
        this.lastDiscardSeat = lastDiscardSeat;
        this.lastDiscardTile = lastDiscardTile;
        this.doraIndicators = Collections.unmodifiableList(new ArrayList<Integer>(doraIndicators));
        this.seatOccupied = Arrays.copyOf(seatOccupied, 4);
        this.seatIsHuman = Arrays.copyOf(seatIsHuman, 4);
        this.seatNames = Arrays.copyOf(seatNames, 4);
        this.scores = Arrays.copyOf(scores, 4);
        this.riichiFlags = Arrays.copyOf(riichiFlags, 4);
        this.tenpaiLockedFlags = tenpaiLockedFlags == null
            ? Arrays.copyOf(riichiFlags, 4)
            : Arrays.copyOf(tenpaiLockedFlags, 4);
        this.seatTenpai = seatTenpai == null ? Arrays.copyOf(riichiFlags, 4) : Arrays.copyOf(seatTenpai, 4);
        this.wonFlags = Arrays.copyOf(wonFlags, 4);
        this.lackSuitOrdinals = Arrays.copyOf(lackSuitOrdinals, 4);
        this.closedCounts = Arrays.copyOf(closedCounts, 4);
        this.hasDrawnTile = Arrays.copyOf(hasDrawnTile, 4);
        this.drawnTiles = Arrays.copyOf(drawnTiles, 4);
        this.flowerCounts = Arrays.copyOf(flowerCounts, 4);
        this.riichiDiscardIndices = riichiDiscardIndices == null
            ? new int[]{-1, -1, -1, -1}
            : Arrays.copyOf(riichiDiscardIndices, 4);
        this.hoveredHandIndices = hoveredHandIndices == null
            ? new int[]{-1, -1, -1, -1}
            : Arrays.copyOf(hoveredHandIndices, 4);
        this.closedTiles = closedTiles;
        this.rivers = rivers;
        this.melds = melds;
        this.legalActions = Collections.unmodifiableList(new ArrayList<PlayerAction>(legalActions));
        this.legalHuTile = legalHuTile;
        this.legalHuFan = legalHuFan;
        this.legalHuTsumo = legalHuTsumo;
        this.legalHuYaku = legalHuYaku == null
            ? Collections.<String>emptyList()
            : Collections.unmodifiableList(new ArrayList<String>(legalHuYaku));
        this.resultReason = resultReason == null ? "" : resultReason;
        this.winRecords = winRecords == null
            ? Collections.<GameResult.WinRecord>emptyList()
            : Collections.unmodifiableList(new ArrayList<GameResult.WinRecord>(winRecords));
        this.scoreDeltas = scoreDeltas == null ? new int[4] : Arrays.copyOf(scoreDeltas, 4);
        this.settlementLogs = settlementLogs == null
            ? Collections.<String>emptyList()
            : Collections.unmodifiableList(new ArrayList<String>(settlementLogs));
        this.animState = animState == null ? TableAnimState.IDLE : animState;
        this.animElapsedTicks = Math.max(0, animElapsedTicks);
        this.animDurationTicks = Math.max(0, animDurationTicks);
        this.dice1 = Math.max(1, Math.min(6, dice1));
        this.dice2 = Math.max(1, Math.min(6, dice2));
        this.animTriggerSeat = animTriggerSeat;
        this.actionEventSeq = actionEventSeq;
        this.lastEventTypeOrdinal = lastEventTypeOrdinal;
        this.publicNoticeSeq = publicNoticeSeq;
        this.publicNoticeKind = publicNoticeKind;
        this.publicNoticeSeat = publicNoticeSeat;
        this.privateNoticeSeq = privateNoticeSeq;
        this.privateNoticeKind = privateNoticeKind;
        this.recentVfxEvents = recentVfxEvents == null
            ? Collections.<MahjongVfxCatalog.VfxEvent>emptyList()
            : Collections.unmodifiableList(new ArrayList<MahjongVfxCatalog.VfxEvent>(recentVfxEvents));
        this.wageringEnabled = wageringEnabled;
        this.wageringMatchActive = wageringMatchActive;
        this.wageringModeOrdinal = wageringModeOrdinal;
        this.wageringHandNumber = Math.max(0, wageringHandNumber);
        this.wageringTargetHands = Math.max(1, wageringTargetHands);
        this.wageringWindowActive = wageringWindowActive;
        this.wageringCountdownTicks = Math.max(0, wageringCountdownTicks);
        this.wageringBenchmarkItemId = wageringBenchmarkItemId == null ? "" : wageringBenchmarkItemId;
        this.wageringBenchmarkCount = Math.max(0, wageringBenchmarkCount);
        this.wageringSeatRoles = wageringSeatRoles == null ? new int[4] : Arrays.copyOf(wageringSeatRoles, 4);
        this.wageringSeatConfirmed = wageringSeatConfirmed == null ? new boolean[4] : Arrays.copyOf(wageringSeatConfirmed, 4);
        this.wageringPotSummary = wageringPotSummary == null
            ? Collections.<WageringItemEntry>emptyList()
            : Collections.unmodifiableList(new ArrayList<WageringItemEntry>(wageringPotSummary));
        this.wageringStatusBanner = wageringStatusBanner == null ? "" : wageringStatusBanner;
        this.scoreMultiplierPercent = MahjongRuleSettings.normalizeScoreMultiplierPercent(scoreMultiplierPercent);
        this.mcrEightFanMinimum = mcrEightFanMinimum;
        this.viewerLoanDebts = viewerLoanDebts == null
            ? Collections.<WageringItemEntry>emptyList()
            : Collections.unmodifiableList(new ArrayList<WageringItemEntry>(viewerLoanDebts));
        this.viewerAutoDiscard = viewerAutoDiscard;
        this.viewerAutoDiscardEligible = viewerAutoDiscardEligible;
        this.clientReceiveTimeMs = System.currentTimeMillis();
    }

    public static MahjongClientView fromGame(BlockPos tablePos,
                                             MahjongGame game,
                                             int viewerSeat,
                                             int hkMinFan,
                                             String aiDifficulty,
                                             boolean[] seatOccupied,
                                             boolean[] seatIsHuman,
                                             String[] seatNames) {
        TableAnimState defState = (game.getPhase() == GamePhase.INIT)
            ? TableAnimState.IDLE : TableAnimState.PLAYING;
        return fromGame(
            tablePos, game, viewerSeat, hkMinFan, aiDifficulty,
            seatOccupied, seatIsHuman, seatNames,
            new int[]{-1, -1, -1, -1},
            new int[]{-1, -1, -1, -1},
            defState, 0, 1, 1, 1, -1, 0, -1
        );
    }

    public static MahjongClientView fromGame(BlockPos tablePos,
                                             MahjongGame game,
                                             int viewerSeat,
                                             int hkMinFan,
                                             String aiDifficulty,
                                             boolean[] seatOccupied,
                                             boolean[] seatIsHuman,
                                             String[] seatNames,
                                             int[] riichiDiscardIndices,
                                             int[] hoveredHandIndices,
                                             TableAnimState animState,
                                             int animElapsedTicks,
                                             int animDurationTicks,
                                             int dice1,
                                             int dice2,
                                             int animTriggerSeat,
                                             int actionEventSeq,
                                             int lastEventTypeOrdinal) {
        return fromGame(
            tablePos, game, viewerSeat, hkMinFan, aiDifficulty,
            seatOccupied, seatIsHuman, seatNames,
            riichiDiscardIndices, hoveredHandIndices, null,
            animState, animElapsedTicks, animDurationTicks,
            dice1, dice2, animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            0, NOTICE_NONE, -1, 0, NOTICE_NONE
        );
    }

    public static MahjongClientView fromGame(BlockPos tablePos,
                                             MahjongGame game,
                                             int viewerSeat,
                                             int hkMinFan,
                                             String aiDifficulty,
                                             boolean[] seatOccupied,
                                             boolean[] seatIsHuman,
                                             String[] seatNames,
                                             int[] riichiDiscardIndices,
                                             int[] hoveredHandIndices,
                                             boolean[] seatTenpaiFlags,
                                             TableAnimState animState,
                                             int animElapsedTicks,
                                             int animDurationTicks,
                                             int dice1,
                                             int dice2,
                                             int animTriggerSeat,
                                             int actionEventSeq,
                                             int lastEventTypeOrdinal,
                                             int publicNoticeSeq,
                                             int publicNoticeKind,
                                             int publicNoticeSeat,
                                             int privateNoticeSeq,
                                             int privateNoticeKind) {
        return fromGame(
            tablePos, game, viewerSeat, hkMinFan, aiDifficulty,
            seatOccupied, seatIsHuman, seatNames,
            riichiDiscardIndices, hoveredHandIndices, seatTenpaiFlags,
            animState, animElapsedTicks, animDurationTicks,
            dice1, dice2, animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            null, ""
        );
    }

    public static MahjongClientView fromGame(BlockPos tablePos,
                                             MahjongGame game,
                                             int viewerSeat,
                                             int hkMinFan,
                                             String aiDifficulty,
                                             boolean[] seatOccupied,
                                             boolean[] seatIsHuman,
                                             String[] seatNames,
                                             int[] riichiDiscardIndices,
                                             int[] hoveredHandIndices,
                                             boolean[] seatTenpaiFlags,
                                             TableAnimState animState,
                                             int animElapsedTicks,
                                             int animDurationTicks,
                                             int dice1,
                                             int dice2,
                                             int animTriggerSeat,
                                             int actionEventSeq,
                                             int lastEventTypeOrdinal,
                                             int publicNoticeSeq,
                                             int publicNoticeKind,
                                             int publicNoticeSeat,
                                             int privateNoticeSeq,
                                             int privateNoticeKind,
                                             MahjongWageringSession wageringSession,
                                             String wageringStatusBanner) {
        return fromGame(
            tablePos, game, viewerSeat, hkMinFan, aiDifficulty,
            seatOccupied, seatIsHuman, seatNames,
            riichiDiscardIndices, hoveredHandIndices, seatTenpaiFlags,
            animState, animElapsedTicks, animDurationTicks,
            dice1, dice2, animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            wageringSession, wageringStatusBanner, Collections.<WageringItemEntry>emptyList()
        );
    }

    public static MahjongClientView fromGame(BlockPos tablePos,
                                             MahjongGame game,
                                             int viewerSeat,
                                             int hkMinFan,
                                             String aiDifficulty,
                                             boolean[] seatOccupied,
                                             boolean[] seatIsHuman,
                                             String[] seatNames,
                                             int[] riichiDiscardIndices,
                                             int[] hoveredHandIndices,
                                             boolean[] seatTenpaiFlags,
                                             TableAnimState animState,
                                             int animElapsedTicks,
                                             int animDurationTicks,
                                             int dice1,
                                             int dice2,
                                             int animTriggerSeat,
                                             int actionEventSeq,
                                             int lastEventTypeOrdinal,
                                             int publicNoticeSeq,
                                             int publicNoticeKind,
                                             int publicNoticeSeat,
                                             int privateNoticeSeq,
                                             int privateNoticeKind,
                                             MahjongWageringSession wageringSession,
                                             String wageringStatusBanner,
                                             List<WageringItemEntry> viewerLoanDebts) {
        GamePhase phase = game.getPhase();
        boolean showdown = (phase == GamePhase.AGARI || phase == GamePhase.RYUKYOKU);
        MahjongRuleSettings cfg = game.getRuleSettings() != null
            ? game.getRuleSettings()
            : MahjongRuleSettings.defaults();
        boolean spectatorReveal = (viewerSeat < 0) && !cfg.isHideHandsFromSpectators();

        int[] scores = new int[4];
        boolean[] riichiFlags = new boolean[4];
        boolean[] wonFlags = new boolean[4];
        int[] lackOrdinals = new int[4];
        int[] closedCounts = new int[4];
        boolean[] hasDrawn = new boolean[4];
        int[] drawnTiles = new int[4];
        int[] flowerCounts = new int[4];
        List<List<Integer>> closedList = new ArrayList<List<Integer>>(4);
        List<List<Integer>> riverList = new ArrayList<List<Integer>>(4);
        List<List<MeldView>> meldList = new ArrayList<List<MeldView>>(4);

        for (int s = 0; s < 4; s++) {
            scores[s] = game.getScore(s);
            riichiFlags[s] = game.isRiichi(s);
            wonFlags[s] = game.isWon(s);
            TileSuit lack = game.getLackSuit(s);
            lackOrdinals[s] = (lack != null) ? lack.ordinal() : -1;

            PlayerHand hand = game.getHand(s);
            List<Integer> sortedClosed = hand.toSortedClosedList();
            int drawn = hand.getDrawnTile();
            closedCounts[s] = sortedClosed.size();
            hasDrawn[s] = (drawn >= 0);
            flowerCounts[s] = hand.getFlowerCount();

            // 严防已入座玩家之间互看暗牌：仅本人 / 亮牌结算 / 允许旁观显牌时的未入座观战者可读取暗手牌
            boolean revealSecret = showdown || (s == viewerSeat) || spectatorReveal;
            if (revealSecret) {
                closedList.add(Collections.unmodifiableList(sortedClosed));
                drawnTiles[s] = drawn;
            } else {
                List<Integer> masked = new ArrayList<Integer>(sortedClosed.size());
                for (int k = 0; k < sortedClosed.size(); k++) {
                    masked.add(-1);
                }
                closedList.add(Collections.unmodifiableList(masked));
                drawnTiles[s] = -1;
            }

            riverList.add(Collections.unmodifiableList(new ArrayList<Integer>(game.getRiver(s))));

            List<MeldView> mv = new ArrayList<MeldView>();
            for (Meld m : hand.getMelds()) {
                if (m.getType() == MeldType.AN_GANG && !revealSecret) {
                    int middle = Meld.isFaceDown(m.getType(), game.getRule().getRuleId(), 1) ? -1 : m.getFirstTile();
                    mv.add(new MeldView(m.getType(), m.getTargetSeat(), Arrays.asList(-1, middle, middle, -1), -1));
                } else {
                    mv.add(new MeldView(m.getType(), m.getTargetSeat(), m.getTiles(), m.getCalledTile()));
                }
            }
            meldList.add(Collections.unmodifiableList(mv));
        }

        List<PlayerAction> legal = (viewerSeat >= 0 && viewerSeat < 4)
            ? game.getLegalActionsForSeat(viewerSeat)
            : Collections.<PlayerAction>emptyList();

        // 仅当观察者自己当前可以和牌时计算本人和牌张与预估番数（严禁为他家/旁观者生成）
        int huTile = -1;
        int huFan = 0;
        boolean huTsumo = false;
        List<String> huYaku = Collections.emptyList();
        boolean hasHu = false;
        for (PlayerAction a : legal) {
            if (a.getType() == ActionType.HU) {
                hasHu = true;
                break;
            }
        }
        if (hasHu && viewerSeat >= 0 && viewerSeat < 4) {
            if (phase == GamePhase.DISCARD && viewerSeat == game.getCurrentSeat()) {
                int drawn = game.getHand(viewerSeat).getDrawnTile();
                if (drawn >= 0) {
                    MahjongRule.WinEvaluation eval = game.getRule().evaluateWin(
                        game, viewerSeat, drawn, true, false,
                        game.isLastDrawWasRinshan(), game.isLastDrawWasLastTile());
                    if (eval.isValid()) {
                        huTile = drawn;
                        huFan = eval.getFan();
                        huTsumo = true;
                        huYaku = eval.getYakuNames();
                    }
                }
            } else if (phase == GamePhase.WAIT_ACTION) {
                boolean rob = game.isWaitRobKong() || game.isWaitRobAnGang();
                int target = rob ? game.getPendingKongTile() : game.getLastDiscardTile();
                boolean lastTile = !rob && game.getRemainingLiveWallTiles() == 0;
                if (target >= 0) {
                    MahjongRule.WinEvaluation eval = game.getRule().evaluateWin(
                        game, viewerSeat, target, false, rob, false, lastTile);
                    if (eval.isValid()) {
                        huTile = target;
                        huFan = eval.getFan();
                        huTsumo = false;
                        huYaku = eval.getYakuNames();
                    }
                }
            }
        }

        String resReason = "";
        List<GameResult.WinRecord> wins = Collections.emptyList();
        int[] deltas = new int[4];
        List<String> logs = Collections.emptyList();
        if (game.getResult() != null) {
            GameResult gr = game.getResult();
            resReason = gr.getReason();
            wins = gr.getWinRecords();
            deltas = gr.getScoreDeltas();
            logs = gr.getSettlementLogs();
        }

        boolean[] safeSeatTenpai = new boolean[4];
        boolean[] safeTenpaiLocked = new boolean[4];
        boolean isRiichiRule = MahjongMode.isRiichi(game.getRule().getRuleId());
        for (int s = 0; s < 4; s++) {
            // 防透视约束：日麻默听绝不暴露他家；非日麻仅暴露布尔听牌标志，不暴露所听牌张
            if (isRiichiRule) {
                safeSeatTenpai[s] = riichiFlags[s];
                safeTenpaiLocked[s] = (s == viewerSeat || riichiFlags[s]) && game.isTenpaiLocked(s);
            } else {
                if (seatTenpaiFlags != null) {
                    safeSeatTenpai[s] = seatTenpaiFlags[s];
                }
                safeTenpaiLocked[s] = game.isTenpaiLocked(s);
            }
        }
        int safePrivateSeq = (viewerSeat >= 0 && viewerSeat < 4) ? privateNoticeSeq : 0;
        int safePrivateKind = (viewerSeat >= 0 && viewerSeat < 4) ? privateNoticeKind : NOTICE_NONE;

        boolean wMatchActive = wageringSession != null && wageringSession.isMatchActive();
        int wModeOrd = wageringSession != null ? wageringSession.getMode().ordinal() : WageringMode.NONE.ordinal();
        int wHandNum = wageringSession != null ? wageringSession.getHandNumber() : 0;
        int wTargetHands = wageringSession != null ? wageringSession.getTargetHands() : MahjongWageringSession.DEFAULT_TARGET_HANDS;
        boolean wWindowActive = wageringSession != null && wageringSession.isWindowActive();
        int wTicks = wageringSession != null ? wageringSession.getWindowTicksRemaining() : 0;
        String wBenchId = wageringSession != null ? wageringSession.getBenchmarkItemId() : "";
        int wBenchCnt = wageringSession != null ? wageringSession.getBenchmarkCount() : 0;
        int[] wRoles = new int[4];
        boolean[] wConfirmed = new boolean[4];
        for (int s = 0; s < 4; s++) {
            wRoles[s] = wageringSession != null ? wageringSession.getSeatRole(s).ordinal() : WageringSeatRole.AI.ordinal();
            wConfirmed[s] = wageringSession != null && wageringSession.isSeatConfirmed(s);
        }
        List<WageringItemEntry> wPot = wageringSession != null
            ? wageringSession.getPotSummary()
            : Collections.<WageringItemEntry>emptyList();

        boolean viewerAutoDiscard = (viewerSeat >= 0 && viewerSeat < 4) && game.isAutoDiscard(viewerSeat);
        boolean viewerAutoDiscardEligible = (viewerSeat >= 0 && viewerSeat < 4) && game.isAutoDiscardEligible(viewerSeat);

        MahjongClientView view = new MahjongClientView(
            tablePos,
            game.getRule().getRuleId(),
            hkMinFan,
            aiDifficulty,
            cfg.getDealerRule().ordinal(),
            cfg.isAllowTenpaiChange(),
            cfg.isSichuanExchangeTiles(),
            cfg.isMuteMaidVoice(),
            cfg.isHideHandsFromSpectators(),
            cfg.getAiActionSpeedPercent(),
            MahjongMaidBridge.isMaidSupportAvailable(),
            viewerSeat,
            phase,
            game.getCurrentSeat(),
            game.getDealerSeat(),
            game.getPrevalentWind(),
            game.getRemainingLiveWallTiles(),
            game.getPot(),
            game.getHonba(),
            game.getLastDiscardSeat(),
            game.getLastDiscardTile(),
            game.getRevealedDoraIndicators(),
            seatOccupied,
            seatIsHuman,
            seatNames,
            scores,
            riichiFlags,
            safeTenpaiLocked,
            safeSeatTenpai,
            wonFlags,
            lackOrdinals,
            closedCounts,
            hasDrawn,
            drawnTiles,
            flowerCounts,
            riichiDiscardIndices,
            hoveredHandIndices,
            closedList,
            riverList,
            meldList,
            legal,
            huTile,
            huFan,
            huTsumo,
            huYaku,
            resReason,
            wins,
            deltas,
            logs,
            animState,
            animElapsedTicks,
            animDurationTicks,
            dice1,
            dice2,
            animTriggerSeat,
            actionEventSeq,
            lastEventTypeOrdinal,
            publicNoticeSeq,
            publicNoticeKind,
            publicNoticeSeat,
            safePrivateSeq,
            safePrivateKind,
            game.getRecentVfxEvents(),
            cfg.isWageringEnabled(),
            wMatchActive,
            wModeOrd,
            wHandNum,
            wTargetHands,
            wWindowActive,
            wTicks,
            wBenchId,
            wBenchCnt,
            wRoles,
            wConfirmed,
            wPot,
            wageringStatusBanner,
            cfg.getScoreMultiplierPercent(),
            cfg.isMcrEightFanMinimum(),
            viewerLoanDebts,
            viewerAutoDiscard,
            viewerAutoDiscardEligible
        );
        MahjongSkillState state = game.skills();
        if (state != null) {
            view.selectionTicks = state.selectionTicks();
            view.readyMask = state.readyMask();
            view.selectedMask = state.selectedMask();
            for (int s = 0; s < 4; s++) view.skills[s] = state.skill(s);
            view.environment = state.environment();
            if (viewerSeat >= 0 && viewerSeat < 4 && !view.isViewerFolded()) {
                view.skillFeedback = state.feedback(viewerSeat);
                view.effectTile = state.effectTile(viewerSeat);
                view.redMask = state.redMask(viewerSeat);
                for (int i = 0; i < 34; i++) if (game.hasEverDiscarded(viewerSeat, i)) view.discardHistory |= 1L << i;
                view.charges = state.charges(viewerSeat);
                view.cooldown = Math.min(2, state.cooldown(viewerSeat));
                view.stacks = state.stacks(viewerSeat);
                view.pending = state.pending(viewerSeat);
                view.available = state.available(viewerSeat);
                view.boost = state.deficit(viewerSeat) > 0;
                if (state.skill(viewerSeat) == MahjongSkill.CLEAR_MIRROR && phase != GamePhase.INIT && phase != GamePhase.SKILL_SELECT) {
                    view.shanten = game.getStandardShanten(viewerSeat);
                    view.recommendation = state.recommendation(viewerSeat);
                }
                if (state.skill(viewerSeat) == MahjongSkill.SPIRIT_SAFEGUARD && phase != GamePhase.INIT && phase != GamePhase.SKILL_SELECT) {
                    view.dangerMask = state.dangerMask(viewerSeat);
                    view.safeguardActive = state.safeguardActive(viewerSeat);
                    view.safeguardWarningsLeft = state.safeguardWarningsLeft(viewerSeat);
                    view.riichiBanned = state.riichiBanned(viewerSeat);
                }
                if (state.skill(viewerSeat) == MahjongSkill.CELESTIAL_GLIMPSE && phase != GamePhase.INIT && phase != GamePhase.SKILL_SELECT
                    && state.glimpseTurnsLeft(viewerSeat) > 0) {
                    view.glimpseTarget = state.glimpseTarget(viewerSeat);
                    view.glimpseTurnsLeft = state.glimpseTurnsLeft(viewerSeat);
                    view.glimpseHandTiles = new ArrayList<Integer>(state.glimpseHandTiles(viewerSeat));
                    view.glimpseWallTiles = new ArrayList<Integer>(state.glimpseWallTiles(viewerSeat));
                }
            }
        }
        return view;
    }

    boolean selectionHost;
    public boolean selectionHost() { return selectionHost; }
    int selectionTicks, readyMask, selectedMask;
    public int selectionTicks() { return selectionTicks; }
    public boolean ready(int s) { return (readyMask & (1 << s)) != 0; }
    public boolean selected(int s) { return (selectedMask & (1 << s)) != 0; }

    final MahjongSkill[] skills = new MahjongSkill[4];
    int redMask;
    long discardHistory;

    public boolean viewerRed(int tile) {
        return tile >= 0 && tile < 27 && tile % 9 == 4 && (redMask & (1 << (tile / 9))) != 0;
    }

    public boolean previouslyDiscarded(int tile) {
        return (discardHistory & (1L << tile)) != 0L;
    }

    int charges, cooldown, stacks, environment;
    boolean available, pending, boost;
    int shanten = -2, recommendation = -1;
    int skillFeedback, effectTile = -1;
    public int skillFeedback() { return skillFeedback; }
    public int effectTile() { return effectTile; }
    long dangerMask;
    boolean safeguardActive, riichiBanned;
    int safeguardWarningsLeft;
    int glimpseTarget = -1, glimpseTurnsLeft;
    List<Integer> glimpseHandTiles = Collections.emptyList();
    List<Integer> glimpseWallTiles = Collections.emptyList();

    public MahjongSkill skill(int seat) { return skills[seat]; }
    public int charges() { return charges; }
    public int cooldown() { return cooldown; }
    public int stacks() { return stacks; }
    public int environment() { return environment; }
    public boolean skillAvailable() { return available; }
    public boolean pending() { return pending; }
    public boolean boost() { return boost; }
    public int shanten() { return shanten; }
    public int recommendation() { return recommendation; }
    public long dangerMask() { return dangerMask; }
    public boolean isDangerTile(int tile) { return tile >= 0 && tile < 34 && (dangerMask & (1L << tile)) != 0L; }
    public boolean safeguardActive() { return safeguardActive; }
    public boolean riichiBanned() { return riichiBanned; }
    public int safeguardWarningsLeft() { return safeguardWarningsLeft; }
    public int glimpseTarget() { return glimpseTarget; }
    public int glimpseTurnsLeft() { return glimpseTurnsLeft; }
    public List<Integer> glimpseHandTiles() { return glimpseHandTiles; }
    public List<Integer> glimpseWallTiles() { return glimpseWallTiles; }

    public BlockPos getTablePos() { return tablePos; }
    public String getRuleId() { return ruleId; }
    public int getHkMinFan() { return hkMinFan; }
    public String getAiDifficulty() { return aiDifficulty; }
    public int getDealerRuleOrdinal() { return dealerRuleOrdinal; }
    public boolean isAllowTenpaiChange() { return allowTenpaiChange; }
    public boolean isSichuanExchangeTiles() { return sichuanExchangeTiles; }
    public boolean isMuteMaidVoice() { return muteMaidVoice; }
    public boolean isHideHandsFromSpectators() { return hideHandsFromSpectators; }
    public int getAiActionSpeedPercent() { return aiActionSpeedPercent; }
    public boolean isMaidCompatAvailable() { return maidCompatAvailable; }
    public int getViewerSeat() { return viewerSeat; }
    public GamePhase getPhase() { return phase; }
    public int getCurrentSeat() { return currentSeat; }
    public int getDealerSeat() { return dealerSeat; }
    public int getPrevalentWind() { return prevalentWind; }
    public int getRemainingWallTiles() { return remainingWallTiles; }
    public int getPot() { return pot; }
    public int getHonba() { return honba; }
    public int getLastDiscardSeat() { return lastDiscardSeat; }
    public int getLastDiscardTile() { return lastDiscardTile; }
    public List<Integer> getDoraIndicators() { return doraIndicators; }
    public boolean isSeatOccupied(int s) { return seatOccupied[s]; }
    public boolean isSeatHuman(int s) { return seatIsHuman[s]; }
    public int getSeatedHumanCount() { return io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongSeatAccess.countSeatedHumans(seatOccupied, seatIsHuman); }
    public int getSeatedMaidCount() { return io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongSeatAccess.countSeatedMaids(seatOccupied, seatIsHuman); }
    public boolean isAllFourMaids() { return io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongSeatAccess.isAllFourMaids(seatOccupied, seatIsHuman); }
    public boolean canStartMatch() {
        return io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongSeatAccess.canStart(
            seatOccupied, seatIsHuman, animState != null && animState.isAnimatingStart(), phase);
    }
    public String getSeatName(int s) { return seatNames[s]; }
    public int getScore(int s) { return scores[s]; }
    public boolean isRiichi(int s) { return riichiFlags[s]; }
    public boolean isTenpaiLocked(int s) { return tenpaiLockedFlags[s] || riichiFlags[s]; }
    public boolean isSeatTenpai(int s) { return seatTenpai[s]; }
    public boolean isWon(int s) { return wonFlags[s]; }
    public int getLackSuitOrdinal(int s) { return lackSuitOrdinals[s]; }
    public int getClosedCount(int s) { return closedCounts[s]; }
    public boolean hasDrawnTile(int s) { return hasDrawnTile[s]; }
    public int getDrawnTile(int s) { return drawnTiles[s]; }
    public int getFlowerCount(int s) { return flowerCounts[s]; }
    public int getRiichiDiscardIndex(int s) { return riichiDiscardIndices[s]; }
    public int getHoveredHandIndex(int s) { return hoveredHandIndices[s]; }
    public List<Integer> getClosedTiles(int s) { return closedTiles.get(s); }
    public List<Integer> getRiver(int s) { return rivers.get(s); }
    public MahjongTableLayout.MeldLayoutResult getMeldLayout(int seat) {
        if (layouts[seat] == null) {
            List<MeldView> list = getMelds(seat);
            MahjongTableLayout.MeldGroup[] groups = new MahjongTableLayout.MeldGroup[list.size()];
            for (int i = 0; i < groups.length; i++) {
                MeldView meld = list.get(i);
                groups[i] = new MahjongTableLayout.MeldGroup(meld.type, seat, meld.targetSeat,
                    meld.tiles.indexOf(meld.calledTile));
            }
            layouts[seat] = MahjongTableLayout.computeMeldLayout(groups);
        }
        return layouts[seat];
    }

    public List<MeldView> getMelds(int s) { return melds.get(s); }
    public List<PlayerAction> getLegalActions() { return legalActions; }
    public int getLegalHuTile() { return legalHuTile; }
    public int getLegalHuFan() { return legalHuFan; }
    public boolean isLegalHuTsumo() { return legalHuTsumo; }
    public List<String> getLegalHuYaku() { return legalHuYaku; }
    public String getResultReason() { return resultReason; }
    public List<GameResult.WinRecord> getWinRecords() { return winRecords; }
    public int[] getScoreDeltas() { return Arrays.copyOf(scoreDeltas, 4); }
    public List<String> getSettlementLogs() { return settlementLogs; }
    public TableAnimState getAnimState() { return animState; }
    public int getAnimElapsedTicks() { return animElapsedTicks; }
    public int getAnimDurationTicks() { return animDurationTicks; }
    public int getDice1() { return dice1; }
    public int getDice2() { return dice2; }
    public int getAnimTriggerSeat() { return animTriggerSeat; }
    public int getActionEventSeq() { return actionEventSeq; }
    public int getLastEventTypeOrdinal() { return lastEventTypeOrdinal; }
    public int getPublicNoticeSeq() { return publicNoticeSeq; }
    public int getPublicNoticeKind() { return publicNoticeKind; }
    public int getPublicNoticeSeat() { return publicNoticeSeat; }
    public int getPrivateNoticeSeq() { return privateNoticeSeq; }
    public int getPrivateNoticeKind() { return privateNoticeKind; }
    public List<MahjongVfxCatalog.VfxEvent> getRecentVfxEvents() { return recentVfxEvents; }
    public boolean isWageringEnabled() { return wageringEnabled; }
    public boolean isWageringMatchActive() { return wageringMatchActive; }
    public int getWageringModeOrdinal() { return wageringModeOrdinal; }
    public WageringMode getWageringMode() { return WageringMode.fromOrdinal(wageringModeOrdinal); }
    public int getWageringHandNumber() { return wageringHandNumber; }
    public int getWageringTargetHands() { return wageringTargetHands; }
    public boolean isWageringWindowActive() { return wageringWindowActive; }
    public int getWageringCountdownTicks() { return wageringCountdownTicks; }
    public String getWageringBenchmarkItemId() { return wageringBenchmarkItemId; }
    public int getWageringBenchmarkCount() { return wageringBenchmarkCount; }
    public int getWageringSeatRoleOrdinal(int s) { return (s >= 0 && s < 4) ? wageringSeatRoles[s] : 0; }
    public WageringSeatRole getWageringSeatRole(int s) { return WageringSeatRole.fromOrdinal(getWageringSeatRoleOrdinal(s)); }
    public boolean isWageringSeatConfirmed(int s) { return s >= 0 && s < 4 && wageringSeatConfirmed[s]; }
    public List<WageringItemEntry> getWageringPotSummary() { return wageringPotSummary; }
    public String getWageringStatusBanner() { return wageringStatusBanner; }
    public int getScoreMultiplierPercent() { return scoreMultiplierPercent; }
    public boolean isMcrEightFanMinimum() { return mcrEightFanMinimum; }
    public List<WageringItemEntry> getViewerLoanDebts() { return viewerLoanDebts; }
    public boolean isViewerAutoDiscard() { return viewerAutoDiscard; }
    public boolean isViewerAutoDiscardEligible() { return viewerAutoDiscardEligible; }
    public boolean isViewerFolded() {
        return viewerSeat >= 0 && viewerSeat < 4
            && getWageringSeatRole(viewerSeat) == WageringSeatRole.HUMAN_FOLDED;
    }
    public boolean isViewerWagerConfirmed() {
        return viewerSeat >= 0 && viewerSeat < 4 && isWageringSeatConfirmed(viewerSeat);
    }
    public boolean needsViewerWager() {
        return wageringMatchActive && wageringWindowActive
            && viewerSeat >= 0 && viewerSeat < 4
            && getWageringSeatRole(viewerSeat) == WageringSeatRole.HUMAN_ACTIVE
            && !wageringSeatConfirmed[viewerSeat];
    }
    public long getClientReceiveTimeMs() { return clientReceiveTimeMs; }

    public float getSmoothAnimProgress() {
        if (animDurationTicks <= 0) {
            return 1.0F;
        }
        double elapsedTicks = animElapsedTicks + Math.max(0.0D, (System.currentTimeMillis() - clientReceiveTimeMs) / 50.0D);
        return (float) Math.max(0.0D, Math.min(1.0D, elapsedTicks / animDurationTicks));
    }
}
