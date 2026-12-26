package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Pure, strictly non-cheating Mole Roulette AI planner for Touhou Little Maid.
 *
 * <p>Fairness guarantee: this class lives in {@code core/} with zero reference to
 * {@link MoleRouletteEngine}. It only ever inspects a role-scoped {@link MoleViewSnapshot}
 * created via {@code engine.createView(maidSide)}, which omits the opponent's secret
 * {@code hiddenHole} during {@link MolePhase#HIDE_PHASE} and {@link MolePhase#ATTACK_PHASE}.
 */
public final class MoleMaidAiPlanner {
    public enum ActionKind {
        WAIT,
        USE_ITEM,
        CONFIRM_HIDE,
        ATTACK_HOLE
    }

    public static final class PlanAction {
        public final ActionKind kind;
        public final int slot;
        public final int targetHole;
        public final AnimationVariant variant;

        public PlanAction(ActionKind kind, int slot, int targetHole, AnimationVariant variant) {
            this.kind = kind;
            this.slot = slot;
            this.targetHole = targetHole;
            this.variant = variant == null ? AnimationVariant.STANDARD : variant;
        }

        public static PlanAction waitNow() {
            return new PlanAction(ActionKind.WAIT, -1, -1, AnimationVariant.STANDARD);
        }

        public static PlanAction useItem(int slot, int targetHole) {
            return new PlanAction(ActionKind.USE_ITEM, slot, targetHole, AnimationVariant.STANDARD);
        }

        public static PlanAction hideIn(int hole) {
            return new PlanAction(ActionKind.CONFIRM_HIDE, -1, hole, AnimationVariant.STANDARD);
        }

        public static PlanAction attack(int hole, AnimationVariant variant) {
            return new PlanAction(ActionKind.ATTACK_HOLE, -1, hole, variant);
        }
    }

    private static final int DEFAULT_THINK_TICKS = 26;

    /**
     * Post-item pacing pause (20 TPS ticks) matched to measured {@code mole_item_*} voice durations
     * so follow-up actions never drown out the maid's item callout.
     */
    public static int itemPostDelay(MoleItemType item) {
        if (item == null) {
            return 16;
        }
        switch (item) {
            case MAGNIFYING_GLASS: return 36;
            case HEALING_CARROT: return 34;
            case HEAVY_MALLET: return 32;
            case HOLE_BOARD: return 30;
            case DECOY_BELL: return 30;
            case STEAL_GLOVE: return 28;
            case TREMOR_DRUM: return 30;
            case THORN_VEST: return 32;
            case FORTUNE_DICE: return 32;
            case SAFETY_HELMET: return 16;
            case SUBSTITUTE_DOLL: return 14;
            default: return 22;
        }
    }

    private final MoleMaidPersonality personality;
    private MoleAiDifficulty difficulty;
    private final Random rng;
    private long nextActionTime = 0L;
    private int decoyPlacedRound = -1;
    private int decoyHoleChosen = -1;
    private boolean actedMalletThisTurn = false;
    private boolean triedBlindDrum;
    private int lastRoundPhaseKey = -1;

    public MoleMaidAiPlanner(MoleMaidPersonality personality, Random rng) {
        this(personality, MoleAiDifficulty.NORMAL, rng);
    }

    public MoleMaidAiPlanner(MoleMaidPersonality personality, MoleAiDifficulty difficulty, Random rng) {
        this.personality = personality != null ? personality : MoleMaidPersonality.CLEVER;
        this.difficulty = difficulty != null ? difficulty : MoleAiDifficulty.NORMAL;
        this.rng = rng != null ? rng : new Random();
    }

    public MoleMaidPersonality getPersonality() {
        return personality;
    }

    public MoleAiDifficulty getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(MoleAiDifficulty difficulty) {
        this.difficulty = difficulty != null ? difficulty : MoleAiDifficulty.NORMAL;
    }

    public void reset() {
        nextActionTime = 0L;
        decoyPlacedRound = -1;
        decoyHoleChosen = -1;
        actedMalletThisTurn = false;
        lastRoundPhaseKey = -1;
    }

    public PlanAction plan(MoleViewSnapshot view, long worldTime, String modelId) {
        return plan(view, this.difficulty, worldTime, modelId);
    }

    public boolean needsView(int round, MolePhase phase, long worldTime) {
        return round * 16 + phase.ordinal() != lastRoundPhaseKey || worldTime >= nextActionTime;
    }

    public PlanAction plan(MoleViewSnapshot view, MoleAiDifficulty activeDifficulty, long worldTime, String modelId) {
        if (view == null || view.viewerSide < 0 || !view.phase.isRunning()) {
            return PlanAction.waitNow();
        }
        MoleAiDifficulty diff = activeDifficulty != null ? activeDifficulty : this.difficulty;
        int roundPhaseKey = view.roundNumber * 16 + view.phase.ordinal();
        if (roundPhaseKey != lastRoundPhaseKey) {
            lastRoundPhaseKey = roundPhaseKey;
            actedMalletThisTurn = false;
            triedBlindDrum = false;
            nextActionTime = worldTime + thinkingDelay(diff);
        }
        if (worldTime < nextActionTime) {
            return PlanAction.waitNow();
        }
        if (view.phase == MolePhase.HIDE_PHASE && view.viewerRole == MoleRole.HIDER) {
            return planHideTurn(view, diff, worldTime);
        }
        if (view.phase == MolePhase.HIDE_PHASE && view.viewerRole == MoleRole.ATTACKER) {
            // Decide once per hiding phase, regardless of how long the hider takes.
            nextActionTime = Long.MAX_VALUE;
            int boardSlot = view.findItemSlot(view.viewerSide, MoleItemType.HOLE_BOARD);
            if (boardSlot >= 0 && view.blockedHole < 0 && diff != MoleAiDifficulty.EASY && rng.nextDouble() < 0.35) {
                int target = pickMostFrequentHideHole(view, 1 - view.viewerSide, -1);
                return PlanAction.useItem(boardSlot, target);
            }
            return PlanAction.waitNow();
        }
        if (view.phase == MolePhase.ATTACK_PHASE && view.viewerRole == MoleRole.ATTACKER) {
            return planAttackTurn(view, diff, worldTime, modelId);
        }
        return PlanAction.waitNow();
    }

    private long thinkingDelay(MoleAiDifficulty diff) {
        if (diff == MoleAiDifficulty.EASY) {
            return 30 + rng.nextInt(16);
        }
        if (diff == MoleAiDifficulty.HARD) {
            return 22 + rng.nextInt(10);
        }
        switch (personality) {
            case RECKLESS: return 20 + rng.nextInt(10);
            case AIRHEAD: return 26 + rng.nextInt(14);
            case CAUTIOUS: return 28 + rng.nextInt(12);
            case CUNNING: return 24 + rng.nextInt(12);
            case CLEVER:
            default: return DEFAULT_THINK_TICKS + rng.nextInt(10);
        }
    }

    private PlanAction planHideTurn(MoleViewSnapshot view, MoleAiDifficulty diff, long worldTime) {
        int me = view.viewerSide;
        int opp = 1 - me;
        int myHp = view.hp[me];
        int maxHp = Math.max(1, view.maxHp);
        double myHpRatio = (double) myHp / maxHp;
        boolean oppHasMallet = view.hasItem(opp, MoleItemType.HEAVY_MALLET);

        int carrotSlot = view.findItemSlot(me, MoleItemType.HEALING_CARROT);
        if (carrotSlot >= 0 && myHp < maxHp) {
            boolean wantHeal;
            if (diff == MoleAiDifficulty.EASY) {
                wantHeal = myHpRatio <= 0.50 && rng.nextDouble() < 0.55;
            } else if (diff == MoleAiDifficulty.HARD) {
                wantHeal = myHpRatio <= 0.67 || (myHpRatio <= 0.85 && oppHasMallet);
            } else {
                wantHeal = personality == MoleMaidPersonality.AIRHEAD
                        || (personality == MoleMaidPersonality.RECKLESS ? myHpRatio <= 0.50 : myHpRatio <= 0.67);
            }
            if (wantHeal) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.HEALING_CARROT);
                return PlanAction.useItem(carrotSlot, -1);
            }
        }

        int stealSlot = view.findItemSlot(me, MoleItemType.STEAL_GLOVE);
        if (stealSlot >= 0 && view.items[opp].length > 0) {
            double pScale = 0.85 + 0.15 * personality.value(MoleItemType.STEAL_GLOVE);
            double stealChance = Math.min(0.96, (diff == MoleAiDifficulty.EASY ? 0.40 : (diff == MoleAiDifficulty.HARD ? 0.90 : 0.68)) * pScale);
            if (rng.nextDouble() < stealChance) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.STEAL_GLOVE);
                return PlanAction.useItem(stealSlot, -1);
            }
        }

        int diceSlot = view.findItemSlot(me, MoleItemType.FORTUNE_DICE);
        if (diceSlot >= 0 && (diff == MoleAiDifficulty.EASY || myHpRatio <= 0.75 || view.items[me].length <= 2)) {
            double diceChance = diff == MoleAiDifficulty.EASY ? 0.50 : (diff == MoleAiDifficulty.HARD ? 0.55 : 0.60);
            if (rng.nextDouble() < diceChance) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.FORTUNE_DICE);
                return PlanAction.useItem(diceSlot, -1);
            }
        }

        int dollSlot = view.findItemSlot(me, MoleItemType.SUBSTITUTE_DOLL);
        if (dollSlot >= 0 && !view.substituteVisibleToViewer) {
            boolean useDoll;
            if (diff == MoleAiDifficulty.EASY) {
                useDoll = rng.nextDouble() < 0.35;
            } else if (diff == MoleAiDifficulty.HARD) {
                useDoll = myHpRatio <= 0.50 || oppHasMallet || (myHpRatio <= 0.67 && rng.nextDouble() < 0.70);
            } else {
                boolean highThreat = myHpRatio <= 0.50 || oppHasMallet;
                useDoll = highThreat || rng.nextDouble() < personality.defenseBias;
            }
            if (useDoll) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.SUBSTITUTE_DOLL);
                return PlanAction.useItem(dollSlot, -1);
            }
        }

        int thornSlot = view.findItemSlot(me, MoleItemType.THORN_VEST);
        if (thornSlot >= 0 && !view.thornVestVisibleToViewer && !view.helmetActive[me]) {
            boolean useThorn = diff == MoleAiDifficulty.EASY ? rng.nextDouble() < 0.45
                    : (diff == MoleAiDifficulty.HARD ? (view.hp[opp] <= 2 || myHpRatio <= 0.67 || !view.substituteVisibleToViewer)
                    : (myHpRatio <= 0.67 || rng.nextDouble() < personality.defenseBias * 0.85));
            if (useThorn) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.THORN_VEST);
                return PlanAction.useItem(thornSlot, -1);
            }
        }

        int helmetSlot = view.findItemSlot(me, MoleItemType.SAFETY_HELMET);
        if (helmetSlot >= 0 && !view.helmetActive[me] && !view.thornVestVisibleToViewer) {
            boolean useHelm;
            if (diff == MoleAiDifficulty.EASY) {
                useHelm = rng.nextDouble() < 0.35;
            } else if (diff == MoleAiDifficulty.HARD) {
                useHelm = myHpRatio <= 0.67 || oppHasMallet || !view.substituteVisibleToViewer;
            } else {
                useHelm = personality == MoleMaidPersonality.CAUTIOUS || personality == MoleMaidPersonality.CLEVER
                        || myHpRatio <= 0.67 || rng.nextDouble() < personality.defenseBias * 0.75;
            }
            if (useHelm) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.SAFETY_HELMET);
                return PlanAction.useItem(helmetSlot, -1);
            }
        }

        int bellSlot = view.findItemSlot(me, MoleItemType.DECOY_BELL);
        if (bellSlot >= 0 && decoyPlacedRound != view.roundNumber) {
            double bellChance = diff == MoleAiDifficulty.EASY ? 0.45
                    : diff == MoleAiDifficulty.HARD ? (personality == MoleMaidPersonality.CUNNING || personality == MoleMaidPersonality.CLEVER ? 0.95 : 0.85)
                    : (personality == MoleMaidPersonality.CUNNING ? 0.95
                    : (personality == MoleMaidPersonality.CLEVER ? 0.85 : 0.60));
            if (rng.nextDouble() < bellChance) {
                int decoyTarget = pickDecoyHole(view, opp, diff);
                if (decoyTarget >= 0) {
                    decoyPlacedRound = view.roundNumber;
                    decoyHoleChosen = decoyTarget;
                    nextActionTime = worldTime + itemPostDelay(MoleItemType.DECOY_BELL);
                    return PlanAction.useItem(bellSlot, decoyTarget);
                }
            }
        }

        int chosen = pickHideHole(view, opp, diff);
        return PlanAction.hideIn(chosen);
    }

    private PlanAction planAttackTurn(MoleViewSnapshot view, MoleAiDifficulty diff, long worldTime, String modelId) {
        int me = view.viewerSide;
        int opp = 1 - me;
        int myHp = view.hp[me];
        int maxHp = Math.max(1, view.maxHp);
        double myHpRatio = (double) myHp / maxHp;
        int oppHp = view.hp[opp];
        int openCandidates = countOpenUnexcluded(view);

        int carrotSlot = view.findItemSlot(me, MoleItemType.HEALING_CARROT);
        if (carrotSlot >= 0 && myHp < maxHp) {
            boolean wantHeal = diff == MoleAiDifficulty.EASY
                    ? (myHpRatio <= 0.34 && rng.nextDouble() < 0.50)
                    : diff == MoleAiDifficulty.HARD
                    ? (myHpRatio <= 0.50 || (!view.helmetActive[me] && myHpRatio <= 0.67))
                    : (myHpRatio <= 0.34 || (personality != MoleMaidPersonality.RECKLESS && myHpRatio <= 0.67));
            if (wantHeal) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.HEALING_CARROT);
                return PlanAction.useItem(carrotSlot, -1);
            }
        }

        int stealSlot = view.findItemSlot(me, MoleItemType.STEAL_GLOVE);
        if (stealSlot >= 0 && view.items[opp].length > 0) {
            double stealChance = diff == MoleAiDifficulty.EASY ? 0.45 : (diff == MoleAiDifficulty.HARD ? 0.92 : 0.75);
            if (rng.nextDouble() < stealChance) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.STEAL_GLOVE);
                return PlanAction.useItem(stealSlot, -1);
            }
        }

        int drumSlot = view.findItemSlot(me, MoleItemType.TREMOR_DRUM);
        boolean visibleDefense = view.helmetActive[opp] || view.suspiciousMask != 0;
        if (drumSlot >= 0 && (visibleDefense || (openCandidates == 1 && !triedBlindDrum))) {
            double drumChance = diff == MoleAiDifficulty.EASY ? 0.50 : 0.85;
            if (rng.nextDouble() < drumChance) {
                if (!visibleDefense) triedBlindDrum = true;
                nextActionTime = worldTime + itemPostDelay(MoleItemType.TREMOR_DRUM);
                return PlanAction.useItem(drumSlot, -1);
            }
        }

        int diceSlot = view.findItemSlot(me, MoleItemType.FORTUNE_DICE);
        if (diceSlot >= 0 && (diff == MoleAiDifficulty.EASY || myHpRatio <= 0.80 || !view.attackerDiceBonus)) {
            double diceChance = diff == MoleAiDifficulty.EASY ? 0.50 : (diff == MoleAiDifficulty.HARD ? 0.60 : 0.58);
            if (rng.nextDouble() < diceChance) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.FORTUNE_DICE);
                return PlanAction.useItem(diceSlot, -1);
            }
        }

        int magSlot = view.findItemSlot(me, MoleItemType.MAGNIFYING_GLASS);
        if (magSlot >= 0 && openCandidates >= 2) {
            double magChance = diff == MoleAiDifficulty.EASY ? 0.45
                    : diff == MoleAiDifficulty.HARD ? 1.0
                    : (personality.infoDiscipline + 0.05);
            if (rng.nextDouble() < magChance) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.MAGNIFYING_GLASS);
                return PlanAction.useItem(magSlot, -1);
            }
        }

        int boardSlot = view.findItemSlot(me, MoleItemType.HOLE_BOARD);
        if (boardSlot >= 0 && view.blockedHole < 0 && openCandidates > 1) {
            boolean useBoard = diff != MoleAiDifficulty.EASY || rng.nextDouble() < 0.55;
            if (useBoard) {
                int boardTarget = (diff == MoleAiDifficulty.EASY || (diff == MoleAiDifficulty.NORMAL && personality == MoleMaidPersonality.AIRHEAD))
                        ? rng.nextInt(MoleRouletteGeometry.HOLE_COUNT)
                        : pickMostFrequentHideHole(view, opp, -1);
                nextActionTime = worldTime + itemPostDelay(MoleItemType.HOLE_BOARD);
                return PlanAction.useItem(boardSlot, boardTarget);
            }
        }

        int helmetSlot = view.findItemSlot(me, MoleItemType.SAFETY_HELMET);
        if (helmetSlot >= 0 && !view.helmetActive[me]) {
            boolean useHelm = diff == MoleAiDifficulty.EASY
                    ? rng.nextDouble() < 0.30
                    : diff == MoleAiDifficulty.HARD
                    ? (myHpRatio <= 0.34 || (myHpRatio <= 0.50 && openCandidates >= 2))
                    : (myHpRatio <= 0.34 || (personality == MoleMaidPersonality.CAUTIOUS && openCandidates >= 2));
            if (useHelm) {
                nextActionTime = worldTime + itemPostDelay(MoleItemType.SAFETY_HELMET);
                return PlanAction.useItem(helmetSlot, -1);
            }
        }

        int malletSlot = view.findItemSlot(me, MoleItemType.HEAVY_MALLET);
        if (malletSlot >= 0 && !view.heavyMalletActive) {
            boolean fireMallet;
            if (diff == MoleAiDifficulty.EASY) {
                fireMallet = rng.nextDouble() < 0.35;
            } else if (diff == MoleAiDifficulty.HARD) {
                boolean hasMoreMag = view.findItemSlot(me, MoleItemType.MAGNIFYING_GLASS) >= 0 && openCandidates >= 2;
                boolean lethalSwing = oppHp <= 3 && openCandidates <= 2;
                fireMallet = !hasMoreMag && (openCandidates == 1
                        || (openCandidates == 2 && !view.hasItem(opp, MoleItemType.SUBSTITUTE_DOLL))
                        || lethalSwing);
            } else {
                boolean highConfidence = openCandidates == 1 || (openCandidates == 2 && !view.hasItem(opp, MoleItemType.SUBSTITUTE_DOLL));
                fireMallet = highConfidence
                        || (openCandidates == 2 && (personality == MoleMaidPersonality.CLEVER || personality == MoleMaidPersonality.CUNNING))
                        || rng.nextDouble() < personality.blindMalletRate;
            }
            if (fireMallet && !actedMalletThisTurn) {
                actedMalletThisTurn = true;
                nextActionTime = worldTime + itemPostDelay(MoleItemType.HEAVY_MALLET);
                return PlanAction.useItem(malletSlot, -1);
            }
        }

        int targetHole = pickAttackHole(view, opp, diff);
        AnimationVariant variant = MoleMaidAnimHook.selectVariant(modelId, true, false, false);
        return PlanAction.attack(targetHole, variant);
    }

    private int pickDecoyHole(MoleViewSnapshot view, int opp, MoleAiDifficulty diff) {
        List<Integer> open = new ArrayList<Integer>(MoleRouletteGeometry.HOLE_COUNT);
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            if (!view.isHoleBlocked(h)) {
                open.add(Integer.valueOf(h));
            }
        }
        if (open.size() < 2) {
            return -1;
        }
        if (diff == MoleAiDifficulty.HARD || (diff == MoleAiDifficulty.NORMAL
                && (personality == MoleMaidPersonality.CUNNING || personality == MoleMaidPersonality.CLEVER))) {
            // Break ties uniformly at random so round 1 never biases toward hole 0.
            int bestScore = -1;
            List<Integer> bestHoles = new ArrayList<Integer>(open.size());
            for (int i = 0; i < open.size(); i++) {
                int h = open.get(i).intValue();
                int score = view.publicAttackHistory[opp][h];
                if (score > bestScore) {
                    bestScore = score;
                    bestHoles.clear();
                    bestHoles.add(Integer.valueOf(h));
                } else if (score == bestScore) {
                    bestHoles.add(Integer.valueOf(h));
                }
            }
            return bestHoles.get(rng.nextInt(bestHoles.size())).intValue();
        }
        return open.get(rng.nextInt(open.size())).intValue();
    }

    private int pickHideHole(MoleViewSnapshot view, int opp, MoleAiDifficulty diff) {
        List<Integer> open = new ArrayList<Integer>(MoleRouletteGeometry.HOLE_COUNT);
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            if (!view.isHoleBlocked(h)) {
                open.add(Integer.valueOf(h));
            }
        }
        if (open.isEmpty()) {
            return 0;
        }
        if (diff == MoleAiDifficulty.EASY) {
            // Easy hides purely uniformly with no history tracking.
            return open.get(rng.nextInt(open.size())).intValue();
        }

        List<Integer> valid = new ArrayList<Integer>(MoleRouletteGeometry.HOLE_COUNT);
        int avoidDecoy = (decoyPlacedRound == view.roundNumber) ? decoyHoleChosen : -1;
        double bluffChance = diff == MoleAiDifficulty.HARD ? 0.35 : 0.30;
        if (avoidDecoy >= 0 && !view.isHoleBlocked(avoidDecoy)
                && (personality == MoleMaidPersonality.CUNNING || personality == MoleMaidPersonality.CLEVER)
                && rng.nextDouble() < bluffChance) {
            return avoidDecoy;
        }
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            if (!view.isHoleBlocked(h) && h != avoidDecoy && !view.isHoleSuspicious(h)) {
                valid.add(Integer.valueOf(h));
            }
        }
        if (valid.isEmpty()) {
            for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
                if (!view.isHoleBlocked(h) && !view.isHoleSuspicious(h)) {
                    valid.add(Integer.valueOf(h));
                }
            }
        }
        if (valid.isEmpty()) {
            return open.get(rng.nextInt(open.size())).intValue();
        }
        if (valid.size() == 1 || (diff == MoleAiDifficulty.NORMAL && personality == MoleMaidPersonality.AIRHEAD)) {
            return valid.get(rng.nextInt(valid.size())).intValue();
        }
        double[] weights = new double[valid.size()];
        double total = 0.0;
        if (diff == MoleAiDifficulty.HARD) {
            int totalAtk = 0;
            for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
                totalAtk += view.publicAttackHistory[opp][h];
            }
            for (int i = 0; i < valid.size(); i++) {
                int h = valid.get(i).intValue();
                double atkRate = (view.publicAttackHistory[opp][h] + 1.5) / (totalAtk + 4.5);
                double w = Math.pow(1.0 / atkRate, 1.35);
                if (h == view.lastRevealedHideHole) {
                    w *= (personality == MoleMaidPersonality.RECKLESS ? 1.1 : 0.72);
                }
                weights[i] = Math.max(0.10, w);
                total += weights[i];
            }
            return weightedPick(valid, weights, total);
        }
        for (int i = 0; i < valid.size(); i++) {
            int h = valid.get(i).intValue();
            double w = 2.0;
            double oppAttackFreq = view.publicAttackHistory[opp][h];
            double myPrevHide = view.publicHideHistory[view.viewerSide][h];
            if (personality == MoleMaidPersonality.CUNNING || personality == MoleMaidPersonality.CLEVER) {
                w = Math.max(0.35, 3.0 - oppAttackFreq * 0.65 - myPrevHide * 0.35);
            } else if (personality == MoleMaidPersonality.CAUTIOUS) {
                w = (h == view.lastRevealedHideHole) ? 0.5 : 2.5;
            } else if (personality == MoleMaidPersonality.RECKLESS) {
                w = (h == view.lastRevealedHideHole) ? 2.8 : 1.4;
            }
            weights[i] = w;
            total += w;
        }
        return weightedPick(valid, weights, total);
    }

    private int pickAttackHole(MoleViewSnapshot view, int opp, MoleAiDifficulty diff) {
        List<Integer> candidates = new ArrayList<Integer>(MoleRouletteGeometry.HOLE_COUNT);
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            if (!view.isHoleBlocked(h) && !view.isHoleExcluded(h)) {
                candidates.add(Integer.valueOf(h));
            }
        }
        if (candidates.isEmpty()) {
            for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
                if (!view.isHoleBlocked(h)) {
                    candidates.add(Integer.valueOf(h));
                }
            }
        }
        if (candidates.isEmpty()) {
            return 0;
        }
        if (candidates.size() == 1) {
            return candidates.get(0).intValue();
        }
        double[] weights = new double[candidates.size()];
        double total = 0.0;
        if (diff == MoleAiDifficulty.EASY) {
            // Uniform random when no bell; gullible when a bell rings.
            for (int i = 0; i < candidates.size(); i++) {
                int h = candidates.get(i).intValue();
                double w = view.isHoleSuspicious(h) ? 3.5 : 1.0;
                weights[i] = w;
                total += w;
            }
            return weightedPick(candidates, weights, total);
        }
        if (diff == MoleAiDifficulty.HARD) {
            // Public-history Bayesian response with Laplace smoothing: stays 33.3% fair vs uniform players,
            // sharply exploits predictable habits while staying mixed against bluffs.
            int totalObs = 0;
            for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
                totalObs += view.publicHideHistory[opp][h];
            }
            for (int i = 0; i < candidates.size(); i++) {
                int h = candidates.get(i).intValue();
                double pHat = (view.publicHideHistory[opp][h] + 0.8) / (totalObs + 2.4);
                double w = Math.pow(pHat, 2.1);
                if (view.isHoleSuspicious(h)) {
                    double bellMult = (personality == MoleMaidPersonality.CLEVER || personality == MoleMaidPersonality.CUNNING)
                            ? 0.72 : (personality == MoleMaidPersonality.CAUTIOUS ? 0.55 : 0.90);
                    w *= bellMult;
                }
                if (h == view.lastRevealedHideHole && totalObs >= 2) {
                    // Mild recency adjustment based solely on public lastRevealedHideHole.
                    w *= (personality == MoleMaidPersonality.RECKLESS ? 1.12 : 0.88);
                }
                weights[i] = Math.max(0.05, w);
                total += weights[i];
            }
            return weightedPick(candidates, weights, total);
        }
        for (int i = 0; i < candidates.size(); i++) {
            int h = candidates.get(i).intValue();
            double w = 1.5;
            // A long streak should not make ordinary opponents permanently deterministic.
            int freq = Math.min(9, view.publicHideHistory[opp][h]);
            boolean susp = view.isHoleSuspicious(h);
            switch (personality) {
                case CLEVER:
                    w = susp ? .65 + freq * .5 : (1.5 + freq * 0.85);
                    break;
                case CUNNING:
                    w = susp ? .85 + freq * .6 : (1.2 + freq * 0.95);
                    break;
                case CAUTIOUS:
                    w = susp ? 0.25 : (1.6 + freq * 0.45);
                    break;
                case RECKLESS:
                    w = susp ? 3.2 : (1.2 + (h == view.lastRevealedHideHole ? 1.0 : 0.0));
                    break;
                case AIRHEAD:
                    w = susp ? 5 : 1;
                    break;
                default:
                    break;
            }
            weights[i] = Math.max(0.05, w);
            total += weights[i];
        }
        return weightedPick(candidates, weights, total);
    }

    private int pickMostFrequentHideHole(MoleViewSnapshot view, int opp, int exclude) {
        int bestScore = -1;
        List<Integer> bestHoles = new ArrayList<Integer>(MoleRouletteGeometry.HOLE_COUNT);
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            if (h == exclude || view.isHoleExcluded(h) || view.isHoleBlocked(h)) continue;
            int score = view.publicHideHistory[opp][h];
            if (score > bestScore) {
                bestScore = score;
                bestHoles.clear();
                bestHoles.add(Integer.valueOf(h));
            } else if (score == bestScore) {
                bestHoles.add(Integer.valueOf(h));
            }
        }
        if (bestHoles.isEmpty()) {
            return rng.nextInt(MoleRouletteGeometry.HOLE_COUNT);
        }
        return bestHoles.get(rng.nextInt(bestHoles.size())).intValue();
    }

    private int countOpenUnexcluded(MoleViewSnapshot view) {
        int c = 0;
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            if (!view.isHoleBlocked(h) && !view.isHoleExcluded(h)) {
                c++;
            }
        }
        return c;
    }

    private int weightedPick(List<Integer> list, double[] weights, double total) {
        double r = rng.nextDouble() * total;
        double acc = 0.0;
        for (int i = 0; i < list.size(); i++) {
            acc += weights[i];
            if (r <= acc) {
                return list.get(i).intValue();
            }
        }
        return list.get(list.size() - 1).intValue();
    }
}
