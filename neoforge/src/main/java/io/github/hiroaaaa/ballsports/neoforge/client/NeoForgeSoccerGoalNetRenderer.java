package io.github.hiroaaaa.ballsports.neoforge.client;

import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerNetRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.Box;

/**
 * NeoForge 1.21.1 BER wrapper overriding IBlockEntityRendererExtension#getRenderBoundingBox
 * so the full deformable goal cage is never culled when viewed obliquely from a goalpost.
 */
public final class NeoForgeSoccerGoalNetRenderer extends SoccerNetRenderer {
    public NeoForgeSoccerGoalNetRenderer(BlockEntityRendererFactory.Context context) {
        super(context);
    }

    @Override
    public Box getRenderBoundingBox(SoccerGoalNetBlockEntity entity) {
        return entity.computeRenderBoundingBox();
    }
}
