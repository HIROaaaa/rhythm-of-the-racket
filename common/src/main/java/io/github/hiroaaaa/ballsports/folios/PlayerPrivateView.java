package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.*;

/** Copied public table and exactly one private hand. No reference back to a match or its log. */
public final class PlayerPrivateView {
    public static final class PublicSeat {
        public final int hp, maxHealth, size, team, charge, coins, rage, vibration, distance, played, xp, enchantShield;
        public final int pendingRedstone;
        public final boolean alive, spent, pendingPierce;
        public final MatchConfig.Trait trait;
        public final List<Card> status, gear;

        private PublicSeat(Board board, int viewer, int i) {
            Board.Seat s = board.seats[i];
            hp = s.hp;
            maxHealth = board.config.maxHealth(i);
            size = s.hand.size();
            trait = board.config.traits.get(i);
            team = board.mode.team(i);
            charge = s.charge;
            coins = s.coins;
            rage = s.rage;
            xp = s.xp;
            enchantShield = s.enchantShield;
            played = board.rules.played[i];
            vibration = board.rules.vibration[i];
            pendingRedstone = board.rules.pendingRedstone[i];
            pendingPierce = board.rules.pendingPierce[i];
            alive = board.alive[i];
            spent = s.spent;
            distance = alive && viewer != i && board.alive[viewer] ? board.distance(viewer, i) : 0;
            status = copy(s.status);
            gear = copy(s.gear.values());
        }

        public boolean has(FolioId kind) {
            for (Card c : gear) if (c.is(kind)) return true;
            for (Card c : status) if (c.is(kind)) return true;
            return false;
        }

        public Card equipped(Card.Slot slot) {
            for (Card c : gear) if (c.slot() == slot) return c;
            return null;
        }
    }

    public final int seat, active, round, maxHealth, target, remaining, incoming, counterDepth, counterSeat, subject, cap;
    public final Phase phase;
    public final ResolverStack.Window window;
    public final List<Card> hand, preview;
    public final MatchConfig.Trait trait;
    public final FolioContent.Dimension dimension;
    public final FolioContent.Weather weather;
    public final FolioId effect;
    public final boolean skill, supply, crafted, enchanted, pearl, pierce, bonus;
    public final boolean weatherEnabled, xpEnchantEnabled, xpEnchanted, sharpBonus, swift, nightBonus;
    private final PublicSeat[] table = new PublicSeat[4];

    private static List<Card> copy(Collection<Card> cards) {
        return Collections.unmodifiableList(new ArrayList<>(cards));
    }

    PlayerPrivateView(int seat, Phase phase, Board board, ResolverStack stack) {
        this.seat = seat;
        active = board.active;
        this.phase = phase;
        hand = copy(board.seats[seat].hand);
        window = stack.seat() == seat ? stack.window() : null;
        target = window == null ? -1 : stack.target();
        preview = window == ResolverStack.Window.ARRANGE ? copy(board.preview) : Collections.emptyList();
        trait = board.config.traits.get(seat);
        maxHealth = board.config.maxHealth(seat);
        dimension = board.dimension;
        weather = board.weather;
        weatherEnabled = board.config.enableWeather;
        xpEnchantEnabled = board.config.enableEnchant;
        effect = board.effect;
        incoming = board.incoming;
        subject = board.subject;
        counterDepth = board.counterDepth;
        counterSeat = board.counterSeat;
        TurnRules r = board.rules;
        round = r.round;
        cap = r.cap();
        remaining = Math.max(0, cap - r.used);
        skill = r.skill;
        supply = r.supply;
        crafted = r.craft;
        enchanted = r.enchanted;
        pearl = r.pearl;
        pierce = r.pierce;
        bonus = r.bonus;
        xpEnchanted = r.xpEnchanted;
        sharpBonus = r.sharpBonus;
        swift = r.swift;
        nightBonus = r.nightBonus;
        for (int i = 0; i < 4; i++) table[i] = new PublicSeat(board, seat, i);
    }

    public PublicSeat at(int i) { return table[i]; }
    public int hp(int i) { return at(i).hp; }
    public int handSize(int i) { return at(i).size; }
    public int vibration(int i) { return at(i).vibration; }
    public boolean alive(int i) { return at(i).alive; }
    public boolean ally(int i) { return at(seat).team == at(i).team; }
    public List<Action> legal() { return new LegalActions(this).list(); }
}
