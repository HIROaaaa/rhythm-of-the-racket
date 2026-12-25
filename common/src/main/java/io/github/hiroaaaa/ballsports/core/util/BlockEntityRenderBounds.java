package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/**
 * Shared render bounding boxes for multiblock and extended-geometry BlockEntities.
 *
 * <p>On MC 1.20.1 Forge, LevelRenderer frustum-culls both regular and global BlockEntities via
 * {@code IForgeBlockEntity#getRenderBoundingBox()} on the BlockEntity instance itself rather than
 * on {@code BlockEntityRenderer}. Keeping these bounds centralized ensures every rendered entity
 * encloses its full footprint, seating, basement, and animation sweep.
 */
public final class BlockEntityRenderBounds {

    private BlockEntityRenderBounds() {
    }

    /** 3x3 cabinet, basement, podium, props, and max 6-block resolve/knockback flight arc. */
    public static Box moleRoulette(BlockPos pos) {
        return box(pos, -8.0D, -4.0D, -8.0D, 9.0D, 9.0D, 9.0D);
    }

    /** 5x3 pool table, 7x5 snooker table, balls, and extended cue/rest geometry. */
    public static Box billiardsTable(BlockPos pos) {
        return box(pos, -5.5D, -0.2D, -5.5D, 6.5D, 2.8D, 6.5D);
    }

    /** 3x3 mahjong table, four-side chairs, and elevated discard showcase. */
    public static Box mahjongTable(BlockPos pos) {
        return box(pos, -3.0D, -0.2D, -3.0D, 4.0D, 2.8D, 4.0D);
    }

    /** 3x3 card/board table, chairs, and floating hand fans. */
    public static Box cardTable(BlockPos pos) {
        return box(pos, -2.6D, -0.1D, -2.6D, 3.6D, 2.6D, 3.6D);
    }

    /** 3x3 xiangqi table and seating on both sides. */
    public static Box xiangqiTable(BlockPos pos) {
        return box(pos, -2.6D, -0.1D, -2.6D, 3.6D, 2.6D, 3.6D);
    }

    /** Arcade cabinet, side hammer rack (1.0875), marquee (1.4375), popped moles, and FX. */
    public static Box whacAMoleMachine(BlockPos pos) {
        return box(pos, -1.0D, -0.1D, -1.0D, 2.0D, 2.6D, 2.0D);
    }

    /** Scoreboard model plus front/back 3D text faces offset outside the block thickness. */
    public static Box scoreboard(BlockPos pos) {
        return box(pos, -1.0D, -0.2D, -1.0D, 2.0D, 2.2D, 2.0D);
    }

    private static Box box(BlockPos pos, double minX, double minY, double minZ,
                           double maxX, double maxY, double maxZ) {
        return new Box(
                pos.getX() + minX,
                pos.getY() + minY,
                pos.getZ() + minZ,
                pos.getX() + maxX,
                pos.getY() + maxY,
                pos.getZ() + maxZ
        );
    }
}
