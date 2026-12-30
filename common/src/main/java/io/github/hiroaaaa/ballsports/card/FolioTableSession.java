package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.FolioMatch;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.MatchLog;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * Server-side Spirit Folios match session hosted by {@link CardTableBlockEntity}.
 *
 * <p>Drives {@link FolioMatch} tick-by-tick (including async LLM polling, human response
 * timeout auto-delegation, maid animation/sound cue tracking, strict per-seat privacy view
 * generation, and post-match replay-triple retention).</p>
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

    public static final class StepOutcome {
        public static final StepOutcome NONE = new StepOutcome(false, false, -1, 0, SOUND_NONE, "", false);

        public final boolean changed;
        public final boolean finished;
        public final int actorSeat;
        public final int damagedMask;
        public final int soundCue;
        public final String dialogue;
        public final boolean timedOutHuman;

        public StepOutcome(boolean changed, boolean finished, int actorSeat, int damagedMask,
                           int soundCue, String dialogue, boolean timedOutHuman) {
            this.changed = changed;
            this.finished = finished;
            this.actorSeat = actorSeat;
            this.damagedMask = damagedMask;
            this.soundCue = soundCue;
            this.dialogue = dialogue == null ? "" : dialogue;
            this.timedOutHuman = timedOutHuman;
        }
    }

    private static final int MAX_RECENT_EVENTS = 6;
    private static final int AI_BASE_DELAY_TICKS = 16;

    public final FolioTableSettings settings = new FolioTableSettings();

    private FolioMatch match;
    private FolioReplayRecord lastReplay;
    private FolioSyncSnapshot.PublicView finishedSummary;
    private final Deque<FolioSyncSnapshot.PublicEvent> recentEvents = new ArrayDeque<FolioSyncSnapshot.PublicEvent>();

    private long deadlineTick;
    private int timeoutTotalTicks;
    private long aiDelayUntilTick;
    private long aiRequestDeadlineMs;
    private int lastActionSeat = -1;
    private long lastActionTick = -100L;
    private int lastDamagedSeat = -1;
    private long lastDamagedTick = -100L;
    private int lastLogIndex;
    private int eventSeq;
    private int disconnectedTicks;

    public boolean active() {
        return match != null && match.result() == GameMode.Result.PLAYING;
    }

    public boolean hasSummary() {
        return match != null || finishedSummary != null;
    }

    public int actorSeat() {
        return active() ? match.actor() : -1;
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

    public void start(long seed, long nowTick, boolean fastMode) {
        Random traitRng = new Random(seed ^ 0x5EEDBEEFL);
        MatchConfig.Trait[] traits = settings.resolveTraits(traitRng);
        MatchConfig config = MatchConfig.standard(traits);
        startWithConfig(seed, config, nowTick, fastMode);
    }

    public void startWithConfig(long seed, MatchConfig config, long nowTick, boolean fastMode) {
        match = new FolioMatch(seed, config);
        finishedSummary = null;
        recentEvents.clear();
        lastLogIndex = 0;
        eventSeq = 0;
        lastActionSeat = -1;
        lastActionTick = -100L;
        lastDamagedSeat = -1;
        lastDamagedTick = -100L;
        disconnectedTicks = 0;
        aiRequestDeadlineMs = 0L;
        timeoutTotalTicks = settings.responseTimeoutTicks();
        deadlineTick = nowTick + timeoutTotalTicks;
        aiDelayUntilTick = nowTick + BoardHud.delay(AI_BASE_DELAY_TICKS, fastMode);
        drainPublicEvents(nowTick);
    }

    public void clearLive() {
        match = null;
        finishedSummary = null;
        recentEvents.clear();
        deadlineTick = 0L;
        aiDelayUntilTick = 0L;
        aiRequestDeadlineMs = 0L;
        lastActionSeat = -1;
        lastActionTick = -100L;
        lastDamagedSeat = -1;
        lastDamagedTick = -100L;
        lastLogIndex = 0;
        disconnectedTicks = 0;
    }

    public void shiftPause(long elapsedTicks) {
        if (elapsedTicks <= 0L) return;
        if (deadlineTick > 0L) deadlineTick += elapsedTicks;
        if (aiDelayUntilTick > 0L) aiDelayUntilTick += elapsedTicks;
        if (lastActionTick >= 0L) lastActionTick += elapsedTicks;
        if (lastDamagedTick >= 0L) lastDamagedTick += elapsedTicks;
    }

    public StepOutcome submitHuman(int seat, Action action, long nowTick, boolean fastMode) {
        if (!active() || action == null || match.decisionPending()) {
            return StepOutcome.NONE;
        }
        if (seat < 0 || seat >= 4 || match.actor() != seat || action.seat != seat) {
            return StepOutcome.NONE;
        }
        PlayerPrivateView view = match.view(seat);
        if (!view.legal().contains(action)) {
            return StepOutcome.NONE;
        }
        match.submit(action, Action.Source.PLAYER);
        disconnectedTicks = 0;
        return finishStep(seat, action.kind != Action.Kind.PASS, nowTick, fastMode, false, false);
    }

    public StepOutcome tick(long nowTick, long nowMillis, int aiSeatMask, int disconnectedHumanMask,
                            boolean fastMode, DecisionClient llmClient, int llmTimeoutMs,
                            boolean llmDialogueEnabled) {
        if (!active()) {
            return StepOutcome.NONE;
        }
        int actor = match.actor();
        boolean isAi = (aiSeatMask & (1 << actor)) != 0;
        if (isAi) {
            disconnectedTicks = 0;
            if (!match.decisionPending()) {
                if (nowTick < aiDelayUntilTick) {
                    return StepOutcome.NONE;
                }
                DecisionClient activeClient = settings.llmEnabled() ? llmClient : null;
                int effectiveTimeout = Math.max(1000, Math.min(llmTimeoutMs, settings.responseTimeoutSec() * 1000));
                aiRequestDeadlineMs = nowMillis + effectiveTimeout;
                boolean immediate = match.beginDecision(settings.aiDifficulty(), activeClient);
                if (!immediate) {
                    return StepOutcome.NONE;
                }
                return finishStep(actor, true, nowTick, fastMode, llmDialogueEnabled && settings.llmEnabled(), false);
            }
            boolean expired = nowMillis >= aiRequestDeadlineMs;
            if (!match.pollDecision(expired)) {
                return StepOutcome.NONE;
            }
            return finishStep(actor, true, nowTick, fastMode, llmDialogueEnabled && settings.llmEnabled(), false);
        }

        // Human seat turn/response window with disconnect / timeout auto-delegation.
        boolean disconnected = (disconnectedHumanMask & (1 << actor)) != 0;
        if (disconnected) {
            disconnectedTicks++;
        } else {
            disconnectedTicks = 0;
        }
        if (nowTick >= deadlineTick || disconnectedTicks >= 20) {
            Action.Source source = disconnected ? Action.Source.DISCONNECT : Action.Source.TIMEOUT;
            match.autoRespond(source);
            disconnectedTicks = 0;
            pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, match.turns(),
                    FolioSyncSnapshot.EVT_TIMEOUT, actor, 0, 0));
            return finishStep(actor, false, nowTick, fastMode, false, true);
        }
        return StepOutcome.NONE;
    }

    private StepOutcome finishStep(int previousActor, boolean recordActionPose, long nowTick,
                                   boolean fastMode, boolean allowDialogue, boolean timedOutHuman) {
        String dialogue = allowDialogue ? match.dialogue() : "";
        EventScan scan = drainPublicEvents(nowTick);
        if (recordActionPose && scan.nonPassAction) {
            lastActionSeat = previousActor;
            lastActionTick = nowTick;
        }
        if (scan.damagedMask != 0) {
            lastDamagedSeat = Integer.numberOfTrailingZeros(scan.damagedMask);
            lastDamagedTick = nowTick;
        }
        timeoutTotalTicks = settings.responseTimeoutTicks();
        deadlineTick = nowTick + timeoutTotalTicks;
        aiDelayUntilTick = nowTick + BoardHud.delay(AI_BASE_DELAY_TICKS, fastMode);
        aiRequestDeadlineMs = 0L;

        boolean finished = match.result() != GameMode.Result.PLAYING;
        int soundCue = scan.soundCue;
        if (finished) {
            soundCue = SOUND_VICTORY;
            lastReplay = FolioReplayRecord.capture(match.log(), match.result(), settings, System.currentTimeMillis());
            finishedSummary = buildPublicSnapshot(match, false);
            match = null;
            deadlineTick = 0L;
        }
        return new StepOutcome(true, finished, previousActor, scan.damagedMask, soundCue, dialogue, timedOutHuman);
    }

    private static final class EventScan {
        int damagedMask;
        int soundCue = SOUND_NONE;
        boolean nonPassAction;
    }

    private EventScan drainPublicEvents(long nowTick) {
        EventScan scan = new EventScan();
        List<MatchLog.Event> all = match.log().events();
        for (int i = lastLogIndex; i < all.size(); i++) {
            MatchLog.Event ev = all.get(i);
            if (ev.action != null && ev.action.kind != Action.Kind.PASS) {
                scan.nonPassAction = true;
            }
            String type = ev.type;
            if (type.startsWith("use/")) {
                String path = type.substring(4);
                int kindIdx = FolioSyncSnapshot.kindIndex(new FolioId("ballsports", path));
                if (kindIdx >= 0) {
                    pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                            FolioSyncSnapshot.EVT_USE, ev.seat, kindIdx, ev.value));
                    if (scan.soundCue == SOUND_NONE) scan.soundCue = SOUND_CARD;
                }
            } else if (type.startsWith("damage/") || "loss".equals(type)) {
                if (ev.seat >= 0 && ev.seat < 4) {
                    scan.damagedMask |= (1 << ev.seat);
                }
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_DAMAGE, ev.seat, ev.value, 0));
                scan.soundCue = SOUND_DAMAGE;
            } else if ("heal".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_HEAL, ev.seat, ev.value, 0));
                if (scan.soundCue != SOUND_DAMAGE) scan.soundCue = SOUND_HEAL;
            } else if (type.startsWith("skill/")) {
                int kindOrd = parseActionKindOrdinal(type.substring(6));
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_SKILL, ev.seat, kindOrd, ev.value));
                if (scan.soundCue == SOUND_NONE || scan.soundCue == SOUND_CARD) scan.soundCue = SOUND_SKILL;
            } else if (type.startsWith("craft/")) {
                int oreOrd = parseOreOrdinal(type.substring(6));
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_CRAFT, ev.seat, oreOrd, ev.value));
                scan.soundCue = SOUND_CRAFT;
            } else if ("dimension".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_DIMENSION, -1, ev.value, 0));
                scan.soundCue = SOUND_DIMENSION;
            } else if ("death".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_DEATH, ev.seat, ev.value, 0));
                scan.soundCue = SOUND_DAMAGE;
            } else if ("rescued".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_RESCUED, ev.seat, ev.value, 0));
                scan.soundCue = SOUND_HEAL;
            } else if ("counter".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_COUNTER, ev.seat, 0, 0));
                scan.soundCue = SOUND_SKILL;
            } else if ("shuffle".equals(type)) {
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_SHUFFLE, -1, ev.value, 0));
            } else if (type.startsWith("result/") && !"result/PLAYING".equals(type)) {
                int resOrd = parseResultOrdinal(type.substring(7));
                pushEvent(new FolioSyncSnapshot.PublicEvent(++eventSeq, ev.turn,
                        FolioSyncSnapshot.EVT_RESULT, -1, resOrd, 0));
            }
            // Note: private events ("draw", "preview", etc.) are intentionally NEVER emitted publicly!
        }
        lastLogIndex = all.size();
        return scan;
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
        if (match != null) {
            return buildPublicSnapshot(match, match.result() == GameMode.Result.PLAYING);
        }
        return finishedSummary;
    }

    private FolioSyncSnapshot.PublicView buildPublicSnapshot(FolioMatch m, boolean isRunning) {
        // Read public table metadata from seat 0's PublicSeat array (contains zero private hands).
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
                    gear, status);
        }
        Card topDisc = m.lastDiscard();
        int discKind = topDisc == null ? -1 : FolioSyncSnapshot.kindIndex(topDisc.kind);
        int discOre = topDisc == null ? -1 : topDisc.ore.ordinal();
        return new FolioSyncSnapshot.PublicView(
                isRunning,
                m.result().ordinal(),
                base.round,
                m.turns(),
                base.active,
                isRunning ? m.actor() : -1,
                base.phase.ordinal(),
                base.dimension.ordinal(),
                m.drawPileSize(),
                m.discardPileSize(),
                discKind,
                discOre,
                FolioSyncSnapshot.kindIndex(base.effect),
                base.subject,
                base.incoming,
                base.counterDepth,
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
     * Private unicast view strictly derived from {@code match.view(seat)}.
     * Returns {@code null} when no match is active or {@code seat} is out of range.
     */
    public FolioSyncSnapshot.PrivateView privateSnapshotForSeat(int seat) {
        if (!active() || seat < 0 || seat >= 4) {
            return null;
        }
        return FolioSyncSnapshot.PrivateView.from(match.view(seat), deadlineTick, timeoutTotalTicks);
    }
}
