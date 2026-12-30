package io.github.hiroaaaa.ballsports.folios;

import java.util.*;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;
import static io.github.hiroaaaa.ballsports.folios.ResolverStack.Window.*;
import static io.github.hiroaaaa.ballsports.folios.GameMode.Result.*;

/** Single-threaded authoritative match. Only submit() advances a suspended match. */
public final class FolioMatch {
    private final GameMode mode = GameMode.PAIRS;
    private final MatchConfig config;
    private final Random random;
    private final MatchLog log;
    private final ResolverStack stack;
    private final TurnRules rules;
    private final List<List<Card>> hands = new ArrayList<>();
    private final List<Card> draw = new ArrayList<>(), discard = new ArrayList<>();
    private final List<Card> resolving = new ArrayList<>();
    private final boolean[] alive = {true, true, true, true}, dying = new boolean[4], spent = new boolean[4];
    private final int[] hp = new int[4];
    private GameMode.Result result = PLAYING;
    private Phase phase;
    private int active, turns, shuffles, dimension;

    // Refill immediately, but only publish the new rules at an empty stack boundary.
    private void advanceDimension() {
        int next = config.progression == MatchConfig.Progression.STANDARD ? Math.min(shuffles, 2)
                : config.progression == MatchConfig.Progression.END_ONLY ? 2 : 0;
        if (next != dimension) {
            dimension = next;
            event("dimension", -1, next);
        }
    }

    public FolioMatch(long seed, MatchConfig config) {
        this.config = config;
        random = new Random(seed);
        log = new MatchLog(seed, config);
        stack = new ResolverStack(name -> event(name, -1, 0));
        active = mode.first(random);
        rules = new TurnRules(active);
        draw.addAll(config.deck);
        Collections.shuffle(draw, random);
        Arrays.fill(hp, config.maxHealth);
        for (int i = 0; i < 4; i++) {
            hands.add(new ArrayList<>());
            draw(i, 4);
        }
        start();
        stack.drain();
        check();
    }

    public int turns() { return turns; }
    public int actor() { return stack.seat(); }
    public GameMode.Result result() { return result; }
    public MatchLog log() { return log; }

    public PlayerPrivateView view(int seat) {
        int[] sizes = new int[4];
        for (int i = 0; i < 4; i++) sizes[i] = hands.get(i).size();
        return new PlayerPrivateView(seat, active, phase, hands.get(seat), config, stack, rules,
                alive, hp, sizes, mode, spent[seat]);
    }

    public void submit(Action action, Action.Source source) {
        Objects.requireNonNull(source);
        if (result != PLAYING || action.seat != actor() || !view(actor()).legal().contains(action)) {
            throw new IllegalArgumentException("Illegal action " + action);
        }
        log.input(turns, source, action);
        stack.resume(action);
        check();
    }

    public void autoRespond(Action.Source source) {
        if (source != Action.Source.TIMEOUT && source != Action.Source.DISCONNECT) {
            throw new IllegalArgumentException("Expected fallback reason");
        }
        PlayerPrivateView v = view(actor());
        Action fallback = stack.window() == PLAY || stack.window() == DISCARD
                ? BasicAi.choose(v) : new Action(Action.Kind.PASS, actor(), -1, -1);
        submit(fallback, source);
    }

    private void event(String type, int seat, int value) { log.add(turns, type, seat, value); }

    private void enter(Phase next) {
        phase = next;
        event("phase/" + phase, active, rules.round);
    }

    private void start() {
        turns++;
        enter(Phase.PREPARE);
        rules.begin(active);
        enter(Phase.JUDGE);
        enter(Phase.DRAW);
        draw(active, 2);
        advanceDimension();
        enter(Phase.PLAY);
        play();
    }

    private void play() {
        if (!alive[active]) {
            end();
            return;
        }
        stack.await(PLAY, active, -1, a -> {
            if (a.kind == Action.Kind.PASS) {
                enter(Phase.DISCARD);
                trim();
                return;
            }
            stack.push("finishAction", () -> finish(this::play));
            if (a.kind == Action.Kind.DETONATE) {
                detonate(a.target);
                return;
            }
            Card c = use(a);
            if (c.kind.equals(Card.ATTACK)) {
                rules.used++;
                attack(a.target, false);
            } else if (c.kind.equals(Card.APPLE)) {
                if (dimension == 0) heal(active);
                else draw(active, 1);
            } else {
                tnt();
            }
        });
    }

    private void trim() {
        if (hands.get(active).size() <= hp[active]) {
            end();
            return;
        }
        stack.await(DISCARD, active, -1, a -> {
            discard.add(remove(a));
            trim();
        });
    }

    private void end() {
        enter(Phase.END);
        rules.finish();
        int previous = rules.round;
        int next = rules.next(active, alive);
        if (rules.round != previous && dimension == 2) {
            stack.push("finishPulse", () -> finish(() -> {
                active = alive[next] ? next : rules.next(next, alive);
                start();
            }));
            // Apply all losses before opening the first rescue. Push in reverse seat order.
            for (int i = 0; i < 4; i++) if (alive[i]) lose(i, 1);
            for (int i = 3; i >= 0; i--) if (alive[i]) scheduleRescue(i);
        } else {
            active = next;
            start();
        }
    }

    private void finish(Runnable next) {
        if (!stack.idle()) throw new IllegalStateException("Premature verdict");
        advanceDimension();
        result = mode.evaluate(alive);
        event("result/" + result, -1, shuffles);
        if (result == PLAYING) next.run();
    }

    private void draw(int seat, int count) {
        for (int i = 0; i < count; i++) {
            if (draw.isEmpty()) {
                if (discard.isEmpty()) return;
                draw.addAll(discard);
                discard.clear();
                Collections.shuffle(draw, random);
                event("shuffle", -1, ++shuffles);
            }
            Card c = draw.remove(draw.size() - 1);
            hands.get(seat).add(c);
            event("draw", seat, c.instance);
        }
    }

    private Card remove(Action a) {
        Iterator<Card> it = hands.get(a.seat).iterator();
        while (it.hasNext()) {
            Card card = it.next();
            if (card.instance == a.card) {
                it.remove();
                return card;
            }
        }
        throw new IllegalStateException("Missing card");
    }

    private Card use(Action a) {
        Card card = remove(a);
        // A card cannot be shuffled back into a draw caused by its own resolution.
        resolving.add(card);
        stack.push("discard", () -> {
            if (!resolving.remove(card)) throw new IllegalStateException("Missing resolving card");
            discard.add(card);
        });
        boolean sensed = false;
        for (int i = 0; i < 4; i++) {
            if (i != a.seat && alive[i] && config.traits.get(i) == WARDEN) sensed = true;
        }
        rules.onPlay(a.seat, sensed);
        return card;
    }

    private void attack(int target, boolean area) {
        stack.await(BLOCK, target, target, response -> {
            if (response.kind != Action.Kind.PASS) {
                use(response);
                if (!area && config.traits.get(active) == SKELETON && !rules.followUp) {
                    rules.followUp = true;
                    draw(active, 1);
                    stack.await(FOLLOW_UP, active, target, extra -> {
                        if (extra.kind != Action.Kind.PASS) {
                            use(extra);
                            attack(target, false);
                        }
                    });
                }
                return;
            }
            if (!area && config.traits.get(active) == ZOMBIE && !rules.horde) {
                stack.push("horde", () -> stack.await(HORDE, active, target, answer -> {
                    if (answer.kind == Action.Kind.HORDE) {
                        rules.horde = true;
                        draw(active, 1);
                    }
                }));
            }
            damage(target, 1, new Damage(area ? Damage.Type.EXPLOSION : Damage.Type.NORMAL, false, false));
        });
    }

    private void tnt() {
        List<Integer> locked = new ArrayList<>();
        for (int offset = 1; offset < 4; offset++) {
            int seat = (active + offset) % 4;
            if (alive[seat]) locked.add(seat);
        }
        boolean[] cancelled = {false};
        stack.push("tnt", () -> {
            if (cancelled[0]) return;
            for (int j = locked.size() - 1; j >= 0; j--) {
                int target = locked.get(j);
                stack.push("blast", () -> {
                    if (alive[target]) attack(target, true);
                });
            }
        });
        milk(active, 0, cancelled);
    }

    private void milk(int first, int offset, boolean[] cancelled) {
        if (offset == 4) return;
        int seat = (first + offset) % 4;
        if (!alive[seat]) {
            milk(first, offset + 1, cancelled);
            return;
        }
        stack.await(MILK, seat, first, response -> {
            if (response.kind == Action.Kind.PASS) {
                milk(first, offset + 1, cancelled);
            } else {
                use(response);
                stack.push("milk", () -> {
                    cancelled[0] = !cancelled[0];
                    if (cancelled[0]) event("counter", seat, response.card);
                });
                milk(seat, 0, cancelled);
            }
        });
    }

    private void detonate(int target) {
        spent[active] = true;
        clear(active);
        lose(active, hp[active]);
        scheduleRescue(active);
        damage(target, 2, new Damage(Damage.Type.EXPLOSION, true, true));
    }

    private void damage(int seat, int amount, Damage damage) {
        hp[seat] -= amount;
        event("damage/" + damage.type, seat, amount);
        scheduleRescue(seat);
    }

    private void lose(int seat, int amount) {
        hp[seat] -= amount;
        event("loss", seat, amount);
    }

    private void heal(int seat) {
        hp[seat]++;
        event("heal", seat, hp[seat]);
    }

    private void scheduleRescue(int seat) {
        if (hp[seat] > 0) return;
        dying[seat] = true;
        event("dying", seat, hp[seat]);
        stack.push("rescue", () -> rescue(seat, 0));
    }

    private void rescue(int victim, int offset) {
        if (offset == 4) {
            dying[victim] = alive[victim] = false;
            hp[victim] = 0;
            clear(victim);
            event("death", victim, 0);
            return;
        }
        int seat = (victim + offset) % 4;
        if (!alive[seat]) {
            rescue(victim, offset + 1);
            return;
        }
        stack.await(RESCUE, seat, victim, answer -> {
            if (answer.kind == Action.Kind.PASS) {
                rescue(victim, offset + 1);
            } else {
                use(answer);
                heal(victim);
                if (hp[victim] > 0) dying[victim] = false;
                else rescue(victim, offset);
            }
        });
    }

    private void clear(int seat) {
        discard.addAll(hands.get(seat));
        hands.get(seat).clear();
    }

    public void check() {
        Set<Integer> ids = new HashSet<>();
        for (Card c : config.deck) ids.add(c.instance);
        checkZone(ids, draw);
        checkZone(ids, discard);
        checkZone(ids, resolving);
        for (int i = 0; i < 4; i++) {
            checkZone(ids, hands.get(i));
            if (hp[i] < -1 || hp[i] > config.maxHealth || dying[i] != (alive[i] && hp[i] <= 0)
                    || (!alive[i] && (hp[i] != 0 || !hands.get(i).isEmpty()))
                    || (dying[i] && stack.window() != RESCUE)
                    || rules.vibration[i] < 0 || rules.vibration[i] > 3 || rules.played[i] < 0) {
                throw new IllegalStateException("Invalid seat " + i);
            }
        }
        if (!ids.isEmpty()) throw new IllegalStateException("Missing cards " + ids);
        if (result == PLAYING) {
            boolean mainWindow = stack.window() == PLAY || stack.window() == DISCARD;
            if (mainWindow != stack.noTasks() || (mainWindow && (!resolving.isEmpty() || actor() != active))) {
                throw new IllegalStateException("Inconsistent action boundary");
            }
            if (stack.window() == null || actor() < 0 || !alive[actor()] || view(actor()).legal().isEmpty()
                    || (stack.window() == RESCUE && !dying[stack.target()])) {
                throw new IllegalStateException("Orphaned response");
            }
        } else if (!stack.idle() || !resolving.isEmpty()) throw new IllegalStateException("Tasks after verdict");
    }

    static void checkZone(Set<Integer> ids, List<Card> zone) {
        for (Card c : zone) {
            if (!ids.remove(c.instance)) throw new IllegalStateException("Duplicate or unknown card " + c.instance);
        }
    }
}
