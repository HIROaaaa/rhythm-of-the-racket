package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.AimState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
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
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.Input;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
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
import org.lwjgl.glfw.GLFW;

/** Client input, placement controls, and camera for the table-local cue stance. */
public final class BilliardsAimController {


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
	private static double requestedElevation;
	private static double elevation;
	private static int elevationDirection;
	private static int stanceHeartbeat;
	private static BlockPos placementControlsPos;
	private static int pendingArrows;
	private static double power = BilliardsStanceLogic.DEFAULT_POWER;
	private static double tipX;
	private static double tipY;
	private static boolean usingRestCue;
	private static boolean orbitLeft;
	private static boolean orbitRight;
	private static int yawLimitHintCooldown;
	private static Text actionNotice;
	private static long actionNoticeUntil;
	private static BlockPos actionNoticeTable;
	private static boolean actionNoticePractice;
	private static int activeShotSequence;

	private static double stanceProgress;
	private static long lastCameraFrameNanos;
	private static BlockPos camTablePos;
	private static Direction camTableFacing = Direction.EAST;
	private static double camCueX;
	private static double camCueZ;
	private static boolean camRestCue;
	private static boolean camSnookerTable;

	private static BlockPos strokeTablePos;
	private static double strokeYaw;
	private static double strokeElevation;
	private static double strikeOriginX;
	private static double strikeOriginZ;
	private static boolean hasStrikeOrigin;
	private static boolean strokeRestCue;
	private static long strokeStartNanos;
	private static float strokePower = (float) BilliardsStanceLogic.DEFAULT_POWER;

	private static double lastSyncedElevation;
	private static double lastSyncedYaw = Double.NaN;
	private static double lastSyncedAnchorYaw = Double.NaN;
	private static double lastSyncedPower = Double.NaN;
	private static double lastSyncedTipX = Double.NaN;
	private static double lastSyncedTipY = Double.NaN;
	private static boolean lastSyncedRest;
	private static int stanceSyncCooldown;

	private BilliardsAimController() {
	}

	private static long cameraTick;
	private static Vec3d rayOrigin, rayEnd, clippedCamera;

	public static void reset() {
		clippedCamera = null;
		placementControlsPos = null;
		pendingArrows = 0;
		inStance = false;
		activeTablePos = null;
		anchorYaw = 0.0;
		orbitLeft = false;
		orbitRight = false;
		yawLimitHintCooldown = 0;
		stanceProgress = 0.0;
		actionNotice = null;
		actionNoticeTable = null;
		lastCameraFrameNanos = 0L;
		camTablePos = null;
		camSnookerTable = false;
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

	private static final BilliardsStanceLogic.AimCache AIM_CACHE = new BilliardsStanceLogic.AimCache();
	private static BilliardsStanceLogic.AimGuidePreview guide;

	static BilliardsStanceLogic.AimGuidePreview aimGuide() {
		return guide;
	}

	private static void updateGuide(BilliardsTableBlockEntity table) {
		guide = BallSportsClientSettings.isBilliardsAimGuideEnabled()
				? AIM_CACHE.update(table.getDimensions(), table.getBalls(), localYaw) : null;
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
		return new AimState(localYaw, power, tipX, tipY, usingRestCue,
				BallSportsClientSettings.isBilliardsAimGuideEnabled(), elevation);
	}

	public static double getElevation() {
		return elevation;
	}

	public static boolean hasPlacementControl(MinecraftClient client, BilliardsTableBlockEntity table) {
		return table != null && client.player != null && client.currentScreen == null && !isStrokeAnimating()
				&& !table.getMatchEngine().isSnookerMissDecisionPending()
				&& BilliardsCueItem.isHoldingCue(client.player) && table.canHumanPlaceCueBall(client.player.getUuid());
	}

	public static boolean onMissDecisionKey(MinecraftClient client, int key) {
		if (client == null || client.player == null || client.currentScreen != null) {
			return false;
		}
		if (key != GLFW.GLFW_KEY_Y && key != GLFW.GLFW_KEY_N) {
			return false;
		}
		BilliardsTableBlockEntity table = hudTable(client);
		if (table == null || !table.getMatchEngine().isSnookerMissDecisionPending()
				|| !table.canHumanPlay(client.player.getUuid())) {
			return false;
		}
		BilliardsNetwork.sendSnookerMissDecision(table.getPos(), key == GLFW.GLFW_KEY_Y, table.getShotSequence());
		return true;
	}

	static BilliardsTableBlockEntity hudTable(MinecraftClient client) {
		return inStance && activeTablePos != null ? getLoadedTable(client, activeTablePos) : resolveTargetTable(client, 7.6);
	}

	static boolean canNudgeAt(MinecraftClient client, BilliardsTableBlockEntity table) {
		return hasPlacementControl(client, table)
				&& (table.isPractice() ? !inStance : table.getPos().equals(placementControlsPos))
				&& table.getMatchEngine().canNudgeCueBall();
	}

	public static boolean onPlacementArrow(MinecraftClient client, int key, boolean pressed) {
		if (key != GLFW.GLFW_KEY_UP && key != GLFW.GLFW_KEY_DOWN
				&& key != GLFW.GLFW_KEY_LEFT && key != GLFW.GLFW_KEY_RIGHT) {
			return false;
		}
		if (!canNudgeAt(client, hudTable(client))) {
			return false;
		}
		if (pressed) {
			pendingArrows |= 1 << (key - GLFW.GLFW_KEY_RIGHT);
		}
		return true;
	}

	public static boolean onPowerKey(MinecraftClient client, int key) {
		if (!inStance || client.currentScreen != null || (key != GLFW.GLFW_KEY_LEFT_BRACKET && key != GLFW.GLFW_KEY_RIGHT_BRACKET)) {
			return false;
		}
		return onMouseScroll(client, client.getWindow().getHandle(), key == GLFW.GLFW_KEY_RIGHT_BRACKET ? 1 : -1);
	}

	private static int arrow(MinecraftClient client, int key) {
		return (pendingArrows & (1 << (key - GLFW.GLFW_KEY_RIGHT))) != 0
				|| InputUtil.isKeyPressed(client.getWindow().getHandle(), key) ? 1 : 0;
	}

	private static void nudgeWithArrows(MinecraftClient client, BilliardsTableBlockEntity target) {
		if (placementControlsPos == null && (target == null || !target.isPractice())) {
			return;
		}
		BilliardsTableBlockEntity table = target != null && target.isPractice() ? target : getLoadedTable(client, placementControlsPos);
		double maxNudgeDist = table != null && table.getDimensions().isSnooker() ? 8.2 : 7.4;
		if (table == null || !BilliardsCueItem.isHoldingCue(client.player) || table.isShotInProgress()
				|| !table.getMatchEngine().canPlaceCueBall()
				|| client.player.squaredDistanceTo(Vec3d.ofCenter(table.getPos())) > maxNudgeDist * maxNudgeDist) {
			placementControlsPos = null;
			pendingArrows = 0;
			return;
		}
		int dx = arrow(client, GLFW.GLFW_KEY_UP) - arrow(client, GLFW.GLFW_KEY_DOWN);
		int dz = arrow(client, GLFW.GLFW_KEY_RIGHT) - arrow(client, GLFW.GLFW_KEY_LEFT);
		pendingArrows = 0;
		if ((dx != 0 || dz != 0) && canNudgeAt(client, table)) {
			BilliardsNetwork.sendCueNudge(table.getPos(), dx, dz);
		}
	}

	public static void confirmStrike(BlockPos tablePos, float yaw, float pitch, double originX, double originZ) {
		if (tablePos.equals(strokeTablePos) && isStrokeAnimating()) {
			strokeYaw = yaw;
			strokeElevation = pitch;
			strikeOriginX = originX;
			strikeOriginZ = originZ;
			camCueX = originX;
			camCueZ = originZ;
		}
	}

	public static boolean isStrokeAnimating() {
		return BilliardsStanceLogic.strokeActive(strokeStartNanos, System.nanoTime());
	}

	public static boolean tryConsumeRightClick(MinecraftClient client) {
		if (client == null || client.player == null || client.world == null || client.currentScreen != null) {
			return false;
		}
		if (!BilliardsCueItem.isHoldingCue(client.player)) {
			return false;
		}
		BilliardsTableBlockEntity table = hudTable(client);
		if (client.options.sneakKey.isPressed() || client.player.isSneaking()) {
			if (table != null && table.isPractice() && (inStance || hitTargetTable(client, table))) {
				exitStance(client, true);
				BilliardsNetwork.sendTablePlaySetting(table.getPos(), BilliardsNetwork.OP_PRACTICE_RERACK, 0);
				return true;
			}
			return false;
		}
		if (table != null && table.isPractice() && !inStance && !hitTargetTable(client, table)) {
			return false;
		}
		if (hasPlacementControl(client, table)
				&& (!table.isPractice() || hitTargetTable(client, table))
				&& client.crosshairTarget instanceof BlockHitResult
				&& client.crosshairTarget.getType() == HitResult.Type.BLOCK) {
			Vec3d hit = client.crosshairTarget.getPos();
			double[] local = BilliardsTableCoords.worldToLocal(table.getPos(), table.getFacing(), hit.x, hit.z);
			if (hit.y >= table.getPos().getY() + BilliardsTableCoords.FELT_Y - 0.002
					&& table.getMatchEngine().isLegalCueBallPlacement(local[0], local[1])) {
				placementControlsPos = table.getPos();
				pendingArrows = 0;
				BilliardsNetwork.sendPlaceCueBall(table.getPos(), local[0], local[1]);
				if (inStance) {
					exitStance(client, true);
				}
				return true;
			}
		}
		if (inStance) {
			exitStance(client, true);
			return true;
		}
		if (table == null) {
			return false;
		}
		if (table.getMatchEngine().isSnookerMissDecisionPending() && table.canHumanPlay(client.player.getUuid())) {
			client.setScreen(new SnookerMissDecisionScreen(
					table.getPos(), table.getShotSequence(), table.getMatchEngine().pendingSnookerMissPenalty()));
			return true;
		}
		return table.isPractice() || enterStance(client, table);
	}

	private static boolean hitTargetTable(MinecraftClient client, BilliardsTableBlockEntity table) {
		return lookedAtTable(client) == table;
	}

	private static void setActionNotice(MinecraftClient client, BilliardsTableBlockEntity table, Text notice) {
		actionNotice = notice;
		actionNoticeTable = table.getPos();
		actionNoticePractice = table.isPractice();
		actionNoticeUntil = client.world.getTime() + 25L;
		updateActionBar(client, table);
	}

	private static void updateActionBar(MinecraftClient client, BilliardsTableBlockEntity table) {
		if (table == null || client.currentScreen != null || !BilliardsCueItem.isHoldingCue(client.player)) {
			return;
		}
		boolean aiming = inStance && table.getPos().equals(activeTablePos);
		BilliardsMatchEngine match = table.getMatchEngine();
		boolean nudge = !table.isPractice() && canNudgeAt(client, table);
		boolean missDecision = !table.isPractice() && match.isSnookerMissDecisionPending()
				&& table.canHumanPlay(client.player.getUuid());
		String key = nudge && !aiming ? "hud.ballsports.billiards.prompt.nudge"
				: BilliardsActionHints.key(table.isPractice(), aiming,
						hasPlacementControl(client, table), match.isFreeBallInD(), missDecision);
		MutableText line = aiming
				? Text.translatable(key, BilliardsStanceLogic.powerPercent(power), Math.round(Math.toDegrees(elevation)),
					BilliardsHudOverlay.describeTip(tipX, tipY))
				: Text.translatable(key);
		if (actionNotice != null && table.isPractice() == actionNoticePractice && table.getPos().equals(actionNoticeTable)
				&& client.world.getTime() < actionNoticeUntil) {
			line.append(" | ").append(actionNotice);
		}
		if (nudge && aiming) {
			line.append(" | ").append(Text.translatable("hud.ballsports.billiards.prompt.nudge"));
		}
		int seconds = table.getShotSecondsRemaining();
		if (seconds >= 0) {
			line.append(" | ").append(Text.translatable("hud.ballsports.billiards.action.clock", seconds)
					.formatted(seconds <= 5 ? Formatting.RED : Formatting.GOLD));
		}
		client.inGameHud.setOverlayMessage(line, false);
	}

	private static boolean enterStance(MinecraftClient client, BilliardsTableBlockEntity table) {
		BlockPos tablePos = table.getPos();
		BilliardsMatchEngine match = table.getMatchEngine();
		TableDimensions dims = table.getDimensions();

		if (table.isRackingInProgress()) {
			setActionNotice(client, table, Text.translatable("message.ballsports.billiards.racking").formatted(Formatting.YELLOW));
			return true;
		}
		if (match.isSnookerMissDecisionPending()) {
			return false;
		}
		if (table.isShotInProgress()) {
			setActionNotice(client, table, Text.translatable("message.ballsports.billiards.balls_moving").formatted(Formatting.YELLOW));
			return true;
		}
		if (match.phase() == MatchPhase.FINISHED) {
			setActionNotice(client, table, Text.translatable("message.ballsports.billiards.empty_hand_hint").formatted(Formatting.GOLD));
			return true;
		}
		if (!table.canHumanPlay(client.player.getUuid())) {
			return true;
		}
		if (match.phase() == MatchPhase.BALL_IN_HAND) {
			updateActionBar(client, table);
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
		if (horizMeters > BilliardsStanceLogic.maxCueReachMeters(dims, rest)) {
			String key = rest
					? "message.ballsports.billiards.out_of_reach"
					: "message.ballsports.billiards.out_of_reach_use_rest";
			setActionNotice(client, table, Text.translatable(key).formatted(Formatting.YELLOW));
			return true;
		}

		activeTablePos = tablePos;
		activeShotSequence = table.getShotSequence();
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
		requestedElevation = 0.0;
		elevationDirection = 0;
		elevation = BilliardsCueGeometry.safeElevation(dims, table.getBalls(), cue, localYaw, 0.0, tipX, tipY);
		inStance = true;
		client.player.setSprinting(false);
		updateGuide(table);
		strokeStartNanos = 0L;
		strokeTablePos = null;
		hasStrikeOrigin = false;
		orbitLeft = false;
		orbitRight = false;
		yawLimitHintCooldown = 0;
		camTablePos = tablePos;
		camTableFacing = table.getFacing();
		camCueX = cue.x();
		camCueZ = cue.z();
		camRestCue = rest;
		camSnookerTable = dims.isSnooker();
		lastCameraFrameNanos = System.nanoTime();

		lastSyncedElevation = elevation;
		stanceHeartbeat = 0;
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
				(float) tipX, (float) tipY, (float) anchorYaw, (float) elevation);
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
				anchorYaw, elevation);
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
			if (table == null || table.isShotInProgress() || table.isRackingInProgress()
					|| activeShotSequence != table.getShotSequence()) {
				exitStance(client, true);
				return true;
			}
			BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
			if (cue == null || cue.isPocketed()) {
				return true;
			}
			boolean rest = usingRestCue || BilliardsCueItem.isUsingRestCue(client.player);
			elevation = BilliardsCueGeometry.safeElevation(table.getDimensions(), table.getBalls(), cue,
					localYaw, elevation, tipX, tipY);
			if (!BilliardsCueGeometry.isClear(table.getDimensions(), table.getBalls(), cue,
					localYaw, elevation, tipX, tipY)) {
				return true;
			}
			ShotInput shot = new ShotInput(localYaw, power, tipX, tipY, rest, elevation);
			// Lock stationary cue-ball coordinates BEFORE dispatching shot so stroke cue stays anchored
			strikeOriginX = cue.x();
			strikeOriginZ = cue.z();
			hasStrikeOrigin = true;
			camCueX = strikeOriginX;
			camCueZ = strikeOriginZ;
			strokeTablePos = activeTablePos;
			strokeYaw = shot.yaw();
			strokeElevation = shot.elevation();
			strokeRestCue = rest;
			strokeStartNanos = System.nanoTime();
			strokePower = (float) shot.power();

			placementControlsPos = null;
			pendingArrows = 0;
			BilliardsNetwork.sendShot(
					activeTablePos, shot.yaw(), shot.power(), shot.tipX(), shot.tipY(), shot.isUsingRestCue(), shot.elevation(), activeShotSequence);
			inStance = false;
			activeTablePos = null;
			orbitLeft = false;
			orbitRight = false;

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
					anchorYaw, strokeElevation);
			return true;
		}
		BilliardsTableBlockEntity table = resolveTargetTable(client, 7.6);
		if (table != null && table.isPractice()) {
			if (!hitTargetTable(client, table)) {
				return false;
			}
			enterStance(client, table);
			return true;
		}
		if (hasPlacementControl(client, table) && table.getMatchEngine().canNudgeCueBall()) {
			return enterStance(client, table);
		}
		return table != null;
	}

	public static boolean tryConsumeEscape(MinecraftClient client) {
		boolean consumed = inStance || placementControlsPos != null;
		if (inStance) {
			exitStance(client, true);
		}
		placementControlsPos = null;
		pendingArrows = 0;
		return consumed;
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
		power = BilliardsStanceLogic.adjustPowerByScroll(power, vertical, client.options.sneakKey.isPressed());
		return true;
	}

	public static void onKeyboardInput(Input input) {
		if (!inStance || input == null) {
			orbitLeft = false;
			orbitRight = false;
			return;
		}
		orbitLeft = input.pressingLeft;
		orbitRight = input.pressingRight;
		elevationDirection = (input.pressingForward ? 1 : 0) - (input.pressingBack ? 1 : 0);
		input.pressingForward = input.pressingBack = input.pressingLeft = input.pressingRight = false;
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
		if (BilliardsCueItem.isHoldingCue(client.player) && client.currentScreen == null) {
			BilliardsTableBlockEntity target = hudTable(client);
			nudgeWithArrows(client, target);
			updateActionBar(client, target);
		} else {
			placementControlsPos = null;
			pendingArrows = 0;
		}
		if (inStance) {
			if (client.currentScreen != null || !BilliardsCueItem.isHoldingCue(client.player) || activeTablePos == null) {
				exitStance(client, true);
				return;
			}
			BilliardsTableBlockEntity table = getLoadedTable(client, activeTablePos);
			if (table == null || table.isShotInProgress() || table.isRackingInProgress()
					|| activeShotSequence != table.getShotSequence()) {
				exitStance(client, true);
				return;
			}
			Vec3d center = Vec3d.ofCenter(activeTablePos);
			double dist = client.player.getPos().distanceTo(center);
			double exitMaxDist = table.getDimensions().isSnooker()
					? 8.2
					: BilliardsStanceLogic.STANCE_EXIT_MAX_DIST_BLOCKS;
			if (dist > exitMaxDist) {
				exitStance(client, true);
				return;
			}
			BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
			if (cue == null || cue.isPocketed() || !table.canHumanPlay(client.player.getUuid())) {
				exitStance(client, true);
				return;
			}
			camCueX = cue.x();
			camCueZ = cue.z();
			camTableFacing = table.getFacing();
			usingRestCue = BilliardsCueItem.isUsingRestCue(client.player);
			camRestCue = usingRestCue;
			if (yawLimitHintCooldown > 0) {
				yawLimitHintCooldown--;
			}

			if (client.player.isSprinting()) {
				client.player.setSprinting(false);
			}
			int ad = (orbitRight ? 1 : 0) - (orbitLeft ? 1 : 0);
			if (ad != 0) {
				long window = client.getWindow().getHandle();
				boolean ctrl = InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_CONTROL)
						|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
				boolean atLimit = BilliardsStanceLogic.isAtYawClampLimit(localYaw, anchorYaw, ad, usingRestCue);
				localYaw = BilliardsStanceLogic.applyClampedOrbitYaw(
						localYaw, anchorYaw, ad, Screen.hasShiftDown(), ctrl, usingRestCue, 1.0);
				if (atLimit && yawLimitHintCooldown == 0) {
					setActionNotice(client, table, Text.translatable("message.ballsports.billiards.yaw_limit_reached",
							(int) Math.round(BilliardsStanceLogic.maxStanceYawOffsetDeg(usingRestCue))).formatted(Formatting.GOLD));
					yawLimitHintCooldown = 25;
				}
			}
			updateGuide(table);
			if (elevationDirection != 0) {
				double start = elevationDirection > 0 ? elevation : requestedElevation;
				requestedElevation = BilliardsCueGeometry.clampElevation(start + elevationDirection * Math.toRadians(0.9));
			}
			double targetPitch = BilliardsCueGeometry.safeElevation(table.getDimensions(), table.getBalls(), cue,
					localYaw, requestedElevation, tipX, tipY);
			double eased = Math.max(targetPitch, elevation - Math.toRadians(1.6));
			elevation = BilliardsCueGeometry.safeElevation(table.getDimensions(), table.getBalls(), cue,
					localYaw, eased, tipX, tipY);
			float baseMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), anchorYaw);
			float aimMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
			client.player.setYaw(baseMcYaw);
			client.player.bodyYaw = baseMcYaw;
			client.player.setHeadYaw(aimMcYaw);
			if (stanceSyncCooldown > 0) {
				stanceSyncCooldown--;
			}
			boolean changed = ++stanceHeartbeat >= 20
					|| Math.abs(elevation - lastSyncedElevation) > 0.0002
					|| Math.abs(localYaw - lastSyncedYaw) > 0.00015
					|| Math.abs(anchorYaw - lastSyncedAnchorYaw) > 0.008
					|| Math.abs(power - lastSyncedPower) > 0.005
					|| Math.abs(tipX - lastSyncedTipX) > 0.025
					|| Math.abs(tipY - lastSyncedTipY) > 0.025
					|| usingRestCue != lastSyncedRest;
			if (changed && stanceSyncCooldown == 0) {
				lastSyncedYaw = localYaw;
				lastSyncedElevation = elevation;
				stanceHeartbeat = 0;
				lastSyncedAnchorYaw = anchorYaw;
				lastSyncedPower = power;
				lastSyncedTipX = tipX;
				lastSyncedTipY = tipY;
				lastSyncedRest = usingRestCue;
				stanceSyncCooldown = 2;
				BilliardsNetwork.sendStance(
						activeTablePos, true, (float) localYaw, (float) power, usingRestCue,
						(float) tipX, (float) tipY, (float) anchorYaw, (float) elevation);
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
					anchorYaw, elevation);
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
					anchorYaw, strokeElevation);
		} else if (strokeStartNanos != 0L) {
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
		TableDimensions camDims = camSnookerTable ? TableDimensions.STANDARD_SNOOKER : TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
		Vec3d cueWorld = BilliardsTableCoords.localToWorld(camTablePos, camTableFacing, camCueX, camCueZ, camDims);
		Vec3d dir = BilliardsTableCoords.localYawToWorldDir(camTableFacing, activeCamYaw);

		double activeElevation = isStrokeAnimating() ? strokeElevation : elevation;
		double eyeOffset = (camRestCue ? 0.56 : 0.28) + 1.50 * Math.sin(activeElevation);
		double backDist = (camRestCue ? 1.04 : 0.78) + 0.20 * Math.sin(activeElevation);
		float targetPitch = (float) Math.toDegrees(Math.atan2(eyeOffset, backDist));
		float targetYaw = BilliardsTableCoords.localYawToMcYawDeg(camTableFacing, activeCamYaw);

		Vec3d targetPos = cueWorld.subtract(dir.multiply(backDist)).add(0.0, eyeOffset, 0.0);
		if (area instanceof World) {
			Vec3d rayStart = cueWorld.add(0.0, 0.22, 0.0);
			long tick = ((World) area).getTime();
			if (clippedCamera == null || cameraTick != tick || !rayStart.equals(rayOrigin) || !targetPos.equals(rayEnd)) {
				cameraTick = tick;
				rayOrigin = rayStart;
				rayEnd = targetPos;
				BlockHitResult hit = ((World) area).raycast(new RaycastContext(
						rayStart, targetPos,
						RaycastContext.ShapeType.VISUAL,
						RaycastContext.FluidHandling.NONE,
						focusedEntity));
				if (hit.getType() == HitResult.Type.BLOCK) {
					targetPos = rayStart.lerp(hit.getPos(), 0.85);
				}
				clippedCamera = targetPos;
			}
			targetPos = clippedCamera;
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
					anchorYaw, elevation);
		}
		if (notifyServer && prevTable != null && client != null && client.getNetworkHandler() != null) {
			BilliardsNetwork.sendStance(
					prevTable, false, (float) localYaw, (float) power, false, (float) tipX, (float) tipY, (float) anchorYaw, (float) elevation);
		}
	}

	public static BilliardsTableBlockEntity resolveTargetTable(MinecraftClient client, double maxDist) {
		if (client == null || client.world == null || client.player == null) {
			return null;
		}
		BilliardsTableBlockEntity target = lookedAtTable(client);
		return target != null ? target : BilliardsTableCoords.findNearestTable(client.world, client.player.getPos(), maxDist);
	}

	private static BilliardsTableBlockEntity lookedAtTable(MinecraftClient client) {
		if (client.crosshairTarget instanceof BlockHitResult && client.crosshairTarget.getType() == HitResult.Type.BLOCK) {
			BlockPos hitPos = ((BlockHitResult) client.crosshairTarget).getBlockPos();
			BlockState st = LoadedBlocks.stateOrAir(client.world, hitPos);
			if (st.getBlock() instanceof BilliardsTableBlock) {
				BlockEntity be = LoadedBlocks.entity(client.world, hitPos);
				if (be instanceof BilliardsTableBlockEntity) {
					return (BilliardsTableBlockEntity) be;
				}
			} else if (st.getBlock() instanceof BilliardsTablePartBlock) {
				BlockPos center = BilliardsTablePartBlock.centerPosOf(hitPos, st);
				BlockEntity be = LoadedBlocks.entity(client.world, center);
				if (be instanceof BilliardsTableBlockEntity) {
					return (BilliardsTableBlockEntity) be;
				}
			} else if (st.getBlock() instanceof SnookerTablePartBlock) {
				BlockPos center = SnookerTablePartBlock.centerPosOf(hitPos, st);
				BlockEntity be = LoadedBlocks.entity(client.world, center);
				if (be instanceof BilliardsTableBlockEntity) {
					return (BilliardsTableBlockEntity) be;
				}
			}
		}
		return null;
	}

	private static BilliardsTableBlockEntity getLoadedTable(MinecraftClient client, BlockPos pos) {
		if (client == null || client.world == null || pos == null || !client.world.isChunkLoaded(pos)) {
			return null;
		}
		BlockEntity be = LoadedBlocks.entity(client.world, pos);
		return be instanceof BilliardsTableBlockEntity ? (BilliardsTableBlockEntity) be : null;
	}
}
