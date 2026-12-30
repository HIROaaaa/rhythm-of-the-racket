package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.*;
import static io.github.hiroaaaa.ballsports.folios.Card.*;

/** Immutable replay input. The ordered deck is captured before shuffling. */
public final class MatchConfig {
    public enum Trait { NONE, WARDEN, SKELETON, ZOMBIE, CREEPER }

    public final List<Card> deck;
    public final List<Trait> traits;
    public final int maxHealth;
    public enum Progression { STANDARD, OVERWORLD_ONLY, END_ONLY }
    public final Progression progression;

    public MatchConfig(List<Card> deck, int maxHealth, Progression progression, Trait... seats) {
        if (deck.size() < 16 || maxHealth < 1 || seats.length != 4) throw new IllegalArgumentException();
        Set<Integer> ids = new HashSet<>();
        for (Card card : deck) {
            if (!ids.add(card.instance)) throw new IllegalArgumentException("Duplicate card " + card.instance);
        }
        for (Trait seat : seats) Objects.requireNonNull(seat);
        this.deck = Collections.unmodifiableList(new ArrayList<>(deck));
        this.traits = Collections.unmodifiableList(Arrays.asList(seats.clone()));
        this.maxHealth = maxHealth;
        this.progression = Objects.requireNonNull(progression);
    }

    public static MatchConfig basic() {
        List<Card> deck = new ArrayList<>();
        for (int i = 0; i < 42; i++) {
            deck.add(new Card(i, i < 20 ? ATTACK : i < 34 ? BLOCK : APPLE, Ore.values()[i % 4]));
        }
        return new MatchConfig(deck, 4, Progression.STANDARD, Trait.NONE, Trait.NONE, Trait.NONE, Trait.NONE);
    }

    /**
     * Boundary for deck.json: ordered array of
     * {"instance":0,"kind":"ballsports:attack","ore":"EMERALD"}.
     * Resolve kind via the card registry before passing the decoded rows here.
     */
    public static List<Card> fixedDeck(List<Card> rows) {
        Set<Integer> ids = new HashSet<>();
        int[] counts = new int[4];
        Map<FolioId, Integer> kinds = new HashMap<>();
        for (Card card : rows) {
            if (!ids.add(card.instance)) throw new IllegalArgumentException("Duplicate card");
            counts[card.ore.ordinal()]++;
            kinds.merge(card.kind, 1, Integer::sum);
        }
        if (!Arrays.equals(counts, new int[]{22, 22, 21, 21})
                || kinds.getOrDefault(ATTACK, 0) != 20 || kinds.getOrDefault(BLOCK, 0) != 14
                || kinds.getOrDefault(APPLE, 0) != 8) throw new IllegalArgumentException("Invalid deck.json");
        return Collections.unmodifiableList(new ArrayList<>(rows));
    }
}
