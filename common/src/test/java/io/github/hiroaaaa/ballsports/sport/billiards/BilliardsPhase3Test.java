package io.github.hiroaaaa.ballsports.sport.billiards;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.AimState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for Billiards Phase 3 stance controls, rest-cue modifiers,
 * stroke animation curve, aim guide geometry, and default-off aim guide config.
 */
public class BilliardsPhase3Test {

	private static final TableDimensions DIMS = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;

	@Test
	void mouseFineAimRespectsSensitivityRestScaleAndWrapping() {
		double yaw0 = 0.0;
		double standardDelta = BilliardsStanceLogic.applyMouseFineYaw(yaw0, 20.0, false);
		double restDelta = BilliardsStanceLogic.applyMouseFineYaw(yaw0, 20.0, true);

		assertEquals(20.0 * BilliardsStanceLogic.FINE_MOUSE_SENSITIVITY, standardDelta, 1.0e-9);
		assertEquals(standardDelta * 0.90, restDelta, 1.0e-9,
				"Mechanical rest cue should slightly damp fine aim sensitivity");

		double wrapped = BilliardsStanceLogic.applyMouseFineYaw(Math.PI - 0.005, 50.0, false);
		assertTrue(wrapped > -Math.PI && wrapped <= Math.PI, "Wrapped yaw must stay inside (-PI, PI]");
	}

	@Test
	void coarseAdOrbitRotatesLeftAndRightPredictably() {
		double leftYaw = BilliardsStanceLogic.applyCoarseOrbitYaw(0.0, -1, 1.0);
		double rightYaw = BilliardsStanceLogic.applyCoarseOrbitYaw(0.0, 1, 1.0);

		assertEquals(-BilliardsStanceLogic.COARSE_AD_RAD_PER_TICK, leftYaw, 1.0e-9);
		assertEquals(BilliardsStanceLogic.COARSE_AD_RAD_PER_TICK, rightYaw, 1.0e-9);
		assertEquals(0.25, BilliardsStanceLogic.applyCoarseOrbitYaw(0.25, 0, 1.0), 1.0e-9);
	}

	@Test
	void scrollPowerAdjustsInStepsAndClampsBounds() {
		double up = BilliardsStanceLogic.adjustPowerByScroll(0.50, 1.0);
		double down = BilliardsStanceLogic.adjustPowerByScroll(0.50, -1.0);
		assertEquals(0.55, up, 1.0e-9);
		assertEquals(0.45, down, 1.0e-9);

		double maxClamped = BilliardsStanceLogic.adjustPowerByScroll(0.98, 1.0);
		double minClamped = BilliardsStanceLogic.adjustPowerByScroll(0.09, -1.0);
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
}
