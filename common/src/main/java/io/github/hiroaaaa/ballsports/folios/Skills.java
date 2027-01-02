package io.github.hiroaaaa.ballsports.folios;

import java.util.List;
import static io.github.hiroaaaa.ballsports.folios.ResolverStack.Window.*;

final class Skills {
    private final FolioMatch g;
    private final Board b;

    Skills(FolioMatch game) {
        g = game;
        b = g.b;
    }

    void play(Action a) {
        int seat = a.seat;
        Board.Seat s = b.seats[seat];
        int target = a.target;
        switch (a.kind) {
            case DETONATE:
                g.combat.detonate(seat, target, true);
                return;
            case CRAFT:
                craft(a);
                return;
            case XP_ENCHANT:
                b.rules.xpEnchanted = true;
                s.xp -= 2;
                g.event("xpEnchant/" + a.option, seat, a.option);
                if (a.option == 1) {
                    b.rules.sharpBonus = true;
                } else if (a.option == 2) {
                    s.enchantShield = 1;
                } else if (a.option == 3) {
                    b.rules.swift = true;
                    g.draw(seat, 1);
                } else {
                    throw new IllegalStateException("Unknown XP enchant option " + a.option);
                }
                return;
            case SUPPLY:
                b.rules.supply = true;
                s.coins -= a.option;
                g.event("supply", seat, a.option);
                if (a.option == 1) g.draw(seat, 1);
                else if (a.option == 2) {
                    if (a.other == 1) g.draw(seat, 2);
                    else g.heal(seat, target, false, false);
                } else {
                    g.draw(seat, 4);
                    g.heal(seat, seat, false, false);
                }
                return;
            default:
                b.rules.skill = true;
        }

        g.event("skill/" + a.kind, seat, target);
        if (a.card >= 0) g.pay(seat, a.card);
        switch (a.kind) {
            case CHARGE:
                s.charge++;
                g.draw(seat, 1);
                break;
            case BLAST:
                s.charge--;
                g.combat.hit(seat, target, 1, new Damage(Damage.Type.EXPLOSION, false, true), false, false);
                break;
            case SONIC:
                b.rules.vibration[target] -= a.option;
                g.combat.hit(seat, target, a.option - 1, new Damage(Damage.Type.SONIC, true, true), false, false);
                break;
            case STEAL:
                s.hand.add(g.randomHand(target));
                break;
            case MOVE:
                Board.Seat from = b.seats[a.option];
                for (Card.Slot slot : Card.Slot.values()) {
                    Card item = from.gear.get(slot);
                    if (item != null && item.instance == a.other) {
                        g.equip(target, from.gear.remove(slot));
                        return;
                    }
                }
                throw new IllegalStateException("Missing equipment");
            case BREW:
            case POISON:
                g.pay(seat, a.other);
                if (a.kind == Action.Kind.BREW) g.heal(seat, target, false, false);
                else g.combat.hit(seat, target, 1, new Damage(Damage.Type.POTION, true, true), false, false);
                break;
            case TRADE:
                trade(seat, target);
                break;
            default: throw new IllegalStateException("Unhandled skill " + a.kind);
        }
    }

    private void trade(int seat, int target) {
        Board.Seat s = b.seats[seat];
        g.stack.await(TRADE, target, seat, response -> {
            if (response.kind == Action.Kind.PASS) {
                s.coins = Math.min(3, s.coins + 1);
            } else {
                // Commit both choices before moving either card. The first choice stays server-only.
                g.stack.await(OFFER, seat, target, offer -> {
                    List<Card> partner = b.seats[target].hand;
                    Card given = FolioMatch.take(s.hand, offer.card);
                    s.hand.add(FolioMatch.take(partner, response.card));
                    partner.add(given);
                    s.coins = Math.min(3, s.coins + 1);
                    g.event("exchange", seat, target);
                });
            }
        });
    }

    private void craft(Action a) {
        b.rules.craft = true;
        Card.Ore ore = g.pay(a.seat, a.card).ore;
        g.pay(a.seat, a.other);
        g.event("craft/" + ore, a.seat, a.target);
        g.gainXp(a.seat, 2);
        switch (ore) {
            case REDSTONE:
                if (a.target == b.active) {
                    if (!b.rules.redstone) b.rules.redstone = true;
                    else b.rules.redstoneExtra++;
                } else {
                    b.rules.pendingRedstone[a.target]++;
                }
                g.draw(a.target, 1);
                break;
            case LAPIS:
                if (a.target == b.active) b.rules.pierce = true;
                else b.rules.pendingPierce[a.target] = true;
                g.draw(a.target, 1);
                break;
            case EMERALD:
                g.draw(a.target, 2);
                break;
            case AMETHYST:
                for (int i = 0; i < 3; i++) {
                    Card c = g.top();
                    if (c == null) break;
                    b.preview.add(c);
                }
                if (!b.preview.isEmpty()) g.stack.await(ARRANGE, a.target, a.target, this::arrange);
                break;
            default: throw new IllegalStateException();
        }
    }

    private void arrange(Action a) {
        b.seats[a.seat].hand.add(FolioMatch.take(b.preview, a.card));
        if (b.preview.isEmpty()) return;
        Card first = FolioMatch.take(b.preview, a.other);
        b.preview.add(0, first);
        // Last list element is the top. Preserve requested draw order on each side.
        for (int i = a.option - 1; i >= 0; i--) b.draw.add(b.preview.get(i));
        for (int i = a.option; i < b.preview.size(); i++) b.draw.add(0, b.preview.get(i));
        b.preview.clear();
    }
}
