package io.github.hiroaaaa.ballsports.sport.pingpong.physics;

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

	@Test
	public void testGuaranteedSmashAt50PercentTo1000PercentWithLowOriginAndAdverseLongPipsSpin() {
		double[] desiredSpeeds = {0.775, 1.55, 3.10, 7.75, 15.50}; // 50%, 100%, 200%, 500%, 1000%
		double[] originsY = {TABLE_Y - 0.18, TABLE_Y + 0.05, TABLE_Y + 0.65};
		double[] backspins = {-8.5, 0.0, 8.5};
		double[] sidespins = {-4.5, 4.5};
		double[] targetWs = {-HALF_ACROSS + 0.05, 0.0, HALF_ACROSS - 0.05};

		for (int sIdx = 0; sIdx < desiredSpeeds.length; sIdx++) {
			double desiredSpeed = desiredSpeeds[sIdx];
			for (int yIdx = 0; yIdx < originsY.length; yIdx++) {
				for (int bIdx = 0; bIdx < backspins.length; bIdx++) {
					for (int sideIdx = 0; sideIdx < sidespins.length; sideIdx++) {
						double targetW = targetWs[(sIdx + yIdx + bIdx + sideIdx) % targetWs.length];
						PingPongBallistics.SmashSolveResult res = PingPongBallistics.solveClosedLoopSmash(
								-2.40, originsY[yIdx], 0.30,
								0.0, TABLE_Y, 0.0,
								HALF_ALONG, HALF_ACROSS, NET_HEIGHT,
								PingPongBallistics.PhysicsParams.STANDARD, false,
								1.0, 0.0, 0.0, 1.0,
								1.80, targetW,
								0.0, sidespins[sideIdx], backspins[bIdx],
								desiredSpeed, desiredSpeed * 0.45, desiredSpeed,
								HIT_NUDGE, HIT_LIFT);
						assertNotNull(res, "Smash must solve at desiredSpeed=" + desiredSpeed
								+ " originY=" + originsY[yIdx] + " spin=" + backspins[bIdx]);
						assertTrue(res.minNetClearance >= 0.03,
								"Smash must clear net: speed=" + desiredSpeed + " clear=" + res.minNetClearance);
						assertTrue(res.landU >= 0.35 && res.landU <= HALF_ALONG - 0.16,
								"Smash must land inside opp end: speed=" + desiredSpeed + " landU=" + res.landU);
						assertTrue(Math.abs(res.landW) <= HALF_ACROSS - 0.16,
								"Smash must land inside sidelines: speed=" + desiredSpeed + " landW=" + res.landW);
					}
				}
			}
		}
	}

	@Test
	public void testMaidClosedLoopSidespinServesAlwaysBounceTwiceAcrossOrientationsSpeedsAndRubbers() {
		double[][] axes = {
				{1.0, 0.0, 0.0, 1.0},   // East-West table (+X forward, +Z right)
				{0.0, -1.0, 1.0, 0.0}   // North-South table (-Z forward, +X right)
		};
		float[][] spinProfiles = {
				{0.0F, -0.85F},   // Left sidespin
				{0.0F, 0.85F},    // Right sidespin
				{-0.65F, -0.95F}, // Strong sidespin-backspin (left)
				{-0.65F, 0.95F},  // Strong sidespin-backspin (right)
				{0.55F, -0.95F},  // Strong sidespin-topspin (left)
				{0.55F, 0.95F}    // Strong sidespin-topspin (right)
		};
		double[] speedMults = {0.50, 1.00, 1.50, 2.00};
		double[] spinGenMuls = {1.00, 1.42}; // Standard paddle vs high-spin Inverted custom rubber
		double[] originYs = {TABLE_Y + 0.05, TABLE_Y + 0.48};
		double[] targetWs = {-HALF_ACROSS + 0.30, 0.0, HALF_ACROSS - 0.30};

		for (int ai = 0; ai < axes.length; ai++) {
			double oppDirX = axes[ai][0];
			double oppDirZ = axes[ai][1];
			double oppRightX = axes[ai][2];
			double oppRightZ = axes[ai][3];
			for (int si = 0; si < spinProfiles.length; si++) {
				for (int mi = 0; mi < speedMults.length; mi++) {
					for (int gi = 0; gi < spinGenMuls.length; gi++) {
						float top = PingPongSpinPhysics.clampSpin(spinProfiles[si][0] * spinGenMuls[gi]);
						float side = PingPongSpinPhysics.clampSpin(spinProfiles[si][1] * spinGenMuls[gi]);
						double desiredSpeed = 0.41 * speedMults[mi];
						double rawOriginY = originYs[(si + mi + gi) % originYs.length];
						double targetW = targetWs[(ai + si + mi) % targetWs.length];
						double originX = oppDirX * -2.65 + oppRightX * 0.35;
						double originZ = oppDirZ * -2.65 + oppRightZ * 0.35;

						PingPongBallistics.ServeSolveResult res = PingPongBallistics.solveClosedLoopServe(
								originX, rawOriginY, originZ,
								0.0, TABLE_Y, 0.0,
								HALF_ALONG, HALF_ACROSS, NET_HEIGHT,
								PingPongBallistics.PhysicsParams.STANDARD, false,
								oppDirX, oppDirZ, oppRightX, oppRightZ,
								1.35, targetW,
								top, side, gi == 1 ? 0.02F : 0.0F, gi == 1 ? 0.03F : 0.0F,
								desiredSpeed, false,
								HIT_NUDGE, HIT_LIFT);

						assertNotNull(res, "Serve solver must return non-null for profile=" + si
								+ " speedMult=" + speedMults[mi] + " spinGen=" + spinGenMuls[gi]);

						double horiz = Math.hypot(res.vx, res.vz);
						double yawRad = Math.atan2(res.vz, res.vx);
						double elevDeg = Math.toDegrees(Math.atan2(res.vy, horiz));
						double safeY = PingPongBallistics.clampServeSafeOriginY(rawOriginY, TABLE_Y, false);
						PingPongBallistics.ServeSolveResult verified = PingPongBallistics.evaluateServeCandidate(
								originX, safeY, originZ,
								0.0, TABLE_Y, 0.0,
								HALF_ALONG, HALF_ACROSS, TABLE_Y + NET_HEIGHT,
								PingPongBallistics.PhysicsParams.STANDARD, false,
								oppDirX, oppDirZ, oppRightX, oppRightZ,
								1.35, res.bounce2W,
								res.topSpin, res.sideSpin, res.wobbleAmp, res.sinkBias,
								res.speed(), yawRad, elevDeg,
								-0.18, 0.04, false, HIT_NUDGE, HIT_LIFT);

						assertNotNull(verified, "Solved serve must verify 2-bounce trajectory for profile=" + si);
						assertTrue(verified.minNetClearance >= 0.04,
								"Serve must clear net cleanly: clear=" + verified.minNetClearance);
						assertTrue(verified.bounce1U >= -(HALF_ALONG - 0.22) && verified.bounce1U <= -0.18,
								"Bounce 1 must land in server half: b1U=" + verified.bounce1U);
						assertTrue(Math.abs(verified.bounce1W) <= HALF_ACROSS - 0.22,
								"Bounce 1 must stay inside sidelines: b1W=" + verified.bounce1W);
						assertTrue(verified.bounce2U >= 0.30 && verified.bounce2U <= HALF_ALONG - 0.20,
								"Bounce 2 must land inside receiver half: b2U=" + verified.bounce2U);
						assertTrue(Math.abs(verified.bounce2W) <= HALF_ACROSS - 0.20,
								"Bounce 2 must stay inside receiver sidelines: b2W=" + verified.bounce2W);
					}
				}
			}
		}

		// Doubles diagonal corner serve + extreme backspin/sidespin smooth attenuation test
		PingPongBallistics.ServeSolveResult doublesRes = PingPongBallistics.solveClosedLoopServe(
				-2.65, TABLE_Y + 0.30, 0.55,
				0.0, TABLE_Y, 0.0,
				HALF_ALONG, HALF_ACROSS, NET_HEIGHT,
				PingPongBallistics.PhysicsParams.STANDARD, false,
				1.0, 0.0, 0.0, 1.0,
				1.45, -1.25,
				-1.35F, 1.40F, 0.06F, 0.08F,
				0.41, true, HIT_NUDGE, HIT_LIFT);
		assertNotNull(doublesRes);
		assertTrue(doublesRes.bounce1U < -0.15 && doublesRes.bounce1W >= -0.05);
		assertTrue(doublesRes.bounce2U >= 0.30 && doublesRes.bounce2U <= HALF_ALONG - 0.20);
		assertTrue(doublesRes.bounce2W <= 0.05 && Math.abs(doublesRes.bounce2W) <= HALF_ACROSS - 0.20);
	}

	@Test
	public void testPlayerAssistedServeAcrossAllRubbersSpinsOrientationsAnd50To300PercentSpeeds() {
		double[][] axes = {
				{1.0, 0.0, 0.0, 1.0},   // 东西朝向
				{0.0, -1.0, 1.0, 0.0}   // 南北朝向
		};
		// 覆盖：平击、强上旋、强下旋、左侧旋、右侧旋、侧上、侧下
		float[][] strokeSpins = {
				{0.0F, 0.0F},
				{0.45F, 0.0F},
				{-0.95F, 0.0F},
				{0.0F, -0.90F},
				{0.0F, 0.90F},
				{0.40F, -0.85F},
				{-0.70F, 0.85F}
		};
		// 覆盖普通拍及全部 5 款胶皮参数 [spinGenMul, speedMul, wobble, sinkBias]
		double[][] rubberProfiles = {
				{1.00, 1.00, 0.000, 0.000}, // 普通拍 / Baseline
				{1.42, 1.06, 0.000, 0.000}, // 反胶 (High Spin Inverted)
				{0.72, 1.12, 0.015, 0.055}, // 正胶 (Short Pips)
				{0.62, 1.04, 0.032, 0.095}, // 生胶 (Medium Pips - 高下沉)
				{0.35, 0.84, 0.065, 0.045}, // 长胶 (Long Pips - 强晃)
				{0.25, 0.78, 0.012, 0.085}  // 防弧胶 (Anti-Spin)
		};
		double[] speedPcts = {0.50, 1.00, 1.50, 2.00, 3.00};
		// 覆盖玩家不同站位与抛球击球点 [originU, originY]
		double[][] origins = {
				{-2.20, TABLE_Y + 0.72}, // 玩家标准抛球贴近底线起击
				{-2.65, TABLE_Y + 0.34}, // 低点起击
				{-1.85, TABLE_Y + 0.50}  // 上前接抛起击
		};

		int totalCases = 0;
		for (int ai = 0; ai < axes.length; ai++) {
			double oppDirX = axes[ai][0];
			double oppDirZ = axes[ai][1];
			double oppRightX = axes[ai][2];
			double oppRightZ = axes[ai][3];
			for (int ri = 0; ri < rubberProfiles.length; ri++) {
				double spinGen = rubberProfiles[ri][0];
				double equipSpd = rubberProfiles[ri][1];
				float wobble = (float) rubberProfiles[ri][2];
				float baseSink = (float) rubberProfiles[ri][3];
				for (int si = 0; si < strokeSpins.length; si++) {
					float top = PingPongSpinPhysics.clampSpin(strokeSpins[si][0] * spinGen);
					float side = PingPongSpinPhysics.clampSpin(strokeSpins[si][1] * spinGen);
					float sink = Math.abs(top) < 0.45F ? baseSink : baseSink * 0.30F;
					for (int pi = 0; pi < speedPcts.length; pi++) {
						double desiredSpd = 0.42 * equipSpd * speedPcts[pi];
						double[] orig = origins[(ri + si + pi) % origins.length];
						double originX = oppDirX * orig[0] + oppRightX * 0.25;
						double originZ = oppDirZ * orig[0] + oppRightZ * 0.25;
						double targetU = (si == 2 || si == 6) ? 0.85 : 1.55;
						double targetW = (si == 3 || si == 5) ? -0.75 : (si == 4 || si == 6 ? 0.75 : 0.15);

						PingPongBallistics.ServeSolveResult res = PingPongBallistics.solveClosedLoopServe(
								originX, orig[1], originZ,
								0.0, TABLE_Y, 0.0,
								HALF_ALONG, HALF_ACROSS, NET_HEIGHT,
								PingPongBallistics.PhysicsParams.STANDARD, false,
								oppDirX, oppDirZ, oppRightX, oppRightZ,
								targetU, targetW,
								top, side, wobble, sink,
								desiredSpd, false, HIT_NUDGE, HIT_LIFT);

						assertNotNull(res, "Player assisted serve failed: rubber=" + ri
								+ " spin=" + si + " speedPct=" + speedPcts[pi]);

						double horiz = Math.hypot(res.vx, res.vz);
						double yawRad = Math.atan2(res.vz, res.vx);
						double elevDeg = Math.toDegrees(Math.atan2(res.vy, horiz));
						double safeY = PingPongBallistics.clampServeSafeOriginY(orig[1], TABLE_Y, false);
						PingPongBallistics.ServeSolveResult verified = PingPongBallistics.evaluateServeCandidate(
								originX, safeY, originZ,
								0.0, TABLE_Y, 0.0,
								HALF_ALONG, HALF_ACROSS, TABLE_Y + NET_HEIGHT,
								PingPongBallistics.PhysicsParams.STANDARD, false,
								oppDirX, oppDirZ, oppRightX, oppRightZ,
								targetU, res.bounce2W,
								res.topSpin, res.sideSpin, res.wobbleAmp, res.sinkBias,
								res.speed(), yawRad, elevDeg,
								-0.18, 0.055, false, HIT_NUDGE, HIT_LIFT);

						assertNotNull(verified, "Player serve trajectory invalid: rubber=" + ri + " spin=" + si);
						assertTrue(verified.minNetClearance >= 0.06,
								"Player serve net clearance too low (" + verified.minNetClearance + ") at rubber=" + ri);
						assertTrue(verified.bounce1U >= -(HALF_ALONG - 0.22) && verified.bounce1U <= -0.18,
								"Player serve Bounce 1 out of own half: " + verified.bounce1U);
						assertTrue(Math.abs(verified.bounce1W) <= HALF_ACROSS - 0.22,
								"Player serve Bounce 1 sideline error: " + verified.bounce1W);
						assertTrue(verified.bounce2U >= 0.28 && verified.bounce2U <= HALF_ALONG - 0.20,
								"Player serve Bounce 2 out of opp half: " + verified.bounce2U);
						assertTrue(Math.abs(verified.bounce2W) <= HALF_ACROSS - 0.20,
								"Player serve Bounce 2 sideline error: " + verified.bounce2W);
						totalCases++;
					}
				}
			}
		}
		assertTrue(totalCases == 2 * 6 * 7 * 5);
	}
}
