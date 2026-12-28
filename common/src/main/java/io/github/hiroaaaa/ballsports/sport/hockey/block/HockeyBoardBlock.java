package io.github.hiroaaaa.ballsports.sport.hockey.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.util.StringIdentifiable;

/** Solid opaque arena dasher board with neutral, red, or blue trim stripes (zero shader glass sorting). */
public final class HockeyBoardBlock extends Block {
    public enum Trim implements StringIdentifiable {
        NEUTRAL("neutral"),
        RED("red"),
        BLUE("blue");

        private final String id;

        Trim(String id) {
            this.id = id;
        }

        @Override
        public String asString() {
            return id;
        }
    }

    public static final EnumProperty<Trim> TRIM = EnumProperty.of("trim", Trim.class);

    public static Settings defaultSettings() {
        return Settings.create()
                .mapColor(MapColor.WHITE)
                .strength(2.0F, 6.0F)
                .sounds(BlockSoundGroup.WOOD);
    }

    public HockeyBoardBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(TRIM, Trim.NEUTRAL));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(TRIM);
    }
}
