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
 * Client-side billiards pose & cue animation state for players (1st/3rd person) and maids:
 * drives leaning bridge stance, mechanical rest-cue arm elevation, 3-phase stroke curve,
 * and world-space cue shaft visuals rendered over the table.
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

		public TableCueVisual(BlockPos tablePos, double localYaw, double strokeOffset,
							  boolean usingRestCue, boolean stroking) {
			this.tablePos = tablePos;
			this.localYaw = localYaw;
			this.strokeOffset = strokeOffset;
			this.usingRestCue = usingRestCue;
			this.stroking = stroking;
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
		long strokeStartNanos;
		long lastUpdateNanos;
		float curBlend;
		long lastFrameNanos;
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
									   long strokeStartNanos) {
		if (playerUuid == null) {
			return;
		}
		ActorPose pose = ACTORS.computeIfAbsent(playerUuid, k -> new ActorPose());
		pose.isLocal = true;
		pose.entityId = entityId;
		pose.tablePos = tablePos;
		pose.stanceActive = stanceActive;
		pose.localYaw = (float) localYaw;
		pose.power = (float) power;
		pose.usingRestCue = usingRestCue;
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
									   boolean strokeTrigger) {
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
		pose.tablePos = tablePos;
		pose.stanceActive = stanceActive;
		pose.localYaw = localYaw;
		pose.power = MathHelper.clamp(power, 0.08F, 1.0F);
		pose.usingRestCue = usingRestCue;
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
			if (!pose.isLocal && !pose.stanceActive && pose.strokeStartNanos == 0L
					&& (now - pose.lastUpdateNanos) > REMOTE_STANCE_TIMEOUT_NANOS) {
				continue;
			}
			if (pose.tablePos == null || !pose.tablePos.equals(tablePos)) {
				continue;
			}
			boolean stroking = isStrokingNow(pose, now);
			boolean active = pose.stanceActive || stroking;
			if (!pose.isLocal && (now - pose.lastUpdateNanos) > REMOTE_STANCE_TIMEOUT_NANOS && !stroking) {
				pose.stanceActive = false;
				active = false;
			}
			if (active) {
				double offset = stroking
						? BilliardsStanceLogic.computeStrokeOffset(strokeProgress(pose, now), pose.power)
						: 0.0;
				out.add(new TableCueVisual(tablePos, pose.localYaw, offset, pose.usingRestCue, stroking));
			}
		}
		return out;
	}

	public static boolean hasActiveThirdPersonPose(LivingEntity entity) {
		if (entity == null) {
			return false;
		}
		ActorPose pose = ACTORS.get(entity.getUuid());
		if (pose == null) {
			return false;
		}
		long now = System.nanoTime();
		return pose.stanceActive || isStrokingNow(pose, now) || pose.curBlend > 0.02F;
	}

	/**
	 * Applies leaning bridge & stroke pose directly to PlayerEntityModel skeleton parts.
	 * Returns true when billiards owns the player's pose this frame.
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

		float targetBlend = active ? 1.0F : 0.0F;
		float rate = active ? 14.0F : 10.0F;
		pose.curBlend = pose.curBlend + (targetBlend - pose.curBlend) * (1.0F - (float) Math.exp(-rate * dt));
		if (pose.curBlend < 0.005F && !active) {
			pose.curBlend = 0.0F;
			return false;
		}

		float blend = pose.curBlend;
		float strokeProg = stroking ? strokeProgress(pose, now) : 0.0F;
		float strokeMeters = stroking
				? (float) BilliardsStanceLogic.computeStrokeOffset(strokeProg, pose.power)
				: 0.0F;

		boolean leftMain = player.getMainArm() == Arm.LEFT;
		float sideSign = leftMain ? -1.0F : 1.0F;
		boolean rest = pose.usingRestCue || BilliardsCueItem.isUsingRestCue(player);
		float deg2Rad = (float) (Math.PI / 180.0);

		model.body.pitch += (34.0F * blend) * deg2Rad;
		model.body.yaw += (16.0F * sideSign * blend) * deg2Rad;
		model.head.pitch -= (18.0F * blend) * deg2Rad;
		model.head.yaw -= (10.0F * sideSign * blend) * deg2Rad;
		if (model.hat != null) {
			model.hat.pitch -= (18.0F * blend) * deg2Rad;
			model.hat.yaw -= (10.0F * sideSign * blend) * deg2Rad;
		}

		model.rightLeg.pitch += (10.0F * sideSign * blend) * deg2Rad;
		model.leftLeg.pitch -= (12.0F * sideSign * blend) * deg2Rad;

		// Cue hand (right arm for right-handed): pulled back along hip and driven forward during stroke
		net.minecraft.client.model.ModelPart cueArm = leftMain ? model.leftArm : model.rightArm;
		net.minecraft.client.model.ModelPart bridgeArm = leftMain ? model.rightArm : model.leftArm;

		float baseCuePitch = rest ? -18.0F : 16.0F;
		float thrustPitch = -56.0F * (strokeMeters / 0.35F);
		cueArm.pitch = (baseCuePitch + thrustPitch) * blend * deg2Rad;
		cueArm.yaw = (14.0F * sideSign * blend) * deg2Rad;
		cueArm.roll = (22.0F * sideSign * blend) * deg2Rad;

		// Bridge / rest-cue supporting arm extended forward over table rail
		float bridgePitch = rest ? -96.0F : -74.0F;
		bridgeArm.pitch = bridgePitch * blend * deg2Rad;
		bridgeArm.yaw = (-26.0F * sideSign * blend) * deg2Rad;
		bridgeArm.roll = (-12.0F * sideSign * blend) * deg2Rad;
		return true;
	}

	/**
	 * Applies first-person and third-person held cue item transforms aligned with the stroke curve.
	 */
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
			blend = (actor.stanceActive || stroking) ? Math.max(0.85F, actor.curBlend) : actor.curBlend;
			if (stroking) {
				strokeMeters = BilliardsStanceLogic.computeStrokeOffset(strokeProgress(actor, now), actor.power);
			}
			restPose = restPose || actor.usingRestCue;
		} else if (!(entity instanceof AbstractClientPlayerEntity)) {
			EntityAnimCache.BonePose maidPose = EntityAnimCache.sample(entity.getId());
			if (maidPose != null && maidPose.sportType == EntityAnimCache.SPORT_BILLIARDS) {
				blend = maidPose.swingActive ? Math.max(0.9F, maidPose.swingEnvelope) : 1.0F;
				if (maidPose.swingActive && !maidPose.windupActive) {
					strokeMeters = BilliardsStanceLogic.computeStrokeOffset(maidPose.swingProgress, maidPose.power);
				}
			}
		}

		if (blend <= 0.01F) {
			return;
		}

		float handSign = leftHanded ? -1.0F : 1.0F;
		float slide = (float) strokeMeters;
		if (firstPerson) {
			if (restItem && entity.getOffHandStack() == item) {
				// Mechanical rest bridge held out calmly in front-left view
				matrices.translate(0.18F * handSign * blend, -0.06F * blend, -0.34F * blend);
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-68.0F * blend));
				matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-16.0F * handSign * blend));
			} else {
				// Main cue brought horizontal toward table center and slid forward/back along stroke axis
				matrices.translate(-0.26F * handSign * blend, -0.18F * blend, -0.22F * blend - slide * 0.65F);
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((restPose ? -72.0F : -82.0F) * blend));
				matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-14.0F * handSign * blend));
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(10.0F * handSign * blend));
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
