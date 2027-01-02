package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsAiSolver;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsDifficulty;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.*;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PocketPrecisionTest {
	private static final TableDimensions POOL = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
	private static final TableDimensions SNOOKER = TableDimensions.snooker();

	@Test void lipHasNoPullAndOnlyTheCircularWellDrops() {
		for (TableDimensions d : Arrays.asList(POOL, SNOOKER)) {
			PocketZone pocket = d.pockets().get(5);
			BallState ball = new BallState(BallId.BALL_1, 0, d.halfWidth() - .001);
			ball.setVelocity(0, .012);
			for (int i = 0; i < 10; i++) BilliardsPhysics.step(Collections.singletonList(ball), d, .05);
			assertFalse(ball.isPocketed());
			assertEquals(0, ball.speed(), 1e-9);
			assertTrue(ball.z() < d.halfWidth() && ball.z() > d.halfWidth() - .001);
			assertFalse(pocket.captures(0, d.halfWidth()));
			assertFalse(pocket.captures(.025, d.halfWidth() + .001));
			assertTrue(pocket.captures(0, d.halfWidth() + .001));
			assertFalse(pocket.acceptsLine(.2, d.halfWidth() - .02, 0, pocket.z(), d.ballRadius()));
		}
	}

	@Test void angledShotsRattleOffBothCheeksAndReturnToBed() {
		for (TableDimensions d : Arrays.asList(POOL, SNOOKER)) {
			BallState ball = new BallState(BallId.BALL_1, d.isSnooker() ? -.098 : -.093, d.halfWidth() - .09);
			ball.setVelocity(d.isSnooker() ? 1.56 : 1.2, 2);
			int[] hits = {0};
			BilliardsPhysics.TraceRecorder contacts = new BilliardsPhysics.TraceRecorder() {
				public void onBallCollision(BallState a, BallState b) { fail(); }
				public void onBallPocketed(BallState b, PocketZone p) { fail(); }
				public void onRailCollision(BallState b) { hits[0]++; }
			};
			double deepest = 0;
			for (int i = 0; i < 150; i++) {
				BilliardsPhysics.step(Collections.singletonList(ball), d, .001, contacts);
				deepest = Math.max(deepest, ball.z() - d.halfWidth());
			}
			assertTrue(deepest > .001 && hits[0] >= 2);
			assertTrue(ball.vz() < -.2 && ball.z() < d.halfWidth());
		}
	}

	@Test void narrowerRounderSnookerAndFastRailImpact() {
		for (int i = 0; i < 6; i++) {
			PocketZone.Jaw a = POOL.pockets().get(i).jaw(0), b = SNOOKER.pockets().get(i).jaw(0);
			assertTrue(b.radius > a.radius);
			assertTrue(width(SNOOKER.pockets().get(i)) < width(POOL.pockets().get(i)));
		}
		for (TableDimensions d : Arrays.asList(POOL, SNOOKER)) {
			BallState ball = new BallState(BallId.BALL_1, .3, d.halfWidth() - .031);
			ball.setVelocity(0, 18);
			BilliardsPhysics.step(Collections.singletonList(ball), d, .05);
			assertTrue(ball.vz() < -10 && Math.abs(ball.z()) < d.halfWidth());
			assertFalse(ball.isPocketed());
		}
	}

	@Test void fastContactPropagatesThroughFrozenChainWithoutInterpenetration() {
		double diameter = 2 * POOL.ballRadius();
		List<BallState> balls = Arrays.asList(new BallState(BallId.CUE_BALL, -.08, 0),
				new BallState(BallId.BALL_1, 0, 0), new BallState(BallId.BALL_2, diameter, 0),
				new BallState(BallId.BALL_3, 2 * diameter, 0));
		balls.get(0).setVelocity(10.5, 0);
		BilliardsPhysics.step(balls, POOL, .05);
		assertTrue(balls.get(3).vx() > 9);
		for (int i = 1; i < balls.size(); i++) {
			assertTrue(balls.get(i).x() - balls.get(i - 1).x() >= diameter - .00001);
		}
	}

	private static double width(PocketZone p) {
		return Math.hypot(p.jaw(0).x0 - p.jaw(1).x0, p.jaw(0).z0 - p.jaw(1).z0);
	}

	@Test void maidPlansAndPotsAllSixOpenLinesAcrossRules() {
		for (BilliardsGameMode mode : Arrays.asList(BilliardsGameMode.EIGHT_BALL, BilliardsGameMode.NINE_BALL, BilliardsGameMode.SNOOKER)) {
			TableDimensions d = mode == BilliardsGameMode.SNOOKER ? SNOOKER : POOL;
			for (PocketZone p : d.pockets()) {
				double dx = Math.signum(p.x()), dz = Math.signum(p.z());
				BallState cue = new BallState(BallId.CUE_BALL, p.x() - dx * .64, p.z() - dz * .64);
				BallState target = new BallState(BallId.BALL_1, p.x() - dx * .32, p.z() - dz * .32);
				List<BallState> balls = Arrays.asList(cue, target);
				ShotInput shot = BilliardsAiSolver.planShot(d, balls, Collections.singletonList(target),
						mode, false, BilliardsDifficulty.EXTREME, false, yaw -> true);
				assertNotNull(shot);
				BilliardsPhysics.simulateShot(balls, d, shot);
				assertEquals(p.id(), target.pocketId(), mode + " " + p.name());
				assertFalse(cue.isPocketed());
			}
		}
	}
}
