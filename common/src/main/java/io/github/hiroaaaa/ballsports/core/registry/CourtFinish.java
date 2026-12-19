package io.github.hiroaaaa.ballsports.core.registry;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.MapColor;
import net.minecraft.sound.BlockSoundGroup;

public final class CourtFinish {
    public static final int LIGHT = 15;

    public static AbstractBlock.Settings volleyWood() {
        return floor(MapColor.ORANGE, BlockSoundGroup.WOOD).luminance(state -> 6);
    }

    private CourtFinish() {}

    public static AbstractBlock.Settings floor(MapColor color, BlockSoundGroup sound) {
        return AbstractBlock.Settings.create().mapColor(color).strength(1.0F).sounds(sound)
                .luminance(state -> LIGHT);
    }
}
