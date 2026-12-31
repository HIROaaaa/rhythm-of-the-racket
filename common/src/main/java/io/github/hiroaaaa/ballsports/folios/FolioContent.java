package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import static io.github.hiroaaaa.ballsports.folios.Card.*;

public final class FolioContent {
    public enum Dimension {
        OVERWORLD, NETHER, END;
        public boolean convertsHealing() { return this != OVERWORLD; }
    }

    public enum Weather {
        CLEAR, NIGHT, THUNDER
    }

    public static final FolioRegistries<MatchConfig.Trait, FolioId, Action.Kind, Dimension, GameMode>
            REGISTRY = new FolioRegistries<>();
    private static final Map<FolioId, Integer> COPIES = new LinkedHashMap<>();
    static {
        COPIES.put(ATTACK, 20);
        COPIES.put(BLOCK, 14);
        COPIES.put(APPLE, 8);
        COPIES.put(MILK, 5);
        COPIES.put(CHEST, 4);
        COPIES.put(ROD, 4);
        COPIES.put(TNT, 4);
        COPIES.put(ENCHANT, 3);
        COPIES.put(PEARL, 3);
        COPIES.put(HEALING, 2);
        COPIES.put(HARM, 2);
        COPIES.put(WEB, 2);
        COPIES.put(HUNGER, 2);
        COPIES.put(STORM, 1);
        COPIES.put(CROSSBOW, 2);
        COPIES.put(SWORD, 2);
        COPIES.put(TRIDENT, 2);
        COPIES.put(PLATE, 3);
        COPIES.put(TOTEM, 1);
        COPIES.put(HORSE, 1);
        COPIES.put(CAMEL, 1);
        for (FolioId id : COPIES.keySet()) REGISTRY.cards.register(id, id);
        for (MatchConfig.Trait t : MatchConfig.Trait.values()) {
            if (t != MatchConfig.Trait.NONE) REGISTRY.creatures.register(key(t), t);
        }
        for (Dimension d : Dimension.values()) REGISTRY.dimensions.register(key(d), d);
        for (Action.Kind k : Action.Kind.values()) {
            if (k != Action.Kind.PLAY && k != Action.Kind.PASS && k != Action.Kind.DISCARD) {
                REGISTRY.skills.register(key(k), k);
            }
        }
        REGISTRY.modes.register(id("pairs"), GameMode.PAIRS);
    }

    private static FolioId key(Enum<?> e) { return id(e.name().toLowerCase(Locale.ROOT)); }

    // Strict ordered row schema. No runtime ore assignment or platform JSON dependency.
    private static final Pattern ROW = Pattern.compile(
            "\\{\\s*\"instance\"\\s*:\\s*(0|[1-9][0-9]*)\\s*,\\s*\"kind\"\\s*:\\s*\"ballsports:([a-z_]+)\""
            + "\\s*,\\s*\"ore\"\\s*:\\s*\"([A-Z]+)\"\\s*\\}");
    static final List<Card> DECK = load();

    private static List<Card> load() {
        InputStream stream = FolioContent.class.getResourceAsStream("deck.json");
        try (Scanner scanner = new Scanner(Objects.requireNonNull(stream), StandardCharsets.UTF_8.name())) {
            String json = scanner.useDelimiter("\\A").next().trim();
            if (!json.startsWith("[") || !json.endsWith("]")) throw new IllegalArgumentException("deck.json");
            List<Card> cards = new ArrayList<>();
            for (String row : json.substring(1, json.length() - 1).split("(?<=\\})\\s*,", -1)) {
                Matcher m = ROW.matcher(row.trim());
                if (!m.matches()) throw new IllegalArgumentException(row);
                cards.add(new Card(Integer.parseInt(m.group(1)), REGISTRY.cards.require(id(m.group(2))),
                        Ore.valueOf(m.group(3))));
            }
            return validate(cards);
        }
    }

    static List<Card> validate(List<Card> cards) {
        Set<Integer> ids = new HashSet<>();
        int[] ores = new int[4];
        Map<FolioId, Integer> counts = new HashMap<>();
        Map<FolioId, int[]> basic = new HashMap<>();
        for (Card c : cards) {
            if (!ids.add(c.instance)) throw new IllegalArgumentException("Duplicate card");
            counts.merge(c.kind, 1, Integer::sum);
            ores[c.ore.ordinal()]++;
            if (c.is(ATTACK) || c.is(BLOCK) || c.is(APPLE)) {
                basic.computeIfAbsent(c.kind, k -> new int[4])[c.ore.ordinal()]++;
            }
        }
        if (!counts.equals(COPIES) || !Arrays.equals(ores, new int[]{22,22,21,21})) {
            throw new IllegalArgumentException("Wrong card or ore totals");
        }
        for (int[] histogram : basic.values()) {
            Arrays.sort(histogram);
            if (histogram[3] - histogram[0] > 1) throw new IllegalArgumentException("Skewed ores");
        }
        return Collections.unmodifiableList(new ArrayList<>(cards));
    }

    private FolioContent() {}
}
