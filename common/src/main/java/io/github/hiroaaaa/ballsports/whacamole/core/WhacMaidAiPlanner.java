package io.github.hiroaaaa.ballsports.whacamole.core;

import java.util.Random;

/**
 * Pure Java 8 maid AI planner and expressive 6-state animation controller.
 * Scales reaction delay (450ms -> 120ms), bomb recognition (75% -> 98%),
 * and golden mole prioritization across difficulty tiers 0..4.
 */
public final class WhacMaidAiPlanner {
    public static final int STUCK_TELEPORT_TICKS = 40; // 2 seconds

    private static final int[] REACTION_TICKS = {9, 7, 5, 4, 2}; // 450ms -> 100-120ms
    private static final double[] BOMB_AVOID_RATE = {0.75, 0.82, 0.89, 0.94, 0.98};
    private static final double[] GOLDEN_WEIGHT = {1.6, 2.3, 3.1, 4.2, 5.5};
    private static final double[] MISS_CHANCE = {0.10, 0.06, 0.03, 0.015, 0.005};

    private MaidActionState actionState = MaidActionState.NONE;
    private int actionTicks = 0;
    private int targetHole = -1;
    private int lockedCycleId = -1;
    private int decisionDelay = 0;
    private int stuckTicks = 0;
    private int swingCooldown = 0;
    // Cache per-hole bomb identification once per spawn cycle so reaction ticks never re-roll BOMB_AVOID_RATE.
    private final int[] decidedBombCycle = new int[WhacAMoleEngine.GRID_SIZE];
    private final boolean[] decidedBombMistake = new boolean[WhacAMoleEngine.GRID_SIZE];

    public static int clampTier(int tier) {
        if (tier < 0) return 0;
        if (tier > 4) return 4;
        return tier;
    }

    public static int reactionDelayTicks(int tier) {
        return REACTION_TICKS[clampTier(tier)];
    }

    public static double bombAvoidRate(int tier) {
        return BOMB_AVOID_RATE[clampTier(tier)];
    }

    public static double goldenPriorityWeight(int tier) {
        return GOLDEN_WEIGHT[clampTier(tier)];
    }

    public void reset() {
        actionState = MaidActionState.NONE;
        actionTicks = 0;
        targetHole = -1;
        lockedCycleId = -1;
        decisionDelay = 0;
        stuckTicks = 0;
        swingCooldown = 0;
        for (int i = 0; i < decidedBombCycle.length; i++) {
            decidedBombCycle[i] = -1;
            decidedBombMistake[i] = false;
        }
    }

    public void triggerCheer(int durationTicks) {
        actionState = MaidActionState.CHEER;
        actionTicks = Math.max(MaidActionState.CHEER.getDefaultDurationTicks(), durationTicks);
    }

    public void triggerBombedDizzy() {
        actionState = MaidActionState.BOMBED_DIZZY;
        actionTicks = MaidActionState.BOMBED_DIZZY.getDefaultDurationTicks();
        targetHole = -1;
        lockedCycleId = -1;
        decisionDelay = 0;
    }

    public void triggerMissPout() {
        actionState = MaidActionState.MISS_POUT;
        actionTicks = MaidActionState.MISS_POUT.getDefaultDurationTicks();
    }

    public void triggerSmash(int holeIndex, boolean feverRush) {
        actionState = feverRush ? MaidActionState.FEVER_RUSH : MaidActionState.SMASH;
        actionTicks = actionState.getDefaultDurationTicks();
        targetHole = holeIndex;
        swingCooldown = WhacAMoleEngine.MIN_SWING_COOLDOWN_TICKS;
    }

    /**
     * Tracks pathing blockage. Returns true once stuck >= 40 ticks (2 seconds),
     * signaling the server to smoothly teleport the maid to a safe standing spot.
     */
    public boolean updateStuck(boolean atStation) {
        if (atStation) {
            stuckTicks = 0;
            return false;
        }
        stuckTicks++;
        if (stuckTicks >= STUCK_TELEPORT_TICKS) {
            stuckTicks = 0;
            return true;
        }
        return false;
    }

    /**
     * Advances maid AI and returns the hole index (0..8) to whack this tick, or -1 to wait/pose.
     */
    public int tickDecision(WhacAMoleEngine engine, int tier, long nowTick, Random random) {
        if (swingCooldown > 0) {
            swingCooldown--;
        }
        if (actionTicks > 0) {
            actionTicks--;
            if (actionTicks == 0) {
                actionState = engine.isRunning() ? MaidActionState.READY : MaidActionState.NONE;
            }
        }
        if (!engine.isRunning()) {
            return -1;
        }
        if (actionState == MaidActionState.BOMBED_DIZZY) {
            return -1;
        }
        if (actionState == MaidActionState.CHEER && actionTicks > 10) {
            return -1;
        }

        boolean feverOrHot = engine.isFever() || engine.getCombo() >= WhacAMoleEngine.FEVER_COMBO_THRESHOLD;
        if (actionState == MaidActionState.NONE) {
            actionState = feverOrHot ? MaidActionState.FEVER_RUSH : MaidActionState.READY;
        }

        int t = clampTier(tier);
        int reaction = feverOrHot ? Math.max(2, REACTION_TICKS[t] - 1) : REACTION_TICKS[t];
        int chosenHole = pickBestTarget(engine, t, reaction, random);
        if (chosenHole < 0) {
            targetHole = -1;
            lockedCycleId = -1;
            decisionDelay = 0;
            if (actionTicks <= 0) {
                actionState = feverOrHot ? MaidActionState.FEVER_RUSH : MaidActionState.READY;
            }
            return -1;
        }

        WhacHoleState h = engine.getHole(chosenHole);
        if (chosenHole != targetHole || h.cycleId != lockedCycleId) {
            targetHole = chosenHole;
            lockedCycleId = h.cycleId;
            decisionDelay = reaction;
            if (actionTicks <= 0) {
                actionState = feverOrHot ? MaidActionState.FEVER_RUSH : MaidActionState.READY;
            }
        }

        if (decisionDelay > 0) {
            decisionDelay--;
            return -1;
        }
        if (swingCooldown > 0) {
            return -1;
        }

        // Intentional slight miss chance at lower tiers keeps matches lively and believable.
        if (random != null && random.nextDouble() < MISS_CHANCE[t]) {
            int missHole = (chosenHole + 1 + random.nextInt(WhacAMoleEngine.GRID_SIZE - 1)) % WhacAMoleEngine.GRID_SIZE;
            if (!engine.getHole(missHole).isHittable()) {
                swingCooldown = WhacAMoleEngine.MIN_SWING_COOLDOWN_TICKS;
                return missHole;
            }
        }

        return chosenHole;
    }

    private int pickBestTarget(WhacAMoleEngine engine, int tier, int reaction, Random random) {
        double bestWeight = -1.0;
        int bestHole = -1;
        for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
            WhacHoleState h = engine.getHole(i);
            if (!h.isHittable()) {
                continue;
            }
            // Experienced players finish a viable swing instead of chasing a vanishing target.
            if (tier >= 2 && h.stage != WhacHoleState.Stage.RISING) {
                int delay = i == targetHole && h.cycleId == lockedCycleId ? decisionDelay : reaction;
                int left = WhacHoleState.RETRACT_GRACE_TICKS - h.stateTicks;
                if (h.stage == WhacHoleState.Stage.UP) left += h.stayDuration;
                if (Math.max(swingCooldown, delay) >= left) continue;
            }
            double w;
            if (h.type == MoleType.BOMB) {
                if (h.maidIgnoredBomb) {
                    continue;
                }
                if (decidedBombCycle[i] != h.cycleId) {
                    decidedBombCycle[i] = h.cycleId;
                    boolean avoided = random != null && random.nextDouble() < BOMB_AVOID_RATE[tier];
                    decidedBombMistake[i] = !avoided;
                    if (avoided) {
                        h.maidIgnoredBomb = true;
                    }
                }
                if (!decidedBombMistake[i]) {
                    continue;
                }
                // Misidentified bomb stays an accidental target for this spawn cycle without per-tick re-rolls.
                w = 1.4;
            } else if (h.type == MoleType.GOLDEN) {
                w = GOLDEN_WEIGHT[tier];
            } else if (h.type == MoleType.HELMET) {
                w = h.helmetOn ? 2.0 : 2.8;
            } else if (h.type == MoleType.CLOCK) {
                w = 2.4;
            } else {
                w = 1.2;
            }
            // Prefer moles about to retract so the maid looks crisp and reactive.
            if (h.stage == WhacHoleState.Stage.RETRACTING) {
                w += 1.5;
            }
            if (w > bestWeight) {
                bestWeight = w;
                bestHole = i;
            }
        }
        return bestHole;
    }

    public MaidActionState getActionState() {
        return actionState;
    }

    public int getActionTicks() {
        return actionTicks;
    }

    public int getTargetHole() {
        return targetHole;
    }

    public int getStuckTicks() {
        return stuckTicks;
    }
}
