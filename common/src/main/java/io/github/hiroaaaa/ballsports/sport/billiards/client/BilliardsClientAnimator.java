package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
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
		boolean pivotResetPending;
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

	public static boolean consumePivotReset(UUID playerUuid) {
		ActorPose pose = playerUuid == null ? null : ACTORS.get(playerUuid);
		if (pose != null && pose.pivotResetPending) {
			pose.pivotResetPending = false;
			return true;
		}
		return false;
	}

	/**
	 * Applies hip-anchored leaning bridge & stroke pose directly to PlayerEntityModel skeleton parts.
	 * Explicitly locks leg hip pivots and derives exact neck/shoulder coordinates so torso, head,
	 * arms, and legs stay tightly connected at every lean angle without vertical splitting.
	 */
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
			if (pose.pivotsDirty) {
				restoreStandingPivots(model);
				pose.pivotsDirty = false;
				pose.pivotResetPending = true;
			}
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

		float effYaw = pose.smoothYaw;
		float effTipX = pose.smoothTipX;
		float effTipY = pose.smoothTipY;
		float yawOffRad = (float) BilliardsStanceLogic.shortestArcDiffRad(effYaw, pose.anchorYaw);
		float yawOffDeg = MathHelper.clamp((float) Math.toDegrees(yawOffRad), -22.0F, 22.0F);

		float blend = pose.curBlend;
		pose.pivotsDirty = true;

		float strokeProg = stroking ? strokeProgress(pose, now) : 0.0F;
		float strokeMeters = stroking
				? (float) BilliardsStanceLogic.computeStrokeOffset(strokeProg, pose.power)
				: 0.0F;

		boolean leftMain = player.getMainArm() == Arm.LEFT;
		float sideSign = leftMain ? -1.0F : 1.0F;
		boolean rest = pose.usingRestCue || BilliardsCueItem.isUsingRestCue(player);
		float deg2Rad = (float) (Math.PI / 180.0);

		// 1. Prone lean for standard cue vs upright stance for rest cue, with dynamic A/D yaw twist
		float theta = ((rest ? 24.0F : 54.0F) * deg2Rad - 0.24F * pose.elevation) * blend;
		float bodyYaw = ((rest ? 12.0F : 16.0F) * sideSign + yawOffDeg * 0.50F) * blend * deg2Rad;
		float hipDrop = (rest ? 0.35F : 1.40F) * blend;

		// 2. Anchor hips cleanly; solve exact connected torso top (neck) & shoulders
		float hipY = 12.0F + hipDrop;
		float hipZ = 0.0F;
		float cosT = MathHelper.cos(theta);
		float sinT = MathHelper.sin(theta);
		float neckY = hipY - 12.0F * cosT;
		float neckZ = hipZ - 12.0F * sinT;

		model.body.pivotY = neckY;
		model.body.pivotZ = neckZ;
		model.body.pitch = theta;
		model.body.yaw = bodyYaw;
		model.body.roll = 0.0F;

		// Head is a sibling of body in PlayerEntityModel (world space): pitch > 0 gazes down along cue
		model.head.pivotY = neckY;
		model.head.pivotZ = neckZ;
		float targetHeadPitch = (rest ? 18.0F : 12.0F) * deg2Rad;
		model.head.pitch = MathHelper.lerp(blend, model.head.pitch, targetHeadPitch);
		model.head.yaw = (yawOffDeg * 0.85F) * blend * deg2Rad;
		model.head.roll = 0.0F;
		if (model.hat != null) {
			model.hat.copyTransform(model.head);
		}

		// Legs stay planted cleanly under the anchored hip pivot with mild athletic stance
		model.rightLeg.pivotY = hipY;
		model.rightLeg.pivotZ = hipZ;
		model.leftLeg.pivotY = hipY;
		model.leftLeg.pivotZ = hipZ;
		model.rightLeg.pitch = (10.0F * sideSign * blend) * deg2Rad;
		model.leftLeg.pitch = (-12.0F * sideSign * blend) * deg2Rad;

		// Shoulders sit 2px below neck along the leaned torso axis
		float shoulderY = neckY + 2.0F * cosT;
		float cosYaw = MathHelper.cos(bodyYaw);
		float sinYaw = MathHelper.sin(bodyYaw);

		float shoulderX = 2.0F * sinT * sinYaw;
		float shoulderZ = neckZ + 2.0F * sinT * cosYaw;
		float shoulderWidth = 5.0F + 0.5F * blend;
		model.rightArm.pivotX = shoulderX - shoulderWidth * cosYaw;
		model.rightArm.pivotY = shoulderY;
		model.rightArm.pivotZ = shoulderZ + shoulderWidth * sinYaw;
		model.leftArm.pivotX = shoulderX + shoulderWidth * cosYaw;
		model.leftArm.pivotY = shoulderY;
		model.leftArm.pivotZ = shoulderZ - shoulderWidth * sinYaw;

		net.minecraft.client.model.ModelPart cueArm = leftMain ? model.leftArm : model.rightArm;
		net.minecraft.client.model.ModelPart bridgeArm = leftMain ? model.rightArm : model.leftArm;

		// Rear grip arm angles backward along hip height (+pitch) and thrusts forward synchronized with stroke
		float strokeNorm = MathHelper.clamp(strokeMeters / 0.32F, -1.2F, 1.0F);
		float baseCuePitch = rest ? 38.0F : 64.0F;
		cueArm.yScale = 1.0F;
		bridgeArm.yScale = 1.0F;
		cueArm.pitch = (baseCuePitch - 56.0F * strokeNorm + effTipY * 5.0F) * blend * deg2Rad;
		cueArm.yaw = ((rest ? 12.0F : 15.0F) * sideSign + yawOffDeg * 0.85F - effTipX * 6.0F) * blend * deg2Rad;
		cueArm.roll = ((rest ? 14.0F : 18.0F) * sideSign * blend) * deg2Rad;

		// Front bridge arm reaches forward & inward across the felt directly under the cue front shaft
		float bridgePitch = (rest ? -86.0F : -74.0F) - effTipY * 6.0F;
		bridgeArm.pitch = bridgePitch * blend * deg2Rad;
		bridgeArm.yaw = ((rest ? 18.0F : 22.0F) * sideSign + yawOffDeg * 0.95F + effTipX * 7.0F) * blend * deg2Rad;
		bridgeArm.roll = (-8.0F * sideSign * blend) * deg2Rad;

		BlockEntity entity = pose.tablePos == null ? null : player.getWorld().getBlockEntity(pose.tablePos);
		if (entity instanceof BilliardsTableBlockEntity) {
			BilliardsTableBlockEntity table = (BilliardsTableBlockEntity) entity;
			BilliardsCuePose cue = BilliardsCuePose.resolve(table, effYaw, pose.elevation, strokeMeters,
					effTipX, effTipY, pose.hasLockedOrigin && stroking, pose.originX, pose.originZ);
			if (cue != null) {
				pointRearArm(player, cueArm, BilliardsCuePose.toWorld(table, cue.hand(false, leftMain)),
						tickDelta, blend, bodyYaw, sideSign, strokeNorm, cue.elevation);
				pointArmAtGrip(player, bridgeArm, BilliardsCuePose.toWorld(table, cue.hand(true, !leftMain)), tickDelta, blend);
			}
		}
		return true;
	}

	private static Vec3d modelGrip(AbstractClientPlayerEntity player, Vec3d grip, float tickDelta) {
		float bodyYaw = MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw);
		return grip.subtract(player.getLerpedPos(tickDelta))
				.rotateY((float) Math.toRadians(bodyYaw - 180.0F)).multiply(1.0 / 0.9375);
	}

	private static void pointRearArm(AbstractClientPlayerEntity player, ModelPart arm, Vec3d grip,
									 float tickDelta, float blend, float torsoYaw, float side, float stroke, double elevation) {
		Vec3d inBody = modelGrip(player, grip, tickDelta);
		double dx = -16.0 * inBody.x - arm.pivotX;
		double dy = 16.0 * (1.501 - inBody.y) - arm.pivotY;
		double dz = 16.0 * inBody.z - arm.pivotZ;
		// In the torso frame the shaft can cross the chest, but a rigid upper arm cannot.
		double cos = Math.cos(torsoYaw);
		double sin = Math.sin(torsoYaw);
		double outward = Math.max(0.6, -side * (dx * cos - dz * sin));
		double rear = Math.max(3.0 + 3.0 * Math.sin(elevation) - 2.0 * stroke, dz * cos + dx * sin);
		double horizontal = Math.hypot(outward, rear);
		float pitch = (float) Math.atan2(horizontal, dy);
		float yaw = torsoYaw + (float) Math.atan2(-side * outward, rear);
		arm.pitch = MathHelper.lerp(blend, arm.pitch, pitch);
		arm.yaw = MathHelper.lerp(blend, arm.yaw, yaw);
		arm.roll *= 1.0F - blend;
		float reach = (float) (Math.hypot(horizontal, dy) / 10.0);
		arm.yScale = MathHelper.lerp(blend, 1.0F, MathHelper.clamp(reach, 0.85F, 1.35F));
	}

	private static void pointArmAtGrip(AbstractClientPlayerEntity player, ModelPart arm, Vec3d grip,
									  float tickDelta, float blend) {
		Vec3d inBody = modelGrip(player, grip, tickDelta);
		double dx = -16.0 * inBody.x - arm.pivotX;
		double dy = 16.0 * (1.501 - inBody.y) - arm.pivotY;
		double dz = 16.0 * inBody.z - arm.pivotZ;
		float pitch = (float) Math.atan2(dz, Math.hypot(dx, dy));
		float roll = (float) Math.atan2(-dx, dy);
		arm.pitch = MathHelper.lerp(blend, arm.pitch, pitch);
		arm.roll = MathHelper.lerpAngleDegrees(blend, (float) Math.toDegrees(arm.roll), (float) Math.toDegrees(roll))
				* (float) (Math.PI / 180.0);
		arm.yaw *= 1.0F - blend;
		float reach = (float) (Math.sqrt(dx * dx + dy * dy + dz * dz) / 10.0);
		arm.yScale = MathHelper.lerp(blend, 1.0F, MathHelper.clamp(reach, 0.65F, 1.35F));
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
