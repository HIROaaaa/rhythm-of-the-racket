package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.joml.Quaternionf;

/**
 * Renders the soccer ball with classic black-and-white panels and gimbal-lock-free
 * quaternion rolling integrated from angular velocity.
 */
public final class SoccerBallRenderer extends EntityRenderer<SoccerBallEntity> {
    private static final Identifier TEXTURE = BallSportsMod.id("textures/entity/soccer_ball.png");
    private static final float VISUAL_RADIUS = 0.19F;
    private static final int LAT_RINGS = 16;
    private static final int LON_SEGMENTS = 32;

    public SoccerBallRenderer(EntityRendererFactory.Context context) {
        super(context);
        this.shadowRadius = 0.19F;
        this.shadowOpacity = 0.36F;
    }

    @Override
    public Identifier getTexture(SoccerBallEntity entity) {
        return TEXTURE;
    }

    @Override
    public void render(SoccerBallEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        matrices.push();
        matrices.translate(0.0, VISUAL_RADIUS, 0.0);
        Quaternionf rot = entity.interpolatedSpin(tickDelta, new Quaternionf());
        matrices.multiply(rot);

        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(TEXTURE));

        for (int lat = 0; lat < LAT_RINGS; lat++) {
            double theta0 = Math.PI * lat / LAT_RINGS;
            double theta1 = Math.PI * (lat + 1) / LAT_RINGS;
            float sin0 = (float) Math.sin(theta0);
            float cos0 = (float) Math.cos(theta0);
            float sin1 = (float) Math.sin(theta1);
            float cos1 = (float) Math.cos(theta1);
            float v0 = (float) lat / LAT_RINGS;
            float v1 = (float) (lat + 1) / LAT_RINGS;

            for (int lon = 0; lon < LON_SEGMENTS; lon++) {
                double phi0 = 2.0 * Math.PI * lon / LON_SEGMENTS;
                double phi1 = 2.0 * Math.PI * (lon + 1) / LON_SEGMENTS;
                float u0 = (float) lon / LON_SEGMENTS;
                float u1 = (float) (lon + 1) / LON_SEGMENTS;

                float nx00 = sin0 * (float) Math.cos(phi0);
                float ny00 = cos0;
                float nz00 = sin0 * (float) Math.sin(phi0);

                float nx10 = sin1 * (float) Math.cos(phi0);
                float ny10 = cos1;
                float nz10 = sin1 * (float) Math.sin(phi0);

                float nx11 = sin1 * (float) Math.cos(phi1);
                float ny11 = cos1;
                float nz11 = sin1 * (float) Math.sin(phi1);

                float nx01 = sin0 * (float) Math.cos(phi1);
                float ny01 = cos0;
                float nz01 = sin0 * (float) Math.sin(phi1);

                emit(vc, entry, nx00, ny00, nz00, u0, v0, light);
                emit(vc, entry, nx10, ny10, nz10, u0, v1, light);
                emit(vc, entry, nx11, ny11, nz11, u1, v1, light);
                emit(vc, entry, nx01, ny01, nz01, u1, v0, light);
            }
        }
        matrices.pop();
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }

    private static void emit(VertexConsumer vc, MatrixStack.Entry entry,
                             float nx, float ny, float nz, float u, float v, int light) {
        vc.vertex(entry, nx * VISUAL_RADIUS, ny * VISUAL_RADIUS, nz * VISUAL_RADIUS)
                .color(255, 255, 255, 255)
                .texture(u, v)
                .overlay(OverlayTexture.DEFAULT_UV)
                .light(light)
                .normal(entry, nx, ny, nz);
    }
}
