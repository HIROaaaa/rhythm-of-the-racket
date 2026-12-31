package io.github.hiroaaaa.ballsports.mixin;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;

import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingRenderer;
import io.github.hiroaaaa.ballsports.core.client.BallSportsModelPose;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Arm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 把乒乓球动作写进**玩家模型骨骼**（自己与别人、第一/第三人称的玩家模型都走这里）。
 *
 * <h2>驱动方式</h2>
 * 直接在模型 {@code setAngles} 末尾叠加平滑姿态，每帧执行以下步骤：
 * <ol>
 *   <li>推进一次平滑状态（{@link BallSportsModelPose#updateAndStep}）；</li>
 *   <li>把旋转叠加到模型骨骼，并直接调 {@code IBendHelper.initBend/bend}
 *       做肘部 / 腰胯 / 膝盖的顶点弯曲（{@link BallSportsModelPose#applyToModel}）；</li>
 *   <li>把内层骨骼的变换复制到外层皮肤（袖子 / 外套 / 裤腿），保持第二层皮肤同步。</li>
 * </ol>
 *
 * <h2>为什么注入在 setAngles 的末尾</h2>
 * 原版每帧先用 {@code setAngles} 把走路摆动、手臂姿态算进 {@code ModelPart.pitch/yaw/roll}，
 * 我们在它算完之后**叠加**乒乓球动作 —— 于是「走路摆手」和「打球挥拍」能共存。
 * 用 RETURN 而不是 TAIL：这里做的是加法，TAIL 在方法提前 return 时可能命中两次，导致每帧累加。
 */
@Mixin(value = PlayerEntityModel.class, priority = 1500)
public class PlayerEntityModelMixin {

	@Unique
	private boolean ballsports$billiardsPivotsDirty;

	@Unique
	private static PlayerEntityModel<?> ballsports$completeModel(Object candidate) {
		if (!(candidate instanceof PlayerEntityModel)) return null;
		PlayerEntityModel<?> model = (PlayerEntityModel<?>) candidate;
		return model.body != null && model.jacket != null && model.head != null && model.hat != null
				&& model.leftArm != null && model.rightArm != null && model.leftLeg != null && model.rightLeg != null
				&& model.leftSleeve != null && model.rightSleeve != null && model.leftPants != null && model.rightPants != null
				? model : null;
	}

	@Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
	private void ballsports$restorePlayerPivots(LivingEntity entity, float limbAngle, float limbDistance,
												float animationProgress, float headYaw, float headPitch,
												CallbackInfo ci) {
		if (this.ballsports$billiardsPivotsDirty) {
			PlayerEntityModel<?> model = ballsports$completeModel(this);
			if (model == null) return;
			BattingRenderer.reset(model);
			BilliardsClientAnimator.restoreStandingPivots(model);
			this.ballsports$billiardsPivotsDirty = false;
		}
	}

	@Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("RETURN"))
	private void ballsports$applyPaddlePose(LivingEntity entity, float limbAngle, float limbDistance,
										  float animationProgress, float headYaw, float headPitch,
										  CallbackInfo ci) {
		if (!(entity instanceof AbstractClientPlayerEntity)) {
			return;
		}
		AbstractClientPlayerEntity player = (AbstractClientPlayerEntity) entity;
		if (io.github.hiroaaaa.ballsports.core.util.YsmBridge.hasExplicitYsmModel(player)) {
			return;
		}
		// 计数：这是「Mixin 到底有没有跑」的唯一直接证据（日志里看不出来，/ballsports diag 里能看）
		BallSportsModelPose.noteMixinHit();

		PlayerEntityModel<?> model = ballsports$completeModel(this);
		if (model == null) return;
		io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose pose =
				io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.sampleMaid(entity);
		if (pose != null) {
			for (net.minecraft.client.model.ModelPart part : new net.minecraft.client.model.ModelPart[]{
					model.head, model.hat, model.body, model.jacket, model.rightArm, model.rightSleeve,
					model.leftArm, model.leftSleeve, model.rightLeg, model.leftLeg, model.rightPants, model.leftPants}) {
				net.minecraft.client.model.ModelTransform original = part.getTransform();
				io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.afterRender(
						entity.getId(), () -> part.setTransform(original));
			}
			model.head.setAngles(pose.headWorldRotX, pose.headWorldRotY, 0);
			float spread = io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.spread(entity.getId());
			model.body.setAngles(pose.bodyRotX, pose.bodyRotY, pose.bodyRotZ);
			// Weld torso, head, and arms around the fixed HumanoidModel hip anchor (0, 12, 0) so waist/legs never detach.
			if (Math.abs(pose.bodyRotX) > 1e-4F || Math.abs(pose.bodyRotY) > 1e-4F || Math.abs(pose.bodyRotZ) > 1e-4F) {
				float[] bp = io.github.hiroaaaa.ballsports.moleroulette.core.MolePose.hipLockedPivot(
						model.body.pivotX, model.body.pivotY, model.body.pivotZ,
						pose.bodyRotX, pose.bodyRotY, pose.bodyRotZ);
				model.body.setPivot(bp[0], bp[1], bp[2]);
				float[] hp = io.github.hiroaaaa.ballsports.moleroulette.core.MolePose.hipLockedPivot(
						model.head.pivotX, model.head.pivotY, model.head.pivotZ,
						pose.bodyRotX, pose.bodyRotY, pose.bodyRotZ);
				model.head.setPivot(hp[0], hp[1], hp[2]);
				float[] rp = io.github.hiroaaaa.ballsports.moleroulette.core.MolePose.hipLockedPivot(
						model.rightArm.pivotX, model.rightArm.pivotY, model.rightArm.pivotZ,
						pose.bodyRotX, pose.bodyRotY, pose.bodyRotZ);
				model.rightArm.setPivot(rp[0], rp[1], rp[2]);
				float[] lp = io.github.hiroaaaa.ballsports.moleroulette.core.MolePose.hipLockedPivot(
						model.leftArm.pivotX, model.leftArm.pivotY, model.leftArm.pivotZ,
						pose.bodyRotX, pose.bodyRotY, pose.bodyRotZ);
				model.leftArm.setPivot(lp[0], lp[1], lp[2]);
			}
			model.rightArm.pitch = pose.rightArmRotX;
			model.leftArm.pitch = pose.leftArmRotX;
			model.rightArm.yaw = pose.rightArmRotY;
			model.leftArm.yaw = pose.leftArmRotY;
			model.rightArm.roll = pose.rightArmRotZ;
			model.leftArm.roll = pose.leftArmRotZ;
			io.github.hiroaaaa.ballsports.moleroulette.core.MolePose joints =
					io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator.joints(entity.getId());
			model.rightLeg.setAngles(joints.rightLeg, 0, spread);
			model.leftLeg.setAngles(joints.leftLeg, 0, -spread);
			ballsports$syncOuterLayers(model);
			return;
		}
		BallSportsModelPose.PoseState st = BallSportsModelPose.stateFor(player.getUuid());
		float tickDelta = MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(false);
		if (VolleyClient.apply(player,model) || io.github.hiroaaaa.ballsports.card.client.RoundScreen.pose(player,model,tickDelta)
				|| io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiClientAnimator.posePlayer(player, model, tickDelta)
				|| io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator.posePlayer(player, model, tickDelta)
				|| BattingRenderer.apply(player, model, tickDelta) || BilliardsClientAnimator.tryApplyPlayerModelPose(player, model, tickDelta)
				|| io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerPlayerAnimator.apply(player, model, tickDelta)
				|| io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator.applyPlayerPose(player, model, tickDelta)) {
			this.ballsports$billiardsPivotsDirty = true;
			BallSportsModelPose.clearModelBendsIfNeeded(st,
					model.rightArm, model.leftArm, model.body, model.rightLeg, model.leftLeg);
			ballsports$syncOuterLayers(model);
			return;
		}
		BallSportsModelPose.updateAndStep(st, player, tickDelta);
		if (st.isRest()) {
			if (BallSportsModelPose.clearModelBendsIfNeeded(st,
					model.rightArm, model.leftArm, model.body, model.rightLeg, model.leftLeg)) {
				ballsports$syncOuterLayers(model);
			}
			return;   // 完全回到原版姿态后就不再碰模型（空手走路保持原样，并让 Sodium 重新走快速通道）
		}

		boolean leftMain = player.getMainArm() == Arm.LEFT;
		BallSportsModelPose.applyToModel(st,
				model.rightArm, model.leftArm, model.body, model.head, model.hat,
				model.rightLeg, model.leftLeg, leftMain);

		// 【第二层皮肤】原版 setAngles 末尾只复制了一次外层，而我们在那之后又改了内层，
		// 不补这一下袖子/外套/裤腿/帽子就会和内层肢体错位
		// （bendy 已 hook copyTransform，弯曲状态也会一起拷过去）。
		ballsports$syncOuterLayers(model);
	}

	@Unique
	private static void ballsports$syncOuterLayers(PlayerEntityModel<?> model) {
		model.hat.copyTransform(model.head);
		model.jacket.copyTransform(model.body);
		model.rightSleeve.copyTransform(model.rightArm);
		model.leftSleeve.copyTransform(model.leftArm);
		model.rightPants.copyTransform(model.rightLeg);
		model.leftPants.copyTransform(model.leftLeg);
	}
}
