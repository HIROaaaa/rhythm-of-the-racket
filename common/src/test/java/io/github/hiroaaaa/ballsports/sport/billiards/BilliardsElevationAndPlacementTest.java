package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BilliardsElevationAndPlacementTest {
	private static final TableDimensions POOL = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
	private static final double DT = BilliardsPhysics.DEFAULT_DT;
	private static final double EPS = 1.0e-8;

	@Test
	void elevationClampsAndFindsMinimumClearanceAtRailAndObjectBall() {
		assertEquals(0.0, new ShotInput(0.0, 0.5, 0.0, 0.0, false, -3.0).elevation());
		assertEquals(Math.PI / 2.0, new ShotInput(0.0, 0.5, 0.0, 0.0, false, 5.0).elevation());
		assertEquals(0.0, new ShotInput(0.0, 0.5, 0.0, 0.0, false, Double.NaN).elevation());
		for (TableDimensions dims : Arrays.asList(POOL, TableDimensions.STANDARD_SNOOKER)) {
			BallState openCue = new BallState(BallId.CUE_BALL, 0.29, 0.16);
			assertEquals(0.0, safePitch(dims, Collections.singletonList(openCue), openCue));
			BallState closeToRail = new BallState(BallId.CUE_BALL, -dims.halfLength() + dims.ballRadius(), 0.0);
			assertClearanceBoundary(dims, Collections.singletonList(closeToRail), closeToRail);
			BallState behind = new BallState(BallId.BALL_1, openCue.x() - 0.14, openCue.z());
			assertClearanceBoundary(dims, Arrays.asList(openCue, behind), openCue);
			behind.markPocketed(4);
			assertEquals(0.0, safePitch(dims, Arrays.asList(openCue, behind), openCue));
			assertEquals(Math.PI / 2.0,
					BilliardsCueGeometry.safeElevation(dims, Collections.singletonList(openCue), openCue,
							0.0, Math.PI / 2.0, 0.0, 0.0));
		}
	}

	@Test
	void jumpClearsBallAtApexBouncesOnLandingAndHitsBallWhenTooLow() {
		BallState cue = new BallState(BallId.CUE_BALL, -0.65, 0.0);
		BallState obstacle = new BallState(BallId.BALL_1, -0.13, 0.0);
		List<BallState> balls = Arrays.asList(cue, obstacle);
		BilliardsPhysics.applyShot(cue, new ShotInput(0.0, 0.78, 0.0, 0.0, false, Math.toRadians(42.0)), POOL);
		assertTrue(cue.vy() > 0.0);
		double peak = 0.0;
		boolean aboveObstacle = false;
		boolean bounced = false;
		for (int i = 0; i < 100; i++) {
			double beforeVy = cue.vy();
			BilliardsPhysics.step(balls, POOL, DT);
			peak = Math.max(peak, cue.y());
			if (Math.abs(cue.x() - obstacle.x()) < 0.012) {
				aboveObstacle |= cue.y() > 2.0 * POOL.ballRadius();
			}
			bounced |= beforeVy < 0.0 && cue.vy() > 0.0;
		}
		assertTrue(peak > 2.0 * POOL.ballRadius());
		assertTrue(aboveObstacle);
		assertTrue(bounced);
		assertEquals(0.0, cue.y(), EPS);
		assertEquals(0.0, cue.vy(), EPS);
		assertEquals(-0.13, obstacle.x(), EPS);
		assertEquals(0.0, obstacle.speed(), EPS);

		cue.placeOnTable(-0.65, 0.0);
		obstacle.placeOnTable(-0.48, 0.0);
		BilliardsPhysics.applyShot(cue, new ShotInput(0.0, 0.78, 0.0, 0.0, false, Math.toRadians(42.0)), POOL);
		for (int i = 0; i < 20; i++) {
			BilliardsPhysics.step(balls, POOL, DT);
		}
		assertTrue(obstacle.vx() > 0.4, "A low airborne approach must hit the stationary ball");
	}

	@Test
	void airborneBallFallsIntoTheWellWithoutBouncingOffMissingCloth() {
		PocketZone well = POOL.pockets().get(4);
		BallState cue = new BallState(BallId.CUE_BALL, well.x(), well.z());
		cue.setVerticalMotion(0.006, -1.1);
		List<BallState> balls = Collections.singletonList(cue);
		BilliardsPhysics.step(balls, POOL, DT);
		assertTrue(cue.y() > 0.0);
		assertFalse(cue.isPocketed());
		BilliardsPhysics.step(balls, POOL, DT);
		assertTrue(cue.isPocketed());
		assertEquals(well.id(), cue.pocketId());
	}

	@Test
	void elevatedEnglishBendsInBothDirectionsWithoutAddingEnergy() {
		for (double sign : new double[]{-1.0, 1.0}) {
			BallState cue = new BallState(BallId.CUE_BALL, -0.25, 0.0);
			BilliardsPhysics.applyShot(cue, new ShotInput(0.0, 0.54, sign * 0.82, 0.0, false,
					Math.toRadians(73.0)), POOL);
			assertEquals(0.0, cue.vz(), EPS);
			double initialEnergy = energy(cue);
			for (int i = 0; i < 120; i++) {
				BilliardsPhysics.step(Collections.singletonList(cue), POOL, DT);
				assertTrue(energy(cue) <= initialEnergy + 1.0e-5);
			}
			assertTrue(sign * cue.z() > 0.10, "Elevated English must produce a visible lateral deflection");
			assertTrue(sign * cue.vz() > 0.2);
			assertFalse(cue.isPocketed());
		}
	}

	@Test
	void poolFreeBallCanBeRepositionedAndNudgedUntilTheShot() {
		for (BilliardsGameMode mode : Arrays.asList(BilliardsGameMode.EIGHT_BALL, BilliardsGameMode.NINE_BALL)) {
			BallState original = new BallState(BallId.CUE_BALL, 0.0, 0.0);
			original.markPocketed(4);
			BilliardsMatchEngine match = match(mode, POOL, MatchPhase.BALL_IN_HAND,
					original, new BallState(BallId.BALL_1, 0.60, 0.10));
			assertFalse(match.canNudgeCueBall());
			assertTrue(match.placeCueBall(-0.40, 0.0));
			BallState inPlay = match.findBall(BallId.CUE_BALL);
			assertTrue(match.canNudgeCueBall());
			assertTrue(match.placeCueBall(0.32, -0.14), "An ordinary foul allows the foot half of the table");
			assertSame(inPlay, match.findBall(BallId.CUE_BALL));
			int cueCount = 0;
			for (BallState ball : match.balls()) {
				if (ball.id().isCueBall()) {
					cueCount++;
				}
			}
			assertEquals(1, cueCount);

			double edge = POOL.halfLength() - POOL.ballRadius();
			assertTrue(match.placeCueBall(edge, 0.0));
			assertFalse(match.nudgeCueBall(1, 0));
			assertEquals(edge, inPlay.x(), EPS);
			assertTrue(match.nudgeCueBall(-1, 0));
			assertEquals(edge - 0.002, inPlay.x(), EPS);

			double closeToObject = 0.60 - 2.0 * POOL.ballRadius() - 0.001;
			assertTrue(match.placeCueBall(closeToObject, 0.10));
			assertFalse(match.nudgeCueBall(1, 0));
			assertEquals(closeToObject, inPlay.x(), EPS);
			assertFalse(match.nudgeCueBall(2, 0));
			match.beginShot();
			assertFalse(match.nudgeCueBall(-1, 0));
			assertFalse(match.placeCueBall(-0.20, 0.05));
		}
	}

	@Test
	void breakAndSnookerDPlacementRetainTheirRestrictedZones() {
		BilliardsMatchEngine poolBreak = match(BilliardsGameMode.EIGHT_BALL, POOL, MatchPhase.BREAK_READY,
				new BallState(BallId.CUE_BALL, POOL.headStringX(), 0.0), new BallState(BallId.BALL_1, 0.60, 0.0));
		assertFalse(poolBreak.placeCueBall(POOL.headStringX() + 0.001, 0.0));
		assertFalse(poolBreak.nudgeCueBall(1, 0));
		assertTrue(poolBreak.nudgeCueBall(-1, 0));

		TableDimensions dims = TableDimensions.STANDARD_SNOOKER;
		BilliardsMatchEngine snooker = match(BilliardsGameMode.SNOOKER, dims, MatchPhase.BALL_IN_HAND,
				new BallState(BallId.CUE_BALL, dims.headStringX(), 0.0), new BallState(BallId.BALL_1, 0.7, 0.0));
		double line = dims.headStringX();
		assertTrue(snooker.placeCueBall(line, 0.0));
		assertFalse(snooker.placeCueBall(line + 0.01, 0.0));
		assertFalse(snooker.nudgeCueBall(1, 0));
		assertTrue(snooker.placeCueBall(line - dims.snookerDRadius() + 0.001, 0.0));
		assertFalse(snooker.nudgeCueBall(-1, 0));
		assertTrue(snooker.nudgeCueBall(1, 0));
	}

	private static double safePitch(TableDimensions dims, List<BallState> balls, BallState cue) {
		return BilliardsCueGeometry.safeElevation(dims, balls, cue, 0.0, 0.0, 0.0, 0.0);
	}

	private static void assertClearanceBoundary(TableDimensions dims, List<BallState> balls, BallState cue) {
		double pitch = safePitch(dims, balls, cue);
		assertTrue(pitch > 0.0 && pitch < Math.PI / 2.0);
		assertTrue(BilliardsCueGeometry.isClear(dims, balls, cue, 0.0, pitch, 0.0, 0.0));
		assertFalse(BilliardsCueGeometry.isClear(dims, balls, cue, 0.0, Math.max(0.0, pitch - 0.0001), 0.0, 0.0));
	}

	private static double energy(BallState cue) {
		double r = POOL.ballRadius();
		return 0.5 * (cue.speed() * cue.speed() + cue.vy() * cue.vy())
				+ 0.2 * r * r * (cue.spinTop() * cue.spinTop() + cue.spinSide() * cue.spinSide())
				+ BilliardsPhysics.GRAVITY * cue.y();
	}

	private static BilliardsMatchEngine match(BilliardsGameMode mode, TableDimensions dims, MatchPhase phase,
											   BallState cue, BallState object) {
		return new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, dims, Arrays.asList(cue, object),
				PlayerSeat.PLAYER_ONE, BallGroup.OPEN, BallGroup.OPEN, phase, null, 0, 0,
				SnookerTargetPhase.RED, 0, 0, 0);
	}
}
