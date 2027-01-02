package io.github.hiroaaaa.ballsports.folios;

import java.util.*;
import static io.github.hiroaaaa.ballsports.folios.Action.Kind.*;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;

/** Geometry and visible state only. Team preference belongs to the caller. */
final class LegalActions {
    private final PlayerPrivateView v;
    private final int me;
    private final PlayerPrivateView.PublicSeat self;
    private final List<Action> moves = new ArrayList<>();

    LegalActions(PlayerPrivateView view) {
        v = view;
        me = v.seat;
        self = v.at(me);
    }

    private void add(Action.Kind kind, int card, int target) {
        moves.add(new Action(kind, me, card, target));
    }

    private void add(Action.Kind kind, int card, int target, int other, int option) {
        moves.add(new Action(kind, me, card, target, other, option));
    }

    List<Action> list() {
        if (v.window == null) return moves;
        switch (v.window) {
            case PLAY:
                for (Card c : v.hand) play(c);
                skills();
                break;
            case DISCARD:
            case PAYMENT:
                for (Card c : v.hand) add(DISCARD, c.instance, -1);
                return moves;
            case ARRANGE:
                arrange();
                return moves;
            case GUARD: add(GUARD, -1, v.target); break;
            case HORDE: add(HORDE, -1, v.target); break;
            case REVIVE: add(REVIVE, -1, me); break;
            case PASSIVE: detonate(); break;
            case PUNCH:
                if (self.rage > 0) add(PUNCH, -1, v.target);
                else for (Card c : v.hand) add(PUNCH, c.instance, v.target);
                break;
            case TELEPORT:
                for (Card c : v.hand) add(TELEPORT, c.instance, me);
                break;
            case OFFER:
            case TRADE:
                for (Card c : v.hand) add(OFFER, c.instance, v.target);
                if (v.window == ResolverStack.Window.OFFER) return moves;
                break;
            default:
                for (Card c : v.hand) {
                    switch (v.window) {
                        case BLOCK: if (c.is(Card.BLOCK)) add(PLAY, c.instance, me); break;
                        case RESCUE: if (c.is(Card.APPLE)) add(PLAY, c.instance, v.target); break;
                        case MILK: if (c.is(Card.MILK)) add(PLAY, c.instance, v.target); break;
                        case FOLLOW_UP: if (c.is(Card.ATTACK)) add(PLAY, c.instance, v.target); break;
                        default: throw new IllegalStateException("Unknown window");
                    }
                }
        }
        add(PASS, -1, -1);
        return moves;
    }

    private void play(Card c) {
        int id = c.instance;
        if (c.slot() != null || c.is(Card.CHEST) || c.is(Card.PEARL)
                || (c.is(Card.STORM) && !self.has(Card.STORM))
                || (c.is(Card.ENCHANT) && !v.enchanted)
                || (c.is(Card.APPLE) && (self.hp < self.maxHealth || v.dimension.convertsHealing()))) {
            add(PLAY, id, me);
        } else if (c.is(Card.TNT)) add(PLAY, id, -1);
        else if (!c.is(Card.BLOCK)) {
            int range = v.trait == SKELETON || self.has(Card.TRIDENT) ? 3 : 1;
            for (int i = 0; i < 4; i++) {
                PlayerPrivateView.PublicSeat s = v.at(i);
                if (!s.alive) continue;
                if (c.is(Card.HEALING)) add(PLAY, id, i);
                if (c.is(Card.MILK)) {
                    for (Card status : s.status) add(PLAY, id, i, status.instance, 0);
                    if (s.charge > 0) add(PLAY, id, i, -1, 1);
                    if (s.vibration > 0) add(PLAY, id, i, -1, 2);
                    if (s.coins > 0) add(PLAY, id, i, -1, 3);
                }
                if (i == me) continue;
                if (c.is(Card.ATTACK) && v.remaining > 0 && s.distance <= range) add(PLAY, id, i);
                if (c.is(Card.HARM) && s.distance <= 2) add(PLAY, id, i);
                if (c.is(Card.WEB) && s.distance <= 2 && !s.has(Card.WEB)) add(PLAY, id, i);
                if (c.is(Card.HUNGER) && s.distance == 1 && !s.has(Card.HUNGER)) add(PLAY, id, i);
                if (c.is(Card.ROD)) {
                    if (s.size > 0) add(PLAY, id, i);
                    for (Card item : s.gear) add(PLAY, id, i, item.instance, 0);
                    for (Card item : s.status) add(PLAY, id, i, item.instance, 0);
                }
            }
        }
    }

    private void detonate() {
        for (int i = 0; i < 4; i++) if (v.at(i).distance == 1) add(DETONATE, -1, i);
    }

    private void skills() {
        if (v.xpEnchantEnabled && !v.xpEnchanted && self.xp >= 2) {
            if (!v.sharpBonus) add(XP_ENCHANT, -1, me, -1, 1);
            if (self.enchantShield == 0) add(XP_ENCHANT, -1, me, -1, 2);
            add(XP_ENCHANT, -1, me, -1, 3);
        }
        if (v.trait == CREEPER && !self.spent) detonate();
        if (!v.skill && v.trait == CREEPER && self.charge < 2) {
            for (Card c : v.hand) add(CHARGE, c.instance, me);
        }
        for (int i = 0; i < 4; i++) {
            PlayerPrivateView.PublicSeat s = v.at(i);
            if (!s.alive) continue;
            if (v.trait == VILLAGER && !v.supply) {
                for (int cost = 1; cost <= self.coins; cost++) {
                    if (cost == 2 || i == me) add(SUPPLY, -1, i, -1, cost);
                }
                if (i == me && self.coins >= 2) add(SUPPLY, -1, me, 1, 2);
            }
            if (v.skill) continue;
            if (v.trait == CREEPER && self.charge > 0 && s.distance == 1) add(BLAST, -1, i);
            if (v.trait == WARDEN && i != me) {
                if (s.vibration >= 2) {
                    for (Card cost : v.hand) add(SONIC, cost.instance, i, -1, 2);
                }
                if (s.vibration >= 3) add(SONIC, -1, i, -1, 3);
            }
            if (v.trait == VILLAGER && i != me && s.size > 0 && !v.hand.isEmpty()) add(TRADE, -1, i);
            if (v.trait == ENDERMAN) {
                for (Card cost : v.hand) {
                    if (i != me && s.size > 0) add(STEAL, cost.instance, i);
                    for (Card gear : s.gear) {
                        for (int j = 0; j < 4; j++) {
                            if (v.alive(j) && i != j && v.at(j).equipped(gear.slot()) == null) {
                                add(MOVE, cost.instance, j, gear.instance, i);
                            }
                        }
                    }
                }
            }
        }
        if (v.crafted && (v.trait != WITCH || v.skill)) return;
        for (int x = 0; x < v.hand.size(); x++) {
            for (int y = x + 1; y < v.hand.size(); y++) {
                Card a = v.hand.get(x), b = v.hand.get(y);
                for (int offset = 0; offset < 4; offset++) {
                    int i = (me + offset) % 4;
                    if (!v.alive(i)) continue;
                    if (!v.crafted && a.ore == b.ore) {
                        add(CRAFT, a.instance, i, b.instance, 0);
                    }
                    if (!v.skill && v.trait == WITCH) {
                        add(BREW, a.instance, i, b.instance, 0);
                        if (i != me && v.at(i).distance <= 2) add(POISON, a.instance, i, b.instance, 0);
                    }
                }
            }
        }
    }

    // card = take, other = first remaining card, option = number returned to top.
    private void arrange() {
        for (Card take : v.preview) {
            if (v.preview.size() == 1) add(ARRANGE, take.instance, me);
            for (Card first : v.preview) {
                if (first == take) continue;
                for (int top = 0; top < v.preview.size(); top++) {
                    add(ARRANGE, take.instance, me, first.instance, top);
                }
            }
        }
    }
}
