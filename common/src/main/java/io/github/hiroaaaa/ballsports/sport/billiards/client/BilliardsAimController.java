package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.AimState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.Input;
import net.minecraft.entity.Entity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/**
 * Client billiards stance state machine:
 * - Right-click: smooth 0.30s transition into/out of bridge stance (or place cue ball during Ball-in-Hand)
 * - A/D (Shift+A/D fine): orbit cue around cue ball to set shot yaw
 * - Mouse movement: fine tip-offset control (tipX/tipY English on cue-ball face)
 * - Mouse scroll: stepless power adjustment
 * - Left-click: lock pre-shot cue origin & execute stroke animation + authoritative C2S shot
 */
public final class BilliardsAimController {

	private static final long STROKE_ANIM_NANOS = 550_000_000L;

	public static final class CameraTarget {
		public final Vec3d pos;
		public final float yaw;
		public final float pitch;

		public CameraTarget(Vec3d pos, float yaw, float pitch) {
			this.pos = pos;
			this.yaw = yaw;
			this.pitch = pitch;
		}
	}

	private static boolean inStance;
	private static BlockPos activeTablePos;
	private static double anchorYaw;
	private static double localYaw;
	private static double power = BilliardsStanceLogic.DEFAULT_POWER;
	private static double tipX;
	private static double tipY;
	private static boolean usingRestCue;
	private static boolean orbitLeft;
	private static boolean orbitRight;
	private static boolean orbitFine;
	private static int yawLimitHintCooldown;

	private static double stanceProgress;
	private static long lastCameraFrameNanos;
	private static BlockPos camTablePos;
	private static Direction camTableFacing = Direction.EAST;
	private static double camCueX;
	private static double camCueZ;
	private static boolean camRestCue;

	private static BlockPos strokeTablePos;
	private static double strokeYaw;
	private static double strikeOriginX;
	private static double strikeOriginZ;
	private static boolean hasStrikeOrigin;
	private static boolean strokeRestCue;
	private static long strokeStartNanos;
	private static float strokePower = (float) BilliardsStanceLogic.DEFAULT_POWER;

	private static double lastSyncedYaw = Double.NaN;
	private static double lastSyncedAnchorYaw = Double.NaN;
	private static double lastSyncedPower = Double.NaN;
	private static double lastSyncedTipX = Double.NaN;
	private static double lastSyncedTipY = Double.NaN;
	private static boolean lastSyncedRest;
	private static int stanceSyncCooldown;

	private BilliardsAimController() {
	}

	public static void reset() {
		inStance = false;
		activeTablePos = null;
		anchorYaw = 0.0;
		orbitLeft = false;
		orbitRight = false;
		orbitFine = false;
		yawLimitHintCooldown = 0;
		stanceProgress = 0.0;
		lastCameraFrameNanos = 0L;
		camTablePos = null;
		strokeTablePos = null;
		hasStrikeOrigin = false;
		strokeStartNanos = 0L;
		lastSyncedYaw = Double.NaN;
		lastSyncedAnchorYaw = Double.NaN;
		lastSyncedPower = Double.NaN;
		lastSyncedTipX = Double.NaN;
		lastSyncedTipY = Double.NaN;
		stanceSyncCooldown = 0;
	}

	public static boolean isInStance() {
		return inStance;
	}

	public static double getStanceBlend() {
		return BilliardsStanceLogic.smoothStanceCurve(stanceProgress);
	}

	public static boolean isInStanceAt(BlockPos tablePos) {
		return inStance && tablePos != null && tablePos.equals(activeTablePos);
	}

	public static BlockPos getActiveTablePos() {
		return activeTablePos;
	}

	public static double getLocalYaw() {
		return localYaw;
	}

	public static double getAnchorYaw() {
		return anchorYaw;
	}

	public static double getYawOffsetRad() {
		return BilliardsStanceLogic.shortestArcDiffRad(localYaw, anchorYaw);
	}

	public static double getPower() {
		return power;
	}

	public static double getTipX() {
		return tipX;
	}

	public static double getTipY() {
		return tipY;
	}

	public static boolean isUsingRestCue() {
		return usingRestCue;
	}

	public static AimState currentAimState() {
		return BilliardsStanceLogic.buildAimState(
				localYaw, power, tipX, tipY, usingRestCue, BallSportsClientSettings.isBilliardsAimGuideEnabled());
	}

	public static boolean isStrokeAnimating() {
		return strokeStartNanos > 0L && (System.nanoTime() - strokeStartNanos) < STROKE_ANIM_NANOS;
	}

	public static boolean tryConsumeRightClick(MinecraftClient client) {
		if (client == null || client.player == null || client.world == null || client.currentScreen != null) {
			return false;
		}
		if (client.player.isSneaking() || !BilliardsCueItem.isHoldingCue(client.player)) {
			return false;
		}
		if (inStance) {
			exitStance(client, true);
			return true;
		}

		BilliardsTableBlockEntity table = resolveTargetTable(client, 6.2);
		if (table == null) {
			return false;
		}
		BlockPos tablePos = table.getPos();
		BilliardsMatchEngine match = table.getMatchEngine();
		TableDimensions dims = table.getDimensions();

		if (table.isRackingInProgress()) {
			client.inGameHud.setOverlayMessage(
					Text.translatable("message.ballsports.billiards.racking").formatted(Formatting.YELLOW), true);
			return true;
		}
		if (table.isShotInProgress()) {
			client.inGameHud.setOverlayMessage(
					Text.translatable("message.ballsports.billiards.balls_moving").formatted(Formatting.YELLOW), true);
			return true;
		}
		if (match.phase() == MatchPhase.FINISHED) {
			client.inGameHud.setOverlayMessage(
					Text.translatable("message.ballsports.billiards.empty_hand_hint").formatted(Formatting.GOLD), true);
			return true;
		}
		if (match.phase() == MatchPhase.BALL_IN_HAND) {
			double lx = match.isFreeBallInD()
					? (dims.headStringX() - dims.snookerDRadius() * 0.50)
					: (-dims.halfLength() * 0.5);
			double lz = 0.0;
			if (client.crosshairTarget instanceof BlockHitResult && client.crosshairTarget.getType() == HitResult.Type.BLOCK) {
				Vec3d hitPos = client.crosshairTarget.getPos();
				double[] local = BilliardsTableCoords.worldToLocal(tablePos, table.getFacing(), hitPos.x, hitPos.z);
				lx = local[0];
				lz = local[1];
				if (match.isFreeBallInD()) {
					double dxD = Math.min(0.0, lx - dims.headStringX());
					double dzD = lz;
					double distD = Math.hypot(dxD, dzD);
					double maxR = Math.max(0.02, dims.snookerDRadius() - 0.002);
					if (distD > maxR && distD > 1.0e-6) {
						dxD *= maxR / distD;
						dzD *= maxR / distD;
					}
					lx = dims.headStringX() + dxD;
					lz = dzD;
				}
			}
			BilliardsNetwork.sendPlaceCueBall(tablePos, lx, lz);
			client.player.playSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.45F, 1.3F);
			return true;
		}

		BallState cue = match.findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return false;
		}
		boolean rest = BilliardsCueItem.isUsingRestCue(client.player);
		Vec3d cueWorld = BilliardsTableCoords.localToWorld(tablePos, table.getFacing(), cue.x(), cue.z(), dims);
		double horizMeters = Math.hypot(client.player.getX() - cueWorld.x, client.player.getZ() - cueWorld.z)
				/ BilliardsTableCoords.RENDER_SCALE;
		if (horizMeters > BilliardsStanceLogic.maxCueReachMeters(rest)) {
			String key = rest
					? "message.ballsports.billiards.out_of_reach"
					: "message.ballsports.billiards.out_of_reach_use_rest";
			client.inGameHud.setOverlayMessage(Text.translatable(key).formatted(Formatting.YELLOW), true);
			return true;
		}

		activeTablePos = tablePos;
		double dx = cueWorld.x - client.player.getX();
		double dz = cueWorld.z - client.player.getZ();
		if (Math.hypot(dx, dz) > 0.08) {
			anchorYaw = BilliardsTableCoords.worldDirToLocalYaw(table.getFacing(), dx, dz);
		} else {
			anchorYaw = BilliardsTableCoords.mcYawDegToLocalYaw(table.getFacing(), client.player.getYaw());
		}
		double initialCandidateYaw = BilliardsTableCoords.mcYawDegToLocalYaw(table.getFacing(), client.player.getYaw());
		localYaw = BilliardsStanceLogic.clampYawToStanceCone(initialCandidateYaw, anchorYaw, rest);
		usingRestCue = rest;
		inStance = true;
		hasStrikeOrigin = false;
		orbitLeft = false;
		orbitRight = false;
		orbitFine = false;
		yawLimitHintCooldown = 0;
		camTablePos = tablePos;
		camTableFacing = table.getFacing();
		camCueX = cue.x();
		camCueZ = cue.z();
		camRestCue = rest;
		lastCameraFrameNanos = System.nanoTime();

		lastSyncedYaw = localYaw;
		lastSyncedAnchorYaw = anchorYaw;
		lastSyncedPower = power;
		lastSyncedTipX = tipX;
		lastSyncedTipY = tipY;
		lastSyncedRest = usingRestCue;
		stanceSyncCooldown = 0;

		float baseMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), anchorYaw);
		float aimMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
		float clampedPitch = MathHelper.clamp(client.player.getPitch(), 8.0F, 36.0F);
		client.player.setPitch(clampedPitch);
		client.player.setYaw(baseMcYaw);
		client.player.bodyYaw = baseMcYaw;
		client.player.setHeadYaw(aimMcYaw);

		BilliardsNetwork.sendStance(
				tablePos, true, (float) localYaw, (float) power, usingRestCue,
				(float) tipX, (float) tipY, (float) anchorYaw);
		BilliardsClientAnimator.updateLocalPose(
				client.player.getUuid(),
				client.player.getId(),
				tablePos,
				true,
				localYaw,
				power,
				usingRestCue,
				strokeStartNanos,
				(float) tipX,
				(float) tipY,
				true,
				cue.x(),
				cue.z(),
				anchorYaw);
		client.player.playSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.30F, 1.4F);
		return true;
	}

	public static boolean tryConsumeLeftClick(MinecraftClient client) {
		if (client == null || client.player == null || client.currentScreen != null) {
			return false;
		}
		if (!BilliardsCueItem.isHoldingCue(client.player)) {
			return false;
		}
		if (inStance && activeTablePos != null && !isStrokeAnimating()) {
			BilliardsTableBlockEntity table = getLoadedTable(client, activeTablePos);
			if (table == null || table.isShotInProgress() || table.isRackingInProgress()) {
				return true;
			}
			BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
			if (cue == null || cue.isPocketed()) {
				return true;
			}
			boolean rest = usingRestCue || BilliardsCueItem.isUsingRestCue(client.player);
			ShotInput shot = BilliardsStanceLogic.buildShotInput(
					BilliardsStanceLogic.buildAimState(
							localYaw, power, tipX, tipY, rest, BallSportsClientSettings.isBilliardsAimGuideEnabled()));
			// Lock stationary cue-ball coordinates BEFORE dispatching shot so stroke cue stays anchored
			strikeOriginX = cue.x();
			strikeOriginZ = cue.z();
			hasStrikeOrigin = true;
			camCueX = strikeOriginX;
			camCueZ = strikeOriginZ;
			strokeTablePos = activeTablePos;
			strokeYaw = shot.yaw();
			strokeRestCue = rest;
			strokeStartNanos = System.nanoTime();
			strokePower = (float) shot.power();

			BilliardsNetwork.sendShot(
					activeTablePos, shot.yaw(), shot.power(), shot.tipX(), shot.tipY(), shot.isUsingRestCue());
			inStance = false;
			activeTablePos = null;
			orbitLeft = false;
			orbitRight = false;
			orbitFine = false;

			BilliardsClientAnimator.updateLocalPose(
					client.player.getUuid(),
					client.player.getId(),
					strokeTablePos,
					false,
					strokeYaw,
					strokePower,
					strokeRestCue,
					strokeStartNanos,
					(float) shot.tipX(),
					(float) shot.tipY(),
					true,
					strikeOriginX,
					strikeOriginZ,
					anchorYaw);
			return true;
		}
		return resolveTargetTable(client, 5.0) != null;
	}

	public static boolean tryConsumeEscape(MinecraftClient client) {
		if (!inStance) {
			return false;
		}
		exitStance(client, true);
		return true;
	}

	/**
	 * Mouse movement during bridge stance controls cue-tip contact point (tipX/tipY)
	 * within the cue ball circle rather than swinging aiming yaw.
	 */
	public static boolean onMouseDelta(MinecraftClient client, double dx, double dy) {
		if (!inStance || client == null || client.player == null || activeTablePos == null) {
			return false;
		}
		if (getLoadedTable(client, activeTablePos) == null) {
			exitStance(client, false);
			return false;
		}
		double[] nextTip = BilliardsStanceLogic.applyMouseTipOffset(tipX, tipY, dx, dy);
		tipX = nextTip[0];
		tipY = nextTip[1];
		return true;
	}

	/**
	 * Scroll wheel adjusts shot power cleanly without mutating English offsets.
	 */
	public static boolean onMouseScroll(MinecraftClient client, long window, double vertical) {
		if (!inStance || vertical == 0.0 || client == null || client.player == null) {
			return false;
		}
		power = BilliardsStanceLogic.adjustPowerByScroll(power, vertical);
		return true;
	}

	public static void onKeyboardInput(Input input) {
		if (!inStance || input == null) {
			orbitLeft = false;
			orbitRight = false;
			orbitFine = false;
			return;
		}
		orbitLeft = input.pressingLeft;
		orbitRight = input.pressingRight;
		orbitFine = input.sneaking;
		input.movementSideways = 0.0F;
		input.movementForward = 0.0F;
		input.jumping = false;
		input.sneaking = false;
	}

	public static void onClientTick(MinecraftClient client) {
		if (client == null || client.player == null || client.world == null) {
			reset();
			return;
		}
		if (inStance) {
			if (client.currentScreen != null || !BilliardsCueItem.isHoldingCue(client.player) || activeTablePos == null) {
				exitStance(client, true);
				return;
			}
			BilliardsTableBlockEntity table = getLoadedTable(client, activeTablePos);
			if (table == null || table.isShotInProgress() || table.isRackingInProgress()) {
				exitStance(client, true);
				return;
			}
			Vec3d center = Vec3d.ofCenter(activeTablePos);
			double dist = client.player.getPos().distanceTo(center);
			double exitMaxDist = table.getDimensions().isSnooker()
					? 7.4
					: BilliardsStanceLogic.STANCE_EXIT_MAX_DIST_BLOCKS;
			if (dist > exitMaxDist) {
				exitStance(client, true);
				return;
			}
			BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
			if (cue != null && !cue.isPocketed()) {
				camCueX = cue.x();
				camCueZ = cue.z();
			}
			camTableFacing = table.getFacing();
			usingRestCue = BilliardsCueItem.isUsingRestCue(client.player);
			camRestCue = usingRestCue;
			if (yawLimitHintCooldown > 0) {
				yawLimitHintCooldown--;
			}

			int ad = (orbitRight ? 1 : 0) - (orbitLeft ? 1 : 0);
			if (ad != 0) {
				boolean atLimit = BilliardsStanceLogic.isAtYawClampLimit(localYaw, anchorYaw, ad, usingRestCue);
				localYaw = BilliardsStanceLogic.applyClampedOrbitYaw(
						localYaw, anchorYaw, ad, orbitFine, usingRestCue, 1.0);
				if (atLimit && yawLimitHintCooldown == 0) {
					client.inGameHud.setOverlayMessage(
							Text.translatable("message.ballsports.billiards.yaw_limit_reached",
									(int) Math.round(BilliardsStanceLogic.maxStanceYawOffsetDeg(usingRestCue)))
									.formatted(Formatting.GOLD),
							true);
					yawLimitHintCooldown = 25;
				}
			}
			float baseMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), anchorYaw);
			float aimMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
			client.player.setYaw(baseMcYaw);
			client.player.bodyYaw = baseMcYaw;
			client.player.setHeadYaw(aimMcYaw);
			if (stanceSyncCooldown > 0) {
				stanceSyncCooldown--;
			}
			boolean changed = Math.abs(localYaw - lastSyncedYaw) > 0.008
					|| Math.abs(anchorYaw - lastSyncedAnchorYaw) > 0.008
					|| Math.abs(power - lastSyncedPower) > 0.04
					|| Math.abs(tipX - lastSyncedTipX) > 0.025
					|| Math.abs(tipY - lastSyncedTipY) > 0.025
					|| usingRestCue != lastSyncedRest;
			if (changed && stanceSyncCooldown == 0) {
				lastSyncedYaw = localYaw;
				lastSyncedAnchorYaw = anchorYaw;
				lastSyncedPower = power;
				lastSyncedTipX = tipX;
				lastSyncedTipY = tipY;
				lastSyncedRest = usingRestCue;
				stanceSyncCooldown = 2;
				BilliardsNetwork.sendStance(
						activeTablePos, true, (float) localYaw, (float) power, usingRestCue,
						(float) tipX, (float) tipY, (float) anchorYaw);
			}
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUuid(),
					client.player.getId(),
					activeTablePos,
					true,
					localYaw,
					power,
					usingRestCue,
					strokeStartNanos,
					(float) tipX,
					(float) tipY,
					true,
					camCueX,
					camCueZ,
					anchorYaw);
			return;
		}

		if (isStrokeAnimating() && strokeTablePos != null) {
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUuid(),
					client.player.getId(),
					strokeTablePos,
					false,
					strokeYaw,
					strokePower,
					strokeRestCue,
					strokeStartNanos,
					(float) tipX,
					(float) tipY,
					hasStrikeOrigin,
					strikeOriginX,
					strikeOriginZ,
					anchorYaw);
		} else if (strokeStartNanos > 0L) {
			strokeStartNanos = 0L;
			strokeTablePos = null;
			hasStrikeOrigin = false;
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUuid(),
					client.player.getId(),
					null,
					false,
					0.0,
					power,
					false,
					0L,
					(float) tipX,
					(float) tipY,
					false,
					0.0,
					0.0,
					0.0);
		}
	}

	public static CameraTarget computeCameraOverride(BlockView area,
													 Entity focusedEntity,
													 boolean thirdPerson,
													 Vec3d vanillaPos,
													 float vanillaYaw,
													 float vanillaPitch) {
		long now = System.nanoTime();
		double dt = lastCameraFrameNanos == 0L
				? 0.016
				: MathHelper.clamp((now - lastCameraFrameNanos) * 1.0e-9, 0.001, 0.05);
		lastCameraFrameNanos = now;

		boolean cameraHold = inStance
				|| (isStrokeAnimating() && (now - strokeStartNanos) < 380_000_000L);
		stanceProgress = BilliardsStanceLogic.stepStanceProgress(stanceProgress, cameraHold, dt);
		if (stanceProgress <= 1.0e-4 || thirdPerson || camTablePos == null) {
			if (!cameraHold && stanceProgress <= 1.0e-4) {
				camTablePos = null;
			}
			return null;
		}
		MinecraftClient mc = MinecraftClient.getInstance();
		if (focusedEntity != mc.player) {
			return null;
		}

		double activeCamYaw = isStrokeAnimating() ? strokeYaw : localYaw;
		float s = (float) BilliardsStanceLogic.smoothStanceCurve(stanceProgress);
		Vec3d cueWorld = BilliardsTableCoords.localToWorld(camTablePos, camTableFacing, camCueX, camCueZ);
		Vec3d dir = BilliardsTableCoords.localYawToWorldDir(camTableFacing, activeCamYaw);

		double eyeOffset = camRestCue ? 0.56 : 0.24;
		double backDist = camRestCue ? 1.04 : 0.78;
		float targetPitch = camRestCue ? 21.0F : 11.5F;
		float targetYaw = BilliardsTableCoords.localYawToMcYawDeg(camTableFacing, activeCamYaw);

		Vec3d targetPos = cueWorld.subtract(dir.multiply(backDist)).add(0.0, eyeOffset, 0.0);
		if (area instanceof World) {
			Vec3d rayStart = cueWorld.add(0.0, 0.22, 0.0);
			BlockHitResult hit = ((World) area).raycast(new RaycastContext(
					rayStart, targetPos,
					RaycastContext.ShapeType.VISUAL,
					RaycastContext.FluidHandling.NONE,
					focusedEntity));
			if (hit.getType() == HitResult.Type.BLOCK) {
				targetPos = rayStart.lerp(hit.getPos(), 0.85);
			}
		}

		Vec3d blendedPos = vanillaPos.lerp(targetPos, s);
		float blendedYaw = MathHelper.lerpAngleDegrees(s, vanillaYaw, targetYaw);
		float blendedPitch = MathHelper.lerp(s, vanillaPitch, targetPitch);
		return new CameraTarget(blendedPos, blendedYaw, blendedPitch);
	}

	private static void exitStance(MinecraftClient client, boolean notifyServer) {
		BlockPos prevTable = activeTablePos;
		inStance = false;
		activeTablePos = null;
		orbitLeft = false;
		orbitRight = false;
		orbitFine = false;
		if (client != null && client.player != null) {
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUuid(),
					client.player.getId(),
					prevTable,
					false,
					localYaw,
					power,
					usingRestCue,
					strokeStartNanos,
					(float) tipX,
					(float) tipY,
					false,
					0.0,
					0.0,
					anchorYaw);
		}
		if (notifyServer && prevTable != null && client != null && client.getNetworkHandler() != null) {
			BilliardsNetwork.sendStance(
					prevTable, false, (float) localYaw, (float) power, false, (float) tipX, (float) tipY, (float) anchorYaw);
		}
	}

	public static BilliardsTableBlockEntity resolveTargetTable(MinecraftClient client, double maxDist) {
		if (client == null || client.world == null || client.player == null) {
			return null;
		}
		if (client.crosshairTarget instanceof BlockHitResult && client.crosshairTarget.getType() == HitResult.Type.BLOCK) {
			BlockPos hitPos = ((BlockHitResult) client.crosshairTarget).getBlockPos();
			BlockState st = client.world.getBlockState(hitPos);
			if (st.getBlock() instanceof BilliardsTableBlock) {
				BlockEntity be = client.world.getBlockEntity(hitPos);
				if (be instanceof BilliardsTableBlockEntity) {
					return (BilliardsTableBlockEntity) be;
				}
			} else if (st.getBlock() instanceof BilliardsTablePartBlock) {
				BlockPos center = BilliardsTablePartBlock.centerPosOf(hitPos, st);
				BlockEntity be = client.world.getBlockEntity(center);
				if (be instanceof BilliardsTableBlockEntity) {
					return (BilliardsTableBlockEntity) be;
				}
			} else if (st.getBlock() instanceof SnookerTablePartBlock) {
				BlockPos center = SnookerTablePartBlock.centerPosOf(hitPos, st);
				BlockEntity be = client.world.getBlockEntity(center);
				if (be instanceof BilliardsTableBlockEntity) {
					return (BilliardsTableBlockEntity) be;
				}
			}
		}
		return BilliardsTableCoords.findNearestTable(client.world, client.player.getPos(), maxDist);
	}

	private static BilliardsTableBlockEntity getLoadedTable(MinecraftClient client, BlockPos pos) {
		if (client == null || client.world == null || pos == null || !client.world.isChunkLoaded(pos)) {
			return null;
		}
		BlockEntity be = client.world.getBlockEntity(pos);
		return be instanceof BilliardsTableBlockEntity ? (BilliardsTableBlockEntity) be : null;
	}
}
