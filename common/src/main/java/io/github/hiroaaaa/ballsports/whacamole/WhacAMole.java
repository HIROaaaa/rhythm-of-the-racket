package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import io.github.hiroaaaa.ballsports.whacamole.item.WhacAMoleStallBuilderItem;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.sound.BlockSoundGroup;

/**
 * Self-contained registration bootstrap for the Whac-A-Mole arcade subsystem.
 */
public final class WhacAMole {
    public static Block MACHINE;
    public static Item MACHINE_ITEM;
    public static BlockEntityType<WhacAMoleMachineBlockEntity> MACHINE_TYPE;
    public static Item HAMMER_RED;
    public static Item HAMMER_GOLD;
    public static Item STALL_BUILDER;

    private WhacAMole() {
    }

    public static void register() {
        Registrar.block("whac_a_mole_machine", () -> new WhacAMoleMachineBlock(
                AbstractBlock.Settings.create()
                        .mapColor(MapColor.OAK_TAN)
                        .strength(2.0F)
                        .sounds(BlockSoundGroup.WOOD)
                        .nonOpaque()
                        .luminance(s -> 4)), v -> MACHINE = v);
        Registrar.item("whac_a_mole_machine", () -> new BlockItem(MACHINE, new Item.Settings()), v -> MACHINE_ITEM = v);
        Registrar.blockEntityType("whac_a_mole_machine", () -> BallSportsServices.PLATFORM.createBlockEntityType(
                WhacAMoleMachineBlockEntity::new, MACHINE), v -> MACHINE_TYPE = v);
        Registrar.item("toy_hammer_red", () -> new ToyHammerItem(false, new Item.Settings().maxCount(1)), v -> HAMMER_RED = v);
        Registrar.item("toy_hammer_gold", () -> new ToyHammerItem(true, new Item.Settings().maxCount(1)), v -> HAMMER_GOLD = v);
        Registrar.item("whac_stall_builder", () -> new WhacAMoleStallBuilderItem(new Item.Settings().maxCount(1)), v -> STALL_BUILDER = v);

        WhacAMoleServer.register();
    }
}
