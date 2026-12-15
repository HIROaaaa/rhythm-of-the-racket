package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.client.CardTableRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

public class ForgeCardTableRenderer extends CardTableRenderer {

	public ForgeCardTableRenderer(BlockEntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public Box getRenderBoundingBox(CardTableBlockEntity blockEntity) {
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
