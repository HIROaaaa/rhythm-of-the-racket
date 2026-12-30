package io.github.hiroaaaa.ballsports.whacamole.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Pure server-authoritative Whac-A-Mole game engine (zero Minecraft dependencies).
 * Handles 3x3 grid spawning, 60s pacing curve, scoring, combos, cooldowns, atomic
 * per-emergence hit locks, retract grace window, bomb stun, and away cleanup.
 */
public final class WhacAMoleEngine {
    public static final int GRID_SIZE = 9;
    public static final int MIN_SWING_COOLDOWN_TICKS = 4;
    public static final int BOMB_STUN_TICKS = 12; // 0.6 seconds
    public static final int AWAY_TIMEOUT_TICKS = 100; // 5 seconds > 8 blocks
    public static final double MAX_PLAY_DISTANCE = 8.0;
    public static final double MAX_PLAY_DISTANCE_SQ = MAX_PLAY_DISTANCE * MAX_PLAY_DISTANCE;
    public static final int FEVER_COMBO_THRESHOLD = 5;
    public static final int GOLD_HAMMER_COMBO_THRESHOLD = 5;
    public static final int GOLD_HAMMER_BONUS_POINTS = 2;
    public static final int MAX_SCORE = 99999;

    public enum HitOutcome {
        IGNORED_NOT_RUNNING,
        IGNORED_COOLDOWN,
        IGNORED_STUNNED,
        IGNORED_BAD_HOLE,
        MISS,
        HIT_NORMAL,
        HIT_GOLDEN,
        HIT_HELMET_CRACK,
        HIT_HELMET_KO,
        HIT_BOMB,
        HIT_CLOCK
    }

    public static final class HitResult {
        public final HitOutcome outcome;
        public final int holeIndex;
        public final MoleType moleType;
        public final int scoreDelta;
        public final int timeBonusTicks;
        public final int comboAfter;
        public final boolean validScore;
        public final boolean goldBonusApplied;

        public HitResult(HitOutcome outcome, int holeIndex, MoleType moleType, int scoreDelta,
                         int timeBonusTicks, int comboAfter, boolean validScore, boolean goldBonusApplied) {
            this.outcome = outcome;
            this.holeIndex = holeIndex;
            this.moleType = moleType;
            this.scoreDelta = scoreDelta;
            this.timeBonusTicks = timeBonusTicks;
            this.comboAfter = comboAfter;
            this.validScore = validScore;
            this.goldBonusApplied = goldBonusApplied;
        }
    }

    private final WhacHoleState[] holes = new WhacHoleState[GRID_SIZE];
    private final Map<UUID, Long> lastSwingTickByAttacker = new HashMap<UUID, Long>();
    private final Map<UUID, Integer> stunUntilOffset = new HashMap<UUID, Integer>();
    private final Random random;

    private boolean running = false;
    private boolean waitingForOpponent;
    private WhacGameMode mode = WhacGameMode.SOLO;
    private int remainingTicks = 0;
    private int elapsedTicks = 0;
    private int spawnCooldown = 0;
    private int cycleCounter = 0;
    private int score = 0;
    private int combo = 0;
    private int maxCombo = 0;
    private int hits = 0;
    private int misses = 0;
    private int bombsHit = 0;
    private int goldenHits = 0;
    private int awayTicks = 0;

    public WhacAMoleEngine() {
        this(new Random());
    }

    public WhacAMoleEngine(Random random) {
        this.random = random == null ? new Random() : random;
        for (int i = 0; i < GRID_SIZE; i++) {
            holes[i] = new WhacHoleState();
        }
    }

    public void waitForOpponent() {
        start(WhacGameMode.PK_PVP);
        waitingForOpponent = true;
    }

    public boolean isWaitingForOpponent() {
        return running && waitingForOpponent;
    }

    public void start(WhacGameMode gameMode) {
        this.mode = gameMode == null ? WhacGameMode.SOLO : gameMode;
        this.waitingForOpponent = false;
        this.running = true;
        this.remainingTicks = WhacPhase.ROUND_DURATION_TICKS;
        this.elapsedTicks = 0;
        this.spawnCooldown = 8;
        this.score = 0;
        this.combo = 0;
        this.maxCombo = 0;
        this.hits = 0;
        this.misses = 0;
        this.bombsHit = 0;
        this.goldenHits = 0;
        this.awayTicks = 0;
        this.lastSwingTickByAttacker.clear();
        this.stunUntilOffset.clear();
        for (int i = 0; i < GRID_SIZE; i++) {
            holes[i].clear();
        }
    }

    public void stop() {
        this.running = false;
        this.remainingTicks = 0;
        this.awayTicks = 0;
        this.lastSwingTickByAttacker.clear();
        this.stunUntilOffset.clear();
        for (int i = 0; i < GRID_SIZE; i++) {
            holes[i].clear();
        }
    }

    /**
     * Advances the round by 1 server tick.
     * Returns true when the round naturally completes on this tick (remainingTicks hit 0).
     */
    public boolean tick(long worldTick) {
        if (!running) {
            return false;
        }
        elapsedTicks++;
        if (waitingForOpponent) {
            // Bound the reservation without consuming either player's match clock.
            if (elapsedTicks >= WhacPhase.ROUND_DURATION_TICKS) {
                stop();
                return true;
            }
            return false;
        }
        for (int i = 0; i < GRID_SIZE; i++) {
            holes[i].tick();
        }
        if (remainingTicks > 0) {
            remainingTicks--;
        }
        if (remainingTicks <= 0) {
            running = false;
            return true;
        }
        WhacPhase phase = getPhase();
        int active = activeHoleCount();
        if (spawnCooldown > 0) {
            spawnCooldown--;
        }
        if (active < phase.getMinConcurrent() || (spawnCooldown <= 0 && active < phase.getMaxConcurrent())) {
            int spawned = spawnRandomMole(phase, worldTick);
            if (spawned >= 0) {
                spawnCooldown = nextSpawnInterval(phase);
            } else {
                spawnCooldown = 4;
            }
        }
        return false;
    }

    /**
     * Updates distance-based away tracking. Returns true once away >= 5s (100 ticks).
     */
    public boolean updateAwayStatus(boolean anyParticipantInRange) {
        if (!running) {
            awayTicks = 0;
            return false;
        }
        if (anyParticipantInRange) {
            awayTicks = 0;
            return false;
        }
        awayTicks++;
        return awayTicks >= AWAY_TIMEOUT_TICKS;
    }

    /**
     * Pure deterministic helper for unit tests to spawn a specific mole in a chosen hole.
     */
    public boolean forceSpawn(int holeIndex, MoleType type, int stayTicks, long nowTick) {
        if (!running || waitingForOpponent || holeIndex < 0 || holeIndex >= GRID_SIZE || type == null) {
            return false;
        }
        if (type == MoleType.CLOCK && !mode.allowsClockMole()) {
            return false;
        }
        cycleCounter++;
        holes[holeIndex].spawn(type, cycleCounter, stayTicks, nowTick);
        return true;
    }

    /**
     * Evaluates a whack attempt with full anti-cheat checks:
     * - active round guard
     * - bomb stun guard (0.6s)
     * - minimum 4-tick cooldown per attacker
     * - forgiving 3-tick retract grace window
     * - atomic per-cycle hit consumption lock
     */
    public HitResult whack(UUID attackerId, int holeIndex, boolean goldHammer, long nowTick) {
        if (!running || waitingForOpponent) {
            return new HitResult(HitOutcome.IGNORED_NOT_RUNNING, holeIndex, null, 0, 0, combo, false, false);
        }
        if (holeIndex < 0 || holeIndex >= GRID_SIZE) {
            return new HitResult(HitOutcome.IGNORED_BAD_HOLE, holeIndex, null, 0, 0, combo, false, false);
        }
        if (attackerId != null) {
            Integer stunEnd = stunUntilOffset.get(attackerId);
            if (stunEnd != null && elapsedTicks < stunEnd.intValue()) {
                return new HitResult(HitOutcome.IGNORED_STUNNED, holeIndex, null, 0, 0, combo, false, false);
            }
            Long prevSwing = lastSwingTickByAttacker.get(attackerId);
            if (prevSwing != null && (nowTick - prevSwing.longValue()) < MIN_SWING_COOLDOWN_TICKS) {
                return new HitResult(HitOutcome.IGNORED_COOLDOWN, holeIndex, null, 0, 0, combo, false, false);
            }
            lastSwingTickByAttacker.put(attackerId, Long.valueOf(nowTick));
        }

        WhacHoleState hole = holes[holeIndex];
        if (!hole.isHittable()) {
            combo = 0;
            misses++;
            return new HitResult(HitOutcome.MISS, holeIndex, null, 0, 0, combo, false, false);
        }

        MoleType type = hole.type;
        WhacPhase phase = getPhase();

        if (type == MoleType.BOMB) {
            hole.cycleHitConsumed = true;
            hole.stage = WhacHoleState.Stage.BONKED;
            hole.stateTicks = 0;
            score = Math.max(0, score + MoleType.BOMB.getBaseScore());
            combo = 0;
            bombsHit++;
            if (attackerId != null) {
                stunUntilOffset.put(attackerId, Integer.valueOf(elapsedTicks + BOMB_STUN_TICKS));
            }
            return new HitResult(HitOutcome.HIT_BOMB, holeIndex, type, MoleType.BOMB.getBaseScore(),
                    0, combo, true, false);
        }

        if (type == MoleType.HELMET && hole.helmetOn) {
            // First hit knocks off the hard hat without ending the cycle, but enforces cooldown via attacker map.
            hole.helmetOn = false;
            hole.helmetKnockedFx = true;
            hole.helmetFlyTicks = 10;
            hole.helmetHitTick = nowTick;
            if (hole.stage == WhacHoleState.Stage.RETRACTING) {
                hole.stage = WhacHoleState.Stage.UP;
                hole.stateTicks = 0;
                hole.stayDuration = 18;
            } else {
                hole.stayDuration = Math.max(hole.stayDuration, hole.stateTicks + 18);
            }
            int delta = Math.round(MoleType.HELMET_FIRST_HIT_SCORE * phase.getScoreMultiplier());
            combo += 1;
            boolean goldBonus = applyGoldBonus(goldHammer);
            if (goldBonus) {
                delta += GOLD_HAMMER_BONUS_POINTS;
            }
            addScore(delta);
            hits++;
            return new HitResult(HitOutcome.HIT_HELMET_CRACK, holeIndex, type, delta, 0, combo, true, goldBonus);
        }

        // Atomic lock prevents duplicate scoring for the same pop cycle.
        hole.cycleHitConsumed = true;
        hole.stage = WhacHoleState.Stage.BONKED;
        hole.stateTicks = 0;

        int rawBase = type.getBaseScore();
        int delta = Math.round(rawBase * phase.getScoreMultiplier());
        combo += type.getComboDelta();
        boolean goldBonus = applyGoldBonus(goldHammer);
        if (goldBonus) {
            delta += GOLD_HAMMER_BONUS_POINTS;
        }
        addScore(delta);
        hits++;

        int timeBonus = 0;
        HitOutcome outcome;
        if (type == MoleType.GOLDEN) {
            goldenHits++;
            outcome = HitOutcome.HIT_GOLDEN;
        } else if (type == MoleType.HELMET) {
            outcome = HitOutcome.HIT_HELMET_KO;
        } else if (type == MoleType.CLOCK) {
            timeBonus = mode.allowsClockMole() ? MoleType.CLOCK_BONUS_TICKS : 0;
            if (timeBonus > 0) {
                remainingTicks = Math.min(WhacPhase.ROUND_DURATION_TICKS + 400, remainingTicks + timeBonus);
            }
            outcome = HitOutcome.HIT_CLOCK;
        } else {
            outcome = HitOutcome.HIT_NORMAL;
        }
        return new HitResult(outcome, holeIndex, type, delta, timeBonus, combo, true, goldBonus);
    }

    private boolean applyGoldBonus(boolean goldHammer) {
        if (combo > maxCombo) {
            maxCombo = combo;
        }
        return goldHammer && combo >= GOLD_HAMMER_COMBO_THRESHOLD;
    }

    private void addScore(int delta) {
        long next = (long) score + (long) delta;
        if (next < 0L) {
            score = 0;
        } else if (next > MAX_SCORE) {
            score = MAX_SCORE;
        } else {
            score = (int) next;
        }
    }

    private int spawnRandomMole(WhacPhase phase, long nowTick) {
        int emptyCount = 0;
        int[] candidates = new int[GRID_SIZE];
        for (int i = 0; i < GRID_SIZE; i++) {
            if (!holes[i].isOccupied()) {
                candidates[emptyCount++] = i;
            }
        }
        if (emptyCount == 0) {
            return -1;
        }
        int holeIndex = candidates[random.nextInt(emptyCount)];
        MoleType chosen = rollMoleType(phase);
        cycleCounter++;
        holes[holeIndex].spawn(chosen, cycleCounter, chosen.stayTicksFor(phase), nowTick);
        return holeIndex;
    }

    public MoleType rollMoleType(WhacPhase phase) {
        boolean allowClock = mode.allowsClockMole();
        if (phase == WhacPhase.WARMUP) {
            // No bombs during warmup.
            int total = 78 + 12 + (allowClock ? 10 : 0);
            int r = random.nextInt(total);
            if (r < 78) return MoleType.NORMAL;
            if (r < 90) return MoleType.GOLDEN;
            return allowClock ? MoleType.CLOCK : MoleType.NORMAL;
        }
        if (phase == WhacPhase.ADVANCED) {
            int wNormal = 50;
            int wGolden = 12;
            int wHelmet = 18;
            int wBomb = 14;
            int wClock = allowClock ? 8 : 0;
            int r = random.nextInt(wNormal + wGolden + wHelmet + wBomb + wClock);
            if ((r -= wNormal) < 0) return MoleType.NORMAL;
            if ((r -= wGolden) < 0) return MoleType.GOLDEN;
            if ((r -= wHelmet) < 0) return MoleType.HELMET;
            if ((r -= wBomb) < 0) return MoleType.BOMB;
            return MoleType.CLOCK;
        }
        // FEVER: golden probability doubled!
        int wNormal = 38;
        int wGolden = 24;
        int wHelmet = 18;
        int wBomb = 14;
        int wClock = allowClock ? 6 : 0;
        int r = random.nextInt(wNormal + wGolden + wHelmet + wBomb + wClock);
        if ((r -= wNormal) < 0) return MoleType.NORMAL;
        if ((r -= wGolden) < 0) return MoleType.GOLDEN;
        if ((r -= wHelmet) < 0) return MoleType.HELMET;
        if ((r -= wBomb) < 0) return MoleType.BOMB;
        return MoleType.CLOCK;
    }

    private int nextSpawnInterval(WhacPhase phase) {
        if (phase == WhacPhase.FEVER) {
            return 6 + random.nextInt(5);
        }
        if (phase == WhacPhase.ADVANCED) {
            return 10 + random.nextInt(7);
        }
        return 14 + random.nextInt(10);
    }

    public int activeHoleCount() {
        int c = 0;
        for (int i = 0; i < GRID_SIZE; i++) {
            if (holes[i].isOccupied()) {
                c++;
            }
        }
        return c;
    }

    public boolean isStunned(UUID attackerId) {
        if (attackerId == null) {
            return false;
        }
        Integer end = stunUntilOffset.get(attackerId);
        return end != null && elapsedTicks < end.intValue();
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isFever() {
        return running && getPhase() == WhacPhase.FEVER;
    }

    public WhacPhase getPhase() {
        return WhacPhase.fromRemainingTicks(remainingTicks);
    }

    public WhacGameMode getMode() {
        return mode;
    }

    public WhacHoleState getHole(int index) {
        return holes[index];
    }

    public int getRemainingTicks() {
        return remainingTicks;
    }

    public int getElapsedTicks() {
        return elapsedTicks;
    }

    public int getScore() {
        return score;
    }

    public int getCombo() {
        return combo;
    }

    public int getMaxCombo() {
        return maxCombo;
    }

    public int getHits() {
        return hits;
    }

    public int getMisses() {
        return misses;
    }

    public int getBombsHit() {
        return bombsHit;
    }

    public int getGoldenHits() {
        return goldenHits;
    }

    public int getAwayTicks() {
        return awayTicks;
    }
}
