package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsAiSolver;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsDifficulty;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.ShotOutcome;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class SnookerMissTest {

	private static final TableDimensions SNOOKER = TableDimensions.snooker();

	private static BilliardsPhysics.ShotTrace trace(BallId firstHit, List<BallId> pocketed, Set<BallId> offTable) {
		return new BilliardsPhysics.ShotTrace(
				firstHit,
				pocketed != null ? pocketed : Collections.<BallId>emptyList(),
				true,
				Collections.<BallId>emptySet(),
				firstHit != null ? 1 : 0,
				1,
				1.0,
				true,
				offTable != null ? offTable : Collections.<BallId>emptySet());
	}

	@Test
	public void missReplayRestoresAllBallsTurnAndDoublesSubIndexWhileKeepingPenalty() {
		BilliardsMatchEngine match = new BilliardsMatchEngine(
				BilliardsGameMode.SNOOKER, BilliardsMatchFormat.DOUBLES, SNOOKER);
		// Put team A on sub-index 1 (seat 2), team B on sub-index 0 (seat 1).
		match.turnTracker().restoreSubIndices(1, 0);
		assertEquals(2, match.currentSeatIndex());

		BallState cueBefore = match.findBall(BallId.CUE_BALL).copy();
		BallState redBefore = match.findBall(BallId.BALL_1).copy();
		BilliardsMatchEngine.PreShotSnapshot snap = match.beginShot();

		// Simulate balls moving and cue ball scratching after failing to hit any ball.
		match.findBall(BallId.CUE_BALL).markPocketed(0);
		match.findBall(BallId.BALL_1).placeOnTable(0.25, -0.15);
		ShotOutcome outcome = match.evaluateShotTrace(
				trace(null, Collections.singletonList(BallId.CUE_BALL), null), snap);

		assertTrue(outcome.isFoul());
		assertEquals(MatchPhase.BALL_IN_HAND, match.phase());
		assertTrue(match.isSnookerMissDecisionPending());
		assertEquals(4, match.pendingSnookerMissPenalty());
		assertEquals(4, match.teamBScore());
		assertFalse(match.canPlaceCueBall());

		// Ask offender to replay from snapshot.
		assertTrue(match.resolveSnookerMissDecision(true));
		assertFalse(match.isSnookerMissDecisionPending());
		assertEquals(PlayerSeat.PLAYER_ONE, match.currentTeam());
		assertEquals(2, match.currentSeatIndex()); // Exact offending partner, NOT teammate!
		assertEquals(4, match.teamBScore()); // Penalty remains awarded!
		assertEquals(MatchPhase.BREAK_READY, match.phase());
		assertFalse(match.findBall(BallId.CUE_BALL).isPocketed());
		assertEquals(cueBefore.x(), match.findBall(BallId.CUE_BALL).x(), 1.0e-9);
		assertEquals(cueBefore.z(), match.findBall(BallId.CUE_BALL).z(), 1.0e-9);
		assertEquals(redBefore.x(), match.findBall(BallId.BALL_1).x(), 1.0e-9);
		assertEquals(redBefore.z(), match.findBall(BallId.BALL_1).z(), 1.0e-9);
		assertEquals(1, match.consecutiveSnookerMisses());
		assertEquals(1, BilliardsAiSolver.trialMatch(match).consecutiveSnookerMisses(),
				"A worker planning a forced replay needs the attempt count");
	}

	@Test
	public void declineReplayHandsControlToOpponentAndResetsMissCount() {
		BilliardsMatchEngine match = new BilliardsMatchEngine(
				BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER);
		BilliardsMatchEngine.PreShotSnapshot snap = match.beginShot();
		ShotOutcome outcome = match.evaluateShotTrace(
				trace(BallId.SNOOKER_BLUE, Collections.singletonList(BallId.CUE_BALL), null), snap);

		assertTrue(outcome.isFoul());
		assertTrue(match.isSnookerMissDecisionPending());
		assertEquals(5, match.teamBScore());
		assertTrue(match.resolveSnookerMissDecision(false));
		assertFalse(match.isSnookerMissDecisionPending());
		assertEquals(PlayerSeat.PLAYER_TWO, match.currentTeam());
		assertEquals(MatchPhase.BALL_IN_HAND, match.phase());
		assertTrue(match.canPlaceCueBall());
		assertEquals(0, match.consecutiveSnookerMisses());
	}

	@Test
	public void missExcludedWhenSnookersRequiredOrCapReachedOrCorrectBallHit() {
		// Snookers required check.
		assertFalse(SnookerRuleEngine.isMissEligible(
				null, SnookerTargetPhase.COLOR_CLEARANCE, 5, 40, 0, 40, 4, 7, 7, 0, 3));
		// Consecutive miss cap check.
		assertFalse(SnookerRuleEngine.isMissEligible(
				null, SnookerTargetPhase.RED, 0, 0, 0, 0, 4, 147, 147, 3, 3));
		// Hit correct red then fouled (scratch): NOT a miss.
		assertFalse(SnookerRuleEngine.isMissEligible(
				BallId.BALL_1, SnookerTargetPhase.RED, 0, 0, 0, 0, 4, 147, 147, 0, 3));
		// Missed red and hit pink (wrong ball on): IS a miss.
		assertTrue(SnookerRuleEngine.isMissEligible(
				BallId.SNOOKER_PINK, SnookerTargetPhase.RED, 0, 0, 0, 0, 6, 147, 147, 0, 3));

		// Cap enforcement inside engine across 3 replays.
		BilliardsMatchEngine match = new BilliardsMatchEngine(
				BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER);
		for (int i = 0; i < BilliardsMatchEngine.MAX_CONSECUTIVE_MISSES; i++) {
			BilliardsMatchEngine.PreShotSnapshot s = match.beginShot();
			match.evaluateShotTrace(trace(null, null, null), s);
			assertTrue(match.isSnookerMissDecisionPending());
			assertTrue(match.resolveSnookerMissDecision(true));
		}
		BilliardsMatchEngine.PreShotSnapshot fourth = match.beginShot();
		match.evaluateShotTrace(trace(null, null, null), fourth);
		assertFalse(match.isSnookerMissDecisionPending(), "Fourth consecutive miss must not offer another replay");
	}

	@Test
	public void aiMissDecisionAndRetryAvoidDeadlock() {
		BilliardsMatchEngine clearMatch = new BilliardsMatchEngine(
				BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER);
		// Position cue ball with an unobstructed direct path to red #1 (all other reds cleared).
		for (BallState b : clearMatch.balls()) {
			if (b.id().isSnookerRed() && b.id() != BallId.BALL_1) {
				b.markPocketed(0);
			}
		}
		clearMatch.findBall(BallId.BALL_1).placeOnTable(0.8, 0.0);
		clearMatch.findBall(BallId.CUE_BALL).placeOnTable(0.4, 0.0);
		BilliardsMatchEngine.PreShotSnapshot clearSnap = clearMatch.beginShot();
		clearMatch.evaluateShotTrace(trace(null, null, null), clearSnap);
		assertTrue(clearMatch.isSnookerMissDecisionPending());
		assertFalse(BilliardsAiSolver.shouldAskSnookerMissReplay(clearMatch, BilliardsDifficulty.EASY));
		assertFalse(BilliardsAiSolver.shouldAskSnookerMissReplay(clearMatch, BilliardsDifficulty.NORMAL));

		// On a snookered rack (no direct path to any red), Normal asks replay while Easy plays on.
		BilliardsMatchEngine snookered = new BilliardsMatchEngine(
				BilliardsGameMode.SNOOKER, BilliardsMatchFormat.SINGLES, SNOOKER);
		for (BallState b : snookered.balls()) {
			if (!b.id().isCueBall() && b.id() != BallId.BALL_1 && b.id() != BallId.SNOOKER_BLACK) {
				b.markPocketed(0);
			}
		}
		snookered.findBall(BallId.BALL_1).placeOnTable(0.8, 0.0);
		snookered.findBall(BallId.SNOOKER_BLACK).placeOnTable(0.4, 0.0);
		snookered.findBall(BallId.CUE_BALL).placeOnTable(-0.2, 0.0);
		BilliardsMatchEngine.PreShotSnapshot snkSnap = snookered.beginShot();
		snookered.evaluateShotTrace(trace(null, null, null), snkSnap);
		assertTrue(snookered.isSnookerMissDecisionPending());
		assertFalse(BilliardsAiSolver.shouldAskSnookerMissReplay(snookered, BilliardsDifficulty.EASY));
		assertTrue(BilliardsAiSolver.shouldAskSnookerMissReplay(snookered, BilliardsDifficulty.NORMAL));

		// Retry shot on replay returns a non-null legal attempt.
		assertTrue(snookered.resolveSnookerMissDecision(true));
		ShotInput retry = BilliardsAiSolver.planMaidShot(snookered, BilliardsDifficulty.HARD, true, 0.0, 0.0, 1);
		assertNotNull(retry);
	}
}
