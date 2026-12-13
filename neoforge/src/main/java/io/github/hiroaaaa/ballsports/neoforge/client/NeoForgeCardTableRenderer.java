package io.github.hiroaaaa.ballsports.neoforge.client;

import io.github.hiroaaaa.ballsports.card.client.CardTableRenderer;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

public class NeoForgeCardTableRenderer extends CardTableRenderer {

	public NeoForgeCardTableRenderer(BlockEntityRendererFactory.Context ctx) {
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
