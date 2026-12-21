package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsAiSolver;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsDifficulty;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic.Phase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsTablePlay;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.ShotOutcome;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Dedicated Snooker regression tests verifying unobstructed break, multi-phase AI planning,
 * 4-facing D-zone placement consistency, 100+ continuous simulated shots, and 7x5 walk/reach budgets.
 */
class SnookerRegressionTest {
	private static final TableDimensions SNOOKER = TableDimensions.snooker();

	private static double standDistMeters(BallState cue, double yaw) {
		double scale = BilliardsCueGeometry.BLOCKS_PER_METER;
		double[] stand = BilliardsMaidStateLogic.computeSafeStandLocalBlocks(
				cue.x(), cue.z(), yaw, scale,
				SNOOKER.footprintHalfLenBlocks(), SNOOKER.footprintHalfWidBlocks(),
				BilliardsMaidStateLogic.SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS);
		return Math.hypot(stand[0] / scale - cue.x(), stand[1] / scale - cue.z());
	}

	@Test
	void snookerAllPhasesReachableAndNonNullAcrossFourFacingsAndFiveDifficulties() {
		BlockPos center = new BlockPos(12, 64, -8);
		Direction[] facings = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
		for (int f = 0; f < facings.length; f++) {
			Direction facing = facings[f];
			for (int d = 0; d < BilliardsDifficulty.values().length; d++) {
				BilliardsDifficulty diff = BilliardsDifficulty.values()[d];

				// 1. Opening break: cue starts unobstructed in D, AI break hits red cleanly at power 1.0
				BilliardsMatchEngine breakMatch = new BilliardsMatchEngine(
						BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER);
				BallState breakCue = breakMatch.findBall(BallId.CUE_BALL);
				assertTrue(SNOOKER.isInsideSnookerD(breakCue.x(), breakCue.z()));
				assertFalse(BilliardsAiSolver.isSnookerBreakCueBlocked(SNOOKER, breakMatch.balls()),
						"Initial Snooker break cue must have a clean shot path to reds");
				ShotInput breakShot = BilliardsAiSolver.planMaidShot(breakMatch, diff, false, 0.0, 0.0);
				assertNotNull(breakShot, "Break shot must not be null for " + diff);
				assertEquals(1.0, breakShot.power(), 1.0e-6);
				assertTrue(standDistMeters(breakCue, breakShot.yaw()) <= BilliardsStanceLogic.maxCueReachMeters(SNOOKER, true));
				ShotOutcome breakOut = breakMatch.playShot(breakShot);
				assertFalse(breakOut.isFoul(), "Opening break must hit red legally without fouling on " + diff);

				// 2. Red phase on open table + ANY_COLOR phase check
				List<BallState> colorBalls = new ArrayList<BallState>();
				colorBalls.add(new BallState(BallId.CUE_BALL, 0.25, 0.35));
				colorBalls.add(new BallState(BallId.BALL_1, 1.10, -0.35));
				for (int c = 0; c < BallId.SNOOKER_COLOR_ORDER.length; c++) {
					BallId cid = BallId.SNOOKER_COLOR_ORDER[c];
					double[] spot = SNOOKER.snookerSpot(cid);
					colorBalls.add(new BallState(cid, spot[0], spot[1]));
				}
				BilliardsMatchEngine anyColor = new BilliardsMatchEngine(
						BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER,
						colorBalls, PlayerSeat.PLAYER_ONE, BallGroup.OPEN, BallGroup.OPEN,
						MatchPhase.IN_PROGRESS, null, 0, 0, SnookerTargetPhase.ANY_COLOR, 0, 1, 0);
				ShotInput colorShot = BilliardsAiSolver.planMaidShot(anyColor, diff, true, 0.0, 0.0);
				assertNotNull(colorShot, "ANY_COLOR shot must not be null on " + diff);
				assertTrue(standDistMeters(anyColor.findBall(BallId.CUE_BALL), colorShot.yaw())
						<= BilliardsStanceLogic.maxCueReachMeters(SNOOKER, true));

				// 3. Color clearance (Yellow -> Black)
				for (int ci = 0; ci < BallId.SNOOKER_COLOR_ORDER.length; ci++) {
					BallId targetColor = BallId.SNOOKER_COLOR_ORDER[ci];
					List<BallState> clearRack = new ArrayList<BallState>();
					double[] spot = SNOOKER.snookerSpot(targetColor);
					clearRack.add(new BallState(BallId.CUE_BALL, Math.max(-1.60, spot[0] - 0.55), 0.22));
					for (int rem = ci; rem < BallId.SNOOKER_COLOR_ORDER.length; rem++) {
						BallId rId = BallId.SNOOKER_COLOR_ORDER[rem];
						double[] rSpot = SNOOKER.snookerSpot(rId);
						clearRack.add(new BallState(rId, rSpot[0], rSpot[1]));
					}
					BilliardsMatchEngine clearance = new BilliardsMatchEngine(
							BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER,
							clearRack, PlayerSeat.PLAYER_ONE, BallGroup.OPEN, BallGroup.OPEN,
							MatchPhase.IN_PROGRESS, null, 0, 0, SnookerTargetPhase.COLOR_CLEARANCE, ci, 30, 10);
					assertEquals(1, clearance.legalTargetBalls().size());
					assertEquals(targetColor, clearance.legalTargetBalls().get(0).id());
					ShotInput clearShot = BilliardsAiSolver.planMaidShot(clearance, diff, true, 0.0, 0.0);
					assertNotNull(clearShot, "Clearance shot must not be null for " + targetColor);
				}

				// 4. Heavily snookered recovery fallback must still return a reachable non-null strike
				List<BallState> snookeredBalls = new ArrayList<BallState>();
				snookeredBalls.add(new BallState(BallId.CUE_BALL, -1.55, 0.0));
				snookeredBalls.add(new BallState(BallId.SNOOKER_BROWN, -1.25, 0.0));
				snookeredBalls.add(new BallState(BallId.SNOOKER_YELLOW, -1.25, 0.14));
				snookeredBalls.add(new BallState(BallId.SNOOKER_GREEN, -1.25, -0.14));
				snookeredBalls.add(new BallState(BallId.BALL_1, 1.25, 0.0));
				BilliardsMatchEngine snookered = new BilliardsMatchEngine(
						BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER,
						snookeredBalls, PlayerSeat.PLAYER_ONE, BallGroup.OPEN, BallGroup.OPEN,
						MatchPhase.IN_PROGRESS, null, 0, 0, SnookerTargetPhase.RED, 0, 0, 0);
				ShotInput rec = BilliardsAiSolver.recoveryShot(snookered,
						yaw -> standDistMeters(snookered.findBall(BallId.CUE_BALL), yaw)
								<= BilliardsStanceLogic.maxCueReachMeters(SNOOKER, true));
				assertNotNull(rec, "Snookered recoveryShot must never return null");

				// 5. D-zone placement roundtrip across all 4 world facings
				BilliardsMatchEngine ballInHand = new BilliardsMatchEngine(
						BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER,
						snookeredBalls, PlayerSeat.PLAYER_TWO, BallGroup.OPEN, BallGroup.OPEN,
						MatchPhase.BALL_IN_HAND, null, 0, 0, SnookerTargetPhase.RED, 0, 0, 4);
				double[] dSpot = BilliardsAiSolver.chooseFreeBallPlacementForMode(
						SNOOKER, ballInHand.balls(), ballInHand.legalTargetBalls(), false, ballInHand.isFreeBallInD());
				assertNotNull(dSpot);
				Vec3d worldSpot = BilliardsTableCoords.localToWorld(center, facing, dSpot[0], dSpot[1], SNOOKER);
				double[] roundTrip = BilliardsTableCoords.worldToLocal(center, facing, worldSpot.x, worldSpot.z);
				assertTrue(ballInHand.isLegalCueBallPlacement(roundTrip[0], roundTrip[1]),
						"D-zone spot must stay valid after roundtrip for facing " + facing);
				assertTrue(ballInHand.placeCueBall(roundTrip[0], roundTrip[1]));
				assertEquals(MatchPhase.IN_PROGRESS, ballInHand.phase());
			}
		}
	}

	@Test
	void continuousSnookerMatchesCompleteOverHundredShotsWithoutStallOrNull() {
		int totalShots = 0;
		int framesStarted = 0;
		boolean sawColorPhase = false;
		boolean sawFoulRecovery = false;
		boolean sawColorRespot = false;

		BilliardsMatchEngine match = new BilliardsMatchEngine(
				BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER);
		framesStarted++;

		for (int step = 0; step < 160 && totalShots < 120; step++) {
			if (match.phase() == MatchPhase.FINISHED) {
				match = new BilliardsMatchEngine(
						BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER);
				framesStarted++;
			}
			if (match.isSnookerMissDecisionPending()) {
				match.resolveSnookerMissDecision(false);
			}
			if (match.phase() == MatchPhase.BALL_IN_HAND) {
				double[] spot = BilliardsAiSolver.chooseFreeBallPlacementForMode(
						SNOOKER, match.balls(), match.legalTargetBalls(), false, match.isFreeBallInD());
				assertNotNull(spot, "Snooker D placement must always succeed");
				assertTrue(match.placeCueBall(spot[0], spot[1]));
				sawFoulRecovery = true;
			}
			BallState cue = match.findBall(BallId.CUE_BALL);
			assertNotNull(cue);
			BilliardsDifficulty diff = BilliardsDifficulty.values()[step % BilliardsDifficulty.values().length];
			double noise = ((step % 5) - 2) * 0.15;
			ShotInput shot = BilliardsAiSolver.planMaidShot(match, diff, true, noise, noise);
			if (shot == null) {
				shot = BilliardsAiSolver.recoveryShot(match,
						yaw -> standDistMeters(cue, yaw) <= BilliardsStanceLogic.maxCueReachMeters(SNOOKER, true));
			}
			assertNotNull(shot, "Snooker shot must never be null at step " + step + " phase=" + match.snookerTargetPhase());
			assertTrue(standDistMeters(cue, shot.yaw()) <= BilliardsStanceLogic.maxCueReachMeters(SNOOKER, true));

			if (match.snookerTargetPhase() == SnookerTargetPhase.ANY_COLOR) {
				sawColorPhase = true;
			}
			ShotOutcome outcome = match.playShot(shot);
			totalShots++;
			if (!match.lastRespottedBalls().isEmpty()) {
				sawColorRespot = true;
			}
			if (outcome.isFoul()) {
				sawFoulRecovery = true;
			}
		}

		assertTrue(totalShots >= 120, "Must simulate at least 120 Snooker shots cleanly, ran " + totalShots);
		assertTrue(framesStarted >= 1);
		assertTrue(sawColorPhase || sawFoulRecovery || sawColorRespot);
	}

	@Test
	void snookerLargeTableReachAndDiagonalWalkBudgetNeverPrematurelyTimesOut() {
		// 1. Verify Snooker rest-cue reach covers every (cueX, cueZ, yaw) stand on the 7x5 bed
		double maxReach = BilliardsStanceLogic.maxCueReachMeters(SNOOKER, true);
		assertEquals(5.45, maxReach, 1.0e-6);
		double maxObserved = 0.0;
		for (int ix = 0; ix <= 8; ix++) {
			double cx = -1.72 + (3.44 * ix) / 8.0;
			for (int iz = 0; iz <= 6; iz++) {
				double cz = -0.82 + (1.64 * iz) / 6.0;
				BallState cue = new BallState(BallId.CUE_BALL, cx, cz);
				for (int ia = 0; ia < 16; ia++) {
					double yaw = -Math.PI + ia * (2.0 * Math.PI / 16.0);
					double dist = standDistMeters(cue, yaw);
					if (dist > maxObserved) {
						maxObserved = dist;
					}
					assertTrue(dist <= maxReach,
							"Snooker rest reach " + maxReach + " must exceed stand distance " + dist
									+ " at (" + cx + "," + cz + "), yaw=" + yaw);
				}
			}
		}
		assertTrue(maxObserved > BilliardsStanceLogic.BASE_REACH_METERS,
				"Max stand distance on Snooker (" + maxObserved + "m) proves Snooker needs > 2.05m reach");

		// 2. Worst-case diagonal perimeter walk + full Stroke sequence fits within Snooker turn & watchdog limits
		double halfL = SNOOKER.footprintHalfLenBlocks();
		double halfW = SNOOKER.footprintHalfWidBlocks();
		List<double[]> waypoints = BilliardsMaidStateLogic.computePerimeterWaypointsLocalBlocks(
				-(halfL + 0.90), -(halfW + 0.90),
				halfL + 0.90, halfW + 0.90,
				halfL, halfW, BilliardsMaidStateLogic.SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS);
		assertFalse(waypoints.isEmpty());
		double prevX = -(halfL + 0.90);
		double prevZ = -(halfW + 0.90);
		double totalBlocks = 0.0;
		for (int i = 0; i < waypoints.size(); i++) {
			double[] pt = waypoints.get(i);
			assertFalse(BilliardsMaidStateLogic.segmentIntersectsTableObstacle(
					prevX, prevZ, pt[0], pt[1], halfL, halfW, 0.55));
			assertTrue(Math.hypot(pt[0], pt[1]) < 15.0, "Waypoints must remain inside 15-block behavior range");
			totalBlocks += Math.hypot(pt[0] - prevX, pt[1] - prevZ);
			prevX = pt[0];
			prevZ = pt[1];
		}

		BilliardsMaidStateLogic.Turn turn = new BilliardsMaidStateLogic.Turn();
		long now = 1000L;
		turn.update(1, BilliardsDifficulty.NORMAL, now);
		int walkTicks = (int) Math.ceil(totalBlocks / 0.14);
		for (int t = 1; t <= walkTicks; t++) {
			if (t % 5 == 0) {
				turn.progress(now + t);
			}
			assertFalse(turn.blocked(now + t), "Snooker diagonal walk must not hit 160-tick no-progress timeout");
		}
		now += walkTicks;

		BilliardsMaidStateLogic.Stroke stroke = new BilliardsMaidStateLogic.Stroke();
		stroke.walk();
		int strokeTicks = 0;
		while (stroke.phase() != Phase.IDLE) {
			stroke.advance(true, true);
			strokeTicks++;
			now++;
			if (BilliardsMaidStateLogic.isActiveStrokePhase(stroke.phase())) {
				turn.progress(now);
			}
			assertFalse(turn.blocked(now));
		}
		long maxClockTicks = BilliardsTablePlay.turnDurationTicks(30, true, BilliardsMaidStateLogic.MAX_TURN_TICKS);
		assertTrue(walkTicks + strokeTicks < maxClockTicks,
				"Diagonal walk (" + walkTicks + ") + stroke (" + strokeTicks + ") must fit inside " + maxClockTicks);
	}
}
