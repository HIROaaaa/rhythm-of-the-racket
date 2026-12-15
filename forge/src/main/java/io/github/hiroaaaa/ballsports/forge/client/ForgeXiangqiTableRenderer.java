package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiTableRenderer;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/**
 * Forge wrapper expanding the render bounding box for the 3x3 Xiangqi table and chairs.
 */
public class ForgeXiangqiTableRenderer extends XiangqiTableRenderer {

    public ForgeXiangqiTableRenderer(BlockEntityRendererFactory.Context ctx) {
        super(ctx);
    }

    public Box getRenderBoundingBox(XiangqiTableBlockEntity blockEntity) {
        BlockPos pos = blockEntity.getPos();
        return new Box(
                pos.getX() - 2.6D,
                pos.getY() - 0.1D,
                pos.getZ() - 2.6D,
                pos.getX() + 3.6D,
                pos.getY() + 2.6D,
                pos.getZ() + 3.6D
        );
    }
}
