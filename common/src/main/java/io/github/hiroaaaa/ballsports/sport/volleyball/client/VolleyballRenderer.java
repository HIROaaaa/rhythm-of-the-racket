package io.github.hiroaaaa.ballsports.sport.volleyball.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleyballEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt;

public class VolleyballRenderer extends EntityRenderer<VolleyballEntity> {

	private static final Identifier TEXTURE = BallSportsMod.id("textures/entity/" + VolleyCourt.RULE.skin + ".png");
	private static final float VISUAL_RADIUS = .13F;
	private static final int LAT_RINGS = 24;
	private static final int LON_SEGMENTS = 48;

	public VolleyballRenderer(EntityRendererFactory.Context context) {
		super(context);
		this.shadowRadius = 0.09F;
		this.shadowOpacity = 0.30F;
	}

	@Override
	public boolean shouldRender(VolleyballEntity entity, net.minecraft.client.render.Frustum frustum,
								double x, double y, double z) {
		return entity != null && entity.shouldRender(x, y, z);
	}

	@Override
	public void render(VolleyballEntity entity, float yaw, float tickDelta, MatrixStack matrices,
					   VertexConsumerProvider vertexConsumers, int light) {
		matrices.push();

		float age = entity.age + tickDelta;
		if (entity.shot()==io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot.SERVE)
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(5*(float)Math.sin(age*.4)));
		if (io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.volleyballGlow())
			light = net.minecraft.client.render.LightmapTextureManager.MAX_LIGHT_COORDINATE;
		net.minecraft.util.math.Vec3d velocity = entity.getVelocity();
		matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)Math.atan2(velocity.x,velocity.z)));
		matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-entity.spin(tickDelta)));
		sphere(matrices,vertexConsumers,light,VISUAL_RADIUS);
		matrices.pop();
		super.render(entity,yaw,tickDelta,matrices,vertexConsumers,light);
	}

	public static void sphere(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int renderLight, float visualRadius) {
		MatrixStack.Entry entry = matrices.peek();
		VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(TEXTURE));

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

				emitSphereVertex(vc, entry, visualRadius, nx00, ny00, nz00, u0, v0, renderLight);
				emitSphereVertex(vc, entry, visualRadius, nx10, ny10, nz10, u0, v1, renderLight);
				emitSphereVertex(vc, entry, visualRadius, nx11, ny11, nz11, u1, v1, renderLight);
				emitSphereVertex(vc, entry, visualRadius, nx01, ny01, nz01, u1, v0, renderLight);
			}
		}

	}

	private static void emitSphereVertex(VertexConsumer vc, MatrixStack.Entry entry, float radius,
										 float nx, float ny, float nz, float u, float v, int light) {
		vc.vertex(entry.getPositionMatrix(), nx * radius, ny * radius, nz * radius)
				.color(255, 255, 255, 255)
				.texture(u, v)
				.overlay(OverlayTexture.DEFAULT_UV)
				.light(light)
				.normal(entry.getNormalMatrix(), nx, ny, nz).next();
	}

	@Override
	public Identifier getTexture(VolleyballEntity entity) {
		return TEXTURE;
	}
}
