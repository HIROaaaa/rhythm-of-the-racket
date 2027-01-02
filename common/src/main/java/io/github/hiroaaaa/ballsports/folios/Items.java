package io.github.hiroaaaa.ballsports.folios;

import java.util.*;
import static io.github.hiroaaaa.ballsports.folios.Card.*;

final class Items {
    private final FolioMatch g;
    private final Board b;
    private final ResolverStack stack;

    Items(FolioMatch game) {
        g = game;
        b = g.b;
        stack = g.stack;
    }

    void play(Action a, Card c) {
        int actor = a.seat;
        b.effect = c.kind;
        b.subject = a.target;
        if (c.slot() != null) {
            b.resolving.remove(c);
            g.equip(actor, c);
        } else if (c.is(ATTACK)) {
            b.rules.used++;
            g.combat.attack(a.target);
        } else if (c.is(APPLE)) {
            g.heal(actor, actor, false, true);
        } else if (c.is(TNT)) {
            List<Integer> locked = new ArrayList<>();
            for (int offset = 1; offset < 4; offset++) {
                int seat = (actor + offset) % 4;
                if (b.alive[seat]) locked.add(seat);
            }
            counter(() -> {
                for (int i = locked.size() - 1; i >= 0; i--) {
                    int target = locked.get(i);
                    stack.push("blast", () -> g.combat.blast(target));
                }
            }, () -> {});
        } else {
            if (c.is(ENCHANT)) b.rules.enchanted = true;
            Runnable apply = () -> counter(() -> resolve(a, c), () -> {
                if (c.is(STORM)) passStorm(c);
            });
            if (a.target != actor) g.combat.targeted(a.target, apply);
            else apply.run();
        }
    }

    private void resolve(Action a, Card c) {
        int target = a.target;
        Board.Seat s = b.seats[target];
        if (c.delayed()) {
            b.resolving.remove(c);
            s.status.add(c);
        } else if (c.is(CHEST)) g.draw(target, 2);
        else if (c.is(PEARL)) {
            b.rules.pearl = true;
            g.draw(target, 1);
        } else if (c.is(ENCHANT)) b.rules.bonus = true;
        else if (c.is(HEALING)) g.heal(a.seat, target, false, true);
        else if (c.is(HARM)) g.combat.hit(a.seat, target, 1, new Damage(Damage.Type.POTION, true, true), true, false);
        else if (c.is(ROD)) {
            // Removing the mount itself must not change the locked distance.
            boolean take = b.distance(a.seat, target) == 1;
            Card removed;
            // The last hand card may have been used in the counter chain.
            if (a.other < 0 && s.hand.isEmpty()) return;
            if (a.other < 0) removed = g.randomHand(target);
            else {
                Card.Slot slot = null;
                for (Card item : s.gear.values()) if (item.instance == a.other) slot = item.slot();
                removed = slot == null ? FolioMatch.take(s.status, a.other) : s.gear.remove(slot);
                g.refreshWeapon();
            }
            if (take) b.seats[a.seat].hand.add(removed);
            else b.discard.add(removed);
        } else if (c.is(MILK)) {
            switch (a.option) {
                case 0: b.discard.add(FolioMatch.take(s.status, a.other)); break;
                case 1: s.charge--; break;
                case 2: b.rules.vibration[target]--; break;
                case 3: s.coins--; break;
                default: throw new IllegalStateException();
            }
        } else throw new IllegalStateException("Unhandled item " + c.kind);
    }

    private void counter(Runnable apply, Runnable cancel) {
        boolean[] cancelled = {false};
        b.counterDepth = 0;
        b.counterSeat = -1;
        stack.push("item", () -> {
            b.counterSeat = -1;
            if (cancelled[0]) cancel.run();
            else apply.run();
        });
        milk(b.active, 0, cancelled);
    }

    private void milk(int first, int offset, boolean[] cancelled) {
        if (offset == 4) return;
        int seat = (first + offset) % 4;
        if (!b.alive[seat]) {
            milk(first, offset + 1, cancelled);
            return;
        }
        stack.await(ResolverStack.Window.MILK, seat, first, response -> {
            if (response.kind == Action.Kind.PASS) {
                milk(first, offset + 1, cancelled);
            } else {
                g.use(response);
                int prevCounterSeat = b.counterSeat;
                b.counterDepth++;
                b.counterSeat = seat;
                stack.push("milk", () -> {
                    b.counterDepth--;
                    b.counterSeat = prevCounterSeat;
                    cancelled[0] = !cancelled[0];
                    if (cancelled[0]) g.event("counter", seat, response.card);
                });
                milk(seat, 0, cancelled);
            }
        });
    }

    void judge(Card delayed) {
        int actor = b.active;
        b.effect = delayed.kind;
        b.subject = actor;
        Card revealed = g.top();
        if (revealed != null) b.resolving.add(revealed);
        g.event("judgeReveal", actor, revealed == null ? -1 : revealed.instance);
        g.event("judgeModifyWindow", actor, delayed.instance);
        boolean thunderStorm = delayed.is(STORM) && b.config.enableWeather
                && b.weather == FolioContent.Weather.THUNDER;
        boolean triggers = revealed != null && (delayed.is(STORM)
                ? (revealed.slot() != null || (thunderStorm && revealed.ore == Ore.REDSTONE))
                : revealed.ore != (delayed.is(WEB) ? Ore.EMERALD : Ore.LAPIS));
        g.event("judgeResolve", actor, triggers ? 1 : 0);
        if (!triggers) {
            if (delayed.is(STORM)) passStorm(delayed);
            return;
        }
        counter(() -> {
            if (delayed.is(WEB)) {
                b.rules.skipPlay = true;
                g.event("web", actor, 2);
            } else if (delayed.is(HUNGER)) {
                b.rules.skipDraw = true;
                g.event("hunger", actor, 1);
            } else {
                g.combat.hit(-1, actor, 3, new Damage(Damage.Type.LIGHTNING, true, true), false, false);
            }
        }, () -> {
            if (delayed.is(STORM)) passStorm(delayed);
        });
    }

    private void passStorm(Card storm) {
        for (int offset = 1; offset < 4; offset++) {
            int seat = (b.active + offset) % 4;
            if (!b.alive[seat] || b.seats[seat].status.stream().anyMatch(c -> c.is(STORM))) continue;
            b.resolving.remove(storm);
            b.seats[seat].status.add(storm);
            g.event("passStorm", seat, storm.instance);
            return;
        }
    }
}
