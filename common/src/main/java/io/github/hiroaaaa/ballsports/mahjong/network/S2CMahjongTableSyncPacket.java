package io.github.hiroaaaa.ballsports.mahjong.network;

import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GameResult;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongGame;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MeldType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.MahjongWageringSession;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.world.TableAnimState;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * S2C 麻将牌桌快照同步包（严格按接收者座位防透视裁剪，并携带桌面机械动画与骰子状态）。
 */
public final class S2CMahjongTableSyncPacket {

    private final MahjongClientView view;
    private final boolean openScreen;

    public S2CMahjongTableSyncPacket(MahjongClientView view, boolean openScreen) {
        this.view = view;
        this.openScreen = openScreen;
    }

    public static S2CMahjongTableSyncPacket createForSeat(BlockPos tablePos,
                                                        MahjongGame game,
                                                        int viewerSeat,
                                                        int hkMinFan,
                                                        String aiDifficulty,
                                                        boolean[] seatOccupied,
                                                        boolean[] seatIsHuman,
                                                        String[] seatNames,
                                                        boolean openScreen) {
        MahjongClientView view = MahjongClientView.fromGame(
            tablePos, game, viewerSeat, hkMinFan, aiDifficulty, seatOccupied, seatIsHuman, seatNames);
        return new S2CMahjongTableSyncPacket(view, openScreen);
    }

    public static S2CMahjongTableSyncPacket createForSeat(BlockPos tablePos,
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
                                                        int lastEventTypeOrdinal,
                                                        boolean openScreen) {
        MahjongClientView view = MahjongClientView.fromGame(
            tablePos, game, viewerSeat, hkMinFan, aiDifficulty,
            seatOccupied, seatIsHuman, seatNames,
            riichiDiscardIndices, hoveredHandIndices, animState, animElapsedTicks, animDurationTicks,
            dice1, dice2, animTriggerSeat, actionEventSeq, lastEventTypeOrdinal
        );
        return new S2CMahjongTableSyncPacket(view, openScreen);
    }

    public static S2CMahjongTableSyncPacket createForSeat(BlockPos tablePos,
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
                                                        boolean openScreen) {
        return createForSeat(
            tablePos, game, viewerSeat, hkMinFan, aiDifficulty,
            seatOccupied, seatIsHuman, seatNames,
            riichiDiscardIndices, hoveredHandIndices, seatTenpaiFlags,
            animState, animElapsedTicks, animDurationTicks,
            dice1, dice2, animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            null, "", openScreen
        );
    }

    public static S2CMahjongTableSyncPacket createForSeat(BlockPos tablePos,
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
                                                        boolean openScreen) {
        return createForSeat(
            tablePos, game, viewerSeat, hkMinFan, aiDifficulty,
            seatOccupied, seatIsHuman, seatNames,
            riichiDiscardIndices, hoveredHandIndices, seatTenpaiFlags,
            animState, animElapsedTicks, animDurationTicks,
            dice1, dice2, animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            wageringSession, wageringStatusBanner, Collections.<WageringItemEntry>emptyList(), openScreen
        );
    }

    public static S2CMahjongTableSyncPacket createForSeat(BlockPos tablePos,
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
                                                        List<WageringItemEntry> viewerLoanDebts,
                                                        boolean openScreen) {
        MahjongClientView view = MahjongClientView.fromGame(
            tablePos, game, viewerSeat, hkMinFan, aiDifficulty,
            seatOccupied, seatIsHuman, seatNames,
            riichiDiscardIndices, hoveredHandIndices, seatTenpaiFlags,
            animState, animElapsedTicks, animDurationTicks,
            dice1, dice2, animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            wageringSession, wageringStatusBanner, viewerLoanDebts
        );
        return new S2CMahjongTableSyncPacket(view, openScreen);
    }

    public MahjongClientView getView() {
        return view;
    }

    public boolean isOpenScreen() {
        return openScreen;
    }

    public void write(PacketByteBuf buf) {
        buf.writeBoolean(openScreen);
        buf.writeBlockPos(view.getTablePos());
        buf.writeString(view.waiting, 256);
        buf.writeString(view.getRuleId(), 32);
        buf.writeVarInt(view.getHkMinFan());
        buf.writeString(view.getAiDifficulty(), 32);
        buf.writeVarInt(view.getDealerRuleOrdinal());
        buf.writeBoolean(view.isAllowTenpaiChange());
        buf.writeBoolean(view.isSichuanExchangeTiles());
        buf.writeBoolean(view.isMuteMaidVoice());
        buf.writeBoolean(view.isHideHandsFromSpectators());
        buf.writeVarInt(view.getAiActionSpeedPercent());
        buf.writeBoolean(view.isMaidCompatAvailable());
        buf.writeVarInt(view.getViewerSeat());
        buf.writeVarInt(view.getPhase().ordinal());
        buf.writeVarInt(view.getCurrentSeat());
        buf.writeVarInt(view.getDealerSeat());
        buf.writeVarInt(view.getPrevalentWind());
        buf.writeVarInt(view.getRemainingWallTiles());
        buf.writeVarInt(view.getPot());
        buf.writeVarInt(view.getHonba());
        buf.writeVarInt(view.getLastDiscardSeat());
        buf.writeVarInt(view.getLastDiscardTile());

        buf.writeVarInt(view.getAnimState().ordinal());
        buf.writeVarInt(view.getAnimElapsedTicks());
        buf.writeVarInt(view.getAnimDurationTicks());
        buf.writeVarInt(view.getDice1());
        buf.writeVarInt(view.getDice2());
        buf.writeVarInt(view.getAnimTriggerSeat());
        buf.writeVarInt(view.getActionEventSeq());
        buf.writeVarInt(view.getLastEventTypeOrdinal());
        buf.writeVarInt(view.getPublicNoticeSeq());
        buf.writeVarInt(view.getPublicNoticeKind());
        buf.writeVarInt(view.getPublicNoticeSeat());
        buf.writeVarInt(view.getPrivateNoticeSeq());
        buf.writeVarInt(view.getPrivateNoticeKind());

        List<Integer> dora = view.getDoraIndicators();
        buf.writeVarInt(dora.size());
        for (int d : dora) {
            buf.writeVarInt(d);
        }

        for (int s = 0; s < 4; s++) {
            buf.writeBoolean(view.isSeatOccupied(s));
            buf.writeBoolean(view.isSeatHuman(s));
            buf.writeString(view.getSeatName(s) != null ? view.getSeatName(s) : "", 64);
            buf.writeInt(view.getScore(s));
            buf.writeBoolean(view.isRiichi(s));
            buf.writeBoolean(view.isTenpaiLocked(s));
            buf.writeBoolean(view.isSeatTenpai(s));
            buf.writeBoolean(view.isWon(s));
            buf.writeVarInt(view.getLackSuitOrdinal(s));
            buf.writeVarInt(view.getClosedCount(s));
            buf.writeBoolean(view.hasDrawnTile(s));
            buf.writeVarInt(view.getDrawnTile(s));
            buf.writeVarInt(view.getFlowerCount(s));
            buf.writeVarInt(view.getRiichiDiscardIndex(s));
            buf.writeVarInt(view.getHoveredHandIndex(s));

            List<Integer> closed = view.getClosedTiles(s);
            buf.writeVarInt(closed.size());
            for (int t : closed) {
                buf.writeVarInt(t);
            }

            List<Integer> river = view.getRiver(s);
            buf.writeVarInt(river.size());
            for (int t : river) {
                buf.writeVarInt(t);
            }

            List<MahjongClientView.MeldView> melds = view.getMelds(s);
            buf.writeVarInt(melds.size());
            for (MahjongClientView.MeldView m : melds) {
                buf.writeVarInt(m.getType().ordinal());
                buf.writeVarInt(m.getTargetSeat());
                buf.writeVarInt(m.getTiles().size());
                // Chi tiles are distinct. Send the called tile first without changing packet length.
                int called = m.getType() == MeldType.CHI ? m.getTiles().indexOf(m.getCalledTile()) : -1;
                if (called >= 0) buf.writeVarInt(m.getCalledTile());
                for (int i = 0; i < m.getTiles().size(); i++) {
                    if (i != called) buf.writeVarInt(m.getTiles().get(i));
                }
            }
        }

        List<PlayerAction> legal = view.getLegalActions();
        buf.writeVarInt(legal.size());
        for (PlayerAction a : legal) {
            buf.writeVarInt(a.getType().ordinal());
            buf.writeVarInt(a.getSeat());
            buf.writeVarInt(a.getTile());
            buf.writeVarInt(a.getTiles().size());
            for (int t : a.getTiles()) {
                buf.writeVarInt(t);
            }
        }

        buf.writeVarInt(view.getLegalHuTile());
        buf.writeVarInt(view.getLegalHuFan());
        buf.writeBoolean(view.isLegalHuTsumo());
        List<String> huYaku = view.getLegalHuYaku();
        buf.writeVarInt(huYaku.size());
        for (String yn : huYaku) {
            buf.writeString(yn, 64);
        }

        buf.writeString(view.getResultReason(), 128);
        List<GameResult.WinRecord> wins = view.getWinRecords();
        buf.writeVarInt(wins.size());
        for (GameResult.WinRecord w : wins) {
            buf.writeVarInt(w.getWinnerSeat());
            buf.writeVarInt(w.getLoserSeat());
            buf.writeBoolean(w.isTsumo());
            buf.writeVarInt(w.getWinningTile());
            buf.writeVarInt(w.getFan());
            buf.writeVarInt(w.getFu());
            buf.writeVarInt(w.getBasePoints());
            buf.writeVarInt(w.getYakuNames().size());
            for (String yn : w.getYakuNames()) {
                buf.writeString(yn, 64);
            }
        }
        int[] deltas = view.getScoreDeltas();
        for (int s = 0; s < 4; s++) {
            buf.writeInt(deltas[s]);
        }
        List<String> logs = view.getSettlementLogs();
        buf.writeVarInt(logs.size());
        for (String line : logs) {
            buf.writeString(line, 128);
        }

        List<MahjongVfxCatalog.VfxEvent> vfxEvents = view.getRecentVfxEvents();
        buf.writeVarInt(vfxEvents.size());
        for (MahjongVfxCatalog.VfxEvent ev : vfxEvents) {
            buf.writeVarLong(ev.getSeq());
            buf.writeVarInt(ev.getType().ordinal());
            buf.writeVarInt(ev.getActorSeat());
            buf.writeVarInt(ev.getSourceSeat());
            buf.writeVarInt(ev.getActorMask());
            buf.writeVarInt(ev.getWinTier().ordinal());
            buf.writeBoolean(ev.isSpecialBonus());
            buf.writeVarInt(ev.getWinVoiceTier().ordinal());
            buf.writeVarInt(ev.getSpecialWinCallout().ordinal());
        }

        buf.writeBoolean(view.isWageringEnabled());
        buf.writeBoolean(view.isWageringMatchActive());
        buf.writeVarInt(view.getWageringModeOrdinal());
        buf.writeVarInt(view.getWageringHandNumber());
        buf.writeVarInt(view.getWageringTargetHands());
        buf.writeBoolean(view.isWageringWindowActive());
        buf.writeVarInt(view.getWageringCountdownTicks());
        buf.writeString(view.getWageringBenchmarkItemId(), 128);
        buf.writeVarInt(view.getWageringBenchmarkCount());
        for (int s = 0; s < 4; s++) {
            buf.writeVarInt(view.getWageringSeatRoleOrdinal(s));
            buf.writeBoolean(view.isWageringSeatConfirmed(s));
        }
        List<WageringItemEntry> wPot = view.getWageringPotSummary();
        buf.writeVarInt(wPot.size());
        for (WageringItemEntry entry : wPot) {
            buf.writeString(entry.getItemId(), 128);
            buf.writeVarInt(entry.getCount());
        }
        buf.writeString(view.getWageringStatusBanner(), 256);
        buf.writeVarInt(view.getScoreMultiplierPercent());
        buf.writeBoolean(view.isMcrEightFanMinimum());
        List<WageringItemEntry> loanDebts = view.getViewerLoanDebts();
        buf.writeVarInt(loanDebts.size());
        for (WageringItemEntry debt : loanDebts) {
            buf.writeString(debt.getItemId(), 128);
            buf.writeVarInt(debt.getCount());
        }
        buf.writeBoolean(view.isViewerAutoDiscard());
        buf.writeBoolean(view.isViewerAutoDiscardEligible());
        if ("spirit_riichi".equals(view.getRuleId())) {
            for (MahjongSkill skill : view.skills) buf.writeByte(skill.ordinal());
            if (view.getPhase() == GamePhase.SKILL_SELECT) {
                buf.writeVarInt(view.selectionTicks);
                buf.writeBoolean(view.selectionHost);
                buf.writeByte(view.readyMask);
                buf.writeByte(view.selectedMask);
            }
            buf.writeByte(view.environment);
            buf.writeByte(view.redMask);
            buf.writeLong(view.discardHistory);
            buf.writeByte(view.charges);
            buf.writeByte(view.cooldown);
            buf.writeByte(view.stacks);
            buf.writeBoolean(view.available);
            buf.writeBoolean(view.pending);
            buf.writeBoolean(view.boost);
            buf.writeByte(view.shanten);
            buf.writeByte(view.recommendation);
            buf.writeLong(view.dangerMask);
            buf.writeBoolean(view.safeguardActive);
            buf.writeBoolean(view.riichiBanned);
            buf.writeByte(view.safeguardWarningsLeft);
            buf.writeByte(view.glimpseTarget);
            buf.writeByte(view.glimpseTurnsLeft);
            buf.writeByte(view.glimpseHandTiles.size());
            for (int t : view.glimpseHandTiles) buf.writeByte(t);
            buf.writeByte(view.glimpseWallTiles.size());
            for (int t : view.glimpseWallTiles) buf.writeByte(t);
            buf.writeVarInt(view.skillFeedback);
            buf.writeByte(view.effectTile);
        }
    }

    public static S2CMahjongTableSyncPacket read(PacketByteBuf buf) {
        boolean openScreen = buf.readBoolean();
        BlockPos tablePos = buf.readBlockPos();
        String waiting = buf.readString(256);
        String ruleId = buf.readString(32);
        int hkMinFan = buf.readVarInt();
        String aiDiff = buf.readString(32);
        int dealerRuleOrdinal = buf.readVarInt();
        boolean allowTenpaiChange = buf.readBoolean();
        boolean sichuanExchangeTiles = buf.readBoolean();
        boolean muteMaidVoice = buf.readBoolean();
        boolean hideHandsFromSpectators = buf.readBoolean();
        int aiActionSpeedPercent = buf.readVarInt();
        boolean maidCompatAvailable = buf.readBoolean();
        int viewerSeat = buf.readVarInt();
        GamePhase phase = GamePhase.values()[buf.readVarInt()];
        int currentSeat = buf.readVarInt();
        int dealerSeat = buf.readVarInt();
        int prevalentWind = buf.readVarInt();
        int remainingWall = buf.readVarInt();
        int pot = buf.readVarInt();
        int honba = buf.readVarInt();
        int lastDiscardSeat = buf.readVarInt();
        int lastDiscardTile = buf.readVarInt();

        TableAnimState animState = TableAnimState.fromOrdinal(buf.readVarInt());
        int animElapsedTicks = buf.readVarInt();
        int animDurationTicks = buf.readVarInt();
        int dice1 = buf.readVarInt();
        int dice2 = buf.readVarInt();
        int animTriggerSeat = buf.readVarInt();
        int actionEventSeq = buf.readVarInt();
        int lastEventTypeOrdinal = buf.readVarInt();
        int publicNoticeSeq = buf.readVarInt();
        int publicNoticeKind = buf.readVarInt();
        int publicNoticeSeat = buf.readVarInt();
        int privateNoticeSeq = buf.readVarInt();
        int privateNoticeKind = buf.readVarInt();

        int doraCount = buf.readVarInt();
        List<Integer> dora = new ArrayList<Integer>(doraCount);
        for (int i = 0; i < doraCount; i++) {
            dora.add(buf.readVarInt());
        }

        boolean[] seatOccupied = new boolean[4];
        boolean[] seatIsHuman = new boolean[4];
        String[] seatNames = new String[4];
        int[] scores = new int[4];
        boolean[] riichiFlags = new boolean[4];
        boolean[] tenpaiLockedFlags = new boolean[4];
        boolean[] seatTenpai = new boolean[4];
        boolean[] wonFlags = new boolean[4];
        int[] lackOrdinals = new int[4];
        int[] closedCounts = new int[4];
        boolean[] hasDrawn = new boolean[4];
        int[] drawnTiles = new int[4];
        int[] flowerCounts = new int[4];
        int[] riichiDiscardIndices = new int[4];
        int[] hoveredHandIndices = new int[4];
        List<List<Integer>> closedTiles = new ArrayList<List<Integer>>(4);
        List<List<Integer>> rivers = new ArrayList<List<Integer>>(4);
        List<List<MahjongClientView.MeldView>> melds = new ArrayList<List<MahjongClientView.MeldView>>(4);

        for (int s = 0; s < 4; s++) {
            seatOccupied[s] = buf.readBoolean();
            seatIsHuman[s] = buf.readBoolean();
            seatNames[s] = buf.readString(64);
            scores[s] = buf.readInt();
            riichiFlags[s] = buf.readBoolean();
            tenpaiLockedFlags[s] = buf.readBoolean();
            seatTenpai[s] = buf.readBoolean();
            wonFlags[s] = buf.readBoolean();
            lackOrdinals[s] = buf.readVarInt();
            closedCounts[s] = buf.readVarInt();
            hasDrawn[s] = buf.readBoolean();
            drawnTiles[s] = buf.readVarInt();
            flowerCounts[s] = buf.readVarInt();
            riichiDiscardIndices[s] = buf.readVarInt();
            hoveredHandIndices[s] = buf.readVarInt();

            int cLen = buf.readVarInt();
            List<Integer> cList = new ArrayList<Integer>(cLen);
            for (int k = 0; k < cLen; k++) {
                cList.add(buf.readVarInt());
            }
            closedTiles.add(cList);

            int rLen = buf.readVarInt();
            List<Integer> rList = new ArrayList<Integer>(rLen);
            for (int k = 0; k < rLen; k++) {
                rList.add(buf.readVarInt());
            }
            rivers.add(rList);

            int mLen = buf.readVarInt();
            List<MahjongClientView.MeldView> mList = new ArrayList<MahjongClientView.MeldView>(mLen);
            for (int k = 0; k < mLen; k++) {
                MeldType mType = MeldType.values()[buf.readVarInt()];
                int targetSeat = buf.readVarInt();
                int tLen = buf.readVarInt();
                if (tLen != mType.getTileCount()) throw new IllegalArgumentException("Invalid meld size");
                List<Integer> mTiles = new ArrayList<Integer>(tLen);
                for (int i = 0; i < tLen; i++) {
                    mTiles.add(buf.readVarInt());
                }
                int called = mTiles.get(0);
                if (mType == MeldType.CHI) Collections.sort(mTiles);
                mList.add(new MahjongClientView.MeldView(mType, targetSeat, mTiles, called));
            }
            melds.add(mList);
        }

        int legalLen = buf.readVarInt();
        List<PlayerAction> legal = new ArrayList<PlayerAction>(legalLen);
        for (int i = 0; i < legalLen; i++) {
            ActionType aType = ActionType.values()[buf.readVarInt()];
            int aSeat = buf.readVarInt();
            int aTile = buf.readVarInt();
            int aTilesLen = buf.readVarInt();
            List<Integer> aTiles = new ArrayList<Integer>(aTilesLen);
            for (int k = 0; k < aTilesLen; k++) {
                aTiles.add(buf.readVarInt());
            }
            legal.add(new PlayerAction(aType, aSeat, aTile, aTiles));
        }

        int legalHuTile = buf.readVarInt();
        int legalHuFan = buf.readVarInt();
        boolean legalHuTsumo = buf.readBoolean();
        int huYakuLen = buf.readVarInt();
        List<String> huYaku = new ArrayList<String>(huYakuLen);
        for (int i = 0; i < huYakuLen; i++) {
            huYaku.add(buf.readString(64));
        }

        String resReason = buf.readString(128);
        int winsLen = buf.readVarInt();
        List<GameResult.WinRecord> wins = new ArrayList<GameResult.WinRecord>(winsLen);
        for (int i = 0; i < winsLen; i++) {
            int ws = buf.readVarInt();
            int ls = buf.readVarInt();
            boolean tsumo = buf.readBoolean();
            int wt = buf.readVarInt();
            int fan = buf.readVarInt();
            int fu = buf.readVarInt();
            int bp = buf.readVarInt();
            int yLen = buf.readVarInt();
            List<String> yNames = new ArrayList<String>(yLen);
            for (int k = 0; k < yLen; k++) {
                yNames.add(buf.readString(64));
            }
            wins.add(new GameResult.WinRecord(ws, ls, tsumo, wt, fan, fu, bp, yNames));
        }
        int[] deltas = new int[4];
        for (int s = 0; s < 4; s++) {
            deltas[s] = buf.readInt();
        }
        int logLen = buf.readVarInt();
        List<String> logs = new ArrayList<String>(logLen);
        for (int i = 0; i < logLen; i++) {
            logs.add(buf.readString(128));
        }

        int vfxLen = buf.readVarInt();
        List<MahjongVfxCatalog.VfxEvent> vfxEvents = new ArrayList<MahjongVfxCatalog.VfxEvent>(vfxLen);
        for (int i = 0; i < vfxLen; i++) {
            long vSeq = buf.readVarLong();
            MahjongVfxCatalog.VfxType vType = MahjongVfxCatalog.VfxType.fromOrdinal(buf.readVarInt());
            int vActor = buf.readVarInt();
            int vSource = buf.readVarInt();
            int vMask = buf.readVarInt();
            MahjongVfxCatalog.WinTier vTier = MahjongVfxCatalog.WinTier.fromOrdinal(buf.readVarInt());
            boolean vSpecial = buf.readBoolean();
            MahjongVfxCatalog.WinVoiceTier vVoiceTier = MahjongVfxCatalog.WinVoiceTier.fromOrdinal(buf.readVarInt());
            MahjongVfxCatalog.SpecialWinCallout vSpecialCallout = MahjongVfxCatalog.SpecialWinCallout.fromOrdinal(buf.readVarInt());
            vfxEvents.add(new MahjongVfxCatalog.VfxEvent(vSeq, vType, vActor, vSource, vMask, vTier, vSpecial,
                vVoiceTier, vSpecialCallout));
        }

        boolean wEnabled = buf.readBoolean();
        boolean wMatchActive = buf.readBoolean();
        int wModeOrd = buf.readVarInt();
        int wHandNum = buf.readVarInt();
        int wTargetHands = buf.readVarInt();
        boolean wWindowActive = buf.readBoolean();
        int wTicks = buf.readVarInt();
        String wBenchId = buf.readString(128);
        int wBenchCnt = buf.readVarInt();
        int[] wRoles = new int[4];
        boolean[] wConfirmed = new boolean[4];
        for (int s = 0; s < 4; s++) {
            wRoles[s] = buf.readVarInt();
            wConfirmed[s] = buf.readBoolean();
        }
        int wPotLen = buf.readVarInt();
        List<WageringItemEntry> wPot = new ArrayList<WageringItemEntry>(wPotLen);
        for (int i = 0; i < wPotLen; i++) {
            String itemId = buf.readString(128);
            int cnt = buf.readVarInt();
            if (!itemId.isEmpty() && cnt > 0) {
                wPot.add(new WageringItemEntry(itemId, cnt));
            }
        }
        String wBanner = buf.readString(256);
        int scoreMultPct = buf.isReadable()
            ? buf.readVarInt()
            : io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongRuleSettings.DEFAULT_SCORE_MULTIPLIER_PERCENT;
        boolean mcrEightFan = buf.isReadable() ? buf.readBoolean() : true;
        List<WageringItemEntry> loanDebts = Collections.emptyList();
        if (buf.isReadable()) {
            int debtLen = buf.readVarInt();
            if (debtLen > 0) {
                loanDebts = new ArrayList<WageringItemEntry>(debtLen);
                for (int i = 0; i < debtLen; i++) {
                    String itemId = buf.readString(128);
                    int cnt = buf.readVarInt();
                    if (!itemId.isEmpty() && cnt > 0) {
                        loanDebts.add(new WageringItemEntry(itemId, cnt));
                    }
                }
            }
        }

        boolean viewerAutoDiscard = buf.isReadable() && buf.readBoolean();
        boolean viewerAutoDiscardEligible = buf.isReadable() && buf.readBoolean();

        MahjongClientView view = new MahjongClientView(
            tablePos, ruleId, hkMinFan, aiDiff,
            dealerRuleOrdinal, allowTenpaiChange, sichuanExchangeTiles, muteMaidVoice,
            hideHandsFromSpectators, aiActionSpeedPercent, maidCompatAvailable,
            viewerSeat, phase, currentSeat, dealerSeat,
            prevalentWind, remainingWall, pot, honba, lastDiscardSeat, lastDiscardTile, dora,
            seatOccupied, seatIsHuman, seatNames, scores, riichiFlags, tenpaiLockedFlags, seatTenpai, wonFlags, lackOrdinals,
            closedCounts, hasDrawn, drawnTiles, flowerCounts, riichiDiscardIndices, hoveredHandIndices,
            closedTiles, rivers, melds, legal,
            legalHuTile, legalHuFan, legalHuTsumo, huYaku,
            resReason, wins, deltas, logs,
            animState, animElapsedTicks, animDurationTicks, dice1, dice2,
            animTriggerSeat, actionEventSeq, lastEventTypeOrdinal,
            publicNoticeSeq, publicNoticeKind, publicNoticeSeat, privateNoticeSeq, privateNoticeKind,
            vfxEvents,
            wEnabled, wMatchActive, wModeOrd, wHandNum, wTargetHands, wWindowActive, wTicks,
            wBenchId, wBenchCnt, wRoles, wConfirmed, wPot, wBanner,
            scoreMultPct, mcrEightFan, loanDebts, viewerAutoDiscard, viewerAutoDiscardEligible);
        if ("spirit_riichi".equals(view.getRuleId())) {
            for (int s = 0; s < 4; s++) view.skills[s] = MahjongSkill.values()[buf.readUnsignedByte()];
            if (phase == GamePhase.SKILL_SELECT) {
                view.selectionTicks = buf.readVarInt();
                view.selectionHost = buf.readBoolean();
                view.readyMask = buf.readUnsignedByte();
                view.selectedMask = buf.readUnsignedByte();
            }
            view.environment = buf.readByte();
            view.redMask = buf.readByte();
            view.discardHistory = buf.readLong();
            view.charges = buf.readByte();
            view.cooldown = buf.readByte();
            view.stacks = buf.readByte();
            view.available = buf.readBoolean();
            view.pending = buf.readBoolean();
            view.boost = buf.readBoolean();
            view.shanten = buf.readByte();
            view.recommendation = buf.readByte();
            if (buf.isReadable()) {
                view.dangerMask = buf.readLong();
                view.safeguardActive = buf.readBoolean();
                view.riichiBanned = buf.readBoolean();
                view.safeguardWarningsLeft = buf.readUnsignedByte();
                view.glimpseTarget = buf.readByte();
                view.glimpseTurnsLeft = buf.readUnsignedByte();
                int ghLen = Math.min(MahjongSkillState.GLIMPSE_HAND_SAMPLES, buf.readUnsignedByte());
                if (ghLen > 0) {
                    List<Integer> gh = new ArrayList<Integer>(ghLen);
                    for (int i = 0; i < ghLen; i++) gh.add((int) buf.readByte());
                    view.glimpseHandTiles = Collections.unmodifiableList(gh);
                }
                int gwLen = Math.min(MahjongSkillState.GLIMPSE_WALL_PEEK, buf.readUnsignedByte());
                if (gwLen > 0) {
                    List<Integer> gw = new ArrayList<Integer>(gwLen);
                    for (int i = 0; i < gwLen; i++) gw.add((int) buf.readByte());
                    view.glimpseWallTiles = Collections.unmodifiableList(gw);
                }
                if (buf.isReadable()) {
                    view.skillFeedback = buf.readVarInt();
                    view.effectTile = buf.readByte();
                }
            }
        }
        view.waiting = waiting;
        return new S2CMahjongTableSyncPacket(view, openScreen);
    }
}
