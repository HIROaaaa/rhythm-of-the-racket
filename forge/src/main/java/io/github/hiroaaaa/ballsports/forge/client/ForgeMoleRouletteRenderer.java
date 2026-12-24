package io.github.hiroaaaa.ballsports.forge.client;

import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/** Forge 1.20.1 BER wrapper expanding the Mole Roulette render bounding box to cover the 3x3x3 cabinet and hit FX. */
public class ForgeMoleRouletteRenderer extends MoleRouletteRenderer {

	public ForgeMoleRouletteRenderer(BlockEntityRendererFactory.Context ctx) {
		super(ctx);
	}

	@Override
	public boolean rendersOutsideBoundingBox(MoleRouletteBlockEntity blockEntity) {
		return true;
	}

	public Box getRenderBoundingBox(MoleRouletteBlockEntity blockEntity) {
		BlockPos pos = blockEntity.getPos();
		return new Box(
				pos.getX() - 3.5D,
				pos.getY() - 0.5D,
				pos.getZ() - 3.5D,
				pos.getX() + 4.5D,
				pos.getY() + 4.0D,
				pos.getZ() + 4.5D
		);
	}
}
