package io.github.hiroaaaa.ballsports.sport.hockey.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.hockey.block.HockeyGoalBlockEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * Renders the crimson steel hockey goal frame, white diamond cutout net mesh,
 * and flashing top-mounted Goal Lamp.
 */
public final class HockeyGoalRenderer implements BlockEntityRenderer<HockeyGoalBlockEntity> {
    private static final Identifier POST_TEX = BallSportsMod.id("textures/block/hockey_post.png");
    private static final Identifier NET_TEX = BallSportsMod.id("textures/block/hockey_net.png");
    private static final int FULLBRIGHT = 0x00F000F0;

    public HockeyGoalRenderer(BlockEntityRendererFactory.Context context) {
    }

    @Override
    public boolean rendersOutsideBoundingBox(HockeyGoalBlockEntity blockEntity) {
        return true;
    }

    @Override
    public int getRenderDistance() {
        return 128;
    }

    @Override
    public void render(HockeyGoalBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light, int overlay) {
        HockeyRinkSpec s = entity.rinkSpec();
        BlockPos pos = entity.getPos();
        int side = entity.goalSide();
        double ds = side;
        double gU = s.goalPlaneAbsU();
        double pr = s.postRadius;
        double hw = s.halfGoalWidth;
        double gh = s.goalHeight;
        double gd = s.goalDepth;

        matrices.push();
        try {
            matrices.translate(-pos.getX(), -pos.getY(), -pos.getZ());
            MatrixStack.Entry entry = matrices.peek();

            double uFront = ds * gU;
            double uBack = ds * (gU + gd);
            double u0 = Math.min(uFront, uBack);
            double u1 = Math.max(uFront, uBack);
            double p0 = ds > 0 ? gU : -(gU + 2.0 * pr);
            double p1 = ds > 0 ? (gU + 2.0 * pr) : -gU;
            double pMid = (p0 + p1) * 0.5;

            // 1. Crimson goal posts, crossbar, back base frame, and top frame (strictly flush behind goal line)
            VertexConsumer postVc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(POST_TEX));
            drawWorldBox(postVc, entry, s, p0, 0.0, -hw - pr, p1, gh + pr, -hw + pr, light, 255, 255, 255);
            drawWorldBox(postVc, entry, s, p0, 0.0, hw - pr, p1, gh + pr, hw + pr, light, 255, 255, 255);
            drawWorldBox(postVc, entry, s, p0, gh - pr, -hw - pr, p1, gh + pr, hw + pr, light, 255, 255, 255);
            // Back base bar & side ground bars
            drawWorldBox(postVc, entry, s, uBack - 0.04, 0.0, -hw, uBack + 0.04, 0.07, hw, light, 240, 240, 240);
            drawWorldBox(postVc, entry, s, u0, 0.0, -hw - 0.04, u1, 0.07, -hw + 0.04, light, 240, 240, 240);
            drawWorldBox(postVc, entry, s, u0, 0.0, hw - 0.04, u1, 0.07, hw + 0.04, light, 240, 240, 240);
            // Rear vertical & top support struts
            drawWorldBox(postVc, entry, s, uBack - 0.04, 0.0, -hw - 0.04, uBack + 0.04, gh, -hw + 0.04, light, 225, 225, 225);
            drawWorldBox(postVc, entry, s, uBack - 0.04, 0.0, hw - 0.04, uBack + 0.04, gh, hw + 0.04, light, 225, 225, 225);
            drawWorldBox(postVc, entry, s, u0, gh - 0.04, -hw - 0.04, u1, gh + 0.04, -hw + 0.04, light, 225, 225, 225);
            drawWorldBox(postVc, entry, s, u0, gh - 0.04, hw - 0.04, u1, gh + 0.04, hw + 0.04, light, 225, 225, 225);

            // 2. Classic flashing red Goal Lamp mounted above crossbar center
            long now = entity.getWorld() != null ? entity.getWorld().getTime() : 0L;
            boolean flashOn = entity.isLampLit(now) && ((now / 3L) % 2L == 0L);
            int lampLight = flashOn ? FULLBRIGHT : light;
            int lr = flashOn ? 255 : 115;
            int lg = flashOn ? 46 : 22;
            int lb = flashOn ? 38 : 24;
            drawWorldBox(postVc, entry, s, pMid - 0.12, gh + pr, -0.12, pMid + 0.12, gh + pr + 0.10, 0.12, light, 72, 76, 86);
            drawWorldBox(postVc, entry, s, pMid - 0.16, gh + pr + 0.10, -0.16, pMid + 0.16, gh + pr + 0.36, 0.16, lampLight, lr, lg, lb);

            // 3. White diamond mesh net (cutout, double-sided for inside/outside visibility)
            VertexConsumer netVc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(NET_TEX));
            drawNetQuad(netVc, entry, s, u0, 0.0, -hw, u1, gh, -hw, 0, 0, 1, light);
            drawNetQuad(netVc, entry, s, u0, 0.0, hw, u1, gh, hw, 0, 0, -1, light);
            drawNetQuad(netVc, entry, s, uBack, 0.0, -hw, uBack, gh, hw, -ds, 0, 0, light);
            drawNetQuad(netVc, entry, s, u0, gh, -hw, u1, gh, hw, 0, 1, 0, light);

        } finally {
            matrices.pop();
        }
    }

    private static void drawWorldBox(VertexConsumer vc, MatrixStack.Entry e, HockeyRinkSpec s,
                                     double u0, double y0, double w0, double u1, double y1, double w1,
                                     int light, int r, int g, int b) {
        float x0 = (float) Math.min(s.toWorldX(u0, w0), s.toWorldX(u1, w1));
        float x1 = (float) Math.max(s.toWorldX(u0, w0), s.toWorldX(u1, w1));
        float z0 = (float) Math.min(s.toWorldZ(u0, w0), s.toWorldZ(u1, w1));
        float z1 = (float) Math.max(s.toWorldZ(u0, w0), s.toWorldZ(u1, w1));
        float fy0 = (float) s.toWorldY(y0);
        float fy1 = (float) s.toWorldY(y1);
        // -Z / +Z / -X / +X / +Y / -Y
        q(vc, e, x0, fy0, z0, x0, fy1, z0, x1, fy1, z0, x1, fy0, z0, 0, 0, -1, light, r, g, b);
        q(vc, e, x1, fy0, z1, x1, fy1, z1, x0, fy1, z1, x0, fy0, z1, 0, 0, 1, light, r, g, b);
        q(vc, e, x0, fy0, z1, x0, fy1, z1, x0, fy1, z0, x0, fy0, z0, -1, 0, 0, light, r, g, b);
        q(vc, e, x1, fy0, z0, x1, fy1, z0, x1, fy1, z1, x1, fy0, z1, 1, 0, 0, light, r, g, b);
        q(vc, e, x0, fy1, z0, x0, fy1, z1, x1, fy1, z1, x1, fy1, z0, 0, 1, 0, light, r, g, b);
        q(vc, e, x0, fy0, z1, x0, fy0, z0, x1, fy0, z0, x1, fy0, z1, 0, -1, 0, light, r, g, b);
    }

    private static void q(VertexConsumer vc, MatrixStack.Entry e,
                          float ax, float ay, float az, float bx, float by, float bz,
                          float cx, float cy, float cz, float dx, float dy, float dz,
                          float nx, float ny, float nz, int light, int r, int g, int b) {
        vc.vertex(e.getPositionMatrix(), ax, ay, az).color(r, g, b, 255).texture(0, 1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), bx, by, bz).color(r, g, b, 255).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), cx, cy, cz).color(r, g, b, 255).texture(1, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), dx, dy, dz).color(r, g, b, 255).texture(1, 1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
    }

    private static void drawNetQuad(VertexConsumer vc, MatrixStack.Entry e, HockeyRinkSpec s,
                                    double u0, double y0, double w0, double u1, double y1, double w1,
                                    double nu, double ny, double nw, int light) {
        float x0 = (float) s.toWorldX(u0, w0), z0 = (float) s.toWorldZ(u0, w0);
        float x1 = (float) s.toWorldX(u1, w1), z1 = (float) s.toWorldZ(u1, w1);
        float fy0 = (float) s.toWorldY(y0), fy1 = (float) s.toWorldY(y1);
        float nx = (float) s.vecToWorldX(nu, nw);
        float nz = (float) s.vecToWorldZ(nu, nw);
        float fny = (float) ny;
        if (Math.abs(y1 - y0) < 1.0e-3) {
            // Roof plane (horizontal)
            float xa = (float) s.toWorldX(u0, w0), za = (float) s.toWorldZ(u0, w0);
            float xb = (float) s.toWorldX(u0, w1), zb = (float) s.toWorldZ(u0, w1);
            float xc = (float) s.toWorldX(u1, w1), zc = (float) s.toWorldZ(u1, w1);
            float xd = (float) s.toWorldX(u1, w0), zd = (float) s.toWorldZ(u1, w0);
            vc.vertex(e.getPositionMatrix(), xa, fy0, za).color(255, 255, 255, 235).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, fny, nz).next();
            vc.vertex(e.getPositionMatrix(), xb, fy0, zb).color(255, 255, 255, 235).texture(0, 3).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, fny, nz).next();
            vc.vertex(e.getPositionMatrix(), xc, fy0, zc).color(255, 255, 255, 235).texture(2, 3).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, fny, nz).next();
            vc.vertex(e.getPositionMatrix(), xd, fy0, zd).color(255, 255, 255, 235).texture(2, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, fny, nz).next();
        } else {
            float uRep = Math.abs(nu) > 0.5 ? 3.5F : 1.5F;
            vc.vertex(e.getPositionMatrix(), x0, fy0, z0).color(255, 255, 255, 235).texture(0, 2).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, fny, nz).next();
            vc.vertex(e.getPositionMatrix(), x0, fy1, z0).color(255, 255, 255, 235).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, fny, nz).next();
            vc.vertex(e.getPositionMatrix(), x1, fy1, z1).color(255, 255, 255, 235).texture(uRep, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, fny, nz).next();
            vc.vertex(e.getPositionMatrix(), x1, fy0, z1).color(255, 255, 255, 235).texture(uRep, 2).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, fny, nz).next();
        }
    }
}
