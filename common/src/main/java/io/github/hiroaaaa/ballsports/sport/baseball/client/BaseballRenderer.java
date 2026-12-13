package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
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

public final class BaseballRenderer extends EntityRenderer<BaseballEntity> {
	private static final Identifier TEXTURE = BallSportsMod.id("textures/entity/baseball.png");

	public BaseballRenderer(EntityRendererFactory.Context context) {
		super(context);
		shadowRadius = 0.09F;
	}

	@Override
	public Identifier getTexture(BaseballEntity entity) { return TEXTURE; }

	@Override
	public void render(BaseballEntity ball, float yaw, float partial, MatrixStack matrices,
			VertexConsumerProvider consumers, int light) {
		matrices.push();
		matrices.translate(0, 0.09, 0);
		PitchGuide guide = PitchGuide.visible(ball, partial);
		if (guide != null) guide.world(matrices.peek(), consumers, ball.getLerpedPos(partial));
		Vec3d axis = ball.spin().normalize();
		if (axis.lengthSquared() > 0) {
			matrices.multiply(new Quaternionf().rotationAxis((float) ball.phase(partial),
					(float) axis.x, (float) axis.y, (float) axis.z));
		}
		VertexConsumer buffer = consumers.getBuffer(RenderLayer.getEntitySolid(TEXTURE));
		for (int row = 0; row < 10; row++) {
			for (int col = 0; col < 20; col++) {
				vertex(buffer, matrices.peek(), col, row, light);
				vertex(buffer, matrices.peek(), col + 1, row, light);
				vertex(buffer, matrices.peek(), col + 1, row + 1, light);
				vertex(buffer, matrices.peek(), col, row + 1, light);
			}
		}
		matrices.pop();
		super.render(ball, yaw, partial, matrices, consumers, light);
	}

	private static void vertex(VertexConsumer buffer, MatrixStack.Entry entry, int col, int row, int light) {
		float u = col / 20F;
		float v = row / 10F;
		double radius = Math.sin(Math.PI * v);
		float x = (float) (radius * Math.cos(2 * Math.PI * u));
		float y = (float) Math.cos(Math.PI * v);
		float z = (float) (radius * Math.sin(2 * Math.PI * u));
		buffer.vertex(entry.getPositionMatrix(), x * 0.09F, y * 0.09F, z * 0.09F).color(255, 255, 255, 255)
				.texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry.getNormalMatrix(), x, y, z).next();
	}
}
