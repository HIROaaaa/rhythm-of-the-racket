package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * Pure server-authoritative state machine for Mole Roulette (Phase 1).
 *
 * <p>Core rules:
 * <ul>
 *   <li>2 sides (0 and 1), 6 independent HP each, 3 holes (0, 1, 2).</li>
 *   <li>Supply: 2 random items each on round 1 and every 2 rounds thereafter (round 3, 5, ...), cap 4.</li>
 *   <li>Normal hit: 2 damage to hider, attacker retains offensive role.</li>
 *   <li>Heavy mallet hit: +1 damage (total 3 before helmet reduction).</li>
 *   <li>Normal miss: 1 counterattack damage to attacker, roles swap immediately.</li>
 *   <li>Substitute doll: absorbs a hit for 0 damage (helmet stays intact), no counterattack, attacker stays.</li>
 *   <li>Safety helmet: reduces next incoming real damage by 1, persists across rounds until consumed.</li>
 *   <li>Healing carrot: +1 HP immediately (clamped to 6).</li>
 * </ul>
 */
public final class MoleRouletteEngine {
    public static final int DEFAULT_MAX_HP = 6;
    public static final int MIN_MAX_HP = 2;
    public static final int MAX_MAX_HP = 12;
    public static final int MAX_HP = DEFAULT_MAX_HP;
    public static final int MAX_ITEMS = 4;
    public static final int DEFAULT_SUPPLY_COUNT = 2;
    public static final int MIN_SUPPLY_COUNT = 0;
    public static final int MAX_SUPPLY_COUNT = 6;
    public static final int SUPPLY_COUNT = DEFAULT_SUPPLY_COUNT;
    /** Physical Minecraft hotbar width (slots 0..8) reserved at maximum supply overflow. */
    public static final int HOTBAR_SIZE = 9;
    public static final int MAX_HELD_ITEMS = MAX_ITEMS + MAX_SUPPLY_COUNT;
    public static final int SUPPLY_INTERVAL_ROUNDS = 2;
    public static final int HOLE_COUNT = MoleRouletteGeometry.HOLE_COUNT;

    public static final double WINE_FOX_WHIP_WEIGHT = 0.65;
    public static final double WINE_FOX_SLAM_WEIGHT = 0.60;
    public static final double WINE_FOX_SLAM_HEAVY_WEIGHT = 0.78;

    public static final int BASE_HIT_DAMAGE = 2;
    public static final int MALLET_BONUS_DAMAGE = 1;
    public static final int DICE_BONUS_DAMAGE = 1;
    public static final int THORN_REFLECT_DAMAGE = 1;
    public static final int MISS_COUNTER_DAMAGE = 1;
    public static final int CARROT_HEAL = 1;

    public static int clampMaxHp(int value) {
        return Math.max(MIN_MAX_HP, Math.min(MAX_MAX_HP, value));
    }

    public static int clampSupplyItemCount(int value) {
        return Math.max(MIN_SUPPLY_COUNT, Math.min(MAX_SUPPLY_COUNT, value));
    }

    public static final int SUPPLY_TICKS = 20;     // 1.0s
    public static final int HIDE_TICKS = 300;      // 15.0s
    public static final int ATTACK_TICKS = 300;    // 15.0s
    public static int duration(boolean hit, AnimationVariant variant, boolean terminal) {
        return MoleAnimationTimeline.duration(hit, variant);
    }

    public int resolveTicks() {
        return duration(phase == MolePhase.RESOLVE_HIT, resolveVariant, hp[0] == 0 || hp[1] == 0);
    }
    public static final int MATCH_END_TICKS = MoleAnimationTimeline.FINALE;

    public enum EventKind {
        MATCH_START,
        SUPPLY_GRANTED,
        ITEM_MAGNIFY,
        ITEM_BOARD,
        ITEM_MALLET,
        ITEM_DECOY_BELL,
        ITEM_SUBSTITUTE,
        ITEM_HELMET,
        ITEM_CARROT,
        ITEM_STEAL,
        ITEM_DRUM,
        ITEM_THORN_USE,
        ITEM_DICE,
        HIDE_LOCKED,
        ATTACK_LAUNCHED,
        RESOLVE_HIT,
        RESOLVE_MISS,
        ROLE_SWAPPED,
        MATCH_END,
        RESET
    }

    public static final class EventRecord {
        public final EventKind kind;
        public final int side;
        public final int hole; // -1 if N/A (for HIDE_LOCKED/ITEM_DECOY_BELL, server filters privacy!)
        public final int amount;
        public final AnimationVariant variant;
        public final boolean substituteTriggered;
        public final boolean helmetTriggered;

        public EventRecord(EventKind kind, int side, int hole, int amount,
                           AnimationVariant variant, boolean substituteTriggered, boolean helmetTriggered) {
            this.kind = kind;
            this.side = side;
            this.hole = hole;
            this.amount = amount;
            this.variant = variant == null ? AnimationVariant.STANDARD : variant;
            this.substituteTriggered = substituteTriggered;
            this.helmetTriggered = helmetTriggered;
        }
    }

    public enum ActionResult {
        OK,
        INVALID_PHASE,
        INVALID_ROLE,
        INVALID_HOLE,
        HOLE_BLOCKED,
        INVALID_SLOT,
        ALREADY_ACTIVE,
        BOARD_STACK_LIMIT,
        NO_EXCLUDABLE_HOLE,
        FULL_HP,
        NO_HOLE_SELECTED,
        NO_TARGET_ITEM,
        NO_DEFENSE_ACTIVE
    }

    private final Random rng;
    private int maxHp = DEFAULT_MAX_HP;
    private int supplyItemCount = DEFAULT_SUPPLY_COUNT;
    private final int[] hp = new int[]{DEFAULT_MAX_HP, DEFAULT_MAX_HP};
    private final int[] preResolveHp = new int[]{DEFAULT_MAX_HP, DEFAULT_MAX_HP};
    private int hpRevealTick = 0;
    @SuppressWarnings("unchecked")
    private final List<MoleItemType>[] items = new List[]{
            new ArrayList<MoleItemType>(MAX_ITEMS),
            new ArrayList<MoleItemType>(MAX_ITEMS)
    };
    private final boolean[] helmetActive = new boolean[]{false, false};
    private final int[][] publicHideHistory = new int[2][HOLE_COUNT];
    private final int[][] publicAttackHistory = new int[2][HOLE_COUNT];
    private final Deque<EventRecord> events = new ArrayDeque<EventRecord>();

    private MoleGameMode mode = MoleGameMode.PVP;
    private MoleAiDifficulty aiDifficulty = MoleAiDifficulty.NORMAL;
    private final MoleAiDifficulty[] sideDifficulty = new MoleAiDifficulty[]{MoleAiDifficulty.NORMAL, MoleAiDifficulty.NORMAL};
    private MolePhase phase = MolePhase.WAITING;
    private int attackerSide = 0;
    private int roundNumber = 0;
    private int phaseTicksRemaining = 0;

    private int blockedHole = -1;
    private int pendingBlockedHole = -1;
    private int excludedMask = 0;
    private int suspiciousMask = 0;
    private int decoyHole = -1;

    private int pendingHideHole = -1;
    private int hiddenHole = -1;
    private int attackHole = -1;

    private boolean heavyMalletActive = false;
    private boolean attackerDiceBonus = false;
    private boolean substituteActive = false;
    private boolean thornVestActive = false;
    private boolean lastThornTriggered = false;
    private boolean attackerTailSlam = false;
    private boolean lastBoardDisplacedHider = false;
    private boolean lastBoardCrushedDecoy = false;
    private int lastDiceRoll = 0;
    private int lastDiceOutcome = -1; // 0=bad dmg, 1=bad drop, 2=bad stars, 3=good draw2, 4=great atk, 5=great def
    private MoleItemType lastDiceDroppedItem = null;
    private MoleItemType lastStolenItem = null;
    private MoleItemType lastDrumBrokenItem = null;
    private int attackerAimHole = -1;

    private int lastDamage = 0;
    private int lastDamagedSide = -1;
    private int resolveAttackerSide = -1;
    private int resolveHiderSide = -1;
    private boolean resolveTrickedByBell = false;
    private int wineFoxMask = 0;

    public int getWineFoxMask() {
        return wineFoxMask;
    }

    public void setWineFoxMask(int mask) {
        this.wineFoxMask = mask & 0b11;
    }

    public void setWineFoxForSide(int side, boolean hasTail) {
        if (side == 0 || side == 1) {
            if (hasTail) wineFoxMask |= (1 << side);
            else wineFoxMask &= ~(1 << side);
        }
    }

    public boolean isWineFoxSide(int side) {
        return (side == 0 || side == 1) && ((wineFoxMask & (1 << side)) != 0);
    }

    public void setWineFoxSide(int side) {
        this.wineFoxMask = (side == 0 || side == 1) ? (1 << side) : 0;
    }

    public int resolvingAttacker() {
        if (phase.isResolve() && resolveAttackerSide >= 0) {
            return resolveAttackerSide;
        }
        return phase == MolePhase.RESOLVE_MISS ? lastDamagedSide : attackerSide;
    }

    public int resolvingHider() {
        if (phase.isResolve() && resolveHiderSide >= 0) {
            return resolveHiderSide;
        }
        return 1 - resolvingAttacker();
    }

    public boolean isLastSubstituteTriggered() {
        return lastSubstituteTriggered;
    }

    public boolean isLastHelmetTriggered() {
        return lastHelmetTriggered;
    }

    public boolean isLastTrickedByBell() {
        return resolveTrickedByBell;
    }

    public int strikeHole() {
        return attackHole;
    }
    private boolean lastSubstituteTriggered = false;
    private boolean lastHelmetTriggered = false;
    private int winnerSide = -1;
    private AnimationVariant resolveVariant = AnimationVariant.STANDARD;
    private int lastRevealedHideHole = -1;
    private int lastSide0Delta = 0;
    private int lastSide1Delta = 0;

    public MoleRouletteEngine(Random rng) {
        this.rng = rng != null ? rng : new Random();
    }

    public MoleGameMode getMode() {
        return mode;
    }

    public void setMode(MoleGameMode mode) {
        if (phase == MolePhase.WAITING && mode != null) {
            this.mode = mode;
        }
    }

    public MoleAiDifficulty getAiDifficulty() {
        return aiDifficulty;
    }

    public MoleAiDifficulty getAiDifficulty(int side) {
        if (side == 0 || side == 1) {
            return sideDifficulty[side];
        }
        return aiDifficulty;
    }

    public void setAiDifficulty(MoleAiDifficulty aiDifficulty) {
        if (aiDifficulty != null) {
            this.aiDifficulty = aiDifficulty;
            this.sideDifficulty[0] = aiDifficulty;
            this.sideDifficulty[1] = aiDifficulty;
        }
    }

    public void setSideAiDifficulty(int side, MoleAiDifficulty diff) {
        if ((side == 0 || side == 1) && diff != null) {
            this.sideDifficulty[side] = diff;
            if (side == 1) {
                this.aiDifficulty = diff;
            }
        }
    }

    public MolePhase getPhase() {
        return phase;
    }

    public int getAttackerSide() {
        return attackerSide;
    }

    public int getHiderSide() {
        return 1 - attackerSide;
    }

    public int getRoundNumber() {
        return roundNumber;
    }

    public int getRemainingTicks() {
        return phaseTicksRemaining;
    }

    public int getMaxHp() {
        return maxHp;
    }

    public void setMaxHp(int maxHp) {
        if (phase == MolePhase.WAITING) {
            this.maxHp = clampMaxHp(maxHp);
            this.hp[0] = this.maxHp;
            this.hp[1] = this.maxHp;
            this.preResolveHp[0] = this.maxHp;
            this.preResolveHp[1] = this.maxHp;
        }
    }

    public int getSupplyItemCount() {
        return supplyItemCount;
    }

    public void setSupplyItemCount(int supplyItemCount) {
        if (phase == MolePhase.WAITING) {
            this.supplyItemCount = clampSupplyItemCount(supplyItemCount);
        }
    }

    public int getHpRevealTick() {
        return hpRevealTick;
    }

    public int getPreResolveHp(int side) {
        return side >= 0 && side <= 1 ? preResolveHp[side] : 0;
    }

    public int resolveElapsedTicks() {
        if (!phase.isResolve()) {
            return 0;
        }
        return Math.max(0, resolveTicks() - phaseTicksRemaining);
    }

    public boolean isAttackerTailSlam() {
        return attackerTailSlam;
    }

    public boolean isThornVestActive() {
        return thornVestActive;
    }

    public boolean isLastThornTriggered() {
        return lastThornTriggered;
    }

    public boolean isAttackerDiceBonus() {
        return attackerDiceBonus;
    }

    public boolean consumeLastBoardDisplacedHider() {
        boolean v = lastBoardDisplacedHider;
        lastBoardDisplacedHider = false;
        return v;
    }

    public boolean consumeLastBoardCrushedDecoy() {
        boolean v = lastBoardCrushedDecoy;
        lastBoardCrushedDecoy = false;
        return v;
    }

    public int getLastDiceRoll() {
        return lastDiceRoll;
    }

    public int getLastDiceOutcome() {
        return lastDiceOutcome;
    }

    public MoleItemType getLastDiceDroppedItem() {
        return lastDiceDroppedItem;
    }

    public MoleItemType getLastStolenItem() {
        return lastStolenItem;
    }

    public MoleItemType getLastDrumBrokenItem() {
        return lastDrumBrokenItem;
    }

    public void setAttackerAimHole(int hole) {
        if (phase == MolePhase.ATTACK_PHASE && hole >= -1 && hole < HOLE_COUNT) {
            this.attackerAimHole = hole;
        } else if (phase != MolePhase.ATTACK_PHASE) {
            this.attackerAimHole = -1;
        }
    }

    public int getAttackerAimHole() {
        return attackerAimHole;
    }

    public int getHp(int side) {
        return side >= 0 && side <= 1 ? hp[side] : 0;
    }

    public List<MoleItemType> getItems(int side) {
        return new ArrayList<MoleItemType>(items[side]);
    }

    public boolean isHelmetActive(int side) {
        return side >= 0 && side <= 1 && helmetActive[side];
    }

    public boolean isHeavyMalletActive() {
        return heavyMalletActive;
    }

    public boolean isSubstituteActive() {
        return substituteActive;
    }

    public int getBlockedHole() {
        return blockedHole;
    }

    public int getPendingBlockedHole() {
        return pendingBlockedHole;
    }

    public int getExcludedMask() {
        return excludedMask;
    }

    public int getSuspiciousMask() {
        return suspiciousMask;
    }

    public int getHiddenHoleServerOnly() {
        return hiddenHole;
    }

    public int getPendingHideHoleServerOnly() {
        return pendingHideHole;
    }

    public int getDecoyHoleServerOnly() {
        return decoyHole;
    }

    public int getWinnerSide() {
        return winnerSide;
    }

    public AnimationVariant getResolveVariant() {
        return resolveVariant;
    }

    public boolean isRunning() {
        return phase.isRunning();
    }

    public boolean isHiderConcealed() {
        return phase.isHiderConcealed();
    }

    public MoleRole roleOf(int side) {
        if (!phase.isRunning() || (side != 0 && side != 1)) {
            return MoleRole.NONE;
        }
        return side == attackerSide ? MoleRole.ATTACKER : MoleRole.HIDER;
    }

    public EventRecord pollEvent() {
        return events.pollFirst();
    }

    public boolean hasEvents() {
        return !events.isEmpty();
    }

    public void clearEvents() {
        events.clear();
    }

    public void startMatch(MoleGameMode gameMode) {
        startMatch(gameMode, rng.nextInt(2));
    }

    public void startMatch(MoleGameMode gameMode, int initialAttackerSide) {
        resetState();
        this.mode = gameMode != null ? gameMode : MoleGameMode.PVP;
        this.attackerSide = initialAttackerSide == 1 ? 1 : 0;
        this.roundNumber = 1;
        this.hp[0] = maxHp;
        this.hp[1] = maxHp;
        this.preResolveHp[0] = maxHp;
        this.preResolveHp[1] = maxHp;
        this.hpRevealTick = 0;
        events.addLast(new EventRecord(EventKind.MATCH_START, attackerSide, -1, 0, AnimationVariant.STANDARD, false, false));
        if (supplyItemCount <= 0) {
            enterHidePhase();
        } else {
            enterSupplyPhase();
        }
    }

    public void resetMatch() {
        resetState();
        events.addLast(new EventRecord(EventKind.RESET, -1, -1, 0, AnimationVariant.STANDARD, false, false));
    }

    private void resetState() {
        wineFoxMask = 0;
        phase = MolePhase.WAITING;
        attackerSide = 0;
        roundNumber = 0;
        phaseTicksRemaining = 0;
        hp[0] = maxHp;
        hp[1] = maxHp;
        preResolveHp[0] = maxHp;
        preResolveHp[1] = maxHp;
        hpRevealTick = 0;
        items[0].clear();
        items[1].clear();
        helmetActive[0] = false;
        helmetActive[1] = false;
        blockedHole = -1;
        pendingBlockedHole = -1;
        excludedMask = 0;
        suspiciousMask = 0;
        decoyHole = -1;
        pendingHideHole = -1;
        hiddenHole = -1;
        attackHole = -1;
        attackerAimHole = -1;
        heavyMalletActive = false;
        attackerDiceBonus = false;
        substituteActive = false;
        thornVestActive = false;
        lastThornTriggered = false;
        attackerTailSlam = false;
        lastBoardDisplacedHider = false;
        lastBoardCrushedDecoy = false;
        lastDiceRoll = 0;
        lastDiceOutcome = -1;
        lastDiceDroppedItem = null;
        lastStolenItem = null;
        lastDrumBrokenItem = null;
        lastDamage = 0;
        lastDamagedSide = -1;
        resolveAttackerSide = -1;
        resolveHiderSide = -1;
        resolveTrickedByBell = false;
        lastSubstituteTriggered = false;
        lastHelmetTriggered = false;
        winnerSide = -1;
        resolveVariant = AnimationVariant.STANDARD;
        lastRevealedHideHole = -1;
        lastSide0Delta = 0;
        lastSide1Delta = 0;
        for (int s = 0; s < 2; s++) {
            for (int h = 0; h < HOLE_COUNT; h++) {
                publicHideHistory[s][h] = 0;
                publicAttackHistory[s][h] = 0;
            }
        }
        events.clear();
    }

    /**
     * Test/tooling helper to grant an exact item to a side (capped at {@link #MAX_ITEMS}).
     */
    public boolean grantItemForTest(int side, MoleItemType type) {
        if ((side != 0 && side != 1) || type == null || items[side].size() >= MAX_ITEMS) {
            return false;
        }
        items[side].add(type);
        return true;
    }

    /**
     * Test/tooling helper to set HP directly within 0..maxHp.
     */
    public void setHpForTest(int side, int value) {
        if (side == 0 || side == 1) {
            int clamped = Math.max(0, Math.min(maxHp, value));
            hp[side] = clamped;
            preResolveHp[side] = clamped;
        }
    }

    /**
     * Advances phase timers by one server tick (20 TPS).
     */
    public void tick() {
        if (phase == MolePhase.WAITING) {
            return;
        }
        if (phaseTicksRemaining > 0) {
            phaseTicksRemaining--;
        }
        if (phaseTicksRemaining > 0) {
            return;
        }
        switch (phase) {
            case SUPPLY:
                enterHidePhase();
                break;
            case HIDE_PHASE:
                autoConfirmHide();
                break;
            case ATTACK_PHASE:
                autoAttack();
                break;
            case RESOLVE_HIT:
            case RESOLVE_MISS:
                advanceAfterResolve();
                break;
            case MATCH_END:
                resetMatch();
                break;
            default:
                break;
        }
    }

    private void enterSupplyPhase() {
        if (supplyItemCount <= 0) {
            enterHidePhase();
            return;
        }
        for (int s = 0; s < 2; s++) {
            int granted = 0;
            for (int i = 0; i < supplyItemCount; i++) {
                if (items[s].size() >= MAX_HELD_ITEMS) {
                    break;
                }
                items[s].add(MoleItemType.drawRandom(rng));
                granted++;
            }
            if (granted > 0) {
                events.addLast(new EventRecord(EventKind.SUPPLY_GRANTED, s, -1, granted,
                        AnimationVariant.STANDARD, false, false));
            }
        }
        if (needDiscard(0) + needDiscard(1) > 0) {
            phase = MolePhase.DISCARD_OVERFLOW;
            phaseTicksRemaining = 0;
            maidDiscardDelay[0] = 20;
            maidDiscardDelay[1] = 20;
        } else {
            phase = MolePhase.SUPPLY;
            phaseTicksRemaining = SUPPLY_TICKS;
        }
    }

    private final int[] maidDiscardDelay = new int[]{20, 20};

    public int needDiscard(int side) {
        return Math.max(0, items[side].size() - MAX_ITEMS);
    }

    public ActionResult discard(int side, int slot) {
        if (phase != MolePhase.DISCARD_OVERFLOW) return ActionResult.INVALID_PHASE;
        if (side < 0 || side > 1) return ActionResult.INVALID_ROLE;
        if (needDiscard(side) == 0 || slot < 0 || slot >= items[side].size()) return ActionResult.INVALID_SLOT;
        items[side].remove(slot);
        if (needDiscard(0) + needDiscard(1) == 0) enterHidePhase();
        return ActionResult.OK;
    }

    public boolean tickMaidDiscard(MoleMaidPersonality personality) {
        return tickMaidDiscard(1, personality, sideDifficulty[1]);
    }

    public boolean tickMaidDiscard(MoleMaidPersonality personality, MoleAiDifficulty difficulty) {
        return tickMaidDiscard(1, personality, difficulty);
    }

    public boolean tickMaidDiscard(int side, MoleMaidPersonality personality, MoleAiDifficulty difficulty) {
        if (phase != MolePhase.DISCARD_OVERFLOW || (side != 0 && side != 1)) return false;
        if (needDiscard(side) == 0 || --maidDiscardDelay[side] > 0) return false;
        MoleMaidPersonality pers = personality != null ? personality : MoleMaidPersonality.CLEVER;
        MoleAiDifficulty diff = difficulty != null ? difficulty : sideDifficulty[side];
        while (needDiscard(side) > 0) {
            int lowest = 0;
            double lowestScore = discardValue(items[side].get(0), pers, diff, hp[side]);
            for (int i = 1; i < items[side].size(); i++) {
                double sc = discardValue(items[side].get(i), pers, diff, hp[side]);
                if (sc < lowestScore) {
                    lowestScore = sc;
                    lowest = i;
                }
            }
            discard(side, lowest);
        }
        return true;
    }

    private double discardValue(MoleItemType item, MoleMaidPersonality personality, MoleAiDifficulty difficulty, int myHp) {
        if (difficulty == MoleAiDifficulty.EASY) {
            return rng.nextDouble();
        }
        if (difficulty == MoleAiDifficulty.HARD) {
            double ratio = (double) myHp / Math.max(1, maxHp);
            if (ratio <= 0.5) {
                switch (item) {
                    case HEALING_CARROT: return 3.2;
                    case SUBSTITUTE_DOLL: return 3.0;
                    case THORN_VEST: return 2.85;
                    case SAFETY_HELMET: return 2.6;
                    case MAGNIFYING_GLASS: return 2.4;
                    case STEAL_GLOVE: return 2.25;
                    case HEAVY_MALLET: return 2.0;
                    case TREMOR_DRUM: return 1.9;
                    case HOLE_BOARD: return 1.8;
                    case FORTUNE_DICE: return 1.5;
                    case DECOY_BELL: return 1.1;
                    default: return 1.0;
                }
            }
            switch (item) {
                case MAGNIFYING_GLASS: return 3.0;
                case HEAVY_MALLET: return 2.8;
                case STEAL_GLOVE: return 2.65;
                case SUBSTITUTE_DOLL: return 2.5;
                case TREMOR_DRUM: return 2.3;
                case THORN_VEST: return 2.2;
                case HOLE_BOARD: return 2.1;
                case FORTUNE_DICE: return 1.9;
                case SAFETY_HELMET: return 1.8;
                case DECOY_BELL: return 1.4;
                case HEALING_CARROT: return 1.2;
                default: return 1.0;
            }
        }
        return personality.value(item);
    }

    private void enterHidePhase() {
        phase = MolePhase.HIDE_PHASE;
        phaseTicksRemaining = HIDE_TICKS;
        pendingHideHole = -1;
        hiddenHole = -1;
        attackHole = -1;
        attackerAimHole = -1;
        excludedMask = 0;
        suspiciousMask = 0;
        decoyHole = -1;
        heavyMalletActive = false;
        attackerDiceBonus = false;
        substituteActive = false;
        thornVestActive = false;
        lastThornTriggered = false;
        attackerTailSlam = false;
        lastDamage = 0;
        lastDamagedSide = -1;
        resolveAttackerSide = -1;
        resolveHiderSide = -1;
        resolveTrickedByBell = false;
        lastSubstituteTriggered = false;
        lastHelmetTriggered = false;
        lastSide0Delta = 0;
        lastSide1Delta = 0;
        preResolveHp[0] = hp[0];
        preResolveHp[1] = hp[1];
        hpRevealTick = 0;
    }

    private void enterAttackPhase() {
        phase = MolePhase.ATTACK_PHASE;
        phaseTicksRemaining = ATTACK_TICKS;
        if (decoyHole >= 0 && decoyHole < HOLE_COUNT) {
            suspiciousMask |= (1 << decoyHole);
        }
        events.addLast(new EventRecord(EventKind.HIDE_LOCKED, getHiderSide(), -1, 0,
                AnimationVariant.STANDARD, false, false));
    }

    private void autoConfirmHide() {
        int chosen = pendingHideHole;
        if (!isValidHideHole(chosen)) {
            List<Integer> open = new ArrayList<Integer>(HOLE_COUNT);
            for (int h = 0; h < HOLE_COUNT; h++) {
                if (isValidHideHole(h)) {
                    open.add(Integer.valueOf(h));
                }
            }
            if (open.isEmpty()) {
                // Defensive invariant fallback (never reachable since at most 1 hole is blocked).
                chosen = 0;
            } else {
                chosen = open.get(rng.nextInt(open.size())).intValue();
            }
        }
        hiddenHole = chosen;
        pendingHideHole = chosen;
        enterAttackPhase();
    }

    private void autoAttack() {
        List<Integer> candidates = new ArrayList<Integer>(HOLE_COUNT);
        for (int h = 0; h < HOLE_COUNT; h++) {
            if (h != blockedHole && ((excludedMask & (1 << h)) == 0)) {
                candidates.add(Integer.valueOf(h));
            }
        }
        if (candidates.isEmpty()) {
            for (int h = 0; h < HOLE_COUNT; h++) {
                if (h != blockedHole) {
                    candidates.add(Integer.valueOf(h));
                }
            }
        }
        int target = candidates.isEmpty() ? 0 : candidates.get(rng.nextInt(candidates.size())).intValue();
        attackHole(attackerSide, target, AnimationVariant.STANDARD);
    }

    private void advanceAfterResolve() {
        if (hp[0] <= 0 || hp[1] <= 0) {
            // The direct strike lands before reflection, independent of seat order.
            winnerSide = hp[0] <= 0 && hp[1] <= 0 ? resolveAttackerSide : (hp[0] <= 0 ? 1 : 0);
            heavyMalletActive = false;
            substituteActive = false;
            phase = MolePhase.MATCH_END;
            phaseTicksRemaining = MATCH_END_TICKS;
            events.addLast(new EventRecord(EventKind.MATCH_END, winnerSide, -1, 0,
                    AnimationVariant.STANDARD, false, false));
            return;
        }
        roundNumber++;
        blockedHole = -1;
        pendingBlockedHole = -1;
        excludedMask = 0;
        suspiciousMask = 0;
        decoyHole = -1;
        heavyMalletActive = false;
        attackerDiceBonus = false;
        substituteActive = false;
        thornVestActive = false;
        lastThornTriggered = false;
        attackerTailSlam = false;
        pendingHideHole = -1;
        hiddenHole = -1;
        attackHole = -1;
        attackerAimHole = -1;
        lastDamage = 0;
        lastDamagedSide = -1;
        resolveAttackerSide = -1;
        resolveHiderSide = -1;
        resolveTrickedByBell = false;
        lastSubstituteTriggered = false;
        lastHelmetTriggered = false;
        lastSide0Delta = 0;
        lastSide1Delta = 0;
        preResolveHp[0] = hp[0];
        preResolveHp[1] = hp[1];
        hpRevealTick = 0;
        if (supplyItemCount > 0 && (roundNumber - 1) % SUPPLY_INTERVAL_ROUNDS == 0) {
            enterSupplyPhase();
        } else if (needDiscard(0) + needDiscard(1) > 0) {
            phase = MolePhase.DISCARD_OVERFLOW;
            phaseTicksRemaining = 0;
            maidDiscardDelay[0] = 20;
            maidDiscardDelay[1] = 20;
        } else {
            enterHidePhase();
        }
    }

    public boolean isValidHideHole(int hole) {
        return hole >= 0 && hole < HOLE_COUNT && hole != blockedHole;
    }

    public boolean isValidAttackHole(int hole) {
        return hole >= 0 && hole < HOLE_COUNT && hole != blockedHole;
    }

    public int countSelectableHoles() {
        int count = 0;
        for (int h = 0; h < HOLE_COUNT; h++) {
            if (h != blockedHole) {
                count++;
            }
        }
        return count;
    }

    /**
     * Selects the hider's tentative hole without locking in yet, allowing decoy/item sequencing.
     */
    public ActionResult selectHideHole(int side, int hole) {
        if (phase != MolePhase.HIDE_PHASE) {
            return ActionResult.INVALID_PHASE;
        }
        if (side != getHiderSide()) {
            return ActionResult.INVALID_ROLE;
        }
        if (hole < 0 || hole >= HOLE_COUNT) {
            return ActionResult.INVALID_HOLE;
        }
        if (hole == blockedHole) {
            return ActionResult.HOLE_BLOCKED;
        }
        pendingHideHole = hole;
        return ActionResult.OK;
    }

    /**
     * Confirms hiding in the specified hole (or current {@code pendingHideHole} if hole == -1).
     */
    public ActionResult confirmHide(int side, int hole) {
        if (phase != MolePhase.HIDE_PHASE) {
            return ActionResult.INVALID_PHASE;
        }
        if (side != getHiderSide()) {
            return ActionResult.INVALID_ROLE;
        }
        int target = hole >= 0 ? hole : pendingHideHole;
        if (target < 0) {
            return ActionResult.NO_HOLE_SELECTED;
        }
        if (target >= HOLE_COUNT) {
            return ActionResult.INVALID_HOLE;
        }
        if (target == blockedHole) {
            return ActionResult.HOLE_BLOCKED;
        }
        pendingHideHole = target;
        hiddenHole = target;
        enterAttackPhase();
        return ActionResult.OK;
    }

    /**
     * Validates and applies an item from a player's inventory slot.
     */
    public ActionResult useItem(int side, int slot, int targetHole) {
        return useItemInternal(side, slot, targetHole, -1);
    }

    /** Deterministic test hook for FORTUNE_DICE (roll in 1..6; <=0 uses RNG). */
    public ActionResult useItemWithDiceRollForTest(int side, int slot, int targetHole, int forcedRoll) {
        return useItemInternal(side, slot, targetHole, forcedRoll);
    }

    private ActionResult useItemInternal(int side, int slot, int targetHole, int forcedRoll) {
        if (side != 0 && side != 1) {
            return ActionResult.INVALID_ROLE;
        }
        MoleRole role = roleOf(side);
        if (phase != MolePhase.HIDE_PHASE && phase != MolePhase.ATTACK_PHASE) {
            return ActionResult.INVALID_PHASE;
        }
        if (slot < 0 || slot >= items[side].size()) {
            return ActionResult.INVALID_SLOT;
        }
        MoleItemType item = items[side].get(slot);
        if (!item.isUsableIn(phase, role)) {
            return role == MoleRole.NONE
                    || (phase == MolePhase.HIDE_PHASE && role != MoleRole.HIDER && item != MoleItemType.HOLE_BOARD)
                    || (phase == MolePhase.ATTACK_PHASE && role != MoleRole.ATTACKER)
                    ? ActionResult.INVALID_ROLE : ActionResult.INVALID_PHASE;
        }

        // Remove the consumed item first for FORTUNE_DICE / STEAL_GLOVE safety; restore if effect fails.
        MoleItemType removed = items[side].remove(slot);
        ActionResult res = applyItemEffect(side, item, targetHole, forcedRoll);
        if (res != ActionResult.OK) {
            items[side].add(slot, removed);
        }
        return res;
    }

    private ActionResult applyItemEffect(int side, MoleItemType item, int targetHole, int forcedRoll) {
        switch (item) {
            case MAGNIFYING_GLASS: {
                List<Integer> excludable = new ArrayList<Integer>(HOLE_COUNT);
                for (int h = 0; h < HOLE_COUNT; h++) {
                    if (h != hiddenHole && h != blockedHole && ((excludedMask & (1 << h)) == 0)) {
                        excludable.add(Integer.valueOf(h));
                    }
                }
                if (excludable.isEmpty()) {
                    return ActionResult.NO_EXCLUDABLE_HOLE;
                }
                int pick = excludable.get(rng.nextInt(excludable.size())).intValue();
                excludedMask |= (1 << pick);
                events.addLast(new EventRecord(EventKind.ITEM_MAGNIFY, side, pick, 0,
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case HOLE_BOARD: {
                // Only 1 hole may ever be blocked per round so at least 2 holes remain open.
                if (blockedHole >= 0) {
                    return ActionResult.BOARD_STACK_LIMIT;
                }
                if (targetHole < 0 || targetHole >= HOLE_COUNT) {
                    return ActionResult.INVALID_HOLE;
                }
                // A sealed hole may never force a move into a publicly eliminated one.
                if (Integer.bitCount(excludedMask | (1 << targetHole)) == HOLE_COUNT) {
                    return ActionResult.NO_EXCLUDABLE_HOLE;
                }
                blockedHole = targetHole;
                pendingBlockedHole = -1;
                lastBoardCrushedDecoy = false;
                lastBoardDisplacedHider = false;
                // Crush any decoy bell sitting in the newly sealed hole.
                if (decoyHole == targetHole) {
                    decoyHole = -1;
                    suspiciousMask &= ~(1 << targetHole);
                    lastBoardCrushedDecoy = true;
                }
                excludedMask &= ~(1 << targetHole);
                if (phase == MolePhase.HIDE_PHASE && pendingHideHole == targetHole) {
                    for (int step = 1; step < HOLE_COUNT; step++) {
                        int alt = (targetHole + step) % HOLE_COUNT;
                        if (alt != blockedHole) {
                            pendingHideHole = alt;
                            break;
                        }
                    }
                } else if (phase == MolePhase.ATTACK_PHASE && hiddenHole == targetHole) {
                    // Safely relocate hider to an open hole not excluded by MAGNIFYING_GLASS so red X remains 100% true.
                    List<Integer> openUnexcluded = new ArrayList<Integer>(HOLE_COUNT);
                    for (int h = 0; h < HOLE_COUNT; h++) {
                        if (h != blockedHole && ((excludedMask & (1 << h)) == 0)) {
                            openUnexcluded.add(Integer.valueOf(h));
                        }
                    }
                    int relocated = openUnexcluded.get(rng.nextInt(openUnexcluded.size())).intValue();
                    hiddenHole = relocated;
                    pendingHideHole = relocated;
                    lastBoardDisplacedHider = true;
                }
                events.addLast(new EventRecord(EventKind.ITEM_BOARD, side, targetHole, 0,
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case HEAVY_MALLET: {
                if (heavyMalletActive) {
                    return ActionResult.ALREADY_ACTIVE;
                }
                heavyMalletActive = true;
                events.addLast(new EventRecord(EventKind.ITEM_MALLET, side, -1, MALLET_BONUS_DAMAGE,
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case DECOY_BELL: {
                if (decoyHole >= 0) {
                    return ActionResult.ALREADY_ACTIVE;
                }
                int chosen = targetHole;
                if (chosen < 0 || chosen >= HOLE_COUNT) {
                    return ActionResult.INVALID_HOLE;
                }
                if (chosen == blockedHole) {
                    return ActionResult.HOLE_BLOCKED;
                }
                decoyHole = chosen;
                // Wait until ATTACK_PHASE to make suspiciousMask public so timing matches the bell reveal.
                events.addLast(new EventRecord(EventKind.ITEM_DECOY_BELL, side, chosen, 0,
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case SUBSTITUTE_DOLL: {
                if (substituteActive) {
                    return ActionResult.ALREADY_ACTIVE;
                }
                substituteActive = true;
                events.addLast(new EventRecord(EventKind.ITEM_SUBSTITUTE, side, -1, 0,
                        AnimationVariant.DOLL_SWAP, false, false));
                return ActionResult.OK;
            }
            case SAFETY_HELMET: {
                if (helmetActive[side] || (side == getHiderSide() && thornVestActive)) {
                    return ActionResult.ALREADY_ACTIVE;
                }
                helmetActive[side] = true;
                events.addLast(new EventRecord(EventKind.ITEM_HELMET, side, -1, 1,
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case HEALING_CARROT: {
                if (hp[side] >= maxHp) {
                    return ActionResult.FULL_HP;
                }
                int before = hp[side];
                hp[side] = Math.min(maxHp, hp[side] + CARROT_HEAL);
                events.addLast(new EventRecord(EventKind.ITEM_CARROT, side, -1, hp[side] - before,
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case STEAL_GLOVE: {
                int opp = 1 - side;
                if (items[opp].isEmpty()) {
                    return ActionResult.NO_TARGET_ITEM;
                }
                int pickIdx = rng.nextInt(items[opp].size());
                MoleItemType stolen = items[opp].remove(pickIdx);
                items[side].add(stolen);
                lastStolenItem = stolen;
                events.addLast(new EventRecord(EventKind.ITEM_STEAL, side, -1, stolen.getId(),
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case TREMOR_DRUM: {
                int hider = getHiderSide();
                MoleItemType broken = null;
                int hole = -1;
                if (substituteActive) {
                    substituteActive = false;
                    broken = MoleItemType.SUBSTITUTE_DOLL;
                } else if (thornVestActive) {
                    thornVestActive = false;
                    broken = MoleItemType.THORN_VEST;
                } else if (helmetActive[hider]) {
                    helmetActive[hider] = false;
                    broken = MoleItemType.SAFETY_HELMET;
                } else if (decoyHole >= 0) {
                    hole = decoyHole;
                    suspiciousMask &= ~(1 << decoyHole);
                    decoyHole = -1;
                    broken = MoleItemType.DECOY_BELL;
                } else {
                    return ActionResult.NO_DEFENSE_ACTIVE;
                }
                lastDrumBrokenItem = broken;
                events.addLast(new EventRecord(EventKind.ITEM_DRUM, side, hole, broken.getId(),
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case THORN_VEST: {
                if (thornVestActive || helmetActive[side]) {
                    return ActionResult.ALREADY_ACTIVE;
                }
                thornVestActive = true;
                events.addLast(new EventRecord(EventKind.ITEM_THORN_USE, side, -1, 1,
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case FORTUNE_DICE: {
                int roll = (forcedRoll >= 1 && forcedRoll <= 6) ? forcedRoll : (1 + rng.nextInt(6));
                lastDiceRoll = roll;
                lastDiceDroppedItem = null;
                int outcome;
                if (roll <= 2) {
                    if (hp[side] > 1) {
                        hp[side] -= 1;
                        outcome = 0;
                    } else if (!items[side].isEmpty()) {
                        lastDiceDroppedItem = items[side].remove(rng.nextInt(items[side].size()));
                        outcome = 1;
                    } else {
                        outcome = 2;
                    }
                } else if (roll <= 4) {
                    int drawn = 0;
                    for (int i = 0; i < 2; i++) {
                        if (items[side].size() < HOTBAR_SIZE) {
                            items[side].add(MoleItemType.drawRandom(rng));
                            drawn++;
                        }
                    }
                    outcome = 3;
                    lastDiceRoll = roll;
                    lastDiceOutcome = outcome;
                    events.addLast(new EventRecord(EventKind.ITEM_DICE, side, roll, outcome * 16 + drawn,
                            AnimationVariant.STANDARD, false, false));
                    return ActionResult.OK;
                } else {
                    hp[side] = Math.min(maxHp, hp[side] + 1);
                    if (side == attackerSide) {
                        attackerDiceBonus = true;
                        outcome = 4;
                    } else {
                        if (!helmetActive[side] && !thornVestActive) {
                            helmetActive[side] = true;
                        } else if (items[side].size() < HOTBAR_SIZE) {
                            items[side].add(MoleItemType.drawRandom(rng));
                        }
                        outcome = 5;
                    }
                }
                lastDiceOutcome = outcome;
                events.addLast(new EventRecord(EventKind.ITEM_DICE, side, roll, outcome * 16,
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            default:
                return ActionResult.INVALID_SLOT;
        }
    }

    public ActionResult attackHole(int side, int hole) {
        return attackHole(side, hole, AnimationVariant.STANDARD);
    }

    /**
     * Resolves the attacker's strike on {@code hole} with an optional animation variant hook.
     */
    public ActionResult attackHole(int side, int hole, AnimationVariant variantOverride) {
        if (phase != MolePhase.ATTACK_PHASE) {
            return ActionResult.INVALID_PHASE;
        }
        if (side != attackerSide) {
            return ActionResult.INVALID_ROLE;
        }
        if (hole < 0 || hole >= HOLE_COUNT) {
            return ActionResult.INVALID_HOLE;
        }
        if (hole == blockedHole) {
            return ActionResult.HOLE_BLOCKED;
        }
        attackHole = hole;
        int hider = getHiderSide();
        publicAttackHistory[attackerSide][hole]++;
        if (hiddenHole >= 0 && hiddenHole < HOLE_COUNT) {
            publicHideHistory[hider][hiddenHole]++;
            lastRevealedHideHole = hiddenHole;
        }

        events.addLast(new EventRecord(EventKind.ATTACK_LAUNCHED, attackerSide, hole, 0,
                variantOverride != null ? variantOverride : AnimationVariant.STANDARD, false, false));

        if (hole == hiddenHole) {
            resolveHit(attackerSide, hider, variantOverride);
        } else {
            resolveMiss(attackerSide, hider, variantOverride);
        }
        return ActionResult.OK;
    }

    private void resolveHit(int attacker, int hider, AnimationVariant variantOverride) {
        phase = MolePhase.RESOLVE_HIT;
        // Snapshot pre-swap actors so thorn-vest role swaps never invert resolve animations or voices.
        resolveAttackerSide = attacker;
        resolveHiderSide = hider;
        resolveTrickedByBell = false;
        preResolveHp[0] = hp[0];
        preResolveHp[1] = hp[1];
        lastSide0Delta = 0;
        lastSide1Delta = 0;
        lastThornTriggered = false;
        attackerAimHole = -1;

        boolean rollSlam = isWineFoxSide(attacker)
                && rng.nextDouble() < (heavyMalletActive ? WINE_FOX_SLAM_HEAVY_WEIGHT : WINE_FOX_SLAM_WEIGHT);

        if (substituteActive) {
            // Substitute doll completely absorbs the strike; helmet & thorn stay untouched and attacker keeps turn.
            substituteActive = false;
            lastSubstituteTriggered = true;
            lastHelmetTriggered = false;
            lastDamage = 0;
            lastDamagedSide = hider;
            attackerTailSlam = rollSlam && variantOverride != AnimationVariant.STANDARD ? false : rollSlam;
            resolveVariant = AnimationVariant.DOLL_SWAP;
            hpRevealTick = MoleAnimationTimeline.IMPACT;
            phaseTicksRemaining = resolveTicks();
            events.addLast(new EventRecord(EventKind.RESOLVE_HIT, hider, hiddenHole, 0,
                    resolveVariant, true, false));
            return;
        }

        int rawDamage = BASE_HIT_DAMAGE
                + (heavyMalletActive ? MALLET_BONUS_DAMAGE : 0)
                + (attackerDiceBonus ? DICE_BONUS_DAMAGE : 0);
        boolean usedHelmet = false;
        if (helmetActive[hider]) {
            helmetActive[hider] = false;
            rawDamage = Math.max(0, rawDamage - 1);
            usedHelmet = true;
        }
        int actual = Math.min(hp[hider], rawDamage);
        hp[hider] -= actual;
        if (hider == 0) {
            lastSide0Delta = -actual;
        } else {
            lastSide1Delta = -actual;
        }

        boolean usedThorn = false;
        if (thornVestActive) {
            thornVestActive = false;
            usedThorn = true;
            lastThornTriggered = true;
            int reflect = Math.min(hp[attacker], THORN_REFLECT_DAMAGE);
            hp[attacker] -= reflect;
            if (attacker == 0) {
                lastSide0Delta = -reflect;
            } else {
                lastSide1Delta = -reflect;
            }
        }

        lastDamage = actual;
        lastDamagedSide = hider;
        lastSubstituteTriggered = false;
        lastHelmetTriggered = usedHelmet;
        if (isWineFoxSide(hider)) {
            resolveVariant = AnimationVariant.WINE_FOX_TAIL_PULL;
            attackerTailSlam = false;
            hpRevealTick = MoleAnimationTimeline.FOX_LAND;
        } else if (variantOverride != null && variantOverride != AnimationVariant.STANDARD) {
            resolveVariant = variantOverride;
            attackerTailSlam = (variantOverride == AnimationVariant.WINE_FOX_TAIL_SLAM);
            hpRevealTick = MoleAnimationTimeline.IMPACT;
        } else if (rollSlam) {
            resolveVariant = AnimationVariant.WINE_FOX_TAIL_SLAM;
            attackerTailSlam = true;
            hpRevealTick = MoleAnimationTimeline.IMPACT;
        } else {
            resolveVariant = AnimationVariant.STANDARD;
            attackerTailSlam = false;
            hpRevealTick = MoleAnimationTimeline.IMPACT;
        }
        phaseTicksRemaining = resolveTicks();
        events.addLast(new EventRecord(EventKind.RESOLVE_HIT, hider, hiddenHole, actual,
                resolveVariant, false, usedHelmet));

        if (usedThorn && hp[attacker] > 0 && hp[hider] > 0) {
            attackerSide = hider;
            events.addLast(new EventRecord(EventKind.ROLE_SWAPPED, attackerSide, -1, 0,
                    AnimationVariant.STANDARD, false, false));
        }
    }

    private void resolveMiss(int attacker, int hider, AnimationVariant variantOverride) {
        phase = MolePhase.RESOLVE_MISS;
        resolveAttackerSide = attacker;
        resolveHiderSide = hider;
        resolveTrickedByBell = attackHole >= 0 && attackHole == decoyHole;
        preResolveHp[0] = hp[0];
        preResolveHp[1] = hp[1];
        lastSide0Delta = 0;
        lastSide1Delta = 0;
        lastThornTriggered = false;
        attackerAimHole = -1;

        attackerTailSlam = isWineFoxSide(attacker)
                && rng.nextDouble() < (heavyMalletActive ? WINE_FOX_SLAM_HEAVY_WEIGHT : WINE_FOX_SLAM_WEIGHT);

        int rawDamage = MISS_COUNTER_DAMAGE;
        boolean usedHelmet = false;
        if (helmetActive[attacker]) {
            helmetActive[attacker] = false;
            rawDamage = Math.max(0, rawDamage - 1);
            usedHelmet = true;
        }
        int actual = Math.min(hp[attacker], rawDamage);
        hp[attacker] -= actual;
        if (attacker == 0) {
            lastSide0Delta = -actual;
        } else {
            lastSide1Delta = -actual;
        }
        lastDamage = actual;
        lastDamagedSide = attacker;
        lastSubstituteTriggered = false;
        lastHelmetTriggered = usedHelmet;
        if (variantOverride != null && variantOverride != AnimationVariant.STANDARD) {
            resolveVariant = variantOverride;
        } else if (isWineFoxSide(hider)) {
            resolveVariant = rng.nextDouble() < WINE_FOX_WHIP_WEIGHT
                    ? AnimationVariant.WINE_FOX_TAIL_WHIP : AnimationVariant.DODGE_TAUNT;
        } else {
            resolveVariant = rng.nextBoolean() ? AnimationVariant.MAID_BONK : AnimationVariant.DODGE_TAUNT;
        }
        hpRevealTick = actual > 0 ? MoleAnimationTimeline.counterBeat(resolveVariant) : MoleAnimationTimeline.IMPACT;

        phaseTicksRemaining = resolveTicks();
        events.addLast(new EventRecord(EventKind.RESOLVE_MISS, attacker, hiddenHole, actual,
                resolveVariant, false, usedHelmet));

        // Swap attacker/hider roles immediately on miss (unless the match ended).
        if (hp[attacker] > 0 && hp[hider] > 0) {
            attackerSide = hider;
            events.addLast(new EventRecord(EventKind.ROLE_SWAPPED, attackerSide, -1, 0,
                    AnimationVariant.STANDARD, false, false));
        }
    }

    /**
     * Produces a strictly privacy-safe view for the given recipient ({@code 0}, {@code 1}, or {@code -1} spectator).
     * Non-spectating bystanders and attackers NEVER see {@code hiddenHole}, {@code pendingHideHole},
     * unrevealed {@code substituteActive}, {@code thornVestActive}, or {@code attackerAimHole}.
     */
    public MoleViewSnapshot createView(int viewerSide) {
        return createView(viewerSide, false, false, hpRevealTick);
    }

    public MoleViewSnapshot createView(int viewerSide, boolean faceIntoWall) {
        return createView(viewerSide, faceIntoWall, false, hpRevealTick);
    }

    public MoleViewSnapshot createView(int viewerSide, boolean faceIntoWall, boolean spectator, int effectiveRevealTick) {
        boolean isSpec = spectator && viewerSide < 0;
        boolean isHider = (phase.isRunning() && viewerSide == getHiderSide());
        boolean isReveal = phase.isResolve() || phase == MolePhase.MATCH_END;

        int visibleHiddenHole = -1;
        if (isReveal) {
            visibleHiddenHole = hiddenHole;
        } else if ((isHider || isSpec) && phase.isHiderConcealed()) {
            visibleHiddenHole = hiddenHole >= 0 ? hiddenHole : pendingHideHole;
        }

        int visiblePendingHide = (phase == MolePhase.HIDE_PHASE && (isHider || isSpec)) ? pendingHideHole : -1;
        int visibleAttack = isReveal ? attackHole : -1;
        int visibleDecoyRevealed = isReveal ? decoyHole : -1;
        int visibleDecoyHole = (isReveal || isSpec || (phase == MolePhase.HIDE_PHASE && isHider)) ? decoyHole : -1;
        boolean visibleSub = (isHider || isSpec) ? substituteActive : (isReveal && lastSubstituteTriggered);
        boolean visibleThorn = (isHider || isSpec) ? thornVestActive : (isReveal && lastThornTriggered);
        int visibleAimHole = (isSpec && phase == MolePhase.ATTACK_PHASE) ? attackerAimHole : -1;
        boolean hiderLocked = isSpec && (phase == MolePhase.ATTACK_PHASE || (phase == MolePhase.HIDE_PHASE && hiddenHole >= 0));

        // During HIDE_PHASE only the hider/spectator sees decoy warning; once ATTACK_PHASE begins it is public.
        int visibleSuspicious = suspiciousMask;
        if (phase == MolePhase.HIDE_PHASE && (isHider || isSpec) && decoyHole >= 0) {
            visibleSuspicious |= (1 << decoyHole);
        }

        int revealTickOut = phase.isResolve() ? Math.max(0, effectiveRevealTick) : 0;

        return new MoleViewSnapshot(
                mode,
                phase,
                viewerSide,
                roleOf(viewerSide),
                attackerSide,
                roundNumber,
                phaseTicksRemaining,
                hp,
                new MoleItemType[][]{
                        items[0].toArray(new MoleItemType[0]),
                        items[1].toArray(new MoleItemType[0])
                },
                helmetActive,
                heavyMalletActive,
                visibleSub,
                isReveal && lastSubstituteTriggered,
                blockedHole,
                -1,
                excludedMask,
                visibleSuspicious,
                visibleHiddenHole,
                visiblePendingHide,
                visibleAttack,
                visibleDecoyRevealed,
                lastDamage,
                lastDamagedSide,
                lastSubstituteTriggered,
                lastHelmetTriggered,
                winnerSide,
                resolveVariant,
                phase.isHiderConcealed(),
                publicHideHistory,
                publicAttackHistory,
                lastRevealedHideHole,
                lastSide0Delta,
                lastSide1Delta,
                aiDifficulty,
                phase.isResolve() && faceIntoWall,
                preResolveHp,
                revealTickOut,
                maxHp,
                supplyItemCount,
                isSpec,
                visibleAimHole,
                hiderLocked,
                visibleDecoyHole,
                visibleThorn,
                isReveal && lastThornTriggered,
                attackerDiceBonus,
                phase.isResolve() && attackerTailSlam,
                resolveElapsedTicks()
        );
    }
}
