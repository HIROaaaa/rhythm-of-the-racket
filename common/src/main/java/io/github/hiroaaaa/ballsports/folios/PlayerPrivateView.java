package io.github.hiroaaaa.ballsports.folios;

import java.util.*;
import static io.github.hiroaaaa.ballsports.folios.Card.*;
import static io.github.hiroaaaa.ballsports.folios.Action.Kind.DETONATE;
import static io.github.hiroaaaa.ballsports.folios.Action.Kind.PASS;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;
import static io.github.hiroaaaa.ballsports.folios.ResolverStack.Window.*;

/** Detached snapshot. No engine reference, deck, replay or foreign cards. */
public final class PlayerPrivateView {
    public final int seat, active, round, maxHealth, target, remaining;
    public final Phase phase;
    public final ResolverStack.Window window;
    public final List<Card> hand;
    public final MatchConfig.Trait trait;
    private final int[] health, team, distance, sizes, vibration;
    private final boolean[] alive;
    private final boolean spent;

    PlayerPrivateView(int seat, int active, Phase phase, List<Card> hand, MatchConfig config,
                      ResolverStack stack, TurnRules rules, boolean[] living, int[] hp, int[] sizes,
                      GameMode mode, boolean spent) {
        this.seat = seat;
        this.spent = spent;
        this.active = active;
        this.phase = phase;
        this.hand = Collections.unmodifiableList(new ArrayList<>(hand));
        this.sizes = sizes.clone();
        trait = config.traits.get(seat);
        maxHealth = config.maxHealth;
        window = stack.seat() == seat ? stack.window() : null;
        target = window == null ? -1 : stack.target();
        remaining = Math.max(0, rules.cap() - rules.used);
        round = rules.round;
        health = hp.clone();
        alive = living.clone();
        vibration = rules.vibration.clone();
        team = new int[4];
        distance = new int[4];
        for (int i = 0; i < 4; i++) {
            team[i] = mode.team(i);
            if (alive[i] && alive[seat] && i != seat) {
                distance[i] = TurnRules.distance(alive, seat, i, 0, 0, false);
            }
        }
    }

    public int hp(int i) { return health[i]; }
    public int handSize(int i) { return sizes[i]; }
    public int vibration(int i) { return vibration[i]; }
    public boolean alive(int i) { return alive[i]; }
    public boolean ally(int i) { return team[seat] == team[i]; }

    public List<Action> legal() {
        List<Action> moves = new ArrayList<>();
        if (window == null) return moves;
        for (Card c : hand) {
            if (window == DISCARD) {
                moves.add(new Action(Action.Kind.DISCARD, seat, c.instance, -1));
            } else if (window == PLAY) {
                if (c.kind.equals(ATTACK) && remaining > 0) {
                    for (int i = 0; i < 4; i++) {
                        if (distance[i] > 0 && distance[i] <= (trait == SKELETON ? 3 : 1)) {
                            moves.add(play(c, i));
                        }
                    }
                }
                if (c.kind.equals(APPLE) && health[seat] < maxHealth) moves.add(play(c, seat));
                if (c.kind.equals(TNT)) moves.add(play(c, -1));
            } else if ((window == ResolverStack.Window.BLOCK && c.kind.equals(Card.BLOCK))
                    || (window == RESCUE && c.kind.equals(APPLE))
                    || (window == ResolverStack.Window.MILK && c.kind.equals(Card.MILK))
                    || (window == FOLLOW_UP && c.kind.equals(ATTACK))) {
                moves.add(play(c, target));
            }
        }
        if (window == PLAY && trait == CREEPER && !spent) {
            for (int i = 0; i < 4; i++) {
                if (distance[i] == 1) moves.add(new Action(DETONATE, seat, -1, i));
            }
        }
        if (window == HORDE) moves.add(new Action(Action.Kind.HORDE, seat, -1, target));
        if (window != DISCARD) moves.add(new Action(PASS, seat, -1, -1));
        return moves;
    }

    private Action play(Card card, int subject) {
        return new Action(Action.Kind.PLAY, seat, card.instance, subject);
    }
}
