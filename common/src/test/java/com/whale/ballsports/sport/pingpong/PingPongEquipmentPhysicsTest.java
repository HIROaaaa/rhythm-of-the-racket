package com.whale.ballsports.sport.pingpong;

import com.whale.ballsports.sport.pingpong.equipment.BladeType;
import com.whale.ballsports.sport.pingpong.equipment.PaddleConfig;
import com.whale.ballsports.sport.pingpong.equipment.RubberType;
import com.whale.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import com.whale.ballsports.sport.pingpong.physics.PingPongSpinPhysics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure-Java verification of Stage 2 rubbers (5 types), famous blades (7 models & passives),
 * dual-sided twiddling, re-rubbering, and spin-reversal rallies.
 */
public class PingPongEquipmentPhysicsTest {

	@Test
	void fiveRubbersExhibitDistinctPhysicalSpecializations() {
		assertEquals(5, RubberType.values().length);
		assertTrue(RubberType.INVERTED.spinGenMul > RubberType.SHORT_PIPS.spinGenMul);
		assertTrue(RubberType.SHORT_PIPS.speedMul > RubberType.INVERTED.speedMul);
		assertTrue(RubberType.MEDIUM_PIPS.sinkBiasOut >= 0.09);
		assertTrue(RubberType.LONG_PIPS.wobbleOut > 0.05 && RubberType.LONG_PIPS.spinReverseFactor < -0.80);
		assertTrue(RubberType.ANTI_SPIN.spinSensitivity < 0.25 && RubberType.ANTI_SPIN.incomingSpeedDamping >= 0.30);
	}

	@Test
	void allSevenBladesAndPassivesDifferentiateCleanly() {
		assertEquals(7, BladeType.values().length);

		PaddlePhysicsProfile visSlow = BladeType.VISCARIA.buildProfile(RubberType.INVERTED, 0.5, false, true, false, false, false, 0.25);
		PaddlePhysicsProfile visFast = BladeType.VISCARIA.buildProfile(RubberType.INVERTED, 0.5, false, true, false, false, false, 0.62);
		assertTrue(visFast.speedMul() > visSlow.speedMul() && visFast.spinSensitivity() < visSlow.spinSensitivity());

		PaddlePhysicsProfile fzdLow = BladeType.FAN_ZHENDONG_ALC.buildProfile(RubberType.INVERTED, 0.4, true, false, false, false, false, 0.3);
		PaddlePhysicsProfile fzdHigh = BladeType.FAN_ZHENDONG_ALC.buildProfile(RubberType.INVERTED, 0.85, true, false, false, false, false, 0.3);
		assertTrue(fzdHigh.speedMul() > fzdLow.speedMul() && fzdHigh.spinGenMul() > fzdLow.spinGenMul());

		PaddlePhysicsProfile hl5Drive = BladeType.HURRICANE_LONG_5.buildProfile(RubberType.INVERTED, 0.45, false, true, false, false, false, 0.3);
		PaddlePhysicsProfile hl5Loop = BladeType.HURRICANE_LONG_5.buildProfile(RubberType.INVERTED, 0.75, true, false, false, false, false, 0.3);
		assertTrue(hl5Loop.spinGenMul() > hl5Drive.spinGenMul() && hl5Loop.arcBonus() > hl5Drive.arcBonus());

		PaddlePhysicsProfile clipperPips = BladeType.STIGA_CLIPPER.buildProfile(RubberType.SHORT_PIPS, 0.6, false, true, false, false, false, 0.3);
		assertTrue(clipperPips.cooldownMul() < 0.85 && clipperPips.sinkBiasOut() > 0.10);

		PaddlePhysicsProfile mizNear = BladeType.MIZUTANI_JUN_ZLC.buildProfile(RubberType.INVERTED, 0.6, true, false, false, false, false, 0.3);
		PaddlePhysicsProfile mizFar = BladeType.MIZUTANI_JUN_ZLC.buildProfile(RubberType.INVERTED, 0.6, true, false, false, false, true, 0.3);
		assertTrue(mizFar.speedMul() > mizNear.speedMul() && mizFar.arcBonus() > mizNear.arcBonus());

		PaddlePhysicsProfile szlc = BladeType.SUPER_ZLC.buildProfile(RubberType.INVERTED, 0.6, true, false, false, false, false, 0.3);
		assertTrue(szlc.hitRadiusMul() >= 1.15);

		PaddlePhysicsProfile jooChop = BladeType.JOO_SAEHYUK.buildProfile(RubberType.LONG_PIPS, 0.5, false, false, false, true, false, 0.6);
		assertTrue(jooChop.incomingSpeedDamping() >= 0.45 && jooChop.spinReverseFactor() <= -0.95);
	}

	@Test
	void dualSidedTwiddlingAndReRubberingTransformActiveProfile() {
		PaddleConfig initial = new PaddleConfig(
				BladeType.VISCARIA, RubberType.INVERTED, RubberType.LONG_PIPS, PaddleConfig.SIDE_FOREHAND_RED);
		assertEquals(RubberType.INVERTED, initial.activeRubber());
		assertEquals(RubberType.LONG_PIPS, initial.inactiveRubber());

		PaddleConfig twiddled = initial.twiddled();
		assertTrue(twiddled.isBackhandSideActive());
		assertEquals(RubberType.LONG_PIPS, twiddled.activeRubber());
		assertEquals(RubberType.INVERTED, twiddled.inactiveRubber());

		PaddlePhysicsProfile fhProf = initial.resolveProfile(0.75, true, false, false, false, false, 0.55);
		PaddlePhysicsProfile bhProf = twiddled.resolveProfile(0.50, false, true, false, false, false, 0.55);

		PingPongSpinPhysics.ReceiveContactResult fhOut = PingPongSpinPhysics.resolveReceiveContact(
				0.55, 1.2F, 0.0F, 0.8F, 0.0F, 0.75, false, fhProf, 0.25);
		PingPongSpinPhysics.ReceiveContactResult bhOut = PingPongSpinPhysics.resolveReceiveContact(
				0.55, 1.2F, 0.0F, 0.2F, 0.0F, 0.45, true, bhProf, 0.0);

		assertTrue(fhOut.outTopSpin > 0.90F, "Forehand Inverted should drive strong topspin");
		assertTrue(bhOut.outTopSpin < -0.80F, "Twiddled Long Pips should reverse incoming +1.2 topspin to heavy backspin");
		assertTrue(bhOut.outWobbleAmp >= 0.06F);

		PaddleConfig replaced = twiddled.withRubberOnActiveSide(RubberType.ANTI_SPIN);
		assertNotEquals(twiddled, replaced);
		assertEquals(BladeType.VISCARIA, replaced.blade());
		assertEquals(RubberType.INVERTED, replaced.forehandRubber());
		assertEquals(RubberType.ANTI_SPIN, replaced.backhandRubber());
	}

	@Test
	void customPaddleUnifiesBaseClassAndFixesRedBlackFaceTinting() {
		assertTrue(com.whale.ballsports.sport.pingpong.item.PingPongPaddleItem.class.isAssignableFrom(
				com.whale.ballsports.sport.pingpong.item.CustomPingPongPaddleItem.class));

		int[] fhTints = com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.resolveFaceTints(false, 1);
		assertEquals(1, fhTints[0], "Forehand red rubber face must carry tintIndex 1");
		assertEquals(-1, fhTints[1], "Backhand black rubber face must stay untinted charcoal (-1)");

		int[] bhTints = com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.resolveFaceTints(true, 1);
		assertEquals(-1, bhTints[0], "Twiddled black rubber front face must stay untinted charcoal (-1)");
		assertEquals(1, bhTints[1], "Twiddled red rubber back face must carry tintIndex 1 instead of white");

		int redTint = com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.customItemColor(null, 1);
		assertEquals(0xFF000000 | com.whale.ballsports.sport.pingpong.item.PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR, redTint);
		assertNotEquals(-1, redTint);
		assertNotEquals(0xFFFFFFFF, redTint);

		// 拍柄着色管线与 3D FL 放样几何体全面校验
		assertEquals(0xFF332211, com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.packAbgr(0x112233));

		float[][] slices = com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.FL_SLICES;
		assertEquals(7, slices.length);
		for (int i = 0; i + 1 < slices.length; i++) {
			assertTrue(slices[i][0] < slices[i + 1][0], "FL loft slice Y must be strictly increasing");
		}
		assertTrue(slices[0][1] > slices[4][1], "FL butt flare width must exceed waist width");
		assertTrue(slices[4][2] > com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HEAD_TOTAL_THICK,
				"FL handle thickness must clearly exceed 5-layer blade head thickness (0.90px)");
		assertTrue(Math.abs(slices[6][2] - com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.CORE_HALF * 2.0F) <= 0.06F,
				"FL top slice must close smoothly onto wood core thickness");

		assertTrue(com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.paletteForBlade(BladeType.JOO_SAEHYUK).oversizedDefHead);
		assertTrue(com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.paletteForBlade(BladeType.STIGA_CLIPPER).clRedPly);

		java.util.Set<String> distinctSignatures = new java.util.HashSet<>();
		for (BladeType blade : BladeType.values()) {
			com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HandlePalette pal =
					com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.paletteForBlade(blade);
			distinctSignatures.add(pal.outerColor + ":" + pal.stripeColor + ":" + pal.centerColor);

			final int[] quadCount = {0};
			final int[] rubberTintQuads = {0};
			final int[] handleTintZeroQuads = {0};
			final float[] minY = {Float.MAX_VALUE};
			final float[] maxY = {-Float.MAX_VALUE};
			final float[] minRubberY = {Float.MAX_VALUE};

			com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.emitFullGeometry(pal, 1, false, false,
					(uv, dir, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, tintIndex) -> {
						quadCount[0]++;
						float[] coords = {x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3};
						for (float c : coords) {
							assertTrue(Float.isFinite(c), "Vertex coordinate must be finite");
						}
						float ax = x2 - x0, ay = y2 - y0, az = z2 - z0;
						float bx = x3 - x1, by = y3 - y1, bz = z3 - z1;
						float cx = ay * bz - az * by;
						float cy = az * bx - ax * bz;
						float cz = ax * by - ay * bx;
						float crossLenSq = cx * cx + cy * cy + cz * cz;
						assertTrue(crossLenSq > 1.0e-8F, "Non-degenerate quad required for valid normal");

						float qMinY = Math.min(Math.min(y0, y1), Math.min(y2, y3));
						float qMaxY = Math.max(Math.max(y0, y1), Math.max(y2, y3));
						minY[0] = Math.min(minY[0], qMinY);
						maxY[0] = Math.max(maxY[0], qMaxY);

						if (tintIndex == 0) {
							handleTintZeroQuads[0]++;
						}
						if (tintIndex == 1) {
							rubberTintQuads[0]++;
							minRubberY[0] = Math.min(minRubberY[0], qMinY);
						}
					});

			assertTrue(quadCount[0] > 150, "Expected rich 3D FL loft + 5-layer head quad count (>150) for " + blade);
			assertEquals(0, handleTintZeroQuads[0], "Custom blade must use explicit ABGR vertex color without tintIndex 0: " + blade);
			assertTrue(rubberTintQuads[0] > 0, "Red rubber face must carry tintIndex 1: " + blade);
			assertTrue(minY[0] >= 0.17F && maxY[0] <= 15.76F, "Model bounds Y out of expected range for " + blade);
			assertTrue(minRubberY[0] >= com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.RUBBER_CUT_Y - 1.0e-3F,
					"Rubber quads must start flat at RUBBER_CUT_Y (6.34) leaving bare wood wings below");
		}
		assertEquals(7, distinctSignatures.size(), "All 7 blades must have distinct handle colorway tuples");

		final int[] classicHandleTintCount = {0};
		com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.emitFullGeometry(
				com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.paletteForBlade(BladeType.VISCARIA),
				-1, true, true,
				(uv, dir, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, tintIndex) -> {
					if (tintIndex == 0) {
						classicHandleTintCount[0]++;
					}
				});
		assertTrue(classicHandleTintCount[0] > 0, "Dyed handle path must emit tintIndex 0 only for center stripe");
	}
}
