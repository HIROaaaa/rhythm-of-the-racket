package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.BedrockModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.core.util.SeatGeometry;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.sport.baseball.core.MaidBatPose;
import io.github.hiroaaaa.ballsports.sport.baseball.client.MaidBaseballAnimation;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiClientAnimator;
import net.minecraft.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * 第 1 层车万女仆骨架驱动（客户端专用）：
 * 同时兼容 TLM 默认 Bedrock 模型（armLeft/armRight）与 GeckoLib 高精模型（酒狐/雪狐 winefox LeftArm/RightArm/LeftForeArm/RightForeArm/UpperBody），
 * 将挥拍发球/正反手/扣杀/低手兜捞与胜利高举双手庆祝写入实际手臂与上半身骨骼。
 */
public final class MaidBoneAnimHelper {

	private MaidBoneAnimHelper() {
	}

	public static void applyToBedrock(BedrockModel<?> model, LivingEntity entity) {
		if (model == null || entity == null) {
			return;
		}
		EntityAnimCache.BonePose roulette = io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.sampleMaid(entity);
		MaidBatPose held = roulette == null ? MaidBatRenderer.pose(entity) : null;
		if (held != null && held.carrying) {
			BedrockPart arm = model.getRightArm();
			if (arm != null) {
				arm.xRot = arm.getInitRotX() + held.pitch;
				arm.yRot = arm.getInitRotY() + held.rightYaw;
				arm.zRot = arm.getInitRotZ();
			}
			return;
		}
		io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.observeTail(entity, model.getModelMap().keySet());
		EntityAnimCache.BonePose pose = roulette != null ? roulette : MaidBaseballAnimation.sample(entity);
		boolean batting = pose != null && pose.hasHeadOverride;
		if (pose == null) pose = io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator.sampleMaid(entity);
		if (pose == null) pose = BilliardsClientAnimator.sampleMaid(entity);
		if (pose == null) pose = io.github.hiroaaaa.ballsports.card.client.AirClient.pose(entity);
		if (pose == null) pose = XiangqiClientAnimator.sampleMaid(entity);
		if (pose == null) pose = EntityAnimCache.sample(entity.getId());
		if (pose == null) {
			return;
		}
		BedrockPart rightArm = model.getRightArm();
		BedrockPart leftArm = model.getLeftArm();
		HashMap<String, BedrockPart> map = model.getModelMap();
		if (roulette != null) {
			BedrockPart right = firstBedrock(map, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
			BedrockPart left = firstBedrock(map, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
			for (BedrockPart part : new BedrockPart[]{right, left,
					model.getHead(), rightArm, leftArm,
					firstBedrock(map, "head", "Head"),
					firstBedrock(map, "upperBody", "torso", "waist", "body"),
					firstBedrock(map, "RightArm", "armRight", "rightArm", "right_arm"),
					firstBedrock(map, "LeftArm", "armLeft", "leftArm", "left_arm")}) {
				if (part == null) continue;
				float x = part.xRot, y = part.yRot, z = part.zRot;
				MoleRouletteClientAnimator.afterRender(entity.getId(), () -> {
					part.xRot = x;
					part.yRot = y;
					part.zRot = z;
				});
			}
			MolePose joints = MoleRouletteClientAnimator.joints(entity.getId());
			float spread = MoleRouletteClientAnimator.spread(entity.getId());
			if (right != null) {
				right.xRot = MolePose.axis(right.getInitRotX(),joints.rightLeg,false,false);
				right.yRot = right.getInitRotY();
				right.zRot = right.getInitRotZ() + spread;
			}
			if (left != null) {
				left.xRot = MolePose.axis(left.getInitRotX(),joints.leftLeg,false,false);
				left.yRot = left.getInitRotY();
				left.zRot = left.getInitRotZ() - spread;
			}
		}
		if (pose.kick != 0 || pose.tailSweep != 0 || MoleRouletteClientAnimator.inversion(entity.getId()) > 0) {
			BedrockPart foot = firstBedrock(map, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right");
			BedrockPart tail = firstBedrock(map, "MTail", "Tail", "tail", "tail_root", "FoxTail", "tail1");
			if (roulette == null && foot != null) foot.xRot = foot.getInitRotX() - pose.kick;
			if (tail == null) tail = tailRoot(map);
			if (tail != null && (pose.tailSweep != 0 || MoleRouletteClientAnimator.inversion(entity.getId()) > 0)) {
				BedrockPart part = tail;
				float x = part.xScale, y = part.yScale, z = part.zScale, rot = part.yRot;
				io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.afterRender(entity.getId(), () -> {
					part.xScale = x;
					part.yScale = y;
					part.zScale = z;
					part.yRot = rot;
				});
				tail.yRot = tail.getInitRotY() + pose.tailSweep;
				tail.xScale = tail.yScale = 1.1F;
				tail.zScale = 1.65F;
			}
		}
		float lift = roulette == null ? MaidBaseballAnimation.leg(entity) : 0;
		if (lift > 0) {
			BedrockPart leg = firstBedrock(map, "legLeft", "leftLeg", "LeftLeg");
			if (leg != null) leg.xRot = leg.getInitRotX() - lift;
		}
		BedrockPart body = firstBedrock(map, "upperBody", "torso", "waist", "body");
		BedrockPart head = model.getHead();
		if (head == null) {
			head = firstBedrock(map, "head", "Head");
		}

		if (batting || roulette != null) {
			if (rightArm == null) rightArm = firstBedrock(map, "armRight", "RightArm", "rightArm", "right_arm");
			if (leftArm == null) leftArm = firstBedrock(map, "armLeft", "LeftArm", "leftArm", "left_arm");
			if (isBedrockDescendant(rightArm, body)) pose.rightArmRotY -= pose.bodyRotY;
			if (isBedrockDescendant(leftArm, body)) pose.leftArmRotY -= pose.bodyRotY;
			if (roulette != null && body != null) {
				BedrockPart rightLeg = firstBedrock(map, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
				BedrockPart leftLeg = firstBedrock(map, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
				if (isBedrockDescendant(rightLeg, body)) rightLeg.xRot -= pose.bodyRotX;
				if (isBedrockDescendant(leftLeg, body)) leftLeg.xRot -= pose.bodyRotX;
			}
			if (body != null) {
				body.xRot = body.getInitRotX();
				body.yRot = body.getInitRotY();
				if (roulette != null) body.zRot = body.getInitRotZ();
			}
		}

		if (pose.celebrateActive) {
			if (rightArm != null) {
				rightArm.xRot = rightArm.getInitRotX() + pose.rightArmRotX;
				rightArm.yRot = rightArm.getInitRotY() + pose.rightArmRotY;
				rightArm.zRot = rightArm.getInitRotZ() + pose.rightArmRotZ;
			}
			if (leftArm != null) {
				leftArm.xRot = leftArm.getInitRotX() + pose.leftArmRotX;
				leftArm.yRot = leftArm.getInitRotY() + pose.leftArmRotY;
				leftArm.zRot = leftArm.getInitRotZ() + pose.leftArmRotZ;
			}
			if (body != null) {
				body.xRot += pose.bodyRotX;
				body.yRot += pose.bodyRotY;
				body.zRot += pose.bodyRotZ;
			}
			return;
		}

		// 挥拍/发球期间同样基于初始静态角权威覆盖，彻底屏蔽原版 walk/attackTime 摆臂冲突
		if (rightArm != null) {
			rightArm.xRot = rightArm.getInitRotX() + pose.rightArmRotX + 0.45F * pose.rightForeArmRotX;
			rightArm.yRot = rightArm.getInitRotY() + pose.rightArmRotY;
			rightArm.zRot = rightArm.getInitRotZ() + pose.rightArmRotZ;
		}
		if (leftArm != null) {
			leftArm.xRot = leftArm.getInitRotX() + pose.leftArmRotX + 0.35F * pose.leftForeArmRotX;
			leftArm.yRot = leftArm.getInitRotY() + pose.leftArmRotY;
			leftArm.zRot = leftArm.getInitRotZ() + pose.leftArmRotZ;
		}
		if (body != null) {
			body.xRot += pose.bodyRotX;
			body.yRot += pose.bodyRotY;
			body.zRot += pose.bodyRotZ;
		}
		if (pose.hasHeadOverride && head != null) {
			boolean headChildOfBody = isBedrockDescendant(head, body);
			float rx = headChildOfBody ? (pose.headWorldRotX - pose.bodyRotX) : pose.headWorldRotX;
			float ry = headChildOfBody ? (pose.headWorldRotY - pose.bodyRotY) : pose.headWorldRotY;
			if (roulette != null) head.zRot = head.getInitRotZ();
			head.xRot = head.getInitRotX() + rx;
			head.yRot = head.getInitRotY() + ry;
		}
	}

	private static void seatMiniFox(AnimatedGeoModel model, LivingEntity entity) {
        if (!(entity instanceof EntityMaid) || !MaidSeatHeight.atTable((EntityMaid) entity)) return;
        EntityMaid maid = (EntityMaid) entity;
        if (!"geckolib:winefox_mini".equals(maid.getModelId())) return;
        Map<String, AnimatedGeoBone> bones = model.bones();
        AnimatedGeoBone root = bones.get("Root"), legs = bones.get("Leg");
        AnimatedGeoBone left = bones.get("LeftLeg"), right = bones.get("RightLeg");
        if (root == null || legs == null || left == null || right == null) return;
        root.setPositionY((float) SeatGeometry.miniRootPixels(MaidSeatHeight.scale(maid)));
        legs.setPosition(0, 0, 0);
        legs.setRotation(0, 0, 0);
        left.setRotation((float) Math.PI / 2, 0, 0);
        right.setRotation((float) Math.PI / 2, 0, 0);
        AnimatedGeoBone tail = bones.get("MTail");
        if (tail != null) tail.setRotationX(-0.85F);
    }

	private static <T> T tailRoot(Map<String, T> bones) {
		String best = null;
		for (String key : bones.keySet()) {
			if (key.toLowerCase(java.util.Locale.ROOT).contains("tail")
					&& (best == null || key.length() < best.length())) best = key;
		}
		return best == null ? null : bones.get(best);
	}

    public static void applyToGecko(AnimatedGeoModel model, LivingEntity entity) {
		if (model == null || entity == null) {
			return;
		}
		seatMiniFox(model, entity);
		EntityAnimCache.BonePose roulette = io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.sampleMaid(entity);
		MaidBatPose held = roulette == null ? MaidBatRenderer.pose(entity) : null;
		if (held != null && held.carrying) {
			AnimatedGeoBone arm = model.rightArm();
			if (arm != null) arm.setRotation(arm.getInitialSnapshot().rotationValueX-held.pitch,
					arm.getInitialSnapshot().rotationValueY-held.rightYaw,arm.getInitialSnapshot().rotationValueZ);
			return;
		}
		io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.observeTail(entity, model.bones().keySet());
		EntityAnimCache.BonePose pose = roulette != null ? roulette : MaidBaseballAnimation.sample(entity);
		boolean batting = pose != null && pose.hasHeadOverride;
		if (pose == null) pose = io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator.sampleMaid(entity);
		if (pose == null) pose = BilliardsClientAnimator.sampleMaid(entity);
		if (pose == null) pose = io.github.hiroaaaa.ballsports.card.client.AirClient.pose(entity);
		if (pose == null) pose = XiangqiClientAnimator.sampleMaid(entity);
		if (pose == null) pose = EntityAnimCache.sample(entity.getId());
		if (pose == null) {
			return;
		}
		Map<String, AnimatedGeoBone> bones = model.bones();
		if (roulette != null) {
			AnimatedGeoBone right = firstGeo(bones, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
			AnimatedGeoBone left = firstGeo(bones, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
			for (AnimatedGeoBone part : new AnimatedGeoBone[]{right, left,
					model.head(), model.rightArm(), model.leftArm(),
					firstGeo(bones, "Head", "head"),
					firstGeo(bones, "UpperBody", "UpBody", "body", "Body", "AllBody"),
					firstGeo(bones, "RightForeArm", "armRightFore", "RightHand"),
					firstGeo(bones, "LeftForeArm", "armLeftFore", "LeftHand"),
					firstGeo(bones, "RightArm", "armRight", "rightArm", "right_arm"),
					firstGeo(bones, "LeftArm", "armLeft", "leftArm", "left_arm")}) {
				if (part == null) continue;
				float x = part.getRotationX(), y = part.getRotationY(), z = part.getRotationZ();
				MoleRouletteClientAnimator.afterRender(entity.getId(), () -> part.setRotation(x,y,z));
			}
			MolePose joints = MoleRouletteClientAnimator.joints(entity.getId());
			float spread = MoleRouletteClientAnimator.spread(entity.getId());
			if (right != null) right.setRotation(MolePose.axis(right.getInitialSnapshot().rotationValueX,joints.rightLeg,true,false),
					right.getInitialSnapshot().rotationValueY, right.getInitialSnapshot().rotationValueZ + spread);
			if (left != null) left.setRotation(MolePose.axis(left.getInitialSnapshot().rotationValueX,joints.leftLeg,true,false),
					left.getInitialSnapshot().rotationValueY, left.getInitialSnapshot().rotationValueZ - spread);
		}
		if (pose.kick != 0 || pose.tailSweep != 0 || MoleRouletteClientAnimator.inversion(entity.getId()) > 0) {
			AnimatedGeoBone foot = firstGeo(bones, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
			AnimatedGeoBone tail = firstGeo(bones, "MTail", "Tail", "tail", "tail_root", "FoxTail", "tail1");
			if (roulette == null && foot != null) foot.setRotationX(foot.getInitialSnapshot().rotationValueX + pose.kick);
			if (tail == null) tail = tailRoot(bones);
			if (tail != null && (pose.tailSweep != 0 || MoleRouletteClientAnimator.inversion(entity.getId()) > 0)) {
				AnimatedGeoBone part = tail;
				float x = part.getScaleX(), y = part.getScaleY(), z = part.getScaleZ(), rot = part.getRotationY();
				io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.afterRender(entity.getId(), () -> {
					part.setScale(x, y, z);
					part.setRotationY(rot);
				});
				tail.setRotationY(tail.getInitialSnapshot().rotationValueY + pose.tailSweep);
				tail.setScale(1.1F, 1.1F, 1.65F);
			}
		}
		AnimatedGeoBone rightArm = firstGeo(bones, "RightArm", "armRight", "rightArm", "right_arm");
		if (rightArm == null) {
			rightArm = model.rightArm();
		}
		AnimatedGeoBone rightFore = firstGeo(bones, "RightForeArm", "armRightFore", "RightHand");
		AnimatedGeoBone leftArm = firstGeo(bones, "LeftArm", "armLeft", "leftArm", "left_arm");
		if (leftArm == null) {
			leftArm = model.leftArm();
		}
		AnimatedGeoBone leftFore = firstGeo(bones, "LeftForeArm", "armLeftFore", "LeftHand");
		float lift = roulette == null ? MaidBaseballAnimation.leg(entity) : 0;
		if (lift > 0) {
			AnimatedGeoBone leg = firstGeo(bones, "LeftLeg", "legLeft", "leftLeg", "LeftThigh");
			if (leg != null) leg.setRotationX(leg.getInitialSnapshot().rotationValueX + lift);
		}
		AnimatedGeoBone body = firstGeo(bones, "UpperBody", "UpBody", "body", "Body", "AllBody");
		if (batting || roulette != null) {
			// TLM's held-item layers traverse these exact arm chains.
			if (model.rightArm() != null) rightArm = model.rightArm();
			if (model.leftArm() != null) leftArm = model.leftArm();
			if (isGeoDescendant(body, rightArm)) pose.rightArmRotY -= pose.bodyRotY;
			if (isGeoDescendant(body, leftArm)) pose.leftArmRotY -= pose.bodyRotY;
			if (roulette != null && body != null) {
				AnimatedGeoBone rightLeg = firstGeo(bones, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
				AnimatedGeoBone leftLeg = firstGeo(bones, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
				if (isGeoDescendant(body, rightLeg)) rightLeg.setRotationX(rightLeg.getRotationX() + pose.bodyRotX);
				if (isGeoDescendant(body, leftLeg)) leftLeg.setRotationX(leftLeg.getRotationX() + pose.bodyRotX);
			}
			if (body != null) body.setRotation(body.getInitialSnapshot().rotationValueX,
					body.getInitialSnapshot().rotationValueY, body.getInitialSnapshot().rotationValueZ);
		}
		AnimatedGeoBone head = model.head();
		if (head == null) {
			head = firstGeo(bones, "Head", "head");
		}

		// 权威写入 initialSnapshot + pose，彻底不被 GeckoLib idle / swing_hand 动画控制器覆盖或抵消
		// 注意：TLM GeckoLib 的 RawBoneKeyFrame 与 GeoBuilder 对 X/Y 轴旋转取反、Z 轴保持不变（对应 LivingEntityRenderer scale(-1,-1,1)），
		// 因此将 Bedrock 规范角（-X 前抬，+Y 右转，+Z 右臂外展）映射至 GeoBone 须对 pose.rotX 与 pose.rotY 取反、pose.rotZ 保持正号。
		if (rightArm != null) {
			float initX = rightArm.getInitialSnapshot().rotationValueX;
			float initY = rightArm.getInitialSnapshot().rotationValueY;
			float initZ = rightArm.getInitialSnapshot().rotationValueZ;
			float extraPitch = (!pose.celebrateActive && rightFore == null) ? (0.45F * pose.rightForeArmRotX) : 0.0F;
			rightArm.setRotation(
					initX - (pose.rightArmRotX + extraPitch),
					initY - pose.rightArmRotY,
					initZ + pose.rightArmRotZ);
		}
		if (rightFore != null) {
			rightFore.setRotationX(rightFore.getInitialSnapshot().rotationValueX - pose.rightForeArmRotX);
		}
		if (leftArm != null) {
			float initX = leftArm.getInitialSnapshot().rotationValueX;
			float initY = leftArm.getInitialSnapshot().rotationValueY;
			float initZ = leftArm.getInitialSnapshot().rotationValueZ;
			float extraLeft = (!pose.celebrateActive && leftFore == null) ? (0.35F * pose.leftForeArmRotX) : 0.0F;
			leftArm.setRotation(
					initX - (pose.leftArmRotX + extraLeft),
					initY - pose.leftArmRotY,
					initZ + pose.leftArmRotZ);
		}
		if (leftFore != null) {
			leftFore.setRotationX(leftFore.getInitialSnapshot().rotationValueX - pose.leftForeArmRotX);
		}
		if (body != null) {
			body.addRotation(-pose.bodyRotX, -pose.bodyRotY, pose.bodyRotZ);
		}
		if (pose.hasHeadOverride && head != null) {
			boolean headChildOfBody = isGeoDescendant(body, head);
			float rx = headChildOfBody ? (pose.headWorldRotX - pose.bodyRotX) : pose.headWorldRotX;
			float ry = headChildOfBody ? (pose.headWorldRotY - pose.bodyRotY) : pose.headWorldRotY;
			head.setRotation(head.getInitialSnapshot().rotationValueX - rx, head.getRotationY(),
					roulette == null ? head.getRotationZ() : head.getInitialSnapshot().rotationValueZ);
			head.setRotationY(head.getInitialSnapshot().rotationValueY - ry);
		}
	}

	private static boolean isBedrockDescendant(BedrockPart node, BedrockPart ancestor) {
		if (node == null || ancestor == null) {
			return false;
		}
		BedrockPart cur = node.getParent();
		int guard = 0;
		while (cur != null && guard++ < 16) {
			if (cur == ancestor) {
				return true;
			}
			cur = cur.getParent();
		}
		return false;
	}

	private static boolean isGeoDescendant(AnimatedGeoBone parent, AnimatedGeoBone target) {
		if (parent == null || target == null) {
			return false;
		}
		if (parent == target) {
			return true;
		}
		for (AnimatedGeoBone child : parent.children()) {
			if (child == target || isGeoDescendant(child, target)) {
				return true;
			}
		}
		return false;
	}

	private static BedrockPart firstBedrock(HashMap<String, BedrockPart> map, String... names) {
		if (map == null) {
			return null;
		}
		for (int i = 0; i < names.length; i++) {
			BedrockPart p = map.get(names[i]);
			if (p != null) {
				return p;
			}
		}
		return null;
	}

	private static AnimatedGeoBone firstGeo(Map<String, AnimatedGeoBone> map, String... names) {
		if (map == null) {
			return null;
		}
		for (int i = 0; i < names.length; i++) {
			AnimatedGeoBone b = map.get(names[i]);
			if (b != null) {
				return b;
			}
		}
		return null;
	}
}
