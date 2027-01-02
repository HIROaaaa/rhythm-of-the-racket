package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.core.match.BilliardsSeries;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsAiSolver;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsDifficulty;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BilliardsAiAndSeriesTest {
	private static final TableDimensions DIMS = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;

	@Test
	void difficultyPriorityAndExecutionErrorsAreDistinctAtEveryTier() {
		assertEquals(BilliardsDifficulty.EASY, BilliardsDifficulty.resolve(0, 4, 2));
		assertEquals(BilliardsDifficulty.HARD, BilliardsDifficulty.resolve(-1, 2, 4));
		assertEquals(BilliardsDifficulty.NORMAL, BilliardsDifficulty.resolve(-1, 1, 4));
		assertEquals(BilliardsDifficulty.EXTREME, BilliardsDifficulty.resolve(-1, -1, 4));
		assertEquals(5, BilliardsDifficulty.values().length);
		int global = 0;
		int table = -1;
		for (int id = 0; id < 5; id++) {
			table = BilliardsMaidStateLogic.nextTableDifficulty(table);
			assertEquals(id, global);
			assertEquals(id, table);
			assertEquals(id, BilliardsDifficulty.resolve(table, 0, 0).id);
			assertEquals(id, BilliardsDifficulty.resolve(-1, id, 0).id);
			assertEquals(id, BilliardsDifficulty.resolve(-1, -1, global).id);
			global = BilliardsMaidStateLogic.nextMaidDifficulty(global);
		}
		assertEquals(0, global);
		assertEquals(-1, BilliardsMaidStateLogic.nextTableDifficulty(table));
		List<BallState> balls = layout(new double[][]{{0.0, 0.29}, {0.0, -0.24}, {0.49, 0.28}, {0.93, -0.20}});
		ShotInput line = ShotInput.standard(-Math.PI / 2.0, 0.5, 0.0, 0.0);
		double previousYaw = Double.POSITIVE_INFINITY;
		double previousPower = Double.POSITIVE_INFINITY;
		for (BilliardsDifficulty difficulty : BilliardsDifficulty.values()) {
			ShotInput shot = BilliardsAiSolver.applyExecutionError(DIMS, balls, line, difficulty, 1.0, 1.0);
			double yawError = Math.abs(shot.yaw() - line.yaw());
			double powerError = Math.abs(shot.power() - line.power());
			assertTrue(yawError > 0 && yawError < previousYaw);
			assertTrue(powerError > 0 && powerError < previousPower);
			previousYaw = yawError;
			previousPower = powerError;
		}
		assertTrue(previousYaw < Math.toRadians(0.025));
	}

	@Test
	void executionErrorCannotBeUndoneByLookingAheadToTheResult() {
		List<BallState> balls = java.util.Arrays.asList(
				new BallState(BallId.CUE_BALL, 0, 0.20), new BallState(BallId.BALL_1, 0, -0.25));
		ShotInput plan = ShotInput.standard(-1.54660463, 0.22, 0, 0);
		ShotInput actual = BilliardsAiSolver.applyExecutionError(DIMS, balls, plan, BilliardsDifficulty.EXTREME, 1, 0);
		assertTrue(actual.yaw() > plan.yaw(), "A thin cut can miss even at the highest difficulty");
		assertEquals(plan.power(), actual.power());
		assertEquals(0.20, balls.get(0).z());
		assertFalse(balls.get(1).isPocketed());
	}

	@Test
	void consecutiveTurnsAndLiveReplansCannotExtendWatchdog() {
		BilliardsMaidStateLogic.Turn turn = new BilliardsMaidStateLogic.Turn();
		for (int sequence = 0; sequence < 5; sequence++) {
			long start = sequence * 200L;
			assertTrue(turn.update(sequence, BilliardsDifficulty.EASY, start));
			assertFalse(turn.update(sequence, BilliardsDifficulty.EASY, start + 1));
			assertFalse(turn.needsFallback(start + 1));
			assertTrue(turn.needsFallback(start + 65));
			assertTrue(turn.update(sequence, BilliardsDifficulty.EXTREME, start + 90));
			assertFalse(turn.blocked(start + 159));
			assertTrue(turn.blocked(start + 160));
		}
	}

	@Test
	void stationarySideSpinDoesNotDelayTheNextStroke() {
		BallState cue = new BallState(BallId.CUE_BALL, 0, 0);
		cue.setVelocity(0.004, 0.001);
		cue.setSpinSide(60);
		BilliardsPhysics.step(Collections.singletonList(cue), DIMS, BilliardsPhysics.TABLE_TICK_SECONDS);
		assertTrue(BilliardsPhysics.isTableAtRest(Collections.singletonList(cue), DIMS));
		assertEquals(0, cue.speed());
		assertEquals(0, cue.spinSide());
	}

	@Test
	void crowdedBaulkDStillLeavesALegalPlacement() {
		TableDimensions dims = TableDimensions.snooker();
		List<BallState> balls = new ArrayList<BallState>();
		balls.add(new BallState(BallId.CUE_BALL, 0, 0));
		balls.get(0).markPocketed(0);
		double[][] blockers = {{-0.080, 0}, {-0.055, -0.095}, {-0.055, 0.080}, {-0.205, -0.110},
				{-0.205, 0.110}, {-0.080, -0.205}, {-0.080, 0.205}, {-0.145, -0.005},
				{-0.110, -0.255}, {-0.110, 0.250}, {-0.210, 0}};
		for (double[] point : blockers) {
			balls.add(new BallState(BallId.byNumber(balls.size()), dims.headStringX() + point[0], point[1]));
		}
		SnookerRuleEngine game = new SnookerRuleEngine(dims, balls, PlayerSeat.PLAYER_ONE,
				EightBallRuleEngine.MatchPhase.BALL_IN_HAND, SnookerRuleEngine.SnookerTargetPhase.RED, 0, 0, 0);
		double[] spot = BilliardsAiSolver.chooseFreeBallPlacementForMode(
				dims, game.balls(), game.legalTargetBalls(), false, true);
		assertTrue(game.placeCueBall(spot[0], spot[1]));
		assertEquals(EightBallRuleEngine.MatchPhase.IN_PROGRESS, game.phase());
	}

	@Test
	void positionPlayLeavesAnOpenSecondShotAndPreservesChosenSpin() {
		for (BilliardsDifficulty level : Arrays.asList(BilliardsDifficulty.byId(3), BilliardsDifficulty.byId(4))) {
			List<BallState> balls = layout(new double[][]{{0, 0.20}, {0, -0.25}, {0.20, 0.25}, {0.70, 0.29}});
			ShotInput plan = BilliardsAiSolver.planShot(DIMS, balls, Collections.singletonList(balls.get(1)),
					BilliardsGameMode.NINE_BALL, false, level, false, yaw -> true);
			assertTrue(Math.hypot(plan.tipX(), plan.tipY()) > 0.1);
			assertTrue(plan.power() > 0.1 && plan.power() < 0.8);
			ShotInput actual = BilliardsAiSolver.applyExecutionError(DIMS, balls, plan, level, 0, 0);
			assertEquals(plan.tipX(), actual.tipX());
			assertEquals(plan.tipY(), actual.tipY());
			assertEquals(plan.elevation(), actual.elevation());
			assertEquals(plan.power(), actual.power());
			assertTrue(BilliardsPhysics.simulateShot(balls, DIMS, actual).pocketedOrder().contains(BallId.BALL_1));
			ShotInput next = BilliardsAiSolver.planShot(DIMS, balls, Collections.singletonList(balls.get(2)),
					BilliardsGameMode.NINE_BALL, false, level, false, yaw -> true);
			BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(balls, DIMS, next);
			assertEquals(BallId.BALL_2, trace.firstHitBall());
			assertTrue(trace.pocketedOrder().contains(BallId.BALL_2));
			assertFalse(balls.get(0).isPocketed());
		}
	}

	@Test
	void coveredPocketLinesProduceALegalSoftRailSafety() {
		List<BallState> balls = layout(new double[][]{{-0.42, 0.43}, {0.41, 0.43}, {0.48, 0.43}, {1.10, -0.08}});
		ShotInput shot = BilliardsAiSolver.planShot(DIMS, balls, Collections.singletonList(balls.get(1)),
				BilliardsGameMode.NINE_BALL, false, BilliardsDifficulty.EXTREME, false, yaw -> true);
		assertTrue(shot.power() <= 0.34);
		BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(balls, DIMS, shot);
		assertEquals(BallId.BALL_1, trace.firstHitBall());
		assertTrue(trace.anyRailAfterFirstContact());
		assertTrue(trace.pocketedOrder().isEmpty());
		assertTrue(trace.offTable().isEmpty());
		assertTrue(DIMS.halfWidth() - Math.abs(balls.get(0).z()) < 0.07);
	}

	@Test
	void workerSnapshotIsDetachedAndPlaysEnglishOnBothSides() {
		for (int sign : new int[]{-1, 1}) {
			List<BallState> balls = layout(new double[][]{{0.65, sign * 0.28}, {-0.66, sign * -0.32},
					{-0.37, sign * -0.41}, {-0.22, sign * 0.40}});
			BilliardsMatchEngine game = new BilliardsMatchEngine(BilliardsGameMode.NINE_BALL,
					BilliardsMatchFormat.SINGLES, DIMS, balls, PlayerSeat.PLAYER_ONE,
					EightBallRuleEngine.BallGroup.OPEN, EightBallRuleEngine.BallGroup.OPEN,
					EightBallRuleEngine.MatchPhase.IN_PROGRESS, null, 0, 0,
					SnookerRuleEngine.SnookerTargetPhase.RED, 0, 0, 0);
			BilliardsMatchEngine snapshot = BilliardsAiSolver.trialMatch(game);
			ShotInput shot = BilliardsAiSolver.planMaidShot(snapshot, BilliardsDifficulty.EXTREME, false, 0, 0);
			assertTrue(sign * shot.tipX() < -0.1);
			assertTrue(snapshot.playShot(shot).turnContinues());
			assertEquals(BallId.BALL_2, snapshot.legalTargetBalls().get(0).id());
			assertEquals(BallId.BALL_1, game.legalTargetBalls().get(0).id());
			assertEquals(0.65, game.findBall(BallId.CUE_BALL).x());
			assertFalse(game.playShot(BilliardsAiSolver.recoveryShot(game, yaw -> true)).isFoul());
		}
	}

	@Test
	void singletonSnookerClearanceUsesTheSuppliedColor() {
		TableDimensions dims = TableDimensions.snooker();
		List<BallState> balls = Arrays.asList(new BallState(BallId.CUE_BALL, 0.0, 0.30),
				new BallState(BallId.SNOOKER_BLUE, 0.0, -0.42), new BallState(BallId.SNOOKER_PINK, 0.53, 0.48));
		ShotInput shot = BilliardsAiSolver.planShot(dims, balls, Collections.singletonList(balls.get(1)),
				BilliardsGameMode.SNOOKER, false, BilliardsDifficulty.EXTREME, false, yaw -> true);
		assertTrue(BilliardsPhysics.simulateShot(balls, dims, shot).pocketedOrder().contains(BallId.SNOOKER_BLUE));
	}

	@Test
	void extremeRunsOutOpenNineBallFinishesWithContinuousCuePositions() {
		List<BallState> first = layout(new double[][]{{0.0, 0.20}, {0.0, -0.25}, {0.20, 0.25}, {0.70, 0.29}});
		List<BallState> second = layout(new double[][]{{0.0, 0.29}, {0.0, -0.24}, {0.82, -0.37}, {-0.78, 0.34}});
		for (List<BallState> balls : Arrays.asList(first, second)) {
			for (int i = 1; i < balls.size(); i++) {
				BallState next = balls.get(i);
				ShotInput shot = BilliardsAiSolver.planShot(DIMS, balls, Collections.singletonList(next),
						BilliardsGameMode.NINE_BALL, false, BilliardsDifficulty.EXTREME, false, yaw -> true);
				ShotInput actual = BilliardsAiSolver.applyExecutionError(DIMS, balls, shot, BilliardsDifficulty.EXTREME,
						i % 2 == 0 ? 0.6 : -0.6, 0.4);
				BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(balls, DIMS, actual);
				assertEquals(next.id(), trace.firstHitBall());
				assertTrue(trace.pocketedOrder().contains(next.id()), next.id().name());
				assertFalse(balls.get(0).isPocketed());
			}
		}
	}

	@Test
	void breakUsesFullPowerAndOnlyOrdinaryCollisionAndPocketResults() {
		boolean dryBreak = false;
		double[][] spots = {{-0.90, -0.45}, {-0.99, -0.465}, {DIMS.headStringX(), 0.0}, {DIMS.headStringX(), 0.32}};
		for (double[] spot : spots) {
			List<BallState> rack = new ArrayList<BallState>();
			for (BallState ball : new EightBallRuleEngine(DIMS).balls()) {
				rack.add(ball.copy());
			}
			rack.get(0).placeOnTable(spot[0], spot[1]);
			ShotInput plan = BilliardsAiSolver.planShot(DIMS, rack, rack, BilliardsGameMode.EIGHT_BALL, true,
					BilliardsDifficulty.EASY, false, yaw -> true);
			assertEquals(1.0, plan.power());
			assertTrue(BilliardsPhysics.shotSpeed(plan.effectivePower()) >= 10.4);
			List<BallState> ordinary = new ArrayList<BallState>();
			for (BallState ball : rack) {
				assertFalse(ball.isPocketed());
				ordinary.add(ball.copy());
			}
			ShotInput manual = new ShotInput(plan.yaw(), plan.power(), plan.tipX(), plan.tipY(), false, plan.elevation());
			BilliardsPhysics.ShotTrace aiTrace = BilliardsPhysics.simulateShot(rack, DIMS, plan);
			BilliardsPhysics.ShotTrace manualTrace = BilliardsPhysics.simulateShot(ordinary, DIMS, manual);
			assertTrue(aiTrace.totalBallCollisions() > 12);
			assertEquals(manualTrace.pocketedOrder(), aiTrace.pocketedOrder());
			assertEquals(manualTrace.firstHitBall(), aiTrace.firstHitBall());
			dryBreak |= aiTrace.pocketedOrder().isEmpty();
			int dispersed = 0;
			for (BallState ball : rack) {
				if (ball.id().isObjectBall() && !ball.isPocketed() && Math.abs(ball.z()) > 0.18) {
					dispersed++;
				}
			}
			assertTrue(dispersed > 2);
		}
		assertTrue(dryBreak, "A solid hit on the rack does not guarantee a pot");
	}

	@Test
	void billiardsSeriesScoresRacksAndRejectsNoRules() {
		assertTrue(BilliardsSeries.acceptsMode(0));
		assertTrue(BilliardsSeries.acceptsMode(1));
		assertFalse(BilliardsSeries.acceptsMode(2));
		assertFalse(BilliardsSeries.acceptsMode(-1));
		assertEquals(3, BilliardsSeries.Rule.values().length);
		assertNull(BilliardsSeries.Rule.byId(3));
		assertNull(BilliardsSeries.Rule.byId(-1));

		assertTrue(BilliardsSeries.awardRack(0, 0, 1, 0, 1, false).finished);
		BilliardsSeries.Result first = BilliardsSeries.awardRack(0, 0, 7, 0, 0, false);
		assertEquals(1, first.a);
		assertEquals(0, first.b);
		assertEquals(1, first.nextBreaker);
		assertFalse(first.finished);
		BilliardsSeries.Result second = BilliardsSeries.awardRack(first.a, first.b, 7, first.nextBreaker, 0, false);
		assertEquals(0, second.nextBreaker);
		BilliardsSeries.Result deciding = BilliardsSeries.awardRack(3, 3, 7, 0, 1, true);
		assertEquals(1, deciding.nextBreaker);
		assertEquals(4, deciding.b);
		assertTrue(deciding.finished);
		assertThrows(IllegalArgumentException.class, () -> BilliardsSeries.awardRack(3, 4, 7, 1, 1, true));
	}

	@Test
	void aChosenBreakerStartsTheRackInSinglesOrDoublesAcrossRulesets() {
		assertEquals(0, BilliardsSeries.firstBreakingSeat(new boolean[]{true, true}, false));
		assertEquals(1, BilliardsSeries.firstBreakingSeat(new boolean[]{true, false}, false));
		assertEquals(2, BilliardsSeries.firstBreakingSeat(new boolean[]{true, true, false, true}, true));
		for (BilliardsGameMode mode : BilliardsGameMode.values()) {
			TableDimensions dims = mode == BilliardsGameMode.SNOOKER ? TableDimensions.snooker() : DIMS;
			BilliardsMatchEngine singles = BilliardsMatchEngine.rackFor(mode, BilliardsMatchFormat.SINGLES, dims, 1);
			assertEquals(PlayerSeat.PLAYER_TWO, singles.currentTeam());
			assertEquals(1, singles.currentSeatIndex());
			BilliardsMatchEngine doubles = BilliardsMatchEngine.rackFor(mode, BilliardsMatchFormat.DOUBLES, dims, 2);
			assertEquals(PlayerSeat.PLAYER_ONE, doubles.currentTeam());
			assertEquals(2, doubles.currentSeatIndex());
		}
	}

	private static List<BallState> layout(double[][] points) {
		BallId[] ids = {BallId.CUE_BALL, BallId.BALL_1, BallId.BALL_2, BallId.BALL_9};
		List<BallState> balls = new ArrayList<BallState>();
		for (int i = 0; i < ids.length; i++) {
			balls.add(new BallState(ids[i], points[i][0], points[i][1]));
		}
		return balls;
	}
}
