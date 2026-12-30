package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;

/**
 * Forge 1.20.1 BER wrapper routing the 3x3 mahjong table into global BlockEntities;
 * frustum bounds come from MahjongTableBlockEntity#getRenderBoundingBox().
 */
public class ForgeMahjongTableRenderer extends MahjongTableRenderer {

	public ForgeMahjongTableRenderer(BlockEntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public boolean rendersOutsideBoundingBox(MahjongTableBlockEntity blockEntity) {
		return true;
	}
}
