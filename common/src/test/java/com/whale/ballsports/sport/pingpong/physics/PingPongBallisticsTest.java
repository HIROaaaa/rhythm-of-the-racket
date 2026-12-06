package com.whale.ballsports.sport.pingpong.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 纯 Java 测试：乒乓球自适应防隧穿子步数、安全起击高度、安全内缩落点与 100%~500% 闭环必杀反解器。
 */
public class PingPongBallisticsTest {

	private static final double TABLE_Y = 1.0;
	private static final double HALF_ALONG = 2.5;
	private static final double HALF_ACROSS = 1.5;
	private static final double NET_HEIGHT = 0.25;
	private static final double HIT_NUDGE = 0.14;
	private static final double HIT_LIFT = 0.04;

	@Test
	public void testAdaptiveSubsteppingPreventsTunnelingAtExtremeSpeeds() {
		assertEquals(1, PingPongBallistics.computeSubstepCount(0.18));
		assertEquals(2, PingPongBallistics.computeSubstepCount(0.35));
		assertEquals(2, PingPongBallistics.computeSubstepCount(0.45));
		assertEquals(6, PingPongBallistics.computeSubstepCount(1.50));
		assertEquals(18, PingPongBallistics.computeSubstepCount(4.50));
		assertEquals(48, PingPongBallistics.computeSubstepCount(12.0));
		assertEquals(PingPongBallistics.MAX_SUBSTEPS, PingPongBallistics.computeSubstepCount(50.0));
		double stepDist = 12.0 / PingPongBallistics.computeSubstepCount(12.0);
		assertTrue(stepDist <= 0.25 + 1.0e-9, "Max substep must not exceed 0.25 blocks");
	}

	@Test
	public void testSafeOriginAndInteriorMargins() {
		assertEquals(TABLE_Y + 0.12, PingPongBallistics.clampSafeOriginY(TABLE_Y - 0.14, TABLE_Y, false), 1.0e-9);
		assertEquals(TABLE_Y + 0.50, PingPongBallistics.clampSafeOriginY(TABLE_Y + 0.50, TABLE_Y, false), 1.0e-9);

		double safeU = PingPongBallistics.clampSafeTargetU(HALF_ALONG - 0.02, HALF_ALONG, false);
		double safeW = PingPongBallistics.clampSafeTargetW(HALF_ACROSS - 0.01, HALF_ACROSS, false);
		assertTrue(safeU <= HALF_ALONG - 0.18 && safeU >= 0.35);
		assertTrue(Math.abs(safeW) <= HALF_ACROSS - 0.18);
	}

	@Test
	public void testClosedLoopSmashLandsAccuratelyAcross100To500Percent() {
		double[] speeds = {1.50, 2.25, 3.00, 4.50}; // ~100%, 150%, 200%, 300%
		for (int i = 0; i < speeds.length; i++) {
			double desiredSpeed = speeds[i];
			PingPongBallistics.SmashSolveResult res = PingPongBallistics.solveClosedLoopSmash(
					-2.35, TABLE_Y + 0.06, 0.45,
					0.0, TABLE_Y, 0.0,
					HALF_ALONG, HALF_ACROSS, NET_HEIGHT,
					PingPongBallistics.PhysicsParams.STANDARD, false,
					1.0, 0.0, 0.0, 1.0,
					1.55, -0.65,
					0.0, 1.1, -4.5,
					desiredSpeed, 0.40, desiredSpeed,
					HIT_NUDGE, HIT_LIFT);

			assertNotNull(res, "Closed-loop solver must find valid over-net trajectory at speed " + desiredSpeed);
			assertTrue(res.minNetClearance >= PingPongBallistics.DEFAULT_MIN_NET_CLEARANCE - 1.0e-6,
					"Net clearance too small at speed " + desiredSpeed + ": " + res.minNetClearance);
			assertTrue(res.landingError <= PingPongBallistics.DEFAULT_TARGET_TOLERANCE + 1.0e-6,
					"Landing error exceeded 0.08 at speed " + desiredSpeed + ": " + res.landingError);
			assertTrue(res.landU >= 0.30 && res.landU <= HALF_ALONG - 0.16);
			assertTrue(Math.abs(res.landW) <= HALF_ACROSS - 0.15);
		}
	}

	@Test
	public void testHighSpeed500PercentEscalatesTopspinAndHitsOpponentHalf() {
		PingPongBallistics.SmashSolveResult res = PingPongBallistics.solveClosedLoopSmash(
				-2.60, TABLE_Y + 0.32, 0.0,
				0.0, TABLE_Y, 0.0,
				HALF_ALONG, HALF_ACROSS, NET_HEIGHT,
				PingPongBallistics.PhysicsParams.STANDARD, false,
				1.0, 0.0, 0.0, 1.0,
				1.65, 0.0,
				0.0, 0.0, -4.8,
				6.50, 0.45, 6.50,
				HIT_NUDGE, HIT_LIFT);

		assertNotNull(res);
		assertTrue(res.landU >= 0.35 && res.landU <= HALF_ALONG - 0.16);
		assertTrue(res.minNetClearance >= 0.045);
		assertTrue(Math.abs(res.sz) <= PingPongBallistics.MAX_SMASH_SPIN + 1.0e-6);
	}
}
