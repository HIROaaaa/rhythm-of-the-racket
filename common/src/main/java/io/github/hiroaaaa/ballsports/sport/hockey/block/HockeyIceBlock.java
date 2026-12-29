package io.github.hiroaaaa.ballsports.sport.hockey.block;

import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.util.StringIdentifiable;

/**
 * Custom rink ice sheet with tuned slipperiness (0.92F) between stone (0.60F) and vanilla ice (0.98F).
 * Native block friction runs identically on client and server for zero-jitter skating inertia.
 */
public final class HockeyIceBlock extends Block {
    public enum Pattern implements StringIdentifiable {
        PLAIN("plain"),
        RED_LINE("red_line"),
        RED_LINE_Z("red_line_z"),
        BLUE_LINE("blue_line"),
        BLUE_LINE_Z("blue_line_z"),
        FACEOFF_RED("faceoff_red"),
        CREASE_BLUE("crease_blue");

        private final String id;

        Pattern(String id) {
            this.id = id;
        }

        @Override
        public String asString() {
            return id;
        }
    }

    public static final EnumProperty<Pattern> PATTERN = EnumProperty.of("pattern", Pattern.class);

    public static Settings defaultSettings() {
        return Settings.create()
                .mapColor(MapColor.LIGHT_BLUE)
                .strength(0.8F, 3.0F)
                .sounds(BlockSoundGroup.GLASS)
                .slipperiness(HockeyPhysics.ICE_BLOCK_SLIPPERINESS)
                .luminance(state -> 12);
    }

    public HockeyIceBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(PATTERN, Pattern.PLAIN));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(PATTERN);
    }
}
