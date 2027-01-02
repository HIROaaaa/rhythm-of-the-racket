package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.*;
import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import io.github.hiroaaaa.ballsports.folios.ai.FolioAiActionFilter;
import static io.github.hiroaaaa.ballsports.folios.Card.*;
import static io.github.hiroaaaa.ballsports.folios.MatchConfig.Trait.*;

/** Deterministic one-decision policy. No seed, match state, log or hidden-zone access. */
public final class BasicAi {
    private final PlayerPrivateView v;
    private final PlayerPrivateView.PublicSeat self;
    private final Map<Integer, Card> visible = new HashMap<>();
    private int attacks, enemies, friends, blocks;

    private BasicAi(PlayerPrivateView v) {
        this.v = v;
        self = v.at(v.seat);
        for (Card c : v.hand) {
            visible.put(c.instance, c);
            if (c.is(ATTACK)) attacks++;
            if (c.is(BLOCK)) blocks++;
        }
        for (Card c : v.preview) visible.put(c.instance, c);
        for (int i = 0; i < 4; i++) {
            if (!v.alive(i)) continue;
            if (v.ally(i)) friends++;
            else enemies++;
            for (Card c : v.at(i).gear) visible.put(c.instance, c);
            for (Card c : v.at(i).status) visible.put(c.instance, c);
        }
    }

    public static Action choose(PlayerPrivateView view) {
        return choose(view, AiDifficulty.NORMAL, 0);
    }

    public static Action choose(PlayerPrivateView view, AiDifficulty difficulty, int noise) {
        BasicAi ai = new BasicAi(view);
        Action best = null;
        int highest = Integer.MIN_VALUE;
        for (Action move : FolioAiActionFilter.filter(view, view.legal())) {
            int score = ai.score(move);
            if (difficulty == AiDifficulty.EASY) {
                noise = noise * 1664525 + 1013904223;
                score = ai.simple(move, score, noise >>> 27);
            } else if (difficulty == AiDifficulty.HARD) score = ai.coordinate(move, score);
            if (score > highest) {
                highest = score;
                best = move;
            }
        }
        if (best == null) throw new IllegalStateException("No action");
        return best;
    }

    private int simple(Action a, int score, int jitter) {
        // Keep basic defense and ally safety, but don't plan combinations or optimize payments.
        if (a.kind == Action.Kind.PASS) return 0;
        if (v.window == ResolverStack.Window.BLOCK || v.window == ResolverStack.Window.RESCUE) return score;
        if (a.kind == Action.Kind.DISCARD || a.kind == Action.Kind.OFFER || a.kind == Action.Kind.ARRANGE) {
            return score / 4 + jitter;
        }
        if (score < 0) return -1;
        if (a.kind != Action.Kind.PLAY) return score / 5 + jitter - 30;
        return score / 2 + jitter - 18;
    }

    private int coordinate(Action a, int score) {
        int t = a.target;
        Card card = visible.get(a.card);
        if (a.kind == Action.Kind.GUARD) {
            if (!v.ally(t) || v.at(t).has(TOTEM)) return -1;
            boolean critical = v.hp(t) <= v.incoming;
            boolean safe = self.hp > v.incoming || self.has(TOTEM)
                    || v.hand.stream().anyMatch(c -> c.is(APPLE));
            if (!safe && (!critical || (v.at(t).trait == ZOMBIE && !v.at(t).spent))) return -1;
            return critical || self.hp > v.hp(t) || self.hp == self.maxHealth ? 50 : -1;
        }
        if (a.kind == Action.Kind.ARRANGE) {
            int next = (v.active + 1) % 4;
            while (!v.alive(next)) next = (next + 1) % 4;
            boolean myDraw = v.seat == v.active && v.hand.stream().anyMatch(c -> c.is(CHEST) || c.is(PEARL));
            int sign = myDraw || v.ally(next) ? 1 : -1;
            int rating = value(card) * 20;
            if (a.option > 0) rating += sign * (value(visible.get(a.other)) - 7) * 2;
            if (a.option > 1) {
                for (Card c : v.preview) {
                    if (c.instance != a.card && c.instance != a.other) rating += sign * (value(c) - 7);
                }
            }
            return rating;
        }
        if (v.window != ResolverStack.Window.PLAY) return score;
        if (v.trait == CREEPER && !self.spent) {
            boolean safe = self.has(TOTEM) || v.hand.stream().anyMatch(x -> x.is(APPLE));
            if (a.kind == Action.Kind.CHARGE) return (self.charge == 1 ? 65 : 42) - value(card);
            if (a.kind == Action.Kind.BLAST && self.hp > 1 && v.hp(t) > 1) return -1;
            if (a.kind == Action.Kind.PLAY && card.is(PEARL) && self.charge == 2 && !v.pearl) return 70;
            if (a.kind == Action.Kind.DETONATE && !v.ally(t) && self.charge == 2 && !v.at(t).has(TOTEM)
                    && (friends > 1 || safe)) return (safe ? 58 : 42) + v.hp(t);
        }
        if (a.kind == Action.Kind.PLAY && self.played == 2 && self.vibration < 3) {
            for (int i = 0; i < 4; i++) {
                if (!v.ally(i) && v.alive(i) && v.at(i).trait == WARDEN) {
                    if (card.is(PEARL) || card.is(ENCHANT)) {
                        if (attacks == 0 || v.remaining == 0) return -1;
                    }
                    return score - (self.vibration == 1 ? 12 : 5);
                }
            }
        }
        if (a.kind == Action.Kind.PLAY && t >= 0 && !v.ally(t)
                && (card.is(ATTACK) || card.is(HARM))) {
            int expectedDmg = 1 + (v.bonus ? 1 : 0) + (v.sharpBonus ? 1 : 0)
                    + (card.is(ATTACK) && v.weatherEnabled && v.weather == FolioContent.Weather.THUNDER && self.has(TRIDENT) ? 1 : 0);
            return score + (v.hp(t) <= expectedDmg ? 20 : 0) - v.handSize(t);
        }
        return score;
    }

    private int value(Card c) {
        if (c == null) return 0;
        if (c.is(APPLE)) return 14;
        if (c.is(BLOCK)) return blocks > 1 ? 5 : 10;
        if (c.is(ATTACK)) return attacks > v.remaining ? 4 : 8;
        if (c.is(TOTEM)) return 14;
        if (c.is(MILK)) return 8;
        if (c.is(STORM)) return 1;
        if (c.is(PEARL) || c.is(ENCHANT)) return 4;
        if (c.slot() != null && self.equipped(c.slot()) != null) return 3;
        if (c.is(TNT)) return friends >= enemies ? 4 : 9;
        return 9;
    }

    private int focus(int i) {
        return (v.hp(i) == 1 ? 16 : 0) + 8 - v.hp(i) - Math.min(4, v.handSize(i))
                - (v.at(i).has(TOTEM) ? 4 : 0);
    }

    private int heal(int i) {
        if (!v.ally(i)) return -100;
        int missing = v.at(i).maxHealth - v.hp(i);
        if (v.dimension.convertsHealing() || missing == 0) return 0;
        return 25 + missing * 4 + (v.hp(i) == 1 ? 20 : 0);
    }

    private boolean hasTradeTarget() {
        for (int i = 0; i < 4; i++) {
            if (i != v.seat && v.alive(i) && v.handSize(i) > 0) return true;
        }
        return false;
    }

    private int score(Action a) {
        int t = a.target;
        boolean friend = t >= 0 && v.ally(t);
        Card c = visible.get(a.card);
        int cost = value(c);
        switch (a.kind) {
            case PASS: return 0;
            case DISCARD: return -cost;
            case OFFER: return v.window == ResolverStack.Window.TRADE && !friend ? -1 : 20 - cost;
            case PLAY: return card(a, c);
            case REVIVE:
            case HORDE: return 40;
            case TELEPORT:
                if (v.ally(v.active) && (v.effect.equals(HEALING) || v.effect.equals(MILK)
                        || (v.effect.equals(ROD) && !self.status.isEmpty()))) return -1;
                if (v.effect.equals(ATTACK) && blocks > 0) return -1;
                return 16 - cost;
            case GUARD:
                if (!friend || v.at(t).has(TOTEM)) return -1;
                return self.hp > v.incoming || self.has(TOTEM) || v.hp(t) <= v.incoming ? 20 : -1;
            case PUNCH: return friend ? -1 : 18 - cost;
            case CHARGE: return 26 - cost;
            case BLAST:
                return friend || (self.charge == 1 && v.hp(t) > 1 && self.hp > 1) ? -1 : 24 + focus(t);
            case DETONATE:
                if (friend) return -1;
                if (v.window == ResolverStack.Window.PASSIVE) return 40 + focus(t);
                int dmg = self.charge == 2 ? 5 : 2 + self.charge;
                boolean safe = self.has(TOTEM) || v.hand.stream().anyMatch(x -> x.is(APPLE));
                if (v.at(t).has(TOTEM) || v.hp(t) > dmg || (!safe && friends == 1 && enemies > 1)) return -1;
                return safe || self.hp == 1 || (friends > 1 && enemies == 1)
                        || (friends > 1 && self.charge == 2) ? (safe ? 34 : 16) + focus(t) : -1;
            case SONIC: return friend ? -1 : (a.option == 3 ? 42 : 13 - cost) + focus(t);
            case MOVE:
                if (v.ally(a.option) || !friend) return -1;
                return 36 + value(visible.get(a.other)) - cost;
            case STEAL: return friend ? -1 : 19 + focus(t) - cost;
            case BREW: return heal(t) - cost - value(visible.get(a.other));
            case POISON: return friend ? -1 : 25 + focus(t) - cost - value(visible.get(a.other));
            case TRADE: return friend ? 24 : (self.coins < 3 ? 18 : -1);
            case SUPPLY:
                if (a.option == 3) return 54 + (self.hp < self.maxHealth && !v.dimension.convertsHealing() ? 12 : 0);
                boolean canTrade = !v.skill && !v.hand.isEmpty() && hasTradeTarget();
                if (a.option == 2) {
                    if (a.other == 1) {
                        if (canTrade && self.coins == 2) return -1;
                        return self.size <= 2 || friends == 1 ? 26 - self.size * 3 : -1;
                    }
                    int h = heal(t);
                    if (h <= 0 || (canTrade && self.coins == 2)) return -1;
                    return v.hp(t) <= 2 ? h : -1;
                }
                if (canTrade) return -1;
                return self.size <= 1 || (friends == 1 && self.size <= 2) ? 10 : -1;
            case CRAFT: {
                if (!friend) return -1;
                int payment = cost + value(visible.get(a.other));
                int left = attacks - (c.is(ATTACK) ? 1 : 0) - (visible.get(a.other).is(ATTACK) ? 1 : 0);
                boolean selfTarget = t == v.seat;
                switch (c.ore) {
                    case EMERALD:
                        return 24 - payment - v.handSize(t) + (selfTarget ? 4 : 0);
                    case REDSTONE:
                        if (selfTarget) {
                            if (left > v.remaining) return 34 - payment;
                            return (v.remaining == 0 ? 16 : 13) - payment;
                        }
                        return 17 - payment - v.handSize(t);
                    case LAPIS:
                        if (selfTarget) {
                            for (int i = 0; i < 4; i++) {
                                if (!v.ally(i) && v.at(i).has(PLATE) && !self.has(SWORD)
                                        && v.remaining > 0 && left > 0) return 42 - payment;
                            }
                            return 13 - payment;
                        }
                        if (!v.at(t).has(SWORD)) {
                            for (int i = 0; i < 4; i++) {
                                if (!v.ally(i) && v.alive(i) && v.at(i).has(PLATE)) {
                                    return 24 - payment - v.handSize(t);
                                }
                            }
                        }
                        return 14 - payment - v.handSize(t);
                    case AMETHYST:
                        return (selfTarget ? 16 : 15 - v.handSize(t)) - payment;
                    default: throw new IllegalStateException();
                }
            }
            case XP_ENCHANT:
                if (a.option == 1) {
                    boolean hasOffense = (attacks > 0 && v.remaining > 0)
                            || v.hand.stream().anyMatch(x -> x.is(HARM) || x.is(TNT));
                    return hasOffense ? 42 : 4;
                }
                if (a.option == 2) {
                    return self.enchantShield > 0 ? -1 : (self.hp <= 2 ? 52 : 34);
                }
                if (a.option == 3) {
                    return (attacks > v.remaining || self.size <= 3) ? 46 : 30;
                }
                return -1;
            case ARRANGE:
                int next = (v.active + 1) % 4;
                while (!v.alive(next)) next = (next + 1) % 4;
                int priority = v.ally(next) || (v.seat == v.active && v.hand.stream().anyMatch(x -> x.is(CHEST))) ? 1 : -1;
                return 100 * cost + (a.option == 0 ? 0 : priority * (value(visible.get(a.other)) - 7) + a.option);
            default: throw new IllegalStateException("Unscored action " + a);
        }
    }

    private int counter() {
        FolioId effect = v.effect;
        boolean harmful;
        if (effect.equals(TNT)) {
            harmful = !v.ally(v.active) && (self.hp <= 2 || blocks == 0);
        } else if (effect.equals(HEALING)) {
            int beneficiary = (v.subject >= 0 && v.subject < 4) ? v.subject : v.active;
            harmful = !v.ally(beneficiary);
        } else if (effect.equals(CHEST) || effect.equals(ENCHANT)
                || effect.equals(PEARL) || effect.equals(MILK) || effect.equals(ROD)) {
            harmful = !v.ally(v.active);
        } else harmful = v.ally(v.subject);
        if (v.counterDepth % 2 == 1) harmful = !harmful;
        if (v.counterDepth == 0 && (effect.equals(PEARL) || effect.equals(ENCHANT))) return -1;
        return harmful ? 10 : -1;
    }

    private int card(Action a, Card c) {
        int t = a.target;
        if (v.window == ResolverStack.Window.MILK) return counter();
        if (v.window == ResolverStack.Window.BLOCK) return 30;
        if (v.window == ResolverStack.Window.RESCUE) return v.ally(t) ? 40 : -1;
        if (c.slot() != null) {
            Card old = self.equipped(c.slot());
            if (old == null) return 50;
            if (old.kind.equals(c.kind)) return -1;
            if (c.is(TOTEM)) return 55;
            if (c.is(CROSSBOW) && attacks > v.remaining && v.remaining <= 1) return 40;
            if (c.is(TRIDENT) && v.weatherEnabled && v.weather == FolioContent.Weather.THUNDER) return 54;
            if (c.is(TRIDENT) && !old.is(CROSSBOW) && v.trait != SKELETON) return 35;
            return -1;
        }
        if (c.is(CHEST)) return 55;
        if (c.is(PEARL)) return v.pearl ? 4 : 34;
        if (c.is(ENCHANT)) return 52;
        if (c.is(STORM)) {
            int next = (v.seat + 1) % 4;
            while (!v.alive(next)) next = (next + 1) % 4;
            int stormBonus = v.weatherEnabled && v.weather == FolioContent.Weather.THUNDER ? 10 : 0;
            return !v.ally(next) && (self.hp > 3 || self.has(TOTEM) || (self.trait == ZOMBIE && !self.spent))
                    ? 12 + stormBonus : -1;
        }
        if (c.is(TNT)) {
            int score = 12;
            for (int i = 0; i < 4; i++) {
                if (!v.alive(i) || i == v.seat) continue;
                score += (v.ally(i) ? -1 : 1) * (5 + focus(i));
            }
            return score;
        }
        if (c.is(HEALING) || c.is(APPLE)) {
            if (!v.ally(t)) return -1;
            if (c.is(APPLE) && v.dimension.convertsHealing()) return -1;
            return Math.max(heal(t), t == v.seat ? 8 : 1);
        }
        if (c.is(MILK)) {
            if (a.other >= 0) {
                Card st = visible.get(a.other);
                int stormUrgency = st != null && st.is(STORM) && v.weatherEnabled
                        && v.weather == FolioContent.Weather.THUNDER ? 10 : 0;
                return v.ally(t) ? 16 + stormUrgency : -1;
            }
            return a.option == 2 ? (v.ally(t) && v.vibration(t) >= 2 ? 8 : -1)
                    : (!v.ally(t) ? 9 : -1);
        }
        if (c.is(ROD)) {
            Card item = visible.get(a.other);
            if (item != null && item.delayed()) {
                int stormUrgency = item.is(STORM) && v.weatherEnabled
                        && v.weather == FolioContent.Weather.THUNDER ? 8 : 0;
                return v.ally(t) ? 18 + stormUrgency : -1;
            }
            return v.ally(t) ? -1 : 26 + (item == null ? 0 : value(item)) + (v.at(t).distance == 1 ? 5 : 0);
        }
        if (v.ally(t)) return -1;
        if (c.is(WEB) || c.is(HUNGER)) return 15 + Math.min(5, v.handSize(t));
        if (c.is(HARM)) return 29 + focus(t);
        int weatherBonus = 0;
        if (v.weatherEnabled && v.weather == FolioContent.Weather.NIGHT && !v.nightBonus) weatherBonus += 6;
        if (v.weatherEnabled && v.weather == FolioContent.Weather.THUNDER && self.has(TRIDENT)) weatherBonus += 10;
        int shieldPenalty = v.at(t).enchantShield > 0 ? 4 : 0;
        return 23 + focus(t) + weatherBonus - shieldPenalty
                - (v.at(t).has(PLATE) && !v.pierce && !self.has(SWORD) ? 6 : 0);
    }
}
