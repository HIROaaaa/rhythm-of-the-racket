package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.BedrockModel;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.ILocationModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.util.RenderUtils;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.client.MaidBaseballAnimation;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.MaidBatPose;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class MaidBatRenderer {
	private MaidBatRenderer() {}

	static MaidBatPose pose(LivingEntity e) {
		if (!(e instanceof EntityMaid) || ((EntityMaid) e).isYsmModel()) return null;
		return e.getMainHandStack().isOf(Baseball.BAT) ? MaidBaseballAnimation.bat(e) : null;
	}

	public static boolean applies(LivingEntity e, Arm arm, ItemStack stack) {
		return arm == Arm.RIGHT && e instanceof EntityMaid && !((EntityMaid) e).isYsmModel()
				&& stack.isOf(Baseball.BAT) && e.getMainHandStack().isOf(Baseball.BAT);
	}

	private static void chain(MatrixStack m, BedrockPart bone) {
		if (bone.getParent() != null) chain(m, bone.getParent());
		bone.translateAndRotate(m);
	}

	private static V point(MatrixStack m, float x, float y, float z, boolean geo) {
		Vector3f p = m.peek().getPositionMatrix().transformPosition(new Vector3f(x, y, z));
		return geo ? new V(p.x, p.y, -p.z) : new V(-p.x, 1.5 - p.y, -p.z);
	}

	public static void bedrock(LivingEntity e, BedrockModel<?> model, MatrixStack m, VertexConsumerProvider buffers, int light) {
		if (model == null) return;
		MaidBatPose pose = MaidBaseballAnimation.bat(e);
		MatrixStack hand = new MatrixStack();
		V wrist = pose.wrist(0.44, 0.25);
		if (model.getRightArm() != null) {
			chain(hand, model.getRightArm());
			if (model.hasArmPositioningModel(Arm.RIGHT)) {
				model.translateToPositioningHand(Arm.RIGHT, hand);
				wrist = point(hand, 0, 0.0625F, -0.125F, false);
			} else wrist = point(hand, -1 / 16F, 7 / 16F, 0, false);
		}
		MatrixStack head = new MatrixStack();
		V center = new V(0, 1.375, 0);
		if (model.getHead() != null) {
			chain(head, model.getHead());
			center = point(head, 0, -0.25F, 0, false);
		}
		draw(e, pose, pose.safeGrip(wrist, center), false, m, buffers, light);
	}

	public static boolean gecko(LivingEntity e, Arm arm, ItemStack stack, ILocationModel model, MatrixStack m, VertexConsumerProvider buffers, int light) {
		if (model == null || arm != Arm.RIGHT || !(e instanceof EntityMaid) || stack == null
				|| !stack.isOf(Baseball.BAT) || !e.getMainHandStack().isOf(Baseball.BAT)) return false;
		if (((EntityMaid)e).isYsmModel() && YsmMaidPose.locations(e) == null) return false;
		MaidBatPose pose = MaidBaseballAnimation.bat(e);
		MatrixStack hand = new MatrixStack();
		if (model.rightHandBones() == null || model.rightHandBones().isEmpty()
				|| model.rightHandBones().stream().anyMatch(java.util.Objects::isNull)
				|| RenderUtils.prepMatrixForLocator(hand,model.rightHandBones())) return false;
		V wrist = point(hand,0,-0.0625F,-0.1F,true);
		MatrixStack head = new MatrixStack();
		V center = new V(0,1.375,0);
		if (model.headBones() != null && !model.headBones().isEmpty() && model.headBones().stream().noneMatch(java.util.Objects::isNull)) {
			RenderUtils.prepMatrixForLocator(head,model.headBones());
			center = point(head,0,0.25F,0,true);
		}
		draw(e,pose,pose.safeGrip(wrist,center),true,m,buffers,light);
		return true;
	}

	private static void draw(LivingEntity e, MaidBatPose pose, V grip, boolean geo,
			MatrixStack m, VertexConsumerProvider buffers, int light) {
		// Bedrock layers inherit the flipped living-model axes. Gecko layers use a feet origin.
		int sign = geo ? 1 : -1;
		V n = pose.axis;
		m.push();
		try {
			m.translate(sign * grip.x, geo ? grip.y : 1.5 - grip.y, -grip.z);
			m.multiply(new Quaternionf().rotationTo(0, 1, 0, (float) n.x * sign, (float) n.y * sign, (float) -n.z));
			m.scale(MaidBatPose.SCALE, MaidBatPose.SCALE, MaidBatPose.SCALE);
			m.translate(0, 9.0 / 16, 0);
			MinecraftClient.getInstance().getItemRenderer().renderItem(e.getMainHandStack(), ModelTransformationMode.NONE,
					light, OverlayTexture.DEFAULT_UV, m, buffers, e.getWorld(), 0);
		} finally {
			m.pop();
		}
	}
}
