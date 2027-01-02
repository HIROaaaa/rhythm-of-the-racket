package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.client.render.entity.PlayerModelPart;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Quaternionf;

import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;

/** Both render passes use the same shoulder, elbow, wrist and grip in pitcher space.
 * Split the skin only for this draw, leaving shared vanilla model geometry intact. */
public final class BattingRenderer {
	private static final Map<ModelPart, Limb> LIMBS = new WeakHashMap<>();
	private static final ModelPart.Cuboid[] SKIN = new ModelPart.Cuboid[16];
	private final Batting.Pose pose;
	private final boolean slim;
	private final double angle, weight;

	private BattingRenderer(AbstractClientPlayerEntity player, float partial) {
		BattingClient view = BattingClient.view(player);
		slim = "slim".equals(player.getModel());
		weight = view == null ? 0 : view.blend(partial);
		pose = view == null ? Batting.pose(0, 0, 0, 0) : view.pose(player, partial);
		float body = MathHelper.lerpAngleDegrees(partial, player.prevBodyYaw, player.bodyYaw);
		angle = view == null ? 0 : Math.toRadians(MathHelper.wrapDegrees(body - view.state.bodyLockYaw + Batting.SIDE));
	}

	private V model(V v) {
		double c = Math.cos(angle), s = Math.sin(angle);
		return new V((-c*v.x+s*v.z)/0.9375, 1.501-v.y/0.9375, (-s*v.x-c*v.z)/0.9375);
	}

	public static void reset(PlayerEntityModel<?> model) {
		LIMBS.remove(model.rightArm);
		LIMBS.remove(model.leftArm);
		LIMBS.remove(model.rightSleeve);
		LIMBS.remove(model.leftSleeve);
	}

	public static boolean apply(AbstractClientPlayerEntity p, PlayerEntityModel<?> m, float partial) {
		if (!p.getMainHandStack().isOf(Baseball.BAT)) return false;
		BattingRenderer frame = new BattingRenderer(p, partial);
		double w = frame.weight;
		if (w > 0) {
			float turn = (float) Math.toRadians(frame.pose.turn);
			float down = (float) (frame.pose.crouch * 16);
			m.body.yaw = turn;
			m.body.pitch = (float) (0.10*w);
			m.body.pivotY = m.head.pivotY = down;
			m.head.yaw = MathHelper.clamp(m.head.yaw, turn-1.54F, turn+1.54F);
			m.rightLeg.roll = (float) (-0.24*w);
			m.leftLeg.roll = -m.rightLeg.roll;
			m.rightLeg.pitch = (float) (0.16*w + 0.26*frame.pose.pivot);
			m.leftLeg.pitch = (float) (-0.16*w);
			m.rightLeg.yaw = (float) (-0.73*frame.pose.pivot);
		}
		frame.bind(m.rightArm, m.rightSleeve, true);
		if (w > 0) frame.bind(m.leftArm, m.leftSleeve, false);
		return true;
	}

	// Project the same shoulder-to-wrist targets onto rigs without segmented arm meshes.
	public static BonePose sample(AbstractClientPlayerEntity player, float delta) {
		BattingRenderer frame = new BattingRenderer(player, delta);
		BonePose result = new BonePose();
		result.bodyRotY = (float)Math.toRadians(frame.pose.turn);
		result.bodyRotX = (float)(.1 * frame.weight);
		frame.reach(result, true);
		if (frame.weight > 0) frame.reach(result, false);
		return result;
	}

	private void reach(BonePose result, boolean right) {
		V[] points = pose.arm(right, angle, weight);
		V a = model(points[0]), c = model(points[2]);
		double dx = c.x - a.x, dy = c.y - a.y, dz = c.z - a.z;
		float pitch = (float)Math.atan2(dz, Math.hypot(dx, dy));
		float roll = (float)Math.atan2(-dx, dy);
		if (right) {
			result.rightArmRotX = pitch;
			result.rightArmRotZ = roll;
		} else {
			result.leftArmRotX = pitch;
			result.leftArmRotZ = roll;
		}
	}

	private void bind(ModelPart arm, ModelPart sleeve, boolean right) {
		V[] joints = pose.arm(right, angle, weight);
		V a = model(joints[0]), b = model(joints[1]), c = model(joints[2]);
		LIMBS.put(arm, new Limb(a, b, c, right, slim, false));
		LIMBS.put(sleeve, new Limb(a, b, c, right, slim, true));
		// Rigid fallback for armor and renderers which bypass ModelPart.render.
		V d = c.add(a.scale(-1));
		arm.setPivot((float) a.x*16, (float) a.y*16, (float) a.z*16);
		arm.yaw = (float) Math.atan2(-d.x, -d.z);
		arm.pitch = (float) -Math.atan2(Math.hypot(d.x, d.z), d.y);
		arm.roll = 0;
		arm.yScale = (float) (d.length()*1.6);
	}

	public static boolean renderLimb(ModelPart part, MatrixStack matrices, VertexConsumer vertices,
			int light, int overlay, float red, float green, float blue, float alpha) {
		if (LIMBS.isEmpty()) return false;
		Limb arm = LIMBS.get(part);
		if (arm == null || part.hidden) return false;
		arm.render(matrices, vertices, light, overlay, red, green, blue, alpha);
		return true;
	}

	private static final class Limb {
		final V a, b, c;
		final int index;

		Limb(V a, V b, V c, boolean right, boolean slim, boolean sleeve) {
			this.a = a;
			this.b = b;
			this.c = c;
			index = (right ? 0 : 2) + (slim ? 4 : 0) + (sleeve ? 8 : 0);
			if (SKIN[index] != null) return;
			int u = right ? 40 : sleeve ? 48 : 32;
			int v = right ? (sleeve ? 32 : 16) : 48;
			float width = slim ? 3 : 4, pad = sleeve ? 0.25F : 0;
			for (int i = 0; i < 2; i++) {
				SKIN[index+i] = new ModelPart.Cuboid(u, v+i*6, -width/2, 0, -2, width, 6, 4,
						pad, pad+0.3F, pad, false, 64, 64, EnumSet.allOf(Direction.class));
			}
		}

		void render(MatrixStack m, VertexConsumer vc, int light, int overlay, float red, float green, float blue, float alpha) {
			for (int i = 0; i < 2; i++) {
				V start = i == 0 ? a : b, end = i == 0 ? b : c;
				V delta = end.add(start.scale(-1));
				m.push();
				align(m, start, delta);
				m.scale(1, (float) (delta.length()*16/6), 1);
				SKIN[index+i].renderCuboid(m.peek(), vc, light, overlay, red, green, blue, alpha);
				m.pop();
			}
		}
	}

	private static void align(MatrixStack m, V origin, V direction) {
		m.translate(origin.x, origin.y, origin.z);
		V n = direction.unit();
		m.multiply(new Quaternionf().rotationTo(0, 1, 0, (float) n.x, (float) n.y, (float) n.z));
	}

	private static void bat(AbstractClientPlayerEntity p, ItemStack stack, MatrixStack m,
			VertexConsumerProvider buffers, int light, V grip, V axis, float scale) {
		m.push();
		align(m, grip, axis);
		// The wrapped grip is centered at model Y=-1, the barrel stamp at Y=17.5.
		m.scale(scale, scale, scale);
		m.translate(0, 9.0/16, 0);
		MinecraftClient.getInstance().getItemRenderer().renderItem(stack, ModelTransformationMode.NONE,
				light, OverlayTexture.DEFAULT_UV, m, buffers, p.getWorld(), 0);
		m.pop();
	}

	public static boolean third(LivingEntity entity, ItemStack stack, Arm arm, MatrixStack m,
			VertexConsumerProvider buffers, int light) {
		if (!(entity instanceof AbstractClientPlayerEntity) || !entity.getMainHandStack().isOf(Baseball.BAT)) return false;
		AbstractClientPlayerEntity p = (AbstractClientPlayerEntity) entity;
		if (arm != p.getMainArm()) return BattingClient.view(p) != null;
		if (!stack.isOf(Baseball.BAT)) return false;
		BattingRenderer frame = new BattingRenderer(p, MinecraftClient.getInstance().getTickDelta());
		V grip = frame.model(frame.pose.grip);
		bat(p, stack, m, buffers, light, grip, frame.model(frame.pose.sweet).add(grip.scale(-1)), 0.775F);
		return true;
	}

	public static boolean first(AbstractClientPlayerEntity p, Hand hand, float partial, MatrixStack m,
			VertexConsumerProvider buffers, int light) {
		if (!p.getMainHandStack().isOf(Baseball.BAT)) return false;
		BattingClient view = BattingClient.view(p);
		if (hand != Hand.MAIN_HAND) return view != null;
		BattingRenderer frame = new BattingRenderer(p, partial);
		m.push();
		// Keep the rear shoulder inside the first-person near plane.
		m.translate(0.045, -0.18, -0.79);
		if (view != null) {
			float look = MathHelper.wrapDegrees(p.getYaw() - view.state.bodyLockYaw + Batting.SIDE);
			m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(look * 0.52F));
		}
		m.scale(0.68F, 0.68F, 0.68F);
		m.translate(0, -1.42, 0);
		if (!p.isInvisible()) {
			VertexConsumer vc = buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(p.getSkinTexture()));
			for (int i = 0; i < (view == null ? 1 : 2); i++) {
				boolean right = i == 0;
				V[] joints = frame.pose.arm(right, frame.angle, frame.weight);
				V a = camera(joints[0]), b = camera(joints[1]), c = camera(joints[2]);
				new Limb(a,b,c,right,frame.slim,false).render(m, vc, light, OverlayTexture.DEFAULT_UV, 1.0F, 1.0F, 1.0F, 1.0F);
				if (p.isPartVisible(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE)) {
					new Limb(a,b,c,right,frame.slim,true).render(m, vc, light, OverlayTexture.DEFAULT_UV, 1.0F, 1.0F, 1.0F, 1.0F);
				}
			}
		}
		bat(p, p.getMainHandStack(), m, buffers, light, camera(frame.pose.grip), camera(frame.pose.axis), 0.727F);
		m.pop();
		return true;
	}

	private static V camera(V v) { return new V(v.x, v.y, -v.z); }
}
