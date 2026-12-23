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
    public static final int MAX_HP = 6;
    public static final int MAX_ITEMS = 4;
    public static final int SUPPLY_COUNT = 2;
    public static final int HOTBAR_SIZE = MAX_ITEMS + SUPPLY_COUNT;
    public static final int SUPPLY_INTERVAL_ROUNDS = 2;
    public static final int HOLE_COUNT = MoleRouletteGeometry.HOLE_COUNT;

    public static final int BASE_HIT_DAMAGE = 2;
    public static final int MALLET_BONUS_DAMAGE = 1;
    public static final int MISS_COUNTER_DAMAGE = 1;
    public static final int CARROT_HEAL = 1;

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
        NO_HOLE_SELECTED
    }

    private final Random rng;
    private final int[] hp = new int[]{MAX_HP, MAX_HP};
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
    private boolean substituteActive = false;

    private int lastDamage = 0;
    private int lastDamagedSide = -1;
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
        return phase == MolePhase.RESOLVE_MISS ? lastDamagedSide : attackerSide;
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
        this.hp[0] = MAX_HP;
        this.hp[1] = MAX_HP;
        events.addLast(new EventRecord(EventKind.MATCH_START, attackerSide, -1, 0, AnimationVariant.STANDARD, false, false));
        enterSupplyPhase();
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
        hp[0] = MAX_HP;
        hp[1] = MAX_HP;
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
        heavyMalletActive = false;
        substituteActive = false;
        lastDamage = 0;
        lastDamagedSide = -1;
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
     * Test/tooling helper to set HP directly within 1..MAX_HP.
     */
    public void setHpForTest(int side, int value) {
        if (side == 0 || side == 1) {
            hp[side] = Math.max(0, Math.min(MAX_HP, value));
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
        for (int s = 0; s < 2; s++) {
            int granted = 0;
            for (int i = 0; i < SUPPLY_COUNT; i++) {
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
            if (myHp <= 3) {
                switch (item) {
                    case HEALING_CARROT: return 3.2;
                    case SUBSTITUTE_DOLL: return 3.0;
                    case SAFETY_HELMET: return 2.6;
                    case MAGNIFYING_GLASS: return 2.4;
                    case HEAVY_MALLET: return 2.0;
                    case HOLE_BOARD: return 1.8;
                    case DECOY_BELL: return 1.1;
                    default: return 1.0;
                }
            }
            switch (item) {
                case MAGNIFYING_GLASS: return 3.0;
                case HEAVY_MALLET: return 2.8;
                case SUBSTITUTE_DOLL: return 2.5;
                case HOLE_BOARD: return 2.1;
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
        excludedMask = 0;
        suspiciousMask = 0;
        decoyHole = -1;
        heavyMalletActive = false;
        substituteActive = false;
        lastDamage = 0;
        lastDamagedSide = -1;
        lastSubstituteTriggered = false;
        lastHelmetTriggered = false;
        lastSide0Delta = 0;
        lastSide1Delta = 0;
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
            winnerSide = hp[0] <= 0 ? 1 : 0;
            heavyMalletActive = false;
            substituteActive = false;
            phase = MolePhase.MATCH_END;
            phaseTicksRemaining = MATCH_END_TICKS;
            events.addLast(new EventRecord(EventKind.MATCH_END, winnerSide, -1, 0,
                    AnimationVariant.STANDARD, false, false));
            return;
        }
        roundNumber++;
        blockedHole = pendingBlockedHole;
        pendingBlockedHole = -1;
        excludedMask = 0;
        suspiciousMask = 0;
        decoyHole = -1;
        heavyMalletActive = false;
        substituteActive = false;
        pendingHideHole = -1;
        hiddenHole = -1;
        attackHole = -1;
        lastDamage = 0;
        lastDamagedSide = -1;
        lastSubstituteTriggered = false;
        lastHelmetTriggered = false;
        lastSide0Delta = 0;
        lastSide1Delta = 0;
        // Round 1 got initial supply; thereafter supply every 2 rounds (round 3, 5, 7...).
        if ((roundNumber - 1) % SUPPLY_INTERVAL_ROUNDS == 0) {
            enterSupplyPhase();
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
        if (side != 0 && side != 1) {
            return ActionResult.INVALID_ROLE;
        }
        MoleRole role = roleOf(side);
        if (phase != MolePhase.HIDE_PHASE && phase != MolePhase.ATTACK_PHASE) {
            return ActionResult.INVALID_PHASE;
        }
        if (role == MoleRole.NONE || (phase == MolePhase.HIDE_PHASE && role != MoleRole.HIDER)
                || (phase == MolePhase.ATTACK_PHASE && role != MoleRole.ATTACKER)) {
            return ActionResult.INVALID_ROLE;
        }
        if (slot < 0 || slot >= items[side].size()) {
            return ActionResult.INVALID_SLOT;
        }
        MoleItemType item = items[side].get(slot);
        if (!item.isUsableIn(phase, role)) {
            return ActionResult.INVALID_PHASE;
        }

        ActionResult res = applyItemEffect(side, item, targetHole);
        if (res == ActionResult.OK) {
            items[side].remove(slot);
        }
        return res;
    }

    private ActionResult applyItemEffect(int side, MoleItemType item, int targetHole) {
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
                if (pendingBlockedHole >= 0) {
                    return ActionResult.BOARD_STACK_LIMIT;
                }
                if (targetHole < 0 || targetHole >= HOLE_COUNT) {
                    return ActionResult.INVALID_HOLE;
                }
                pendingBlockedHole = targetHole;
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
                if (chosen < 0) {
                    return ActionResult.INVALID_HOLE;
                }
                if (chosen >= HOLE_COUNT) {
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
                if (helmetActive[side]) {
                    return ActionResult.ALREADY_ACTIVE;
                }
                helmetActive[side] = true;
                events.addLast(new EventRecord(EventKind.ITEM_HELMET, side, -1, 1,
                        AnimationVariant.STANDARD, false, false));
                return ActionResult.OK;
            }
            case HEALING_CARROT: {
                if (hp[side] >= MAX_HP) {
                    return ActionResult.FULL_HP;
                }
                int before = hp[side];
                hp[side] = Math.min(MAX_HP, hp[side] + CARROT_HEAL);
                events.addLast(new EventRecord(EventKind.ITEM_CARROT, side, -1, hp[side] - before,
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
        lastSide0Delta = 0;
        lastSide1Delta = 0;

        if (substituteActive) {
            // Substitute doll completely absorbs the strike; helmet stays untouched and attacker keeps turn.
            substituteActive = false;
            lastSubstituteTriggered = true;
            lastHelmetTriggered = false;
            lastDamage = 0;
            lastDamagedSide = hider;
            resolveVariant = AnimationVariant.DOLL_SWAP;
            phaseTicksRemaining = resolveTicks();
            events.addLast(new EventRecord(EventKind.RESOLVE_HIT, hider, hiddenHole, 0,
                    resolveVariant, true, false));
            return;
        }

        int rawDamage = BASE_HIT_DAMAGE + (heavyMalletActive ? MALLET_BONUS_DAMAGE : 0);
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
        lastDamage = actual;
        lastDamagedSide = hider;
        lastSubstituteTriggered = false;
        lastHelmetTriggered = usedHelmet;
        resolveVariant = isWineFoxSide(hider) ? AnimationVariant.WINE_FOX_TAIL_PULL
                : (variantOverride != null && variantOverride != AnimationVariant.STANDARD)
                ? variantOverride : AnimationVariant.STANDARD;
        phaseTicksRemaining = resolveTicks();
        events.addLast(new EventRecord(EventKind.RESOLVE_HIT, hider, hiddenHole, actual,
                resolveVariant, false, usedHelmet));
    }

    private void resolveMiss(int attacker, int hider, AnimationVariant variantOverride) {
        phase = MolePhase.RESOLVE_MISS;
        lastSide0Delta = 0;
        lastSide1Delta = 0;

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
        resolveVariant = isWineFoxSide(hider) ? AnimationVariant.WINE_FOX_TAIL_WHIP
                : (variantOverride != null && variantOverride != AnimationVariant.STANDARD)
                ? variantOverride : (rng.nextBoolean() ? AnimationVariant.MAID_BONK : AnimationVariant.DODGE_TAUNT);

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
     * Never exposes {@code hiddenHole}, {@code pendingHideHole}, or unrevealed {@code substituteActive} to the opponent.
     */
    public MoleViewSnapshot createView(int viewerSide) {
        return createView(viewerSide, false);
    }

    public MoleViewSnapshot createView(int viewerSide, boolean faceIntoWall) {
        boolean isHider = (phase.isRunning() && viewerSide == getHiderSide());
        boolean isReveal = phase.isResolve() || phase == MolePhase.MATCH_END;

        int visibleHiddenHole = -1;
        if (isReveal) {
            visibleHiddenHole = hiddenHole;
        } else if (isHider && phase.isHiderConcealed()) {
            visibleHiddenHole = hiddenHole >= 0 ? hiddenHole : pendingHideHole;
        }

        int visiblePendingHide = (phase == MolePhase.HIDE_PHASE && isHider) ? pendingHideHole : -1;
        int visibleAttack = isReveal ? attackHole : -1;
        int visibleDecoyRevealed = isReveal ? decoyHole : -1;
        boolean visibleSub = isHider ? substituteActive : (isReveal && lastSubstituteTriggered);

        // During HIDE_PHASE only the hider sees their own decoy warning; once ATTACK_PHASE begins it is public.
        int visibleSuspicious = suspiciousMask;
        if (phase == MolePhase.HIDE_PHASE && isHider && decoyHole >= 0) {
            visibleSuspicious |= (1 << decoyHole);
        }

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
                pendingBlockedHole,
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
                aiDifficulty, phase.isResolve() && faceIntoWall
        );
    }
}
