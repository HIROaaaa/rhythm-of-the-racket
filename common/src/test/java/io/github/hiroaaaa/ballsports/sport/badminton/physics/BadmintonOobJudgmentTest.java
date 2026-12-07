package io.github.hiroaaaa.ballsports.sport.badminton.physics;

import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 纯 Java 测试：羽毛球含阻力弹道预测一致性、旋转球场判定、明确出界放球与压线擦边保守击球。
 */
public class BadmintonOobJudgmentTest {

	@Test
	public void testPredictorMatchesBadmintonPhysicsStepByStepOnBothAxes() {
		boolean[] orientations = {true, false};
		for (int oi = 0; oi < orientations.length; oi++) {
			boolean alongX = orientations[oi];
			double floorY = 64.0;
			double startX = alongX ? -5.0 : 1.2;
			double startY = floorY + 2.4;
			double startZ = alongX ? 1.2 : -5.0;
			double vx = alongX ? 1.25 : 0.08;
			double vy = 0.42;
			double vz = alongX ? 0.08 : 1.25;

			BadmintonTrajectoryPredictor.LandingPrediction pred = BadmintonTrajectoryPredictor.predictLanding(
					startX, startY, startZ, vx, vy, vz,
					false, 0,
					0.0, floorY, 0.0, alongX, 1);
			assertTrue(pred.hasGroundLanding);

			Vec3d p = new Vec3d(startX, startY, startZ);
			Vec3d v = new Vec3d(vx, vy, vz);
			Vec3d landed = null;
			for (int t = 1; t <= 240; t++) {
				BadmintonPhysics.StepResult step = BadmintonPhysics.advanceSingleTick(p, v, false, 0, floorY);
				p = step.pos;
				v = step.vel;
				if (step.landed) {
					landed = step.landPos;
					break;
				}
			}
			assertTrue(landed != null);
			assertEquals(landed.x, pred.landX, 1.0e-6);
			assertEquals(landed.z, pred.landZ, 1.0e-6);
		}
	}

	@Test
	public void testClearlyOutVsBorderlineShuttleJudgment() {
		double leaveHard = BadmintonTrajectoryPredictor.leaveMarginForDifficultyOrdinal(2);
		double validSinglesW = BadmintonTrajectoryPredictor.COURT_HALF_ACROSS_SINGLES + BadmintonTrajectoryPredictor.LINE_TOLERANCE;
		double validBaselineU = BadmintonTrajectoryPredictor.COURT_HALF_ALONG + BadmintonTrajectoryPredictor.LINE_TOLERANCE;

		// 1. 擦边压线（超出容差仅 0.20 <= 0.25）：保守回击不放
		assertFalse(BadmintonTrajectoryPredictor.shouldLeaveLanding(
				8.0, validSinglesW + 0.20, 2.0, true,
				BadmintonTrajectoryPredictor.COURT_HALF_ALONG, BadmintonTrajectoryPredictor.COURT_HALF_ACROSS_SINGLES, false,
				leaveHard, false, true));
		assertFalse(BadmintonTrajectoryPredictor.shouldLeaveLanding(
				validBaselineU + 0.22, 1.5, 1.5, true,
				BadmintonTrajectoryPredictor.COURT_HALF_ALONG, BadmintonTrajectoryPredictor.COURT_HALF_ACROSS_SINGLES, false,
				leaveHard, false, true));

		// 2. 明确出界（超出容差 >= 0.35）：果断放掉不追
		assertTrue(BadmintonTrajectoryPredictor.shouldLeaveLanding(
				8.0, validSinglesW + 0.38, 2.0, true,
				BadmintonTrajectoryPredictor.COURT_HALF_ALONG, BadmintonTrajectoryPredictor.COURT_HALF_ACROSS_SINGLES, false,
				leaveHard, false, true));
		assertTrue(BadmintonTrajectoryPredictor.shouldLeaveLanding(
				validBaselineU + 0.36, 1.5, 1.5, true,
				BadmintonTrajectoryPredictor.COURT_HALF_ALONG, BadmintonTrajectoryPredictor.COURT_HALF_ACROSS_SINGLES, false,
				leaveHard, false, true));

		// 3. 双打后发球线出界与压线区分
		double doublesServeMaxU = BadmintonTrajectoryPredictor.DOUBLES_LONG_SERVICE_LINE_U + BadmintonTrajectoryPredictor.LINE_TOLERANCE;
		assertTrue(BadmintonTrajectoryPredictor.shouldLeaveLanding(
				doublesServeMaxU + 0.45, 2.0, 2.0, true,
				BadmintonTrajectoryPredictor.COURT_HALF_ALONG, BadmintonTrajectoryPredictor.COURT_HALF_ACROSS_DOUBLES, true,
				leaveHard, true, true));
		assertFalse(BadmintonTrajectoryPredictor.shouldLeaveLanding(
				doublesServeMaxU - 0.10, 2.0, 2.0, true,
				BadmintonTrajectoryPredictor.COURT_HALF_ALONG, BadmintonTrajectoryPredictor.COURT_HALF_ACROSS_DOUBLES, true,
				leaveHard, true, true));
	}
}
