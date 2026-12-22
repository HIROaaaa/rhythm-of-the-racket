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

    private MoleRoulette() {
    }

    public static void register() {
        Registrar.block("mole_roulette_machine", () -> new MoleRouletteBlock(
                AbstractBlock.Settings.create()
                        .mapColor(MapColor.OAK_TAN)
                        .strength(2.5F)
                        .sounds(BlockSoundGroup.WOOD)
                        .nonOpaque()
                        .dynamicBounds()
                        .luminance(s -> 5)), v -> MACHINE = v);
        Registrar.block("mole_roulette_part", () -> new MoleRoulettePartBlock(
                AbstractBlock.Settings.create()
                        .mapColor(MapColor.OAK_TAN)
                        .strength(2.5F)
                        .sounds(BlockSoundGroup.WOOD)
                        .nonOpaque()
                        .dynamicBounds()
                        .luminance(s -> 4)), v -> MACHINE_PART = v);
        Registrar.item("mole_roulette_machine", () -> new BlockItem(MACHINE, new Item.Settings()), v -> MACHINE_ITEM = v);
        Registrar.blockEntityType("mole_roulette_machine", () -> BallSportsServices.PLATFORM.createBlockEntityType(
                MoleRouletteBlockEntity::new, MACHINE), v -> MACHINE_TYPE = v);

        MoleRouletteServer.register();
    }
}
