package io.github.hiroaaaa.ballsports.folios;

import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.Objects;

public final class Card {
    public enum Ore { EMERALD, REDSTONE, LAPIS, AMETHYST }

    public static final FolioId ATTACK = id("attack"), BLOCK = id("block"), APPLE = id("golden_apple");
    public static final FolioId TNT = id("tnt"), MILK = id("milk_bucket");

    public static final FolioId CHEST = id("chest");
    public static final FolioId ROD = id("rod");
    public static final FolioId ENCHANT = id("enchant");
    public static final FolioId PEARL = id("pearl");
    public static final FolioId HEALING = id("healing");
    public static final FolioId HARM = id("harm");
    public static final FolioId WEB = id("web");
    public static final FolioId HUNGER = id("hunger");
    public static final FolioId STORM = id("storm");
    public static final FolioId CROSSBOW = id("crossbow");
    public static final FolioId SWORD = id("sword");
    public static final FolioId TRIDENT = id("trident");
    public static final FolioId PLATE = id("plate");
    public static final FolioId TOTEM = id("totem");
    public static final FolioId HORSE = id("horse");
    public static final FolioId CAMEL = id("camel");

    public enum Slot { WEAPON, ARMOR, MOUNT }

    public Slot slot() {
        if (is(CROSSBOW) || is(SWORD) || is(TRIDENT)) return Slot.WEAPON;
        if (is(PLATE) || is(TOTEM)) return Slot.ARMOR;
        if (is(HORSE) || is(CAMEL)) return Slot.MOUNT;
        return null;
    }

    public boolean is(FolioId id) { return kind.equals(id); }
    public boolean delayed() { return is(WEB) || is(HUNGER) || is(STORM); }

    static FolioId id(String name) { return new FolioId("ballsports", name); }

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
