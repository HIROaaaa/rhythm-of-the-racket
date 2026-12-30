package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.client.CardTableRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;

/**
 * Forge 1.20.1 BER wrapper routing the 3x3 card/board table into global BlockEntities;
 * frustum bounds come from CardTableBlockEntity#getRenderBoundingBox().
 */
public class ForgeCardTableRenderer extends CardTableRenderer {

	public ForgeCardTableRenderer(BlockEntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public boolean rendersOutsideBoundingBox(CardTableBlockEntity blockEntity) {
		return true;
	}
}
