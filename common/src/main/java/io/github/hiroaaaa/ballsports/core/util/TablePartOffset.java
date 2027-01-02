package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.util.math.BlockPos;

/** Card and Xiangqi tables share the 3x3 encoding. Larger card layouts
 * append +2 and -2 without changing the original state IDs. */
public final class TablePartOffset {
    private TablePartOffset() {}

    public static int decode(int value) {
        return value == 4 ? -2 : value - 1;
    }

    public static BlockPos center(BlockPos part, int dx, int dz) {
        return part.add(-decode(dx), 0, -decode(dz));
    }
}
