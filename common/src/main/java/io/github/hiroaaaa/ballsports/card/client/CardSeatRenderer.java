package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.util.Identifier;

/**
 * 纸牌隐形座位实体的空渲染器（避免客户端缺少 EntityRenderer 报错）。
 */
public class CardSeatRenderer extends EntityRenderer<CardSeatEntity> {

    private static final Identifier DUMMY = BallSportsMod.id("textures/card/grain.png");

    public CardSeatRenderer(EntityRendererFactory.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
        this.shadowOpacity = 0.0F;
    }

    @Override
    public boolean shouldRender(CardSeatEntity entity, Frustum frustum, double x, double y, double z) {
        return false;
    }

    @Override
    public Identifier getTexture(CardSeatEntity entity) {
        return DUMMY;
    }
}
