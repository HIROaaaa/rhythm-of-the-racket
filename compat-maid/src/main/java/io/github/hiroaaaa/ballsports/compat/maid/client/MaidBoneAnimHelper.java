package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry.FoxRig;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAnimHook;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline;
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
	static void clearModelCaches() {
		YsmRig.clear();
		BEDROCK.clear();
		GECKO.clear();
		DESCENDANTS.clear();
		io.github.hiroaaaa.ballsports.compat.maid.hockey.client.HockeyMaidClientAnimator.clearRigs();
	}


	private static Object joint(Map<String, ?> bones, String... names) {
		for (String name : names) {
			Object part = bones.get(name);
			if (part != null) return part;
		}
		return null;
	}

	private static void expression(Map<String, ?> bones, int id, MolePose p) {
		if (p.earDrop == 0 && p.pain == 0 && p.happy == 0) return;
		Object left = joint(bones, "Left_ear", "EarL", "FoxEarL", "LeftEar", "earLeft", "ear2");
		Object right = joint(bones, "Right_ear", "EarR", "FoxEarR", "RightEar", "earRight", "ear");
		if (p.earDrop != 0) {
			faceJoint(id, left, .48F*p.earDrop, -.73F*p.earDrop, .70F*p.earDrop, 1);
			faceJoint(id, right, .48F*p.earDrop, .73F*p.earDrop, -.70F*p.earDrop, 1);
			if (left == null && right == null) faceJoint(id, joint(bones,"Ear","FoxEar","FoxEarA"), p.earDrop,0,0,1);
		}
		if (p.pain == 0) {
			if (p.happy > 0.01F && (bones.containsKey("xiao") || bones.containsKey("weixiao"))) {
				String chosen = bones.containsKey("xiao") ? "xiao" : "weixiao";
				for (String name : new String[]{"kongju","weixiao","jingya","xiao"}) {
					Object part = bones.get(name);
					if (!(part instanceof AnimatedGeoBone)) continue;
					AnimatedGeoBone mouth = (AnimatedGeoBone)part;
					float z = mouth.getPositionZ();
					MoleRouletteClientAnimator.afterRender(id, () -> mouth.setPositionZ(z));
					boolean show = chosen.equals(name);
					mouth.setPositionZ(show ? -1 : 0);
					faceJoint(id, mouth,0,0,0,show ? 1 : 0);
				}
			}
			return;
		}
		Object eyelids = joint(bones,"blink","Blink");
		if (eyelids instanceof BedrockPart) {
			BedrockPart blink = (BedrockPart)eyelids;
			boolean visible = blink.visible;
			MoleRouletteClientAnimator.afterRender(id, () -> blink.visible = visible);
			blink.visible = true;
		}
		faceJoint(id, joint(bones,"LeftEyebrow","LeftEyebrowA","BrowL"),0,0,p.browTilt,1);
		faceJoint(id, joint(bones,"RightEyebrow","RightEyeEyebrowA","BrowR"),0,0,-p.browTilt,1);
		// Wine Fox hides the complete eyelid subtree to reveal its painted closed eyes.
		float open = bones.containsKey("kongju") ? 0 : .12F;
		faceJoint(id, joint(bones,"LeftEyelid","LeftEyeball","EyeL"),0,0,0,open);
		faceJoint(id, joint(bones,"RightEyelid","RightEyeball","EyeR"),0,0,0,open);
		if (bones.containsKey("kongju")) {
			for (String name : new String[]{"kongju","weixiao","jingya","xiao"}) {
				Object part = bones.get(name);
				if (!(part instanceof AnimatedGeoBone)) continue;
				AnimatedGeoBone mouth = (AnimatedGeoBone)part;
				float z = mouth.getPositionZ();
				MoleRouletteClientAnimator.afterRender(id, () -> mouth.setPositionZ(z));
				boolean show = "kongju".equals(name);
				mouth.setPositionZ(show ? -1 : 0);
				faceJoint(id, mouth,0,0,0,show ? 1 : 0);
			}
		}
	}

	private static void faceJoint(int id, Object part, float pitch, float yaw, float roll, float height) {
		if (part instanceof AnimatedGeoBone) {
			AnimatedGeoBone b = (AnimatedGeoBone)part;
			float x = b.getRotationX(), y = b.getRotationY(), z = b.getRotationZ();
			float sx = b.getScaleX(), sy = b.getScaleY(), sz = b.getScaleZ();
			MoleRouletteClientAnimator.afterRender(id, () -> {
				b.setRotation(x,y,z);
				b.setScale(sx,sy,sz);
			});
			b.setRotation(b.getInitialSnapshot().rotationValueX-pitch,
					b.getInitialSnapshot().rotationValueY-yaw,b.getInitialSnapshot().rotationValueZ+roll);
			float width = height == 0 ? 0 : 1;
			b.setScale(width,height,width);
		} else if (part instanceof BedrockPart) {
			BedrockPart b = (BedrockPart)part;
			float x=b.xRot, y=b.yRot, z=b.zRot, sy=b.yScale;
			MoleRouletteClientAnimator.afterRender(id, () -> {
				b.xRot=x;
				b.yRot=y;
				b.zRot=z;
				b.yScale=sy;
			});
			b.xRot=b.getInitRotX()+pitch;
			b.yRot=b.getInitRotY()+yaw;
			b.zRot=b.getInitRotZ()+roll;
			b.yScale=height;
		}
	}

	private MaidBoneAnimHelper() {
	}

	public static void applyToBedrock(BedrockModel<?> model, LivingEntity entity) {
		if (model == null || entity == null) {
			return;
		}
		if (entity instanceof EntityMaid && ((EntityMaid) entity).isYsmModel()) {
			return;
		}
		if (model.getModelMap() == null || model.getModelMap().isEmpty()) return;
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
		if (MoleRouletteClient.needsTailObservation(entity, model)) MoleRouletteClient.observeTail(entity, model, model.getModelMap().keySet());
		EntityAnimCache.BonePose pose = roulette != null ? roulette : MaidBaseballAnimation.sample(entity);
		boolean batting = pose != null && pose.hasHeadOverride;
		if (pose == null) pose = io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator.sampleMaid(entity);
		if (pose == null) pose = BilliardsClientAnimator.sampleMaid(entity);
		if (pose == null) pose = io.github.hiroaaaa.ballsports.card.client.AirClient.pose(entity);
		if (pose == null) pose = XiangqiClientAnimator.sampleMaid(entity);
		if (pose == null) pose = EntityAnimCache.sample(entity.getId());
		if (pose == null) {
			if (!io.github.hiroaaaa.ballsports.compat.maid.hockey.client.HockeyMaidClientAnimator.applyToBedrock(model, entity)) {
				io.github.hiroaaaa.ballsports.compat.maid.soccer.client.SoccerMaidClientAnimator.applyToBedrock(model, entity);
			}
			return;
		}
		BedrockPart rightArm = model.getRightArm();
		BedrockPart leftArm = model.getLeftArm();
		HashMap<String, BedrockPart> map = model.getModelMap();
		boolean pull = roulette != null && MoleRouletteClientAnimator.pullVictim(entity.getId());
		boolean rouletteFinale = roulette != null && MoleRouletteClientAnimator.isFinale(entity.getId());
		boolean rouletteHitCheer = roulette != null && MoleRouletteClientAnimator.isHitCelebrating(entity.getId());
		boolean rouletteCheer = rouletteFinale || rouletteHitCheer;
		MolePose reaction = roulette == null ? null : MoleRouletteClientAnimator.joints(entity.getId());
		float restWeight = rouletteCheer ? 0 : reaction == null ? 1 : 1-Math.max(reaction.proud, reaction.happy);
		if (roulette != null) {
			MoleRouletteClientAnimator.markBoneMallet(entity.getId());
			BedrockPart right = firstBedrock(map, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
			BedrockPart left = firstBedrock(map, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
			BedrockPart rightLower = firstBedrock(map, "RightLowerLeg", "legRightDown", "rightLowerLeg", "shinRight", "calfRight", "RightShin");
			BedrockPart leftLower = firstBedrock(map, "LeftLowerLeg", "legLeftDown", "leftLowerLeg", "shinLeft", "calfLeft", "LeftShin");
			BedrockPart rightFoot = firstBedrock(map, "RightFoot", "footRight", "rightFoot", "right_foot");
			BedrockPart leftFoot = firstBedrock(map, "LeftFoot", "footLeft", "leftFoot", "left_foot");
			BedrockPart legsGroup = firstBedrock(map, "Legs", "DownBody");
			BedrockPart rightFore = firstBedrock(map, "RightForeArm", "armRightFore", "forearmRight");
			BedrockPart leftFore = firstBedrock(map, "LeftForeArm", "armLeftFore", "forearmLeft");
			for (BedrockPart part : new BedrockPart[]{right, left, rightLower, leftLower, rightFoot, leftFoot, legsGroup, rightFore, leftFore,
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
			// Reset lower-leg/calf/foot bones to rest pose so sit/walk keyframes never fold calves backward.
			for (BedrockPart limb : new BedrockPart[]{rightLower, leftLower, rightFoot, leftFoot, legsGroup}) {
				if (limb == null) continue;
				limb.xRot = limb.getInitRotX();
				limb.yRot = limb.getInitRotY();
				limb.zRot = limb.getInitRotZ();
			}
			expression(map, entity.getId(), reaction);
			// A rigid sleeve has no elbow pivot. Keep its palm beside the hip.
			if (rightFore == null) pose.rightArmRotZ -= .67F * reaction.proud;
			if (leftFore == null) pose.leftArmRotZ += .67F * reaction.proud;
			if (rouletteCheer || pull || reaction.tailWhipActive > 0 || reaction.tailSlamActive > 0 || (reaction.torso < -0.5F && reaction.rightLeg < -0.4F)) {
				for (BedrockPart fore : new BedrockPart[]{rightFore, leftFore}) {
					if (fore == null) continue;
					// Zero forearm rest rotations during cheers so elbow bends never tilt arms forward.
					fore.xRot = rouletteCheer ? reaction.elbow : (fore.getInitRotX() + reaction.elbow);
					fore.yRot = rouletteCheer ? 0.0F : fore.getInitRotY();
					fore.zRot = rouletteCheer ? 0.0F : (fore.getInitRotZ() + (fore == rightFore ? reaction.foreRoll : -reaction.foreRoll));
				}
			}
			MolePose joints = reaction;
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
		if (pose.kick != 0 || pose.tailSweep != 0 || MoleRouletteClientAnimator.needsTailPose(entity.getId())) {
			BedrockPart foot = firstBedrock(map, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right");
			if (roulette == null && foot != null) foot.xRot = foot.getInitRotX() - pose.kick;
			if (roulette != null && MoleRouletteClientAnimator.needsTailPose(entity.getId())) {
				MolePose joints = reaction;
				float animTime = entity.age + net.minecraft.client.MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(false);
				driveBedrockTailChain(map, entity.getId(), joints, animTime);
			} else if (pose.tailSweep != 0) {
				BedrockPart tail = firstBedrock(map, "MTail", "Tail", "tail", "tail_root", "FoxTail", "tail1");
				if (tail == null) tail = tailRoot(map);
				if (tail != null) {
					BedrockPart part = tail;
					float rot = part.yRot;
					MoleRouletteClientAnimator.afterRender(entity.getId(), () -> part.yRot = rot);
					tail.yRot = tail.getInitRotY() + pose.tailSweep;
				}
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
			if (roulette != null && body != null && Math.abs(pose.bodyRotX) > 1e-4F) {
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
		// 胜利/命中欢呼期间清零全部默认初始角，保证双臂绝对垂直向上且仅保留微小外展
		float bedrockArmInitWeight = rouletteCheer ? 0.0F : 1.0F;
		if (rightArm != null) {
			rightArm.xRot = (bedrockArmInitWeight * rightArm.getInitRotX()) + pose.rightArmRotX + (pull || rouletteCheer || (reaction != null && reaction.tailWhipActive > 0) ? 0 : 0.45F * pose.rightForeArmRotX);
			rightArm.yRot = (bedrockArmInitWeight * rightArm.getInitRotY()) + pose.rightArmRotY;
			rightArm.zRot = (restWeight * rightArm.getInitRotZ()) + pose.rightArmRotZ;
		}
		if (leftArm != null) {
			leftArm.xRot = (bedrockArmInitWeight * leftArm.getInitRotX()) + pose.leftArmRotX + (pull || rouletteCheer || (reaction != null && reaction.tailWhipActive > 0) ? 0 : 0.35F * pose.leftForeArmRotX);
			leftArm.yRot = (bedrockArmInitWeight * leftArm.getInitRotY()) + pose.leftArmRotY;
			leftArm.zRot = (restWeight * leftArm.getInitRotZ()) + pose.leftArmRotZ;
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
			if (io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAnimHook.isTailBoneName(key)
					&& (best == null || key.length() < best.length())) best = key;
		}
		return best == null ? null : bones.get(best);
	}

	// Render-thread only. Bound retained model references across resource pack reloads.
	private static final Map<Object, TailRig<BedrockPart>> BEDROCK = new java.util.IdentityHashMap<>();
	private static final Map<Object, TailRig<AnimatedGeoBone>> GECKO = new java.util.IdentityHashMap<>();

	private static final class TailRig<B> implements Runnable {
		final float[] saved;
		boolean pending;

		void save(int entityId) {
			if (pending) return;
			pending = true;
			for (int i = 0; i < parts.size(); i++) {
				B part = parts.get(i);
				if (part instanceof BedrockPart) {
					BedrockPart b = (BedrockPart) part;
					saved[i*3] = b.xRot;
					saved[i*3+1] = b.yRot;
					saved[i*3+2] = b.zRot;
				} else {
					AnimatedGeoBone b = (AnimatedGeoBone) part;
					saved[i*3] = b.getRotationX();
					saved[i*3+1] = b.getRotationY();
					saved[i*3+2] = b.getRotationZ();
				}
			}
			MoleRouletteClientAnimator.afterRender(entityId, this);
		}

		@Override
		public void run() {
			for (int i = 0; i < parts.size(); i++) {
				B part = parts.get(i);
				if (part instanceof BedrockPart) {
					BedrockPart b = (BedrockPart) part;
					b.xRot = saved[i*3];
					b.yRot = saved[i*3+1];
					b.zRot = saved[i*3+2];
				} else {
					((AnimatedGeoBone) part).setRotation(saved[i*3], saved[i*3+1], saved[i*3+2]);
				}
			}
			pending = false;
		}

		final java.util.List<B> parts;
		final int[] depth;

		TailRig(Map<String,B> bones, java.util.function.Function<B,B> parent) {
			java.util.Set<B> tail = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
			for (Map.Entry<String,B> e : bones.entrySet()) {
				if (MoleMaidAnimHook.isTailBoneName(e.getKey())) tail.add(e.getValue());
			}
			parts = new java.util.ArrayList<>(tail);
			saved = new float[parts.size()*3];
			depth = new int[parts.size()];
			for (int i = 0; i < depth.length; i++) depth[i] = MoleMaidAnimHook.tailDepth(parts.get(i), tail, parent);
		}
	}

	private static void driveBedrockTailChain(HashMap<String, BedrockPart> map, int entityId, MolePose joints, float t) {
		TailRig<BedrockPart> rig = BEDROCK.get(map);
		if (rig == null) {
			if (BEDROCK.size() >= 32) BEDROCK.clear();
			BEDROCK.put(map, rig = new TailRig<>(map, BedrockPart::getParent));
		}
		rig.save(entityId);
		for (int i = 0; i < rig.parts.size(); i++) {
			BedrockPart part = rig.parts.get(i);
			int depth = rig.depth[i];
			float ix = part.getInitRotX(), iy = part.getInitRotY(), iz = part.getInitRotZ();
			if (joints.tailWhipActive > 0.5F) {
				float whip = MoleAnimationTimeline.tailWhipLocalYaw(depth, joints.tailWhipTime);
				part.xRot = MolePose.axis(0, MoleMaidAnimHook.whipPitch(depth, joints.tailWhipTime), false, false);
				part.yRot = MolePose.axis(0, whip, false, false);
				part.zRot = 0;
				continue;
			}
			if (joints.tailSlamActive > 0.5F) {
				float slamPitch = MoleAnimationTimeline.tailSlamLocalPitch(depth, joints.tailSlamTime);
				part.xRot = MolePose.axis(0, slamPitch, false, false);
				part.yRot = 0;
				part.zRot = 0;
				if (depth == 0) {
					float sx = part.xScale, sy = part.yScale, sz = part.zScale;
					MoleRouletteClientAnimator.afterRender(entityId, () -> { part.xScale = sx; part.yScale = sy; part.zScale = sz; });
					float sc = joints.tailSlamScale;
					part.xScale = part.yScale = part.zScale = sc;
				}
				continue;
			}
			if (joints.peek > 0) {
                FoxRig profile = FoxRig.BEDROCK;
                part.xRot = profile.tailPitch(depth)*joints.peek + (depth == 0 ? joints.tailRootPitch : 0);
                part.yRot = joints.peekYaw(depth);
                part.zRot = 0;
                if (depth == 0) {
                    float sx = part.xScale, sy = part.yScale, sz = part.zScale;
                    MoleRouletteClientAnimator.afterRender(entityId, () -> { part.xScale = sx; part.yScale = sy; part.zScale = sz; });
                    part.xScale = part.yScale = part.zScale = (float)(1+(profile.tailScale-1)*joints.peek);
                }
                continue;
            }
            float wave = (float)Math.sin(t * 0.42F - depth * 0.55F);
            float tremble = (float)Math.sin(t * 2.1F - depth * 0.4F) * joints.tailTension;
            if (depth == 0) {
                part.xRot = ix + joints.tailRootPitch;
				part.yRot = iy + joints.tailWag * 0.25F * wave + tremble * 0.05F;
				part.zRot = iz + joints.tailWag * wave + tremble * 0.09F;
			} else {
				part.xRot = ix * (1.0F - joints.tailFlatten);
				part.yRot = iy + joints.tailWag * 0.14F * wave + tremble * 0.04F;
				part.zRot = iz + joints.tailWag * 0.30F * wave + tremble * 0.07F;
			}
		}
	}

	private static void driveGeckoTailChain(Map<String, AnimatedGeoBone> bones, int entityId, MolePose joints, float t) {
		TailRig<AnimatedGeoBone> rig = GECKO.get(bones);
		if (rig == null) {
			if (GECKO.size() >= 32) GECKO.clear();
			Map<AnimatedGeoBone, AnimatedGeoBone> parents = new java.util.IdentityHashMap<>();
			for (AnimatedGeoBone b : bones.values()) {
				for (AnimatedGeoBone child : b.children()) parents.put(child, b);
			}
			GECKO.put(bones, rig = new TailRig<>(bones, parents::get));
		}
		rig.save(entityId);
		for (int i = 0; i < rig.parts.size(); i++) {
			AnimatedGeoBone bone = rig.parts.get(i);
			int depth = rig.depth[i];
			float ix = bone.getInitialSnapshot().rotationValueX;
			float iy = bone.getInitialSnapshot().rotationValueY;
			float iz = bone.getInitialSnapshot().rotationValueZ;
			if (joints.tailWhipActive > 0.5F) {
				float whip = MoleAnimationTimeline.tailWhipLocalYaw(depth, joints.tailWhipTime);
				bone.setRotation(MolePose.axis(0, MoleMaidAnimHook.whipPitch(depth, joints.tailWhipTime), true, false),
						MolePose.axis(0, whip, true, false), 0);
				continue;
			}
			if (joints.tailSlamActive > 0.5F) {
				float slamPitch = MoleAnimationTimeline.tailSlamLocalPitch(depth, joints.tailSlamTime);
				bone.setRotation(MolePose.axis(0, slamPitch, true, false), 0, 0);
				if (depth == 0) {
					float sx = bone.getScaleX(), sy = bone.getScaleY(), sz = bone.getScaleZ();
					MoleRouletteClientAnimator.afterRender(entityId, () -> bone.setScale(sx, sy, sz));
					float sc = joints.tailSlamScale;
					bone.setScale(sc, sc, sc);
				}
				continue;
			}
            if (joints.peek > 0) {
                FoxRig profile = bones.containsKey("FoxTailA") ? FoxRig.FOX : FoxRig.WINE;
                bone.setRotation(-profile.tailPitch(depth)*joints.peek - (depth == 0 ? joints.tailRootPitch : 0),
                        -joints.peekYaw(depth), 0);
                if (depth == 0) {
                    float x = bone.getScaleX(), y = bone.getScaleY(), z = bone.getScaleZ();
                    MoleRouletteClientAnimator.afterRender(entityId, () -> bone.setScale(x,y,z));
                    float scale = (float)(1+(profile.tailScale-1)*joints.peek);
                    bone.setScale(scale,scale,scale);
                }
                continue;
            }
            float wave = (float)Math.sin(t * 0.42F - depth * 0.55F);
            float tremble = (float)Math.sin(t * 2.1F - depth * 0.4F) * joints.tailTension;
            if (depth == 0) {
                // GeckoLib negates X/Y relative to Bedrock/Blockbench while keeping Z sign.
				bone.setRotation(
						ix - joints.tailRootPitch,
						iy - joints.tailWag * 0.25F * wave - tremble * 0.05F,
						iz + joints.tailWag * wave + tremble * 0.09F);
			} else {
				bone.setRotation(
						ix * (1.0F - joints.tailFlatten),
						iy - joints.tailWag * 0.14F * wave - tremble * 0.04F,
						iz + joints.tailWag * 0.30F * wave + tremble * 0.07F);
			}
		}
	}

    public static void applyToGecko(AnimatedGeoModel model, LivingEntity entity) {
		if (model == null || entity == null) {
			return;
		}
		if (entity instanceof EntityMaid && ((EntityMaid) entity).isYsmModel()) {
			return;
		}
		if (model.bones() == null || model.bones().isEmpty()) return;
		seatMiniFox(model, entity);
		EntityAnimCache.BonePose roulette = io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.sampleMaid(entity);
		MaidBatPose held = roulette == null ? MaidBatRenderer.pose(entity) : null;
		if (held != null && held.carrying) {
			AnimatedGeoBone arm = model.rightArm();
			if (arm != null && arm.getInitialSnapshot() != null) arm.setRotation(arm.getInitialSnapshot().rotationValueX-held.pitch,
					arm.getInitialSnapshot().rotationValueY-held.rightYaw,arm.getInitialSnapshot().rotationValueZ);
			return;
		}
		if (MoleRouletteClient.needsTailObservation(entity, model)) MoleRouletteClient.observeTail(entity, model, model.bones().keySet());
		EntityAnimCache.BonePose pose = roulette != null ? roulette : MaidBaseballAnimation.sample(entity);
		boolean batting = pose != null && pose.hasHeadOverride;
		if (pose == null) pose = io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator.sampleMaid(entity);
		if (pose == null) pose = BilliardsClientAnimator.sampleMaid(entity);
		if (pose == null) pose = io.github.hiroaaaa.ballsports.card.client.AirClient.pose(entity);
		if (pose == null) pose = XiangqiClientAnimator.sampleMaid(entity);
		if (pose == null) pose = EntityAnimCache.sample(entity.getId());
		if (pose == null) {
			if (!io.github.hiroaaaa.ballsports.compat.maid.hockey.client.HockeyMaidClientAnimator.applyToGecko(model, entity)) {
				io.github.hiroaaaa.ballsports.compat.maid.soccer.client.SoccerMaidClientAnimator.applyToGecko(model, entity);
			}
			return;
		}
		Map<String, AnimatedGeoBone> bones = model.bones();
		boolean pull = roulette != null && MoleRouletteClientAnimator.pullVictim(entity.getId());
		boolean rouletteFinale = roulette != null && MoleRouletteClientAnimator.isFinale(entity.getId());
		boolean rouletteHitCheer = roulette != null && MoleRouletteClientAnimator.isHitCelebrating(entity.getId());
		boolean rouletteCheer = rouletteFinale || rouletteHitCheer;
		MolePose reaction = roulette == null ? null : MoleRouletteClientAnimator.joints(entity.getId());
		float restWeight = rouletteCheer ? 0 : reaction == null ? 1 : 1-Math.max(reaction.proud, reaction.happy);
        if (pull) {
            // Parent idle transforms would otherwise move both the face and tail attachment.
            for (String name : new String[]{"Root","AllBody","UpBody","MHead","AllHead","Arm","Arms","clothe"}) {
                AnimatedGeoBone parent = bones.get(name);
                if (parent == null) continue;
                float x = parent.getRotationX(), y = parent.getRotationY(), z = parent.getRotationZ();
                float px = parent.getPositionX(), py = parent.getPositionY(), pz = parent.getPositionZ();
                MoleRouletteClientAnimator.afterRender(entity.getId(), () -> {
                    parent.setRotation(x,y,z);
                    parent.setPosition(px,py,pz);
                });
                parent.setRotation(parent.getInitialSnapshot().rotationValueX, parent.getInitialSnapshot().rotationValueY,
                        parent.getInitialSnapshot().rotationValueZ);
                parent.setPosition(0,0,0);
            }
        }
		if (rouletteCheer) {
			MaidMoleMalletHelper.rememberGeckoModel(entity.getId(), model);
			MoleRouletteClientAnimator.afterRender(entity.getId(), () -> MaidMoleMalletHelper.forgetGeckoModel(entity.getId()));
			// Reset ancestor body/arm keyframes (idle/walk/run/sit/game_lost) so parents cannot pitch cheering arms forward.
			for (String name : new String[]{"AllBody", "MAllbody", "UpBody", "MUpBody", "UpperBody", "MUpperBody", "Arm", "Arms"}) {
				AnimatedGeoBone parent = bones.get(name);
				if (parent == null) continue;
				float x = parent.getRotationX(), y = parent.getRotationY(), z = parent.getRotationZ();
				MoleRouletteClientAnimator.afterRender(entity.getId(), () -> parent.setRotation(x, y, z));
				parent.setRotation(parent.getInitialSnapshot().rotationValueX,
						parent.getInitialSnapshot().rotationValueY,
						parent.getInitialSnapshot().rotationValueZ);
			}
		}
		if (roulette != null) {
			MoleRouletteClientAnimator.markBoneMallet(entity.getId());
			AnimatedGeoBone right = firstGeo(bones, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
			AnimatedGeoBone left = firstGeo(bones, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
			AnimatedGeoBone rightLower = firstGeo(bones, "RightLowerLeg", "legRightDown", "rightLowerLeg", "shinRight", "calfRight", "RightShin");
			AnimatedGeoBone leftLower = firstGeo(bones, "LeftLowerLeg", "legLeftDown", "leftLowerLeg", "shinLeft", "calfLeft", "LeftShin");
			AnimatedGeoBone rightFoot = firstGeo(bones, "RightFoot", "footRight", "rightFoot", "right_foot");
			AnimatedGeoBone leftFoot = firstGeo(bones, "LeftFoot", "footLeft", "leftFoot", "left_foot");
			AnimatedGeoBone legsGroup = firstGeo(bones, "Legs", "DownBody");
			AnimatedGeoBone rFore = firstGeo(bones, "RightForeArm", "armRightFore", "RightHand");
			AnimatedGeoBone lFore = firstGeo(bones, "LeftForeArm", "armLeftFore", "LeftHand");
			for (AnimatedGeoBone part : new AnimatedGeoBone[]{right, left, rightLower, leftLower, rightFoot, leftFoot, legsGroup,
					model.head(), model.rightArm(), model.leftArm(),
					firstGeo(bones, "Head", "head"),
					firstGeo(bones, "UpperBody", "UpBody", "body", "Body", "AllBody"),
					rFore, lFore,
					firstGeo(bones, "RightArm", "armRight", "rightArm", "right_arm"),
					firstGeo(bones, "LeftArm", "armLeft", "leftArm", "left_arm")}) {
				if (part == null) continue;
				float x = part.getRotationX(), y = part.getRotationY(), z = part.getRotationZ();
				MoleRouletteClientAnimator.afterRender(entity.getId(), () -> part.setRotation(x,y,z));
			}
			// Clear sit/walk calf & foot keyframes so winners/jumpers never fold knees backward into a midair kneel.
			for (AnimatedGeoBone limb : new AnimatedGeoBone[]{rightLower, leftLower, rightFoot, leftFoot, legsGroup}) {
				if (limb == null) continue;
				limb.setRotation(limb.getInitialSnapshot().rotationValueX,
						limb.getInitialSnapshot().rotationValueY,
						limb.getInitialSnapshot().rotationValueZ);
			}
			if (rouletteCheer) {
				for (AnimatedGeoBone fore : new AnimatedGeoBone[]{rFore, lFore}) {
					if (fore == null) continue;
					boolean isForeArm = fore == bones.get("RightForeArm") || fore == bones.get("armRightFore")
							|| fore == bones.get("LeftForeArm") || fore == bones.get("armLeftFore");
					if (isForeArm) {
						fore.setRotation(-reaction.elbow, 0.0F, 0.0F);
					} else {
						fore.setRotation(fore.getInitialSnapshot().rotationValueX - reaction.elbow,
								fore.getInitialSnapshot().rotationValueY,
								fore.getInitialSnapshot().rotationValueZ);
					}
				}
			}
			MolePose joints = reaction;
			float spread = MoleRouletteClientAnimator.spread(entity.getId());
			expression(bones, entity.getId(), joints);
			if (joints.proud > 0) {
				if (rFore != null) rFore.setRotation(0,0,joints.foreRoll);
				if (lFore != null) lFore.setRotation(0,0,-joints.foreRoll);
			}
			if (right != null) right.setRotation(MolePose.axis(right.getInitialSnapshot().rotationValueX,joints.rightLeg,true,false),
					right.getInitialSnapshot().rotationValueY, right.getInitialSnapshot().rotationValueZ + spread);
			if (left != null) left.setRotation(MolePose.axis(left.getInitialSnapshot().rotationValueX,joints.leftLeg,true,false),
					left.getInitialSnapshot().rotationValueY, left.getInitialSnapshot().rotationValueZ - spread);
		}
		if (pose.kick != 0 || pose.tailSweep != 0 || MoleRouletteClientAnimator.needsTailPose(entity.getId())) {
			AnimatedGeoBone foot = firstGeo(bones, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
			if (roulette == null && foot != null) foot.setRotationX(foot.getInitialSnapshot().rotationValueX + pose.kick);
			if (roulette != null && MoleRouletteClientAnimator.needsTailPose(entity.getId())) {
				MolePose joints = reaction;
				float animTime = entity.age + net.minecraft.client.MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(false);
				driveGeckoTailChain(bones, entity.getId(), joints, animTime);
			} else if (pose.tailSweep != 0) {
				AnimatedGeoBone tail = firstGeo(bones, "MTail", "Tail", "tail", "tail_root", "FoxTail", "tail1");
				if (tail == null) tail = tailRoot(bones);
				if (tail != null) {
					AnimatedGeoBone part = tail;
					float rot = part.getRotationY();
					MoleRouletteClientAnimator.afterRender(entity.getId(), () -> part.setRotationY(rot));
					tail.setRotationY(tail.getInitialSnapshot().rotationValueY + pose.tailSweep);
				}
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
			if (roulette != null && body != null && Math.abs(pose.bodyRotX) > 1e-4F) {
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
		float geoArmInitWeight = rouletteCheer ? 0.0F : 1.0F;
		if (rightArm != null) {
			float initX = rightArm.getInitialSnapshot().rotationValueX;
			float initY = rightArm.getInitialSnapshot().rotationValueY;
			float initZ = rightArm.getInitialSnapshot().rotationValueZ;
			float extraPitch = (!pull && !pose.celebrateActive && !rouletteCheer && rightFore == null) ? (0.45F * pose.rightForeArmRotX) : 0.0F;
			rightArm.setRotation(
					(geoArmInitWeight * initX) - (pose.rightArmRotX + extraPitch),
					(geoArmInitWeight * initY) - pose.rightArmRotY,
					(restWeight * initZ) + pose.rightArmRotZ);
		}
		if (rightFore != null && !rouletteCheer) {
			rightFore.setRotationX(rightFore.getInitialSnapshot().rotationValueX - pose.rightForeArmRotX);
		}
		if (leftArm != null) {
			float initX = leftArm.getInitialSnapshot().rotationValueX;
			float initY = leftArm.getInitialSnapshot().rotationValueY;
			float initZ = leftArm.getInitialSnapshot().rotationValueZ;
			float extraLeft = (!pull && !pose.celebrateActive && !rouletteCheer && leftFore == null) ? (0.35F * pose.leftForeArmRotX) : 0.0F;
			leftArm.setRotation(
					(geoArmInitWeight * initX) - (pose.leftArmRotX + extraLeft),
					(geoArmInitWeight * initY) - pose.leftArmRotY,
					(restWeight * initZ) + pose.leftArmRotZ);
		}
		if (leftFore != null && !rouletteCheer) {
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

	private static final Map<AnimatedGeoBone, Map<AnimatedGeoBone, Boolean>> DESCENDANTS = new java.util.IdentityHashMap<>();

	private static boolean isGeoDescendant(AnimatedGeoBone parent, AnimatedGeoBone target) {
		if (parent == null || target == null) return false;
		Map<AnimatedGeoBone, Boolean> known = DESCENDANTS.get(parent);
		if (known == null) {
			if (DESCENDANTS.size() >= 32) DESCENDANTS.clear();
			DESCENDANTS.put(parent, known = new java.util.IdentityHashMap<>());
		}
		Boolean found = known.get(target);
		if (found == null) {
			found = findDescendant(parent, target);
			known.put(target, found);
		}
		return found;
	}

	private static boolean findDescendant(AnimatedGeoBone parent, AnimatedGeoBone target) {
		if (parent == null || target == null) {
			return false;
		}
		if (parent == target) {
			return true;
		}
		for (AnimatedGeoBone child : parent.children()) {
			if (child == target || findDescendant(child, target)) {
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
