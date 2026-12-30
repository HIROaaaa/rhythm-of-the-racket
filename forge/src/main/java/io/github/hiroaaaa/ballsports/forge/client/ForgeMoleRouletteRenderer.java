package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;

/**
 * Forge 1.20.1 BER wrapper routing Mole Roulette into global BlockEntities so section culling
 * never drops the 3x3 cabinet; frustum bounds come from MoleRouletteBlockEntity#getRenderBoundingBox().
 */
public class ForgeMoleRouletteRenderer extends MoleRouletteRenderer {

	public ForgeMoleRouletteRenderer(BlockEntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public boolean rendersOutsideBoundingBox(MoleRouletteBlockEntity blockEntity) {
		return true;
	}
}
