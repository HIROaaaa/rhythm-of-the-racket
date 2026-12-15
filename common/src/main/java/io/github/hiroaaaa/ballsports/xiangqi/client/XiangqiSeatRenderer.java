package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.util.Identifier;

/**
 * Empty renderer for invisible Xiangqi seat entities.
 */
public class XiangqiSeatRenderer extends EntityRenderer<XiangqiSeatEntity> {

    public XiangqiSeatRenderer(EntityRendererFactory.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(XiangqiSeatEntity entity, Frustum frustum, double x, double y, double z) {
        return false;
    }

    @Override
    public Identifier getTexture(XiangqiSeatEntity entity) {
        return null;
    }
}
