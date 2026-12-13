package io.github.hiroaaaa.ballsports.card;

import net.minecraft.nbt.NbtCompound;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;

public final class CardRules {
    public enum Rule {
        BASE(5), BOMB_CAP(8), OPEN(1), SOFT_17(1), DOUBLE(1), STACK(1), TWO_DECKS(1),
        BLIND(5), ANTE(1), DARK(1), LIMIT(8);

        final int max;
        Rule(int max) { this.max = max; }
        public boolean toggle() { return max == 1; }
        int minimum() { return toggle() ? 0 : 1; }
    }

    public enum Game {
        DOU_DIZHU(3, 6, BASE, BOMB_CAP, OPEN),
        ELEVEN_POINTS(3, 7, DOUBLE, OPEN),
        BLACKJACK(3, 7, SOFT_17, DOUBLE),
        UNO(2, 8, STACK, TWO_DECKS),
        TEXAS_HOLDEM(2, 8, BLIND, ANTE),
        ZHA_JIN_HUA(2, 8, DARK, LIMIT);

        public final int min, max;
        private final Rule[] options;

        Game(int min, int max, Rule... options) {
            this.min = min;
            this.max = max;
            this.options = options;
        }

        public boolean accepts(int seats) {
            return seats >= min && seats <= max && !(this == DOU_DIZHU && seats == 5);
        }

        public CardLayout layout(int seats) {
            if (!accepts(seats)) throw new IllegalArgumentException("Invalid seat count");
            if (this == BLACKJACK || this == ELEVEN_POINTS) return CardLayout.DEALER;
            return seats <= 4 ? CardLayout.SQUARE : seats <= 6 ? CardLayout.OVAL : CardLayout.PARTY;
        }

        public Rule[] options() { return options.clone(); }
    }

    private final int[][] values = new int[Game.values().length][Rule.values().length];
    private Game game = Game.UNO;
    private int seats = 4;
    private boolean wagering;
    private int multiplier = 1;

    public Game game() { return game; }
    public int seats() { return seats; }
    public CardLayout layout() { return game.layout(seats); }
    public boolean wagering() { return wagering; }
    public int multiplier() { return multiplier; }
    public int value(Rule rule) { return Math.max(rule.minimum(), values[game.ordinal()][rule.ordinal()]); }

    void cycle(int action) {
        if (action == 0) {
            game = Game.values()[(game.ordinal() + 1) % Game.values().length];
            if (!game.accepts(seats)) seats = game.min;
        } else if (action == 1 || action == 2) {
            do {
                seats += action == 1 ? -1 : 1;
                if (seats < game.min) seats = game.max;
                if (seats > game.max) seats = game.min;
            } while (!game.accepts(seats));
        } else if (action >= 3 && action < 3 + game.options.length) {
            Rule r = game.options[action - 3];
            values[game.ordinal()][r.ordinal()] = value(r) == r.max ? r.minimum() : value(r) + 1;
        } else if (action == 6) wagering = !wagering;
        else if (action == 7) multiplier = multiplier == 8 ? 1 : multiplier * 2;
    }

    void write(NbtCompound tag) {
        tag.putString("game", game.name());
        tag.putInt("toSeatCount", seats);
        tag.putString("toPreset", layout().name());
        tag.putBoolean("wagering", wagering);
        tag.putInt("multiplier", multiplier);
        for (Game g : Game.values()) tag.putIntArray(g.name(), values[g.ordinal()].clone());
    }

    void read(NbtCompound tag) {
        try { game = Game.valueOf(tag.getString("game")); }
        catch (IllegalArgumentException invalid) { game = Game.UNO; }
        seats = tag.getInt("toSeatCount");
        if (!game.accepts(seats)) seats = game.min;
        wagering = tag.getBoolean("wagering");
        multiplier = Integer.highestOneBit(Math.max(1, Math.min(8, tag.getInt("multiplier"))));
        for (Game g : Game.values()) {
            int[] data = tag.getIntArray(g.name());
            for (Rule r : g.options) {
                int i = r.ordinal();
                values[g.ordinal()][i] = i < data.length ? Math.max(0, Math.min(r.max, data[i])) : 0;
            }
        }
    }
}
