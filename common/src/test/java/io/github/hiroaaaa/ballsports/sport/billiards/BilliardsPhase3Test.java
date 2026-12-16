package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.ai.BilliardsMaidStateLogic.SeatKind;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.AimState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics.ShotTrace;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for Billiards stance transitions, separated A/D yaw vs mouse tip-offset English,
 * scroll power bounds, rest-cue modifiers, stroke curve, aim guide geometry, and maid arbitration.
 */
public class BilliardsPhase3Test {

	private static final TableDimensions DIMS = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;

	@Test
	void smoothStanceProgressAndCurveTransitionOverTime() {
		double p = 0.0;
		p = BilliardsStanceLogic.stepStanceProgress(p, true, 0.15);
		assertEquals(0.50, p, 1.0e-6, "Half of 0.30s transition should reach 0.50 progress");
		assertEquals(0.50, BilliardsStanceLogic.smoothStanceCurve(p), 1.0e-6);

		p = BilliardsStanceLogic.stepStanceProgress(p, true, 0.25);
		assertEquals(1.0, p, 1.0e-6);

		p = BilliardsStanceLogic.stepStanceProgress(p, false, 0.15);
		assertEquals(0.50, p, 1.0e-6);

		p = BilliardsStanceLogic.stepStanceProgress(p, false, 0.20);
		assertEquals(0.0, p, 1.0e-6);
	}

	@Test
	void mouseTipOffsetAdjustsEnglishAndClampsInsideMiscueCircle() {
		double[] followRight = BilliardsStanceLogic.applyMouseTipOffset(0.0, 0.0, 50.0, -50.0);
		assertTrue(followRight[0] > 0.0, "Mouse right should produce positive right English tipX");
		assertTrue(followRight[1] > 0.0, "Mouse up (-dy) should produce positive follow tipY");

		double[] extreme = BilliardsStanceLogic.applyMouseTipOffset(0.5, 0.5, 900.0, -900.0);
		double radius = Math.hypot(extreme[0], extreme[1]);
		assertEquals(BilliardsStanceLogic.MAX_TIP_OFFSET, radius, 1.0e-6,
				"Extreme mouse movement must remain clamped inside 0.85 miscue circle");
	}

	@Test
	void adOrbitYawSupportsBaseAndShiftFastModes() {
		double leftYaw = BilliardsStanceLogic.applyOrbitYaw(0.0, -1, false, 1.0);
		double rightYaw = BilliardsStanceLogic.applyOrbitYaw(0.0, 1, false, 1.0);
		double fastYaw = BilliardsStanceLogic.applyOrbitYaw(0.0, 1, true, 1.0);
		double fastLeftYaw = BilliardsStanceLogic.applyOrbitYaw(0.0, -1, true, 1.0);

		assertEquals(0.10, Math.toDegrees(BilliardsStanceLogic.COARSE_AD_RAD_PER_TICK), 1.0e-6);
		assertEquals(0.32, Math.toDegrees(BilliardsStanceLogic.FAST_AD_RAD_PER_TICK), 1.0e-6);
		assertEquals(-BilliardsStanceLogic.COARSE_AD_RAD_PER_TICK, leftYaw, 1.0e-9);
		assertEquals(BilliardsStanceLogic.COARSE_AD_RAD_PER_TICK, rightYaw, 1.0e-9);
		assertEquals(BilliardsStanceLogic.FAST_AD_RAD_PER_TICK, fastYaw, 1.0e-9);
		assertEquals(-BilliardsStanceLogic.FAST_AD_RAD_PER_TICK, fastLeftYaw, 1.0e-9);
		double ratio = fastYaw / rightYaw;
		assertTrue(ratio >= 3.0 && ratio <= 3.5, "Shift fast orbit mode must be 3.0x..3.5x of base speed, got " + ratio);

		double clampedFast = BilliardsStanceLogic.applyClampedOrbitYaw(
				Math.toRadians(14.9), 0.0, 1, true, false, 1.0);
		assertEquals(15.0, Math.toDegrees(clampedFast), 1.0e-6);
	}

	@Test
	void stanceYawClampEnforcesLimitsAcrossZeroAndPiSeams() {
		// 1. Standard +/-15 deg around 0 deg
		double overPos = BilliardsStanceLogic.clampYawToStanceCone(Math.toRadians(28.0), 0.0, false);
		double overNeg = BilliardsStanceLogic.clampYawToStanceCone(Math.toRadians(-31.0), 0.0, false);
		assertEquals(15.0, Math.toDegrees(overPos), 1.0e-6);
		assertEquals(-15.0, Math.toDegrees(overNeg), 1.0e-6);

		// 2. Rest cue +/-20 deg around +174 deg crossing the +/-180 deg seam
		double anchorPosPi = Math.toRadians(174.0);
		double candCrossPos = Math.toRadians(-162.0); // shortest arc = +24 deg -> must clamp to +20 deg (=-166 deg)
		double clampedPosPi = BilliardsStanceLogic.clampYawToStanceCone(candCrossPos, anchorPosPi, true);
		assertEquals(20.0, Math.toDegrees(BilliardsStanceLogic.shortestArcDiffRad(clampedPosPi, anchorPosPi)), 1.0e-6);
		assertTrue(BilliardsStanceLogic.isAtYawClampLimit(clampedPosPi, anchorPosPi, 1, true));

		// 3. Standard +/-15 deg around -174 deg crossing -180 -> +180 seam
		double anchorNegPi = Math.toRadians(-174.0);
		double candCrossNeg = Math.toRadians(165.0); // shortest arc = -21 deg -> must clamp to -15 deg (=+171 deg)
		double clampedNegPi = BilliardsStanceLogic.clampYawToStanceCone(candCrossNeg, anchorNegPi, false);
		assertEquals(-15.0, Math.toDegrees(BilliardsStanceLogic.shortestArcDiffRad(clampedNegPi, anchorNegPi)), 1.0e-6);
		assertTrue(BilliardsStanceLogic.isAtYawClampLimit(clampedNegPi, anchorNegPi, -1, false));
	}

	@Test
	void scrollPowerAdjustsInStepsAndClampsBounds() {
		double up = BilliardsStanceLogic.adjustPowerByScroll(0.50, 1.0);
		double down = BilliardsStanceLogic.adjustPowerByScroll(0.50, -1.0);
		assertEquals(0.51, up, 1.0e-9);
		assertEquals(0.49, down, 1.0e-9);

		double maxClamped = BilliardsStanceLogic.adjustPowerByScroll(0.99, 1.0);
		double minClamped = BilliardsStanceLogic.adjustPowerByScroll(0.01, -1.0);
		assertEquals(BilliardsStanceLogic.MAX_POWER, maxClamped, 1.0e-9);
		assertEquals(BilliardsStanceLogic.MIN_POWER, minClamped, 1.0e-9);
	}

	@Test
	void restCuePropagatesReachPowerAndSpinModifiers() {
		assertEquals(BilliardsStanceLogic.BASE_REACH_METERS + 0.65,
				BilliardsStanceLogic.maxCueReachMeters(true), 1.0e-9);

		AimState restAim = BilliardsStanceLogic.buildAimState(0.5, 0.80, 0.40, 0.20, true, false);
		ShotInput shot = BilliardsStanceLogic.buildShotInput(restAim);

		assertTrue(shot.isUsingRestCue());
		assertEquals(0.65, shot.restReachExtension(), 1.0e-9);
		assertEquals(0.80 * 0.92, shot.effectivePower(), 1.0e-9);
		assertEquals(0.40 * 0.80, shot.effectiveTipX(), 1.0e-9);
		assertEquals(0.20 * 0.80, shot.effectiveTipY(), 1.0e-9);
	}

	@Test
	void strokeEndsEvenWithoutModelTicksAndTipStaysInsideTheCameraDistance() {
		long start = 123L;
		long duration = BilliardsStanceLogic.STROKE_DURATION_NANOS;
		assertFalse(BilliardsStanceLogic.strokeActive(0L, start));
		assertFalse(BilliardsStanceLogic.strokeActive(start, start - 1));
		assertTrue(BilliardsStanceLogic.strokeActive(start, start));
		assertTrue(BilliardsStanceLogic.strokeActive(start, start + duration - 1));
		assertFalse(BilliardsStanceLogic.strokeActive(start, start + duration));
		BallState ball = new BallState(BallId.CUE_BALL, 0, 0);
		for (double pitch : new double[]{0, 0.4, Math.PI / 2}) {
			BilliardsCueGeometry.Axis axis = BilliardsCueGeometry.axis(ball, DIMS.ballRadius(), 0, pitch, 0, 0);
			for (double power : new double[]{0, 1, Double.NaN, Double.POSITIVE_INFINITY}) {
				for (int i = 0; i <= 100; i++) {
					double stroke = BilliardsStanceLogic.computeStrokeOffset(i / 100.0, power);
					double gap = BilliardsCueGeometry.strokeGap(axis, stroke);
					assertTrue(Double.isFinite(stroke) && gap >= -0.10 && gap <= 0.274);
					assertTrue(axis.y + axis.rearY * gap >= 0.00599);
					assertTrue(Math.abs(axis.x + axis.rearX * gap) * BilliardsCueGeometry.BLOCKS_PER_METER < 0.60);
					if (i == 54) assertTrue(gap < 0);
					if (i == 100) assertEquals(BilliardsCueGeometry.READY_GAP, gap);
				}
			}
			assertEquals(BilliardsCueGeometry.READY_GAP, BilliardsCueGeometry.strokeGap(axis, Double.NaN));
		}
	}

	@Test
	void strokeOffsetCurvePullsBackDrivesForwardAndReturns() {
		assertEquals(0.0, BilliardsStanceLogic.computeStrokeOffset(0.0, 0.7), 1.0e-9);
		double pullback = BilliardsStanceLogic.computeStrokeOffset(0.25, 0.7);
		double thrust = BilliardsStanceLogic.computeStrokeOffset(0.52, 0.7);
		double end = BilliardsStanceLogic.computeStrokeOffset(1.0, 0.7);

		assertTrue(pullback < -0.15, "Backswing phase must pull cue backward");
		assertTrue(thrust > 0.10, "Strike phase must thrust cue forward");
		assertEquals(0.0, end, 1.0e-9);
	}

	@Test
	void aimGuideComputesGhostBallAndSeparationVectors() {
		BallState cue = new BallState(BallId.CUE_BALL, -0.50, 0.0);
		BallState target = new BallState(BallId.BALL_3, 0.10, DIMS.ballRadius());
		List<BallState> balls = Arrays.asList(cue, target);

		BilliardsStanceLogic.AimGuidePreview hitGuide = BilliardsStanceLogic.computeAimGuide(DIMS, balls, 0.0);
		assertNotNull(hitGuide);
		assertTrue(hitGuide.hitBall(), "Straight shot overlapping target within 2R must resolve object ball hit");
		assertEquals(BallId.BALL_3, hitGuide.hitBallId());
		assertTrue(hitGuide.objDirX() > 0.0 && hitGuide.objDirZ() > 0.0);
		assertTrue(hitGuide.cueSepDirX() > 0.0 && hitGuide.cueSepDirZ() < 0.0);

		BilliardsStanceLogic.AimGuidePreview railGuide = BilliardsStanceLogic.computeAimGuide(DIMS, balls, -Math.PI * 0.5);
		assertNotNull(railGuide);
		assertFalse(railGuide.hitBall(), "Aiming straight toward top rail should resolve cushion reflection");
		assertTrue(railGuide.reflectDirZ() > 0.99);
	}

	@Test
	void billiardsAimGuideDefaultsToDisabled() {
		BallSportsClientSettings.Data fresh = new BallSportsClientSettings.Data();
		assertFalse(fresh.billiardsAimGuideEnabled, "billiardsAimGuideEnabled must default to false");
		assertFalse(BallSportsClientSettings.isBilliardsAimGuideEnabled(),
				"Client settings aim guide getter must default to false");
		assertFalse(AimState.initialDefault().isAimGuideEnabled(),
				"Initial AimState aimGuideEnabled must default to false");
	}

	@Test
	void maidStateArbitrationAndStallSafeApproachWorkAcrossModes() {
		UUID human = UUID.randomUUID();
		UUID maidA = UUID.randomUUID();
		UUID maidB = UUID.randomUUID();

		// Solo maid near empty table can break when no human holds a cue nearby
		assertTrue(BilliardsMaidStateLogic.canMaidClaimTurn(
				PlayerSeat.PLAYER_ONE, MatchPhase.BREAK_READY, false, maidA,
				null, false, null, false, false));
		// If a human holding a cue is standing nearby at turn 1, maid yields P1 turn
		assertFalse(BilliardsMaidStateLogic.canMaidClaimTurn(
				PlayerSeat.PLAYER_ONE, MatchPhase.BREAK_READY, false, maidA,
				null, false, null, false, true));
		// Once turn switches to P2 against human P1, maid acts immediately even if human stands close
		assertTrue(BilliardsMaidStateLogic.canMaidClaimTurn(
				PlayerSeat.PLAYER_TWO, MatchPhase.IN_PROGRESS, false, maidA,
				human, false, null, false, true));
		// Second maid in Maid-vs-Maid matches P2 when P1 belongs to maidA
		assertFalse(BilliardsMaidStateLogic.canMaidClaimTurn(
				PlayerSeat.PLAYER_TWO, MatchPhase.IN_PROGRESS, false, maidA,
				maidA, true, null, false, false));
		assertTrue(BilliardsMaidStateLogic.canMaidClaimTurn(
				PlayerSeat.PLAYER_TWO, MatchPhase.IN_PROGRESS, false, maidB,
				maidA, true, null, false, false));

		// Strict arrival <= 0.30 blocks and replanning timeout trigger (never shoot from afar)
		assertTrue(BilliardsMaidStateLogic.hasReachedStandPosition(0.30));
		assertTrue(BilliardsMaidStateLogic.shouldFinishApproach(0.30, 2.5, 5));
		assertFalse(BilliardsMaidStateLogic.shouldFinishApproach(0.75, 2.5, 5));
		assertFalse(BilliardsMaidStateLogic.shouldFinishApproach(1.4, 3.2, 55));
		assertTrue(BilliardsMaidStateLogic.hasApproachTimedOut(70));
		assertTrue(BilliardsMaidStateLogic.shouldMaidUseRestCue(false, 1.0, true));
	}

	@Test
	void maidMustReachStandPosAndAlignCueWithBody() {
		double cueX = 0.30;
		double cueZ = -0.10;
		double maidX = -1.60;
		double maidZ = 0.20;
		double anchorYaw = BilliardsMaidStateLogic.computeMaidAnchorYaw(maidX, maidZ, cueX, cueZ);

		// A shot wildly angled 95 deg off the maid's body vector must be aligned to +/-15 deg cone
		double wildYaw = BilliardsStanceLogic.wrapRadians(anchorYaw + Math.toRadians(95.0));
		assertFalse(BilliardsMaidStateLogic.isMaidAlignedWithShot(wildYaw, anchorYaw, false));
		double clampedStd = BilliardsMaidStateLogic.alignMaidShotYawToStance(wildYaw, anchorYaw, false);
		assertEquals(15.0, Math.toDegrees(Math.abs(BilliardsStanceLogic.shortestArcDiffRad(clampedStd, anchorYaw))), 1.0e-5);
		assertTrue(BilliardsMaidStateLogic.isMaidAlignedWithShot(clampedStd, anchorYaw, false));

		double clampedRest = BilliardsMaidStateLogic.alignMaidShotYawToStance(wildYaw, anchorYaw, true);
		assertEquals(20.0, Math.toDegrees(Math.abs(BilliardsStanceLogic.shortestArcDiffRad(clampedRest, anchorYaw))), 1.0e-5);
		assertTrue(BilliardsMaidStateLogic.isMaidAlignedWithShot(clampedRest, anchorYaw, true));
	}

	@Test
	void cueBallBreakSpotAndCollectionTrayAreOnOppositeEnds() {
		assertTrue(DIMS.isCueBallOppositeTray(), "Cue ball break end and triangular tray must sit on opposite ends");
		assertTrue(DIMS.headStringX() < 0.0 && DIMS.ballTrayEndSign() > 0.0,
				"Cue ball must break from -X while collection tray sits at +X foot end");
		assertTrue(DIMS.footSpotX() * DIMS.ballTrayEndSign() > 0.0,
				"15-ball rack foot spot must lie on the same +X end as the triangular tray");
	}

	@Test
	void maidPerimeterRoutingGeneratesObstacleFreeCornerQueue() {
		// Opposite side N (-Z) to S (+Z): must queue at least 2 outer corners without crossing table
		List<double[]> oppSide = BilliardsMaidStateLogic.computePerimeterWaypointsLocalBlocks(
				0.0, -2.35, 0.0, 2.35, BilliardsMaidStateLogic.SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS);
		assertTrue(oppSide.size() >= 3, "Opposite-side route must emit >= 2 corners + final target, got " + oppSide.size());
		double prevX = 0.0;
		double prevZ = -2.35;
		for (int i = 0; i < oppSide.size(); i++) {
			double[] wp = oppSide.get(i);
			assertFalse(BilliardsMaidStateLogic.segmentIntersectsTableObstacle(prevX, prevZ, wp[0], wp[1], 0.55),
					"Waypoint segment " + i + " must stay outside the 5x3 table obstacle box");
			prevX = wp[0];
			prevZ = wp[1];
		}

		// Adjacent side W (-X) to N (-Z): must emit corner and end cleanly without table overlap
		List<double[]> adjSide = BilliardsMaidStateLogic.computePerimeterWaypointsLocalBlocks(
				-3.40, 0.0, 0.0, -2.40, BilliardsMaidStateLogic.SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS);
		assertTrue(adjSide.size() >= 2);
		double[] nPush = BilliardsMaidStateLogic.computeOutwardPushNormalLocalBlocks(0.2, 2.1);
		assertEquals(0.0, nPush[0], 1.0e-6);
		assertEquals(1.0, nPush[1], 1.0e-6);
	}

	@Test
	void maidBilliardsDifficultyClampsCyclesAndMapsKeys() {
		assertEquals(0, BilliardsMaidStateLogic.clampMaidDifficulty(-3));
		assertEquals(4, BilliardsMaidStateLogic.clampMaidDifficulty(99));
		assertEquals(1, BilliardsMaidStateLogic.nextMaidDifficulty(0));
		assertEquals(0, BilliardsMaidStateLogic.nextMaidDifficulty(4));
		assertEquals("gui.ballsports.maid.difficulty.easy", BilliardsMaidStateLogic.maidDifficultyLangKey(0));
		assertEquals("gui.ballsports.maid.difficulty.godlike", BilliardsMaidStateLogic.maidDifficultyLangKey(4));
	}

	@Test
	void turnSwitchAndSeatLabelConsistencyMatchesRuleEngine() {
		EightBallRuleEngine engine = new EightBallRuleEngine(DIMS);
		assertEquals(PlayerSeat.PLAYER_ONE, engine.currentShooter());
		assertEquals("message.ballsports.billiards.seat.p1_player",
				BilliardsMaidStateLogic.seatLabelKey(engine.currentShooter(), SeatKind.PLAYER));

		// P1 breaks legally with no pot -> turn strictly switches to PLAYER_TWO (Maid)
		ShotTrace breakDry = new ShotTrace(
				BallId.BALL_1,
				Collections.<BallId>emptyList(),
				true,
				new java.util.LinkedHashSet<BallId>(Arrays.asList(BallId.BALL_1, BallId.BALL_2, BallId.BALL_3, BallId.BALL_4)),
				4, 4, 1.0, true);
		EightBallRuleEngine.ShotOutcome o1 = engine.evaluateShotTrace(breakDry, false);
		assertEquals(PlayerSeat.PLAYER_TWO, o1.nextShooter());
		assertEquals(PlayerSeat.PLAYER_TWO, engine.currentShooter());
		assertEquals("message.ballsports.billiards.seat.p2_maid",
				BilliardsMaidStateLogic.seatLabelKey(engine.currentShooter(), SeatKind.MAID));

		// Reverse order (Maid as P1 vs Human as P2) + Winner restoration
		assertEquals("message.ballsports.billiards.seat.p1_maid",
				BilliardsMaidStateLogic.seatLabelKey(PlayerSeat.PLAYER_ONE, SeatKind.MAID));
		assertEquals("message.ballsports.billiards.seat.p2_player",
				BilliardsMaidStateLogic.seatLabelKey(PlayerSeat.PLAYER_TWO, SeatKind.PLAYER));
		engine.restoreWinner(PlayerSeat.PLAYER_TWO);
		assertEquals(PlayerSeat.PLAYER_TWO, engine.winner());
	}

	@Test
	void maidSafeStandPositionNeverIntrudesTableFootprint() {
		double[][] cueSpots = new double[][]{
				{0.0, 0.0},
				{-1.1, -0.5},
				{1.1, 0.5},
				{-0.635, 0.0},
				{0.635, -0.45}
		};
		for (int c = 0; c < cueSpots.length; c++) {
			double cx = cueSpots[c][0];
			double cz = cueSpots[c][1];
			for (int deg = 0; deg < 360; deg += 5) {
				double yaw = Math.toRadians(deg);
				double[] stand = BilliardsMaidStateLogic.computeSafeStandLocalBlocks(
						cx, cz, yaw, 1.60, BilliardsMaidStateLogic.SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS);
				assertFalse(BilliardsMaidStateLogic.isInsideTableExclusionZone(
						stand[0], stand[1], BilliardsMaidStateLogic.SAFE_CORRIDOR_MIN_MARGIN_BLOCKS - 1.0e-5),
						"Safe stand must remain >= 0.75 blocks outside 5x3 table at deg=" + deg);
			}
		}

		// Interior points must project outside >= 0.75 corridor, and cross-table routes emit outer corner waypoint
		double[] ejected = BilliardsMaidStateLogic.projectOutsideTableZone(0.4, 0.9, 0.85);
		assertFalse(BilliardsMaidStateLogic.isInsideTableExclusionZone(ejected[0], ejected[1], 0.75 - 1.0e-5));
		double[] wp = BilliardsMaidStateLogic.computePerimeterWaypointLocalBlocks(0.0, -2.35, 0.0, 2.35, 0.85);
		assertNotNull(wp, "Crossing across opposite table sides must emit an exterior corner waypoint");
		assertFalse(BilliardsMaidStateLogic.isInsideTableExclusionZone(wp[0], wp[1], 0.75 - 1.0e-5));
	}

	@Test
	void boundMaidSeatExclusivityAndSnookerFootprintRouting() {
		UUID maidA = UUID.randomUUID();
		UUID maidB = UUID.randomUUID();
		UUID maidC = UUID.randomUUID();

		UUID[] seats = new UUID[]{maidA, maidB, null, null};
		SeatKind[] kinds = new SeatKind[]{SeatKind.MAID, SeatKind.MAID, SeatKind.OPEN, SeatKind.OPEN};
		UUID[] bounds = new UUID[]{maidA, maidB, null, null};

		// Bound maid A owns seat 0 exclusively even if human holding cue is nearby, and is barred from seat 1
		assertTrue(BilliardsMaidStateLogic.canMaidClaimSeat(
				0, MatchPhase.BREAK_READY, false, maidA, seats, kinds, bounds, true));
		assertFalse(BilliardsMaidStateLogic.canMaidClaimSeat(
				1, MatchPhase.IN_PROGRESS, false, maidA, seats, kinds, bounds, false));
		// Bound maid A cannot steal an unbound seat 2 in Doubles either!
		assertFalse(BilliardsMaidStateLogic.canMaidClaimSeat(
				2, MatchPhase.IN_PROGRESS, false, maidA, seats, kinds, bounds, false));
		// Unbound maid C can claim open seat 2, never seat 0/1
		assertTrue(BilliardsMaidStateLogic.canMaidClaimSeat(
				2, MatchPhase.IN_PROGRESS, false, maidC, seats, kinds, bounds, false));
		assertFalse(BilliardsMaidStateLogic.canMaidClaimSeat(
				0, MatchPhase.BREAK_READY, false, maidC, seats, kinds, bounds, false));

		// Verify 7x5 Snooker table perimeter routing & labels
		assertEquals("message.ballsports.billiards.seat.a2_maid",
				BilliardsMaidStateLogic.seatLabelKey(BilliardsMatchFormat.DOUBLES, 2, SeatKind.MAID));
		TableDimensions snookerDims = TableDimensions.snooker();
		double halfL = snookerDims.footprintHalfLenBlocks();
		double halfW = snookerDims.footprintHalfWidBlocks();
		assertEquals(3.50, halfL, 1.0e-6);
		assertEquals(2.50, halfW, 1.0e-6);
		List<double[]> snookerRoute = BilliardsMaidStateLogic.computePerimeterWaypointsLocalBlocks(
				0.0, -3.40, 0.0, 3.40, halfL, halfW, BilliardsMaidStateLogic.SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS);
		assertTrue(snookerRoute.size() >= 3);
		double px = 0.0;
		double pz = -3.40;
		for (int i = 0; i < snookerRoute.size(); i++) {
			double[] pt = snookerRoute.get(i);
			assertFalse(BilliardsMaidStateLogic.segmentIntersectsTableObstacle(px, pz, pt[0], pt[1], halfL, halfW, 0.55));
			px = pt[0];
			pz = pt[1];
		}
	}
}
