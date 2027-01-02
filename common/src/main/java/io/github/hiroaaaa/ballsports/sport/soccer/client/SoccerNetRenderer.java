package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerNetDeform;
import java.util.Collection;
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
 * Renders an entire soccer goal frame (matching exact CCD post/crossbar radii)
 * plus a subdivided translucent mesh net driven by SoccerNetDeform impact ripples.
 */
public class SoccerNetRenderer implements BlockEntityRenderer<SoccerGoalNetBlockEntity> {
    private static final Identifier NET_TEX = BallSportsMod.id("textures/block/soccer_net.png");
    private static final Identifier POST_TEX = BallSportsMod.id("textures/block/soccer_post.png");

    private static final int BACK_COLS = 12;
    private static final int BACK_ROWS = 7;
    private static final int SIDE_COLS = 5;
    private static final int ROOF_ROWS = 5;

    private static final SoccerNetDeform.RippleFrame RIPPLE_FRAME = new SoccerNetDeform.RippleFrame();
    private static final float[] BACK_DISP = new float[(BACK_ROWS + 1) * (BACK_COLS + 1)];
    private static final float[] SIDE_DISP = new float[(BACK_ROWS + 1) * (SIDE_COLS + 1)];
    private static final float[] ROOF_DISP = new float[(ROOF_ROWS + 1) * (BACK_COLS + 1)];

    /** Ensures only one anchor BlockEntity per (pitch, goalSide) renders a full goal cage. */
    public static boolean isMasterAnchor(BlockPos selfPos, SoccerFieldSpec selfSpec, int selfGoalSide,
                                         Collection<SoccerGoalNetBlockEntity> tracked) {
        if (selfPos == null || selfSpec == null || tracked == null || tracked.size() <= 1) {
            return true;
        }
        long selfKey = selfPos.asLong();
        for (SoccerGoalNetBlockEntity other : tracked) {
            if (other == null || other.isRemoved()) {
                continue;
            }
            if (other.getPos().equals(selfPos)) {
                continue;
            }
            if (other.goalSide() == selfGoalSide && selfSpec.samePitch(other.fieldSpec())) {
                if (other.getPos().asLong() < selfKey) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Returns the number of net quads emitted (4 flat panels = 8 double-sided quads when idle). */
    public static int netQuadCount(boolean deformActive) {
        if (!deformActive) {
            return 4;
        }
        return BACK_COLS * BACK_ROWS + 2 * SIDE_COLS * BACK_ROWS + BACK_COLS * ROOF_ROWS;
    }

    public SoccerNetRenderer(BlockEntityRendererFactory.Context context) {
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
        int g = entity.goalSide();
        BlockPos anchor = entity.getPos();
        if (!isMasterAnchor(anchor, spec, g, Soccer.trackedGoals(entity.getWorld()))) {
            return;
        }
        SoccerNetDeform deform = entity.deform();
        double nowTick = entity.getWorld().getTime() + tickDelta;
        boolean hasRipple = deform.prepareFrame(nowTick, RIPPLE_FRAME);

        matrices.push();
        try {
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

            // 2. Translucent mesh net: 4 flat panels when idle (zero exp/sin), subdivided grid only during ripple.
            VertexConsumer netVc = vertexConsumers.getBuffer(RenderLayer.getEntityTranslucent(NET_TEX));
            if (!hasRipple) {
                float backUMax = BACK_COLS * 0.5F;
                float backVMax = BACK_ROWS * 0.5F;
                float sideUMax = SIDE_COLS * 0.5F;
                float roofVMax = ROOF_ROWS * 0.5F;
                // Back panel
                emitNetQuad(netVc, entry, spec,
                        backU, 0.0, -hw, 0.0F, 0.0F,
                        backU, 0.0, hw, backUMax, 0.0F,
                        backU, gh, hw, backUMax, backVMax,
                        backU, gh, -hw, 0.0F, backVMax,
                        -g, 0.0F, 0.0F, light);
                // Left & right side panels
                emitNetQuad(netVc, entry, spec,
                        gu, 0.0, -hw, 0.0F, 0.0F,
                        backU, 0.0, -hw, sideUMax, 0.0F,
                        backU, gh, -hw, sideUMax, backVMax,
                        gu, gh, -hw, 0.0F, backVMax,
                        0.0F, 0.0F, 1.0F, light);
                emitNetQuad(netVc, entry, spec,
                        gu, 0.0, hw, 0.0F, 0.0F,
                        backU, 0.0, hw, sideUMax, 0.0F,
                        backU, gh, hw, sideUMax, backVMax,
                        gu, gh, hw, 0.0F, backVMax,
                        0.0F, 0.0F, -1.0F, light);
                // Top roof panel
                emitNetQuad(netVc, entry, spec,
                        gu, gh, -hw, 0.0F, 0.0F,
                        gu, gh, hw, backUMax, 0.0F,
                        backU, gh, hw, backUMax, roofVMax,
                        backU, gh, -hw, 0.0F, roofVMax,
                        0.0F, -1.0F, 0.0F, light);
            } else {
                // Precompute shared vertex grid displacements once per corner (4x fewer exp calls).
                int backStride = BACK_COLS + 1;
                for (int r = 0; r <= BACK_ROWS; r++) {
                    double v = r / (double) BACK_ROWS;
                    double y = gh * v;
                    for (int c = 0; c <= BACK_COLS; c++) {
                        double u = c / (double) BACK_COLS;
                        double w = -hw + (2.0 * hw) * u;
                        BACK_DISP[r * backStride + c] = (float) SoccerNetDeform.displacementFromFrame(
                                backU, y, w, edgePinBack(u, v), RIPPLE_FRAME);
                    }
                }
                for (int r = 0; r < BACK_ROWS; r++) {
                    float v0 = r / (float) BACK_ROWS;
                    float v1 = (r + 1) / (float) BACK_ROWS;
                    double y0 = gh * v0;
                    double y1 = gh * v1;
                    int row0 = r * backStride;
                    int row1 = (r + 1) * backStride;
                    for (int c = 0; c < BACK_COLS; c++) {
                        float u0 = c / (float) BACK_COLS;
                        float u1 = (c + 1) / (float) BACK_COLS;
                        double w0 = -hw + (2.0 * hw) * u0;
                        double w1 = -hw + (2.0 * hw) * u1;
                        emitNetQuad(netVc, entry, spec,
                                backU + g * BACK_DISP[row0 + c], y0, w0, u0 * BACK_COLS * 0.5F, v0 * BACK_ROWS * 0.5F,
                                backU + g * BACK_DISP[row0 + c + 1], y0, w1, u1 * BACK_COLS * 0.5F, v0 * BACK_ROWS * 0.5F,
                                backU + g * BACK_DISP[row1 + c + 1], y1, w1, u1 * BACK_COLS * 0.5F, v1 * BACK_ROWS * 0.5F,
                                backU + g * BACK_DISP[row1 + c], y1, w0, u0 * BACK_COLS * 0.5F, v1 * BACK_ROWS * 0.5F,
                                -g, 0.0F, 0.0F, light);
                    }
                }

                int sideStride = SIDE_COLS + 1;
                for (int sideSign = -1; sideSign <= 1; sideSign += 2) {
                    double ws = sideSign * hw;
                    for (int r = 0; r <= BACK_ROWS; r++) {
                        double tv = r / (double) BACK_ROWS;
                        double y = gh * tv;
                        for (int c = 0; c <= SIDE_COLS; c++) {
                            double tu = c / (double) SIDE_COLS;
                            double lu = gu + (backU - gu) * tu;
                            SIDE_DISP[r * sideStride + c] = (float) SoccerNetDeform.displacementFromFrame(
                                    lu, y, ws, edgePinSide(tu, tv), RIPPLE_FRAME);
                        }
                    }
                    for (int r = 0; r < BACK_ROWS; r++) {
                        float tv0 = r / (float) BACK_ROWS;
                        float tv1 = (r + 1) / (float) BACK_ROWS;
                        double y0 = gh * tv0;
                        double y1 = gh * tv1;
                        int row0 = r * sideStride;
                        int row1 = (r + 1) * sideStride;
                        for (int c = 0; c < SIDE_COLS; c++) {
                            float tu0 = c / (float) SIDE_COLS;
                            float tu1 = (c + 1) / (float) SIDE_COLS;
                            double lu0 = gu + (backU - gu) * tu0;
                            double lu1 = gu + (backU - gu) * tu1;
                            emitNetQuad(netVc, entry, spec,
                                    lu0, y0, ws + sideSign * SIDE_DISP[row0 + c], tu0 * SIDE_COLS * 0.5F, tv0 * BACK_ROWS * 0.5F,
                                    lu1, y0, ws + sideSign * SIDE_DISP[row0 + c + 1], tu1 * SIDE_COLS * 0.5F, tv0 * BACK_ROWS * 0.5F,
                                    lu1, y1, ws + sideSign * SIDE_DISP[row1 + c + 1], tu1 * SIDE_COLS * 0.5F, tv1 * BACK_ROWS * 0.5F,
                                    lu0, y1, ws + sideSign * SIDE_DISP[row1 + c], tu0 * SIDE_COLS * 0.5F, tv1 * BACK_ROWS * 0.5F,
                                    0.0F, 0.0F, -sideSign, light);
                        }
                    }
                }

                for (int r = 0; r <= ROOF_ROWS; r++) {
                    double tr = r / (double) ROOF_ROWS;
                    double lu = gu + (backU - gu) * tr;
                    for (int c = 0; c <= BACK_COLS; c++) {
                        double tc = c / (double) BACK_COLS;
                        double w = -hw + (2.0 * hw) * tc;
                        ROOF_DISP[r * backStride + c] = (float) SoccerNetDeform.displacementFromFrame(
                                lu, gh, w, edgePinBack(tc, tr), RIPPLE_FRAME);
                    }
                }
                for (int r = 0; r < ROOF_ROWS; r++) {
                    float tr0 = r / (float) ROOF_ROWS;
                    float tr1 = (r + 1) / (float) ROOF_ROWS;
                    double lu0 = gu + (backU - gu) * tr0;
                    double lu1 = gu + (backU - gu) * tr1;
                    int row0 = r * backStride;
                    int row1 = (r + 1) * backStride;
                    for (int c = 0; c < BACK_COLS; c++) {
                        float tc0 = c / (float) BACK_COLS;
                        float tc1 = (c + 1) / (float) BACK_COLS;
                        double w0 = -hw + (2.0 * hw) * tc0;
                        double w1 = -hw + (2.0 * hw) * tc1;
                        emitNetQuad(netVc, entry, spec,
                                lu0, gh + ROOF_DISP[row0 + c], w0, tc0 * BACK_COLS * 0.5F, tr0 * ROOF_ROWS * 0.5F,
                                lu0, gh + ROOF_DISP[row0 + c + 1], w1, tc1 * BACK_COLS * 0.5F, tr0 * ROOF_ROWS * 0.5F,
                                lu1, gh + ROOF_DISP[row1 + c + 1], w1, tc1 * BACK_COLS * 0.5F, tr1 * ROOF_ROWS * 0.5F,
                                lu1, gh + ROOF_DISP[row1 + c], w0, tc0 * BACK_COLS * 0.5F, tr1 * ROOF_ROWS * 0.5F,
                                0.0F, -1.0F, 0.0F, light);
                    }
                }
            }

        } finally {
            matrices.pop();
        }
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
        vc.vertex(entry.getPositionMatrix(), ax, (float) ay, az).color(255, 255, 255, 215).texture(auTex, avTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(entry.getPositionMatrix(), bx, (float) by, bz).color(255, 255, 255, 215).texture(buTex, bvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(entry.getPositionMatrix(), cx, (float) cy, cz).color(255, 255, 255, 215).texture(cuTex, cvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(entry.getPositionMatrix(), dx, (float) dy, dz).color(255, 255, 255, 215).texture(duTex, dvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();

        vc.vertex(entry.getPositionMatrix(), dx, (float) dy, dz).color(255, 255, 255, 215).texture(duTex, dvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), -nx, -ny, -nz).next();
        vc.vertex(entry.getPositionMatrix(), cx, (float) cy, cz).color(255, 255, 255, 215).texture(cuTex, cvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), -nx, -ny, -nz).next();
        vc.vertex(entry.getPositionMatrix(), bx, (float) by, bz).color(255, 255, 255, 215).texture(buTex, bvTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), -nx, -ny, -nz).next();
        vc.vertex(entry.getPositionMatrix(), ax, (float) ay, az).color(255, 255, 255, 215).texture(auTex, avTex).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), -nx, -ny, -nz).next();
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
        vc.vertex(entry.getPositionMatrix(), ax, ay, az).color(250, 250, 252, 255).texture(0, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(entry.getPositionMatrix(), bx, by, bz).color(250, 250, 252, 255).texture(1, 0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(entry.getPositionMatrix(), cx, cy, cz).color(250, 250, 252, 255).texture(1, 1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(entry.getPositionMatrix(), dx, dy, dz).color(250, 250, 252, 255).texture(0, 1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), nx, ny, nz).next();
    }
}
