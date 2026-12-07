package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.AimState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.Input;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Client billiards stance state machine handling:
 * right-click stance toggle, mouse fine micro-aim, A/D coarse orbital rotation,
 * scroll-wheel power (Shift/Alt for spin English), left-click stroke, and ESC/distance exit.
 */
public final class BilliardsAimController {

	private static final long STROKE_ANIM_NANOS = 550_000_000L;

	private static boolean inStance;
	private static BlockPos activeTablePos;
	private static double localYaw;
	private static double power = BilliardsStanceLogic.DEFAULT_POWER;
	private static double tipX;
	private static double tipY;
	private static boolean usingRestCue;
	private static boolean orbitLeft;
	private static boolean orbitRight;

	private static BlockPos strokeTablePos;
	private static double strokeYaw;
	private static boolean strokeRestCue;
	private static long strokeStartNanos;
	private static float strokePower = (float) BilliardsStanceLogic.DEFAULT_POWER;

	private static double lastSyncedYaw = Double.NaN;
	private static double lastSyncedPower = Double.NaN;
	private static boolean lastSyncedRest;
	private static int stanceSyncCooldown;

	private BilliardsAimController() {
	}

	public static void reset() {
		inStance = false;
		activeTablePos = null;
		orbitLeft = false;
		orbitRight = false;
		strokeTablePos = null;
		strokeStartNanos = 0L;
		lastSyncedYaw = Double.NaN;
		lastSyncedPower = Double.NaN;
		stanceSyncCooldown = 0;
	}

	public static boolean isInStance() {
		return inStance;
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

		BilliardsTableBlockEntity table = resolveTargetTable(client, 4.8);
		if (table == null) {
			return false;
		}
		BlockPos tablePos = table.getPos();

		if (table.isShotInProgress()) {
			client.inGameHud.setOverlayMessage(
					Text.translatable("message.ballsports.billiards.balls_moving").formatted(Formatting.YELLOW), true);
			return true;
		}
		if (table.getRuleEngine().phase() == MatchPhase.FINISHED) {
			client.inGameHud.setOverlayMessage(
					Text.translatable("message.ballsports.billiards.empty_hand_hint").formatted(Formatting.GOLD), true);
			return true;
		}
		if (table.getRuleEngine().phase() == MatchPhase.BALL_IN_HAND) {
			double lx = -table.getDimensions().halfLength() * 0.5;
			double lz = 0.0;
			if (client.crosshairTarget instanceof BlockHitResult && client.crosshairTarget.getType() == HitResult.Type.BLOCK) {
				Vec3d hitPos = client.crosshairTarget.getPos();
				double[] local = BilliardsTableCoords.worldToLocal(tablePos, table.getFacing(), hitPos.x, hitPos.z);
				lx = local[0];
				lz = local[1];
			}
			BilliardsNetwork.sendPlaceCueBall(tablePos, lx, lz);
			client.player.playSound(SoundEvents.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.45F, 1.3F);
			return true;
		}

		BallState cue = table.getRuleEngine().findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return false;
		}
		boolean rest = BilliardsCueItem.isUsingRestCue(client.player);
		Vec3d cueWorld = BilliardsTableCoords.localToWorld(tablePos, table.getFacing(), cue.x(), cue.z());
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
		localYaw = BilliardsTableCoords.mcYawDegToLocalYaw(table.getFacing(), client.player.getYaw());
		usingRestCue = rest;
		inStance = true;
		orbitLeft = false;
		orbitRight = false;
		lastSyncedYaw = localYaw;
		lastSyncedPower = power;
		lastSyncedRest = usingRestCue;
		stanceSyncCooldown = 0;

		float clampedPitch = MathHelper.clamp(client.player.getPitch(), 8.0F, 36.0F);
		client.player.setPitch(clampedPitch);
		client.player.setHeadYaw(client.player.getYaw());

		BilliardsNetwork.sendStance(tablePos, true, (float) localYaw, (float) power, usingRestCue);
		BilliardsClientAnimator.updateLocalPose(
				client.player.getUuid(),
				client.player.getId(),
				tablePos,
				true,
				localYaw,
				power,
				usingRestCue,
				strokeStartNanos);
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
			if (table == null || table.isShotInProgress()) {
				return true;
			}
			boolean rest = usingRestCue || BilliardsCueItem.isUsingRestCue(client.player);
			ShotInput shot = BilliardsStanceLogic.buildShotInput(
					BilliardsStanceLogic.buildAimState(
							localYaw, power, tipX, tipY, rest, BallSportsClientSettings.isBilliardsAimGuideEnabled()));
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

			BilliardsClientAnimator.updateLocalPose(
					client.player.getUuid(),
					client.player.getId(),
					strokeTablePos,
					false,
					strokeYaw,
					strokePower,
					strokeRestCue,
					strokeStartNanos);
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

	public static boolean onMouseDelta(MinecraftClient client, double dx, double dy) {
		if (!inStance || client == null || client.player == null || activeTablePos == null) {
			return false;
		}
		BilliardsTableBlockEntity table = getLoadedTable(client, activeTablePos);
		if (table == null) {
			exitStance(client, false);
			return false;
		}
		localYaw = BilliardsStanceLogic.applyMouseFineYaw(localYaw, dx, usingRestCue);
		float newMcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
		float newPitch = MathHelper.clamp(client.player.getPitch() + (float) (dy * 0.035), 4.0F, 45.0F);
		client.player.setYaw(newMcYaw);
		client.player.setHeadYaw(newMcYaw);
		client.player.setPitch(newPitch);
		return true;
	}

	public static boolean onMouseScroll(MinecraftClient client, long window, double vertical) {
		if (!inStance || vertical == 0.0 || client == null || client.player == null) {
			return false;
		}
		boolean shift = net.minecraft.client.util.InputUtil.isKeyPressed(window, org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT)
				|| net.minecraft.client.util.InputUtil.isKeyPressed(window, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT);
		boolean alt = net.minecraft.client.util.InputUtil.isKeyPressed(window, org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT)
				|| net.minecraft.client.util.InputUtil.isKeyPressed(window, org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT);
		if (shift) {
			tipY = BilliardsStanceLogic.adjustTipByScroll(tipY, vertical);
		} else if (alt) {
			tipX = BilliardsStanceLogic.adjustTipByScroll(tipX, vertical);
		} else {
			power = BilliardsStanceLogic.adjustPowerByScroll(power, vertical);
		}
		ShotInput clamped = new ShotInput(localYaw, power, tipX, tipY, usingRestCue);
		tipX = clamped.tipX();
		tipY = clamped.tipY();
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
		input.movementSideways = 0.0F;
		input.movementForward = 0.0F;
		input.jumping = false;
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
			if (table == null || table.isShotInProgress()) {
				exitStance(client, true);
				return;
			}
			Vec3d center = Vec3d.ofCenter(activeTablePos);
			double dist = client.player.getPos().distanceTo(center);
			if (dist > BilliardsStanceLogic.STANCE_EXIT_MAX_DIST_BLOCKS) {
				exitStance(client, true);
				return;
			}
			usingRestCue = BilliardsCueItem.isUsingRestCue(client.player);
			int ad = (orbitRight ? 1 : 0) - (orbitLeft ? 1 : 0);
			if (ad != 0) {
				localYaw = BilliardsStanceLogic.applyCoarseOrbitYaw(localYaw, ad, 1.0);
				float mcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
				client.player.setYaw(mcYaw);
				client.player.setHeadYaw(mcYaw);
			}
			if (stanceSyncCooldown > 0) {
				stanceSyncCooldown--;
			}
			boolean changed = Math.abs(localYaw - lastSyncedYaw) > 0.03
					|| Math.abs(power - lastSyncedPower) > 0.04
					|| usingRestCue != lastSyncedRest;
			if (changed && stanceSyncCooldown == 0) {
				lastSyncedYaw = localYaw;
				lastSyncedPower = power;
				lastSyncedRest = usingRestCue;
				stanceSyncCooldown = 4;
				BilliardsNetwork.sendStance(activeTablePos, true, (float) localYaw, (float) power, usingRestCue);
			}
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUuid(),
					client.player.getId(),
					activeTablePos,
					true,
					localYaw,
					power,
					usingRestCue,
					strokeStartNanos);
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
					strokeStartNanos);
		} else if (strokeStartNanos > 0L) {
			strokeStartNanos = 0L;
			strokeTablePos = null;
			BilliardsClientAnimator.updateLocalPose(
					client.player.getUuid(),
					client.player.getId(),
					null,
					false,
					0.0,
					power,
					false,
					0L);
		}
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
					strokeStartNanos);
		}
		if (notifyServer && prevTable != null && client != null && client.getNetworkHandler() != null) {
			BilliardsNetwork.sendStance(prevTable, false, (float) localYaw, (float) power, false);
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
