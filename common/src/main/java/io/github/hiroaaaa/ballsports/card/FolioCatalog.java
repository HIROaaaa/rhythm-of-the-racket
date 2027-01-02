package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.LinkedHashMap;
import java.util.Map;

/** Vanilla texture stems and categories shared by the deck, codex and resource tests. */
public final class FolioCatalog {
    public static final String CLOCK = "item/clock_00";
    public static final String EYES = "entity/enderman/enderman_eyes";
    public static final String LIQUID = "item/potion_overlay";
    public static final String DIMENSION = "item/ender_eye";
    public static final String CRAFTING_TABLE = "block/crafting_table_top";
    private static final Map<FolioId, String> ART = new LinkedHashMap<>();
    static {
        ART.put(Card.ATTACK, "item/iron_sword");
        ART.put(Card.BLOCK, "entity/shield_base_nopattern");
        ART.put(Card.APPLE, "item/golden_apple");
        ART.put(Card.TNT, "block/tnt_side");
        ART.put(Card.MILK, "item/milk_bucket");
        ART.put(Card.CHEST, "entity/chest/normal");
        ART.put(Card.ROD, "item/fishing_rod");
        ART.put(Card.ENCHANT, "block/enchanting_table_top");
        ART.put(Card.PEARL, "item/ender_pearl");
        ART.put(Card.HEALING, "item/potion");
        ART.put(Card.HARM, "item/potion");
        ART.put(Card.HUNGER, "item/potion");
        ART.put(Card.WEB, "block/cobweb");
        ART.put(Card.STORM, "block/lightning_rod");
        ART.put(Card.CROSSBOW, "item/crossbow_standby");
        ART.put(Card.SWORD, "item/diamond_sword");
        ART.put(Card.TRIDENT, "item/trident");
        ART.put(Card.PLATE, "item/diamond_chestplate");
        ART.put(Card.TOTEM, "item/totem_of_undying");
        ART.put(Card.HORSE, "entity/horse/horse_chestnut");
        ART.put(Card.CAMEL, "entity/camel/camel");
    }

    private FolioCatalog() {}

    public static String art(FolioId kind) { return ART.get(kind); }

    public static String category(FolioId kind) {
        if (Card.ATTACK.equals(kind) || Card.BLOCK.equals(kind) || Card.APPLE.equals(kind)) return "basic";
        if (Card.WEB.equals(kind) || Card.HUNGER.equals(kind) || Card.STORM.equals(kind)) return "status";
        if (Card.CROSSBOW.equals(kind) || Card.SWORD.equals(kind) || Card.TRIDENT.equals(kind)
                || Card.PLATE.equals(kind) || Card.TOTEM.equals(kind)
                || Card.HORSE.equals(kind) || Card.CAMEL.equals(kind)) return "gear";
        return "item";
    }

    public static String ore(Card.Ore ore) {
        switch (ore) {
            case EMERALD: return "item/emerald";
            case LAPIS: return "item/lapis_lazuli";
            case AMETHYST: return "item/amethyst_shard";
            case REDSTONE: return "item/redstone";
            default: throw new IllegalArgumentException();
        }
    }

    public static String portrait(MatchConfig.Trait trait) {
        switch (trait) {
            case GOLEM: return "entity/iron_golem/iron_golem";
            case WITCH: return "entity/witch";
            default:
                String name = trait.name().toLowerCase(java.util.Locale.ROOT);
                return "entity/" + name + "/" + name;
        }
    }
}
