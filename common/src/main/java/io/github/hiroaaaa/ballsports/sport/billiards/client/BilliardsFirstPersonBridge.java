package io.github.hiroaaaa.ballsports.sport.billiards.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerModelPart;
import net.minecraft.util.Arm;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;

final class BilliardsFirstPersonBridge {
	private static ModelPart classic;
	private static ModelPart slim;

	private BilliardsFirstPersonBridge() {
	}

	static void render(MatrixStack matrices, VertexConsumerProvider vertices, int light, BilliardsCuePose pose) {
		MinecraftClient client = MinecraftClient.getInstance();
		AbstractClientPlayerEntity player = client.player;
		if (player == null || client.getCameraEntity() != player || !client.options.getPerspective().isFirstPerson()) {
			return;
		}
		boolean slimSkin = player.getSkinTextures().model().getName().equals("slim");
		ModelPart model;
		if (slimSkin) {
			if (slim == null) {
				slim = client.getEntityModelLoader().getModelPart(EntityModelLayers.PLAYER_SLIM);
			}
			model = slim;
		} else {
			if (classic == null) {
				classic = client.getEntityModelLoader().getModelPart(EntityModelLayers.PLAYER);
			}
			model = classic;
		}
		VertexConsumer skin = vertices.getBuffer(RenderLayer.getEntityTranslucent(player.getSkinTextures().texture()));
		boolean leftGrip = player.getMainArm() == Arm.LEFT;
		renderArm(matrices, skin, light, model, player, pose, !leftGrip, true);
		renderArm(matrices, skin, light, model, player, pose, leftGrip, false);
	}

	private static void renderArm(MatrixStack matrices, VertexConsumer skin, int light, ModelPart model,
								  AbstractClientPlayerEntity player, BilliardsCuePose pose,
								  boolean left, boolean bridge) {
		String side = left ? "left" : "right";
		Vec3d hand = pose.hand(bridge, left);
		Vec3d towardsHand = new Vec3d(Math.cos(pose.yaw), -0.75, Math.sin(pose.yaw))
				.add(pose.side.multiply(left ? 0.58 : -0.58)).normalize();
		Quaternionf alignment = new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F,
				(float) towardsHand.x, (float) towardsHand.y, (float) towardsHand.z);

		matrices.push();
		matrices.translate(hand.x, hand.y, hand.z);
		matrices.multiply(alignment);
		matrices.scale(0.56F, 0.70F, 0.50F);
		// Align the end of the vanilla arm cuboid with the selected grip point.
		matrices.translate(left ? -0.375F : 0.375F, -0.75F, 0.0F);
		model.getChild(side + "_arm").render(matrices, skin, light, OverlayTexture.DEFAULT_UV);
		if (player.isPartVisible(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)) {
			model.getChild(side + "_sleeve").render(matrices, skin, light, OverlayTexture.DEFAULT_UV);
		}
		matrices.pop();
	}
}
