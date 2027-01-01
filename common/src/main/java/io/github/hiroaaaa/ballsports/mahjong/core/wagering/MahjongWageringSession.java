package io.github.hiroaaaa.ballsports.mahjong.core.wagering;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 纯 Java 麻将下注大局会话状态机：
 * - 负责大局模式锁定（1P+3AI 双倍 vs 多人联机零和胜者通吃）；
 * - 负责底注标杆锁定、20s（400 ticks）窗口倒计时、弃注按 N=活跃人类+AI 平分且 AI 份额销毁、余数与流局滚存；
 * - 负责终局按非弃权高分派奖或绝对平分原路退回，不依赖任何 Minecraft 类。
 */
public final class MahjongWageringSession {

    public static final int DEFAULT_TARGET_HANDS = 4;
    public static final int WAGER_WINDOW_TIMEOUT_TICKS = 20 * 20;

    private boolean matchActive = false;
    private boolean aborted = false;
    private WageringMode mode = WageringMode.NONE;
    private int handNumber = 0;
    private int completedAgariHands = 0;
    private int drawRolloverCount = 0;
    private int targetHands = DEFAULT_TARGET_HANDS;
    private boolean windowActive = false;
    private int windowTicksRemaining = 0;
    private String benchmarkItemId = "";
    private int benchmarkCount = 0;

    private final WageringSeatRole[] seatRoles = new WageringSeatRole[]{
        WageringSeatRole.AI, WageringSeatRole.AI, WageringSeatRole.AI, WageringSeatRole.AI
    };
    private final boolean[] seatConfirmed = new boolean[4];
    @SuppressWarnings("unchecked")
    private final List<WageringItemEntry>[] seatEscrow = new List[4];
    @SuppressWarnings("unchecked")
    private final List<WageringItemEntry>[] seatRealEscrow = new List[4];
    @SuppressWarnings("unchecked")
    private final List<WageringItemEntry>[] seatLoanEscrow = new List[4];
    private final List<WageringItemEntry> sharedPotCarryover = new ArrayList<WageringItemEntry>();

    public MahjongWageringSession() {
        for (int s = 0; s < 4; s++) {
            seatEscrow[s] = new ArrayList<WageringItemEntry>();
            seatRealEscrow[s] = new ArrayList<WageringItemEntry>();
            seatLoanEscrow[s] = new ArrayList<WageringItemEntry>();
        }
    }

    public void reset() {
        matchActive = false;
        aborted = false;
        mode = WageringMode.NONE;
        handNumber = 0;
        completedAgariHands = 0;
        drawRolloverCount = 0;
        targetHands = DEFAULT_TARGET_HANDS;
        windowActive = false;
        windowTicksRemaining = 0;
        benchmarkItemId = "";
        benchmarkCount = 0;
        for (int s = 0; s < 4; s++) {
            seatRoles[s] = WageringSeatRole.AI;
            seatConfirmed[s] = false;
            seatEscrow[s].clear();
            seatRealEscrow[s].clear();
            seatLoanEscrow[s].clear();
        }
        sharedPotCarryover.clear();
    }

    public void beginMatch(boolean[] seatIsHuman, int targetHands) {
        reset();
        int humanCount = 0;
        for (int s = 0; s < 4; s++) {
            boolean human = seatIsHuman != null && s < seatIsHuman.length && seatIsHuman[s];
            seatRoles[s] = human ? WageringSeatRole.HUMAN_ACTIVE : WageringSeatRole.AI;
            if (human) {
                humanCount++;
            }
        }
        if (humanCount <= 0) {
            mode = WageringMode.NONE;
            matchActive = false;
            return;
        }
        this.targetHands = Math.max(1, targetHands);
        this.mode = (humanCount == 1) ? WageringMode.SOLO_VS_AI : WageringMode.MULTIPLAYER;
        this.matchActive = true;
    }

    public void openWageringWindowForDealtHand() {
        if (!matchActive) {
            return;
        }
        handNumber++;
        windowActive = true;
        windowTicksRemaining = WAGER_WINDOW_TIMEOUT_TICKS;
        boolean anyNeedsConfirm = false;
        for (int s = 0; s < 4; s++) {
            if (seatRoles[s] == WageringSeatRole.HUMAN_ACTIVE) {
                seatConfirmed[s] = false;
                anyNeedsConfirm = true;
            } else {
                seatConfirmed[s] = true;
            }
        }
        if (!anyNeedsConfirm) {
            windowActive = false;
            windowTicksRemaining = 0;
        }
    }

    public WageringValidationResult validateBet(int seat, List<WageringItemEntry> submitted) {
        return validateBetWithLoan(seat, submitted, Collections.<WageringItemEntry>emptyList());
    }

    public WageringValidationResult validateBetWithLoan(int seat,
                                                        List<WageringItemEntry> realSubmitted,
                                                        List<WageringItemEntry> loanSubmitted) {
        if (!matchActive || !windowActive) {
            return WageringValidationResult.rejected("message.ballsports.mahjong.wager_err_no_window", benchmarkItemId, benchmarkCount);
        }
        if (seat < 0 || seat >= 4 || seatRoles[seat] != WageringSeatRole.HUMAN_ACTIVE) {
            return WageringValidationResult.rejected("message.ballsports.mahjong.wager_err_not_active", benchmarkItemId, benchmarkCount);
        }
        if (seatConfirmed[seat]) {
            return WageringValidationResult.rejected("message.ballsports.mahjong.wager_err_already_confirmed", benchmarkItemId, benchmarkCount);
        }
        List<WageringItemEntry> combined = new ArrayList<WageringItemEntry>();
        if (realSubmitted != null) {
            combined.addAll(realSubmitted);
        }
        if (loanSubmitted != null) {
            combined.addAll(loanSubmitted);
        }
        List<WageringItemEntry> merged = WageringItemEntry.mergeByItemId(combined);
        if (merged.isEmpty()) {
            return WageringValidationResult.rejected("message.ballsports.mahjong.wager_err_empty", benchmarkItemId, benchmarkCount);
        }
        if (mode == WageringMode.SOLO_VS_AI) {
            return WageringValidationResult.ok();
        }
        if (merged.size() != 1) {
            return WageringValidationResult.rejected("message.ballsports.mahjong.wager_err_single_item_type", benchmarkItemId, benchmarkCount);
        }
        WageringItemEntry single = merged.get(0);
        if (!benchmarkItemId.isEmpty()) {
            if (!benchmarkItemId.equals(single.getItemId()) || benchmarkCount != single.getCount()) {
                return WageringValidationResult.rejected("message.ballsports.mahjong.wager_err_match_benchmark", benchmarkItemId, benchmarkCount);
            }
        }
        return WageringValidationResult.ok();
    }

    public WageringValidationResult submitBet(int seat, List<WageringItemEntry> submitted) {
        return submitBetWithLoan(seat, submitted, Collections.<WageringItemEntry>emptyList());
    }

    public WageringValidationResult submitBetWithLoan(int seat,
                                                      List<WageringItemEntry> realSubmitted,
                                                      List<WageringItemEntry> loanSubmitted) {
        WageringValidationResult check = validateBetWithLoan(seat, realSubmitted, loanSubmitted);
        if (!check.isAccepted()) {
            return check;
        }
        List<WageringItemEntry> combined = new ArrayList<WageringItemEntry>();
        if (realSubmitted != null) {
            combined.addAll(realSubmitted);
        }
        if (loanSubmitted != null) {
            combined.addAll(loanSubmitted);
        }
        List<WageringItemEntry> mergedTotal = WageringItemEntry.mergeByItemId(combined);
        List<WageringItemEntry> mergedReal = WageringItemEntry.mergeByItemId(realSubmitted);
        List<WageringItemEntry> mergedLoans = WageringItemEntry.mergeByItemId(loanSubmitted);
        if (mode == WageringMode.MULTIPLAYER && benchmarkItemId.isEmpty()) {
            WageringItemEntry first = mergedTotal.get(0);
            benchmarkItemId = first.getItemId();
            benchmarkCount = first.getCount();
        }
        addEntriesToList(seatEscrow[seat], mergedTotal);
        if (!mergedReal.isEmpty()) {
            addEntriesToList(seatRealEscrow[seat], mergedReal);
        }
        if (!mergedLoans.isEmpty()) {
            addEntriesToList(seatLoanEscrow[seat], mergedLoans);
        }
        seatConfirmed[seat] = true;
        closeWindowIfAllConfirmed();
        return WageringValidationResult.ok();
    }

    public WageringFoldDistribution foldSeat(int seat) {
        if (!matchActive || seat < 0 || seat >= 4 || seatRoles[seat] != WageringSeatRole.HUMAN_ACTIVE) {
            return new WageringFoldDistribution(
                seat, 0, getActiveHumanCount(), getAiCount(),
                Collections.<Integer, List<WageringItemEntry>>emptyMap(),
                Collections.<WageringItemEntry>emptyList(),
                Collections.<WageringItemEntry>emptyList(),
                false, -1,
                Collections.<WageringItemEntry>emptyList(),
                Collections.<WageringItemEntry>emptyList()
            );
        }

        seatRoles[seat] = WageringSeatRole.HUMAN_FOLDED;
        seatConfirmed[seat] = true;

        if (mode == WageringMode.SOLO_VS_AI) {
            List<WageringItemEntry> confiscated = drainAllPotMerged();
            clearAllLoanEscrows();
            matchActive = false;
            windowActive = false;
            windowTicksRemaining = 0;
            return new WageringFoldDistribution(
                seat, 1, 0, getAiCount(),
                Collections.<Integer, List<WageringItemEntry>>emptyMap(),
                Collections.<WageringItemEntry>emptyList(),
                Collections.<WageringItemEntry>emptyList(),
                true, -1,
                Collections.<WageringItemEntry>emptyList(),
                confiscated
            );
        }

        List<Integer> activeHumans = new ArrayList<Integer>();
        int aiCount = 0;
        for (int s = 0; s < 4; s++) {
            if (seatRoles[s] == WageringSeatRole.HUMAN_ACTIVE) {
                activeHumans.add(Integer.valueOf(s));
            } else if (seatRoles[s] == WageringSeatRole.AI) {
                aiCount++;
            }
        }

        List<WageringItemEntry> foldedItems = WageringItemEntry.mergeByItemId(seatRealEscrow[seat]);
        seatEscrow[seat].clear();
        seatRealEscrow[seat].clear();

        if (activeHumans.isEmpty()) {
            List<WageringItemEntry> allDestroyed = new ArrayList<WageringItemEntry>(foldedItems);
            allDestroyed.addAll(drainAllPotMerged());
            clearAllLoanEscrows();
            List<WageringItemEntry> mergedDestroyed = WageringItemEntry.mergeByItemId(allDestroyed);
            matchActive = false;
            windowActive = false;
            windowTicksRemaining = 0;
            return new WageringFoldDistribution(
                seat, Math.max(1, aiCount), 0, aiCount,
                Collections.<Integer, List<WageringItemEntry>>emptyMap(),
                mergedDestroyed,
                Collections.<WageringItemEntry>emptyList(),
                true, -1,
                Collections.<WageringItemEntry>emptyList(),
                mergedDestroyed
            );
        }

        int n = activeHumans.size() + aiCount;
        Map<Integer, List<WageringItemEntry>> humanPayouts = new LinkedHashMap<Integer, List<WageringItemEntry>>();
        for (int i = 0; i < activeHumans.size(); i++) {
            humanPayouts.put(activeHumans.get(i), new ArrayList<WageringItemEntry>());
        }
        List<WageringItemEntry> burnedForAi = new ArrayList<WageringItemEntry>();
        List<WageringItemEntry> rolledToPot = new ArrayList<WageringItemEntry>();

        for (int i = 0; i < foldedItems.size(); i++) {
            WageringItemEntry entry = foldedItems.get(i);
            int total = entry.getCount();
            int perShare = total / n;
            int remainder = total % n;
            if (perShare > 0) {
                for (int h = 0; h < activeHumans.size(); h++) {
                    humanPayouts.get(activeHumans.get(h)).add(new WageringItemEntry(entry.getItemId(), perShare));
                }
                if (aiCount > 0) {
                    burnedForAi.add(new WageringItemEntry(entry.getItemId(), perShare * aiCount));
                }
            }
            if (remainder > 0) {
                WageringItemEntry remEntry = new WageringItemEntry(entry.getItemId(), remainder);
                rolledToPot.add(remEntry);
                addEntriesToList(sharedPotCarryover, Collections.singletonList(remEntry));
            }
        }

        if (activeHumans.size() == 1 && aiCount == 0) {
            int forfeitWinner = activeHumans.get(0).intValue();
            List<WageringItemEntry> forfeitPayout = drainAllPotMerged();
            clearAllLoanEscrows();
            matchActive = false;
            windowActive = false;
            windowTicksRemaining = 0;
            return new WageringFoldDistribution(
                seat, n, activeHumans.size(), aiCount,
                humanPayouts,
                WageringItemEntry.mergeByItemId(burnedForAi),
                WageringItemEntry.mergeByItemId(rolledToPot),
                true, forfeitWinner, forfeitPayout,
                Collections.<WageringItemEntry>emptyList()
            );
        }

        closeWindowIfAllConfirmed();
        return new WageringFoldDistribution(
            seat, n, activeHumans.size(), aiCount,
            humanPayouts,
            WageringItemEntry.mergeByItemId(burnedForAi),
            WageringItemEntry.mergeByItemId(rolledToPot),
            false, -1,
            Collections.<WageringItemEntry>emptyList(),
            Collections.<WageringItemEntry>emptyList()
        );
    }

    public List<Integer> tickWindow() {
        if (!matchActive || !windowActive) {
            return Collections.emptyList();
        }
        if (windowTicksRemaining > 0) {
            windowTicksRemaining--;
        }
        if (windowTicksRemaining > 0) {
            return Collections.emptyList();
        }
        List<Integer> timedOut = new ArrayList<Integer>();
        for (int s = 0; s < 4; s++) {
            if (seatRoles[s] == WageringSeatRole.HUMAN_ACTIVE && !seatConfirmed[s]) {
                timedOut.add(Integer.valueOf(s));
            }
        }
        return timedOut;
    }

    public void onHandDraw() {
        if (!matchActive) {
            return;
        }
        drawRolloverCount++;
    }

    public boolean onHandAgari() {
        if (!matchActive) {
            return false;
        }
        completedAgariHands++;
        return completedAgariHands >= targetHands;
    }

    public boolean isAborted() {
        return aborted;
    }

    public boolean isReadyForNaturalSettlement() {
        return matchActive && !aborted && completedAgariHands >= targetHands;
    }

    // The match starts at the deal. Unsubmitted input slots still belong to the player.
    public boolean blocksMining(boolean creative) {
        return matchActive && !creative;
    }

    public <T> List<T> drainOnRemoval(List<T> escrow) {
        // A forced stop may precede the block replacement callback.
        List<T> returned = (matchActive || aborted) ? Collections.<T>emptyList() : new ArrayList<T>(escrow);
        escrow.clear();
        return returned;
    }

    public WageringMatchSettlement abortMatch() {
        List<WageringItemEntry> lost = new ArrayList<WageringItemEntry>(sharedPotCarryover);
        for (int s = 0; s < 4; s++) {
            lost.addAll(seatRealEscrow[s]);
            seatEscrow[s].clear();
            seatRealEscrow[s].clear();
            seatLoanEscrow[s].clear();
        }
        sharedPotCarryover.clear();
        benchmarkItemId = "";
        benchmarkCount = 0;
        matchActive = false;
        aborted = true;
        windowActive = false;
        windowTicksRemaining = 0;
        return new WageringMatchSettlement(
            WageringMatchSettlement.Outcome.ABORTED_FORFEIT,
            -1,
            Collections.<Integer, List<WageringItemEntry>>emptyMap(),
            WageringItemEntry.mergeByItemId(lost)
        );
    }

    /**
     * 仅在真正打完规定局数且未被中止时执行终局结算；否则强制走 abortMatch() 清空押注。
     */
    public WageringMatchSettlement settleMatchIfCompleted(int[] finalScores) {
        if (!isReadyForNaturalSettlement()) {
            return abortMatch();
        }
        return settleMatch(finalScores);
    }

    public WageringMatchSettlement settleMatch(int[] finalScores) {
        if (!matchActive || aborted) {
            return new WageringMatchSettlement(
                WageringMatchSettlement.Outcome.ABORTED_FORFEIT,
                -1,
                Collections.<Integer, List<WageringItemEntry>>emptyMap(),
                Collections.<WageringItemEntry>emptyList()
            );
        }
        int[] scores = (finalScores != null && finalScores.length >= 4) ? finalScores : new int[4];
        int maxScore = Integer.MIN_VALUE;
        for (int s = 0; s < 4; s++) {
            if (seatRoles[s] != WageringSeatRole.HUMAN_FOLDED && scores[s] > maxScore) {
                maxScore = scores[s];
            }
        }
        List<Integer> topSeats = new ArrayList<Integer>();
        int topHumanCount = 0;
        for (int s = 0; s < 4; s++) {
            if (seatRoles[s] != WageringSeatRole.HUMAN_FOLDED && scores[s] == maxScore) {
                topSeats.add(Integer.valueOf(s));
                if (seatRoles[s] == WageringSeatRole.HUMAN_ACTIVE) {
                    topHumanCount++;
                }
            }
        }

        Map<Integer, List<WageringItemEntry>> payouts = new LinkedHashMap<Integer, List<WageringItemEntry>>();
        List<WageringItemEntry> destroyed = new ArrayList<WageringItemEntry>();

        if (topHumanCount == 0) {
            List<WageringItemEntry> totalPot = drainAllPotMerged();
            clearAllLoanEscrows();
            matchActive = false;
            windowActive = false;
            windowTicksRemaining = 0;
            WageringMatchSettlement.Outcome out = (mode == WageringMode.SOLO_VS_AI)
                ? WageringMatchSettlement.Outcome.SOLO_LOSS_CONFISCATED
                : WageringMatchSettlement.Outcome.AI_WIN_CONFISCATED;
            int firstTop = topSeats.isEmpty() ? -1 : topSeats.get(0).intValue();
            return new WageringMatchSettlement(out, firstTop, payouts, totalPot);
        }

        if (topSeats.size() > 1) {
            for (int s = 0; s < 4; s++) {
                if (seatRoles[s] == WageringSeatRole.HUMAN_ACTIVE && !seatRealEscrow[s].isEmpty()) {
                    payouts.put(Integer.valueOf(s), WageringItemEntry.mergeByItemId(seatRealEscrow[s]));
                } else if (!seatRealEscrow[s].isEmpty()) {
                    destroyed.addAll(seatRealEscrow[s]);
                }
                seatEscrow[s].clear();
                seatRealEscrow[s].clear();
                seatLoanEscrow[s].clear();
            }
            if (!sharedPotCarryover.isEmpty()) {
                List<Integer> activeHumans = new ArrayList<Integer>();
                int aiCount = 0;
                for (int s = 0; s < 4; s++) {
                    if (seatRoles[s] == WageringSeatRole.HUMAN_ACTIVE) {
                        activeHumans.add(Integer.valueOf(s));
                    } else if (seatRoles[s] == WageringSeatRole.AI) {
                        aiCount++;
                    }
                }
                int n = activeHumans.size() + aiCount;
                List<WageringItemEntry> carryoverMerged = WageringItemEntry.mergeByItemId(sharedPotCarryover);
                sharedPotCarryover.clear();
                if (n <= 0 || activeHumans.isEmpty()) {
                    destroyed.addAll(carryoverMerged);
                } else {
                    for (int i = 0; i < carryoverMerged.size(); i++) {
                        WageringItemEntry e = carryoverMerged.get(i);
                        int perShare = e.getCount() / n;
                        int rem = e.getCount() % n;
                        if (perShare > 0) {
                            for (int h = 0; h < activeHumans.size(); h++) {
                                Integer hs = activeHumans.get(h);
                                List<WageringItemEntry> list = payouts.get(hs);
                                if (list == null) {
                                    list = new ArrayList<WageringItemEntry>();
                                    payouts.put(hs, list);
                                }
                                addEntriesToList(list, Collections.singletonList(new WageringItemEntry(e.getItemId(), perShare)));
                            }
                        }
                        int burned = (perShare * aiCount) + rem;
                        if (burned > 0) {
                            destroyed.add(new WageringItemEntry(e.getItemId(), burned));
                        }
                    }
                }
            }
            matchActive = false;
            windowActive = false;
            windowTicksRemaining = 0;
            return new WageringMatchSettlement(
                WageringMatchSettlement.Outcome.TIE_REFUND,
                -1,
                payouts,
                WageringItemEntry.mergeByItemId(destroyed)
            );
        }

        int winnerSeat = topSeats.get(0).intValue();
        List<WageringItemEntry> totalPot = drainAllPotMerged();
        clearAllLoanEscrows();
        matchActive = false;
        windowActive = false;
        windowTicksRemaining = 0;

        if (mode == WageringMode.SOLO_VS_AI) {
            List<WageringItemEntry> doubled = new ArrayList<WageringItemEntry>(totalPot.size());
            for (int i = 0; i < totalPot.size(); i++) {
                WageringItemEntry e = totalPot.get(i);
                doubled.add(new WageringItemEntry(e.getItemId(), WageringLoanLedger.saturatedMultiply(e.getCount(), 2)));
            }
            payouts.put(Integer.valueOf(winnerSeat), doubled);
            return new WageringMatchSettlement(
                WageringMatchSettlement.Outcome.SOLO_WIN_DOUBLE,
                winnerSeat,
                payouts,
                Collections.<WageringItemEntry>emptyList()
            );
        }

        payouts.put(Integer.valueOf(winnerSeat), totalPot);
        return new WageringMatchSettlement(
            WageringMatchSettlement.Outcome.MULTIPLAYER_WIN_ALL,
            winnerSeat,
            payouts,
            Collections.<WageringItemEntry>emptyList()
        );
    }

    public List<WageringItemEntry> drainAllPotMerged() {
        List<WageringItemEntry> all = new ArrayList<WageringItemEntry>();
        for (int s = 0; s < 4; s++) {
            all.addAll(seatEscrow[s]);
            seatEscrow[s].clear();
            seatRealEscrow[s].clear();
        }
        all.addAll(sharedPotCarryover);
        sharedPotCarryover.clear();
        return WageringItemEntry.mergeByItemId(all);
    }

    public List<WageringItemEntry> getPotSummary() {
        List<WageringItemEntry> all = new ArrayList<WageringItemEntry>();
        for (int s = 0; s < 4; s++) {
            all.addAll(seatEscrow[s]);
        }
        all.addAll(sharedPotCarryover);
        return WageringItemEntry.mergeByItemId(all);
    }

    public List<WageringItemEntry> getSeatEscrow(int seat) {
        if (seat < 0 || seat >= 4) {
            return Collections.emptyList();
        }
        return WageringItemEntry.mergeByItemId(seatEscrow[seat]);
    }

    public List<WageringItemEntry> getSeatRealEscrow(int seat) {
        if (seat < 0 || seat >= 4) {
            return Collections.emptyList();
        }
        return WageringItemEntry.mergeByItemId(seatRealEscrow[seat]);
    }

    public List<WageringItemEntry> getSeatLoanEscrow(int seat) {
        if (seat < 0 || seat >= 4) {
            return Collections.emptyList();
        }
        return WageringItemEntry.mergeByItemId(seatLoanEscrow[seat]);
    }

    public List<WageringItemEntry> drainSeatLoanEscrow(int seat) {
        if (seat < 0 || seat >= 4) {
            return Collections.emptyList();
        }
        List<WageringItemEntry> out = WageringItemEntry.mergeByItemId(seatLoanEscrow[seat]);
        seatLoanEscrow[seat].clear();
        return out;
    }

    public void clearAllLoanEscrows() {
        for (int s = 0; s < 4; s++) {
            seatLoanEscrow[s].clear();
        }
    }

    public List<WageringItemEntry> getSharedPotCarryover() {
        return WageringItemEntry.mergeByItemId(sharedPotCarryover);
    }

    private void closeWindowIfAllConfirmed() {
        for (int s = 0; s < 4; s++) {
            if (seatRoles[s] == WageringSeatRole.HUMAN_ACTIVE && !seatConfirmed[s]) {
                return;
            }
        }
        windowActive = false;
        windowTicksRemaining = 0;
    }

    private static void addEntriesToList(List<WageringItemEntry> target, List<WageringItemEntry> additions) {
        if (additions == null || additions.isEmpty()) {
            return;
        }
        List<WageringItemEntry> combined = new ArrayList<WageringItemEntry>(target.size() + additions.size());
        combined.addAll(target);
        combined.addAll(additions);
        List<WageringItemEntry> merged = WageringItemEntry.mergeByItemId(combined);
        target.clear();
        target.addAll(merged);
    }

    public void restoreState(boolean matchActive,
                             WageringMode mode,
                             int handNumber,
                             int completedAgariHands,
                             int drawRolloverCount,
                             int targetHands,
                             boolean windowActive,
                             int windowTicksRemaining,
                             String benchmarkItemId,
                             int benchmarkCount,
                             WageringSeatRole[] roles,
                             boolean[] confirmed,
                             List<WageringItemEntry>[] escrows,
                             List<WageringItemEntry> sharedPot) {
        restoreState(
            matchActive, mode, handNumber, completedAgariHands, drawRolloverCount, targetHands,
            windowActive, windowTicksRemaining, benchmarkItemId, benchmarkCount,
            roles, confirmed, escrows, null, sharedPot
        );
    }

    public void restoreState(boolean matchActive,
                             WageringMode mode,
                             int handNumber,
                             int completedAgariHands,
                             int drawRolloverCount,
                             int targetHands,
                             boolean windowActive,
                             int windowTicksRemaining,
                             String benchmarkItemId,
                             int benchmarkCount,
                             WageringSeatRole[] roles,
                             boolean[] confirmed,
                             List<WageringItemEntry>[] escrows,
                             List<WageringItemEntry>[] seatLoans,
                             List<WageringItemEntry> sharedPot) {
        reset();
        this.matchActive = matchActive;
        this.mode = mode == null ? WageringMode.NONE : mode;
        this.handNumber = Math.max(0, handNumber);
        this.completedAgariHands = Math.max(0, completedAgariHands);
        this.drawRolloverCount = Math.max(0, drawRolloverCount);
        this.targetHands = Math.max(1, targetHands);
        this.windowActive = windowActive;
        this.windowTicksRemaining = Math.max(0, windowTicksRemaining);
        this.benchmarkItemId = benchmarkItemId == null ? "" : benchmarkItemId;
        this.benchmarkCount = Math.max(0, benchmarkCount);
        for (int s = 0; s < 4; s++) {
            if (roles != null && s < roles.length && roles[s] != null) {
                this.seatRoles[s] = roles[s];
            }
            if (confirmed != null && s < confirmed.length) {
                this.seatConfirmed[s] = confirmed[s];
            }
            if (escrows != null && s < escrows.length && escrows[s] != null) {
                addEntriesToList(this.seatEscrow[s], escrows[s]);
            }
            if (seatLoans != null && s < seatLoans.length && seatLoans[s] != null) {
                addEntriesToList(this.seatLoanEscrow[s], seatLoans[s]);
            }
            List<WageringItemEntry> restoredReal = subtractEntries(this.seatEscrow[s], this.seatLoanEscrow[s]);
            if (!restoredReal.isEmpty()) {
                addEntriesToList(this.seatRealEscrow[s], restoredReal);
            }
        }
        if (sharedPot != null) {
            addEntriesToList(this.sharedPotCarryover, sharedPot);
        }
    }

    private static List<WageringItemEntry> subtractEntries(List<WageringItemEntry> total, List<WageringItemEntry> loans) {
        if (total == null || total.isEmpty()) {
            return Collections.emptyList();
        }
        if (loans == null || loans.isEmpty()) {
            return WageringItemEntry.mergeByItemId(total);
        }
        List<WageringItemEntry> mergedTotal = WageringItemEntry.mergeByItemId(total);
        List<WageringItemEntry> mergedLoans = WageringItemEntry.mergeByItemId(loans);
        List<WageringItemEntry> out = new ArrayList<WageringItemEntry>(mergedTotal.size());
        for (int i = 0; i < mergedTotal.size(); i++) {
            WageringItemEntry e = mergedTotal.get(i);
            int rem = e.getCount();
            for (int j = 0; j < mergedLoans.size(); j++) {
                WageringItemEntry l = mergedLoans.get(j);
                if (e.getItemId().equals(l.getItemId())) {
                    rem = Math.max(0, rem - l.getCount());
                }
            }
            if (rem > 0) {
                out.add(e.withCount(rem));
            }
        }
        return out;
    }

    public boolean isMatchActive() {
        return matchActive;
    }

    public WageringMode getMode() {
        return mode;
    }

    public int getHandNumber() {
        return handNumber;
    }

    public int getCompletedAgariHands() {
        return completedAgariHands;
    }

    public int getDrawRolloverCount() {
        return drawRolloverCount;
    }

    public int getTargetHands() {
        return targetHands;
    }

    public boolean isWindowActive() {
        return windowActive;
    }

    public int getWindowTicksRemaining() {
        return windowTicksRemaining;
    }

    public String getBenchmarkItemId() {
        return benchmarkItemId;
    }

    public int getBenchmarkCount() {
        return benchmarkCount;
    }

    public WageringSeatRole getSeatRole(int seat) {
        return (seat >= 0 && seat < 4) ? seatRoles[seat] : WageringSeatRole.AI;
    }

    public boolean isSeatConfirmed(int seat) {
        return seat >= 0 && seat < 4 && seatConfirmed[seat];
    }

    public boolean isSeatFolded(int seat) {
        return seat >= 0 && seat < 4 && seatRoles[seat] == WageringSeatRole.HUMAN_FOLDED;
    }

    public boolean needsConfirmation(int seat) {
        return matchActive && windowActive && seat >= 0 && seat < 4
            && seatRoles[seat] == WageringSeatRole.HUMAN_ACTIVE && !seatConfirmed[seat];
    }

    public int getActiveHumanCount() {
        int c = 0;
        for (int s = 0; s < 4; s++) {
            if (seatRoles[s] == WageringSeatRole.HUMAN_ACTIVE) {
                c++;
            }
        }
        return c;
    }

    public int getAiCount() {
        int c = 0;
        for (int s = 0; s < 4; s++) {
            if (seatRoles[s] == WageringSeatRole.AI) {
                c++;
            }
        }
        return c;
    }
}
