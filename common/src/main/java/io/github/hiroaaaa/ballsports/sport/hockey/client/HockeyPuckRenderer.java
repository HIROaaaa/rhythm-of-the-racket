package io.github.hiroaaaa.ballsports.sport.hockey.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

/**
 * Renders the flat cylindrical vulcanized rubber hockey puck with precomputed geometry tables
 * (zero per-frame trig or allocations) plus a crisp ice-level possession ring.
 */
public final class HockeyPuckRenderer extends EntityRenderer<HockeyPuckEntity> {
    private static final Identifier TEXTURE = BallSportsMod.id("textures/entity/hockey_puck.png");
    private static final int SEGMENTS = 16;
    private static final float RADIUS = (float) HockeyRinkSpec.DEFAULT_PUCK_RADIUS;
    private static final float HALF_H = (float) (HockeyRinkSpec.DEFAULT_PUCK_HEIGHT * 0.5);
    private static final float RING_IN = 0.22F;
    private static final float RING_OUT = 0.29F;

    private static final float[] COS = new float[SEGMENTS + 1];
    private static final float[] SIN = new float[SEGMENTS + 1];

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double a = (2.0 * Math.PI * i) / SEGMENTS;
            COS[i] = (float) Math.cos(a);
            SIN[i] = (float) Math.sin(a);
        }
    }

    public HockeyPuckRenderer(EntityRendererFactory.Context context) {
        super(context);
        this.shadowRadius = 0.16F;
        this.shadowOpacity = 0.30F;
    }

    @Override
    public Identifier getTexture(HockeyPuckEntity entity) {
        return TEXTURE;
    }

    @Override
    public void render(HockeyPuckEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(entity.visualYawDeg()));
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(TEXTURE));

        // Top & bottom caps mapped into upper half of 32x32 atlas (v in [0, 0.5])
        for (int i = 0; i < SEGMENTS; i++) {
            float x0 = COS[i] * RADIUS, z0 = SIN[i] * RADIUS;
            float x1 = COS[i + 1] * RADIUS, z1 = SIN[i + 1] * RADIUS;
            float u0 = 0.5F + COS[i] * 0.45F, v0 = 0.25F + SIN[i] * 0.22F;
            float u1 = 0.5F + COS[i + 1] * 0.45F, v1 = 0.25F + SIN[i + 1] * 0.22F;
            // Top face
            vc.vertex(entry, 0.0F, HALF_H, 0.0F).color(255, 255, 255, 255).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0.0F, 1.0F, 0.0F);
            vc.vertex(entry, x1, HALF_H, z1).color(255, 255, 255, 255).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0.0F, 1.0F, 0.0F);
            vc.vertex(entry, x0, HALF_H, z0).color(255, 255, 255, 255).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0.0F, 1.0F, 0.0F);
            vc.vertex(entry, 0.0F, HALF_H, 0.0F).color(255, 255, 255, 255).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0.0F, 1.0F, 0.0F);
            // Bottom face
            vc.vertex(entry, 0.0F, -HALF_H, 0.0F).color(220, 220, 220, 255).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0.0F, -1.0F, 0.0F);
            vc.vertex(entry, x0, -HALF_H, z0).color(220, 220, 220, 255).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0.0F, -1.0F, 0.0F);
            vc.vertex(entry, x1, -HALF_H, z1).color(220, 220, 220, 255).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0.0F, -1.0F, 0.0F);
            vc.vertex(entry, 0.0F, -HALF_H, 0.0F).color(220, 220, 220, 255).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0.0F, -1.0F, 0.0F);
            // Knurled sidewall mapped into lower half (v in [0.55, 0.95])
            float su0 = i / (float) SEGMENTS;
            float su1 = (i + 1) / (float) SEGMENTS;
            float nx = (COS[i] + COS[i + 1]) * 0.5F;
            float nz = (SIN[i] + SIN[i + 1]) * 0.5F;
            vc.vertex(entry, x0, -HALF_H, z0).color(255, 255, 255, 255).texture(su0, 0.95F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, 0.0F, nz);
            vc.vertex(entry, x1, -HALF_H, z1).color(255, 255, 255, 255).texture(su1, 0.95F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, 0.0F, nz);
            vc.vertex(entry, x1, HALF_H, z1).color(255, 255, 255, 255).texture(su1, 0.55F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, 0.0F, nz);
            vc.vertex(entry, x0, HALF_H, z0).color(255, 255, 255, 255).texture(su0, 0.55F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, 0.0F, nz);
        }
        matrices.pop();

        // Crisp subtle ring when carried or nearby with stick
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.player != null && HockeyClient.isHoldingStick(mc)) {
            boolean carrying = entity.carrierEntityId() == mc.player.getId();
            if (carrying || entity.squaredDistanceTo(mc.player) <= 10.0) {
                int r = carrying ? 56 : 190;
                int g = carrying ? 232 : 228;
                int b = carrying ? 168 : 255;
                int a = carrying ? 160 : 88;
                MatrixStack.Entry re = matrices.peek();
                VertexConsumer rc = vertexConsumers.getBuffer(RenderLayer.getEntityTranslucent(TEXTURE));
                float ry = -HALF_H + 0.015F;
                for (int i = 0; i < SEGMENTS; i++) {
                    rc.vertex(re, COS[i] * RING_IN, ry, SIN[i] * RING_IN).color(r, g, b, a).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(re, 0, 1, 0);
                    rc.vertex(re, COS[i] * RING_OUT, ry, SIN[i] * RING_OUT).color(r, g, b, a).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(re, 0, 1, 0);
                    rc.vertex(re, COS[i + 1] * RING_OUT, ry, SIN[i + 1] * RING_OUT).color(r, g, b, a).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(re, 0, 1, 0);
                    rc.vertex(re, COS[i + 1] * RING_IN, ry, SIN[i + 1] * RING_IN).color(r, g, b, a).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(re, 0, 1, 0);
                }
            }
        }
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }
}
