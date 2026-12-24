package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/** Forge 1.20.1 BER wrapper expanding the Mahjong Table render bounding box for oblique camera angles. */
public class ForgeMahjongTableRenderer extends MahjongTableRenderer {

	public ForgeMahjongTableRenderer(BlockEntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public Box getRenderBoundingBox(MahjongTableBlockEntity blockEntity) {
		BlockPos pos = blockEntity.getPos();
		return new Box(
				pos.getX() - 3.0D,
				pos.getY() - 0.2D,
				pos.getZ() - 3.0D,
				pos.getX() + 4.0D,
				pos.getY() + 2.8D,
				pos.getZ() + 4.0D
		);
	}
}
