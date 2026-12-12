package io.github.hiroaaaa.ballsports.compat.maid.billiards;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import io.github.hiroaaaa.ballsports.compat.maid.MaidBallSportsTask;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongData;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongExtension;
import io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsDifficulty;
import io.github.hiroaaaa.ballsports.compat.maid.core.MaidMotionController;
import io.github.hiroaaaa.ballsports.compat.maid.core.MotionProfile;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.block.SnookerTablePartBlock;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsAiSolver;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.item.BilliardsCueItem;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsNetwork;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Touhou Little Maid Chinese 8-Ball opponent AI:
 * solves shots via {@link BilliardsAiSolver} scaled by difficulty, pathfinds cleanly around
 * the 5x3 table perimeter (with stall-safe rest-cue fallback), plays locked-origin bridge/stroke
 * animations, and executes authoritative server shots.
 */
public class MaidBilliardsBehavior extends MaidCheckRateTask {

	private static final ThreadPoolExecutor PLANNERS = new ThreadPoolExecutor(
			2, 2, 30L, TimeUnit.SECONDS, new ArrayBlockingQueue<Runnable>(8), task -> {
				Thread thread = new Thread(task, "BallSports billiards planner");
				thread.setDaemon(true);
				return thread;
			});

	static {
		PLANNERS.allowCoreThreadTimeOut(true);
	}

	private static final MotionProfile BILLIARDS_MOTION = new MotionProfile(
			0.78, 0.62,
			1.15, 0.90,
			1.45, 2.85,
			0.72F, 0.50F,
			0.20, 0.16,
			2.8);

	private enum Phase {
		IDLE,
		APPROACHING,
		AIMING
	}

	private final MaidMotionController.MotionState motionState = new MaidMotionController.MotionState();
	private BlockPos activeTablePos;
	private Phase phase = Phase.IDLE;
	private ShotInput plannedShot;
	private final BilliardsMaidStateLogic.Turn turn = new BilliardsMaidStateLogic.Turn();
	private FutureTask<ShotInput> pending;
	private long retryAfter;
	private Vec3d standPos;
	private final List<Vec3d> approachWaypoints = new ArrayList<Vec3d>();
	private int waypointIndex;
	private int aimTicksRemaining;
	private int animSyncCooldown;
	private Vec3d stuckAnchorPos;
	private int stuckTicks;
	private boolean poseBroadcasted;
	private int postStrokeClearTicks;
	private BlockPos lastPoseTablePos;

	public MaidBilliardsBehavior() {
		super(ImmutableMap.of(), 2400, 2400);
		this.setMaxCheckRate(1);
	}

	@Override
	protected boolean shouldRun(ServerWorld world, EntityMaid maid) {
		if (!super.shouldRun(world, maid) || !isValidState(maid)) {
			return false;
		}
		return resolveTargetTableForMaid(world, maid, 14.0) != null;
	}

	@Override
	protected boolean shouldKeepRunning(ServerWorld world, EntityMaid maid, long time) {
		return isValidState(maid) && resolveTargetTableForMaid(world, maid, 15.0) != null;
	}

	@Override
	protected void finishRunning(ServerWorld world, EntityMaid maid, long time) {
		MaidSportsMovement.release(maid);
		clearMaidPose(world, maid);
		releaseCurrentTable(world, maid);
		resetPlan();
	}

	private void cancelPlanning() {
		if (this.pending != null) {
			this.pending.cancel(true);
			PLANNERS.remove(this.pending);
			this.pending = null;
		}
	}

	private void resetPlan() {
		cancelPlanning();
		this.retryAfter = 0;
		this.animSyncCooldown = 0;
		this.phase = Phase.IDLE;
		this.plannedShot = null;
		this.standPos = null;
		this.approachWaypoints.clear();
		this.waypointIndex = 0;
		this.aimTicksRemaining = 0;
		this.stuckAnchorPos = null;
		this.stuckTicks = 0;
		this.motionState.reset();
	}

	@Override
	protected void keepRunning(ServerWorld world, EntityMaid maid, long time) {
		if (this.postStrokeClearTicks > 0) {
			this.postStrokeClearTicks--;
			if (this.postStrokeClearTicks == 0) {
				clearMaidPose(world, maid);
			}
		}
		BilliardsTableBlockEntity table = resolveTargetTableForMaid(world, maid, 14.0);
		if (table == null) {
			finishRunning(world, maid, time);
			return;
		}
		if (table.getMatchEngine().phase() == MatchPhase.FINISHED) {
			finishRunning(world, maid, time);
			return;
		}
		if (this.activeTablePos != null && !this.activeTablePos.equals(table.getPos())) {
			releaseCurrentTable(world, maid);
			resetPlan();
		}
		this.activeTablePos = table.getPos();
		boolean canAct = table.canMaidAct(maid.getUuid(), isHumanNearHoldingCue(world, table));
		if (!canAct && !table.isMaidSeated(maid.getUuid())) {
			finishRunning(world, maid, time);
			return;
		}
		MaidSportsMovement.playing(maid);
		guardNoTableJumpOrClimb(world, maid, table);

		if (!canAct) {
			if (table.isRackingInProgress() || this.postStrokeClearTicks <= 0) {
				clearMaidPose(world, maid);
			}
			this.turn.reset();
			resetPlan();
			MaidMotionController.forceBrakeAndStopNav(maid, table.isRackingInProgress());
			faceTableCenter(maid, table);
			return;
		}

		table.claimMaidSeat(maid.getUuid());
		BilliardsMatchEngine match = table.getMatchEngine();
		BilliardsDifficulty diff = effectiveDifficulty(maid, table);
		if (this.turn.update(table.getShotSequence(), diff, time)) {
			clearMaidPose(world, maid);
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			resetPlan();
		}

		boolean force = this.turn.mustShoot(time);
		if (!force && time < this.retryAfter) {
			return;
		}
		if (match.phase() == MatchPhase.BALL_IN_HAND) {
			double[] placement = BilliardsAiSolver.chooseFreeBallPlacementForMode(
					table.getDimensions(), match.balls(), match.legalTargetBalls(), false, match.isFreeBallInD());
			if (placement == null || !table.placeCueBall(placement[0], placement[1])) {
				handleBlockedTurn(table, maid, time, force);
				return;
			}
			resetPlan();
		}

		boolean recover = force || (this.phase != Phase.AIMING && this.turn.needsFallback(time));
		if (recover) {
			// Revalidate the line after a navigation failure. Move only to a clear, supported stance.
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			cancelPlanning();
			Vec3d stand = this.plannedShot == null ? null : standFor(world, maid, table, this.plannedShot);
			if (stand == null || force) {
				this.plannedShot = recoveryShot(world, maid, table);
				stand = this.plannedShot == null ? null : standFor(world, maid, table, this.plannedShot);
			}
			if (stand == null) {
				handleBlockedTurn(table, maid, time, force);
				return;
			}
			maid.refreshPositionAndAngles(stand.x, stand.y, stand.z, maid.getYaw(), maid.getPitch());
			this.standPos = stand;
			this.phase = Phase.AIMING;
			this.aimTicksRemaining = force ? 0 : diff.aimTicks;
			this.animSyncCooldown = 0;
		} else if (this.phase == Phase.IDLE) {
			if (this.pending == null) {
				BilliardsMatchEngine board = BilliardsAiSolver.trialMatch(match);
				boolean rest = BilliardsCueItem.isUsingRestCue(maid);
				double yaw = maid.getRandom().nextDouble() * 2.0 - 1.0;
				double power = maid.getRandom().nextDouble() * 2.0 - 1.0;
				this.pending = new FutureTask<ShotInput>(() -> BilliardsAiSolver.planMaidShot(board, diff, rest, yaw, power));
				try {
					PLANNERS.execute(this.pending);
				} catch (RejectedExecutionException busy) {
					cancelPlanning();
					this.retryAfter = time + 5;
				}
				return;
			}
			if (!this.pending.isDone()) {
				return;
			}
			try {
				this.plannedShot = this.pending.get();
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			} catch (ExecutionException failed) {
				BallSportsMod.LOGGER.warn("Billiards shot planning failed", failed.getCause());
			}
			this.pending = null;
			this.standPos = this.plannedShot == null ? null : standFor(world, maid, table, this.plannedShot);
			if (this.standPos == null) {
				this.plannedShot = recoveryShot(world, maid, table);
				this.standPos = this.plannedShot == null ? null : standFor(world, maid, table, this.plannedShot);
				if (this.standPos == null) {
					handleBlockedTurn(table, maid, time, false);
					return;
				}
			}
			rebuildWaypointQueue(maid, table, this.standPos);
			this.phase = Phase.APPROACHING;
			this.stuckAnchorPos = maid.getPos();
			this.aimTicksRemaining = diff.aimTicks;
		}

		if (this.phase == Phase.APPROACHING) {
			double distToStand = Math.hypot(maid.getX() - this.standPos.x, maid.getZ() - this.standPos.z);
			if (!BilliardsMaidStateLogic.hasReachedStandPosition(distToStand)
					|| !canStrikeFrom(world, maid, table, maid.getPos(), this.plannedShot.yaw(), this.plannedShot.isUsingRestCue())) {
				if (this.stuckAnchorPos == null) {
					this.stuckAnchorPos = maid.getPos();
					this.stuckTicks = 0;
				} else if (Math.hypot(maid.getX() - this.stuckAnchorPos.x, maid.getZ() - this.stuckAnchorPos.z) < 0.08) {
					this.stuckTicks++;
					if (this.stuckTicks >= 12) {
						pushOutwardAndRebuildQueue(world, maid, table);
						this.stuckTicks = 0;
						this.stuckAnchorPos = maid.getPos();
					}
				} else {
					this.stuckAnchorPos = maid.getPos();
					this.stuckTicks = 0;
				}

				Vec3d activeTarget = currentWaypointTarget();
				if (this.waypointIndex < this.approachWaypoints.size() - 1
						&& Math.hypot(maid.getX() - activeTarget.x, maid.getZ() - activeTarget.z)
						<= BilliardsMaidStateLogic.MAID_WAYPOINT_ADVANCE_TOLERANCE_BLOCKS) {
					this.waypointIndex++;
					this.motionState.lastNavTarget = null;
					activeTarget = currentWaypointTarget();
				}
				boolean isIntermediate = this.waypointIndex < this.approachWaypoints.size() - 1;
				double stopTol = isIntermediate ? 0.65 : 0.35;
				MaidMotionController.driveTo(
						maid, activeTarget, 0.77F, false, true, this.motionState, BILLIARDS_MOTION, stopTol);
				return;
			}
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			this.phase = Phase.AIMING;
			this.animSyncCooldown = 0;
		}

		if (this.phase == Phase.AIMING) {
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			double distToStand = this.standPos != null
					? Math.hypot(maid.getX() - this.standPos.x, maid.getZ() - this.standPos.z)
					: 999.0;
			if (distToStand > 0.78 || !canStrikeFrom(world, maid, table, maid.getPos(),
					this.plannedShot.yaw(), this.plannedShot.isUsingRestCue())) {
				clearMaidPose(world, maid);
				rebuildWaypointQueue(maid, table, this.standPos);
				this.phase = Phase.APPROACHING;
				return;
			}

			BallState cue = match.findBall(BallId.CUE_BALL);
			double originX = cue != null ? cue.x() : 0.0;
			double originZ = cue != null ? cue.z() : 0.0;
			double[] maidLocal = BilliardsTableCoords.worldToLocal(
					table.getPos(), table.getFacing(), maid.getX(), maid.getZ());
			double maidAnchorYaw = BilliardsMaidStateLogic.computeMaidAnchorYaw(
					maidLocal[0], maidLocal[1], originX, originZ);
			boolean rest = this.plannedShot.isUsingRestCue();
			double alignedYaw = this.plannedShot.yaw();
			faceShotDirection(maid, table, alignedYaw);

			if (this.animSyncCooldown <= 0) {
				StrokeType aimStroke = rest ? StrokeType.BILLIARDS_AIM_REST : StrokeType.BILLIARDS_AIM;
				ModNetworking.broadcastEntityAnim(
						world, maid, ModNetworking.ENTITY_ANIM_SPORT_BILLIARDS, PlayerHand.FOREHAND, aimStroke,
						(float) this.plannedShot.power(), diff.aimTicks + 1, 0);
				BilliardsNetwork.broadcastPose(
						world, maid.getUuid(), maid.getId(), table.getPos(), true,
						(float) alignedYaw, (float) this.plannedShot.power(),
						rest, false, (float) this.plannedShot.tipX(), (float) this.plannedShot.tipY(),
						true, originX, originZ, (float) maidAnchorYaw, (float) this.plannedShot.elevation(), null);
				this.poseBroadcasted = true;
				this.lastPoseTablePos = table.getPos();
				this.animSyncCooldown = 6;
			} else {
				this.animSyncCooldown--;
			}

			if (this.aimTicksRemaining > 0) {
				this.aimTicksRemaining--;
				return;
			}

			if (!table.submitShot(this.plannedShot, maid)) {
				clearMaidPose(world, maid);
				resetPlan();
				return;
			}
			StrokeType strokeType = rest ? StrokeType.BILLIARDS_STROKE_REST : StrokeType.BILLIARDS_STROKE;
			ModNetworking.broadcastEntityAnim(
					world, maid, ModNetworking.ENTITY_ANIM_SPORT_BILLIARDS, PlayerHand.FOREHAND, strokeType,
					(float) this.plannedShot.power(), 11, 0);
			BilliardsNetwork.broadcastPose(
					world, maid.getUuid(), maid.getId(), table.getPos(), false,
					(float) alignedYaw, (float) this.plannedShot.power(),
					rest, true, (float) this.plannedShot.tipX(), (float) this.plannedShot.tipY(),
					true, originX, originZ, (float) maidAnchorYaw, (float) this.plannedShot.elevation(), null);
			this.poseBroadcasted = true;
			this.lastPoseTablePos = table.getPos();
			this.postStrokeClearTicks = 12;
			maid.swingHand(Hand.MAIN_HAND, true);
			resetPlan();
		}
	}

	private void clearMaidPose(ServerWorld world, EntityMaid maid) {
		if (!this.poseBroadcasted || world == null || maid == null) {
			return;
		}
		BlockPos pos = this.lastPoseTablePos != null ? this.lastPoseTablePos : this.activeTablePos;
		if (pos != null) {
			BilliardsNetwork.broadcastPose(
					world, maid.getUuid(), maid.getId(), pos, false,
					0.0F, 0.5F, false, false, 0.0F, 0.0F, false, 0.0, 0.0, 0.0F, null);
		}
		this.poseBroadcasted = false;
		this.postStrokeClearTicks = 0;
		this.lastPoseTablePos = null;
	}

	public static BilliardsTableBlockEntity resolveTargetTableForMaid(ServerWorld world,
																	   EntityMaid maid,
																	   double unboundRadius) {
		if (world == null || maid == null) {
			return null;
		}
		BilliardsTableBlockEntity bound = BilliardsTableBlockEntity.findBoundTable(world, maid.getUuid());
		if (bound != null) {
			double dSq = Vec3d.ofCenter(bound.getPos()).squaredDistanceTo(maid.getPos());
			return !bound.isPractice() && dSq <= 24.0 * 24.0 ? bound : null;
		}
		BilliardsTableBlockEntity nearby = BilliardsTableCoords.findNearestTable(world, maid.getPos(), unboundRadius);
		return nearby != null && !nearby.isPractice() ? nearby : null;
	}

	private static boolean isHumanNearHoldingCue(ServerWorld world, BilliardsTableBlockEntity table) {
		if (world == null || table == null) {
			return false;
		}
		if (table.isWithinHumanRackGrace(world.getTime())) {
			return true;
		}
		BlockPos tablePos = table.getPos();
		double rangeSq = table.getDimensions().isSnooker() ? (7.0 * 7.0) : (5.5 * 5.5);
		for (ServerPlayerEntity p : world.getPlayers()) {
			if (p.squaredDistanceTo(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) <= rangeSq) {
				if (BilliardsCueItem.isHoldingCue(p)) {
					return true;
				}
			}
		}
		return false;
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

	public static BilliardsDifficulty effectiveDifficulty(EntityMaid maid, BilliardsTableBlockEntity table) {
		MaidPingPongData preferences = maid.getOrCreateData(MaidPingPongExtension.PINGPONG_DATA, MaidPingPongData.DEFAULT);
		return BilliardsDifficulty.resolve(table == null || table.isPractice() ? -1 : table.getMaidDifficulty(),
				preferences.isDifficultyConfigured() ? preferences.difficulty().id : -1,
				BallSportsMatchConfig.getBilliardsMaidDifficulty());
	}

	private void handleBlockedTurn(BilliardsTableBlockEntity table, EntityMaid maid, long time, boolean force) {
		this.retryAfter = time + 10;
		if (force) {
			table.expireBlockedMaidTurn(maid.getUuid());
		}
	}

	private static Vec3d localBlocksToWorldFloor(BilliardsTableBlockEntity table, double localBlockX, double localBlockZ) {
		Vec3d pt = BilliardsTableCoords.localToWorld(
				table.getPos(),
				table.getFacing(),
				localBlockX / BilliardsTableCoords.RENDER_SCALE,
				localBlockZ / BilliardsTableCoords.RENDER_SCALE);
		return new Vec3d(pt.x, table.getPos().getY(), pt.z);
	}

	private static ShotInput recoveryShot(ServerWorld world, EntityMaid maid, BilliardsTableBlockEntity table) {
		return BilliardsAiSolver.recoveryShot(table.getMatchEngine(),
				yaw -> findStand(world, maid, table, yaw, true) != null);
	}

	private static Vec3d standFor(ServerWorld world, EntityMaid maid, BilliardsTableBlockEntity table, ShotInput shot) {
		return findStand(world, maid, table, shot.yaw(), shot.isUsingRestCue());
	}

	private static boolean canStrikeFrom(ServerWorld world, EntityMaid maid, BilliardsTableBlockEntity table,
										 Vec3d pos, double yaw, boolean rest) {
		BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed() || !isWalkableStandPos(world, pos)
				|| Math.abs(pos.y - table.getPos().getY()) > 0.5
				|| !world.isSpaceEmpty(maid, maid.getBoundingBox().offset(pos.subtract(maid.getPos())))) {
			return false;
		}
		double[] local = BilliardsTableCoords.worldToLocal(table.getPos(), table.getFacing(), pos.x, pos.z);
		double anchor = BilliardsMaidStateLogic.computeMaidAnchorYaw(local[0], local[1], cue.x(), cue.z());
		return Math.hypot(local[0] - cue.x(), local[1] - cue.z()) <= BilliardsStanceLogic.maxCueReachMeters(rest)
				&& BilliardsMaidStateLogic.isMaidAlignedWithShot(yaw, anchor, rest);
	}

	private static Vec3d findStand(ServerWorld world, EntityMaid maid, BilliardsTableBlockEntity table,
								   double localYaw, boolean rest) {
		TableDimensions dims = table.getDimensions();
		BallState cue = table.getMatchEngine().findBall(BallId.CUE_BALL);
		double cx = cue != null ? cue.x() : dims.headStringX();
		double cz = cue != null ? cue.z() : 0.0;
		double halfLenBlocks = dims.footprintHalfLenBlocks();
		double halfWidBlocks = dims.footprintHalfWidBlocks();

		double[] margins = new double[]{
				BilliardsMaidStateLogic.SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS,
				0.78
		};
		double[] yawOffsetsDeg = new double[]{0.0, 8.0, -8.0, 15.0, -15.0, 20.0, -20.0};
		for (int mIdx = 0; mIdx < margins.length; mIdx++) {
			for (int aIdx = 0; aIdx < yawOffsetsDeg.length; aIdx++) {
				double probeYaw = localYaw + Math.toRadians(yawOffsetsDeg[aIdx]);
				double[] localBlocks = BilliardsMaidStateLogic.computeSafeStandLocalBlocks(
						cx, cz, probeYaw, BilliardsTableCoords.RENDER_SCALE,
						halfLenBlocks, halfWidBlocks, margins[mIdx]);
				Vec3d candidate = localBlocksToWorldFloor(table, localBlocks[0], localBlocks[1]);
				if (canStrikeFrom(world, maid, table, candidate, localYaw, rest)) {
					return candidate;
				}
			}
		}
		return canStrikeFrom(world, maid, table, maid.getPos(), localYaw, rest) ? maid.getPos() : null;
	}

	private void rebuildWaypointQueue(EntityMaid maid, BilliardsTableBlockEntity table, Vec3d finalStandPos) {
		this.approachWaypoints.clear();
		this.waypointIndex = 0;
		if (finalStandPos == null) {
			return;
		}
		TableDimensions dims = table.getDimensions();
		double[] curMeters = BilliardsTableCoords.worldToLocal(
				table.getPos(), table.getFacing(), maid.getX(), maid.getZ());
		double[] tgtMeters = BilliardsTableCoords.worldToLocal(
				table.getPos(), table.getFacing(), finalStandPos.x, finalStandPos.z);
		List<double[]> seq = BilliardsMaidStateLogic.computePerimeterWaypointsLocalBlocks(
				curMeters[0] * BilliardsTableCoords.RENDER_SCALE,
				curMeters[1] * BilliardsTableCoords.RENDER_SCALE,
				tgtMeters[0] * BilliardsTableCoords.RENDER_SCALE,
				tgtMeters[1] * BilliardsTableCoords.RENDER_SCALE,
				dims.footprintHalfLenBlocks(),
				dims.footprintHalfWidBlocks(),
				BilliardsMaidStateLogic.SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS);
		for (int i = 0; i < seq.size() - 1; i++) {
			double[] pt = seq.get(i);
			this.approachWaypoints.add(localBlocksToWorldFloor(table, pt[0], pt[1]));
		}
		this.approachWaypoints.add(finalStandPos);
	}

	private Vec3d currentWaypointTarget() {
		if (this.approachWaypoints.isEmpty()) {
			return this.standPos;
		}
		int idx = Math.max(0, Math.min(this.waypointIndex, this.approachWaypoints.size() - 1));
		return this.approachWaypoints.get(idx);
	}

	private void pushOutwardAndRebuildQueue(ServerWorld world, EntityMaid maid, BilliardsTableBlockEntity table) {
		TableDimensions dims = table.getDimensions();
		double halfLenBlocks = dims.footprintHalfLenBlocks();
		double halfWidBlocks = dims.footprintHalfWidBlocks();
		double[] curMeters = BilliardsTableCoords.worldToLocal(
				table.getPos(), table.getFacing(), maid.getX(), maid.getZ());
		double curBx = curMeters[0] * BilliardsTableCoords.RENDER_SCALE;
		double curBz = curMeters[1] * BilliardsTableCoords.RENDER_SCALE;
		if (BilliardsMaidStateLogic.isInsideTableExclusionZone(
				curBx, curBz, halfLenBlocks, halfWidBlocks, BilliardsMaidStateLogic.SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS)) {
			double[] normal = BilliardsMaidStateLogic.computeOutwardPushNormalLocalBlocks(
					curBx, curBz, halfLenBlocks, halfWidBlocks);
			Vec3d pushPos = localBlocksToWorldFloor(table, curBx + normal[0] * 0.45, curBz + normal[1] * 0.45);
			if (isWalkableStandPos(world, pushPos)) {
				maid.refreshPositionAndAngles(pushPos.x, pushPos.y, pushPos.z, maid.getYaw(), maid.getPitch());
			}
		}
		rebuildWaypointQueue(maid, table, this.standPos);
		this.motionState.lastNavTarget = null;
	}

	private static void guardNoTableJumpOrClimb(ServerWorld world, EntityMaid maid, BilliardsTableBlockEntity table) {
		TableDimensions dims = table.getDimensions();
		double halfLenBlocks = dims.footprintHalfLenBlocks();
		double halfWidBlocks = dims.footprintHalfWidBlocks();
		double[] curMeters = BilliardsTableCoords.worldToLocal(
				table.getPos(), table.getFacing(), maid.getX(), maid.getZ());
		double curBx = curMeters[0] * BilliardsTableCoords.RENDER_SCALE;
		double curBz = curMeters[1] * BilliardsTableCoords.RENDER_SCALE;

		BlockPos feetPos = maid.getBlockPos();
		BlockPos belowPos = feetPos.down();
		double lookRad = Math.toRadians(maid.getYaw());
		Vec3d vel = maid.getVelocity();
		double dirX = Math.hypot(vel.x, vel.z) > 0.02 ? vel.x : -Math.sin(lookRad);
		double dirZ = Math.hypot(vel.x, vel.z) > 0.02 ? vel.z : Math.cos(lookRad);
		double dirLen = Math.hypot(dirX, dirZ);
		BlockPos aheadPos = dirLen > 1.0e-4
				? BlockPos.ofFloored(maid.getX() + (dirX / dirLen) * 0.85, maid.getY() + 0.1, maid.getZ() + (dirZ / dirLen) * 0.85)
				: feetPos;

		boolean onTableBlock = isTableBlock(world, feetPos) || isTableBlock(world, belowPos);
		boolean mountedTableZone = BilliardsMaidStateLogic.isInsideTableExclusionZone(
				curBx, curBz, halfLenBlocks, halfWidBlocks, 0.10)
				&& maid.getY() > table.getPos().getY() + 0.35;
		if (onTableBlock || mountedTableZone) {
			double[] safeBlocks = BilliardsMaidStateLogic.projectOutsideTableZone(
					curBx, curBz, halfLenBlocks, halfWidBlocks, BilliardsMaidStateLogic.SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS);
			Vec3d ejectPos = localBlocksToWorldFloor(table, safeBlocks[0], safeBlocks[1]);
			if (!isWalkableStandPos(world, ejectPos)) {
				double[] safeStand = BilliardsMaidStateLogic.computeSafeStandLocalBlocks(
						curMeters[0], curMeters[1], 0.0, BilliardsTableCoords.RENDER_SCALE,
						halfLenBlocks, halfWidBlocks, BilliardsMaidStateLogic.SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS);
				Vec3d alt = localBlocksToWorldFloor(table, safeStand[0], safeStand[1]);
				if (isWalkableStandPos(world, alt)) {
					ejectPos = alt;
				}
			}
			maid.setJumping(false);
			maid.setVelocity(0.0, 0.0, 0.0);
			maid.velocityModified = true;
			maid.refreshPositionAndAngles(ejectPos.x, ejectPos.y, ejectPos.z, maid.getYaw(), maid.getPitch());
			MaidMotionController.forceBrakeAndStopNav(maid, true);
			return;
		}

		boolean nearTableBorder = isTableBlock(world, aheadPos)
				|| isTableBlock(world, aheadPos.up())
				|| BilliardsMaidStateLogic.isInsideTableExclusionZone(
				curBx, curBz, halfLenBlocks, halfWidBlocks, 0.90);
		if (nearTableBorder) {
			maid.setJumping(false);
			if (vel.y > 0.0) {
				maid.setVelocity(vel.x, 0.0, vel.z);
				maid.velocityModified = true;
			}
		}
	}

	private static boolean isTableBlock(ServerWorld world, BlockPos pos) {
		Block blk = world.getBlockState(pos).getBlock();
		return blk instanceof BilliardsTableBlock
				|| blk instanceof BilliardsTablePartBlock
				|| blk instanceof SnookerTablePartBlock;
	}

	private static boolean isWalkableStandPos(ServerWorld world, Vec3d pos) {
		BlockPos footPos = BlockPos.ofFloored(pos.x, pos.y + 0.1, pos.z);
		BlockPos headPos = footPos.up();
		BlockPos floorPos = footPos.down();
		if (isTableBlock(world, footPos) || isTableBlock(world, headPos) || isTableBlock(world, floorPos)) {
			return false;
		}
		BlockState footState = world.getBlockState(footPos);
		BlockState headState = world.getBlockState(headPos);
		BlockState floorState = world.getBlockState(floorPos);
		return footState.getCollisionShape(world, footPos).isEmpty()
				&& headState.getCollisionShape(world, headPos).isEmpty()
				&& !floorState.getCollisionShape(world, floorPos).isEmpty();
	}

	private static void faceShotDirection(EntityMaid maid, BilliardsTableBlockEntity table, double localYaw) {
		float mcYaw = BilliardsTableCoords.localYawToMcYawDeg(table.getFacing(), localYaw);
		maid.setYaw(mcYaw);
		maid.setHeadYaw(mcYaw);
		maid.bodyYaw = mcYaw;
		maid.setPitch(8.0F);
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

	private void releaseCurrentTable(ServerWorld world, EntityMaid maid) {
		if (world != null && this.activeTablePos != null && world.isChunkLoaded(this.activeTablePos)) {
			BlockEntity be = world.getBlockEntity(this.activeTablePos);
			if (be instanceof BilliardsTableBlockEntity) {
				((BilliardsTableBlockEntity) be).releaseMaidSeat(maid.getUuid());
			}
		}
		this.activeTablePos = null;
		this.turn.reset();
	}

}
