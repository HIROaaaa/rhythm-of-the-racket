package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import io.github.hiroaaaa.ballsports.folios.api.FolioRegistries;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.folios.Action.Source.*;
import static io.github.hiroaaaa.ballsports.folios.Card.*;
import static io.github.hiroaaaa.ballsports.folios.GameMode.Result.*;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;
import static io.github.hiroaaaa.ballsports.folios.ResolverStack.Window.*;

class FolioMatchTest {
    private FolioMatch run(long seed) {
        FolioMatch game = new FolioMatch(seed, MatchConfig.basic());
        int steps = 0;
        while (game.result() == PLAYING) {
            assertTrue(++steps <= 3000, "Stalled seed " + seed);
            game.submit(BasicAi.choose(game.view(game.actor())), AI);
        }
        game.check();
        return game;
    }

    @Test void hundredDeterministicMatches() {
        int turns = 0, draws = 0, steps = 0, shuffles = 0, red = 0;
        Set<Integer> starters = new HashSet<>();
        for (long seed = 0; seed < 100; seed++) {
            long mixed = new Random(seed).nextLong();
            FolioMatch game = run(mixed);
            FolioMatch other = run(mixed);
            assertEquals(game.result(), other.result());
            assertEquals(game.log().events(), other.log().events());
            assertEquals(game.result(), game.log().replay().result());
            turns += game.turns();
            if (game.result() == DRAW) draws++;
            if (game.result() == RED) red++;
            for (MatchLog.Event e : game.log().events()) {
                if (e.action != null) steps++;
                if (e.type.equals("shuffle")) shuffles++;
                if (e.turn == 1 && e.type.equals("phase/PREPARE")) starters.add(e.seat);
            }
        }
        assertEquals(new HashSet<>(Arrays.asList(0, 2)), starters);
        assertTrue(shuffles > 0);
        System.out.println("Folios games=100 turns=" + turns + " draws=" + draws + " red=" + red
                + " actions=" + steps + " shuffles=" + shuffles);
    }

    // Invert the opening shuffle to place specific cards without access to live state.
    private FolioMatch fixture(int hp, boolean end, MatchConfig.Trait actor, FolioId... cards) {
        Random rng = new Random(0);
        int first = GameMode.PAIRS.first(rng);
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < 32; i++) positions.add(i);
        Collections.shuffle(positions, rng);
        Card[] deck = new Card[32];
        for (int i = 0; i < 32; i++) {
            int index = i < 16 ? (i + first * 4) % 16 : i;
            FolioId kind = i < cards.length ? cards[i] : Card.BLOCK;
            deck[positions.get(31 - index)] = new Card(i, kind, Ore.REDSTONE);
        }
        MatchConfig.Trait[] seats = {NONE, NONE, NONE, NONE};
        seats[first] = actor;
        seats[(first + 3) % 4] = WARDEN;
        return new FolioMatch(0, new MatchConfig(Arrays.asList(deck), hp,
                end ? MatchConfig.Progression.END_ONLY : MatchConfig.Progression.OVERWORLD_ONLY, seats));
    }

    private PlayerPrivateView current(FolioMatch g) { return g.view(g.actor()); }

    private void card(FolioMatch g, int id, int target) {
        g.submit(new Action(Action.Kind.PLAY, g.actor(), id, target), PLAYER);
    }

    private void pass(FolioMatch g) {
        g.submit(new Action(Action.Kind.PASS, g.actor(), -1, -1), PLAYER);
    }

    @Test void neutralTargetsPrivateHandsAndRescue() {
        FolioMatch g = fixture(1, false, NONE, ATTACK, APPLE, Card.BLOCK, Card.BLOCK, APPLE);
        int a = g.actor(), b = (a + 1) % 4;
        assertEquals(6, current(g).hand.size());
        assertEquals(4, current(g).handSize(b));
        assertThrows(UnsupportedOperationException.class, () -> current(g).hand.clear());
        assertTrue(g.view(b).legal().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> card(g, 4, b));
        assertThrows(IllegalArgumentException.class, () -> card(g, 0, (a + 2) % 4));
        assertTrue(current(g).ally((a + 3) % 4) || current(g).ally(b));
        card(g, 0, b);
        g.autoRespond(TIMEOUT);
        assertEquals(RESCUE, current(g).window);
        assertEquals(b, g.actor());
        card(g, 4, b);
        assertEquals(1, current(g).hp(b));
        assertEquals(PLAY, current(g).window);
        assertEquals(0, current(g).remaining);
        g.autoRespond(DISCONNECT);
        assertEquals(g.actor(), g.log().replay().actor());
    }

    @Test void simultaneousLossAndDraw() {
        FolioMatch g = fixture(1, true, NONE);
        for (int i = 0; i < 4; i++) {
            pass(g);
            while (current(g).window == DISCARD) g.autoRespond(TIMEOUT);
        }
        assertEquals(RESCUE, current(g).window);
        for (int i = 0; i < 4; i++) assertEquals(0, current(g).hp(i));
        int windows = 0;
        while (g.result() == PLAYING && windows++ < 16) pass(g);
        assertEquals(10, windows);
        assertEquals(DRAW, g.log().replay().result());
    }

    @Test void detonationRescuesTargetBeforeOwner() {
        FolioMatch g = fixture(1, false, CREEPER, APPLE, ATTACK, ATTACK, ATTACK, APPLE, APPLE);
        int a = g.actor(), b = (a + 1) % 4;
        g.submit(new Action(Action.Kind.DETONATE, a, -1, b), PLAYER);
        assertEquals(6, current(g).handSize(a));
        assertEquals(-1, current(g).hp(b));
        assertEquals(0, current(g).hp(a));
        card(g, 4, b);
        card(g, 5, b);
        assertEquals(a, current(g).target);
        assertEquals(0, current(g).vibration(b));
        for (int i = 0; i < 4; i++) pass(g);
        assertFalse(current(g).alive(a));
        assertEquals(0, current(g).handSize(a));
        assertEquals(1, current(g).hp(b));
    }

    @Test void milkCancelsWholeCard() {
        FolioMatch g = fixture(1, false, NONE, TNT, Card.MILK);
        int a = g.actor();
        card(g, 0, -1);
        card(g, 1, a);
        for (int i = 0; i < 4; i++) pass(g);
        assertEquals(PLAY, current(g).window);
        assertEquals(0, current(g).vibration(a));
        assertEquals(6, g.log().events().stream().filter(e -> e.action != null).count());
    }

    @Test void nestedCountersThenSequentialBlastsEvenAfterTeamElimination() {
        FolioMatch g = fixture(1, false, NONE, TNT, Card.MILK, Card.MILK);
        int a = g.actor();
        card(g, 0, -1);
        card(g, 1, a);
        card(g, 2, a);
        for (int i = 0; i < 4; i++) pass(g);
        for (int i = 1; i < 4; i++) {
            assertEquals(ResolverStack.Window.BLOCK, current(g).window);
            assertEquals((a + i) % 4, g.actor());
            pass(g);
            assertEquals(RESCUE, current(g).window);
            for (int j = 0; j < 5 - i; j++) pass(g);
        }
        assertEquals(GameMode.PAIRS.team(a) == 0 ? RED : BLUE, g.result());
        assertEquals(1, g.log().events().stream().filter(e -> e.type.equals("counter")).count());
        g.log().replay();
    }

    @Test void followUpDoesNotChangeCapAndCannotRetarget() {
        FolioMatch g = fixture(4, false, SKELETON, ATTACK, ATTACK, ATTACK);
        int a = g.actor(), b = (a + 2) % 4;
        card(g, 0, b);
        card(g, 8, b);
        assertEquals(FOLLOW_UP, current(g).window);
        assertEquals(0, current(g).remaining);
        assertThrows(IllegalArgumentException.class, () -> card(g, 1, (a + 1) % 4));
        card(g, 1, b);
        card(g, 9, b);
        assertEquals(PLAY, current(g).window);
        assertEquals(0, current(g).remaining);
        assertEquals(0, current(g).vibration(b));
    }

    @Test void independentAllowancesAndSeatInheritance() {
        TurnRules rules = new TurnRules(0);
        rules.used = 2;
        rules.crossbow = rules.redstone = rules.horde = true;
        assertEquals(5, rules.cap());
        rules.crossbow = false;
        assertEquals(3, rules.cap());
        assertEquals(2, rules.used);
        boolean[] ring = {true, true, true, true};
        assertEquals(2, TurnRules.distance(ring, 1, 3, 0, 0, false));
        ring[0] = false;
        assertEquals(1, TurnRules.distance(ring, 1, 3, 0, 0, false));
        assertEquals(2, TurnRules.distance(ring, 1, 3, 0, 1, false));
        assertEquals(1, TurnRules.distance(ring, 1, 3, 0, 1, true));
        FolioId guard = new FolioId("test", "guard");
        assertTrue(rules.tryPersonalSkill(2, guard));
        assertEquals(1, rules.next(3, ring));
        rules.begin(1);
        assertFalse(rules.tryPersonalSkill(2, guard));
        rules.begin(2);
        assertTrue(rules.tryPersonalSkill(2, guard));
        assertEquals(2, rules.round);
        rules.onPlay(1, true);
        rules.onPlay(1, true);
        assertEquals(0, rules.vibration[1]);
        rules.onPlay(1, true);
        assertEquals(1, rules.vibration[1]);
        for (int i = 0; i < 3; i++) rules.onPlay(1, true);
        assertEquals(1, rules.vibration[1]);
        rules.onPlay(2, true);
        rules.finish();
        rules.onPlay(2, true);
        assertEquals(0, rules.vibration[2]);
        assertEquals(1, rules.cap());
    }

    @Test void zombieCannotChainExtraAttacks() {
        FolioMatch g = fixture(4, false, ZOMBIE, ATTACK, ATTACK, ATTACK);
        int a = g.actor(), b = (a + 1) % 4;
        card(g, 0, b);
        pass(g);
        assertEquals(HORDE, current(g).window);
        g.submit(new Action(Action.Kind.HORDE, a, -1, b), PLAYER);
        assertEquals(1, current(g).remaining);
        card(g, 1, b);
        pass(g);
        assertEquals(PLAY, current(g).window);
        assertEquals(0, current(g).remaining);
        assertThrows(IllegalArgumentException.class, () -> card(g, 2, b));
    }

    @Test void rescueWhileAnotherVictimWaits() {
        FolioMatch g = fixture(1, true, NONE, APPLE, APPLE, APPLE, APPLE);
        for (int i = 0; i < 4; i++) {
            pass(g);
            while (current(g).window == DISCARD) g.autoRespond(TIMEOUT);
        }
        assertEquals(0, current(g).target);
        pass(g);
        pass(g);
        assertEquals(2, g.actor());
        Action rescue = current(g).legal().stream().filter(a -> a.kind == Action.Kind.PLAY).findFirst().get();
        g.submit(rescue, PLAYER);
        assertEquals(1, current(g).hp(0));
        assertEquals(1, current(g).target);
        assertEquals(RESCUE, current(g).window);
        g.log().replay();
    }

    @Test void nestedStackStopsAtEachWindow() {
        List<String> order = new ArrayList<>();
        ResolverStack stack = new ResolverStack(s -> { });
        stack.push("outer", () -> order.add("outer"));
        stack.push("inner", () -> stack.await(RESCUE, 1, 2, a -> {
            order.add("resume");
            stack.push("nested", () -> stack.await(RESCUE, 2, 2, b -> order.add("nested")));
        }));
        stack.drain();
        assertTrue(order.isEmpty());
        assertThrows(IllegalStateException.class, () -> stack.resume(new Action(Action.Kind.PASS, 0, -1, -1)));
        stack.resume(new Action(Action.Kind.PASS, 1, -1, -1));
        assertEquals(Collections.singletonList("resume"), order);
        stack.resume(new Action(Action.Kind.PASS, 2, -1, -1));
        assertEquals(Arrays.asList("resume", "nested", "outer"), order);
        assertTrue(stack.idle());
    }

    @Test void invalidDeckAndDuplicateAcrossZonesAreRejected() {
        Card c = MatchConfig.basic().deck.get(0);
        assertThrows(IllegalArgumentException.class, () -> new MatchConfig(Collections.nCopies(16, c),
                4, MatchConfig.Progression.STANDARD, NONE, NONE, NONE, NONE));
        Set<Integer> ids = new HashSet<>(Collections.singleton(c.instance));
        Board.checkZone(ids, Collections.singletonList(c));
        assertThrows(IllegalStateException.class, () -> Board.checkZone(ids, Collections.singletonList(c)));
        List<Card> rows = new ArrayList<>(MatchConfig.basic().deck);
        assertThrows(IllegalArgumentException.class, () -> MatchConfig.fixedDeck(rows));
        rows.addAll(MatchConfig.fixedDeck().subList(42, 86));
        assertEquals(86, MatchConfig.fixedDeck(rows).size());
        rows.set(85, new Card(85, CAMEL, Ore.LAPIS));
        assertThrows(IllegalArgumentException.class, () -> MatchConfig.fixedDeck(rows));
        FolioRegistries<String, String, String, String, String> registry = new FolioRegistries<>();
        registry.cards.register(ATTACK, "strike");
        assertEquals("strike", registry.cards.require(new FolioId("ballsports", "attack")));
        assertThrows(IllegalArgumentException.class, () -> registry.cards.register(ATTACK, "duplicate"));
    }
}
