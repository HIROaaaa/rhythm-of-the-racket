package io.github.hiroaaaa.ballsports.folios;

import static io.github.hiroaaaa.ballsports.folios.Damage.Type.*;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;
import static io.github.hiroaaaa.ballsports.folios.ResolverStack.Window.*;

/** Damage can be redirected exactly once. Direct life loss bypasses this entire pipeline. */
final class Combat {
    private final FolioMatch g;
    private final Board b;
    private final ResolverStack stack;

    Combat(FolioMatch game) {
        g = game;
        b = g.b;
        stack = g.stack;
    }

    private boolean is(int seat, MatchConfig.Trait t) { return b.config.traits.get(seat) == t; }

    void targeted(int target, Runnable apply) {
        if (target != b.active && is(target, ENDERMAN) && !b.seats[target].hand.isEmpty()
                && b.rules.available(target, Card.id("teleport"))) {
            stack.await(TELEPORT, target, target, a -> {
                if (a.kind == Action.Kind.PASS) apply.run();
                else {
                    b.rules.tryPersonalSkill(target, Card.id("teleport"));
                    g.pay(target, a.card);
                    g.event("teleport", target, b.active);
                }
            });
        } else apply.run();
    }

    void attack(int target) {
        int source = b.active;
        boolean far = b.distance(source, target) >= 2;
        boolean pierce = b.seats[source].has(Card.SWORD) || (far && is(source, SKELETON));
        boolean thunderTrident = b.config.enableWeather
                && b.weather == FolioContent.Weather.THUNDER
                && b.seats[source].has(Card.TRIDENT);
        int baseDamage = thunderTrident ? 2 : 1;
        if (far && is(source, SKELETON)) g.event("precision", source, target);
        b.effect = Card.ATTACK;
        targeted(target, () -> stack.await(BLOCK, target, target, response -> {
            if (response.kind != Action.Kind.PASS) {
                g.use(response);
                if (is(source, SKELETON) && !b.rules.followUp) {
                    b.rules.followUp = true;
                    g.event("followUp", source, target);
                    g.draw(source, 1);
                    stack.await(FOLLOW_UP, source, target, extra -> {
                        if (extra.kind == Action.Kind.PASS) return;
                        g.use(extra);
                        attack(target);
                    });
                }
            } else if (is(source, GOLEM) && !b.rules.punch
                    && (b.seats[source].rage > 0 || !b.seats[source].hand.isEmpty())) {
                stack.await(PUNCH, source, target, a -> {
                    boolean boost = a.kind == Action.Kind.PUNCH;
                    if (boost) {
                        b.rules.punch = true;
                        if (a.card >= 0) g.pay(source, a.card);
                        else b.seats[source].rage = 0;
                        g.event("punch", source, target);
                    }
                    if (thunderTrident) g.event("weatherThunder", source, target);
                    hit(source, target, boost ? baseDamage + 1 : baseDamage, new Damage(NORMAL, pierce, false), true, far);
                });
            } else {
                if (thunderTrident) g.event("weatherThunder", source, target);
                hit(source, target, baseDamage, new Damage(NORMAL, pierce, false), true, far);
            }
        }));
    }

    void blast(int target) {
        if (!b.alive[target]) return;
        stack.await(BLOCK, target, target, a -> {
            if (a.kind == Action.Kind.PASS) hit(b.active, target, 1, new Damage(EXPLOSION, false, false), true, false);
            else g.use(a);
        });
    }

    void hit(int source, int target, int amount, Damage damage, boolean card, boolean far) {
        boolean boost = card && source == b.active && b.rules.bonus;
        boolean sharp = card && source == b.active && b.rules.sharpBonus;
        boolean pierce = source == b.active && b.rules.pierce;
        b.incoming = amount + (boost ? 1 : 0) + (sharp ? 1 : 0);
        guard(source, target, 0, new Damage(damage.type, damage.ignoresArmor || pierce, damage.unblockable),
                far, boost, sharp, pierce);
    }

    private void guard(int source, int target, int offset, Damage damage, boolean far,
                       boolean boost, boolean sharp, boolean pierce) {
        if (offset < 4) {
            int i = (b.active + offset) % 4;
            if (i != target && b.alive[i] && !b.seats[i].dying && is(i, GOLEM)
                    && b.rules.available(i, Card.id("guard"))) {
                stack.await(GUARD, i, target, a -> {
                    if (a.kind == Action.Kind.PASS) guard(source, target, offset + 1, damage, far, boost, sharp, pierce);
                    else {
                        b.rules.tryPersonalSkill(i, Card.id("guard"));
                        g.event("guard", i, target);
                        stack.push("guardReward", () -> {
                            if (b.alive[i]) {
                                b.seats[i].rage = i == b.active ? 2 : 1;
                            }
                        });
                        deal(source, i, damage, far, boost, sharp, pierce);
                    }
                });
                return;
            }
            guard(source, target, offset + 1, damage, far, boost, sharp, pierce);
        } else deal(source, target, damage, far, boost, sharp, pierce);
    }

    private void deal(int source, int target, Damage damage, boolean far, boolean boost, boolean sharp, boolean pierce) {
        int amount = b.incoming;
        b.incoming = 0;
        Board.Seat victim = b.seats[target];
        if (damage.type == NORMAL && !damage.ignoresArmor && victim.has(Card.PLATE)
                && b.rules.tryPersonalSkill(target, Card.PLATE)) {
            g.event("armor", target, 1);
            amount--;
        }
        if (amount > 0 && victim.enchantShield > 0) {
            victim.enchantShield = 0;
            g.event("protect", target, 1);
            amount--;
        }
        if (amount == 0) return;
        if (boost) b.rules.bonus = false;
        if (sharp) b.rules.sharpBonus = false;
        if (pierce) b.rules.pierce = false;
        victim.hp -= amount;
        g.event("damage/" + damage.type, target, amount);
        g.gainXp(source, 1);
        if (damage.type == LIGHTNING && is(target, CREEPER)) {
            victim.charge = 2;
            g.event("ignite", target, 2);
        }
        if (damage.type == NORMAL) {
            stack.push("onHit", () -> {
                if (!b.alive[source]) return;
                if (b.config.enableWeather && b.weather == FolioContent.Weather.NIGHT
                        && source == b.active && !b.rules.nightBonus) {
                    b.rules.nightBonus = true;
                    g.event("weatherNight", source, 1);
                    g.draw(source, 1);
                }
                if (far && b.seats[source].has(Card.TRIDENT)) g.draw(source, 1);
                if (is(source, ZOMBIE) && !b.rules.horde) {
                    stack.await(HORDE, source, target, a -> {
                        if (a.kind == Action.Kind.HORDE) {
                            b.rules.horde = true;
                            g.event("horde", source, target);
                            g.draw(source, 1);
                        }
                    });
                }
            });
        }
        if (is(target, WITCH)) {
            stack.push("emergency", () -> {
                if (b.alive[target] && victim.hp > 0 && b.rules.tryPersonalSkill(target, Card.id("emergency"))) {
                    g.event("emergencyHit", target, 1);
                    g.draw(target, 1);
                }
            });
        }
        scheduleRescue(target);
    }

    void lose(int seat, int amount) {
        b.seats[seat].hp -= amount;
        g.event("loss", seat, amount);
    }

    void detonate(int seat, int target, boolean active) {
        Board.Seat s = b.seats[seat];
        int power = s.charge;
        s.spent = true;
        s.charge = 0;
        g.event(active ? "detonate" : "passive", seat, target);
        if (active) {
            lose(seat, s.hp);
            scheduleRescue(seat);
        }
        int amount = active ? (power == 2 ? 5 : 2 + power) : 1 + power;
        hit(seat, target, amount, new Damage(EXPLOSION, true, true), false, false);
    }

    void scheduleRescue(int seat) {
        Board.Seat s = b.seats[seat];
        if (s.hp > 0 || s.dying) return;
        s.dying = true;
        g.event("dying", seat, s.hp);
        stack.push("rescue", () -> {
            if (s.has(Card.TOTEM)) {
                b.discard.add(s.gear.remove(Card.Slot.ARMOR));
                s.hp = 1;
                s.dying = false;
                g.event("totem", seat, 1);
                g.draw(seat, 1);
            } else if (seat != b.active && is(seat, CREEPER) && !s.spent) {
                stack.push("rescueAfterExplosion", () -> rescue(seat, 0));
                stack.await(PASSIVE, seat, seat, a -> {
                    if (a.kind == Action.Kind.DETONATE) detonate(seat, a.target, false);
                });
            } else rescue(seat, 0);
        });
    }

    private void rescue(int victim, int offset) {
        Board.Seat s = b.seats[victim];
        if (offset == 4) {
            if (is(victim, ZOMBIE) && !s.spent) {
                stack.await(REVIVE, victim, victim, a -> {
                    if (a.kind == Action.Kind.PASS) die(victim);
                    else {
                        s.spent = true;
                        clearHand(s);
                        s.hp = 1;
                        s.dying = false;
                        g.event("revive", victim, 1);
                    }
                });
            } else die(victim);
            return;
        }
        int seat = (victim + offset) % 4;
        if (!b.alive[seat]) {
            rescue(victim, offset + 1);
            return;
        }
        stack.await(RESCUE, seat, victim, answer -> {
            if (answer.kind == Action.Kind.PASS) rescue(victim, offset + 1);
            else {
                g.use(answer);
                g.heal(seat, victim, true, true);
                if (s.hp > 0) {
                    s.dying = false;
                    g.event("rescued", victim, seat);
                } else rescue(victim, offset);
            }
        });
    }

    private void clearHand(Board.Seat seat) {
        b.discard.addAll(seat.hand);
        seat.hand.clear();
    }

    private void die(int seat) {
        Board.Seat s = b.seats[seat];
        s.dying = b.alive[seat] = false;
        s.hp = 0;
        s.xp = 0;
        s.enchantShield = 0;
        b.rules.pendingRedstone[seat] = 0;
        b.rules.pendingPierce[seat] = false;
        clearHand(s);
        b.discard.addAll(s.status);
        b.discard.addAll(s.gear.values());
        s.status.clear();
        s.gear.clear();
        g.refreshWeapon();
        g.event("death", seat, b.rules.round);
    }
}
