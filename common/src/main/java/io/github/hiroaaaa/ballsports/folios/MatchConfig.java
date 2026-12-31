package io.github.hiroaaaa.ballsports.folios;

import java.util.*;
import static io.github.hiroaaaa.ballsports.folios.Card.*;

/** Immutable replay input. The ordered deck is captured before shuffling. */
public final class MatchConfig {
    public enum Trait { NONE(4), WARDEN(5), SKELETON(4), ZOMBIE(4), CREEPER(3), GOLEM(4),
        ENDERMAN(3), WITCH(3), VILLAGER(4);

        public final int health;
        Trait(int health) { this.health = health; }
    }

    public final List<Card> deck;
    public final List<Trait> traits;
    private final int uniformHealth;

    public int maxHealth(int seat) {
        return uniformHealth == 0 ? traits.get(seat).health : uniformHealth;
    }

    public static MatchConfig standard(Trait... seats) {
        return standard(false, false, seats);
    }

    public static MatchConfig standard(boolean enableWeather, boolean enableEnchant, Trait... seats) {
        for (Trait trait : seats) if (trait == Trait.NONE) throw new IllegalArgumentException("Missing creature");
        return new MatchConfig(fixedDeck(), 0, Progression.STANDARD, enableWeather, enableEnchant, seats);
    }
    public enum Progression { STANDARD, OVERWORLD_ONLY, END_ONLY }
    public final Progression progression;
    public final boolean enableWeather;
    public final boolean enableEnchant;

    public MatchConfig(List<Card> deck, int maxHealth, Progression progression, Trait... seats) {
        this(deck, maxHealth, progression, false, false, seats);
    }

    public MatchConfig(List<Card> deck, int maxHealth, Progression progression,
                       boolean enableWeather, boolean enableEnchant, Trait... seats) {
        if (deck.size() < 16 || maxHealth < 0 || seats.length != 4) throw new IllegalArgumentException();
        Set<Integer> ids = new HashSet<>();
        for (Card card : deck) {
            if (!ids.add(card.instance)) throw new IllegalArgumentException("Duplicate card " + card.instance);
        }
        for (Trait seat : seats) Objects.requireNonNull(seat);
        this.deck = Collections.unmodifiableList(new ArrayList<>(deck));
        this.traits = Collections.unmodifiableList(Arrays.asList(seats.clone()));
        this.uniformHealth = maxHealth;
        this.progression = Objects.requireNonNull(progression);
        this.enableWeather = enableWeather;
        this.enableEnchant = enableEnchant;
    }

    public static MatchConfig basic() {
        List<Card> deck = new ArrayList<>();
        for (int i = 0; i < 42; i++) {
            deck.add(new Card(i, i < 20 ? ATTACK : i < 34 ? BLOCK : APPLE, Ore.values()[i % 4]));
        }
        return new MatchConfig(deck, 4, Progression.STANDARD, Trait.NONE, Trait.NONE, Trait.NONE, Trait.NONE);
    }

    public static List<Card> fixedDeck() { return FolioContent.DECK; }

    public static List<Card> fixedDeck(List<Card> rows) {
        return FolioContent.validate(rows);
    }
}
