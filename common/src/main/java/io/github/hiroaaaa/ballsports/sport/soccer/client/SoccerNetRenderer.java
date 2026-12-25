package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerNetDeform;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/**
 * Renders an entire soccer goal frame (matching exact CCD post/crossbar radii)
 * plus a subdivided translucent mesh net driven by SoccerNetDeform impact ripples.
 * Wide render bounding box is exposed for NeoForge 1.21.1 via NeoForgeSoccerGoalNetRenderer.
 */
public class SoccerNetRenderer implements BlockEntityRenderer<SoccerGoalNetBlockEntity> {
    private static final Identifier NET_TEX = BallSportsMod.id("textures/block/soccer_net.png");
    private static final Identifier POST_TEX = BallSportsMod.id("textures/block/soccer_post.png");

    private static final int BACK_COLS = 12;
    private static final int BACK_ROWS = 7;
    private static final int SIDE_COLS = 5;
    private static final int ROOF_ROWS = 5;

    public SoccerNetRenderer(BlockEntityRendererFactory.Context context) {
    }

    public Box getRenderBoundingBox(SoccerGoalNetBlockEntity entity) {
        return entity.computeRenderBoundingBox();
    }

    @Override
    public int getRenderDistance() {
        return 128;
    }

    @Override
    public void render(SoccerGoalNetBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light, int overlay) {
        if (entity == null || entity.getWorld() == null) {
            return;
        }
        SoccerFieldSpec spec = entity.fieldSpec();
        SoccerNetDeform deform = entity.deform();
        double nowTick = entity.getWorld().getTime() + tickDelta;
        int g = entity.goalSide();
        BlockPos anchor = entity.getPos();

        matrices.push();
        // Translate into world-centered pitch origin relative to the goal anchor block corner.
        matrices.translate(
                spec.originX - anchor.getX(),
                spec.originY - anchor.getY(),
                spec.originZ - anchor.getZ());
        MatrixStack.Entry entry = matrices.peek();

        // 1. Crisp white goalposts and crossbar aligned precisely to SoccerPhysics CCD capsules.
        double gu = g * spec.halfLength;
        double hw = spec.halfGoalWidth;
        double gh = spec.goalHeight;
        double pr = spec.postRadius;
        VertexConsumer postVc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(POST_TEX));
        drawPostBox(postVc, entry, spec, gu - pr, 0.0, -hw - pr, gu + pr, gh + pr, -hw + pr, light);
        drawPostBox(postVc, entry, spec, gu - pr, 0.0, hw - pr, gu + pr, gh + pr, hw + pr, light);
        drawPostBox(postVc, entry, spec, gu - pr, gh - pr, -hw - pr, gu + pr, gh + pr, hw + pr, light);

        // Support struts along back top/bottom corners.
        double backU = g * (spec.halfLength + spec.goalDepth);
        double uMin = Math.min(gu, backU);
        double uMax = Math.max(gu, backU);
        double sr = pr * 0.55;
        drawPostBox(postVc, entry, spec, uMin, gh - sr, -hw - sr, uMax, gh + sr, -hw + sr, light);
        drawPostBox(postVc, entry, spec, uMin, gh - sr, hw - sr, uMax, gh + sr, hw + sr, light);
        drawPostBox(postVc, entry, spec, backU - sr, 0.0, -hw - sr, backU + sr, gh + sr, -hw + sr, light);
        drawPostBox(postVc, entry, spec, backU - sr, 0.0, hw - sr, backU + sr, gh + sr, hw + sr, light);
        drawPostBox(postVc, entry, spec, backU - sr, gh - sr, -hw - sr, backU + sr, gh + sr, hw + sr, light);

        // 2. Subdivided deformable translucent mesh net.
        VertexConsumer netVc = vertexConsumers.getBuffer(RenderLayer.getEntityTranslucent(NET_TEX));
        // Back net (fixed u = backU, bulges outward along g)
        for (int r = 0; r < BACK_ROWS; r++) {
            float v0 = r / (float) BACK_ROWS;
            float v1 = (r + 1) / (float) BACK_ROWS;
            double y0 = gh * v0;
            double y1 = gh * v1;
            for (int c = 0; c < BACK_COLS; c++) {
                float u0 = c / (float) BACK_COLS;
                float u1 = (c + 1) / (float) BACK_COLS;
                double w0 = -hw + (2.0 * hw) * u0;
                double w1 = -hw + (2.0 * hw) * u1;

                double d00 = deform.displacement(backU, y0, w0, edgePinBack(u0, v0), nowTick);
                double d10 = deform.displacement(backU, y0, w1, edgePinBack(u1, v0), nowTick);
                double d11 = deform.displacement(backU, y1, w1, edgePinBack(u1, v1), nowTick);
                double d01 = deform.displacement(backU, y1, w0, edgePinBack(u0, v1), nowTick);

                emitNetQuad(netVc, entry, spec,
                        backU + g * d00, y0, w0, u0 * BACK_COLS * 0.5F, v0 * BACK_ROWS * 0.5F,
                        backU + g * d10, y0, w1, u1 * BACK_COLS * 0.5F, v0 * BACK_ROWS * 0.5F,
                        backU + g * d11, y1, w1, u1 * BACK_COLS * 0.5F, v1 * BACK_ROWS * 0.5F,
                        backU + g * d01, y1, w0, u0 * BACK_COLS * 0.5F, v1 * BACK_ROWS * 0.5F,
                        -g, 0.0F, 0.0F, light);
            }
        }

        // Left & right side nets (fixed w = ±hw, bulge outward along sign)
        for (int sideSign = -1; sideSign <= 1; sideSign += 2) {
            double ws = sideSign * hw;
            for (int r = 0; r < BACK_ROWS; r++) {
                float tv0 = r / (float) BACK_ROWS;
                float tv1 = (r + 1) / (float) BACK_ROWS;
                double y0 = gh * tv0;
                double y1 = gh * tv1;
                for (int c = 0; c < SIDE_COLS; c++) {
                    float tu0 = c / (float) SIDE_COLS;
                    float tu1 = (c + 1) / (float) SIDE_COLS;
                    double lu0 = gu + (backU - gu) * tu0;
                    double lu1 = gu + (backU - gu) * tu1;

                    double d00 = deform.displacement(lu0, y0, ws, edgePinSide(tu0, tv0), nowTick);
                    double d10 = deform.displacement(lu1, y0, ws, edgePinSide(tu1, tv0), nowTick);
                    double d11 = deform.displacement(lu1, y1, ws, edgePinSide(tu1, tv1), nowTick);
                    double d01 = deform.displacement(lu0, y1, ws, edgePinSide(tu0, tv1), nowTick);

                    emitNetQuad(netVc, entry, spec,
                            lu0, y0, ws + sideSign * d00, tu0 * SIDE_COLS * 0.5F, tv0 * BACK_ROWS * 0.5F,
                            lu1, y0, ws + sideSign * d10, tu1 * SIDE_COLS * 0.5F, tv0 * BACK_ROWS * 0.5F,
                            lu1, y1, ws + sideSign * d11, tu1 * SIDE_COLS * 0.5F, tv1 * BACK_ROWS * 0.5F,
                            lu0, y1, ws + sideSign * d01, tu0 * SIDE_COLS * 0.5F, tv1 * BACK_ROWS * 0.5F,
                            0.0F, 0.0F, -sideSign, light);
                }
            }
        }

        // Top roof net (fixed y = gh, bulges upward)
        for (int r = 0; r < ROOF_ROWS; r++) {
            float tr0 = r / (float) ROOF_ROWS;
            float tr1 = (r + 1) / (float) ROOF_ROWS;
            double lu0 = gu + (backU - gu) * tr0;
            double lu1 = gu + (backU - gu) * tr1;
            for (int c = 0; c < BACK_COLS; c++) {
                float tc0 = c / (float) BACK_COLS;
                float tc1 = (c + 1) / (float) BACK_COLS;
                double w0 = -hw + (2.0 * hw) * tc0;
                double w1 = -hw + (2.0 * hw) * tc1;

                double d00 = deform.displacement(lu0, gh, w0, edgePinBack(tc0, tr0), nowTick);
                double d10 = deform.displacement(lu0, gh, w1, edgePinBack(tc1, tr0), nowTick);
                double d11 = deform.displacement(lu1, gh, w1, edgePinBack(tc1, tr1), nowTick);
                double d01 = deform.displacement(lu1, gh, w0, edgePinBack(tc0, tr1), nowTick);

                emitNetQuad(netVc, entry, spec,
                        lu0, gh + d00, w0, tc0 * BACK_COLS * 0.5F, tr0 * ROOF_ROWS * 0.5F,
                        lu0, gh + d10, w1, tc1 * BACK_COLS * 0.5F, tr0 * ROOF_ROWS * 0.5F,
                        lu1, gh + d11, w1, tc1 * BACK_COLS * 0.5F, tr1 * ROOF_ROWS * 0.5F,
                        lu1, gh + d01, w0, tc0 * BACK_COLS * 0.5F, tr1 * ROOF_ROWS * 0.5F,
                        0.0F, -1.0F, 0.0F, light);
            }
        }

        matrices.pop();
    }

    private static double edgePinBack(double u, double v) {
        double edge = Math.min(Math.min(u, 1.0 - u), Math.min(v, 1.0 - v));
        return Math.min(1.0, edge * 3.5);
    }

    private static double edgePinSide(double tu, double tv) {
        double edge = Math.min(Math.min(tu, 1.0 - tu), Math.min(tv, 1.0 - tv));
        return Math.min(1.0, edge * 3.5);
    }

    private static void emitNetQuad(VertexConsumer vc, MatrixStack.Entry entry, SoccerFieldSpec spec,
                                    double au, double ay, double aw, float auTex, float avTex,
                                    double bu, double by, double bw, float buTex, float bvTex,
                                    double cu, double cy, double cw, float cuTex, float cvTex,
                                    double du, double dy, double dw, float duTex, float dvTex,
                                    float nu, float ny, float nw, int light) {
        float ax = (float) (spec.alongX ? au : aw), az = (float) (spec.alongX ? aw : au);
        float bx = (float) (spec.alongX ? bu : bw), bz = (float) (spec.alongX ? bw : bu);
        float cx = (float) (spec.alongX ? cu : cw), cz = (float) (spec.alongX ? cw : cu);
        float dx = (float) (spec.alongX ? du : dw), dz = (float) (spec.alongX ? dw : du);
        float nx = spec.alongX ? nu : nw;
        float nz = spec.alongX ? nw : nu;

        // Front & back faces so net reads cleanly from inside and outside the goal.
        vc.vertex(entry, ax, (float) ay, az).color(255, 255, 255, 215).texture(auTex, avTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, bx, (float) by, bz).color(255, 255, 255, 215).texture(buTex, bvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, cx, (float) cy, cz).color(255, 255, 255, 215).texture(cuTex, cvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, dx, (float) dy, dz).color(255, 255, 255, 215).texture(duTex, dvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);

        vc.vertex(entry, dx, (float) dy, dz).color(255, 255, 255, 215).texture(duTex, dvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, -nx, -ny, -nz);
        vc.vertex(entry, cx, (float) cy, cz).color(255, 255, 255, 215).texture(cuTex, cvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, -nx, -ny, -nz);
        vc.vertex(entry, bx, (float) by, bz).color(255, 255, 255, 215).texture(buTex, bvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, -nx, -ny, -nz);
        vc.vertex(entry, ax, (float) ay, az).color(255, 255, 255, 215).texture(auTex, avTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, -nx, -ny, -nz);
    }

    private static void drawPostBox(VertexConsumer vc, MatrixStack.Entry entry, SoccerFieldSpec spec,
                                    double u0, double y0, double w0,
                                    double u1, double y1, double w1, int light) {
        float x0 = (float) (spec.alongX ? u0 : w0);
        float x1 = (float) (spec.alongX ? u1 : w1);
        float z0 = (float) (spec.alongX ? w0 : u0);
        float z1 = (float) (spec.alongX ? w1 : u1);
        if (x0 > x1) { float t = x0; x0 = x1; x1 = t; }
        if (z0 > z1) { float t = z0; z0 = z1; z1 = t; }
        float fy0 = (float) y0;
        float fy1 = (float) y1;

        boxQuad(vc, entry, x0, fy0, z0, x1, fy0, z0, x1, fy0, z1, x0, fy0, z1, 0, -1, 0, light);
        boxQuad(vc, entry, x0, fy1, z1, x1, fy1, z1, x1, fy1, z0, x0, fy1, z0, 0, 1, 0, light);
        boxQuad(vc, entry, x0, fy0, z0, x0, fy1, z0, x1, fy1, z0, x1, fy0, z0, 0, 0, -1, light);
        boxQuad(vc, entry, x1, fy0, z1, x1, fy1, z1, x0, fy1, z1, x0, fy0, z1, 0, 0, 1, light);
        boxQuad(vc, entry, x0, fy0, z1, x0, fy1, z1, x0, fy1, z0, x0, fy0, z0, -1, 0, 0, light);
        boxQuad(vc, entry, x1, fy0, z0, x1, fy1, z0, x1, fy1, z1, x1, fy0, z1, 1, 0, 0, light);
    }

    private static void boxQuad(VertexConsumer vc, MatrixStack.Entry entry,
                                float ax, float ay, float az,
                                float bx, float by, float bz,
                                float cx, float cy, float cz,
                                float dx, float dy, float dz,
                                float nx, float ny, float nz, int light) {
        vc.vertex(entry, ax, ay, az).color(250, 250, 252, 255).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, bx, by, bz).color(250, 250, 252, 255).texture(1, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, cx, cy, cz).color(250, 250, 252, 255).texture(1, 1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, dx, dy, dz).color(250, 250, 252, 255).texture(0, 1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
    }
}
