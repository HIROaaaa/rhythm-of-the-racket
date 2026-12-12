package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsImpactAudio;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class BilliardsRegressionTest {
	private static final TableDimensions POOL = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;

	@Test
	void fineControlReachesOnePercentAndMovesOnlyMillimeters() {
		assertEquals(0.51, BilliardsStanceLogic.adjustPowerByScroll(0.50, 1), 1e-10);
		assertEquals(0.49, BilliardsStanceLogic.adjustPowerByScroll(0.50, -1), 1e-10);
		assertEquals(0.60, BilliardsStanceLogic.adjustPowerByScroll(0.50, 1, true), 1e-10);
		assertEquals(0.40, BilliardsStanceLogic.adjustPowerByScroll(0.50, -1, true), 1e-10);
		assertEquals(1, BilliardsStanceLogic.powerPercent(BilliardsStanceLogic.adjustPowerByScroll(0.02, -1, true)));
		assertEquals(100, BilliardsStanceLogic.powerPercent(BilliardsStanceLogic.adjustPowerByScroll(0.95, 1, true)));
		double power = 0.15;
		for (int i = 14; i >= 1; i--) {
			power = BilliardsStanceLogic.adjustPowerByScroll(power, -1);
			assertEquals(i / 100.0, power, 1e-8);
		}
		assertEquals(0.01, BilliardsStanceLogic.adjustPowerByScroll(power, -1), 1e-8);
		assertTrue(BilliardsPhysics.shotSpeed(0.15) < 0.5);
		BallState cue = new BallState(BallId.CUE_BALL, 0, 0);
		BilliardsPhysics.simulateShot(Collections.singletonList(cue), POOL, ShotInput.standard(0, power, 0, 0));
		assertTrue(cue.x() > 0 && cue.x() < 0.015);
		for (int i = 1; i <= 100; i++) {
			assertTrue(BilliardsPhysics.shotSpeed(i / 100.0) > BilliardsPhysics.shotSpeed((i - 1) / 100.0));
		}
		assertEquals(10.5, BilliardsPhysics.shotSpeed(1), 1e-8);
	}

	@Test
	void jumpingCueClearsRailAndConcedesBallInHandAcrossModes() {
		for (BilliardsGameMode mode : BilliardsGameMode.values()) {
			BilliardsMatchEngine match = new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, null);
			BallState cue = match.findBall(BallId.CUE_BALL);
			cue.placeOnTable(-0.4, 0.2);
			EightBallRuleEngine.ShotOutcome outcome = match.playShot(
					new ShotInput(Math.PI / 2, 1, 0, 0, false, Math.toRadians(46)));
			assertEquals(EightBallRuleEngine.FoulType.BALL_OFF_TABLE, outcome.foulType());
			assertEquals(EightBallRuleEngine.MatchPhase.BALL_IN_HAND, match.phase());
			assertEquals(1, match.currentSeatIndex());
			assertTrue(cue.z() > match.dimensions().halfWidth());
			assertEquals(0, cue.speed());
			assertTrue(match.placeCueBall(match.dimensions().headStringX() - 0.09, 0));
			assertFalse(cue.isPocketed());
		}
	}

	@Test
	void escapedObjectsAreRemovedOrRespottedWithoutScoringAPot() {
		for (BilliardsGameMode mode : BilliardsGameMode.values()) {
			BilliardsMatchEngine match = new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, null);
			BallId special = mode == BilliardsGameMode.SNOOKER ? BallId.SNOOKER_BLACK
					: mode == BilliardsGameMode.NINE_BALL ? BallId.BALL_9 : BallId.BALL_8;
			for (BallId id : new BallId[]{special, BallId.BALL_2}) {
				BallState target = match.findBall(id);
				target.setPosition(match.dimensions().halfLength() - 0.04, id == special ? 0.2 : -0.2);
				target.setVerticalMotion(0.12, 0);
				target.setVelocity(4, 0);
			}
			BilliardsMatchEngine.PreShotSnapshot before = match.beginShot();
			BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(match.balls(), match.dimensions(),
					ShotInput.standard(0, 0.01, 0, 0));
			assertEquals(2, trace.offTable().size());
			assertTrue(trace.pocketedOrder().isEmpty());
			assertEquals(EightBallRuleEngine.FoulType.BALL_OFF_TABLE, match.evaluateShotTrace(trace, before).foulType());
			assertTrue(match.findBall(BallId.BALL_2).isPocketed());
			assertFalse(match.findBall(special).isPocketed());
			if (mode == BilliardsGameMode.SNOOKER) {
				assertEquals(7, match.lastSnookerFoulPenalty());
			}
		}
	}

	@Test
	void breakMixRetainsTwoLoudestImpactsWithinOneVolumeBudget() {
		BilliardsImpactAudio mix = new BilliardsImpactAudio();
		mix.record(0);
		assertEquals(0, mix.size());
		mix.record(3);
		for (int i = 0; i < 24; i++) {
			mix.record(0.15);
		}
		mix.record(10);
		assertEquals(2, mix.size());
		assertEquals(10, mix.speed(0));
		assertEquals(3, mix.speed(1));
		assertTrue(mix.volume(0) > mix.volume(1));
		assertTrue(mix.volume(0) + mix.volume(1) <= 1);
		assertTrue(BilliardsImpactAudio.pitch(0.1) < BilliardsImpactAudio.pitch(8));
		assertTrue(BilliardsImpactAudio.cueVolume(0.01) < BilliardsImpactAudio.cueVolume(1) / 4);
		mix.clear();
		assertEquals(0, mix.size());
		mix.record(0.1);
		assertTrue(mix.volume(0) > 0 && mix.volume(0) < 0.2);
	}

	@Test
	void lowJumpStillReboundsWhileHighObjectClearsRail() {
		for (double height : new double[]{0.01, 0.10}) {
			BallState ball = new BallState(BallId.BALL_3, POOL.halfLength() - 0.05, 0.22);
			ball.setVerticalMotion(height, 0);
			ball.setVelocity(3, 0);
			BilliardsPhysics.step(Collections.singletonList(ball), POOL, 0.03);
			if (height < 0.03) {
				assertTrue(ball.vx() < 0);
			} else {
				assertTrue(ball.x() > POOL.halfLength());
				assertTrue(ball.vy() < 0);
				BilliardsPhysics.step(Collections.singletonList(ball), POOL, 0.036);
				assertFalse(ball.isPocketed(), "Still airborne above the wooden frame");
				BilliardsPhysics.step(Collections.singletonList(ball), POOL, 0.014);
				assertTrue(ball.isPocketed());
				assertEquals(0, ball.speed());
			}
		}
	}
}
