package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsActionHints;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsTablePlay;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BilliardsPracticeTest {
	@Test
	void openPlayUsesTheExistingCueBallAndNudgesItTwoMillimeters() {
		for (BilliardsGameMode mode : BilliardsGameMode.values()) {
			BilliardsMatchEngine match = new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, null);
			match.restorePractice(true, 0);
			BallState cue = match.findBall(BallId.CUE_BALL);
			assertTrue(match.canPlaceCueBall());
			assertFalse(match.isFreeBallInD());
			assertTrue(match.placeCueBall(0.3, 0.35));
			assertTrue(match.nudgeCueBall(1, 1));
			assertEquals(0.002, Math.hypot(cue.x() - 0.3, cue.z() - 0.35), 1e-10);
			assertSame(cue, match.findBall(BallId.CUE_BALL));
			assertEquals(1, match.balls().stream().filter(b -> b.id().isCueBall()).count());
		}
	}

	@Test
	void missesWrongBallsAndScratchesNeverAwardAFoulOrWinner() {
		BilliardsMatchEngine match = new BilliardsMatchEngine(BilliardsGameMode.EIGHT_BALL, BilliardsMatchFormat.SINGLES, null);
		match.restorePractice(true, 0);
		assertFalse(match.playShot(ShotInput.standard(Math.PI, 0.01, 0, 0)).isFoul());
		BallState cue = match.findBall(BallId.CUE_BALL);
		cue.markPocketed(0);
		match.findBall(BallId.byNumber(8)).markPocketed(0);
		BilliardsPhysics.ShotTrace scratch = new BilliardsPhysics.ShotTrace(BallId.byNumber(8),
				Arrays.asList(BallId.byNumber(8), BallId.CUE_BALL), false, Collections.emptySet(), 1, 0, 1, true);
		assertFalse(match.evaluateShotTrace(scratch, match.beginShot()).isFoul());
		assertEquals(1, match.practiceStreak());
		assertFalse(cue.isPocketed());
		assertNull(match.winner());

		cue.placeOnTable(-0.4, 0.2);
		assertFalse(match.playShot(new ShotInput(Math.PI / 2, 1, 0, 0, false, Math.toRadians(46))).isFoul());
		assertTrue(match.canPlaceCueBall());
		assertFalse(cue.isPocketed());
		assertSame(cue, match.findBall(BallId.CUE_BALL));
		assertEquals(MatchPhase.IN_PROGRESS, match.phase());
		assertEquals(0, match.practiceStreak());
		for (BallState object : match.balls()) {
			if (object.id().isObjectBall()) {
				object.markPocketed(0);
			}
		}
		assertNull(match.playShot(ShotInput.standard(0, 0.01, 0, 0)).winner());
		assertEquals(MatchPhase.IN_PROGRESS, match.phase());
	}

	@Test
	void practicePolicySuppressesMatchOwnershipTimingAndPrompts() {
		UUID seated = UUID.randomUUID();
		assertTrue(BilliardsTablePlay.canHumanPlay(true, false, true, seated, UUID.randomUUID()));
		assertFalse(BilliardsTablePlay.canHumanPlay(false, true, true, seated, UUID.randomUUID()));
		assertFalse(BilliardsTablePlay.acceptsSeries(true, false, false));
		assertTrue(BilliardsTablePlay.acceptsSeries(false, false, false));
		assertEquals(0, BilliardsTablePlay.shotLimit(true, true, 30));
		assertEquals(30, BilliardsTablePlay.shotLimit(false, true, 0));
		assertEquals("hud.ballsports.billiards.practice.ready", BilliardsActionHints.key(true, false, true, true));
		assertEquals("hud.ballsports.billiards.practice.aim", BilliardsActionHints.key(true, true, true, true));
	}

	@Test
	void shotClockExpirySwitchesShooterAndGrantsBallInHandInAllMatchRules() {
		for (BilliardsGameMode mode : BilliardsGameMode.values()) {
			BilliardsMatchEngine match = new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, null);
			assertEquals(0, match.currentSeatIndex());
			assertTrue(match.expireTurn());
			assertEquals(1, match.currentSeatIndex());
			assertEquals(MatchPhase.BALL_IN_HAND, match.phase());
			assertTrue(match.expireTurn());
			assertEquals(0, match.currentSeatIndex());
			match.restorePractice(true, 0);
			assertFalse(match.expireTurn());
			assertEquals(0, match.currentSeatIndex());
		}
	}

	@Test
	void alternateBallSetsFitTheActualTableBed() {
		for (TableDimensions dims : Arrays.asList(TableDimensions.STANDARD_CHINESE_EIGHT_BALL, TableDimensions.snooker())) {
			for (BilliardsGameMode mode : BilliardsGameMode.values()) {
				BilliardsMatchEngine match = new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, dims);
				for (BallState ball : match.balls()) {
					assertTrue(Math.abs(ball.x()) + dims.ballRadius() <= dims.halfLength(), ball.id().toString());
					assertTrue(Math.abs(ball.z()) + dims.ballRadius() <= dims.halfWidth(), ball.id().toString());
					for (BallState other : match.balls()) {
						if (ball != other) {
							assertTrue(Math.hypot(ball.x() - other.x(), ball.z() - other.z()) >= 2 * dims.ballRadius() - 1e-8,
									ball.id() + " / " + other.id());
						}
					}
				}
			}
		}
	}
}
