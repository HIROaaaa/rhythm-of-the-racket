package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import net.minecraft.nbt.NbtCompound;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;

public final class CardRules {
    public enum MaidPlaySpeed {
        VERY_SLOW(80,110), SLOW(55,80), NORMAL(42,62), FAST(24,38), TURBO(10,18);

        public final int min,max;
        MaidPlaySpeed(int min,int max) { this.min=min; this.max=max; }
        int delay(java.util.Random rng) { return min+rng.nextInt(max-min+1); }
    }

    public static final int SPEED=102, SOUNDS=103, SORT=104, SPECTATORS=105, VOICES=109;
    private boolean spectators;
    public boolean spectators() { return spectators; }
    private MaidPlaySpeed speed=MaidPlaySpeed.NORMAL;
    private MaidPingPongDifficulty maidDifficulty=MaidPingPongDifficulty.NORMAL;
    private boolean sounds=true;
    private boolean voices=true;

    public MaidPlaySpeed speed() { return speed; }
    public MaidPingPongDifficulty maidDifficulty() { return maidDifficulty; }
    public int maidTier() { return maidDifficulty.id; }
    public boolean selectMaidDifficulty(MaidPingPongDifficulty target) {
        if (target == null || target == maidDifficulty) return false;
        maidDifficulty = target;
        return true;
    }
    public boolean selectMaidDifficulty(int id) {
        return selectMaidDifficulty(MaidPingPongDifficulty.byId(id));
    }
    public boolean sounds() { return sounds; }
    public boolean voices() { return voices; }
    int soundRadius(long elapsed) {
        return sounds && elapsed>=3?14:0;
    }

    public enum Rule {
        BASE(5), BOMB_CAP(8), OPEN(1), SOFT_17(1), DOUBLE(1), STACK(1), TWO_DECKS(1),
        BLIND(5), ANTE(1), DARK(1), LIMIT(8), PARTNERS(1), INSURANCE(1), MANUAL(1),
        DEALER_TIES(1), THRESHOLD(10), BEAT_TRIPS(1), ROUNDS(12), FIVE(1),
        JUMP_IN(1), DRAW_PLAY(1), BLUFF_FOUR(1);

        final int max;
        Rule(int max) { this.max = max; }
        public boolean toggle() { return max == 1; }
        int minimum() { return toggle() ? 0 : 1; }
    }

    public enum Game {
        DOU_DIZHU(3, 6, BASE, BOMB_CAP, OPEN, PARTNERS),
        ELEVEN_POINTS(3, 7, DOUBLE, FIVE, MANUAL, THRESHOLD, DEALER_TIES),
        BLACKJACK(3, 7, SOFT_17, DOUBLE, INSURANCE),
        UNO(2, 8, STACK, TWO_DECKS, JUMP_IN, DRAW_PLAY, BLUFF_FOUR),
        TEXAS_HOLDEM(2, 8, BLIND, ANTE),
        ZHA_JIN_HUA(2, 8, DARK, LIMIT, BEAT_TRIPS, ROUNDS),
        AEROPLANE(2,4), MONOPOLY(2,4), STARLIGHT(2,4), SPIRIT_FOLIOS(4,4);

        public boolean board() { return this==AEROPLANE || this==MONOPOLY || this==STARLIGHT || this==SPIRIT_FOLIOS; }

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

    public CardRules() {
        values[Game.DOU_DIZHU.ordinal()][Rule.BOMB_CAP.ordinal()] = 8;
        values[Game.ELEVEN_POINTS.ordinal()][Rule.THRESHOLD.ordinal()] = 8;
        values[Game.ELEVEN_POINTS.ordinal()][Rule.FIVE.ordinal()] = 1;
        values[Game.ZHA_JIN_HUA.ordinal()][Rule.ROUNDS.ordinal()] = 8;
        values[Game.ZHA_JIN_HUA.ordinal()][Rule.LIMIT.ordinal()] = 8;
        values[Game.UNO.ordinal()][Rule.JUMP_IN.ordinal()] = 1;
        values[Game.UNO.ordinal()][Rule.DRAW_PLAY.ordinal()] = 1;
        values[Game.UNO.ordinal()][Rule.BLUFF_FOUR.ordinal()] = 1;
    }

    public Game game() { return game; }
    public int seats() { return seats; }
    public CardLayout layout() { return game.layout(seats); }
    public boolean wagering() { return wagering; }
    public int multiplier() { return multiplier; }
    public int value(Rule rule) { return Math.max(rule.minimum(), values[game.ordinal()][rule.ordinal()]); }

    public static int clampSeats(Game target, int seats) {
        if (target.accepts(seats)) return seats;
        if (seats < target.min) return target.min;
        if (seats > target.max) return target.max;
        return 4;
    }

    public boolean canChangeGame(boolean playing) { return !playing; }
    public boolean canSwitch(boolean playing,boolean locked) { return canChangeGame(playing) && !locked; }

    boolean selectGame(Game target) {
        int clamped = clampSeats(target, seats);
        if (target == game && clamped == seats) return false;
        game = target;
        seats = clamped;
        return true;
    }

    void resize(int count) {
        if (!game.accepts(count)) throw new IllegalArgumentException("Invalid table size");
        seats=count;
    }

    void cycle(int action) {
        if (action==SPECTATORS) spectators=!spectators;
        else if (action==SPEED) speed=MaidPlaySpeed.values()[(speed.ordinal()+1)%MaidPlaySpeed.values().length];
        else if (action==SOUNDS) sounds=!sounds;
        else if (action==VOICES) voices=!voices;
        else if (action == 0) {
            game = Game.values()[(game.ordinal() + 1) % Game.values().length];
            if (!game.accepts(seats)) seats = game.min;
        } else if (action == 1 || action == 2) {
            do {
                seats += action == 1 ? -1 : 1;
                if (seats < game.min) seats = game.max;
                if (seats > game.max) seats = game.min;
            } while (!game.accepts(seats));
        } else if ((action >= 3 && action < 6 || action >= 20 && action <= 22)
                && (action < 6 ? action : action - 14) < 3 + game.options.length) {
            if (action >= 20) action -= 14;
            Rule r = game.options[action - 3];
            values[game.ordinal()][r.ordinal()] = value(r) == r.max ? r.minimum() : value(r) + 1;
        } else if (action == 6) wagering = !wagering;
        else if (action == 7) multiplier = multiplier == 8 ? 1 : multiplier * 2;
    }

    void write(NbtCompound tag) {
        tag.putString("maidPlaySpeed",speed.name());
        tag.putString("maidDifficulty",maidDifficulty.name());
        tag.putBoolean("spectatorView",spectators);
        tag.putBoolean("cardSounds",sounds);
        tag.putBoolean("cardVoices",voices);
        tag.putString("game", game.name());
        tag.putInt("toSeatCount", seats);
        tag.putString("toPreset", layout().name());
        tag.putBoolean("wagering", wagering);
        tag.putInt("multiplier", multiplier);
        for (Game g : Game.values()) tag.putIntArray(g.name(), values[g.ordinal()].clone());
    }

    void read(NbtCompound tag) {
        try { speed=MaidPlaySpeed.valueOf(tag.getString("maidPlaySpeed")); }
        catch (IllegalArgumentException invalid) { speed=MaidPlaySpeed.NORMAL; }
        try { maidDifficulty=MaidPingPongDifficulty.valueOf(tag.getString("maidDifficulty")); }
        catch (IllegalArgumentException invalid) { maidDifficulty=MaidPingPongDifficulty.NORMAL; }
        spectators=tag.getBoolean("spectatorView");
        sounds=!tag.contains("cardSounds") || tag.getBoolean("cardSounds");
        voices=!tag.contains("cardVoices") || tag.getBoolean("cardVoices");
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
                values[g.ordinal()][i] = i < data.length ? Math.max(0, Math.min(r.max, data[i])) : values[g.ordinal()][i];
            }
        }
    }
}
