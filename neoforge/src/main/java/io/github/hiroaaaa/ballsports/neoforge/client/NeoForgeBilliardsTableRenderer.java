package io.github.hiroaaaa.ballsports.neoforge.client;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsTableRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/**
 * NeoForge 1.21.1 Billiards Table BER wrapper overriding IBlockEntityRendererExtension#getRenderBoundingBox
 * so the 5x3 table and all 16 spheres never flicker out at oblique camera angles.
 */
public class NeoForgeBilliardsTableRenderer extends BilliardsTableRenderer {

	public NeoForgeBilliardsTableRenderer(BlockEntityRendererFactory.Context ctx) {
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
