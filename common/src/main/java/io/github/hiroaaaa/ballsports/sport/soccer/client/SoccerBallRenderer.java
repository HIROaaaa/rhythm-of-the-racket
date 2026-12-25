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
    private static final int LAT_RINGS = 10;
    private static final int LON_SEGMENTS = 16;
    private static final int VERT_COUNT = LAT_RINGS * LON_SEGMENTS * 4;

    // Precomputed unit-sphere vertex tables: zero per-frame Math.sin/Math.cos and zero heap allocations.
    private static final float[] SPHERE_PX = new float[VERT_COUNT];
    private static final float[] SPHERE_PY = new float[VERT_COUNT];
    private static final float[] SPHERE_PZ = new float[VERT_COUNT];
    private static final float[] SPHERE_NX = new float[VERT_COUNT];
    private static final float[] SPHERE_NY = new float[VERT_COUNT];
    private static final float[] SPHERE_NZ = new float[VERT_COUNT];
    private static final float[] SPHERE_U = new float[VERT_COUNT];
    private static final float[] SPHERE_V = new float[VERT_COUNT];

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
        matrices.push();
        matrices.translate(0.0, VISUAL_RADIUS, 0.0);
        matrices.multiply(entity.interpolatedSpin(tickDelta, rotScratch));

        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntitySolid(TEXTURE));

        for (int i = 0; i < VERT_COUNT; i++) {
            vc.vertex(entry, SPHERE_PX[i], SPHERE_PY[i], SPHERE_PZ[i])
                    .color(255, 255, 255, 255)
                    .texture(SPHERE_U[i], SPHERE_V[i])
                    .overlay(OverlayTexture.DEFAULT_UV)
                    .light(light)
                    .normal(entry, SPHERE_NX[i], SPHERE_NY[i], SPHERE_NZ[i]);
        }
        matrices.pop();
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }
}
