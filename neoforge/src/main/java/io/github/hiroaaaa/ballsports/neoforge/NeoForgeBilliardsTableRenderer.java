package io.github.hiroaaaa.ballsports.neoforge;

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
				pos.getX() - 4.0D,
				pos.getY() - 0.2D,
				pos.getZ() - 4.0D,
				pos.getX() + 5.0D,
				pos.getY() + 2.8D,
				pos.getZ() + 5.0D
		);
	}
}
