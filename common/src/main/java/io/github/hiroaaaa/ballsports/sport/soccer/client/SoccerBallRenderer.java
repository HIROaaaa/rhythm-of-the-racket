package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;

/**
 * Renders the soccer ball with classic black-and-white panels, gimbal-lock-free
 * quaternion rolling, a precomputed ground possession ring, and a lightweight
 * charge direction bar (zero per-frame trig and zero heap allocations).
 */
public final class SoccerBallRenderer extends EntityRenderer<SoccerBallEntity> {
    private static final Identifier TEXTURE = BallSportsMod.id("textures/entity/soccer_ball.png");
    private static final Identifier RING_TEXTURE = BallSportsMod.id("textures/block/soccer_post.png");
    private static final float VISUAL_RADIUS = 0.19F;
    private static final int LAT_RINGS = 10;
    private static final int LON_SEGMENTS = 16;
    private static final int VERT_COUNT = LAT_RINGS * LON_SEGMENTS * 4;
    private static final int RING_SEGMENTS = 16;
    private static final float RING_INNER_R = 0.25F;
    private static final float RING_OUTER_R = 0.34F;
    private static final float RING_Y = 0.024F;

    // Precomputed unit-sphere vertex tables: zero per-frame Math.sin/Math.cos and zero heap allocations.
    private static final float[] SPHERE_PX = new float[VERT_COUNT];
    private static final float[] SPHERE_PY = new float[VERT_COUNT];
    private static final float[] SPHERE_PZ = new float[VERT_COUNT];
    private static final float[] SPHERE_NX = new float[VERT_COUNT];
    private static final float[] SPHERE_NY = new float[VERT_COUNT];
    private static final float[] SPHERE_NZ = new float[VERT_COUNT];
    private static final float[] SPHERE_U = new float[VERT_COUNT];
    private static final float[] SPHERE_V = new float[VERT_COUNT];

    // Precomputed ground possession ring circle coordinates (zero per-frame trig).
    private static final float[] RING_IN_X = new float[RING_SEGMENTS + 1];
    private static final float[] RING_IN_Z = new float[RING_SEGMENTS + 1];
    private static final float[] RING_OUT_X = new float[RING_SEGMENTS + 1];
    private static final float[] RING_OUT_Z = new float[RING_SEGMENTS + 1];

    private final Quaternionf rotScratch = new Quaternionf();

    static {
        int idx = 0;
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
                float c0 = (float) Math.cos(phi0);
                float s0 = (float) Math.sin(phi0);
                float c1 = (float) Math.cos(phi1);
                float s1 = (float) Math.sin(phi1);
                float u0 = (float) lon / LON_SEGMENTS;
                float u1 = (float) (lon + 1) / LON_SEGMENTS;

                idx = storeVert(idx, sin0 * c0, cos0, sin0 * s0, u0, v0);
                idx = storeVert(idx, sin1 * c0, cos1, sin1 * s0, u0, v1);
                idx = storeVert(idx, sin1 * c1, cos1, sin1 * s1, u1, v1);
                idx = storeVert(idx, sin0 * c1, cos0, sin0 * s1, u1, v0);
            }
        }
        for (int s = 0; s <= RING_SEGMENTS; s++) {
            double a = (2.0 * Math.PI * s) / RING_SEGMENTS;
            float cs = (float) Math.cos(a);
            float sn = (float) Math.sin(a);
            RING_IN_X[s] = cs * RING_INNER_R;
            RING_IN_Z[s] = sn * RING_INNER_R;
            RING_OUT_X[s] = cs * RING_OUTER_R;
            RING_OUT_Z[s] = sn * RING_OUTER_R;
        }
    }

    private static int storeVert(int idx, float nx, float ny, float nz, float u, float v) {
        SPHERE_NX[idx] = nx;
        SPHERE_NY[idx] = ny;
        SPHERE_NZ[idx] = nz;
        SPHERE_PX[idx] = nx * VISUAL_RADIUS;
        SPHERE_PY[idx] = ny * VISUAL_RADIUS;
        SPHERE_PZ[idx] = nz * VISUAL_RADIUS;
        SPHERE_U[idx] = u;
        SPHERE_V[idx] = v;
        return idx + 1;
    }

    public static int vertexCount() {
        return VERT_COUNT;
    }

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
        Vec3d visual = SoccerCloseupCamera.visualCenter(entity, tickDelta);
        matrices.push();
        try {
            if (visual != null) {
                Vec3d offset = visual.subtract(entity.getLerpedPos(tickDelta));
                matrices.translate(offset.x, offset.y, offset.z);
            } else matrices.translate(0.0, VISUAL_RADIUS, 0.0);
            matrices.multiply(entity.interpolatedSpin(tickDelta, rotScratch));

            MatrixStack.Entry entry = matrices.peek();
            VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(TEXTURE));

            for (int i = 0; i < VERT_COUNT; i++) {
                vc.vertex(entry.getPositionMatrix(), SPHERE_PX[i], SPHERE_PY[i], SPHERE_PZ[i])
                        .color(255, 255, 255, 255)
                        .texture(SPHERE_U[i], SPHERE_V[i])
                        .overlay(OverlayTexture.DEFAULT_UV)
                        .light(light)
                        .normal(entry.getNormalMatrix(), SPHERE_NX[i], SPHERE_NY[i], SPHERE_NZ[i]).next();
            }
        } finally {
            matrices.pop();
        }
        if (visual == null) renderGroundIndicators(entity, tickDelta, matrices, vertexConsumers, light);
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }

    private static void renderGroundIndicators(SoccerBallEntity entity, float tickDelta,
                                               MatrixStack matrices,
                                               VertexConsumerProvider vertexConsumers, int light) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null) {
            return;
        }
        int carrierId = entity.carrierEntityId();
        boolean localCarrier = carrierId >= 0 && carrierId == mc.player.getId();
        boolean chargingThis = SoccerClient.isCharging() && SoccerClient.targetBallId() == entity.getId();
        boolean kickableNear = carrierId < 0 && entity.squaredDistanceTo(mc.player) <= 16.0;
        if (carrierId < 0 && !chargingThis && !kickableNear) {
            return;
        }

        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityTranslucent(RING_TEXTURE));

        int r;
        int g;
        int b;
        int a;
        if (localCarrier) {
            byte mode = entity.packedMode();
            if (mode == 1) {
                r = 250; g = 218; b = 78; a = 155; // Shield gold
            } else if (mode == 3) {
                r = 66; g = 205; b = 255; a = 160; // Sprint knock cyan
            } else {
                r = 74; g = 232; b = 138; a = 155; // Normal dribble emerald
            }
        } else if (carrierId >= 0) {
            r = 250; g = 112; b = 102; a = 135; // Opponent/other carrier coral
        } else {
            r = 210; g = 238; b = 255; a = 82; // Free ball within kick range
        }

        for (int s = 0; s < RING_SEGMENTS; s++) {
            float ix0 = RING_IN_X[s];
            float iz0 = RING_IN_Z[s];
            float ix1 = RING_IN_X[s + 1];
            float iz1 = RING_IN_Z[s + 1];
            float ox0 = RING_OUT_X[s];
            float oz0 = RING_OUT_Z[s];
            float ox1 = RING_OUT_X[s + 1];
            float oz1 = RING_OUT_Z[s + 1];

            vc.vertex(entry.getPositionMatrix(), ix0, RING_Y, iz0).color(r, g, b, a).texture(0.0F, 0.0F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
            vc.vertex(entry.getPositionMatrix(), ox0, RING_Y, oz0).color(r, g, b, a).texture(1.0F, 0.0F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
            vc.vertex(entry.getPositionMatrix(), ox1, RING_Y, oz1).color(r, g, b, a).texture(1.0F, 1.0F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
            vc.vertex(entry.getPositionMatrix(), ix1, RING_Y, iz1).color(r, g, b, a).texture(0.0F, 1.0F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
        }

        if (chargingThis) {
            Vec3d look = mc.player.getRotationVec(tickDelta);
            double horizLen = Math.sqrt(look.x * look.x + look.z * look.z);
            if (horizLen > 1.0e-4) {
                float fx = (float) (look.x / horizLen);
                float fz = (float) (look.z / horizLen);
                float rx = -fz;
                float rz = fx;
                float ratio = SoccerClient.chargeRatio();
                float start = RING_OUTER_R + 0.06F;
                float len = 0.42F + 0.85F * ratio;
                float end = start + len;
                float halfW = 0.075F;
                float y = RING_Y + 0.008F;

                int ar;
                int ag;
                int ab;
                if (SoccerClient.isChargingPass()) {
                    ar = 56; ag = 230; ab = 142;
                } else if (SoccerClient.isChargingLob()) {
                    ar = 196; ag = 148; ab = 255;
                } else if (ratio < 0.5F) {
                    ar = 56; ag = 189; ab = 248;
                } else if (ratio < 0.85F) {
                    ar = 255; ag = 200; ab = 61;
                } else {
                    ar = 255; ag = 90; ab = 78;
                }
                int aa = 190;

                float ax = fx * start - rx * halfW;
                float az = fz * start - rz * halfW;
                float bx = fx * start + rx * halfW;
                float bz = fz * start + rz * halfW;
                float cx = fx * end + rx * (halfW * 0.45F);
                float cz = fz * end + rz * (halfW * 0.45F);
                float dx = fx * end - rx * (halfW * 0.45F);
                float dz = fz * end - rz * (halfW * 0.45F);

                vc.vertex(entry.getPositionMatrix(), ax, y, az).color(ar, ag, ab, aa).texture(0.0F, 0.0F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
                vc.vertex(entry.getPositionMatrix(), bx, y, bz).color(ar, ag, ab, aa).texture(1.0F, 0.0F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
                vc.vertex(entry.getPositionMatrix(), cx, y, cz).color(ar, ag, ab, aa).texture(1.0F, 1.0F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
                vc.vertex(entry.getPositionMatrix(), dx, y, dz).color(ar, ag, ab, aa).texture(0.0F, 1.0F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
            }
        }
    }
}
