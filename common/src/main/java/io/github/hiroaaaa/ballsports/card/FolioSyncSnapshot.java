package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.Phase;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Bounded, strict privacy-preserving sync snapshots for Spirit Folios.
 *
 * <p>Public snapshots carry only public table geometry, seat counters, public gear/status zones,
 * top discard identity, draft lock mask, and public event feed entries. Private snapshots are built
 * exclusively from a single seat's {@link PlayerPrivateView} (or that seat's own draft candidates)
 * and transmitted unicast to that seat's owner.</p>
 */
public final class FolioSyncSnapshot {
    public static final FolioId[] CARD_KINDS = {
        Card.ATTACK, Card.BLOCK, Card.APPLE, Card.TNT, Card.MILK,
        Card.CHEST, Card.ROD, Card.ENCHANT, Card.PEARL, Card.HEALING,
        Card.HARM, Card.WEB, Card.HUNGER, Card.STORM, Card.CROSSBOW,
        Card.SWORD, Card.TRIDENT, Card.PLATE, Card.TOTEM, Card.HORSE,
        Card.CAMEL
    };

    public static final int EVT_USE = 0;
    public static final int EVT_DAMAGE = 1;
    public static final int EVT_HEAL = 2;
    public static final int EVT_SKILL = 3;
    public static final int EVT_CRAFT = 4;
    public static final int EVT_DIMENSION = 5;
    public static final int EVT_DEATH = 6;
    public static final int EVT_RESCUED = 7;
    public static final int EVT_COUNTER = 8;
    public static final int EVT_SHUFFLE = 9;
    public static final int EVT_RESULT = 10;
    public static final int EVT_TIMEOUT = 11;
    public static final int EVT_WEATHER = 12;
    public static final int EVT_XP_ENCHANT = 13;
    public static final int EVT_TOTEM = 14;

    public static final int FLAG_SKILL = 1;
    public static final int FLAG_SUPPLY = 1 << 1;
    public static final int FLAG_CRAFTED = 1 << 2;
    public static final int FLAG_ENCHANTED = 1 << 3;
    public static final int FLAG_PEARL = 1 << 4;
    public static final int FLAG_PIERCE = 1 << 5;
    public static final int FLAG_BONUS = 1 << 6;
    public static final int FLAG_SHARP_BONUS = 1 << 7;
    public static final int FLAG_XP_ENCHANTED = 1 << 8;
    public static final int FLAG_SWIFT = 1 << 9;
    public static final int FLAG_NIGHT_BONUS = 1 << 10;

    private static final int MAX_ZONES = 32;
    private static final int MAX_HAND = 64;
    private static final int MAX_PREVIEW = 8;
    private static final int MAX_LEGAL = 1024;
    private static final int MAX_EVENTS = 8;
    private static final int MAX_DRAFT = 4;

    private FolioSyncSnapshot() {
    }

    public static int kindIndex(FolioId id) {
        if (id == null) return -1;
        for (int i = 0; i < CARD_KINDS.length; i++) {
            if (CARD_KINDS[i].equals(id)) return i;
        }
        return -1;
    }

    public static FolioId kindByIndex(int index) {
        if (index < 0 || index >= CARD_KINDS.length) return null;
        return CARD_KINDS[index];
    }

    public static final class CardEntry {
        public final int instance;
        public final int kindIndex;
        public final int oreIndex;

        public CardEntry(int instance, int kindIndex, int oreIndex) {
            this.instance = instance;
            this.kindIndex = kindIndex;
            this.oreIndex = oreIndex;
        }

        public static CardEntry from(Card card) {
            return new CardEntry(card.instance, FolioSyncSnapshot.kindIndex(card.kind), card.ore.ordinal());
        }

        public FolioId kindId() {
            return kindByIndex(kindIndex);
        }

        public Card.Ore ore() {
            Card.Ore[] ores = Card.Ore.values();
            return oreIndex >= 0 && oreIndex < ores.length ? ores[oreIndex] : Card.Ore.EMERALD;
        }

        public String kindPath() {
            FolioId id = kindId();
            return id == null ? "unknown" : id.path;
        }
    }

    public static final class PublicSeat {
        public final int hp, maxHealth, handCount, team, traitOrdinal;
        public final boolean alive, spent;
        public final int charge, coins, rage, vibration, played, xp, enchantShield;
        public final List<CardEntry> gear;
        public final List<CardEntry> status;

        public PublicSeat(int hp, int maxHealth, int handCount, int team, int traitOrdinal,
                          boolean alive, boolean spent, int charge, int coins, int rage,
                          int vibration, int played, int xp, int enchantShield,
                          List<CardEntry> gear, List<CardEntry> status) {
            this.hp = hp;
            this.maxHealth = maxHealth;
            this.handCount = handCount;
            this.team = team;
            this.traitOrdinal = traitOrdinal;
            this.alive = alive;
            this.spent = spent;
            this.charge = charge;
            this.coins = coins;
            this.rage = rage;
            this.vibration = vibration;
            this.played = played;
            this.xp = xp;
            this.enchantShield = enchantShield;
            this.gear = Collections.unmodifiableList(new ArrayList<CardEntry>(gear));
            this.status = Collections.unmodifiableList(new ArrayList<CardEntry>(status));
        }

        public MatchConfig.Trait trait() {
            MatchConfig.Trait[] all = MatchConfig.Trait.values();
            return traitOrdinal >= 0 && traitOrdinal < all.length ? all[traitOrdinal] : MatchConfig.Trait.NONE;
        }
    }

    public static final class PublicEvent {
        public final int seq;
        public final int turn;
        public final int eventType;
        public final int seat;
        public final int value;
        public final int extra;

        public PublicEvent(int seq, int turn, int eventType, int seat, int value, int extra) {
            this.seq = seq;
            this.turn = turn;
            this.eventType = eventType;
            this.seat = seat;
            this.value = value;
            this.extra = extra;
        }
    }

    /** Public tabletop view safe to broadcast to all players and spectators. */
    public static final class PublicView {
        public final int stateSeq;
        public final boolean active;
        public final boolean selecting;
        public final boolean weatherEnabled;
        public final boolean xpEnchantEnabled;
        public final int draftLockedMask;
        public final int draftTakenMask;
        public final int resultOrdinal;
        public final int round;
        public final int turns;
        public final int activeSeat;
        public final int actorSeat;
        public final int phaseOrdinal;
        public final int dimensionOrdinal;
        public final int weatherOrdinal;
        public final int drawPileSize;
        public final int discardPileSize;
        public final int lastDiscardKind;
        public final int lastDiscardOre;
        public final int effectKind;
        public final int subjectSeat;
        public final int incoming;
        public final int counterDepth;
        public final int counterSeat;
        public final long deadlineTick;
        public final int timeoutTotalTicks;
        public final int lastActionSeat;
        public final long lastActionTick;
        public final int lastDamagedSeat;
        public final long lastDamagedTick;
        public final PublicSeat[] seats;
        public final List<PublicEvent> recentEvents;

        public PublicView(int stateSeq, boolean active, boolean selecting,
                          boolean weatherEnabled, boolean xpEnchantEnabled,
                          int draftLockedMask, int draftTakenMask, int resultOrdinal, int round, int turns,
                          int activeSeat, int actorSeat, int phaseOrdinal, int dimensionOrdinal, int weatherOrdinal,
                          int drawPileSize, int discardPileSize, int lastDiscardKind, int lastDiscardOre,
                          int effectKind, int subjectSeat, int incoming, int counterDepth,
                          long deadlineTick, int timeoutTotalTicks,
                          int lastActionSeat, long lastActionTick,
                          int lastDamagedSeat, long lastDamagedTick,
                          PublicSeat[] seats, List<PublicEvent> recentEvents) {
            this(stateSeq, active, selecting, weatherEnabled, xpEnchantEnabled,
                    draftLockedMask, draftTakenMask, resultOrdinal, round, turns,
                    activeSeat, actorSeat, phaseOrdinal, dimensionOrdinal, weatherOrdinal,
                    drawPileSize, discardPileSize, lastDiscardKind, lastDiscardOre,
                    effectKind, subjectSeat, incoming, counterDepth, -1,
                    deadlineTick, timeoutTotalTicks,
                    lastActionSeat, lastActionTick, lastDamagedSeat, lastDamagedTick,
                    seats, recentEvents);
        }

        public PublicView(int stateSeq, boolean active, boolean selecting,
                          boolean weatherEnabled, boolean xpEnchantEnabled,
                          int draftLockedMask, int draftTakenMask, int resultOrdinal, int round, int turns,
                          int activeSeat, int actorSeat, int phaseOrdinal, int dimensionOrdinal, int weatherOrdinal,
                          int drawPileSize, int discardPileSize, int lastDiscardKind, int lastDiscardOre,
                          int effectKind, int subjectSeat, int incoming, int counterDepth, int counterSeat,
                          long deadlineTick, int timeoutTotalTicks,
                          int lastActionSeat, long lastActionTick,
                          int lastDamagedSeat, long lastDamagedTick,
                          PublicSeat[] seats, List<PublicEvent> recentEvents) {
            this.stateSeq = stateSeq;
            this.active = active;
            this.selecting = selecting;
            this.weatherEnabled = weatherEnabled;
            this.xpEnchantEnabled = xpEnchantEnabled;
            this.draftLockedMask = draftLockedMask;
            this.draftTakenMask = draftTakenMask;
            this.resultOrdinal = resultOrdinal;
            this.round = round;
            this.turns = turns;
            this.activeSeat = activeSeat;
            this.actorSeat = actorSeat;
            this.phaseOrdinal = phaseOrdinal;
            this.dimensionOrdinal = dimensionOrdinal;
            this.weatherOrdinal = weatherOrdinal;
            this.drawPileSize = drawPileSize;
            this.discardPileSize = discardPileSize;
            this.lastDiscardKind = lastDiscardKind;
            this.lastDiscardOre = lastDiscardOre;
            this.effectKind = effectKind;
            this.subjectSeat = subjectSeat;
            this.incoming = incoming;
            this.counterDepth = counterDepth;
            this.counterSeat = counterSeat;
            this.deadlineTick = deadlineTick;
            this.timeoutTotalTicks = timeoutTotalTicks;
            this.lastActionSeat = lastActionSeat;
            this.lastActionTick = lastActionTick;
            this.lastDamagedSeat = lastDamagedSeat;
            this.lastDamagedTick = lastDamagedTick;
            this.seats = seats.clone();
            this.recentEvents = Collections.unmodifiableList(new ArrayList<PublicEvent>(recentEvents));
        }

        public GameMode.Result result() {
            GameMode.Result[] all = GameMode.Result.values();
            return resultOrdinal >= 0 && resultOrdinal < all.length ? all[resultOrdinal] : GameMode.Result.PLAYING;
        }

        public Phase phase() {
            Phase[] all = Phase.values();
            return phaseOrdinal >= 0 && phaseOrdinal < all.length ? all[phaseOrdinal] : Phase.PREPARE;
        }

        public FolioContent.Dimension dimension() {
            FolioContent.Dimension[] all = FolioContent.Dimension.values();
            return dimensionOrdinal >= 0 && dimensionOrdinal < all.length ? all[dimensionOrdinal] : FolioContent.Dimension.OVERWORLD;
        }

        public FolioContent.Weather weather() {
            FolioContent.Weather[] all = FolioContent.Weather.values();
            return weatherOrdinal >= 0 && weatherOrdinal < all.length ? all[weatherOrdinal] : FolioContent.Weather.CLEAR;
        }

        public int[] encode() {
            IntBuffer b = IntBuffer.allocate(1024);
            b.put(stateSeq);
            b.put((active ? 1 : 0) | (selecting ? 2 : 0)
                    | (weatherEnabled ? 4 : 0) | (xpEnchantEnabled ? 8 : 0));
            b.put(draftLockedMask);
            b.put(draftTakenMask);
            b.put(resultOrdinal).put(round).put(turns);
            b.put(activeSeat).put(actorSeat).put(phaseOrdinal).put(dimensionOrdinal).put(weatherOrdinal);
            b.put(drawPileSize).put(discardPileSize).put(lastDiscardKind).put(lastDiscardOre);
            b.put(effectKind).put(subjectSeat).put(incoming).put(counterDepth).put(counterSeat);
            putLong(b, deadlineTick);
            b.put(timeoutTotalTicks);
            b.put(lastActionSeat);
            putLong(b, lastActionTick);
            b.put(lastDamagedSeat);
            putLong(b, lastDamagedTick);
            for (int i = 0; i < 4; i++) {
                PublicSeat s = seats[i];
                b.put(s.hp).put(s.maxHealth).put(s.handCount).put(s.team).put(s.traitOrdinal);
                b.put((s.alive ? 1 : 0) | (s.spent ? 2 : 0));
                b.put(s.charge).put(s.coins).put(s.rage).put(s.vibration).put(s.played)
                        .put(s.xp).put(s.enchantShield);
                putCards(b, s.gear);
                putCards(b, s.status);
            }
            int count = Math.min(MAX_EVENTS, recentEvents.size());
            b.put(count);
            for (int i = 0; i < count; i++) {
                PublicEvent e = recentEvents.get(i);
                b.put(e.seq).put(e.turn).put(e.eventType).put(e.seat).put(e.value).put(e.extra);
            }
            return Arrays.copyOf(b.array(), b.position());
        }

        public static PublicView decode(int[] data) {
            if (data == null || data.length < 28) return null;
            try {
                IntBuffer b = IntBuffer.wrap(data);
                int stateSeq = b.get();
                int modeBits = b.get();
                boolean active = (modeBits & 1) != 0;
                boolean selecting = (modeBits & 2) != 0;
                boolean weatherEnabled = (modeBits & 4) != 0;
                boolean xpEnchantEnabled = (modeBits & 8) != 0;
                int draftLockedMask = b.get();
                int draftTakenMask = b.get();
                int resultOrd = b.get();
                int round = b.get();
                int turns = b.get();
                int activeSeat = b.get();
                int actorSeat = b.get();
                int phaseOrd = b.get();
                int dimOrd = b.get();
                int weatherOrd = b.get();
                int drawSize = b.get();
                int discardSize = b.get();
                int lastDiscKind = b.get();
                int lastDiscOre = b.get();
                int effectKind = b.get();
                int subjectSeat = b.get();
                int incoming = b.get();
                int counterDepth = b.get();
                int counterSeat = b.get();
                long deadlineTick = getLong(b);
                int timeoutTotalTicks = b.get();
                int lastActionSeat = b.get();
                long lastActionTick = getLong(b);
                int lastDamagedSeat = b.get();
                long lastDamagedTick = getLong(b);
                PublicSeat[] seats = new PublicSeat[4];
                for (int i = 0; i < 4; i++) {
                    int hp = b.get();
                    int maxHp = b.get();
                    int handCount = b.get();
                    int team = b.get();
                    int traitOrd = b.get();
                    int bits = b.get();
                    int charge = b.get();
                    int coins = b.get();
                    int rage = b.get();
                    int vibration = b.get();
                    int played = b.get();
                    int xp = b.get();
                    int enchantShield = b.get();
                    List<CardEntry> gear = getCards(b, MAX_ZONES);
                    List<CardEntry> status = getCards(b, MAX_ZONES);
                    seats[i] = new PublicSeat(hp, maxHp, handCount, team, traitOrd,
                            (bits & 1) != 0, (bits & 2) != 0,
                            charge, coins, rage, vibration, played, xp, enchantShield, gear, status);
                }
                int evCount = b.get();
                if (evCount < 0 || evCount > MAX_EVENTS) return null;
                List<PublicEvent> events = new ArrayList<PublicEvent>(evCount);
                for (int i = 0; i < evCount; i++) {
                    events.add(new PublicEvent(b.get(), b.get(), b.get(), b.get(), b.get(), b.get()));
                }
                return new PublicView(stateSeq, active, selecting, weatherEnabled, xpEnchantEnabled,
                        draftLockedMask, draftTakenMask, resultOrd, round, turns,
                        activeSeat, actorSeat, phaseOrd, dimOrd, weatherOrd,
                        drawSize, discardSize, lastDiscKind, lastDiscOre,
                        effectKind, subjectSeat, incoming, counterDepth, counterSeat,
                        deadlineTick, timeoutTotalTicks,
                        lastActionSeat, lastActionTick,
                        lastDamagedSeat, lastDamagedTick,
                        seats, events);
            } catch (RuntimeException invalid) {
                return null;
            }
        }
    }

    /**
     * Private seat-specific snapshot derived strictly from one {@link PlayerPrivateView}
     * (or that seat's own private draft candidates during {@code SELECTING}).
     * Never contains other seats' hands, draw pile cards, other seats' draft candidates,
     * or another seat's amethyst preview.
     */
    public static final class PrivateView {
        public final int stateSeq;
        public final int viewerSeat;
        public final boolean selecting;
        public final int draftSelectedOrdinal;
        public final int draftTakenMask;
        public final int[] draftCandidates;
        public final int windowOrdinal;
        public final int target;
        public final int remaining;
        public final int cap;
        public final int flags;
        public final int[] distances;
        public final List<CardEntry> hand;
        public final List<CardEntry> preview;
        public final List<Action> legal;
        public final long deadlineTick;
        public final int timeoutTotalTicks;

        public PrivateView(int stateSeq, int viewerSeat, boolean selecting,
                           int draftSelectedOrdinal, int draftTakenMask, int[] draftCandidates,
                           int windowOrdinal, int target, int remaining, int cap,
                           int flags, int[] distances, List<CardEntry> hand,
                           List<CardEntry> preview, List<Action> legal,
                           long deadlineTick, int timeoutTotalTicks) {
            this.stateSeq = stateSeq;
            this.viewerSeat = viewerSeat;
            this.selecting = selecting;
            this.draftSelectedOrdinal = draftSelectedOrdinal;
            this.draftTakenMask = draftTakenMask;
            this.draftCandidates = draftCandidates == null ? new int[0] : draftCandidates.clone();
            this.windowOrdinal = windowOrdinal;
            this.target = target;
            this.remaining = remaining;
            this.cap = cap;
            this.flags = flags;
            this.distances = distances.clone();
            this.hand = Collections.unmodifiableList(new ArrayList<CardEntry>(hand));
            this.preview = Collections.unmodifiableList(new ArrayList<CardEntry>(preview));
            this.legal = Collections.unmodifiableList(new ArrayList<Action>(legal));
            this.deadlineTick = deadlineTick;
            this.timeoutTotalTicks = timeoutTotalTicks;
        }

        public static PrivateView forDraft(int stateSeq, int viewerSeat, MatchConfig.Trait[] candidates,
                                           MatchConfig.Trait chosen, int draftTakenMask,
                                           long deadlineTick, int timeoutTotalTicks) {
            int[] cand = new int[candidates == null ? 0 : candidates.length];
            for (int i = 0; i < cand.length; i++) {
                cand[i] = candidates[i] == null ? MatchConfig.Trait.NONE.ordinal() : candidates[i].ordinal();
            }
            int pickedOrd = chosen == null ? -1 : chosen.ordinal();
            return new PrivateView(stateSeq, viewerSeat, true, pickedOrd, draftTakenMask, cand,
                    -1, -1, 0, 0, 0, new int[4],
                    Collections.<CardEntry>emptyList(),
                    Collections.<CardEntry>emptyList(),
                    Collections.<Action>emptyList(),
                    deadlineTick, timeoutTotalTicks);
        }

        public static PrivateView from(int stateSeq, PlayerPrivateView view, long deadlineTick, int timeoutTotalTicks) {
            int[] dist = new int[4];
            for (int i = 0; i < 4; i++) {
                dist[i] = view.at(i).distance;
            }
            List<CardEntry> hand = new ArrayList<CardEntry>(view.hand.size());
            for (Card c : view.hand) {
                hand.add(CardEntry.from(c));
            }
            List<CardEntry> preview = new ArrayList<CardEntry>(view.preview.size());
            if (view.window == ResolverStack.Window.ARRANGE) {
                for (Card c : view.preview) {
                    preview.add(CardEntry.from(c));
                }
            }
            List<Action> legal = view.window == null ? Collections.<Action>emptyList() : view.legal();
            int flags = (view.skill ? FLAG_SKILL : 0)
                    | (view.supply ? FLAG_SUPPLY : 0)
                    | (view.crafted ? FLAG_CRAFTED : 0)
                    | (view.enchanted ? FLAG_ENCHANTED : 0)
                    | (view.pearl ? FLAG_PEARL : 0)
                    | (view.pierce ? FLAG_PIERCE : 0)
                    | (view.bonus ? FLAG_BONUS : 0)
                    | (view.sharpBonus ? FLAG_SHARP_BONUS : 0)
                    | (view.xpEnchanted ? FLAG_XP_ENCHANTED : 0)
                    | (view.swift ? FLAG_SWIFT : 0)
                    | (view.nightBonus ? FLAG_NIGHT_BONUS : 0);
            int winOrd = view.window == null ? -1 : view.window.ordinal();
            return new PrivateView(stateSeq, view.seat, false, -1, 0, new int[0],
                    winOrd, view.target, view.remaining, view.cap,
                    flags, dist, hand, preview, legal, deadlineTick, timeoutTotalTicks);
        }

        public ResolverStack.Window window() {
            ResolverStack.Window[] all = ResolverStack.Window.values();
            return windowOrdinal >= 0 && windowOrdinal < all.length ? all[windowOrdinal] : null;
        }

        public boolean needsDraftChoice() {
            return selecting && draftSelectedOrdinal < 0 && draftCandidates.length > 0;
        }

        public boolean hasWindow() {
            if (selecting) return needsDraftChoice();
            return window() != null && !legal.isEmpty();
        }

        public boolean hasFlag(int bit) {
            return (flags & bit) != 0;
        }

        public boolean hasLegalKind(Action.Kind kind) {
            for (int i = 0; i < legal.size(); i++) {
                if (legal.get(i).kind == kind) return true;
            }
            return false;
        }

        public int[] encode() {
            int capacity = 40 + draftCandidates.length + hand.size() * 3 + preview.size() * 3 + legal.size() * 6;
            IntBuffer b = IntBuffer.allocate(capacity);
            b.put(stateSeq);
            b.put(viewerSeat);
            b.put(selecting ? 1 : 0);
            b.put(draftSelectedOrdinal);
            b.put(draftTakenMask);
            int candLen = Math.min(MAX_DRAFT, draftCandidates.length);
            b.put(candLen);
            for (int i = 0; i < candLen; i++) b.put(draftCandidates[i]);
            b.put(windowOrdinal).put(target).put(remaining).put(cap).put(flags);
            for (int i = 0; i < 4; i++) b.put(distances[i]);
            putLong(b, deadlineTick);
            b.put(timeoutTotalTicks);
            putCards(b, hand);
            putCards(b, preview);
            int legalCount = Math.min(MAX_LEGAL, legal.size());
            b.put(legalCount);
            for (int i = 0; i < legalCount; i++) {
                Action a = legal.get(i);
                b.put(a.kind.ordinal()).put(a.seat).put(a.card).put(a.target).put(a.other).put(a.option);
            }
            return Arrays.copyOf(b.array(), b.position());
        }

        public static PrivateView decode(int[] data) {
            if (data == null || data.length < 20) return null;
            try {
                IntBuffer b = IntBuffer.wrap(data);
                int stateSeq = b.get();
                int viewerSeat = b.get();
                if (viewerSeat < 0 || viewerSeat >= 4) return null;
                boolean selecting = b.get() != 0;
                int draftSelected = b.get();
                int draftTakenMask = b.get();
                int candLen = b.get();
                if (candLen < 0 || candLen > MAX_DRAFT) return null;
                int[] candidates = new int[candLen];
                for (int i = 0; i < candLen; i++) candidates[i] = b.get();
                int windowOrd = b.get();
                int target = b.get();
                int remaining = b.get();
                int cap = b.get();
                int flags = b.get();
                int[] dist = new int[4];
                for (int i = 0; i < 4; i++) dist[i] = b.get();
                long deadlineTick = getLong(b);
                int timeoutTotalTicks = b.get();
                List<CardEntry> hand = getCards(b, MAX_HAND);
                List<CardEntry> preview = getCards(b, MAX_PREVIEW);
                int legalCount = b.get();
                if (legalCount < 0 || legalCount > MAX_LEGAL) return null;
                Action.Kind[] kinds = Action.Kind.values();
                List<Action> legal = new ArrayList<Action>(legalCount);
                for (int i = 0; i < legalCount; i++) {
                    int kindOrd = b.get();
                    if (kindOrd < 0 || kindOrd >= kinds.length) return null;
                    int seat = b.get();
                    int card = b.get();
                    int tgt = b.get();
                    int other = b.get();
                    int option = b.get();
                    legal.add(new Action(kinds[kindOrd], seat, card, tgt, other, option));
                }
                return new PrivateView(stateSeq, viewerSeat, selecting, draftSelected, draftTakenMask, candidates,
                        windowOrd, target, remaining, cap, flags,
                        dist, hand, preview, legal, deadlineTick, timeoutTotalTicks);
            } catch (RuntimeException invalid) {
                return null;
            }
        }
    }

    private static void putLong(IntBuffer b, long value) {
        b.put((int) (value >>> 32));
        b.put((int) value);
    }

    private static long getLong(IntBuffer b) {
        long hi = b.get() & 0xFFFFFFFFL;
        long lo = b.get() & 0xFFFFFFFFL;
        return (hi << 32) | lo;
    }

    private static void putCards(IntBuffer b, List<CardEntry> cards) {
        b.put(cards.size());
        for (int i = 0; i < cards.size(); i++) {
            CardEntry c = cards.get(i);
            b.put(c.instance).put(c.kindIndex).put(c.oreIndex);
        }
    }

    private static List<CardEntry> getCards(IntBuffer b, int limit) {
        int n = b.get();
        if (n < 0 || n > limit) throw new IllegalArgumentException("Out of range card list: " + n);
        List<CardEntry> list = new ArrayList<CardEntry>(n);
        for (int i = 0; i < n; i++) {
            list.add(new CardEntry(b.get(), b.get(), b.get()));
        }
        return list;
    }
}
