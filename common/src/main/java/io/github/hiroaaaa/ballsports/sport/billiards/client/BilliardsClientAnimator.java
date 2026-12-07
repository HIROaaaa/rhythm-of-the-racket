package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsRestCueItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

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

	private static final long STROKE_DURATION_NANOS = 550_000_000L;
	private static final long REMOTE_STANCE_TIMEOUT_NANOS = 8_000_000_000L;

	public static final class TableCueVisual {
		public final BlockPos tablePos;
		public final double localYaw;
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
							  float stanceBlend) {
			this.tablePos = tablePos;
			this.localYaw = localYaw;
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
		float power = 0.5F;
		boolean usingRestCue;
		float tipX;
		float tipY;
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
		pose.power = (float) power;
		pose.usingRestCue = usingRestCue;
		pose.tipX = tipX;
		pose.tipY = tipY;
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
		if (actorUuid == null) {
			return;
		}
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.player != null && actorUuid.equals(mc.player.getUuid())) {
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
		pose.power = MathHelper.clamp(power, 0.08F, 1.0F);
		pose.usingRestCue = usingRestCue;
		pose.tipX = tipX;
		pose.tipY = tipY;
		pose.hasLockedOrigin = hasOrigin;
		pose.originX = originX;
		pose.originZ = originZ;
		pose.lastUpdateNanos = System.nanoTime();
		if (strokeTrigger) {
			pose.strokeStartNanos = pose.lastUpdateNanos;
		} else if (stanceActive) {
			pose.strokeStartNanos = 0L;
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
			if (pose.tablePos == null || !pose.tablePos.equals(tablePos)) {
				continue;
			}
			boolean stroking = isStrokingNow(pose, now);
			if (!pose.isLocal && (now - pose.lastUpdateNanos) > REMOTE_STANCE_TIMEOUT_NANOS && !stroking) {
				pose.stanceActive = false;
			}
			boolean wantActive = pose.stanceActive || stroking;
			float blend = pose.isLocal && !stroking
					? (float) BilliardsAimController.getStanceBlend()
					: (wantActive ? Math.max(0.15F, pose.curBlend) : pose.curBlend);
			if (wantActive || blend > 0.02F) {
				double offset = stroking
						? BilliardsStanceLogic.computeStrokeOffset(strokeProgress(pose, now), pose.power)
						: 0.0;
				out.add(new TableCueVisual(
						tablePos,
						pose.localYaw,
						offset,
						pose.usingRestCue,
						stroking,
						pose.tipX,
						pose.tipY,
						pose.hasLockedOrigin,
						pose.originX,
						pose.originZ,
						MathHelper.clamp(wantActive ? Math.max(0.25F, blend) : blend, 0.0F, 1.0F)));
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

		// 1. Prone lean for standard cue vs upright stance for mechanical rest cue
		float theta = (rest ? 26.0F : 60.0F) * blend * deg2Rad;
		float bodyYaw = (rest ? 12.0F : 18.0F) * sideSign * blend * deg2Rad;
		float hipDrop = (rest ? 0.4F : 1.5F) * blend;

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

		model.head.pivotY = neckY;
		model.head.pivotZ = neckZ;
		model.head.pitch = -theta * 0.85F;
		model.head.yaw = -bodyYaw * 0.65F;
		if (model.hat != null) {
			model.hat.pivotY = neckY;
			model.hat.pivotZ = neckZ;
			model.hat.pitch = model.head.pitch;
			model.hat.yaw = model.head.yaw;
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
		float shoulderZ = neckZ + 2.0F * sinT;
		float cosYaw = MathHelper.cos(bodyYaw);
		float sinYaw = MathHelper.sin(bodyYaw);

		model.rightArm.pivotX = -5.0F * cosYaw;
		model.rightArm.pivotY = shoulderY;
		model.rightArm.pivotZ = shoulderZ + 5.0F * sinYaw;
		model.leftArm.pivotX = 5.0F * cosYaw;
		model.leftArm.pivotY = shoulderY;
		model.leftArm.pivotZ = shoulderZ - 5.0F * sinYaw;

		net.minecraft.client.model.ModelPart cueArm = leftMain ? model.leftArm : model.rightArm;
		net.minecraft.client.model.ModelPart bridgeArm = leftMain ? model.rightArm : model.leftArm;

		float baseCuePitch = rest ? -18.0F : -6.0F;
		float thrustPitch = -48.0F * (strokeMeters / 0.35F);
		cueArm.pitch = (baseCuePitch + thrustPitch) * blend * deg2Rad;
		cueArm.yaw = (14.0F * sideSign * blend) * deg2Rad;
		cueArm.roll = (20.0F * sideSign * blend) * deg2Rad;

		float bridgePitch = rest ? -92.0F : -82.0F;
		bridgeArm.pitch = bridgePitch * blend * deg2Rad;
		bridgeArm.yaw = (-24.0F * sideSign * blend) * deg2Rad;
		bridgeArm.roll = (-12.0F * sideSign * blend) * deg2Rad;
		return true;
	}

	private static void restoreStandingPivots(PlayerEntityModel<?> model) {
		model.head.setPivot(0.0F, 0.0F, 0.0F);
		if (model.hat != null) {
			model.hat.setPivot(0.0F, 0.0F, 0.0F);
		}
		model.body.setPivot(0.0F, 0.0F, 0.0F);
		model.rightArm.setPivot(-5.0F, 2.0F, 0.0F);
		model.leftArm.setPivot(5.0F, 2.0F, 0.0F);
		model.rightLeg.setPivot(-1.9F, 12.0F, 0.0F);
		model.leftLeg.setPivot(1.9F, 12.0F, 0.0F);
	}

	/**
	 * Smoothly tucks first-person item away once the lowered table camera takes over
	 * to avoid double-rendering cues over the cue ball, while keeping smooth 3D hand animation.
	 */
	public static boolean shouldHideFirstPersonCue(LivingEntity entity) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (entity == mc.player && BilliardsAimController.getStanceBlend() >= 0.55) {
			return true;
		}
		return false;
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
