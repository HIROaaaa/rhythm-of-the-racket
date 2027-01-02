package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.FolioMatch;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.MatchLog;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Server-side Spirit Folios match session hosted by {@link CardTableBlockEntity}.
 *
 * <p>Manages:
 * <ul>
 *   <li>Post-start creature draft phase ({@code SELECTING}) dealing 2 disjoint starter creatures per seat (8 total);</li>
 *   <li>Monotonic match-scoped {@code stateSeq} preventing unrelated table syncs from dropping player clicks;</li>
 *   <li>Automatic skipping of single-option {@code PASS}-only response windows (e.g. Milk/Block/Rescue with no matching card);</li>
 *   <li>Tick-driven {@link FolioMatch} execution, async LLM polling, timeout/disconnect delegation, and replay-triple retention.</li>
 * </ul>
 */
public final class FolioTableSession {
    public static final int SOUND_NONE = 0;
    public static final int SOUND_CARD = 1;
    public static final int SOUND_DAMAGE = 2;
    public static final int SOUND_HEAL = 3;
    public static final int SOUND_SKILL = 4;
    public static final int SOUND_CRAFT = 5;
    public static final int SOUND_DIMENSION = 6;
    public static final int SOUND_VICTORY = 7;
    public static final int SOUND_EXPLODE = 8;
    public static final int SOUND_EQUIP = 9;
    public static final int SOUND_LIGHTNING = 10;
    public static final int SOUND_SONIC = 11;
    public static final int SOUND_ROD = 12;
    public static final int SOUND_TOTEM = 13;
    public static final int SOUND_TELEPORT = 14;
    public static final int SOUND_ENCHANT = 15;
    public static final int SOUND_CREEPER_CHARGE = 16;
    public static final int SOUND_WEATHER = 17;

    /** Minimum server-side AI pacing cadence buckets (ticks at STANDARD 1.0x speed). */
    public enum PaceCategory {
        /** Normal card plays, creature skills, workbench crafts, and XP enchanting (~2.6s at STANDARD). */
        PLAY_OR_SKILL(52),
        /** Response windows: Block, Milk counter, Guard, Rescue, Teleport, Punch, Trade/Offer, or passing a response (~1.8s). */
        RESPONSE(36),
        /** Natural thinking pause when an AI seat enters a fresh PLAY turn before playing its first card (~1.4s). */
        TURN_START(28),
        /** Turn handoff, end-turn pass, discard, Amethyst arrange, and draft picks (~1.3s). */
        PHASE_OR_END(26);

        public final int standardTicks;

        PaceCategory(int standardTicks) {
            this.standardTicks = standardTicks;
        }
    }

    public static final class StepOutcome {
        public static final StepOutcome NONE = new StepOutcome(
                false, false, -1, 0, SOUND_NONE, false,
                Collections.<FolioPlayAnim.Cue>emptyList(),
                Collections.<FolioVoiceArbiter.Candidate>emptyList());

        public final boolean changed;
        public final boolean finished;
        public final int actorSeat;
        public final int damagedMask;
        public final int soundCue;
        public final boolean timedOutHuman;
        public final List<FolioPlayAnim.Cue> animCues;
        public final List<FolioVoiceArbiter.Candidate> voiceCandidates;

        public StepOutcome(boolean changed, boolean finished, int actorSeat, int damagedMask,
                           int soundCue, boolean timedOutHuman, List<FolioPlayAnim.Cue> animCues) {
            this(changed, finished, actorSeat, damagedMask, soundCue, timedOutHuman, animCues,
                    Collections.<FolioVoiceArbiter.Candidate>emptyList());
        }

        public StepOutcome(boolean changed, boolean finished, int actorSeat, int damagedMask,
                           int soundCue, boolean timedOutHuman, List<FolioPlayAnim.Cue> animCues,
                           List<FolioVoiceArbiter.Candidate> voiceCandidates) {
            this.changed = changed;
            this.finished = finished;
            this.actorSeat = actorSeat;
            this.damagedMask = damagedMask;
            this.soundCue = soundCue;
            this.timedOutHuman = timedOutHuman;
            this.animCues = animCues == null || animCues.isEmpty()
                    ? Collections.<FolioPlayAnim.Cue>emptyList()
                    : Collections.unmodifiableList(new ArrayList<FolioPlayAnim.Cue>(animCues));
            this.voiceCandidates = voiceCandidates == null || voiceCandidates.isEmpty()
                    ? Collections.<FolioVoiceArbiter.Candidate>emptyList()
                    : Collections.unmodifiableList(new ArrayList<FolioVoiceArbiter.Candidate>(voiceCandidates));
        }
    }

    private static final int MAX_RECENT_EVENTS = 6;
    private static final int MAX_AUTOSKIP_STEPS = 16;

    public final FolioTableSettings settings = new FolioTableSettings();
    public final FolioVoiceArbiter voiceArbiter = new FolioVoiceArbiter();

    private boolean selecting;
    private long pendingSeed;
    private final MatchConfig.Trait[][] draftCandidates = new MatchConfig.Trait[4][];
    private final MatchConfig.Trait[] draftChoices = new MatchConfig.Trait[4];
    private int draftLockedMask;
    private int draftTakenMask;
    private int stateSeq;

    private FolioMatch match;
    private final Map<Integer, Card> deckIndex = new HashMap<Integer, Card>();
    private FolioReplayRecord lastReplay;
    private FolioSyncSnapshot.PublicView finishedSummary;
    private final Deque<FolioSyncSnapshot.PublicEvent> recentEvents = new ArrayDeque<FolioSyncSnapshot.PublicEvent>();

    private long deadlineTick;
    private int timeoutTotalTicks;
    private long aiDelayUntilTick;
    private int lastTurnStartTurn = -1;
    private int lastTurnStartSeat = -1;
    private PaceCategory lastPaceCategory = PaceCategory.PHASE_OR_END;
    private long aiRequestDeadlineMs;
    private ResolverStack.Window pendingDecisionWindow;
    private int lastActionSeat = -1;
    private long lastActionTick = -100L;
    private int lastDamagedSeat = -1;
    private long lastDamagedTick = -100L;
    private int lastLogIndex;
    private int eventSeq;
    private int animSeq;
    private int disconnectedTicks;

    public boolean selecting() {
        return selecting;
    }

    public boolean active() {
        return selecting || (match != null && match.result() == GameMode.Result.PLAYING);
    }

    public boolean hasSummary() {
        return selecting || match != null || finishedSummary != null;
    }

    public int stateSeq() {
        return stateSeq;
    }

    public int draftLockedMask() {
        return draftLockedMask;
    }

    public int draftTakenMask() {
        return draftTakenMask;
    }

    public MatchConfig.Trait[] draftCandidatesForSeat(int seat) {
        if (!selecting || seat < 0 || seat >= 4 || draftCandidates[seat] == null) return new MatchConfig.Trait[0];
        return draftCandidates[seat].clone();
    }

    public int actorSeat() {
        return (!selecting && match != null && match.result() == GameMode.Result.PLAYING) ? match.actor() : -1;
    }

    public FolioMatch match() {
        return match;
    }

    public FolioReplayRecord lastReplay() {
        return lastReplay;
    }

    public long deadlineTick() {
        return deadlineTick;
    }

    public long aiDelayUntilTick() {
        return aiDelayUntilTick;
    }

    public PaceCategory lastPaceCategory() {
        return lastPaceCategory;
    }

    /** Computes the AI pacing delay (in ticks) for a given action category under current speed settings. */
    public int computeAiDelayTicks(PaceCategory category, boolean fastMode) {
        int base = category == null ? PaceCategory.PLAY_OR_SKILL.standardTicks : category.standardTicks;
        int scaled = settings.aiPace().scaleTicks(base);
        return fastMode ? Math.max(1, (scaled + 9) / 10) : scaled;
    }

    /**
     * Starts a new Spirit Folios session by entering the post-start {@code SELECTING} draft phase.
     * For {@code draftChoices == 2}, deals 4 strictly disjoint 2-candidate pools from the 8 starters;
     * for {@code draftChoices >= 3} (3 or 4), deals {@code draftChoices} distinct candidates per seat
     * with live {@code draftTakenMask} conflict prevention and automatic untaken backfill (zero deadlock).
     */
    public void start(long seed, long nowTick, boolean fastMode) {
        pendingSeed = seed;
        match = null;
        deckIndex.clear();
        finishedSummary = null;
        recentEvents.clear();
        voiceArbiter.reset(false);
        lastLogIndex = 0;
        eventSeq = 0;
        lastActionSeat = -1;
        lastActionTick = -100L;
        lastDamagedSeat = -1;
        lastDamagedTick = -100L;
        disconnectedTicks = 0;
        aiRequestDeadlineMs = 0L;
        pendingDecisionWindow = null;
        lastTurnStartTurn = -1;
        lastTurnStartSeat = -1;
        lastPaceCategory = PaceCategory.PHASE_OR_END;

        int choicesPerSeat = settings.draftChoices();
        if (choicesPerSeat <= 2) {
            List<MatchConfig.Trait> pool = new ArrayList<MatchConfig.Trait>(Arrays.asList(FolioTableSettings.STANDARD_TRAITS));
            Collections.shuffle(pool, new Random(seed ^ 0x5EEDBEEFL));
            for (int i = 0; i < 4; i++) {
                draftCandidates[i] = new MatchConfig.Trait[] { pool.get(i * 2), pool.get(i * 2 + 1) };
                draftChoices[i] = null;
            }
        } else {
            for (int i = 0; i < 4; i++) {
                List<MatchConfig.Trait> pool = new ArrayList<MatchConfig.Trait>(Arrays.asList(FolioTableSettings.STANDARD_TRAITS));
                Collections.shuffle(pool, new Random(seed ^ (0x5EEDBEEFL + i * 0x9E3779B97F4A7C15L)));
                MatchConfig.Trait[] arr = new MatchConfig.Trait[choicesPerSeat];
                for (int k = 0; k < choicesPerSeat; k++) {
                    arr[k] = pool.get(k);
                }
                draftCandidates[i] = arr;
                draftChoices[i] = null;
            }
        }
        draftLockedMask = 0;
        draftTakenMask = 0;
        selecting = true;
        timeoutTotalTicks = settings.responseTimeoutTicks();
        deadlineTick = nowTick + timeoutTotalTicks;
        aiDelayUntilTick = nowTick + computeAiDelayTicks(PaceCategory.PHASE_OR_END, fastMode);
        stateSeq++;
    }

    /** Starts directly in {@code PLAYING} with an explicit {@link MatchConfig} (used for deterministic tests/replays). */
    public void startWithConfig(long seed, MatchConfig config, long nowTick, boolean fastMode) {
        startWithConfig(seed, config, nowTick, fastMode, 0, false);
    }

    private void startWithConfig(long seed, MatchConfig config, long nowTick, boolean fastMode,
                                 int aiSeatMask, boolean fromDraft) {
        selecting = false;
        draftLockedMask = 0;
        draftTakenMask = 0;
        match = new FolioMatch(seed, config);
        deckIndex.clear();
        for (Card c : config.deck) {
            deckIndex.put(c.instance, c);
        }
        finishedSummary = null;
        recentEvents.clear();
        voiceArbiter.reset(fromDraft);
        lastLogIndex = 0;
        eventSeq = 0;
        lastActionSeat = -1;
        lastActionTick = -100L;
        lastDamagedSeat = -1;
        lastDamagedTick = -100L;
        disconnectedTicks = 0;
        aiRequestDeadlineMs = 0L;
        pendingDecisionWindow = null;
        lastTurnStartTurn = -1;
        lastTurnStartSeat = -1;
        lastPaceCategory = PaceCategory.PHASE_OR_END;
        timeoutTotalTicks = settings.responseTimeoutTicks();
        deadlineTick = nowTick + timeoutTotalTicks;
        pendingDecisionWindow = null;
        autoSkipTrivialResponses(aiSeatMask);
        drainPublicEvents(false);
        lastTurnStartTurn = -1;
        lastTurnStartSeat = -1;
        if (match != null && match.result() == GameMode.Result.PLAYING) {
            int initActor = match.actor();
            if (initActor >= 0 && initActor < 4 && match.view(initActor).window == ResolverStack.Window.PLAY) {
                lastTurnStartTurn = match.turns();
                lastTurnStartSeat = initActor;
            }
        }
        lastPaceCategory = PaceCategory.TURN_START;
        aiDelayUntilTick = nowTick + computeAiDelayTicks(PaceCategory.TURN_START, fastMode);
        stateSeq++;
    }

    public void clearLive() {
        selecting = false;
        draftLockedMask = 0;
        draftTakenMask = 0;
        Arrays.fill(draftChoices, null);
        Arrays.fill(draftCandidates, null);
        match = null;
        deckIndex.clear();
        finishedSummary = null;
        recentEvents.clear();
        voiceArbiter.reset(false);
        deadlineTick = 0L;
        aiDelayUntilTick = 0L;
        lastTurnStartTurn = -1;
        lastTurnStartSeat = -1;
        lastPaceCategory = PaceCategory.PHASE_OR_END;
        aiRequestDeadlineMs = 0L;
        pendingDecisionWindow = null;
        lastActionSeat = -1;
        lastActionTick = -100L;
        lastDamagedSeat = -1;
        lastDamagedTick = -100L;
        lastLogIndex = 0;
        disconnectedTicks = 0;
        stateSeq++;
    }

    public void shiftPause(long elapsedTicks) {
        if (elapsedTicks <= 0L) return;
        if (deadlineTick > 0L) deadlineTick += elapsedTicks;
        if (aiDelayUntilTick > 0L) aiDelayUntilTick += elapsedTicks;
        if (lastActionTick >= 0L) lastActionTick += elapsedTicks;
        if (lastDamagedTick >= 0L) lastDamagedTick += elapsedTicks;
        voiceArbiter.shiftPause(elapsedTicks);
    }

    /** Selects a real-maid speaker for match-start voice ({@code folio_start}). */
    public FolioVoiceArbiter.Cue selectStartVoice(int realMaidMask, long nowTick, Random rng) {
        return voiceArbiter.selectStart(realMaidMask, nowTick, rng);
    }

    /** Selects at most one arbitrated real-maid voice cue for a settled step outcome. */
    public FolioVoiceArbiter.Cue selectStepVoice(StepOutcome outcome, int realMaidMask, long nowTick, Random rng) {
        if (outcome == null || outcome.voiceCandidates.isEmpty()) {
            return null;
        }
        int aliveMask = currentAliveMask();
        if (aliveMask == 0 && finishedSummary != null) {
            for (int i = 0; i < 4; i++) {
                if (finishedSummary.seats[i].alive) aliveMask |= (1 << i);
            }
        }
        return voiceArbiter.select(outcome.voiceCandidates, realMaidMask, aliveMask, nowTick, rng);
    }

    /** Records that a previously selected voice cue actually played (consuming table/per-maid cooldowns). */
    public void commitVoice(FolioVoiceArbiter.Cue cue, long nowTick) {
        voiceArbiter.commit(cue, nowTick);
    }

    /** Submits a human player's creature pick during the {@code SELECTING} draft phase. */
    public StepOutcome submitDraft(int seat, MatchConfig.Trait chosen, long nowTick, boolean fastMode, int aiSeatMask) {
        if (!selecting || seat < 0 || seat >= 4 || chosen == null || chosen == MatchConfig.Trait.NONE) {
            return StepOutcome.NONE;
        }
        if ((draftLockedMask & (1 << seat)) != 0) {
            return StepOutcome.NONE;
        }
        if (isTraitTaken(chosen) || !isInCandidates(seat, chosen)) {
            return StepOutcome.NONE;
        }
        lockSeatDraft(seat, chosen);
        if (draftLockedMask == 0b1111) {
            finalizeDraft(nowTick, fastMode, aiSeatMask);
            return new StepOutcome(true, false, seat, 0, SOUND_SKILL, false, Collections.<FolioPlayAnim.Cue>emptyList());
        }
        // If all remaining unlocked seats are AI seats, let them lock after one clean draft beat (never tick+0).
        int remaining = 0b1111 & ~draftLockedMask;
        if ((remaining & ~aiSeatMask) == 0) {
            long promptDelay = fastMode ? 1L : computeAiDelayTicks(PaceCategory.PHASE_OR_END, false);
            aiDelayUntilTick = nowTick + promptDelay;
        }
        stateSeq++;
        return new StepOutcome(true, false, seat, 0, SOUND_CARD, false, Collections.<FolioPlayAnim.Cue>emptyList());
    }

    private boolean isTraitTaken(MatchConfig.Trait t) {
        return t == null || t == MatchConfig.Trait.NONE || (draftTakenMask & (1 << t.ordinal())) != 0;
    }

    private boolean isInCandidates(int seat, MatchConfig.Trait t) {
        MatchConfig.Trait[] pool = draftCandidates[seat];
        if (pool == null) return false;
        for (int i = 0; i < pool.length; i++) {
            if (pool[i] == t) return true;
        }
        return false;
    }

    private void lockSeatDraft(int seat, MatchConfig.Trait chosen) {
        draftChoices[seat] = chosen;
        draftLockedMask |= (1 << seat);
        draftTakenMask |= (1 << chosen.ordinal());
        // Anti-deadlock backfill: guarantee every remaining unlocked seat has at least one untaken candidate.
        for (int s = 0; s < 4; s++) {
            if ((draftLockedMask & (1 << s)) == 0) {
                ensureSeatHasAvailableCandidate(s);
            }
        }
    }

    private void ensureSeatHasAvailableCandidate(int seat) {
        MatchConfig.Trait[] pool = draftCandidates[seat];
        if (pool == null || pool.length == 0) return;
        for (int i = 0; i < pool.length; i++) {
            if (!isTraitTaken(pool[i])) {
                return;
            }
        }
        MatchConfig.Trait backfill = findFirstUntakenTrait(seat);
        if (backfill != null) {
            pool[0] = backfill;
        }
    }

    private MatchConfig.Trait findFirstUntakenTrait(int seat) {
        int start = Math.abs((int) ((pendingSeed ^ (seat * 31L)) % FolioTableSettings.STANDARD_TRAITS.length));
        for (int k = 0; k < FolioTableSettings.STANDARD_TRAITS.length; k++) {
            MatchConfig.Trait candidate = FolioTableSettings.STANDARD_TRAITS[(start + k) % FolioTableSettings.STANDARD_TRAITS.length];
            if (!isTraitTaken(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private MatchConfig.Trait firstAvailableCandidate(int seat) {
        ensureSeatHasAvailableCandidate(seat);
        MatchConfig.Trait[] pool = draftCandidates[seat];
        if (pool != null) {
            for (int i = 0; i < pool.length; i++) {
                if (!isTraitTaken(pool[i])) {
                    return pool[i];
                }
            }
        }
        return findFirstUntakenTrait(seat);
    }

    private void finalizeDraft(long nowTick, boolean fastMode, int aiSeatMask) {
        MatchConfig.Trait[] chosen = new MatchConfig.Trait[4];
        int usedMask = 0;
        for (int i = 0; i < 4; i++) {
            MatchConfig.Trait c = draftChoices[i];
            if (c == null || c == MatchConfig.Trait.NONE || (usedMask & (1 << c.ordinal())) != 0) {
                c = firstAvailableCandidate(i);
                if (c == null || (usedMask & (1 << c.ordinal())) != 0) {
                    for (MatchConfig.Trait fallback : FolioTableSettings.STANDARD_TRAITS) {
                        if ((usedMask & (1 << fallback.ordinal())) == 0) {
                            c = fallback;
                            break;
                        }
                    }
                }
            }
            chosen[i] = c;
            usedMask |= (1 << c.ordinal());
        }
        startWithConfig(pendingSeed, MatchConfig.standard(
                settings.weatherRules(), settings.xpEnchantRules(), chosen), nowTick, fastMode, aiSeatMask, true);
    }

    private MatchConfig.Trait chooseAiDraftCandidate(int seat) {
        ensureSeatHasAvailableCandidate(seat);
        MatchConfig.Trait[] pool = draftCandidates[seat];
        MatchConfig.Trait best = null;
        int bestScore = Integer.MIN_VALUE;
        if (pool != null) {
            for (int i = 0; i < pool.length; i++) {
                MatchConfig.Trait cand = pool[i];
                if (isTraitTaken(cand)) continue;
                int score = draftHeuristicScore(seat, cand);
                if (score > bestScore) {
                    bestScore = score;
                    best = cand;
                }
            }
        }
        return best != null ? best : findFirstUntakenTrait(seat);
    }

    private int draftHeuristicScore(int seat, MatchConfig.Trait t) {
        // Subtle seat-position preference while keeping AI picks varied and strong in 2v2.
        int base;
        switch (t) {
            case WARDEN: base = 92; break;
            case SKELETON: base = 88; break;
            case GOLEM: base = 86; break;
            case VILLAGER: base = 85; break;
            case WITCH: base = 84; break;
            case ZOMBIE: base = 82; break;
            case ENDERMAN: base = 80; break;
            case CREEPER: base = 78; break;
            default: base = 50; break;
        }
        // Front-line seats (0, 1) slightly favor sturdy fighters; back-line (2, 3) favor reach/support.
        if ((seat == 0 || seat == 1) && (t == MatchConfig.Trait.WARDEN || t == MatchConfig.Trait.GOLEM || t == MatchConfig.Trait.ZOMBIE)) {
            base += 6;
        }
        if ((seat == 2 || seat == 3) && (t == MatchConfig.Trait.SKELETON || t == MatchConfig.Trait.WITCH || t == MatchConfig.Trait.VILLAGER)) {
            base += 6;
        }
        int tieBreak = (int) (((pendingSeed >>> (seat * 7)) ^ t.ordinal()) & 7L);
        return base + tieBreak;
    }

    public StepOutcome submitHuman(int seat, Action action, long nowTick, boolean fastMode) {
        return submitHuman(seat, action, nowTick, fastMode, 0);
    }

    public StepOutcome submitHuman(int seat, Action action, long nowTick, boolean fastMode, int aiSeatMask) {
        if (selecting || !active() || action == null || match.decisionPending()) {
            return StepOutcome.NONE;
        }
        if (seat < 0 || seat >= 4 || match.actor() != seat || action.seat != seat) {
            return StepOutcome.NONE;
        }
        PlayerPrivateView view = match.view(seat);
        if (!view.legal().contains(action)) {
            return StepOutcome.NONE;
        }
        ResolverStack.Window windowBefore = view.window;
        match.submit(action, Action.Source.PLAYER);
        disconnectedTicks = 0;
        return finishStep(seat, action.kind != Action.Kind.PASS, nowTick, fastMode, false, aiSeatMask, windowBefore);
    }

    public StepOutcome tick(long nowTick, long nowMillis, int aiSeatMask, int disconnectedHumanMask,
                            boolean fastMode, DecisionClient llmClient, int llmTimeoutMs) {
        if (!active()) {
            return StepOutcome.NONE;
        }
        if (selecting) {
            return tickSelecting(nowTick, aiSeatMask, disconnectedHumanMask, fastMode);
        }
        if (autoSkipTrivialResponses(aiSeatMask)) {
            return finishStep(-1, false, nowTick, fastMode, false, aiSeatMask, null);
        }
        if (!active()) {
            return StepOutcome.NONE;
        }
        int actor = match.actor();
        boolean isAi = (aiSeatMask & (1 << actor)) != 0;
        if (isAi) {
            disconnectedTicks = 0;
            if (!match.decisionPending()) {
                DecisionClient activeClient = settings.llmEnabled() ? llmClient : null;
                ResolverStack.Window windowBefore = match.view(actor).window;
                if (activeClient != null) {
                    // Dispatch async LLM immediately so network latency overlaps the animation cooldown.
                    int effectiveTimeout = Math.max(1000, Math.min(llmTimeoutMs, settings.responseTimeoutSec() * 1000));
                    aiRequestDeadlineMs = nowMillis + effectiveTimeout;
                    pendingDecisionWindow = windowBefore;
                    match.startAsyncDecision(settings.aiDifficulty(), activeClient);
                    if (nowTick < aiDelayUntilTick) {
                        return StepOutcome.NONE;
                    }
                    if (!match.pollDecision(nowMillis >= aiRequestDeadlineMs)) {
                        return StepOutcome.NONE;
                    }
                    ResolverStack.Window win = pendingDecisionWindow;
                    pendingDecisionWindow = null;
                    return finishStep(actor, true, nowTick, fastMode, false, aiSeatMask, win);
                }
                if (nowTick < aiDelayUntilTick) {
                    return StepOutcome.NONE;
                }
                match.beginDecision(settings.aiDifficulty(), null);
                return finishStep(actor, true, nowTick, fastMode, false, aiSeatMask, windowBefore);
            }
            if (nowTick < aiDelayUntilTick) {
                return StepOutcome.NONE;
            }
            boolean expired = nowMillis >= aiRequestDeadlineMs;
            if (!match.pollDecision(expired)) {
                return StepOutcome.NONE;
            }
            ResolverStack.Window win = pendingDecisionWindow;
            pendingDecisionWindow = null;
            return finishStep(actor, true, nowTick, fastMode, false, aiSeatMask, win);
        }

        // Human seat turn/response window with disconnect / timeout auto-delegation.
        boolean disconnected = (disconnectedHumanMask & (1 << actor)) != 0;
        if (disconnected) {
            disconnectedTicks++;
        } else {
            disconnectedTicks = 0;
        }
        if (nowTick >= deadlineTick || disconnectedTicks >= 20) {
            ResolverStack.Window windowBefore = match.view(actor).window;
            Action.Source source = disconnected ? Action.Source.DISCONNECT : Action.Source.TIMEOUT;
            match.autoRespond(source);
            disconnectedTicks = 0;
            pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, match.turns(),
                    FolioSyncSnapshot.EVT_TIMEOUT, actor, 0, 0));
            return finishStep(actor, false, nowTick, fastMode, true, aiSeatMask, windowBefore);
        }
        return StepOutcome.NONE;
    }

    private StepOutcome tickSelecting(long nowTick, int aiSeatMask, int disconnectedHumanMask, boolean fastMode) {
        boolean anyLocked = false;
        boolean anyTimedOut = false;

        boolean hasConnectedUnlockedHuman = false;
        boolean hasDiscHuman = false;
        for (int i = 0; i < 4; i++) {
            if ((aiSeatMask & (1 << i)) == 0 && (draftLockedMask & (1 << i)) == 0) {
                if ((disconnectedHumanMask & (1 << i)) != 0) {
                    hasDiscHuman = true;
                } else {
                    hasConnectedUnlockedHuman = true;
                }
            }
        }

        // For 3/4 overlapping draft pools, let connected humans choose first so AI never snipes their picks;
        // once humans lock (or for disjoint 2-choice pools), AI seats pick cleanly avoiding taken creatures.
        boolean aiMayPickNow = nowTick >= aiDelayUntilTick
                && (settings.draftChoices() <= 2 || !hasConnectedUnlockedHuman);
        if (aiMayPickNow) {
            for (int i = 0; i < 4; i++) {
                if ((aiSeatMask & (1 << i)) != 0 && (draftLockedMask & (1 << i)) == 0) {
                    MatchConfig.Trait pick = chooseAiDraftCandidate(i);
                    if (pick != null) {
                        lockSeatDraft(i, pick);
                        anyLocked = true;
                        if (!fastMode) {
                            aiDelayUntilTick = nowTick + computeAiDelayTicks(PaceCategory.PHASE_OR_END, false);
                            break;
                        }
                    }
                }
            }
        }

        if (hasDiscHuman) {
            disconnectedTicks++;
        } else {
            disconnectedTicks = 0;
        }
        if (nowTick >= deadlineTick || disconnectedTicks >= 20) {
            for (int i = 0; i < 4; i++) {
                if ((draftLockedMask & (1 << i)) == 0) {
                    boolean isAi = (aiSeatMask & (1 << i)) != 0;
                    if (nowTick >= deadlineTick || (!isAi && (disconnectedHumanMask & (1 << i)) != 0)) {
                        MatchConfig.Trait pick = isAi ? chooseAiDraftCandidate(i) : firstAvailableCandidate(i);
                        if (pick != null) {
                            lockSeatDraft(i, pick);
                            anyLocked = true;
                            if (!isAi) anyTimedOut = true;
                        }
                    }
                }
            }
            disconnectedTicks = 0;
        }

        if (draftLockedMask == 0b1111) {
            finalizeDraft(nowTick, fastMode, aiSeatMask);
            return new StepOutcome(true, false, -1, 0, SOUND_SKILL, anyTimedOut, Collections.<FolioPlayAnim.Cue>emptyList());
        }
        if (anyLocked) {
            stateSeq++;
            return new StepOutcome(true, false, -1, 0, SOUND_CARD, anyTimedOut, Collections.<FolioPlayAnim.Cue>emptyList());
        }
        return StepOutcome.NONE;
    }

    /**
     * Immediately auto-skips any non-{@code PLAY} response window whose ONLY legal action is {@code PASS}
     * (such as Milk counter, Block, Rescue, Follow-up, or Teleport when the seat holds no eligible card),
     * preventing useless modal popups and dead delays.
     */
    private boolean autoSkipTrivialResponses(int aiSeatMask) {
        boolean skippedAny = false;
        for (int guard = 0; guard < MAX_AUTOSKIP_STEPS; guard++) {
            if (match == null || match.result() != GameMode.Result.PLAYING || match.decisionPending()) {
                break;
            }
            int actor = match.actor();
            if (actor < 0 || actor >= 4) break;
            PlayerPrivateView v = match.view(actor);
            if (v.window == null || v.window == ResolverStack.Window.PLAY) {
                break;
            }
            List<Action> legal = v.legal();
            if (legal.size() == 1 && legal.get(0).kind == Action.Kind.PASS) {
                Action.Source src = (aiSeatMask & (1 << actor)) != 0 ? Action.Source.AI : Action.Source.PLAYER;
                match.submit(legal.get(0), src);
                skippedAny = true;
            } else {
                break;
            }
        }
        return skippedAny;
    }

    private StepOutcome finishStep(int previousActor, boolean recordActionPose, long nowTick,
                                   boolean fastMode, boolean timedOutHuman, int aiSeatMask,
                                   ResolverStack.Window windowBefore) {
        autoSkipTrivialResponses(aiSeatMask);
        EventScan scan = drainPublicEvents(true);
        if (recordActionPose && scan.nonPassAction && previousActor >= 0) {
            lastActionSeat = previousActor;
            lastActionTick = nowTick;
        }
        if (scan.damagedMask != 0) {
            lastDamagedSeat = Integer.numberOfTrailingZeros(scan.damagedMask);
            lastDamagedTick = nowTick;
        }
        timeoutTotalTicks = settings.responseTimeoutTicks();
        deadlineTick = nowTick + timeoutTotalTicks;
        ResolverStack.Window nextWindow = null;
        boolean enteredNewPlayTurn = false;
        if (match != null && match.result() == GameMode.Result.PLAYING) {
            int nextActor = match.actor();
            if (nextActor >= 0 && nextActor < 4) {
                nextWindow = match.view(nextActor).window;
                int nextTurn = match.turns();
                if (nextWindow == ResolverStack.Window.PLAY
                        && (nextTurn != lastTurnStartTurn || nextActor != lastTurnStartSeat)) {
                    enteredNewPlayTurn = true;
                    lastTurnStartTurn = nextTurn;
                    lastTurnStartSeat = nextActor;
                }
            }
        }
        PaceCategory paceCat = classifyPace(windowBefore, scan, nextWindow, enteredNewPlayTurn);
        lastPaceCategory = paceCat;
        aiDelayUntilTick = nowTick + computeAiDelayTicks(paceCat, fastMode);
        aiRequestDeadlineMs = 0L;
        pendingDecisionWindow = null;
        stateSeq++;

        boolean finished = match.result() != GameMode.Result.PLAYING;
        int soundCue = scan.soundCue;
        if (finished) {
            soundCue = SOUND_VICTORY;
            if (match.result() == GameMode.Result.RED || match.result() == GameMode.Result.BLUE) {
                int winningTeam = match.result() == GameMode.Result.RED ? 0 : 1;
                scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.matchResult(winningTeam, previousActor));
            }
            lastReplay = FolioReplayRecord.capture(match.log(), match.result(), settings, System.currentTimeMillis());
            finishedSummary = buildPublicSnapshot(match, false);
            match = null;
            deadlineTick = 0L;
        }
        return new StepOutcome(true, finished, previousActor, scan.damagedMask, soundCue, timedOutHuman,
                scan.animCues, scan.voiceCandidates);
    }

    private static PaceCategory classifyPace(ResolverStack.Window windowBefore, EventScan scan,
                                             ResolverStack.Window nextWindow, boolean enteredNewPlayTurn) {
        // 1. Entering any interactive response window (Block / Milk / Guard / Rescue / Teleport / etc.)
        if (nextWindow != null && nextWindow != ResolverStack.Window.PLAY
                && nextWindow != ResolverStack.Window.DISCARD) {
            return PaceCategory.RESPONSE;
        }
        boolean wasResponseWindow = windowBefore != null
                && windowBefore != ResolverStack.Window.PLAY
                && windowBefore != ResolverStack.Window.DISCARD;
        // 2. Entering a fresh turn's PLAY phase: enforce natural turn-start thinking pause (or full response beat)
        if (enteredNewPlayTurn) {
            return wasResponseWindow ? PaceCategory.RESPONSE : PaceCategory.TURN_START;
        }
        // 3. Discard / Amethyst arrange phase transitions
        if (nextWindow == ResolverStack.Window.DISCARD
                || scan.lastNonPassActionKind == Action.Kind.DISCARD
                || scan.lastNonPassActionKind == Action.Kind.ARRANGE) {
            return PaceCategory.PHASE_OR_END;
        }
        // 4. Settling any response window (including PASS inside Block/Milk/Rescue/Guard/Teleport)
        if (wasResponseWindow) {
            return PaceCategory.RESPONSE;
        }
        // 5. Same-turn card play, creature skill, workbench craft, or XP enchant
        // (ignores trailing PASS actions inserted by autoSkipTrivialResponses on uncontested items!)
        if (scan.nonPassAction) {
            return PaceCategory.PLAY_OR_SKILL;
        }
        return PaceCategory.PHASE_OR_END;
    }

    private static final class EventScan {
        int damagedMask;
        int soundCue = SOUND_NONE;
        boolean nonPassAction;
        Action.Kind lastActionKind;
        Action.Kind lastNonPassActionKind;
        final List<FolioPlayAnim.Cue> animCues = new ArrayList<FolioPlayAnim.Cue>(2);
        final List<FolioVoiceArbiter.Candidate> voiceCandidates = new ArrayList<FolioVoiceArbiter.Candidate>(4);
    }

    private int currentAliveMask() {
        if (match == null) return 0;
        PlayerPrivateView base = match.view(0);
        int mask = 0;
        for (int i = 0; i < 4; i++) {
            if (base.at(i).alive) mask |= (1 << i);
        }
        return mask;
    }

    private EventScan drainPublicEvents(boolean collectVoices) {
        EventScan scan = new EventScan();
        List<MatchLog.Event> all = match.log().events();
        PlayerPrivateView base = match.view(0);
        int aliveMask = 0;
        for (int s = 0; s < 4; s++) {
            PlayerPrivateView.PublicSeat st = base.at(s);
            if (st.alive) aliveMask |= (1 << s);
            voiceArbiter.syncSeatHp(s, st.alive, st.hp);
        }
        int lastSupplyTarget = -1;
        for (int i = lastLogIndex; i < all.size(); i++) {
            MatchLog.Event ev = all.get(i);
            if (ev.action != null) {
                scan.lastActionKind = ev.action.kind;
                if (ev.action.kind == Action.Kind.SUPPLY) {
                    lastSupplyTarget = ev.action.target;
                }
            }
            if (ev.action != null && ev.action.kind != Action.Kind.PASS) {
                scan.nonPassAction = true;
                scan.lastNonPassActionKind = ev.action.kind;
                Action act = ev.action;
                if (act.kind == Action.Kind.PLAY) {
                    Card played = deckIndex.get(act.card);
                    if (played != null) {
                        FolioPlayAnim.Cue cue = FolioPlayAnim.classifyCardPlay(
                                ++animSeq, act.seat, act.target, aliveMask, played.kind, played.ore);
                        scan.animCues.add(cue);
                        if (played.kind.equals(Card.TNT)) scan.soundCue = SOUND_EXPLODE;
                        else if (played.kind.equals(Card.PEARL) && scan.soundCue == SOUND_NONE) scan.soundCue = SOUND_TELEPORT;
                        else if (played.kind.equals(Card.ENCHANT) && scan.soundCue == SOUND_NONE) scan.soundCue = SOUND_ENCHANT;
                        else if (FolioPlayAnim.isGear(played.kind) && scan.soundCue == SOUND_NONE) scan.soundCue = SOUND_EQUIP;
                        else if (played.kind.equals(Card.ROD) && scan.soundCue == SOUND_NONE) scan.soundCue = SOUND_ROD;
                    }
                } else if (act.kind != Action.Kind.DISCARD && act.kind != Action.Kind.ARRANGE) {
                    Card cost = act.card >= 0 ? deckIndex.get(act.card) : null;
                    FolioPlayAnim.Cue cue = FolioPlayAnim.classifySkill(
                            ++animSeq, act.seat, act.target, aliveMask, act.kind,
                            cost == null ? Card.Ore.EMERALD : cost.ore);
                    scan.animCues.add(cue);
                    if (act.kind == Action.Kind.DETONATE || act.kind == Action.Kind.BLAST) scan.soundCue = SOUND_EXPLODE;
                    else if (act.kind == Action.Kind.CHARGE) scan.soundCue = SOUND_CREEPER_CHARGE;
                    else if (act.kind == Action.Kind.SONIC) scan.soundCue = SOUND_SONIC;
                    else if (act.kind == Action.Kind.TELEPORT || act.kind == Action.Kind.STEAL || act.kind == Action.Kind.MOVE) {
                        if (scan.soundCue == SOUND_NONE) scan.soundCue = SOUND_TELEPORT;
                    } else if (act.kind == Action.Kind.XP_ENCHANT) {
                        scan.soundCue = SOUND_ENCHANT;
                    }
                }
            }
            String type = ev.type;
            if (type.startsWith("use/")) {
                String path = type.substring(4);
                FolioId cardId = new FolioId("ballsports", path);
                int kindIdx = FolioSyncSnapshot.kindIndex(cardId);
                if (kindIdx >= 0) {
                    pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                            FolioSyncSnapshot.EVT_USE, ev.seat, kindIdx, ev.value));
                    if (scan.soundCue == SOUND_NONE) scan.soundCue = SOUND_CARD;
                }
                if (collectVoices) {
                    collectUseVoice(scan, ev.seat, cardId);
                }
            } else if (type.startsWith("damage/") || "loss".equals(type)) {
                if (ev.seat >= 0 && ev.seat < 4) {
                    scan.damagedMask |= (1 << ev.seat);
                    if (collectVoices) {
                        PlayerPrivateView.PublicSeat st = base.at(ev.seat);
                        if (st.alive && st.hp == 1 && !voiceArbiter.isLowHpAnnounced(ev.seat)) {
                            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_LOW_HP));
                        } else if (st.alive && st.hp > 0) {
                            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_HIT));
                        }
                    }
                }
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_DAMAGE, ev.seat, ev.value, 0));
                if ("damage/LIGHTNING".equals(type)) {
                    scan.animCues.add(FolioPlayAnim.lightningStrike(++animSeq, ev.seat));
                    scan.soundCue = SOUND_LIGHTNING;
                } else if (scan.soundCue != SOUND_EXPLODE && scan.soundCue != SOUND_SONIC && scan.soundCue != SOUND_LIGHTNING) {
                    scan.soundCue = SOUND_DAMAGE;
                }
            } else if ("heal".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_HEAL, ev.seat, ev.value, 0));
                if (scan.soundCue != SOUND_DAMAGE && scan.soundCue != SOUND_EXPLODE && scan.soundCue != SOUND_SONIC) {
                    scan.soundCue = SOUND_HEAL;
                }
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(
                            ev.seat, MaidNewVoice.FOLIO_HEAL, FolioVoiceArbiter.RANK_HEAL_FALLBACK));
                }
            } else if (type.startsWith("skill/")) {
                String skillName = type.substring(6);
                int kindOrd = parseActionKindOrdinal(skillName);
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_SKILL, ev.seat, kindOrd, ev.value));
                if (scan.soundCue == SOUND_NONE || scan.soundCue == SOUND_CARD) scan.soundCue = SOUND_SKILL;
                if (collectVoices) {
                    collectSkillKindVoice(scan, ev.seat, skillName);
                }
            } else if ("detonate".equals(type) || "passive".equals(type) || "ignite".equals(type)) {
                if (!"ignite".equals(type)) {
                    pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                            FolioSyncSnapshot.EVT_SKILL, ev.seat, Action.Kind.DETONATE.ordinal(), ev.value));
                }
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_SKILL_CREEPER));
                }
            } else if ("precision".equals(type) || "followUp".equals(type)) {
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_SKILL_SKELETON));
                }
            } else if ("guard".equals(type) || "punch".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_SKILL, ev.seat,
                        ("guard".equals(type) ? Action.Kind.GUARD : Action.Kind.PUNCH).ordinal(), ev.value));
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_SKILL_GOLEM));
                }
            } else if ("supply".equals(type) || "exchange".equals(type)) {
                if ("supply".equals(type)) {
                    pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                            FolioSyncSnapshot.EVT_SKILL, ev.seat, Action.Kind.SUPPLY.ordinal(), lastSupplyTarget));
                }
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_SKILL_VILLAGER));
                }
            } else if ("emergencyHeal".equals(type) || "emergencyHit".equals(type)) {
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_SKILL_WITCH));
                }
            } else if ("revive".equals(type) || "horde".equals(type)) {
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_SKILL_ZOMBIE));
                }
            } else if (type.startsWith("craft/")) {
                int oreOrd = parseOreOrdinal(type.substring(6));
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_CRAFT, ev.seat, oreOrd, ev.value));
                scan.soundCue = SOUND_CRAFT;
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_CRAFT));
                }
            } else if ("dimension".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_DIMENSION, -1, ev.value, 0));
                scan.animCues.add(FolioPlayAnim.dimensionShift(++animSeq, ev.value));
                scan.soundCue = SOUND_DIMENSION;
                if (collectVoices && ev.value > 0) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.tableWide(MaidNewVoice.FOLIO_DIMENSION, base.active));
                }
            } else if ("weather".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_WEATHER, -1, ev.value, 0));
                if (scan.soundCue == SOUND_NONE) scan.soundCue = SOUND_WEATHER;
                if (collectVoices && ev.value == FolioContent.Weather.THUNDER.ordinal()) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.tableWide(
                            MaidNewVoice.FOLIO_STORM, base.active, FolioVoiceArbiter.RANK_STORM_AMBIENT));
                }
            } else if ("passStorm".equals(type)) {
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(
                            ev.seat, MaidNewVoice.FOLIO_STORM, FolioVoiceArbiter.RANK_STORM_AMBIENT));
                }
            } else if ("totem".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_TOTEM, ev.seat, ev.value, 0));
                scan.animCues.add(FolioPlayAnim.totemTrigger(++animSeq, ev.seat));
                scan.soundCue = SOUND_TOTEM;
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_TOTEM));
                }
            } else if ("teleport".equals(type)) {
                scan.animCues.add(FolioPlayAnim.teleportWarp(++animSeq, ev.seat, ev.value));
                scan.soundCue = SOUND_TELEPORT;
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_SKILL_ENDERMAN));
                }
            } else if (type.startsWith("xpEnchant/")) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_XP_ENCHANT, ev.seat, ev.value, 0));
                scan.animCues.add(FolioPlayAnim.xpEnchant(++animSeq, ev.seat, ev.value));
                scan.soundCue = SOUND_ENCHANT;
            } else if ("death".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_DEATH, ev.seat, ev.value, 0));
                scan.soundCue = SOUND_DAMAGE;
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_KO));
                }
            } else if ("rescued".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_RESCUED, ev.seat, ev.value, 0));
                scan.soundCue = SOUND_HEAL;
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(
                            ev.value, MaidNewVoice.FOLIO_HEAL, FolioVoiceArbiter.RANK_HEAL_RESCUE));
                }
            } else if ("counter".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_COUNTER, ev.seat, 0, 0));
                scan.soundCue = SOUND_SKILL;
                if (collectVoices) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_MILK));
                }
            } else if ("shuffle".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_SHUFFLE, -1, ev.value, 0));
            } else if ("phase/PLAY".equals(type)) {
                if (collectVoices && ev.turn > 1) {
                    scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(ev.seat, MaidNewVoice.FOLIO_TURN));
                }
            } else if (type.startsWith("result/") && !"result/PLAYING".equals(type)) {
                int resOrd = parseResultOrdinal(type.substring(7));
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_RESULT, -1, resOrd, 0));
            }
            // Private events ("draw", "preview", etc.) are intentionally NEVER emitted publicly.
        }
        lastLogIndex = all.size();
        return scan;
    }

    private static void collectUseVoice(EventScan scan, int seat, FolioId cardId) {
        if (cardId == null) return;
        if (cardId.equals(Card.ATTACK)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_ATTACK));
        } else if (cardId.equals(Card.BLOCK)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_BLOCK));
        } else if (cardId.equals(Card.APPLE) || cardId.equals(Card.HEALING)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_HEAL));
        } else if (cardId.equals(Card.TNT)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_TNT));
        } else if (cardId.equals(Card.STORM)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_STORM));
        } else if (cardId.equals(Card.WEB) || cardId.equals(Card.HUNGER)
                || cardId.equals(Card.ROD) || cardId.equals(Card.HARM)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_CONTROL));
        } else if (cardId.equals(Card.MILK)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_MILK));
        } else if (FolioPlayAnim.isGear(cardId)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_EQUIP));
        }
    }

    private static void collectSkillKindVoice(EventScan scan, int seat, String skillName) {
        if ("CHARGE".equals(skillName) || "BLAST".equals(skillName) || "DETONATE".equals(skillName)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_SKILL_CREEPER));
        } else if ("STEAL".equals(skillName) || "MOVE".equals(skillName) || "TELEPORT".equals(skillName)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_SKILL_ENDERMAN));
        } else if ("TRADE".equals(skillName) || "OFFER".equals(skillName) || "SUPPLY".equals(skillName)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_SKILL_VILLAGER));
        } else if ("BREW".equals(skillName) || "POISON".equals(skillName)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_SKILL_WITCH));
        } else if ("SONIC".equals(skillName)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_SKILL_WARDEN));
        } else if ("GUARD".equals(skillName) || "PUNCH".equals(skillName)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_SKILL_GOLEM));
        } else if ("HORDE".equals(skillName) || "REVIVE".equals(skillName)) {
            scan.voiceCandidates.add(FolioVoiceArbiter.Candidate.seat(seat, MaidNewVoice.FOLIO_SKILL_ZOMBIE));
        }
    }

    private void pushEvent(FolioSyncSnapshot.PublicEvent ev) {
        while (recentEvents.size() >= MAX_RECENT_EVENTS) {
            recentEvents.removeFirst();
        }
        recentEvents.addLast(ev);
    }

    private static int parseActionKindOrdinal(String name) {
        try {
            return Action.Kind.valueOf(name).ordinal();
        } catch (IllegalArgumentException ignored) {
            return -1;
        }
    }

    private static int parseOreOrdinal(String name) {
        try {
            return Card.Ore.valueOf(name).ordinal();
        } catch (IllegalArgumentException ignored) {
            return 0;
        }
    }

    private static int parseResultOrdinal(String name) {
        try {
            return GameMode.Result.valueOf(name).ordinal();
        } catch (IllegalArgumentException ignored) {
            return GameMode.Result.PLAYING.ordinal();
        }
    }

    /** Public tabletop view safe to broadcast via chunk/block-entity sync. */
    public FolioSyncSnapshot.PublicView publicSnapshot() {
        if (selecting) {
            FolioSyncSnapshot.PublicSeat[] seats = new FolioSyncSnapshot.PublicSeat[4];
            for (int i = 0; i < 4; i++) {
                int team = (i == 0 || i == 3) ? 0 : 1;
                seats[i] = new FolioSyncSnapshot.PublicSeat(
                        0, 0, 0, team, MatchConfig.Trait.NONE.ordinal(),
                        true, false, 0, 0, 0, 0, 0, 0, 0,
                        Collections.<FolioSyncSnapshot.CardEntry>emptyList(),
                        Collections.<FolioSyncSnapshot.CardEntry>emptyList());
            }
            return new FolioSyncSnapshot.PublicView(
                    stateSeq, true, true, settings.weatherRules(), settings.xpEnchantRules(),
                    draftLockedMask, draftTakenMask,
                    GameMode.Result.PLAYING.ordinal(), 0, 0,
                    -1, -1, 0, 0, 0,
                    MatchConfig.fixedDeck().size(), 0, -1, -1,
                    -1, -1, 0, 0,
                    deadlineTick, timeoutTotalTicks,
                    -1, -100L, -1, -100L,
                    seats, Collections.<FolioSyncSnapshot.PublicEvent>emptyList());
        }
        if (match != null) {
            return buildPublicSnapshot(match, match.result() == GameMode.Result.PLAYING);
        }
        return finishedSummary;
    }

    private FolioSyncSnapshot.PublicView buildPublicSnapshot(FolioMatch m, boolean isRunning) {
        PlayerPrivateView base = m.view(0);
        FolioSyncSnapshot.PublicSeat[] seats = new FolioSyncSnapshot.PublicSeat[4];
        for (int i = 0; i < 4; i++) {
            PlayerPrivateView.PublicSeat s = base.at(i);
            List<FolioSyncSnapshot.CardEntry> gear = new ArrayList<FolioSyncSnapshot.CardEntry>(s.gear.size());
            for (Card c : s.gear) gear.add(FolioSyncSnapshot.CardEntry.from(c));
            List<FolioSyncSnapshot.CardEntry> status = new ArrayList<FolioSyncSnapshot.CardEntry>(s.status.size());
            for (Card c : s.status) status.add(FolioSyncSnapshot.CardEntry.from(c));
            seats[i] = new FolioSyncSnapshot.PublicSeat(
                    s.hp, s.maxHealth, s.size, s.team, s.trait.ordinal(),
                    s.alive, s.spent, s.charge, s.coins, s.rage, s.vibration, s.played,
                    s.xp, s.enchantShield,
                    gear, status);
        }
        Card topDisc = m.lastDiscard();
        int discKind = topDisc == null ? -1 : FolioSyncSnapshot.kindIndex(topDisc.kind);
        int discOre = topDisc == null ? -1 : topDisc.ore.ordinal();
        return new FolioSyncSnapshot.PublicView(
                stateSeq,
                isRunning,
                false,
                base.weatherEnabled,
                base.xpEnchantEnabled,
                0,
                0,
                m.result().ordinal(),
                base.round,
                m.turns(),
                base.active,
                isRunning ? m.actor() : -1,
                base.phase.ordinal(),
                base.dimension.ordinal(),
                base.weather.ordinal(),
                m.drawPileSize(),
                m.discardPileSize(),
                discKind,
                discOre,
                FolioSyncSnapshot.kindIndex(base.effect),
                base.subject,
                base.incoming,
                base.counterDepth,
                base.counterSeat,
                deadlineTick,
                timeoutTotalTicks,
                lastActionSeat,
                lastActionTick,
                lastDamagedSeat,
                lastDamagedTick,
                seats,
                new ArrayList<FolioSyncSnapshot.PublicEvent>(recentEvents));
    }

    /**
     * Private unicast view strictly derived from {@code match.view(seat)} (or {@code seat}'s own
     * 2 draft candidates during {@code SELECTING}).
     */
    public FolioSyncSnapshot.PrivateView privateSnapshotForSeat(int seat) {
        if (seat < 0 || seat >= 4) {
            return null;
        }
        if (selecting) {
            return FolioSyncSnapshot.PrivateView.forDraft(
                    stateSeq, seat, draftCandidates[seat], draftChoices[seat], draftTakenMask,
                    deadlineTick, timeoutTotalTicks);
        }
        if (!active()) {
            return null;
        }
        return FolioSyncSnapshot.PrivateView.from(stateSeq, match.view(seat), deadlineTick, timeoutTotalTicks);
    }
}
