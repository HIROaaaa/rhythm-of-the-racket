package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.Objects;

public final class Card {
    public enum Ore { EMERALD, REDSTONE, LAPIS, AMETHYST }

    public static final FolioId ATTACK = id("attack"), BLOCK = id("block"), APPLE = id("golden_apple");
    public static final FolioId TNT = id("tnt"), MILK = id("milk_bucket");

    private static FolioId id(String name) { return new FolioId("ballsports", name); }

    public final int instance;
    public final FolioId kind;
    public final Ore ore;

    public Card(int instance, FolioId kind, Ore ore) {
        if (instance < 0) throw new IllegalArgumentException("Negative instance");
        this.instance = instance;
        this.kind = Objects.requireNonNull(kind);
        this.ore = Objects.requireNonNull(ore);
    }
}
