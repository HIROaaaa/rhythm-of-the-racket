package io.github.hiroaaaa.ballsports.sport.pingpong.physics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 纯 Java 单元测试：乒乓球回合合法性、未落台出台出界实时判负锁与凌空截击犯规裁决。
 */
public class PingPongRallyRulesTest {
	@Test
	void liveTossAndIncomingBallBlockAnotherServeWithoutLockingAdjacentTables() {
		java.util.UUID a = java.util.UUID.randomUUID(), b = java.util.UUID.randomUUID();
		assertTrue(PingPongRallyRules.blocksServe(a, a, b, false, null, null, 100));
		assertTrue(PingPongRallyRules.blocksServe(a, b, a, false, null, null, 100));
		assertTrue(PingPongRallyRules.blocksServe(a, b, b, true, null, null, 100));
		assertTrue(PingPongRallyRules.blocksServe(a, b, b, false, 1, 1, 100));
		assertTrue(PingPongRallyRules.blocksServe(a, b, b, false, null, null, 4));
		assertFalse(PingPongRallyRules.blocksServe(a, b, b, false, 1, 2, 4));
		assertFalse(PingPongRallyRules.blocksServe(a, b, b, false, null, null, 100));
	}

	@Test
	void recoveryRequiresFinishedPersonalBall() {
		java.util.UUID a = java.util.UUID.randomUUID(), b = java.util.UUID.randomUUID();
		assertFalse(PingPongRallyRules.canRecover(a, a, false, false, false));
		assertFalse(PingPongRallyRules.canRecover(a, b, true, false, false));
		assertFalse(PingPongRallyRules.canRecover(a, a, true, true, true));
		assertTrue(PingPongRallyRules.canRecover(a, a, true, false, false));
		assertTrue(PingPongRallyRules.canRecover(a, a, false, true, false));
	}


	private static final double TABLE_Y = 1.0;
	private static final double HALF_ALONG = 2.5;
	private static final double HALF_ACROSS = 1.5;
	private static final double BALL_R = 0.08;

	@Test
	public void testInFlightOutOfBoundsResolvesImmediatelyPastEndlineAndSideline() {
		assertEquals(PingPongRallyRules.InFlightOutcome.CONTINUE,
				PingPongRallyRules.evaluateInFlightOutOfBounds(
						false, false, -1, 0, 0,
						1.90, 0.20, TABLE_Y + 0.15,
						0.45, 0.02, TABLE_Y, HALF_ALONG, HALF_ACROSS, BALL_R));

		// +1 方击球者击往 -1 半台但未落台已飞越端线（relU = -2.85, -halfAlong = -2.5）
		assertEquals(PingPongRallyRules.InFlightOutcome.STRIKER_OOB_FAULT,
				PingPongRallyRules.evaluateInFlightOutOfBounds(
						false, false, 1, 0, 0,
						-2.85, 0.10, TABLE_Y + 0.05,
						-0.55, 0.0, TABLE_Y, HALF_ALONG, HALF_ACROSS, BALL_R));

		// -1 方击出的侧旋球未落台即横越边线外侧并向外飞
		assertEquals(PingPongRallyRules.InFlightOutcome.STRIKER_OOB_FAULT,
				PingPongRallyRules.evaluateInFlightOutOfBounds(
						false, false, -1, 0, 0,
						1.20, 1.88, TABLE_Y + 0.10,
						0.35, 0.18, TABLE_Y, HALF_ALONG, HALF_ACROSS, BALL_R));

		// 若已在对方半台有效弹跳（receiverTableBounces == 1），即使飞出端线后仍可由接球方合法拉回
		assertEquals(PingPongRallyRules.InFlightOutcome.CONTINUE,
				PingPongRallyRules.evaluateInFlightOutOfBounds(
						false, false, -1, 0, 1,
						3.10, 0.10, TABLE_Y + 0.20,
						0.45, 0.0, TABLE_Y, HALF_ALONG, HALF_ACROSS, BALL_R));
	}

	@Test
	public void testMidAirInterceptionOutsideTableNeverCancelsStrikerFaultAndLocksDeadBall() {
		// -1 方击出的球未弹跳即飞出 +1 半台端线外（relU = 2.95），+1 方玩家挥拍拦截
		PingPongRallyRules.HitAttemptVerdict verdict = PingPongRallyRules.judgePreHitAttempt(
				false, false, false,
				-1, 1, 0, 0,
				2.95, 0.15, HALF_ALONG, HALF_ACROSS, BALL_R);
		assertEquals(PingPongRallyRules.HitAttemptVerdict.FAULT_STRIKER_OOB, verdict);

		// 判负后进入 pointResolved=true 死球锁：任何后续滞后挥拍必须静默拒绝，绝不复活回合
		assertEquals(PingPongRallyRules.HitAttemptVerdict.REJECT_DEAD_BALL,
				PingPongRallyRules.judgePreHitAttempt(
						false, true, false,
						-1, 1, 0, 0,
						2.95, 0.15, HALF_ALONG, HALF_ACROSS, BALL_R));
	}

	@Test
	public void testMidAirVolleyInsideTableFaultsInterceptor() {
		PingPongRallyRules.HitAttemptVerdict verdict = PingPongRallyRules.judgePreHitAttempt(
				false, false, false,
				-1, 1, 0, 0,
				1.10, 0.25, HALF_ALONG, HALF_ACROSS, BALL_R);
		assertEquals(PingPongRallyRules.HitAttemptVerdict.FAULT_RECEIVER_VOLLEY, verdict);
	}

	@Test
	public void testLateHitAfterDoubleBounceAndConsecutiveDoubleHit() {
		assertEquals(PingPongRallyRules.HitAttemptVerdict.FAULT_RECEIVER_DOUBLE_BOUNCE,
				PingPongRallyRules.judgePreHitAttempt(
						false, false, false,
						-1, 1, 0, 2,
						2.20, 0.0, HALF_ALONG, HALF_ACROSS, BALL_R));

		assertEquals(PingPongRallyRules.HitAttemptVerdict.FAULT_STRIKER_DOUBLE_HIT,
				PingPongRallyRules.judgePreHitAttempt(
						false, false, false,
						-1, -1, 0, 1,
						1.20, 0.0, HALF_ALONG, HALF_ACROSS, BALL_R));
	}

	@Test
	public void testLegalServeAndLegalOneBounceReturnFromBehindEndline() {
		assertEquals(PingPongRallyRules.HitAttemptVerdict.ALLOW_SERVE,
				PingPongRallyRules.judgePreHitAttempt(
						true, false, false,
						0, -1, 0, 0,
						-2.65, 0.0, HALF_ALONG, HALF_ACROSS, BALL_R));

		// 已在 +1 半台合法弹跳 1 次，即使球退到台后 relU = 3.25，接球方也可正常远台拉回
		assertEquals(PingPongRallyRules.HitAttemptVerdict.ALLOW_RETURN,
				PingPongRallyRules.judgePreHitAttempt(
						false, false, false,
						-1, 1, 0, 1,
						3.25, -0.40, HALF_ALONG, HALF_ACROSS, BALL_R));
		assertFalse(PingPongRallyRules.isWithinTableXZ(3.25, 0.0, HALF_ALONG, HALF_ACROSS, BALL_R));
		assertTrue(PingPongRallyRules.isWithinTableXZ(2.55, 1.55, HALF_ALONG, HALF_ACROSS, BALL_R));
	}

	@Test
	public void testRisingLowBallReturnFromBehindOwnEndlineContinuesWhileFallingFaults() {
		// -1 方在己方端线后（relU = -2.80）拉起低球弧圈（ballY 低于台面 0.35 格，正向对方半台且上升 velY = +0.18）
		assertEquals(PingPongRallyRules.InFlightOutcome.CONTINUE,
				PingPongRallyRules.evaluateInFlightOutOfBounds(
						false, false, -1, 0, 0,
						-2.80, 0.10, TABLE_Y - 0.35,
						0.55, 0.18, 0.0,
						TABLE_Y, HALF_ALONG, HALF_ACROSS, BALL_R));

		// 同位置但球在下坠（velY = -0.10）仍应立即判出台失分
		assertEquals(PingPongRallyRules.InFlightOutcome.STRIKER_OOB_FAULT,
				PingPongRallyRules.evaluateInFlightOutOfBounds(
						false, false, -1, 0, 0,
						-2.80, 0.10, TABLE_Y - 0.35,
						0.55, -0.10, 0.0,
						TABLE_Y, HALF_ALONG, HALF_ACROSS, BALL_R));

		// 球已坠落到台面下超过 0.85 格（几乎着地）即使微升也不再豁免
		assertEquals(PingPongRallyRules.InFlightOutcome.STRIKER_OOB_FAULT,
				PingPongRallyRules.evaluateInFlightOutOfBounds(
						false, false, -1, 0, 0,
						-2.80, 0.10, TABLE_Y - 0.95,
						0.55, 0.18, 0.0,
						TABLE_Y, HALF_ALONG, HALF_ACROSS, BALL_R));
	}
}
