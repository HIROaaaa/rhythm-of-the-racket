package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsTableRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;

/**
 * Forge 1.20.1 BER wrapper routing the multiblock billiards table into global BlockEntities;
 * frustum bounds come from BilliardsTableBlockEntity#getRenderBoundingBox().
 */
public class ForgeBilliardsTableRenderer extends BilliardsTableRenderer {

	public ForgeBilliardsTableRenderer(BlockEntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public boolean rendersOutsideBoundingBox(BilliardsTableBlockEntity blockEntity) {
		return true;
	}
}
