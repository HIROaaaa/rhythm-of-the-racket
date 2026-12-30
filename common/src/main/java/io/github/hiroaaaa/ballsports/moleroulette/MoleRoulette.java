package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.sound.BlockSoundGroup;

/**
 * Self-contained registration bootstrap for Mole Roulette (Phase 1).
 */
public final class MoleRoulette {
    public static Block MACHINE;
    public static Block MACHINE_PART;
    public static Item MACHINE_ITEM;
    public static BlockEntityType<MoleRouletteBlockEntity> MACHINE_TYPE;

    public static final Item[] PROPS = new Item[11];

    private MoleRoulette() {
    }

    public static void register() {
        Registrar.block("mole_roulette_machine", () -> new MoleRouletteBlock(
                AbstractBlock.Settings.create()
                        .mapColor(MapColor.OAK_TAN)
                        .strength(2.5F)
                        .sounds(BlockSoundGroup.WOOD)
                        .luminance(s -> 5)), v -> MACHINE = v);
        Registrar.block("mole_roulette_part", () -> new MoleRoulettePartBlock(
                AbstractBlock.Settings.create()
                        .mapColor(MapColor.OAK_TAN)
                        .strength(2.5F)
                        .sounds(BlockSoundGroup.WOOD)
                        .luminance(s -> s.get(MoleRoulettePartBlock.DY) == 2 ? 10 : 4)), v -> MACHINE_PART = v);
        Registrar.item("mole_roulette_machine", () -> new BlockItem(MACHINE, new Item.Settings()), v -> MACHINE_ITEM = v);
        Registrar.blockEntityType("mole_roulette_machine", () -> BallSportsServices.PLATFORM.createBlockEntityType(
                MoleRouletteBlockEntity::new, MACHINE), v -> MACHINE_TYPE = v);

        Registrar.item("magnifying_glass", () -> new MoleProp("magnifying_glass"), v -> PROPS[0] = v);
        Registrar.item("hole_board", () -> new MoleProp("hole_board"), v -> PROPS[1] = v);
        Registrar.item("heavy_mallet", () -> new MoleProp("heavy_mallet"), v -> PROPS[2] = v);
        Registrar.item("decoy_bell", () -> new MoleProp("decoy_bell"), v -> PROPS[3] = v);
        Registrar.item("substitute_doll", () -> new MoleProp("substitute_doll"), v -> PROPS[4] = v);
        Registrar.item("safety_helmet", () -> new MoleProp("safety_helmet"), v -> PROPS[5] = v);
        Registrar.item("healing_carrot", () -> new MoleProp("healing_carrot"), v -> PROPS[6] = v);
        Registrar.item("steal_glove", () -> new MoleProp("steal_glove"), v -> PROPS[7] = v);
        Registrar.item("tremor_drum", () -> new MoleProp("tremor_drum"), v -> PROPS[8] = v);
        Registrar.item("thorn_vest", () -> new MoleProp("thorn_vest"), v -> PROPS[9] = v);
        Registrar.item("fortune_dice", () -> new MoleProp("fortune_dice"), v -> PROPS[10] = v);
        MoleRouletteServer.register();
    }
}
