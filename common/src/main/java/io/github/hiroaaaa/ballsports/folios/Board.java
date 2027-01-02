package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.*;
import static io.github.hiroaaaa.ballsports.folios.Card.*;

final class Board {
    static final class Seat {
        final List<Card> hand = new ArrayList<>(), status = new ArrayList<>();
        final Map<Slot, Card> gear = new EnumMap<>(Slot.class);
        int hp, charge, coins, rage, xp, enchantShield;
        boolean spent, dying;

        boolean has(FolioId kind) {
            for (Card card : gear.values()) if (card.is(kind)) return true;
            return false;
        }
    }

    final Seat[] seats = {new Seat(), new Seat(), new Seat(), new Seat()};
    final boolean[] alive = {true, true, true, true};
    final List<Card> draw = new ArrayList<>(), discard = new ArrayList<>(), resolving = new ArrayList<>();
    final List<Card> preview = new ArrayList<>();
    final MatchConfig config;
    final GameMode mode = FolioContent.REGISTRY.modes.require(id("pairs"));
    final TurnRules rules;
    FolioContent.Dimension dimension = FolioContent.Dimension.OVERWORLD;
    FolioContent.Weather weather = FolioContent.Weather.CLEAR;
    int active, incoming, counterDepth, subject;
    int counterSeat = -1;
    FolioId effect;

    Board(MatchConfig config, Random random) {
        this.config = config;
        active = mode.first(random);
        rules = new TurnRules(active);
        for (int i = 0; i < 4; i++) seats[i].hp = config.maxHealth(i);
        draw.addAll(config.deck);
        Collections.shuffle(draw, random);
    }

    int distance(int from, int to) {
        return TurnRules.distance(alive, from, to, seats[from].has(HORSE) ? -1 : 0,
                seats[to].has(CAMEL) ? 1 : 0, rules.pearl && from == active);
    }

    void check(ResolverStack stack, boolean running, Phase phase) {
        Set<Integer> ids = new HashSet<>();
        for (Card c : config.deck) ids.add(c.instance);
        checkZone(ids, draw);
        checkZone(ids, discard);
        checkZone(ids, resolving);
        checkZone(ids, preview);
        for (int i = 0; i < 4; i++) {
            Seat s = seats[i];
            checkZone(ids, s.hand);
            checkZone(ids, s.gear.values());
            checkZone(ids, s.status);
            Set<FolioId> seen = new HashSet<>();
            for (Card c : s.status) {
                if (!c.delayed() || !seen.add(c.kind)) throw new IllegalStateException("Invalid status");
            }
            for (Map.Entry<Slot, Card> e : s.gear.entrySet()) {
                if (e.getValue().slot() != e.getKey()) throw new IllegalStateException("Invalid slot");
            }
            if (s.hp > config.maxHealth(i) || s.dying != (alive[i] && s.hp <= 0)
                    || (!alive[i] && (s.hp != 0 || !s.hand.isEmpty() || !s.status.isEmpty() || !s.gear.isEmpty()
                            || s.xp != 0 || s.enchantShield != 0
                            || rules.pendingRedstone[i] != 0 || rules.pendingPierce[i]))
                    || (s.dying && stack.noTasks()) || s.charge < 0 || s.charge > 2 || s.coins < 0 || s.coins > 3
                    || s.rage < 0 || s.rage > 2 || s.xp < 0 || s.xp > 6
                    || s.enchantShield < 0 || s.enchantShield > 1
                    || (!config.enableEnchant && (s.xp != 0 || s.enchantShield != 0))
                    || (!config.enableWeather && weather != FolioContent.Weather.CLEAR)
                    || rules.vibration[i] < 0 || rules.vibration[i] > 3
                    || rules.pendingRedstone[i] < 0
                    || rules.played[i] < 0) throw new IllegalStateException("Invalid seat " + i);
        }
        if (!ids.isEmpty()) throw new IllegalStateException("Missing cards " + ids);
        ResolverStack.Window w = stack.window();
        if ((w == ResolverStack.Window.ARRANGE) != !preview.isEmpty()) throw new IllegalStateException("Preview");
        if (running) {
            boolean main = w == ResolverStack.Window.PLAY || w == ResolverStack.Window.DISCARD;
            if (w == null || !alive[stack.seat()] || main != stack.noTasks()
                    || (main && (!resolving.isEmpty() || stack.seat() != active))
                    || (w == ResolverStack.Window.RESCUE && !seats[stack.target()].dying)
                    || (w == ResolverStack.Window.PLAY && phase != Phase.PLAY)) {
                throw new IllegalStateException("Orphaned response " + w);
            }
        } else if (!stack.idle() || !resolving.isEmpty()) throw new IllegalStateException("Pending after verdict");
    }

    static void checkZone(Set<Integer> ids, Collection<Card> cards) {
        for (Card c : cards) if (!ids.remove(c.instance)) throw new IllegalStateException("Invalid card " + c.instance);
    }
}
