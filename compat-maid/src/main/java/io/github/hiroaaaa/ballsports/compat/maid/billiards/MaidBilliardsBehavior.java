package io.github.hiroaaaa.ballsports.compat.maid.billiards;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.MaidSchedule;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.compat.maid.MaidBallSportsTask;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongData;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongExtension;
import io.github.hiroaaaa.ballsports.compat.maid.core.MaidMotionController;
import io.github.hiroaaaa.ballsports.compat.maid.core.MotionProfile;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsAiSolver;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Touhou Little Maid Chinese 8-Ball opponent AI:
 * solves legal shots via {@link BilliardsAiSolver} scaled by maid difficulty,
 * positions around the table perimeter, plays leaning bridge + stroke animations
 * (including mechanical rest cue pose for long-reach shots), and triggers authoritative server shots.
 */
public class MaidBilliardsBehavior extends MaidCheckRateTask {

	private static final MotionProfile BILLIARDS_MOTION = new MotionProfile(
			0.30, 0.25,
			0.65, 0.50,
			1.25, 2.50,
			0.72F, 0.45F,
			0.16, 0.12,
			2.5);

	private enum Phase {
		IDLE,
		APPROACHING,
		AIMING
	}

	private final MaidMotionController.MotionState motionState = new MaidMotionController.MotionState();
	private BlockPos activeTablePos;
	private Phase phase = Phase.IDLE;
	private ShotInput plannedShot;
	private Vec3d standPos;
	private int aimTicksRemaining;
	private int animSyncCooldown;

	public MaidBilliardsBehavior() {
		super(ImmutableMap.of(), 2400, 2400);
		this.setMaxCheckRate(1);
	}

	@Override
	protected boolean shouldRun(ServerWorld world, EntityMaid maid) {
		if (!super.shouldRun(world, maid) || !isValidState(maid)) {
			return false;
		}
		BilliardsTableBlockEntity table = BilliardsTableCoords.findNearestTable(world, maid.getPos(), 8.5);
		return table != null;
	}

	@Override
	protected boolean shouldKeepRunning(ServerWorld world, EntityMaid maid, long time) {
		return isValidState(maid) && BilliardsTableCoords.findNearestTable(world, maid.getPos(), 9.5) != null;
	}

	@Override
	protected void finishRunning(ServerWorld world, EntityMaid maid, long time) {
		releaseCurrentTable(world, maid);
		this.phase = Phase.IDLE;
		this.plannedShot = null;
		this.standPos = null;
		this.aimTicksRemaining = 0;
		this.motionState.reset();
	}

	@Override
	protected void keepRunning(ServerWorld world, EntityMaid maid, long time) {
		BilliardsTableBlockEntity table = BilliardsTableCoords.findNearestTable(world, maid.getPos(), 8.5);
		if (table == null) {
			finishRunning(world, maid, time);
			return;
		}
		ensureHomeAnchor(world, maid, table.getPos());
		this.activeTablePos = table.getPos();

		if (!table.canMaidAct(maid.getUuid())) {
			this.phase = Phase.IDLE;
			this.plannedShot = null;
			this.aimTicksRemaining = 0;
			MaidMotionController.forceBrakeAndStopNav(maid, false);
			faceTableCenter(maid, table);
			return;
		}

		table.claimMaidSeat(maid.getUuid());
		EightBallRuleEngine rules = table.getRuleEngine();
		MaidPingPongDifficulty diff = maid.getOrCreateData(
				MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT).difficulty();

		// 1. Handle ball-in-hand placement automatically
		if (rules.phase() == MatchPhase.BALL_IN_HAND) {
			double[] placement = BilliardsAiSolver.chooseFreeBallPlacement(
					table.getDimensions(),
					rules.balls(),
					rules.groupOf(EightBallRuleEngine.PlayerSeat.PLAYER_TWO),
					false);
			table.placeCueBall(placement[0], placement[1]);
			this.phase = Phase.IDLE;
			this.plannedShot = null;
			return;
		}

		// 2. Plan shot if idle
		if (this.phase == Phase.IDLE || this.plannedShot == null) {
			this.plannedShot = planShotForMaid(maid, table, diff);
			if (this.plannedShot == null) {
				return;
			}
			this.standPos = computeStandPosition(table, this.plannedShot.yaw());
			this.phase = Phase.APPROACHING;
			this.aimTicksRemaining = aimDurationTicks(diff);
			this.animSyncCooldown = 0;
		}

		// 3. Walk to standing position behind cue ball
		if (this.phase == Phase.APPROACHING) {
			double distSq = maid.getPos().squaredDistanceTo(this.standPos.x, maid.getY(), this.standPos.z);
			if (distSq > 0.28 * 0.28) {
				MaidMotionController.driveTo(maid, this.standPos, 0.56F, false, false, this.motionState, BILLIARDS_MOTION, 0.28);
				return;
			}
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			this.phase = Phase.AIMING;
			this.animSyncCooldown = 0;
		}

		// 4. Hold bridge stance (standard or rest cue) then execute stroke
		if (this.phase == Phase.AIMING) {
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			faceShotDirection(maid, table, this.plannedShot.yaw());

			boolean rest = this.plannedShot.isUsingRestCue();
			if (this.animSyncCooldown <= 0) {
				StrokeType aimStroke = rest ? StrokeType.BILLIARDS_AIM_REST : StrokeType.BILLIARDS_AIM;
				ModNetworking.broadcastEntityAnim(
						world, maid, EntityAnimCache.SPORT_BILLIARDS, PlayerHand.FOREHAND, aimStroke,
						(float) this.plannedShot.power(), 10, 0);
				BilliardsNetwork.broadcastPose(
						world, maid.getUuid(), maid.getId(), table.getPos(), true,
						(float) this.plannedShot.yaw(), (float) this.plannedShot.power(), rest, false, null);
				this.animSyncCooldown = 6;
			} else {
				this.animSyncCooldown--;
			}

			if (this.aimTicksRemaining > 0) {
				this.aimTicksRemaining--;
				return;
			}

			StrokeType strokeType = rest ? StrokeType.BILLIARDS_STROKE_REST : StrokeType.BILLIARDS_STROKE;
			ModNetworking.broadcastEntityAnim(
					world, maid, EntityAnimCache.SPORT_BILLIARDS, PlayerHand.FOREHAND, strokeType,
					(float) this.plannedShot.power(), 11, 0);
			BilliardsNetwork.broadcastPose(
					world, maid.getUuid(), maid.getId(), table.getPos(), false,
					(float) this.plannedShot.yaw(), (float) this.plannedShot.power(), rest, true, null);
			maid.swingHand(Hand.MAIN_HAND, true);
			table.submitShot(this.plannedShot, maid);

			this.phase = Phase.IDLE;
			this.plannedShot = null;
			this.standPos = null;
		}
	}

	private static boolean isValidState(EntityMaid maid) {
		if (maid == null || !maid.isAlive() || maid.isMaidInSittingPose()) {
			return false;
		}
		if (maid.getTask() == null || !MaidBallSportsTask.UID.equals(maid.getTask().getUid())) {
			return false;
		}
		return BilliardsCueItem.isCueStack(maid.getMainHandStack())
				|| BilliardsCueItem.isCueStack(maid.getOffHandStack());
	}

	private static ShotInput planShotForMaid(EntityMaid maid,
											 BilliardsTableBlockEntity table,
											 MaidPingPongDifficulty diff) {
		EightBallRuleEngine rules = table.getRuleEngine();
		double accuracy = accuracyForDifficulty(diff);
		boolean isBreak = rules.phase() == MatchPhase.BREAK_READY;
		ShotInput solved = BilliardsAiSolver.solveShot(
				table.getDimensions(),
				rules.balls(),
				rules.groupOf(EightBallRuleEngine.PlayerSeat.PLAYER_TWO),
				isBreak,
				accuracy);

		double maxNoiseDeg = yawNoiseDegForDifficulty(diff);
		double noiseRad = Math.toRadians((maid.getRandom().nextDouble() * 2.0 - 1.0) * maxNoiseDeg);
		double finalYaw = BilliardsStanceLogic.wrapRadians(solved.yaw() + noiseRad);

		BallState cue = rules.findBall(BallId.CUE_BALL);
		double reachNeededMeters = 0.8;
		if (cue != null && !cue.isPocketed()) {
			Vec3d stand = computeStandPosition(table, finalYaw);
			Vec3d cueWorld = BilliardsTableCoords.localToWorld(
					table.getPos(), table.getFacing(), cue.x(), cue.z());
			reachNeededMeters = Math.hypot(stand.x - cueWorld.x, stand.z - cueWorld.z)
					/ BilliardsTableCoords.RENDER_SCALE;
		}
		boolean useRest = BilliardsCueItem.isUsingRestCue(maid) || reachNeededMeters > 1.85;
		return new ShotInput(finalYaw, solved.power(), solved.tipX(), solved.tipY(), useRest);
	}

	private static Vec3d computeStandPosition(BilliardsTableBlockEntity table, double localYaw) {
		BallState cue = table.getRuleEngine().findBall(BallId.CUE_BALL);
		double cx = cue != null ? cue.x() : -0.635;
		double cz = cue != null ? cue.z() : 0.0;
		double ux = Math.cos(localYaw);
		double uz = Math.sin(localYaw);

		TableDimensions dims = table.getDimensions();
		double sx = dims.halfLength() + 0.48;
		double sz = dims.halfWidth() + 0.50;

		double tx = Math.abs(ux) > 1.0e-4 ? (ux > 0.0 ? (cx + sx) / ux : (sx - cx) / (-ux)) : 10.0;
		double tz = Math.abs(uz) > 1.0e-4 ? (uz > 0.0 ? (cz + sz) / uz : (sz - cz) / (-uz)) : 10.0;
		double tExit = Math.max(0.55, Math.min(2.6, Math.min(tx, tz)));

		double lx = cx - ux * tExit;
		double lz = cz - uz * tExit;
		Vec3d worldPt = BilliardsTableCoords.localToWorld(table.getPos(), table.getFacing(), lx, lz);
		return new Vec3d(worldPt.x, table.getPos().getY(), worldPt.z);
	}

	private static void faceShotDirection(EntityMaid maid, BilliardsTableBlockEntity table, double localYaw) {
		float mcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
		maid.setYaw(mcYaw);
		maid.setHeadYaw(mcYaw);
		maid.bodyYaw = mcYaw;
		maid.getBrain().forget(MemoryModuleType.LOOK_TARGET);
	}

	private static void faceTableCenter(EntityMaid maid, BilliardsTableBlockEntity table) {
		Vec3d c = Vec3d.ofCenter(table.getPos());
		double dx = c.x - maid.getX();
		double dz = c.z - maid.getZ();
		if (dx * dx + dz * dz > 1.0e-4) {
			float mcYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			maid.setYaw(mcYaw);
			maid.setHeadYaw(mcYaw);
			maid.bodyYaw = mcYaw;
		}
	}

	private void ensureHomeAnchor(ServerWorld world, EntityMaid maid, BlockPos tablePos) {
		if (!maid.isHomeModeEnable() && tablePos != null) {
			maid.setSchedule(MaidSchedule.ALL);
			maid.getSchedulePos().setWorkPos(tablePos);
			maid.getSchedulePos().setIdlePos(tablePos);
			maid.getSchedulePos().setSleepPos(tablePos);
			maid.getSchedulePos().setDimension(world.getRegistryKey().getValue());
			maid.getSchedulePos().setConfigured(true);
			maid.getSchedulePos().setHomeModeEnable(maid, tablePos);
			maid.setHomeModeEnable(true);
		}
	}

	private void releaseCurrentTable(ServerWorld world, EntityMaid maid) {
		if (world != null && this.activeTablePos != null && world.isChunkLoaded(this.activeTablePos)) {
			BlockEntity be = world.getBlockEntity(this.activeTablePos);
			if (be instanceof BilliardsTableBlockEntity) {
				((BilliardsTableBlockEntity) be).releaseMaidSeat(maid.getUuid());
			}
		}
		this.activeTablePos = null;
	}

	private static double accuracyForDifficulty(MaidPingPongDifficulty diff) {
		switch (diff) {
			case EASY:
				return 0.45;
			case NORMAL:
				return 0.68;
			case HARD:
				return 0.84;
			case LUNATIC:
				return 0.94;
			case GODLIKE:
				return 1.00;
			default:
				return 0.68;
		}
	}

	private static double yawNoiseDegForDifficulty(MaidPingPongDifficulty diff) {
		switch (diff) {
			case EASY:
				return 4.0;
			case NORMAL:
				return 2.2;
			case HARD:
				return 1.1;
			case LUNATIC:
				return 0.45;
			case GODLIKE:
				return 0.08;
			default:
				return 2.2;
		}
	}

	private static int aimDurationTicks(MaidPingPongDifficulty diff) {
		switch (diff) {
			case EASY:
				return 26;
			case NORMAL:
				return 22;
			case HARD:
				return 18;
			case LUNATIC:
			case GODLIKE:
				return 14;
			default:
				return 22;
		}
	}
}
