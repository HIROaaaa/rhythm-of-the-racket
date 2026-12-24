package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsTableRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/** Forge 1.20.1 BER wrapper expanding the Billiards Table render bounding box for oblique camera angles. */
public class ForgeBilliardsTableRenderer extends BilliardsTableRenderer {

	public ForgeBilliardsTableRenderer(BlockEntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public Box getRenderBoundingBox(BilliardsTableBlockEntity blockEntity) {
		BlockPos pos = blockEntity.getPos();
		return new Box(
				pos.getX() - 5.5D,
				pos.getY() - 0.2D,
				pos.getZ() - 5.5D,
				pos.getX() + 6.5D,
				pos.getY() + 2.8D,
				pos.getZ() + 6.5D
		);
	}
}
