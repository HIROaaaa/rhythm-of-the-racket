package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsAiSolver;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsApproach;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsApproach.Action;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsDifficulty;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BilliardsMaidPathingTest {
	@Test
	void workerHonorsRejectedDirectionsAndCurrentStanceWithoutChangingTheLiveBoard() {
		BilliardsMatchEngine game = new BilliardsMatchEngine(BilliardsGameMode.EIGHT_BALL, BilliardsMatchFormat.SINGLES, null);
		assertEquals(BilliardsApproach.standSector(-Math.PI), BilliardsApproach.standSector(Math.PI));
		assertTrue(game.expireTurn());
		assertTrue(game.placeCueBall(-0.75, 0.0));
		BilliardsMatchEngine copy = BilliardsAiSolver.trialMatch(game);
		ShotInput first = BilliardsAiSolver.planMaidRecovery(copy, 0L, Double.NaN);
		assertNotNull(first);
		long blocked = BilliardsApproach.standSector(first.yaw());
		ShotInput alternate = BilliardsAiSolver.planMaidRecovery(copy, blocked, Double.NaN);
		assertNotNull(alternate);
		assertNotEquals(blocked, BilliardsApproach.standSector(alternate.yaw()));
		double anchor = first.yaw() + Math.PI / 2;
		ShotInput inPlace = BilliardsAiSolver.planMaidRecovery(copy, 0L, anchor);
		assertNotNull(inPlace);
		assertTrue(BilliardsMaidStateLogic.isMaidAlignedWithShot(inPlace.yaw(), anchor, true));
		assertNotSame(game.findBall(BallId.CUE_BALL), copy.findBall(BallId.CUE_BALL));
		assertEquals(-0.75, game.findBall(BallId.CUE_BALL).x());
		assertEquals(MatchPhase.IN_PROGRESS, game.phase());
	}

	@Test
	void breakCannotBypassARejectedStand() {
		for (BilliardsGameMode mode : new BilliardsGameMode[]{BilliardsGameMode.EIGHT_BALL, BilliardsGameMode.NINE_BALL, BilliardsGameMode.SNOOKER}) {
			BilliardsMatchEngine game = new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, null);
			assertNull(BilliardsAiSolver.recoveryShot(game, yaw -> false), mode.name());
		}
	}

	@Test
	void cancelledEscapeSearchMustStopBeforeProbingAnyMoreStands() {
		BilliardsMatchEngine game = new BilliardsMatchEngine(BilliardsGameMode.EIGHT_BALL, BilliardsMatchFormat.SINGLES, null);
		assertTrue(game.expireTurn());
		assertTrue(game.placeCueBall(-0.75, 0.0));
		Thread.currentThread().interrupt();
		try {
			assertNull(BilliardsAiSolver.recoveryShot(game, yaw -> fail("Search was cancelled")));
		} finally {
			Thread.interrupted();
		}
	}

	@Test
	void shortestClearSideOrOppositeDetour() {
		for (int side : new int[]{1, -1}) {
			for (boolean blocked : new boolean[]{false, true}) {
				double x = 2 * side, z = -2.35;
				List<double[]> path = BilliardsMaidStateLogic.route(x, z, -side, 2.35,
						2.5, 1.5, 0.9, p -> !blocked || p[0] * side < 0);
				assertEquals(3, path.size());
				assertEquals(blocked ? -side : side, Math.signum(path.get(0)[0]));
				for (double[] p : path) {
					assertFalse(BilliardsMaidStateLogic.segmentIntersectsTableObstacle(x, z, p[0], p[1], 0.55));
					x = p[0];
					z = p[1];
				}
			}
		}
		assertTrue(BilliardsMaidStateLogic.route(0, -2.35, 0, 2.35, 2.5, 1.5, 0.9, p -> false).isEmpty());
	}

	@Test
	void blockedIdealChoosesClosestSupportedSample() {
		double[] point = BilliardsApproach.nearest(0, 0, 0, 1, 2.5, 1.5, false, p -> p[0] >= -3.31);
		assertArrayEquals(new double[]{-3.29, 0}, point, 1e-6);
		assertNull(BilliardsApproach.nearest(0, 0, 0, 1, 2.5, 1.5, true, p -> false));
	}

	@Test
	void stalledWalkRecoversOnceThenContacts() {
		BilliardsApproach watch = new BilliardsApproach();
		BilliardsMaidStateLogic.Stroke stroke = new BilliardsMaidStateLogic.Stroke();
		stroke.walk();
		for (int tick = 0; tick < 70; tick++) {
			assertEquals(tick == 30 ? Action.REPLAN : Action.MOVE, watch.update(tick, 0.1 * (tick % 2), 0));
		}
		assertEquals(Action.RECOVER, watch.update(70, 0, 0));
		BilliardsMatchEngine board = new BilliardsMatchEngine(BilliardsGameMode.EIGHT_BALL, BilliardsMatchFormat.SINGLES, null);
		assertNotNull(BilliardsAiSolver.edgeShot(board, 0));
		int contacts = 0;
		for (int tick = 0; tick < 80; tick++) if (stroke.advance(true, true)) contacts++;
		assertEquals(1, contacts);
		watch.reset();
		assertEquals(Action.MOVE, watch.update(100, 0, 0));
		assertEquals(Action.MOVE, watch.update(130, 0.16, 0));
	}

	@Test
	void foulPlacementAndConsecutiveShotSequences() {
		BilliardsMatchEngine game = new BilliardsMatchEngine(BilliardsGameMode.EIGHT_BALL, BilliardsMatchFormat.SINGLES, null);
		assertTrue(game.expireTurn());
		assertEquals(MatchPhase.BALL_IN_HAND, game.phase());
		double[] spot = BilliardsAiSolver.chooseFreeBallPlacementForMode(game.dimensions(), game.balls(),
				game.legalTargetBalls(), false, game.isFreeBallInD());
		assertTrue(game.placeCueBall(spot[0], spot[1]));
		assertEquals(MatchPhase.IN_PROGRESS, game.phase());
		assertNotNull(BilliardsAiSolver.recoveryShot(game, yaw -> true));
		BilliardsMaidStateLogic.Turn turn = new BilliardsMaidStateLogic.Turn();
		assertTrue(turn.update(4, BilliardsDifficulty.NORMAL, 10));
		assertTrue(turn.update(5, BilliardsDifficulty.NORMAL, 200));
		assertFalse(turn.blocked(201));
	}

	@Test
	void screenedRedStillGetsRecoveryStroke() {
		List<BallState> balls = Arrays.asList(new BallState(BallId.CUE_BALL, -1.55, 0),
				new BallState(BallId.SNOOKER_BROWN, -1.25, 0), new BallState(BallId.BALL_1, 1.25, 0));
		BilliardsMatchEngine board = new BilliardsMatchEngine(BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES,
				TableDimensions.snooker(), balls, PlayerSeat.PLAYER_ONE, BallGroup.OPEN, BallGroup.OPEN,
				MatchPhase.IN_PROGRESS, null, 0, 0, SnookerTargetPhase.RED, 0, 0, 0);
		ShotInput shot = BilliardsAiSolver.recoveryShot(board, yaw -> true);
		assertNotNull(shot);
		assertNotNull(board.playShot(shot));
	}
}
