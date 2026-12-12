package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsRestCueItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side billiards pose & cue animation state:
 * - Hip-anchored kinematics preventing torso/leg disconnection
 * - Prone standard-cue stance vs higher mechanical rest-cue stance
 * - Smooth 0.30s stance transition & locked pre-shot cue anchor
 * - Real-time tipX/tipY visual English offset over the table
 */
public final class BilliardsClientAnimator {

	public static final float WORLD_CUE_TAKEOVER_BLEND = 0.08F;
	private static final long STROKE_DURATION_NANOS = 550_000_000L;
	private static final long REMOTE_STANCE_TIMEOUT_NANOS = 2_500_000_000L;

	public static final class TableCueVisual {
		public final BlockPos tablePos;
		public final double localYaw;
		public final double elevation;
		public final boolean localPlayer;
		public final double strokeOffset;
		public final boolean usingRestCue;
		public final boolean stroking;
		public final float tipX;
		public final float tipY;
		public final boolean hasLockedOrigin;
		public final double originX;
		public final double originZ;
		public final float stanceBlend;

		public TableCueVisual(BlockPos tablePos,
							  double localYaw,
							  double strokeOffset,
							  boolean usingRestCue,
							  boolean stroking,
							  float tipX,
							  float tipY,
							  boolean hasLockedOrigin,
							  double originX,
							  double originZ,
							  float stanceBlend,
							  double elevation,
							  boolean localPlayer) {
			this.tablePos = tablePos;
			this.localYaw = localYaw;
			this.elevation = elevation;
			this.localPlayer = localPlayer;
			this.strokeOffset = strokeOffset;
			this.usingRestCue = usingRestCue;
			this.stroking = stroking;
			this.tipX = tipX;
			this.tipY = tipY;
			this.hasLockedOrigin = hasLockedOrigin;
			this.originX = originX;
			this.originZ = originZ;
			this.stanceBlend = stanceBlend;
		}
	}

	private static final class ActorPose {
		int entityId = -1;
		BlockPos tablePos;
		boolean stanceActive;
		boolean isLocal;
		float localYaw;
		float anchorYaw;
		float elevation;
		float smoothYaw;
		float power = 0.5F;
		boolean usingRestCue;
		float tipX;
		float tipY;
		float smoothTipX;
		float smoothTipY;
		boolean smoothInit;
		boolean hasLockedOrigin;
		double originX;
		double originZ;
		long strokeStartNanos;
		long lastUpdateNanos;
		float rawProgress;
		float curBlend;
		long lastFrameNanos;
		boolean pivotsDirty;
	}

	private static final Map<UUID, ActorPose> ACTORS = new ConcurrentHashMap<UUID, ActorPose>();

	private BilliardsClientAnimator() {
	}

	public static void clear() {
		ACTORS.clear();
	}

	public static void updateLocalPose(UUID playerUuid,
									   int entityId,
									   BlockPos tablePos,
									   boolean stanceActive,
									   double localYaw,
									   double power,
									   boolean usingRestCue,
									   long strokeStartNanos,
									   float tipX,
									   float tipY,
									   boolean hasOrigin,
									   double originX,
									   double originZ) {
		updateLocalPose(playerUuid, entityId, tablePos, stanceActive, localYaw, power, usingRestCue,
				strokeStartNanos, tipX, tipY, hasOrigin, originX, originZ, localYaw, 0.0);
	}

	public static void updateLocalPose(UUID playerUuid,
									   int entityId,
									   BlockPos tablePos,
									   boolean stanceActive,
									   double localYaw,
									   double power,
									   boolean usingRestCue,
									   long strokeStartNanos,
									   float tipX,
									   float tipY,
									   boolean hasOrigin,
									   double originX,
									   double originZ,
									   double anchorYaw,
									   double elevation) {
		if (playerUuid == null) {
			return;
		}
		ActorPose pose = ACTORS.computeIfAbsent(playerUuid, k -> new ActorPose());
		pose.isLocal = true;
		pose.entityId = entityId;
		if (tablePos != null) {
			pose.tablePos = tablePos;
		}
		pose.stanceActive = stanceActive;
		pose.localYaw = (float) localYaw;
		pose.anchorYaw = (float) anchorYaw;
		pose.elevation = (float) elevation;
		pose.smoothYaw = (float) localYaw;
		pose.power = (float) power;
		pose.usingRestCue = usingRestCue;
		pose.tipX = tipX;
		pose.tipY = tipY;
		pose.smoothTipX = tipX;
		pose.smoothTipY = tipY;
		pose.smoothInit = true;
		pose.hasLockedOrigin = hasOrigin;
		pose.originX = originX;
		pose.originZ = originZ;
		pose.strokeStartNanos = strokeStartNanos;
		pose.lastUpdateNanos = System.nanoTime();
	}

	public static void applyRemotePose(UUID actorUuid,
									   int entityId,
									   BlockPos tablePos,
									   boolean stanceActive,
									   float localYaw,
									   float power,
									   boolean usingRestCue,
									   boolean strokeTrigger,
									   float tipX,
									   float tipY,
									   boolean hasOrigin,
									   double originX,
									   double originZ) {
		applyRemotePose(actorUuid, entityId, tablePos, stanceActive, localYaw, power, usingRestCue,
				strokeTrigger, tipX, tipY, hasOrigin, originX, originZ, localYaw, 0.0F);
	}

	public static void applyRemotePose(UUID actorUuid,
									   int entityId,
									   BlockPos tablePos,
									   boolean stanceActive,
									   float localYaw,
									   float power,
									   boolean usingRestCue,
									   boolean strokeTrigger,
									   float tipX,
									   float tipY,
									   boolean hasOrigin,
									   double originX,
									   double originZ,
									   float anchorYaw,
									   float elevation) {
		if (actorUuid == null) {
			return;
		}
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null && actorUuid.equals(mc.player.getUuid())) {
			if (strokeTrigger && hasOrigin) {
				BilliardsAimController.confirmStrike(tablePos, localYaw, elevation, originX, originZ);
			}
			return;
		}
		ActorPose pose = ACTORS.computeIfAbsent(actorUuid, k -> new ActorPose());
		pose.isLocal = false;
		pose.entityId = entityId;
		if (tablePos != null) {
			pose.tablePos = tablePos;
		}
		pose.stanceActive = stanceActive;
		pose.localYaw = localYaw;
		pose.anchorYaw = anchorYaw;
		pose.elevation = elevation;
		pose.power = MathHelper.clamp(power, (float) BilliardsStanceLogic.MIN_POWER, 1.0F);
		pose.usingRestCue = usingRestCue;
		pose.tipX = tipX;
		pose.tipY = tipY;
		if (!pose.smoothInit || strokeTrigger) {
			pose.smoothYaw = localYaw;
			pose.smoothTipX = tipX;
			pose.smoothTipY = tipY;
			pose.smoothInit = true;
		}
		pose.hasLockedOrigin = hasOrigin;
		pose.originX = originX;
		pose.originZ = originZ;
		pose.lastUpdateNanos = System.nanoTime();
		if (strokeTrigger) {
			pose.strokeStartNanos = pose.lastUpdateNanos;
		} else if (stanceActive) {
			pose.strokeStartNanos = 0L;
		} else {
			pose.stanceActive = false;
			pose.strokeStartNanos = 0L;
			if (!pose.pivotsDirty) {
				ACTORS.remove(actorUuid);
			}
		}
	}

	public static List<TableCueVisual> getActiveTableVisuals(BlockPos tablePos) {
		List<TableCueVisual> out = new ArrayList<TableCueVisual>();
		if (tablePos == null) {
			return out;
		}
		long now = System.nanoTime();
		Iterator<Map.Entry<UUID, ActorPose>> it = ACTORS.entrySet().iterator();
		while (it.hasNext()) {
			ActorPose pose = it.next().getValue();
			boolean stroking = isStrokingNow(pose, now);
			if (!pose.isLocal && pose.strokeStartNanos > 0L && !stroking) {
				pose.strokeStartNanos = 0L;
				pose.stanceActive = false;
			}
			if (!pose.isLocal && (now - pose.lastUpdateNanos) > REMOTE_STANCE_TIMEOUT_NANOS && !stroking) {
				pose.stanceActive = false;
				pose.strokeStartNanos = 0L;
			}
			if (!pose.isLocal && !pose.stanceActive && !stroking && !pose.pivotsDirty) {
				pose.rawProgress = 0.0F;
				pose.curBlend = 0.0F;
				it.remove();
				continue;
			}
			if (pose.tablePos == null || !pose.tablePos.equals(tablePos)) {
				continue;
			}
			boolean wantActive = pose.stanceActive || stroking;
			if (!pose.isLocal && wantActive && (now - pose.lastFrameNanos) > 80_000_000L) {
				pose.rawProgress = 1.0F;
				pose.curBlend = 1.0F;
				pose.smoothYaw = pose.localYaw;
				pose.smoothTipX = pose.tipX;
				pose.smoothTipY = pose.tipY;
				pose.smoothInit = true;
			}
			float blend = pose.isLocal && !stroking
					? (float) BilliardsAimController.getStanceBlend()
					: (wantActive ? Math.max(0.25F, pose.curBlend) : pose.curBlend);
			if (wantActive || blend > WORLD_CUE_TAKEOVER_BLEND) {
				double offset = stroking
						? BilliardsStanceLogic.computeStrokeOffset(strokeProgress(pose, now), pose.power)
						: 0.0;
				double effYaw = (pose.isLocal || !pose.smoothInit) ? pose.localYaw : pose.smoothYaw;
				float effTipX = (pose.isLocal || !pose.smoothInit) ? pose.tipX : pose.smoothTipX;
				float effTipY = (pose.isLocal || !pose.smoothInit) ? pose.tipY : pose.smoothTipY;
				out.add(new TableCueVisual(
						tablePos,
						effYaw,
						offset,
						pose.usingRestCue,
						stroking,
						effTipX,
						effTipY,
						pose.hasLockedOrigin,
						pose.originX,
						pose.originZ,
						MathHelper.clamp(wantActive ? Math.max(0.25F, blend) : blend, 0.0F, 1.0F), pose.elevation, pose.isLocal));
			}
		}
		return out;
	}

	public static boolean tryApplyPlayerModelPose(AbstractClientPlayerEntity player,
												  PlayerEntityModel<?> model,
												  float tickDelta) {
		if (player == null || model == null) {
			return false;
		}
		ActorPose pose = ACTORS.get(player.getUuid());
		if (pose == null) {
			return false;
		}
		long now = System.nanoTime();
		float dt = pose.lastFrameNanos == 0L
				? 0.016F
				: MathHelper.clamp((now - pose.lastFrameNanos) * 1.0e-9F, 0.001F, 0.05F);
		pose.lastFrameNanos = now;

		boolean stroking = isStrokingNow(pose, now);
		boolean holdingCue = BilliardsCueItem.isHoldingCue(player);
		boolean active = holdingCue && (pose.stanceActive || stroking);
		if (!pose.isLocal && (now - pose.lastUpdateNanos) > REMOTE_STANCE_TIMEOUT_NANOS && !stroking) {
			active = false;
			pose.stanceActive = false;
		}

		pose.rawProgress = (float) BilliardsStanceLogic.stepStanceProgress(pose.rawProgress, active, dt);
		pose.curBlend = (float) BilliardsStanceLogic.smoothStanceCurve(pose.rawProgress);
		if (pose.curBlend <= 1.0e-4F && !active) {
			pose.curBlend = 0.0F;
			pose.pivotsDirty = false;
			return false;
		}

		if (pose.isLocal) {
			pose.smoothYaw = pose.localYaw;
			pose.smoothTipX = pose.tipX;
			pose.smoothTipY = pose.tipY;
			pose.smoothInit = true;
		} else {
			float lerpAlpha = 1.0F - (float) Math.exp(-18.0 * dt);
			double yawDiff = BilliardsStanceLogic.shortestArcDiffRad(pose.localYaw, pose.smoothYaw);
			pose.smoothYaw = (float) BilliardsStanceLogic.wrapRadians(pose.smoothYaw + yawDiff * lerpAlpha);
			pose.smoothTipX = MathHelper.lerp(lerpAlpha, pose.smoothTipX, pose.tipX);
			pose.smoothTipY = MathHelper.lerp(lerpAlpha, pose.smoothTipY, pose.tipY);
			pose.smoothInit = true;
		}

		BlockEntity entity = pose.tablePos == null ? null : player.getWorld().getBlockEntity(pose.tablePos);
		if (!(entity instanceof BilliardsTableBlockEntity)) {
			pose.pivotsDirty = false;
			return false;
		}
		BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) entity;
		double strokeMeters = stroking
				? BilliardsStanceLogic.computeStrokeOffset(strokeProgress(pose, now), pose.power)
				: 0.0;
		BilliardsCuePose cue = BilliardsCuePose.resolve(table, pose.smoothYaw, pose.elevation, strokeMeters,
				pose.smoothTipX, pose.smoothTipY, pose.hasLockedOrigin && stroking, pose.originX, pose.originZ);
		if (cue == null) {
			pose.pivotsDirty = false;
			return false;
		}

		boolean leftMain = player.getMainArm() == Arm.LEFT;
		float sideSign = leftMain ? -1.0F : 1.0F;
		boolean rest = pose.usingRestCue || BilliardsCueItem.isUsingRestCue(player);
		float blend = pose.curBlend;
		float bodyYaw = MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw);
		float shotYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), cue.yaw);
		double rearYaw = Math.toRadians(MathHelper.wrapDegrees(shotYaw - bodyYaw));
		Vec3d feet = player.getLerpedPos(tickDelta);
		float modelYaw = (float) Math.toRadians(bodyYaw - 180.0F);
		BilliardsPlayerStance.Result stance = BilliardsPlayerStance.solve(
				modelPoint(table, cue.tip(), feet, modelYaw),
				modelPoint(table, cue.butt(), feet, modelYaw),
				modelPoint(table, cue.hand(false, leftMain), feet, modelYaw),
				modelPoint(table, cue.hand(true, !leftMain), feet, modelYaw),
				rearYaw, cue.elevation, leftMain, rest, blend);

		pose.pivotsDirty = true;
		setPivot(model.body, stance.neck);
		model.body.pitch = (float) stance.pitch;
		model.body.yaw = (float) stance.yaw;
		model.body.roll = 0.0F;
		setPivot(model.head, stance.neck);
		model.head.pitch = MathHelper.lerp(blend, model.head.pitch, (float) Math.toRadians(rest ? 18.0 : 12.0));
		model.head.yaw = (float) stance.yaw;
		model.head.roll = 0.0F;

		model.rightLeg.setPivot((float) stance.hip.x - 1.9F, (float) stance.hip.y, (float) stance.hip.z);
		model.leftLeg.setPivot((float) stance.hip.x + 1.9F, (float) stance.hip.y, (float) stance.hip.z);
		model.rightLeg.pitch = (float) Math.toRadians(10.0F * sideSign * blend);
		model.leftLeg.pitch = (float) Math.toRadians(-12.0F * sideSign * blend);

		boolean slim = player.getSkinTextures().model().getName().equals("slim");
		applyArm(leftMain ? model.leftArm : model.rightArm, stance.rear, leftMain, slim);
		applyArm(leftMain ? model.rightArm : model.leftArm, stance.bridge, !leftMain, slim);
		return true;
	}

	private static BilliardsPlayerStance.Point modelPoint(BilliardsTableBlockEntity table, Vec3d point,
														   Vec3d feet, float yaw) {
		Vec3d local = BilliardsCuePose.toWorld(table, point).subtract(feet).rotateY(yaw).multiply(1.0 / 0.9375);
		return new BilliardsPlayerStance.Point(-16.0 * local.x, 16.0 * (1.501 - local.y), 16.0 * local.z);
	}

	private static void setPivot(ModelPart part, BilliardsPlayerStance.Point point) {
		part.setPivot((float) point.x, (float) point.y, (float) point.z);
	}

	private static void applyArm(ModelPart part, BilliardsPlayerStance.Arm arm, boolean left, boolean slim) {
		// The vanilla cuboid extends farther to the outside of its pivot. Center it on the solved segment.
		double offset = (left ? 1.0 : -1.0) * (slim ? 0.5 : 1.0);
		part.setPivot((float) (arm.shoulder.x - offset * Math.cos(arm.yaw)), (float) arm.shoulder.y,
				(float) (arm.shoulder.z + offset * Math.sin(arm.yaw)));
		part.yaw = (float) arm.yaw;
		part.pitch = (float) arm.pitch;
		part.roll = 0.0F;
		part.yScale = (float) arm.scale;
	}

	public static void restoreStandingPivots(PlayerEntityModel<?> model) {
		model.head.setPivot(0.0F, 0.0F, 0.0F);
		model.head.roll = 0.0F;
		model.body.setPivot(0.0F, 0.0F, 0.0F);
		model.body.roll = 0.0F;
		model.rightArm.setPivot(-5.0F, 2.0F, 0.0F);
		model.rightArm.roll = 0.0F;
		model.rightArm.yScale = 1.0F;
		model.rightSleeve.yScale = 1.0F;
		model.leftArm.setPivot(5.0F, 2.0F, 0.0F);
		model.leftArm.roll = 0.0F;
		model.leftArm.yScale = 1.0F;
		model.leftSleeve.yScale = 1.0F;
		model.rightLeg.setPivot(-1.9F, 12.0F, 0.0F);
		model.rightLeg.roll = 0.0F;
		model.leftLeg.setPivot(1.9F, 12.0F, 0.0F);
		model.leftLeg.roll = 0.0F;
		if (model.hat != null) {
			model.hat.copyTransform(model.head);
		}
		model.jacket.copyTransform(model.body);
		model.rightSleeve.copyTransform(model.rightArm);
		model.leftSleeve.copyTransform(model.leftArm);
		model.rightPants.copyTransform(model.rightLeg);
		model.leftPants.copyTransform(model.leftLeg);
	}

	/**
	 * Hides duplicate held cue items whenever world-space 3D cue rendering takes over
	 * (covers both first-person and third-person for players and maids).
	 */
	public static boolean shouldHideHeldCue(LivingEntity entity, ModelTransformationMode mode) {
		if (entity == null) {
			return false;
		}
		boolean firstPerson = mode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND
				|| mode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND;
		boolean thirdPerson = mode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND
				|| mode == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND;
		if (!firstPerson && !thirdPerson) {
			return false;
		}
		MinecraftClient mc = MinecraftClient.getInstance();
		if (entity == mc.player) {
			if (BilliardsAimController.isInStance()
					|| BilliardsAimController.isStrokeAnimating()
					|| BilliardsAimController.getStanceBlend() > WORLD_CUE_TAKEOVER_BLEND) {
				return true;
			}
		}
		ActorPose actor = ACTORS.get(entity.getUuid());
		if (actor != null) {
			long now = System.nanoTime();
			boolean stroking = isStrokingNow(actor, now);
			if (!actor.isLocal && actor.strokeStartNanos > 0L && !stroking) {
				actor.strokeStartNanos = 0L;
				actor.stanceActive = false;
			}
			if (!actor.isLocal && (now - actor.lastUpdateNanos) > REMOTE_STANCE_TIMEOUT_NANOS && !stroking) {
				actor.stanceActive = false;
				actor.strokeStartNanos = 0L;
			}
			if (actor.stanceActive || stroking || (actor.isLocal && actor.curBlend > WORLD_CUE_TAKEOVER_BLEND)) {
				return true;
			}
		}
		if (!(entity instanceof AbstractClientPlayerEntity)) {
			EntityAnimCache.BonePose maidPose = EntityAnimCache.sample(entity.getId());
			if (maidPose != null && maidPose.sportType == EntityAnimCache.SPORT_BILLIARDS) {
				return true;
			}
		}
		return false;
	}

	public static boolean shouldHideFirstPersonCue(LivingEntity entity) {
		return shouldHideHeldCue(entity, ModelTransformationMode.FIRST_PERSON_RIGHT_HAND);
	}

	public static void applyCueItemTransform(LivingEntity entity,
											   ItemStack item,
											   ModelTransformationMode mode,
											   boolean leftHanded,
											   MatrixStack matrices) {
		if (entity == null || item == null || !(item.getItem() instanceof BilliardsCueItem)) {
			return;
		}
		boolean firstPerson = mode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND
				|| mode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND;
		boolean thirdPerson = mode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND
				|| mode == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND;
		if (!firstPerson && !thirdPerson) {
			return;
		}

		boolean restItem = item.getItem() instanceof BilliardsRestCueItem;
		long now = System.nanoTime();
		float blend = 0.0F;
		double strokeMeters = 0.0;
		boolean restPose = restItem || BilliardsCueItem.isUsingRestCue(entity);

		ActorPose actor = ACTORS.get(entity.getUuid());
		if (actor != null) {
			boolean stroking = isStrokingNow(actor, now);
			blend = actor.curBlend;
			if (stroking) {
				strokeMeters = BilliardsStanceLogic.computeStrokeOffset(strokeProgress(actor, now), actor.power);
			}
			restPose = restPose || actor.usingRestCue;
		} else if (!(entity instanceof AbstractClientPlayerEntity)) {
			EntityAnimCache.BonePose maidPose = EntityAnimCache.sample(entity.getId());
			if (maidPose != null && maidPose.sportType == EntityAnimCache.SPORT_BILLIARDS) {
				blend = maidPose.swingActive ? Math.max(0.85F, maidPose.swingEnvelope) : 1.0F;
				if (maidPose.swingActive && !maidPose.windupActive) {
					strokeMeters = BilliardsStanceLogic.computeStrokeOffset(maidPose.swingProgress, maidPose.power);
				}
			}
		}

		if (blend <= 0.005F) {
			return;
		}

		float handSign = leftHanded ? -1.0F : 1.0F;
		float slide = (float) strokeMeters;
		if (firstPerson) {
			if (restItem && entity.getOffHandStack() == item) {
				matrices.translate(0.18F * handSign * blend, -0.28F * blend, -0.34F * blend);
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-68.0F * blend));
			} else {
				// Smoothly glide down into table level during camera lowering
				matrices.translate(-0.22F * handSign * blend, -0.44F * blend, -0.28F * blend - slide * 0.55F);
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((restPose ? -72.0F : -82.0F) * blend));
				matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-14.0F * handSign * blend));
			}
			return;
		}

		// Third-person player & maid alignment along shooting vector
		if (restItem && entity.getOffHandStack() == item) {
			matrices.translate(0.0F, 0.04F * blend, -0.18F * blend);
			matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-20.0F * blend));
		} else {
			matrices.translate(0.0F, -0.04F * blend, -0.12F * blend - slide * 0.70F);
			matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((restPose ? -46.0F : -58.0F) * blend));
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-8.0F * handSign * blend));
		}
	}

	private static boolean isStrokingNow(ActorPose pose, long now) {
		return pose.strokeStartNanos > 0L && (now - pose.strokeStartNanos) < STROKE_DURATION_NANOS;
	}

	private static float strokeProgress(ActorPose pose, long now) {
		if (pose.strokeStartNanos <= 0L) {
			return 0.0F;
		}
		return MathHelper.clamp((float) (now - pose.strokeStartNanos) / (float) STROKE_DURATION_NANOS, 0.0F, 1.0F);
	}
}
