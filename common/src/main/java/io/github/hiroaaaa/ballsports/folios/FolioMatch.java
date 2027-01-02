package io.github.hiroaaaa.ballsports.folios;

import java.util.*;
import io.github.hiroaaaa.ballsports.folios.ai.*;
import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;
import static io.github.hiroaaaa.ballsports.folios.ResolverStack.Window.*;
import static io.github.hiroaaaa.ballsports.folios.GameMode.Result.*;
import static io.github.hiroaaaa.ballsports.folios.FolioContent.Dimension.*;

/** Authoritative single-threaded match. Each decision drains back to one window or a verdict. */
public final class FolioMatch {
    private final Random random;
    private final MatchLog log;
    final Board b;
    final ResolverStack stack;
    final Combat combat;
    private final Items items;
    private final Skills skills;
    private GameMode.Result result = PLAYING;
    private Phase phase;
    private int turns, shuffles;
    private DecisionRequest pending;
    private String dialogue = "";
    private String lastRejectedSummary = "";

    public FolioMatch(long seed, MatchConfig config) {
        random = new Random(seed);
        log = new MatchLog(seed, config);
        b = new Board(config, random);
        stack = new ResolverStack(name -> event(name, -1, 0));
        combat = new Combat(this);
        items = new Items(this);
        skills = new Skills(this);
        for (int i = 0; i < 4; i++) draw(i, 4);
        advanceDimension();
        start();
        stack.drain();
        check();
    }

    public int turns() { return turns; }
    public int actor() { return stack.seat(); }
    public GameMode.Result result() { return result; }
    public MatchLog log() { return log; }
    public boolean decisionPending() { return pending != null; }
    public int drawPileSize() { return b.draw.size(); }
    public int discardPileSize() { return b.discard.size(); }
    public Card lastDiscard() { return b.discard.isEmpty() ? null : b.discard.get(b.discard.size() - 1); }
    public PlayerPrivateView view(int seat) { return new PlayerPrivateView(seat, phase, b, stack); }

    public void playAi(AiDifficulty difficulty) { beginDecision(difficulty, null); }

    /** Returns false while waiting. The host signals its deadline by calling pollDecision(true). */
    public boolean beginDecision(AiDifficulty difficulty, DecisionClient client) {
        if (pending != null || result != PLAYING) throw new IllegalStateException("Cannot start decision");
        pending = new DecisionRequest(view(actor()), difficulty, client);
        return pollDecision(false);
    }

    /** Queues an async decision without immediately committing, allowing the host to enforce animation pacing. */
    public void startAsyncDecision(AiDifficulty difficulty, DecisionClient client) {
        if (pending != null || result != PLAYING) throw new IllegalStateException("Cannot start decision");
        pending = new DecisionRequest(view(actor()), difficulty, client);
    }

    public boolean pollDecision(boolean expired) {
        if (pending == null) throw new IllegalStateException("No pending decision");
        if (!pending.ready(expired)) return false;
        DecisionRequest request = pending;
        pending = null;
        boolean noisy = request.difficulty == AiDifficulty.EASY && request.route() != DecisionRequest.Route.MODEL
                && request.route() != DecisionRequest.Route.ONLY;
        int noise = recordDecision("decision/" + request.difficulty + "/" + request.route(), noisy);
        Action a = request.choose(noise);
        lastRejectedSummary = request.rejectedSummary();
        submit(a, request.route() == DecisionRequest.Route.TIMEOUT ? Action.Source.TIMEOUT : Action.Source.AI);
        dialogue = request.dialogue();
        return true;
    }

    public String lastRejectedSummary() { return lastRejectedSummary; }

    // Replays consume exactly the same random draws without invoking a policy or a transport.
    int recordDecision(String type, boolean noisy) {
        event(type, actor(), noisy ? 1 : 0);
        return noisy ? random.nextInt() : 0;
    }

    public String dialogue() { return dialogue; }

    public void submit(Action action, Action.Source source) {
        if (pending != null) throw new IllegalStateException("Decision pending");
        Objects.requireNonNull(source);
        if (result != PLAYING || action.seat != actor() || !view(actor()).legal().contains(action)) {
            throw new IllegalArgumentException("Illegal action " + action);
        }
        dialogue = "";
        log.input(turns, source, action);
        stack.resume(action);
        check();
    }

    public void autoRespond(Action.Source source) {
        if (source != Action.Source.TIMEOUT && source != Action.Source.DISCONNECT) {
            throw new IllegalArgumentException("Expected fallback reason");
        }
        PlayerPrivateView v = view(actor());
        Action pass = new Action(Action.Kind.PASS, actor(), -1, -1);
        submit(stack.window() != PLAY && v.legal().contains(pass) ? pass : BasicAi.choose(v), source);
    }

    void event(String type, int seat, int value) { log.add(turns, type, seat, value); }

    private void enter(Phase next) {
        phase = next;
        event("phase/" + phase, b.active, b.rules.round);
    }

    private void start() {
        turns++;
        advanceDimension();
        enter(Phase.PREPARE);
        b.rules.begin(b.active);
        refreshWeapon();
        enter(Phase.JUDGE);
        judge();
    }

    private void judge() {
        if (!b.alive[b.active]) {
            end();
            return;
        }
        List<Card> status = b.seats[b.active].status;
        if (!status.isEmpty()) {
            Card delayed = status.remove(status.size() - 1);
            b.resolving.add(delayed);
            stack.push("finishJudge", () -> finish(this::judge));
            items.judge(delayed);
            return;
        }
        enter(Phase.DRAW);
        if (!b.rules.skipDraw) draw(b.active, 2);
        advanceDimension();
        enter(Phase.PLAY);
        if (b.rules.skipPlay) discardPhase();
        else play();
    }

    private void play() {
        if (!b.alive[b.active]) {
            end();
            return;
        }
        stack.await(PLAY, b.active, -1, a -> {
            if (a.kind == Action.Kind.PASS) {
                discardPhase();
                return;
            }
            stack.push("finishAction", () -> finish(this::play));
            if (a.kind == Action.Kind.PLAY) items.play(a, use(a));
            else skills.play(a);
        });
    }

    private void discardPhase() {
        enter(Phase.DISCARD);
        trim();
    }

    private void trim() {
        Board.Seat s = b.seats[b.active];
        if (s.hand.size() <= s.hp + (b.rules.skipPlay ? 2 : 0)) {
            end();
            return;
        }
        stack.await(DISCARD, b.active, -1, a -> {
            pay(a.seat, a.card);
            trim();
        });
    }

    private void end() {
        enter(Phase.END);
        if (b.seats[b.active].rage > 0) b.seats[b.active].rage--;
        b.rules.finish();
        int previous = b.rules.round;
        int next = b.rules.next(b.active, b.alive);
        if (b.rules.round != previous && b.dimension == END) {
            stack.push("finishPulse", () -> finish(() -> {
                b.active = b.alive[next] ? next : b.rules.next(next, b.alive);
                start();
            }));
            for (int i = 0; i < 4; i++) if (b.alive[i]) combat.lose(i, 1);
            for (int i = 3; i >= 0; i--) if (b.alive[i]) combat.scheduleRescue(i);
        } else {
            b.active = next;
            start();
        }
    }

    // No changes of dimension or victory checks inside a response chain.
    private void finish(Runnable next) {
        if (!stack.idle()) throw new IllegalStateException("Premature verdict");
        b.discard.addAll(b.resolving);
        b.resolving.clear();
        b.effect = null;
        b.counterDepth = b.incoming = 0;
        b.counterSeat = -1;
        advanceDimension();
        result = b.mode.evaluate(b.alive);
        event("result/" + result, -1, shuffles);
        if (result == PLAYING) next.run();
    }

    private void advanceDimension() {
        FolioContent.Dimension next;
        if (b.config.progression == MatchConfig.Progression.STANDARD) {
            int stage = (shuffles >= 2 || b.rules.round >= 8) ? 2
                    : (shuffles >= 1 || b.rules.round >= 5) ? 1 : 0;
            next = FolioContent.Dimension.values()[Math.max(b.dimension.ordinal(), stage)];
        } else {
            next = b.config.progression == MatchConfig.Progression.END_ONLY ? END : OVERWORLD;
        }
        if (b.dimension != next) {
            b.dimension = next;
            event("dimension", -1, next.ordinal());
        }
        advanceWeather();
    }

    private void advanceWeather() {
        if (!b.config.enableWeather) return;
        FolioContent.Weather next;
        int round = b.rules.round;
        if (b.dimension == NETHER) {
            next = (round % 2 == 0) ? FolioContent.Weather.THUNDER : FolioContent.Weather.NIGHT;
        } else if (b.dimension == END) {
            next = (round % 3 == 0) ? FolioContent.Weather.THUNDER : FolioContent.Weather.NIGHT;
        } else {
            int phaseIdx = (round - 1) % 3;
            next = phaseIdx == 0 ? FolioContent.Weather.CLEAR
                    : phaseIdx == 1 ? FolioContent.Weather.NIGHT : FolioContent.Weather.THUNDER;
        }
        if (b.weather != next) {
            b.weather = next;
            event("weather", -1, next.ordinal());
        }
    }

    void gainXp(int seat, int delta) {
        if (!b.config.enableEnchant || seat < 0 || seat >= 4 || !b.alive[seat] || delta <= 0) return;
        int before = b.seats[seat].xp;
        int next = Math.min(6, before + delta);
        if (next != before) {
            b.seats[seat].xp = next;
            event("xp", seat, next);
        }
    }

    Card top() {
        if (b.draw.isEmpty()) {
            if (b.discard.isEmpty()) return null;
            b.draw.addAll(b.discard);
            b.discard.clear();
            Collections.shuffle(b.draw, random);
            event("shuffle", -1, ++shuffles);
        }
        return b.draw.remove(b.draw.size() - 1);
    }

    void draw(int seat, int count) {
        if (!b.alive[seat]) return;
        for (int i = 0; i < count; i++) {
            Card c = top();
            if (c == null) break;
            b.seats[seat].hand.add(c);
            event("draw", seat, c.instance);
        }
    }

    Card randomHand(int seat) {
        List<Card> hand = b.seats[seat].hand;
        return hand.remove(random.nextInt(hand.size()));
    }

    static Card take(List<Card> zone, int id) {
        for (int i = 0; i < zone.size(); i++) if (zone.get(i).instance == id) return zone.remove(i);
        throw new IllegalStateException("Missing card " + id);
    }

    Card pay(int seat, int id) {
        Card c = take(b.seats[seat].hand, id);
        b.discard.add(c);
        return c;
    }

    Card use(Action a) {
        Card card = take(b.seats[a.seat].hand, a.card);
        b.resolving.add(card);
        if (phase == Phase.PLAY && a.seat == b.active) {
            boolean sensed = false;
            for (int i = 0; i < 4; i++) {
                if (i != a.seat && b.alive[i] && b.config.traits.get(i) == WARDEN) sensed = true;
            }
            int old = b.rules.vibration[a.seat];
            b.rules.onPlay(a.seat, sensed);
            if (old != b.rules.vibration[a.seat]) event("vibration", a.seat, old + 1);
            gainXp(a.seat, 1);
        }
        event("use/" + card.kind.path, a.seat, a.target);
        return card;
    }

    void refreshWeapon() { b.rules.crossbow = b.seats[b.active].has(Card.CROSSBOW); }

    void equip(int seat, Card c) {
        Card old = b.seats[seat].gear.put(c.slot(), c);
        if (old != null) b.discard.add(old);
        refreshWeapon();
    }

    void heal(int source, int target, boolean rescue, boolean medicine) {
        Board.Seat s = b.seats[target];
        if (!rescue && (b.dimension.convertsHealing() || s.hp == b.config.maxHealth(target))) {
            if (medicine || b.dimension.convertsHealing()) draw(target, 1);
            return;
        }
        s.hp++;
        event("heal", target, s.hp);
        if (medicine && b.config.traits.get(source) == WITCH && !b.rules.emergency[source]) {
            b.rules.emergency[source] = true;
            event("emergencyHeal", source, target);
            draw(source, 1);
        }
    }

    public void check() {
        b.check(stack, result == PLAYING, phase);
        if (result == PLAYING && view(actor()).legal().isEmpty()) throw new IllegalStateException("No decision");
    }
}
