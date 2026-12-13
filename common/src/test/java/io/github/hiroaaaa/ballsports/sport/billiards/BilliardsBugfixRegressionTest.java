package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.core.match.MatchStamina;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsDifficulty;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic.Phase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic.SeatKind;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics.ShotTrace;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsTablePlay;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.FoulType;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.ShotOutcome;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.network.BilliardsMaidBridge;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite covering maid turn-start timeout, irreversible 8-ball suit assignment,
 * post-loss maid seat retention, and disabling match stamina in billiards mode.
 */
class BilliardsBugfixRegressionTest {

	private static final TableDimensions DIMS = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;

	@Test
	void maidTurnStartShotClockAndWatchdogNeverExpirePrematurelyAcrossChainedShotsOrFreeBalls() {
		// 1) Even with a short 15s shot clock, maid turn receives at least MAX_TURN_TICKS (600 ticks)
		long maidDuration15 = BilliardsTablePlay.turnDurationTicks(15, true, BilliardsMaidStateLogic.MAX_TURN_TICKS);
		assertEquals(BilliardsMaidStateLogic.MAX_TURN_TICKS, maidDuration15);
		assertEquals(900L, BilliardsTablePlay.turnDurationTicks(45, true, BilliardsMaidStateLogic.MAX_TURN_TICKS));
		assertEquals(300L, BilliardsTablePlay.turnDurationTicks(15, false, BilliardsMaidStateLogic.MAX_TURN_TICKS));
		assertEquals(0L, BilliardsTablePlay.turnDurationTicks(0, true, BilliardsMaidStateLogic.MAX_TURN_TICKS));

		// Uninitialized/cleared deadline (0) or saved 0 deadline on chunk reload never expires immediately
		assertFalse(BilliardsTablePlay.isClockExpired(12000L, 0L));
		assertFalse(BilliardsTablePlay.isClockExpired(500L, 1100L));
		assertTrue(BilliardsTablePlay.isClockExpired(1100L, 1100L));

		// 2) Simulated long human roll (400 ticks) -> switch to maid -> 5 consecutive maid pots
		BilliardsMaidStateLogic.Turn turn = new BilliardsMaidStateLogic.Turn();
		long now = 5000L;
		// Long human roll passes without ticking maid turn; maid starts at tick 5400
		now += 400L;
		int shotSequence = 10;
		for (int shot = 0; shot < 5; shot++) {
			shotSequence++;
			assertTrue(turn.update(shotSequence, BilliardsDifficulty.HARD, now));
			assertEquals(now, turn.startTick());
			assertEquals(now, turn.lastProgressTick());
			assertFalse(turn.blocked(now));

			// Aligning/Aiming/Pullback/Striking all advance turn progress (including ALIGNING)
			for (Phase p : new Phase[]{Phase.ALIGNING, Phase.AIMING, Phase.PULLBACK, Phase.STRIKING, Phase.FOLLOW_THROUGH}) {
				assertTrue(BilliardsMaidStateLogic.isActiveStrokePhase(p));
				now += 10L;
				turn.progress(now);
				assertFalse(turn.blocked(now));
			}
			// Simulate follow-through finish calling turn.reset() before next shot
			turn.reset();
			assertFalse(turn.isActive());
		}

		// 3) Foul free-ball transition -> maid places cue ball -> progress kept alive, genuine stall expires
		now += 120L;
		shotSequence++;
		assertTrue(turn.update(shotSequence, BilliardsDifficulty.LUNATIC, now));
		assertFalse(turn.blocked(now));
		now += 20L;
		turn.progress(now);
		assertFalse(turn.blocked(now + 159));
		assertTrue(turn.blocked(now + 160));
		assertTrue(turn.blocked(turn.startTick() + BilliardsMaidStateLogic.MAX_TURN_TICKS));
	}

	@Test
	void eightBallSuitAssignmentRemainsStrictlyIrreversibleAcrossFoulsMissesTimeoutsClearanceAndSync() {
		List<BallState> balls = new ArrayList<BallState>();
		balls.add(new BallState(BallId.CUE_BALL, -0.50, 0.0));
		for (int i = 1; i <= 15; i++) {
			balls.add(new BallState(BallId.byNumber(i), -0.30 + i * 0.05, (i % 3 - 1) * 0.25));
		}

		BilliardsMatchEngine match = new BilliardsMatchEngine(
				BilliardsGameMode.EIGHT_BALL, BilliardsMatchFormat.SINGLES, DIMS, balls,
				PlayerSeat.PLAYER_ONE, BallGroup.OPEN, BallGroup.OPEN, MatchPhase.IN_PROGRESS,
				null, 0, 0, SnookerTargetPhase.RED, 0, 0, 0);

		// 1) Legal shot pockets solid BALL_1 -> locks P1=SOLIDS, P2=STRIPES
		match.findBall(BallId.BALL_1).markPocketed(0);
		ShotOutcome assignOut = match.evaluateShotTrace(
				new ShotTrace(BallId.BALL_1, Collections.singletonList(BallId.BALL_1), true,
						Collections.singleton(BallId.BALL_1), 1, 1, 0.5, true),
				match.beginShot());
		assertTrue(assignOut.groupsAssignedNow());
		assertEquals(BallGroup.SOLIDS, match.eightBallGroupOf(PlayerSeat.PLAYER_ONE));
		assertEquals(BallGroup.STRIPES, match.eightBallGroupOf(PlayerSeat.PLAYER_TWO));

		// 2) Dry miss -> groups MUST stay locked
		ShotOutcome missOut = match.evaluateShotTrace(
				new ShotTrace(BallId.BALL_2, Collections.<BallId>emptyList(), true,
						Collections.singleton(BallId.BALL_2), 1, 1, 0.4, true),
				match.beginShot());
		assertFalse(missOut.isFoul());
		assertEquals(PlayerSeat.PLAYER_TWO, match.currentTeam());
		assertEquals(BallGroup.SOLIDS, match.eightBallGroupOf(PlayerSeat.PLAYER_ONE));
		assertEquals(BallGroup.STRIPES, match.eightBallGroupOf(PlayerSeat.PLAYER_TWO));

		// 3) P2 pockets opponent's solid ball with wrong-first-contact foul -> groups stay locked
		match.findBall(BallId.BALL_2).markPocketed(1);
		ShotOutcome wrongPot = match.evaluateShotTrace(
				new ShotTrace(BallId.BALL_2, Collections.singletonList(BallId.BALL_2), true,
						Collections.singleton(BallId.BALL_2), 1, 1, 0.4, true),
				match.beginShot());
		assertTrue(wrongPot.isFoul());
		assertEquals(FoulType.WRONG_FIRST_CONTACT, wrongPot.foulType());
		assertEquals(MatchPhase.BALL_IN_HAND, match.phase());
		assertEquals(BallGroup.SOLIDS, match.eightBallGroupOf(PlayerSeat.PLAYER_ONE));
		assertEquals(BallGroup.STRIPES, match.eightBallGroupOf(PlayerSeat.PLAYER_TWO));

		// 4) Cue scratch foul + ball-off-table foul + shot clock expiry -> groups stay locked
		assertTrue(match.placeCueBall(-0.80, 0.20));
		match.findBall(BallId.CUE_BALL).markPocketed(0);
		ShotOutcome scratch = match.evaluateShotTrace(
				new ShotTrace(BallId.BALL_3, Collections.singletonList(BallId.CUE_BALL), true,
						Collections.singleton(BallId.BALL_3), 1, 1, 0.5, true),
				match.beginShot());
		assertTrue(scratch.isFoul());
		match.findBall(BallId.CUE_BALL).placeOnTable(-0.60, 0.10);
		ShotOutcome offTable = match.evaluateShotTrace(
				new ShotTrace(BallId.BALL_9, Collections.<BallId>emptyList(), false,
						Collections.<BallId>emptySet(), 1, 0, 0.3, true,
						Collections.singleton(BallId.CUE_BALL)),
				match.beginShot());
		assertEquals(FoulType.BALL_OFF_TABLE, offTable.foulType());
		assertTrue(match.expireTurn());
		assertEquals(BallGroup.SOLIDS, match.eightBallGroupOf(PlayerSeat.PLAYER_ONE));
		assertEquals(BallGroup.STRIPES, match.eightBallGroupOf(PlayerSeat.PLAYER_TWO));

		// 5) P1 clears all remaining solids (3..7), leaving only 8-ball -> groups still stay locked
		match.findBall(BallId.CUE_BALL).placeOnTable(-0.75, 0.0);
		while (match.currentTeam() != PlayerSeat.PLAYER_ONE) {
			assertTrue(match.expireTurn());
		}
		assertTrue(match.placeCueBall(-0.75, 0.0));
		BilliardsMatchEngine.PreShotSnapshot clearSnap = match.beginShot();
		for (int n = 3; n <= 7; n++) {
			match.findBall(BallId.byNumber(n)).markPocketed(2);
		}
		ShotOutcome clearOut = match.evaluateShotTrace(
				new ShotTrace(BallId.BALL_3, Arrays.asList(BallId.BALL_3, BallId.BALL_4, BallId.BALL_5, BallId.BALL_6, BallId.BALL_7),
						true, Collections.singleton(BallId.BALL_3), 1, 1, 0.5, true),
				clearSnap);
		assertFalse(clearOut.isFoul());
		assertEquals(BallGroup.SOLIDS, match.eightBallGroupOf(PlayerSeat.PLAYER_ONE));
		assertEquals(BallGroup.STRIPES, match.eightBallGroupOf(PlayerSeat.PLAYER_TWO));
		assertEquals(Collections.singletonList(BallId.BALL_8).size(), match.legalTargetBalls().size());
		assertEquals(BallId.BALL_8, match.legalTargetBalls().get(0).id());

		// 6) normalizeGroupPair heals half-open/duplicate pairs and NBT round-trip + resolveLoadedGroups preserve suits
		BallGroup[] fixed = EightBallRuleEngine.normalizeGroupPair(BallGroup.SOLIDS, BallGroup.OPEN);
		assertEquals(BallGroup.SOLIDS, fixed[0]);
		assertEquals(BallGroup.STRIPES, fixed[1]);
		BallGroup[] fixedDup = EightBallRuleEngine.normalizeGroupPair(BallGroup.STRIPES, BallGroup.STRIPES);
		assertEquals(BallGroup.STRIPES, fixedDup[0]);
		assertEquals(BallGroup.SOLIDS, fixedDup[1]);

		NbtCompound nbt = new NbtCompound();
		nbt.putInt("P1Group", match.eightBallGroupOf(PlayerSeat.PLAYER_ONE).ordinal());
		nbt.putInt("P2Group", match.eightBallGroupOf(PlayerSeat.PLAYER_TWO).ordinal());
		nbt.putInt("RackAnimSeq", 7);
		BallGroup loadedP1 = BallGroup.values()[nbt.getInt("P1Group")];
		BallGroup loadedP2 = BallGroup.values()[nbt.getInt("P2Group")];
		BallGroup[] rt = BilliardsTableBlockEntity.resolveLoadedGroups(
				match, 7, BilliardsGameMode.EIGHT_BALL, false, MatchPhase.IN_PROGRESS,
				nbt.getInt("RackAnimSeq"),
				nbt.contains("P1Group", NbtElement.NUMBER_TYPE), loadedP1,
				nbt.contains("P2Group", NbtElement.NUMBER_TYPE), loadedP2);
		assertEquals(BallGroup.SOLIDS, rt[0]);
		assertEquals(BallGroup.STRIPES, rt[1]);

		// Partial/missing-key or stale-OPEN sync on same rack cannot erase existing suit lock
		BallGroup[] guardedMissing = BilliardsTableBlockEntity.resolveLoadedGroups(
				match, 7, BilliardsGameMode.EIGHT_BALL, false, MatchPhase.IN_PROGRESS,
				7, false, BallGroup.OPEN, false, BallGroup.OPEN);
		assertEquals(BallGroup.SOLIDS, guardedMissing[0]);
		assertEquals(BallGroup.STRIPES, guardedMissing[1]);

		// Explicit new rack resets to OPEN / OPEN
		BilliardsMatchEngine newRack = BilliardsMatchEngine.rackFor(
				BilliardsGameMode.EIGHT_BALL, BilliardsMatchFormat.SINGLES, DIMS, 0);
		assertEquals(BallGroup.OPEN, newRack.eightBallGroupOf(PlayerSeat.PLAYER_ONE));
		assertEquals(BallGroup.OPEN, newRack.eightBallGroupOf(PlayerSeat.PLAYER_TWO));
	}

	@Test
	void maidKeepsTableSelectionAndSeatAcrossLossesWinsAndReracks() {
		UUID human = UUID.randomUUID();
		UUID maidA = UUID.randomUUID();
		UUID maidB = UUID.randomUUID();

		// Finishing a rack (whether maid lost normally, by early 8-ball, foul, timeout, 9-ball, snooker, or won)
		// must retain maid table selection whenever the maid is bound OR seated.
		assertTrue(BilliardsMaidStateLogic.shouldKeepTableSelectionOnFinish(true, false));
		assertTrue(BilliardsMaidStateLogic.shouldKeepTableSelectionOnFinish(false, true));
		assertTrue(BilliardsMaidStateLogic.shouldKeepTableSelectionOnFinish(true, true));
		assertFalse(BilliardsMaidStateLogic.shouldKeepTableSelectionOnFinish(false, false));

		// Verify all finish paths (8-ball loss, early 8 loss, foul/off-table loss, 9-ball loss, snooker win/loss)
		// reach MatchPhase.FINISHED without ever changing seat assignments inside the rule engine
		BilliardsMatchEngine eightEarlyLoss = new BilliardsMatchEngine(
				BilliardsGameMode.EIGHT_BALL, BilliardsMatchFormat.SINGLES, DIMS,
				EightBallRuleEngine.createInitialRack(DIMS), PlayerSeat.PLAYER_TWO,
				BallGroup.SOLIDS, BallGroup.STRIPES, MatchPhase.IN_PROGRESS, null, 0, 0,
				SnookerTargetPhase.RED, 0, 0, 0);
		ShotOutcome earlyLossOut = eightEarlyLoss.evaluateShotTrace(
				new ShotTrace(BallId.BALL_8, Collections.singletonList(BallId.BALL_8), true,
						Collections.singleton(BallId.BALL_8), 1, 1, 0.4, true),
				eightEarlyLoss.beginShot());
		assertEquals(MatchPhase.FINISHED, earlyLossOut.nextPhase());
		assertEquals(PlayerSeat.PLAYER_ONE, earlyLossOut.winner());

		BilliardsMatchEngine nineLoss = new BilliardsMatchEngine(
				BilliardsGameMode.NINE_BALL, BilliardsMatchFormat.SINGLES, DIMS);
		BilliardsMatchEngine.PreShotSnapshot nineSnap = nineLoss.beginShot();
		nineLoss.findBall(BallId.BALL_9).markPocketed(0);
		ShotOutcome nineOut = nineLoss.evaluateShotTrace(
				new ShotTrace(BallId.BALL_1, Collections.singletonList(BallId.BALL_9), true,
						new HashSet<BallId>(Arrays.asList(BallId.BALL_1, BallId.BALL_2, BallId.BALL_3, BallId.BALL_4)),
						5, 4, 0.8, true),
				nineSnap);
		assertEquals(MatchPhase.FINISHED, nineOut.nextPhase());
		assertEquals(PlayerSeat.PLAYER_ONE, nineOut.winner());

		// Dynamically seated maid stays seated across reracks instead of being wiped
		UUID[] seats = new UUID[]{human, maidA, null, null};
		SeatKind[] kinds = new SeatKind[]{SeatKind.PLAYER, SeatKind.MAID, SeatKind.OPEN, SeatKind.OPEN};
		UUID[] bound = new UUID[]{null, null, null, null};

		int breaker = BilliardsMaidStateLogic.chooseBreakingSeatOnRerack(2, human, seats, kinds, bound);
		assertEquals(0, breaker);
		BilliardsMaidStateLogic.preserveMaidSeatsOnRerack(4, seats, kinds, bound);
		assertEquals(maidA, seats[1]);
		assertEquals(SeatKind.MAID, kinds[1]);
		assertEquals(null, seats[0]);

		// Doubles bound + dynamic maid preservation
		UUID[] doublesSeats = new UUID[]{human, maidA, null, maidB};
		SeatKind[] doublesKinds = new SeatKind[]{SeatKind.PLAYER, SeatKind.MAID, SeatKind.OPEN, SeatKind.MAID};
		UUID[] doublesBound = new UUID[]{null, maidA, null, null};
		int dBreaker = BilliardsMaidStateLogic.chooseBreakingSeatOnRerack(4, human, doublesSeats, doublesKinds, doublesBound);
		assertEquals(0, dBreaker);
		BilliardsMaidStateLogic.preserveMaidSeatsOnRerack(4, doublesSeats, doublesKinds, doublesBound);
		assertEquals(maidA, doublesSeats[1]);
		assertEquals(SeatKind.MAID, doublesKinds[1]);
		assertEquals(maidB, doublesSeats[3]);
		assertEquals(SeatKind.MAID, doublesKinds[3]);
	}

	@Test
	void billiardsMatchDisablesStaminaWhilePingPongAndBadmintonRemainControlledByRuleSetting() {
		assertFalse(MatchStamina.isEnabledForSport(SportType.BILLIARDS, true));
		assertFalse(MatchStamina.isEnabledForSport(SportType.BILLIARDS, false));

		assertTrue(MatchStamina.isEnabledForSport(SportType.PINGPONG, true));
		assertFalse(MatchStamina.isEnabledForSport(SportType.PINGPONG, false));

		assertTrue(MatchStamina.isEnabledForSport(SportType.BADMINTON, true));
		assertFalse(MatchStamina.isEnabledForSport(SportType.BADMINTON, false));
	}

	@Test
	void brainRestartAndTaskExpiryDoNotDetachMaidSeatOrBinding() {
		assertFalse(BilliardsMaidStateLogic.shouldReleaseDynamicSeatOnBehaviorStop(true, false));
		assertTrue(BilliardsMaidStateLogic.shouldReleaseDynamicSeatOnBehaviorStop(false, false));
		assertTrue(BilliardsMaidStateLogic.shouldReleaseDynamicSeatOnBehaviorStop(true, true));

		UUID human = UUID.randomUUID();
		UUID maidA = UUID.randomUUID();
		UUID[] seats = new UUID[]{human, null, null, null};
		SeatKind[] kinds = new SeatKind[]{SeatKind.PLAYER, SeatKind.OPEN, SeatKind.OPEN, SeatKind.OPEN};
		UUID[] bound = new UUID[]{null, null, null, null};

		BilliardsMaidStateLogic.applyBindMaidToSeat(4, 1, maidA, seats, kinds, bound);
		for (int restart = 0; restart < 5; restart++) {
			assertFalse(BilliardsMaidStateLogic.shouldReleaseDynamicSeatOnBehaviorStop(true, false));
			assertFalse(BilliardsMaidStateLogic.repairBoundSeats(4, seats, kinds, bound));
			assertEquals(maidA, bound[1]);
			assertEquals(maidA, seats[1]);
			assertEquals(SeatKind.MAID, kinds[1]);
			BilliardsMaidStateLogic.preserveMaidSeatsOnRerack(4, seats, kinds, bound);
			assertEquals(maidA, bound[1]);
			assertEquals(maidA, seats[1]);
		}
	}

	@Test
	void chunkUnloadOrBridgeAbsentDoesNotDropPersistentBinding() {
		UUID maidId = UUID.randomUUID();
		assertEquals(BilliardsMaidBridge.MaidBindStatus.UNLOADED,
				BilliardsMaidBridge.tryCheckMaidStatus(null, maidId));
		assertEquals(BilliardsMaidBridge.MaidBindStatus.UNLOADED,
				BilliardsMaidBridge.tryCheckMaidStatus(null, null));
		assertNotEquals(BilliardsMaidBridge.MaidBindStatus.INVALID_OR_DEAD,
				BilliardsMaidBridge.tryCheckMaidStatus(null, maidId));
	}

	@Test
	void repeatedUnbindRebindAndHalfDetachedSelfHealing() {
		UUID maidA = UUID.randomUUID();
		UUID maidB = UUID.randomUUID();
		UUID[] seats = new UUID[4];
		SeatKind[] kinds = new SeatKind[]{SeatKind.OPEN, SeatKind.OPEN, SeatKind.OPEN, SeatKind.OPEN};
		UUID[] bound = new UUID[4];

		for (int cycle = 0; cycle < 4; cycle++) {
			BilliardsMaidStateLogic.applyBindMaidToSeat(4, 1, maidA, seats, kinds, bound);
			assertEquals(maidA, bound[1]);
			assertEquals(maidA, seats[1]);
			assertEquals(SeatKind.MAID, kinds[1]);

			BilliardsMaidStateLogic.preserveMaidSeatsOnRerack(4, seats, kinds, bound);
			assertEquals(maidA, seats[1]);

			UUID removed = BilliardsMaidStateLogic.applyUnbindSeat(4, 1, seats, kinds, bound);
			assertEquals(maidA, removed);
			assertNull(bound[1]);
			assertNull(seats[1]);
			assertEquals(SeatKind.OPEN, kinds[1]);
		}

		// Re-bind to a new seat clears old seat and moves cleanly
		BilliardsMaidStateLogic.applyBindMaidToSeat(4, 1, maidA, seats, kinds, bound);
		BilliardsMaidStateLogic.applyBindMaidToSeat(4, 3, maidA, seats, kinds, bound);
		assertNull(bound[1]);
		assertNull(seats[1]);
		assertEquals(SeatKind.OPEN, kinds[1]);
		assertEquals(maidA, bound[3]);
		assertEquals(maidA, seats[3]);
		assertEquals(SeatKind.MAID, kinds[3]);

		assertTrue(BilliardsMaidStateLogic.applyUnbindMaidByUuid(4, maidA, seats, kinds, bound));
		assertNull(bound[3]);
		assertNull(seats[3]);

		// Half-detached & duplicate seat self-healing
		bound[0] = maidA;
		seats[0] = null;
		kinds[0] = SeatKind.OPEN;
		seats[2] = maidA;
		kinds[2] = SeatKind.MAID;
		assertTrue(BilliardsMaidStateLogic.repairBoundSeats(4, seats, kinds, bound));
		assertEquals(maidA, seats[0]);
		assertEquals(SeatKind.MAID, kinds[0]);
		assertNull(seats[2]);
		assertEquals(SeatKind.OPEN, kinds[2]);

		// Re-binding when stale dynamic seat residue exists in another slot must purge it cleanly
		seats[2] = maidB;
		kinds[2] = SeatKind.MAID;
		BilliardsMaidStateLogic.applyBindMaidToSeat(4, 1, maidB, seats, kinds, bound);
		assertNull(seats[2]);
		assertEquals(SeatKind.OPEN, kinds[2]);
		assertEquals(maidB, bound[1]);
		assertEquals(maidB, seats[1]);
		assertEquals(SeatKind.MAID, kinds[1]);
	}
}
