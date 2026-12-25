package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiTableRenderer;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;

/**
 * Forge 1.20.1 BER wrapper routing the 3x3 xiangqi table into global BlockEntities;
 * frustum bounds come from XiangqiTableBlockEntity#getRenderBoundingBox().
 */
public class ForgeXiangqiTableRenderer extends XiangqiTableRenderer {

	public ForgeXiangqiTableRenderer(BlockEntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public boolean rendersOutsideBoundingBox(XiangqiTableBlockEntity blockEntity) {
		return true;
	}
}
