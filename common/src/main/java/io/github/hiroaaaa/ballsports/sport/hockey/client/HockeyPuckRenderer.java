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
    private static final float[] SIDE_NX = new float[SEGMENTS];
    private static final float[] SIDE_NZ = new float[SEGMENTS];

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double a = (2.0 * Math.PI * i) / SEGMENTS;
            COS[i] = (float) Math.cos(a);
            SIN[i] = (float) Math.sin(a);
        }
        for (int i = 0; i < SEGMENTS; i++) {
            float nx = (COS[i] + COS[i + 1]) * 0.5F;
            float nz = (SIN[i] + SIN[i + 1]) * 0.5F;
            float len = (float) Math.hypot(nx, nz);
            SIDE_NX[i] = len > 1.0e-5F ? nx / len : COS[i];
            SIDE_NZ[i] = len > 1.0e-5F ? nz / len : SIN[i];
        }
    }

    public static int segmentCount() {
        return SEGMENTS;
    }

    /** Returns the 4 CCW outward-facing vertices {v0, v1, v2, v3} for sidewall segment i. */
    public static float[][] sidewallQuad(int i) {
        int seg = Math.floorMod(i, SEGMENTS);
        float x0 = COS[seg] * RADIUS, z0 = SIN[seg] * RADIUS;
        float x1 = COS[seg + 1] * RADIUS, z1 = SIN[seg + 1] * RADIUS;
        return new float[][]{
                new float[]{x0, -HALF_H, z0},
                new float[]{x0, HALF_H, z0},
                new float[]{x1, HALF_H, z1},
                new float[]{x1, -HALF_H, z1}
        };
    }

    /** Returns the unit outward normal {nx, 0, nz} for sidewall segment i. */
    public static float[] sidewallOutwardNormal(int i) {
        int seg = Math.floorMod(i, SEGMENTS);
        return new float[]{SIDE_NX[seg], 0.0F, SIDE_NZ[seg]};
    }

    /** Returns the 4 CCW outward-facing vertices for top (+1) or bottom (-1) cap wedge i. */
    public static float[][] capQuad(int i, boolean top) {
        int seg = Math.floorMod(i, SEGMENTS);
        float x0 = COS[seg] * RADIUS, z0 = SIN[seg] * RADIUS;
        float x1 = COS[seg + 1] * RADIUS, z1 = SIN[seg + 1] * RADIUS;
        float y = top ? HALF_H : -HALF_H;
        if (top) {
            return new float[][]{
                    new float[]{0.0F, y, 0.0F},
                    new float[]{x1, y, z1},
                    new float[]{x0, y, z0},
                    new float[]{0.0F, y, 0.0F}
            };
        }
        return new float[][]{
                new float[]{0.0F, y, 0.0F},
                new float[]{x0, y, z0},
                new float[]{x1, y, z1},
                new float[]{0.0F, y, 0.0F}
        };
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
        try {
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
                vc.vertex(entry.getPositionMatrix(), 0.0F, HALF_H, 0.0F).color(255, 255, 255, 255).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
                vc.vertex(entry.getPositionMatrix(), x1, HALF_H, z1).color(255, 255, 255, 255).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
                vc.vertex(entry.getPositionMatrix(), x0, HALF_H, z0).color(255, 255, 255, 255).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
                vc.vertex(entry.getPositionMatrix(), 0.0F, HALF_H, 0.0F).color(255, 255, 255, 255).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
                // Bottom face
                vc.vertex(entry.getPositionMatrix(), 0.0F, -HALF_H, 0.0F).color(220, 220, 220, 255).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, -1.0F, 0.0F).next();
                vc.vertex(entry.getPositionMatrix(), x0, -HALF_H, z0).color(220, 220, 220, 255).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, -1.0F, 0.0F).next();
                vc.vertex(entry.getPositionMatrix(), x1, -HALF_H, z1).color(220, 220, 220, 255).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, -1.0F, 0.0F).next();
                vc.vertex(entry.getPositionMatrix(), 0.0F, -HALF_H, 0.0F).color(220, 220, 220, 255).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, -1.0F, 0.0F).next();
                // Knurled sidewall mapped into lower half (v in [0.55, 0.95]); strict CCW outward winding
                float su0 = i / (float) SEGMENTS;
                float su1 = (i + 1) / (float) SEGMENTS;
                float nx = SIDE_NX[i];
                float nz = SIDE_NZ[i];
                vc.vertex(entry.getPositionMatrix(), x0, -HALF_H, z0).color(235, 238, 245, 255).texture(su0, 0.95F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, 0.0F, nz).next();
                vc.vertex(entry.getPositionMatrix(), x0, HALF_H, z0).color(250, 252, 255, 255).texture(su0, 0.55F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, 0.0F, nz).next();
                vc.vertex(entry.getPositionMatrix(), x1, HALF_H, z1).color(250, 252, 255, 255).texture(su1, 0.55F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, 0.0F, nz).next();
                vc.vertex(entry.getPositionMatrix(), x1, -HALF_H, z1).color(235, 238, 245, 255).texture(su1, 0.95F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, 0.0F, nz).next();
            }
        } finally {
            matrices.pop();
        }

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
                    rc.vertex(re.getPositionMatrix(), COS[i] * RING_IN, ry, SIN[i] * RING_IN).color(r, g, b, a).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(re.getNormalMatrix(), 0, 1, 0).next();
                    rc.vertex(re.getPositionMatrix(), COS[i] * RING_OUT, ry, SIN[i] * RING_OUT).color(r, g, b, a).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(re.getNormalMatrix(), 0, 1, 0).next();
                    rc.vertex(re.getPositionMatrix(), COS[i + 1] * RING_OUT, ry, SIN[i + 1] * RING_OUT).color(r, g, b, a).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(re.getNormalMatrix(), 0, 1, 0).next();
                    rc.vertex(re.getPositionMatrix(), COS[i + 1] * RING_IN, ry, SIN[i + 1] * RING_IN).color(r, g, b, a).texture(0.5F, 0.25F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(re.getNormalMatrix(), 0, 1, 0).next();
                }
            }
        }
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }
}
