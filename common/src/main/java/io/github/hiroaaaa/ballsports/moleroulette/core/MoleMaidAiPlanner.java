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

    private static final int DEFAULT_THINK_TICKS = 18;

    private final MoleMaidPersonality personality;
    private final Random rng;
    private long nextActionTime = 0L;
    private int decoyPlacedRound = -1;
    private int decoyHoleChosen = -1;
    private boolean actedMalletThisTurn = false;
    private int lastRoundPhaseKey = -1;

    public MoleMaidAiPlanner(MoleMaidPersonality personality, Random rng) {
        this.personality = personality != null ? personality : MoleMaidPersonality.CLEVER;
        this.rng = rng != null ? rng : new Random();
    }

    public MoleMaidPersonality getPersonality() {
        return personality;
    }

    public void reset() {
        nextActionTime = 0L;
        decoyPlacedRound = -1;
        decoyHoleChosen = -1;
        actedMalletThisTurn = false;
        lastRoundPhaseKey = -1;
    }

    public PlanAction plan(MoleViewSnapshot view, long worldTime, String modelId) {
        if (view == null || view.viewerSide < 0 || !view.phase.isRunning()) {
            return PlanAction.waitNow();
        }
        int roundPhaseKey = view.roundNumber * 16 + view.phase.ordinal();
        if (roundPhaseKey != lastRoundPhaseKey) {
            lastRoundPhaseKey = roundPhaseKey;
            actedMalletThisTurn = false;
            nextActionTime = worldTime + thinkingDelay();
        }
        if (worldTime < nextActionTime) {
            return PlanAction.waitNow();
        }
        if (view.phase == MolePhase.HIDE_PHASE && view.viewerRole == MoleRole.HIDER) {
            return planHideTurn(view, worldTime);
        }
        if (view.phase == MolePhase.ATTACK_PHASE && view.viewerRole == MoleRole.ATTACKER) {
            return planAttackTurn(view, worldTime, modelId);
        }
        return PlanAction.waitNow();
    }

    private long thinkingDelay() {
        switch (personality) {
            case RECKLESS: return 10 + rng.nextInt(10);
            case AIRHEAD: return 18 + rng.nextInt(16);
            case CAUTIOUS: return 22 + rng.nextInt(14);
            case CUNNING: return 16 + rng.nextInt(12);
            case CLEVER:
            default: return DEFAULT_THINK_TICKS + rng.nextInt(10);
        }
    }

    private PlanAction planHideTurn(MoleViewSnapshot view, long worldTime) {
        int me = view.viewerSide;
        int opp = 1 - me;
        int myHp = view.hp[me];

        int carrotSlot = view.findItemSlot(me, MoleItemType.HEALING_CARROT);
        if (carrotSlot >= 0 && myHp < MoleRouletteEngine.MAX_HP) {
            boolean wantHeal = personality == MoleMaidPersonality.AIRHEAD
                    || (personality == MoleMaidPersonality.RECKLESS ? myHp <= 3 : myHp <= 4);
            if (wantHeal) {
                nextActionTime = worldTime + 12;
                return PlanAction.useItem(carrotSlot, -1);
            }
        }

        int dollSlot = view.findItemSlot(me, MoleItemType.SUBSTITUTE_DOLL);
        if (dollSlot >= 0 && !view.substituteVisibleToViewer) {
            boolean highThreat = myHp <= 3 || view.hasItem(opp, MoleItemType.HEAVY_MALLET);
            if (highThreat || rng.nextDouble() < personality.defenseBias) {
                nextActionTime = worldTime + 12;
                return PlanAction.useItem(dollSlot, -1);
            }
        }

        int helmetSlot = view.findItemSlot(me, MoleItemType.SAFETY_HELMET);
        if (helmetSlot >= 0 && !view.helmetActive[me]) {
            if (personality == MoleMaidPersonality.CAUTIOUS || personality == MoleMaidPersonality.CLEVER
                    || myHp <= 4 || rng.nextDouble() < personality.defenseBias * 0.75) {
                nextActionTime = worldTime + 12;
                return PlanAction.useItem(helmetSlot, -1);
            }
        }

        int bellSlot = view.findItemSlot(me, MoleItemType.DECOY_BELL);
        if (bellSlot >= 0 && decoyPlacedRound != view.roundNumber) {
            double bellChance = personality == MoleMaidPersonality.CUNNING ? 0.95
                    : (personality == MoleMaidPersonality.CLEVER ? 0.85 : 0.60);
            if (rng.nextDouble() < bellChance) {
                int decoyTarget = pickDecoyHole(view, opp);
                if (decoyTarget >= 0) {
                    decoyPlacedRound = view.roundNumber;
                    decoyHoleChosen = decoyTarget;
                    nextActionTime = worldTime + 12;
                    return PlanAction.useItem(bellSlot, decoyTarget);
                }
            }
        }

        int chosen = pickHideHole(view, opp);
        return PlanAction.hideIn(chosen);
    }

    private PlanAction planAttackTurn(MoleViewSnapshot view, long worldTime, String modelId) {
        int me = view.viewerSide;
        int opp = 1 - me;
        int myHp = view.hp[me];
        int openCandidates = countOpenUnexcluded(view);

        int carrotSlot = view.findItemSlot(me, MoleItemType.HEALING_CARROT);
        if (carrotSlot >= 0 && myHp < MoleRouletteEngine.MAX_HP
                && (myHp <= 2 || (personality != MoleMaidPersonality.RECKLESS && myHp <= 4))) {
            nextActionTime = worldTime + 12;
            return PlanAction.useItem(carrotSlot, -1);
        }

        int magSlot = view.findItemSlot(me, MoleItemType.MAGNIFYING_GLASS);
        if (magSlot >= 0 && openCandidates >= 2 && rng.nextDouble() < personality.infoDiscipline + 0.05) {
            nextActionTime = worldTime + 14;
            return PlanAction.useItem(magSlot, -1);
        }

        int boardSlot = view.findItemSlot(me, MoleItemType.HOLE_BOARD);
        if (boardSlot >= 0 && view.pendingBlockedHole < 0) {
            int boardTarget = pickMostFrequentHideHole(view, opp, -1);
            if (personality == MoleMaidPersonality.AIRHEAD) {
                boardTarget = rng.nextInt(MoleRouletteGeometry.HOLE_COUNT);
            }
            nextActionTime = worldTime + 12;
            return PlanAction.useItem(boardSlot, boardTarget);
        }

        int helmetSlot = view.findItemSlot(me, MoleItemType.SAFETY_HELMET);
        if (helmetSlot >= 0 && !view.helmetActive[me]
                && (myHp <= 2 || (personality == MoleMaidPersonality.CAUTIOUS && openCandidates >= 2))) {
            nextActionTime = worldTime + 12;
            return PlanAction.useItem(helmetSlot, -1);
        }

        int malletSlot = view.findItemSlot(me, MoleItemType.HEAVY_MALLET);
        if (malletSlot >= 0 && !view.heavyMalletActive) {
            boolean highConfidence = openCandidates == 1 || (openCandidates == 2 && !view.hasItem(opp, MoleItemType.SUBSTITUTE_DOLL));
            boolean fireMallet = highConfidence
                    || (openCandidates == 2 && (personality == MoleMaidPersonality.CLEVER || personality == MoleMaidPersonality.CUNNING))
                    || rng.nextDouble() < personality.blindMalletRate;
            if (fireMallet && !actedMalletThisTurn) {
                actedMalletThisTurn = true;
                nextActionTime = worldTime + 10;
                return PlanAction.useItem(malletSlot, -1);
            }
        }

        int targetHole = pickAttackHole(view, opp);
        AnimationVariant variant = MoleMaidAnimHook.selectVariant(modelId, true, false, false);
        return PlanAction.attack(targetHole, variant);
    }

    private int pickDecoyHole(MoleViewSnapshot view, int opp) {
        List<Integer> open = new ArrayList<Integer>(MoleRouletteGeometry.HOLE_COUNT);
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            if (!view.isHoleBlocked(h)) {
                open.add(Integer.valueOf(h));
            }
        }
        if (open.size() < 2) {
            return -1;
        }
        if (personality == MoleMaidPersonality.CUNNING || personality == MoleMaidPersonality.CLEVER) {
            int best = open.get(0).intValue();
            int bestScore = -1;
            for (int i = 0; i < open.size(); i++) {
                int h = open.get(i).intValue();
                int score = view.publicAttackHistory[opp][h];
                if (score > bestScore) {
                    bestScore = score;
                    best = h;
                }
            }
            return best;
        }
        return open.get(rng.nextInt(open.size())).intValue();
    }

    private int pickHideHole(MoleViewSnapshot view, int opp) {
        List<Integer> valid = new ArrayList<Integer>(MoleRouletteGeometry.HOLE_COUNT);
        int avoidDecoy = (decoyPlacedRound == view.roundNumber) ? decoyHoleChosen : -1;
        if (avoidDecoy >= 0 && !view.isHoleBlocked(avoidDecoy)
                && (personality == MoleMaidPersonality.CUNNING || personality == MoleMaidPersonality.CLEVER)
                && rng.nextDouble() < .3) return avoidDecoy;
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
            return 0;
        }
        if (personality == MoleMaidPersonality.AIRHEAD || valid.size() == 1) {
            return valid.get(rng.nextInt(valid.size())).intValue();
        }
        double[] weights = new double[valid.size()];
        double total = 0.0;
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

    private int pickAttackHole(MoleViewSnapshot view, int opp) {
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
            return candidates.get(rng.nextInt(candidates.size())).intValue();
        }
        double[] weights = new double[candidates.size()];
        double total = 0.0;
        for (int i = 0; i < candidates.size(); i++) {
            int h = candidates.get(i).intValue();
            double w = 1.5;
            int freq = view.publicHideHistory[opp][h];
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
        int best = 0;
        int bestScore = -1;
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            if (h == exclude) continue;
            int score = view.publicHideHistory[opp][h];
            if (score > bestScore) {
                bestScore = score;
                best = h;
            }
        }
        return best;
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
