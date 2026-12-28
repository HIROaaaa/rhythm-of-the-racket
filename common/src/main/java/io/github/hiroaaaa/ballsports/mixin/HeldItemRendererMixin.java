package io.github.hiroaaaa.ballsports.mixin;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;

import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingRenderer;
import io.github.hiroaaaa.ballsports.core.client.PaddlePoseCache;
import io.github.hiroaaaa.ballsports.core.client.BallSportsAnimations;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClient;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientState;
import io.github.hiroaaaa.ballsports.core.client.BallSportsModelPose;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import java.util.ArrayDeque;
import java.util.Deque;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 球拍姿态/挥拍动画的渲染注入。
 *
 * <p>第一人称与第三人称都在 {@code HeldItemRenderer.renderItem} 处注入（已处于手部坐标系原点，
 * 不再在摄像机原点旋转而把拍子甩出屏幕）；同时在 {@code renderFirstPersonItem} 中抑制原版挥臂下砍动作，
 * 让第一人称挥拍与拍面角度完全由 {@link BallSportsAnimations} 控制。
 */
@Mixin(HeldItemRenderer.class)
public class HeldItemRendererMixin {

	@Unique
	private final Deque<Boolean> ballsports$firstPersonPaddleStack = new ArrayDeque<Boolean>();

	@Unique
	private float ballsports$firstPersonTickDelta;

	@Unique
	private final Deque<Boolean> ballsports$renderItemPushStack = new ArrayDeque<Boolean>();

	@Inject(method = "renderFirstPersonItem", at = @At("HEAD"), cancellable = true)
	private void ballsports$trackFirstPerson(AbstractClientPlayerEntity player, float tickDelta,
											 float pitch, Hand hand, float swingProgress, ItemStack item,
											 float equipProgress, MatrixStack matrices,
											 VertexConsumerProvider vertexConsumers, int light,
											 CallbackInfo ci) {
		if (io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClient.externalCamera()
				|| TableTopDownCamera.isTopDownOrBlending()
				|| io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerCloseupCamera.isActive()
				|| VolleyClient.first(player,hand,matrices,vertexConsumers,light)
				|| BattingRenderer.first(player, hand, tickDelta, matrices, vertexConsumers, light)) {
			ci.cancel();
			return;
		}
		boolean paddleInFirstPerson = io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem.isPingPongPaddle(item)
				|| item.getItem() instanceof io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem
				|| item.getItem() instanceof io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem
				|| io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem.isToyHammer(item)
				|| (item.getItem() instanceof BilliardsCueItem
				&& (BilliardsAimController.isInStance() || BilliardsAimController.isStrokeAnimating()));
		this.ballsports$firstPersonPaddleStack.push(Boolean.valueOf(paddleInFirstPerson));
		this.ballsports$firstPersonTickDelta = tickDelta;
	}

	@Inject(method = "renderFirstPersonItem", at = @At("RETURN"))
	private void ballsports$clearFirstPerson(AbstractClientPlayerEntity player, float tickDelta,
											 float pitch, Hand hand, float swingProgress, ItemStack item,
											 float equipProgress, MatrixStack matrices,
											 VertexConsumerProvider vertexConsumers, int light,
											 CallbackInfo ci) {
		if (!this.ballsports$firstPersonPaddleStack.isEmpty()) {
			this.ballsports$firstPersonPaddleStack.pop();
		}
	}

	/** Cancel vanilla swing offset non-exclusively when holding a paddle/racket/hammer/active cue. */
	@Inject(
			method = "applySwingOffset(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/util/Arm;F)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void ballsports$suppressVanillaSwing(MatrixStack matrices, Arm arm, float swingProgress,
											   CallbackInfo ci) {
		if (!this.ballsports$firstPersonPaddleStack.isEmpty()
				&& Boolean.TRUE.equals(this.ballsports$firstPersonPaddleStack.peek())) {
			ci.cancel();
		}
	}

	@Inject(method = "renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;"
			+ "Lnet/minecraft/client/render/model/json/ModelTransformationMode;Z"
			+ "Lnet/minecraft/client/util/math/MatrixStack;"
			+ "Lnet/minecraft/client/render/VertexConsumerProvider;I)V", at = @At("HEAD"), cancellable = true)
	private void ballsports$beforeRenderItem(LivingEntity entity, ItemStack item,
										   ModelTransformationMode mode,
										   boolean leftHanded, MatrixStack matrices,
										   VertexConsumerProvider vertexConsumers, int light,
										   CallbackInfo ci) {
		if (entity == null || matrices == null) {
			this.ballsports$renderItemPushStack.push(Boolean.FALSE);
			return;
		}
		boolean isPingPong = io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem.isPingPongPaddle(item);
		boolean isBadminton = item.getItem() instanceof io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
		boolean isCue = item.getItem() instanceof BilliardsCueItem;
		boolean isToyHammer = io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem.isToyHammer(item);
		boolean isHockeyStick = item.getItem() instanceof io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
		if (isHockeyStick && entity instanceof AbstractClientPlayerEntity) {
			if (io.github.hiroaaaa.ballsports.core.util.YsmBridge.hasExplicitYsmModel(entity)) {
				this.ballsports$renderItemPushStack.push(Boolean.FALSE);
				return;
			}
			boolean fp = mode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND
					|| mode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND;
			boolean tp = mode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND
					|| mode == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND;
			if (fp || tp) {
				matrices.push();
				this.ballsports$renderItemPushStack.push(Boolean.TRUE);
				float td = fp ? this.ballsports$firstPersonTickDelta
						: MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(false);
				if (fp) {
					io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator
							.applyFirstPersonStick(matrices, (AbstractClientPlayerEntity) entity, leftHanded, td);
				} else {
					io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator
							.applyThirdPersonStick(matrices, (AbstractClientPlayerEntity) entity, leftHanded, td);
				}
				return;
			}
			this.ballsports$renderItemPushStack.push(Boolean.FALSE);
			return;
		}
		if (isToyHammer && entity instanceof AbstractClientPlayerEntity
				&& (mode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND
				|| mode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND)) {
			matrices.push();
			this.ballsports$renderItemPushStack.push(Boolean.TRUE);
			io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClientAnimator.applyFirstPersonHammer(
					matrices, (AbstractClientPlayerEntity) entity, leftHanded);
			return;
		}
		if (isCue) {
			if (BilliardsClientAnimator.shouldHideHeldCue(entity, mode)) {
				ci.cancel();
				return;
			}
			matrices.push();
			this.ballsports$renderItemPushStack.push(Boolean.TRUE);
			BilliardsClientAnimator.applyCueItemTransform(entity, item, mode, leftHanded, matrices);
			return;
		}
		MinecraftClient mc = MinecraftClient.getInstance();
		AbstractClientPlayerEntity localPlayer = mc.player;
		boolean servePressedOffhand = localPlayer == entity && BallSportsClientState.isBadmintonServePressed();
		boolean serveSwingingOffhand = localPlayer == entity && BallSportsClientState.isBadmintonSwinging()
				&& (BallSportsClientState.badmintonMotionType() == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND
				|| BallSportsClientState.badmintonMotionType() == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_FOREHAND);
		boolean serveReadyStance = localPlayer == entity && !servePressedOffhand && !serveSwingingOffhand
				&& entity.getMainHandStack().getItem() instanceof io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem
				&& entity.getOffHandStack().isOf(ModItems.SHUTTLECOCK)
				&& mc.world != null
				&& !io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasLiveRallyShuttleNear(mc.world, entity.getPos());
		boolean isOffhandShuttle = item.isOf(ModItems.SHUTTLECOCK)
				&& (mode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND || mode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND)
				&& (servePressedOffhand || serveSwingingOffhand || serveReadyStance);
		if (!isPingPong && !isBadminton && !isOffhandShuttle) {
			this.ballsports$renderItemPushStack.push(Boolean.FALSE);
			return;
		}
		if (isOffhandShuttle) {
			matrices.push();
			this.ballsports$renderItemPushStack.push(Boolean.TRUE);
			BallSportsClientState.BadmintonMotionType sm = serveSwingingOffhand
					? BallSportsClientState.badmintonMotionType()
					: (BallSportsClientState.badmintonServeStyle() == BallSportsClientState.BadmintonServeStyle.BACKHAND
					? BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND
					: BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_FOREHAND);
			BallSportsAnimations.BadmintonPhases bp = BallSportsAnimations.computeBadmintonPhases(
					serveSwingingOffhand, BallSportsClientState.badmintonSwingProgress(),
					servePressedOffhand,
					servePressedOffhand ? BallSportsClientState.badmintonServeVisualChargeRatio() : 0.0F,
					serveSwingingOffhand ? BallSportsClientState.badmintonSwingStartWindup() : 0.0F,
					sm);
			float sign = leftHanded ? 1.0F : -1.0F;
			if (sm == BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND) {
				// 反手发球副手：在胸前横向拍面正前方轻捏羽毛球羽尖，蓄力稳住，松手瞬间微微前松下让
				float readyW = serveReadyStance ? 0.62F : Math.max(0.62F * (1.0F - bp.strike), bp.windup);
				matrices.translate(0.26F * sign * readyW, -0.01F * readyW - 0.08F * bp.strike,
						-0.25F * Math.max(readyW, 0.22F * bp.strike));
			} else {
				// 正手发球副手：伸向持拍手一侧（屏幕偏右）水平持球，松手瞬间向右下明显放球下落
				float readyW = serveReadyStance ? 0.50F : Math.max(0.50F * (1.0F - bp.strike), bp.windup);
				matrices.translate(0.44F * sign * readyW + 0.08F * sign * bp.strike,
						-0.06F * readyW - 0.20F * bp.strike,
						-0.24F * Math.max(readyW, 0.30F * bp.strike));
			}
			return;
		}
		// 胜利庆祝期间纯客户端跳过女仆手持羽毛球拍渲染（同时覆盖 Bedrock 与 GeckoLib 手持渲染层，不改动服务端物品栏）
		if (entity != null && !(entity instanceof AbstractClientPlayerEntity) && isBadminton
				&& io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.isCelebrating(entity.getId())) {
			ci.cancel();
			return;
		}

		boolean firstPerson = mode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND
				|| mode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND;
		boolean thirdPerson = mode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND
				|| mode == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND;
		if (!firstPerson && !thirdPerson) {
			this.ballsports$renderItemPushStack.push(Boolean.FALSE);
			return;
		}

		matrices.push();
		this.ballsports$renderItemPushStack.push(Boolean.TRUE);

		float tickDelta = firstPerson ? this.ballsports$firstPersonTickDelta : mc.getRenderTickCounter().getTickDelta(false);
		ClientPlayerEntity self = mc.player;
		boolean isSelf = entity == self;

		if (thirdPerson && !(entity instanceof AbstractClientPlayerEntity)) {
			BallSportsAnimations.applyMaidThirdPersonRacket(
					matrices, entity.getId(), isBadminton, entity.getHandSwingProgress(tickDelta), leftHanded);
			return;
		}

		if (isBadminton) {
			BallSportsAnimations.ResolvedBadmintonPose resolved =
					BallSportsAnimations.resolveBadmintonPose(entity, isSelf, tickDelta);
			if (firstPerson) {
				BallSportsAnimations.applyBadmintonFirstPerson(
						matrices, resolved.phases, resolved.motion, resolved.airborne, leftHanded);
			} else {
				BallSportsModelPose.PoseState pose = entity instanceof AbstractClientPlayerEntity
						? BallSportsModelPose.lookup(entity.getUuid())
						: null;
				BallSportsAnimations.applyBadmintonThirdPerson(
						matrices, resolved.phases, resolved.motion, pose, leftHanded);
			}
			return;
		}

		double tilt;
		double sideTilt;
		PlayerHand hand;
		StrokeType stroke;
		BallSportsAnimations.Phases phases;

		if (isSelf) {
			tilt = BallSportsClientState.tilt();
			sideTilt = BallSportsClientState.sideTilt();
			hand = BallSportsClientState.hand();
			StrokeType preview = BallSportsClient.previewStroke(mc);
			stroke = preview != null ? preview : BallSportsClientState.lastStroke();
			phases = BallSportsAnimations.computePhases(
					BallSportsClientState.isSwinging(),
					BallSportsClientState.swingProgress(tickDelta),
					BallSportsClientState.isCharging(),
					BallSportsClientState.chargeRatio(tickDelta),
					BallSportsClientState.swingStartWindup());
		} else {
			PaddlePoseCache.Pose pose = PaddlePoseCache.get(entity.getUuid());
			tilt = pose.tilt;
			sideTilt = pose.sideTilt;
			hand = pose.hand;
			stroke = pose.stroke;
			phases = BallSportsAnimations.computePhases(
					pose.swingTicks > 0,
					PaddlePoseCache.swingProgressOf(pose, tickDelta),
					false, 0.0, pose.swingStartWindup);
		}

		if (firstPerson) {
			boolean inTable = entity instanceof AbstractClientPlayerEntity
					&& ballsports$isInTable((AbstractClientPlayerEntity) entity);
			float handBlend = isSelf
					? BallSportsClientState.handBlend(tickDelta)
					: (hand == PlayerHand.BACKHAND ? 1.0F : 0.0F);
			PaddlePoseCache.Pose cachedHidden = entity != null ? PaddlePoseCache.get(entity.getUuid()) : null;
			boolean inHiddenPose = cachedHidden != null && cachedHidden.hiddenServeTicks > 0
					&& (isSelf ? (!BallSportsClientState.isCharging() && !BallSportsClientState.isSwinging()) : cachedHidden.swingTicks <= 0);
			if (inHiddenPose) {
				float hiddenBlend = Math.min(1.0F, cachedHidden.hiddenServeTicks / 4.0F);
				float handMirror = leftHanded ? -1.0F : 1.0F;
				matrices.translate(0.08F * handMirror * hiddenBlend, -0.05F * hiddenBlend, -0.05F * hiddenBlend);
				matrices.multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Y.rotationDegrees(18.0F * handMirror * hiddenBlend));
			}
			BallSportsAnimations.applyFirstPerson(matrices, tilt, sideTilt, phases, hand, handBlend, stroke, inTable, leftHanded);
		} else {
			float progress = isSelf
					? (BallSportsClientState.isSwinging() ? BallSportsClientState.swingProgress(tickDelta) : 0.0F)
					: PaddlePoseCache.swingProgressOf(PaddlePoseCache.get(entity.getUuid()), tickDelta);
			BallSportsModelPose.PoseState pose = entity instanceof AbstractClientPlayerEntity
					? BallSportsModelPose.lookup(entity.getUuid())
					: null;
			BallSportsAnimations.applyThirdPersonWrist(
					matrices, tilt, sideTilt, progress, hand, stroke, phases, pose, leftHanded);
		}
	}

	@Inject(method = "renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;"
			+ "Lnet/minecraft/client/render/model/json/ModelTransformationMode;Z"
			+ "Lnet/minecraft/client/util/math/MatrixStack;"
			+ "Lnet/minecraft/client/render/VertexConsumerProvider;I)V", at = @At("RETURN"))
	private void ballsports$afterRenderItem(LivingEntity entity, ItemStack item,
										  ModelTransformationMode mode,
										  boolean leftHanded, MatrixStack matrices,
										  VertexConsumerProvider vertexConsumers, int light,
										  CallbackInfo ci) {
		if (!this.ballsports$renderItemPushStack.isEmpty()
				&& Boolean.TRUE.equals(this.ballsports$renderItemPushStack.pop())) {
			matrices.pop();
		}
	}

	@Unique
	private static boolean ballsports$isInTable(AbstractClientPlayerEntity player) {
		double eyeY = player.getEyePos().y;
		return eyeY > 1.25 && eyeY < 1.62;
	}
}
