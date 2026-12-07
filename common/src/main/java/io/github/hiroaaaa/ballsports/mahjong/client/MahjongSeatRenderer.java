package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.util.Identifier;

/**
 * 麻将隐形座位实体的空渲染器（避免客户端缺少 EntityRenderer 报错）。
 */
public class MahjongSeatRenderer extends EntityRenderer<MahjongSeatEntity> {

    private static final Identifier DUMMY = BallSportsMod.id("textures/mahjong/mahjong_tiles_atlas.png");

    public MahjongSeatRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
        this.shadowOpacity = 0.0F;
    }

    @Override
    public boolean shouldRender(MahjongSeatEntity entity, Frustum frustum, double x, double y, double z) {
        return false;
    }

    @Override
    public Identifier getTexture(MahjongSeatEntity entity) {
        return DUMMY;
    }
}
