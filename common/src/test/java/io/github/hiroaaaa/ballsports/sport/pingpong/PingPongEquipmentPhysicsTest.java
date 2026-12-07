package io.github.hiroaaaa.ballsports.sport.pingpong;

import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.BladeType;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleConfig;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PaddleProfileResolver;
import io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RubberType;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongSpinPhysics;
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
		assertTrue(io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem.class.isAssignableFrom(
				io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem.class));

		int[] fhTints = io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.resolveFaceTints(false, 1);
		assertEquals(1, fhTints[0], "Forehand red rubber face must carry tintIndex 1");
		assertEquals(-1, fhTints[1], "Backhand black rubber face must stay untinted charcoal (-1)");

		int[] bhTints = io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.resolveFaceTints(true, 1);
		assertEquals(-1, bhTints[0], "Twiddled black rubber front face must stay untinted charcoal (-1)");
		assertEquals(1, bhTints[1], "Twiddled red rubber back face must carry tintIndex 1 instead of white");

		int redTint = io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.customItemColor(null, 1);
		assertEquals(0xFF000000 | io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem.CUSTOM_RED_RUBBER_COLOR, redTint);
		assertNotEquals(-1, redTint);
		assertNotEquals(0xFFFFFFFF, redTint);

		// 拍柄着色管线与 3D FL 放样几何体全面校验
		assertEquals(0xFF332211, io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.packAbgr(0x112233));

		float[][] slices = io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.FL_SLICES;
		assertEquals(7, slices.length);
		for (int i = 0; i + 1 < slices.length; i++) {
			assertTrue(slices[i][0] < slices[i + 1][0], "FL loft slice Y must be strictly increasing");
		}
		assertTrue(slices[0][1] > slices[4][1], "FL butt flare width must exceed waist width");
		assertTrue(slices[4][2] > io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.HEAD_TOTAL_THICK,
				"FL handle thickness must clearly exceed 5-layer blade head thickness (0.90px)");
		assertTrue(Math.abs(slices[6][2] - io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.CORE_HALF * 2.0F) <= 0.06F,
				"FL top slice must close smoothly onto wood core thickness");

		assertTrue(io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.paletteForBlade(BladeType.JOO_SAEHYUK).oversizedDefHead);
		assertTrue(io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.paletteForBlade(BladeType.STIGA_CLIPPER).clRedPly);

		java.util.Set<String> distinctSignatures = new java.util.HashSet<>();
		for (BladeType blade : BladeType.values()) {
			io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.HandlePalette pal =
					io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.paletteForBlade(blade);
			distinctSignatures.add(pal.outerColor + ":" + pal.stripeColor + ":" + pal.centerColor);

			final int[] quadCount = {0};
			final int[] rubberTintQuads = {0};
			final int[] handleTintZeroQuads = {0};
			final float[] minY = {Float.MAX_VALUE};
			final float[] maxY = {-Float.MAX_VALUE};
			final float[] minRubberY = {Float.MAX_VALUE};

			io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.emitFullGeometry(pal, 1, false, false,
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
			assertTrue(minRubberY[0] >= io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.RUBBER_CUT_Y - 1.0e-3F,
					"Rubber quads must start flat at RUBBER_CUT_Y (6.34) leaving bare wood wings below");
		}
		assertEquals(7, distinctSignatures.size(), "All 7 blades must have distinct handle colorway tuples");

		final int[] classicHandleTintCount = {0};
		io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.emitFullGeometry(
				io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.paletteForBlade(BladeType.VISCARIA),
				-1, true, true,
				(uv, dir, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, tintIndex) -> {
					if (tintIndex == 0) {
						classicHandleTintCount[0]++;
					}
				});
		assertTrue(classicHandleTintCount[0] > 0, "Dyed handle path must emit tintIndex 0 only for center stripe");
	}

	@Test
	void paddleBakedModelUvInterpolationBoundsAndOutwardNormalsPassAcrossAllVariants() {
		float[][] quadrants = {
				io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.UV_WHITE,
				io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.UV_RUBBER,
				io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.UV_WOOD_NEUTRAL,
				io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.UV_METAL
		};
		float[][] expectedNormBounds = {
				{0.0F, 0.0F, 0.5F, 0.5F},
				{0.5F, 0.0F, 1.0F, 0.5F},
				{0.0F, 0.5F, 0.5F, 1.0F},
				{0.5F, 0.5F, 1.0F, 1.0F}
		};
		float atlasMinU = 0.125F, atlasMaxU = 0.375F;
		float atlasMinV = 0.250F, atlasMaxV = 0.500F;
		for (int i = 0; i < quadrants.length; i++) {
			float[] q = quadrants[i];
			float[] exp = expectedNormBounds[i];
			float normU0 = (q[0] + 0.15F) / 16.0F;
			float normV0 = (q[1] + 0.15F) / 16.0F;
			float normU1 = (q[2] - 0.15F) / 16.0F;
			float normV1 = (q[3] - 0.15F) / 16.0F;
			assertTrue(normU0 > exp[0] && normU1 < exp[2] && normU0 < normU1,
					"Normalized U must stay strictly inside quadrant " + i);
			assertTrue(normV0 > exp[1] && normV1 < exp[3] && normV0 < normV1,
					"Normalized V must stay strictly inside quadrant " + i);

			float[] interp = io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.interpolateQuadUv(
					atlasMinU, atlasMaxU, atlasMinV, atlasMaxV, q);
			assertTrue(interp[0] >= atlasMinU && interp[2] <= atlasMaxU && interp[0] < interp[2],
					"Interpolated U must stay within [minU, maxU] for quadrant " + i);
			assertTrue(interp[1] >= atlasMinV && interp[3] <= atlasMaxV && interp[1] < interp[3],
					"Interpolated V must stay within [minV, maxV] for quadrant " + i);
		}

		java.util.List<io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.HandlePalette> palettes =
				new java.util.ArrayList<>();
		for (BladeType blade : BladeType.values()) {
			palettes.add(io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.paletteForBlade(blade));
		}
		palettes.add(io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.classicPalette());

		for (int pIdx = 0; pIdx < palettes.size(); pIdx++) {
			io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.HandlePalette pal = palettes.get(pIdx);
			boolean[] swappedOpts = (pIdx < BladeType.values().length) ? new boolean[]{false, true} : new boolean[]{false};
			boolean[] handleTintOpts = (pal == io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.classicPalette())
					? new boolean[]{false, true} : new boolean[]{false};
			for (boolean swapped : swappedOpts) {
				for (boolean tintHandle : handleTintOpts) {
					final int[] totalQuads = {0};
					final int[] frontRubberQuads = {0};
					final int[] backRubberQuads = {0};
					final int[] handleSideQuads = {0};
					final int[] handleBotQuads = {0};

					io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.emitFullGeometry(
							pal, 1, swapped, tintHandle,
							(uv, dir, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, tintIndex) -> {
								totalQuads[0]++;
								float[] coords = {x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3};
								for (float c : coords) {
									assertTrue(Float.isFinite(c), "Vertex coordinate must be finite");
									float norm = c / 16.0F;
									assertTrue(norm >= 0.0F && norm <= 1.0F,
											"Normalized model coordinate must lie in [0, 1], got " + norm);
								}

								float[] n = io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.computeQuadNormal(
										x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3);
								assertTrue(n[3] > 1.0e-6F, "Quad normal must be non-degenerate");
								net.minecraft.util.math.Direction resolved =
										io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.resolveQuadDirection(
												n[0], n[1], n[2], dir);
								assertEquals(resolved, dir, "Emitted Direction must match geometric outward normal");
								float dirDot = n[0] * dir.getOffsetX() + n[1] * dir.getOffsetY() + n[2] * dir.getOffsetZ();
								assertTrue(dirDot > 0.0F, "Geometric normal must agree with BakedQuad Direction");

								float[] qUv = io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.interpolateQuadUv(
										atlasMinU, atlasMaxU, atlasMinV, atlasMaxV, uv);
								int packedNorm = io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.packNormal(n[0], n[1], n[2]);
								int abgr = (tintIndex >= 0) ? -1
										: io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.packAbgr(rgb);
								int[] packed = io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.buildQuadVertexData(
										x0 / 16.0F, y0 / 16.0F, z0 / 16.0F,
										x1 / 16.0F, y1 / 16.0F, z1 / 16.0F,
										x2 / 16.0F, y2 / 16.0F, z2 / 16.0F,
										x3 / 16.0F, y3 / 16.0F, z3 / 16.0F,
										abgr, qUv[0], qUv[1], qUv[2], qUv[3], packedNorm);
								assertEquals(32, packed.length);
								assertEquals(Float.floatToRawIntBits(x0 / 16.0F), packed[0]);
								assertEquals(abgr, packed[3]);
								assertEquals(Float.floatToRawIntBits(qUv[0]), packed[4]);
								assertEquals(0, packed[6]);
								assertEquals(packedNorm, packed[7]);

								float cx = (x0 + x1 + x2 + x3) * 0.25F / 16.0F;
								float cy = (y0 + y1 + y2 + y3) * 0.25F / 16.0F;
								float cz = (z0 + z1 + z2 + z3) * 0.25F / 16.0F;
								float minQy = Math.min(Math.min(y0, y1), Math.min(y2, y3));
								float maxQy = Math.max(Math.max(y0, y1), Math.max(y2, y3));

								if (dir == net.minecraft.util.math.Direction.SOUTH
										&& minQy >= io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.RUBBER_CUT_Y - 1.0e-3F
										&& cz > 0.525F) {
									frontRubberQuads[0]++;
									assertTrue(n[2] > 0.9F, "Front rubber quad must face +Z");
								}
								if (dir == net.minecraft.util.math.Direction.NORTH
										&& minQy >= io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel.RUBBER_CUT_Y - 1.0e-3F
										&& cz < 0.475F) {
									backRubberQuads[0]++;
									assertTrue(n[2] < -0.9F, "Back rubber quad must face -Z");
								}
								if (maxQy <= 0.201F && dir == net.minecraft.util.math.Direction.DOWN) {
									handleBotQuads[0]++;
									assertTrue(n[1] < -0.9F, "Handle bottom cap must face -Y");
								}
								if (minQy >= 0.199F && maxQy <= 6.221F
										&& dir != net.minecraft.util.math.Direction.UP
										&& dir != net.minecraft.util.math.Direction.DOWN) {
									handleSideQuads[0]++;
									float radialDot = n[0] * (cx - 0.5F) + n[2] * (cz - 0.5F);
									assertTrue(radialDot > 0.0F,
											"FL handle side outward normal must point away from axis (0.5, 0.5), got " + radialDot
													+ " at cy=" + cy);
								}
							});

					assertTrue(totalQuads[0] > 150);
					assertTrue(frontRubberQuads[0] > 0 && backRubberQuads[0] > 0);
					assertTrue(handleSideQuads[0] > 50 && handleBotQuads[0] > 0);
				}
			}
		}
	}

	@Test
	void maidAndPlayerShareEquipmentPhysicsForehandBackhandAndSpinReversal() {
		// 经典拍走 BASELINE
		PaddlePhysicsProfile classicFh = PaddleProfileResolver.resolveForConfig(
				null, PlayerHand.FOREHAND, 0.70, true, false, false, false, false, 0.45);
		PaddlePhysicsProfile classicBh = PaddleProfileResolver.resolveForConfig(
				null, PlayerHand.BACKHAND, 0.70, true, false, false, false, false, 0.45);
		assertEquals(PaddlePhysicsProfile.BASELINE.speedMul(), classicFh.speedMul(), 1.0e-6);
		assertEquals(PaddlePhysicsProfile.BASELINE.spinGenMul(), classicBh.spinGenMul(), 1.0e-6);

		// 朱世赫（正手反胶 + 反手长胶）：正手与反手自动对应不同胶皮参数，且与玩家 activeSide 同源
		PaddleConfig jooDual = new PaddleConfig(
				BladeType.JOO_SAEHYUK, RubberType.INVERTED, RubberType.LONG_PIPS, PaddleConfig.SIDE_FOREHAND_RED);
		PaddlePhysicsProfile maidFh = PaddleProfileResolver.resolveForConfig(
				jooDual, PlayerHand.FOREHAND, 0.75, true, false, false, false, false, 0.55);
		PaddlePhysicsProfile playerActive = PaddleProfileResolver.resolveForConfig(
				jooDual, null, 0.75, true, false, false, false, false, 0.55);
		assertEquals(playerActive.speedMul(), maidFh.speedMul(), 1.0e-6);
		assertEquals(playerActive.spinGenMul(), maidFh.spinGenMul(), 1.0e-6);
		assertEquals(playerActive.spinReverseFactor(), maidFh.spinReverseFactor(), 1.0e-6);

		PaddlePhysicsProfile maidBhLongPips = PaddleProfileResolver.resolveForConfig(
				jooDual, PlayerHand.BACKHAND, 0.55, false, false, false, true, true, 0.65);
		assertTrue(maidBhLongPips.spinReverseFactor() < -0.80, "Maid backhand long pips must reverse spin");
		assertTrue(maidBhLongPips.wobbleOut() >= 0.06, "Maid backhand long pips must produce wobble");

		PingPongSpinPhysics.ReceiveContactResult fhOut = PingPongSpinPhysics.resolveReceiveContact(
				0.55, 1.2F, 0.0F, 0.85F, 0.0F, 0.75, false, maidFh, 0.35);
		PingPongSpinPhysics.ReceiveContactResult bhOut = PingPongSpinPhysics.resolveReceiveContact(
				0.55, 1.2F, 0.0F, 0.15F, 0.0F, 0.55, false, maidBhLongPips, 0.15);
		assertTrue(fhOut.outTopSpin > 0.85F, "Forehand Inverted should drive strong topspin");
		assertTrue(bhOut.outTopSpin < -0.80F, "Backhand Long Pips should reverse incoming +1.2 topspin to backspin");
		assertTrue(bhOut.outWobbleAmp >= 0.06F);

		// 尊重球拍当前倒板状态（SIDE_BACKHAND_BLACK）：正手与反手对应胶皮同步对调
		PaddleConfig twiddled = jooDual.twiddled();
		PaddlePhysicsProfile twiddledFh = PaddleProfileResolver.resolveForConfig(
				twiddled, PlayerHand.FOREHAND, 0.55, false, false, false, true, true, 0.65);
		PaddlePhysicsProfile twiddledBh = PaddleProfileResolver.resolveForConfig(
				twiddled, PlayerHand.BACKHAND, 0.75, true, false, false, false, false, 0.55);
		assertEquals(maidBhLongPips.spinReverseFactor(), twiddledFh.spinReverseFactor(), 1.0e-6);
		assertEquals(maidFh.spinGenMul(), twiddledBh.spinGenMul(), 1.0e-6);

		// 全 7 款底板 × 5 种胶皮均能无异常解析并展现五胶差异（正胶加速、生胶下沉、长胶反转、防弧卸力）
		for (BladeType blade : BladeType.values()) {
			PaddleConfig pipsAndAnti = new PaddleConfig(blade, RubberType.SHORT_PIPS, RubberType.ANTI_SPIN, PaddleConfig.SIDE_FOREHAND_RED);
			PaddlePhysicsProfile shortPipsProf = PaddleProfileResolver.resolveForConfig(
					pipsAndAnti, PlayerHand.FOREHAND, 0.65, false, true, false, false, false, 0.50);
			PaddlePhysicsProfile antiProf = PaddleProfileResolver.resolveForConfig(
					pipsAndAnti, PlayerHand.BACKHAND, 0.45, false, false, true, false, false, 0.80);
			assertTrue(shortPipsProf.speedMul() > antiProf.speedMul(), "Short Pips must rebound faster than Anti-Spin for " + blade);
			assertTrue(antiProf.incomingSpeedDamping() >= 0.30, "Anti-Spin must damp incoming speed for " + blade);
			assertTrue(shortPipsProf.sinkBiasOut() >= 0.08, "Short Pips must retain sink bias for " + blade);

			PaddleConfig medAndInverted = new PaddleConfig(blade, RubberType.MEDIUM_PIPS, RubberType.INVERTED, PaddleConfig.SIDE_FOREHAND_RED);
			PaddlePhysicsProfile medProf = PaddleProfileResolver.resolveForConfig(
					medAndInverted, PlayerHand.FOREHAND, 0.60, false, true, false, false, false, 0.50);
			PaddlePhysicsProfile invProf = PaddleProfileResolver.resolveForConfig(
					medAndInverted, PlayerHand.BACKHAND, 0.70, true, false, false, false, false, 0.50);
			assertTrue(medProf.wobbleOut() >= 0.035 && medProf.sinkBiasOut() >= 0.10);
			assertTrue(invProf.spinGenMul() > medProf.spinGenMul());
		}
	}

	@Test
	void pingPongHitParticlesDefaultOffToggleIndependentlyAndClassifyAllBurstKinds() {
		com.google.gson.Gson gson = new com.google.gson.Gson();
		io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.Data defaults =
				new io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.Data();
		org.junit.jupiter.api.Assertions.assertFalse(defaults.pingPongHitParticlesEnabled,
				"Ping-pong hit burst particles must default to false");
		org.junit.jupiter.api.Assertions.assertFalse(defaults.pingPongBallTrailEnabled,
				"Ping-pong flight trail must also default to false");

		// 兼容旧版未包含新字段的 JSON：读取后仍回退为 false
		io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.Data legacyLoaded =
				gson.fromJson("{\"pingPongBallTrailEnabled\":true}",
						io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.Data.class);
		assertTrue(legacyLoaded.pingPongBallTrailEnabled);
		org.junit.jupiter.api.Assertions.assertFalse(legacyLoaded.pingPongHitParticlesEnabled,
				"Legacy client JSON missing pingPongHitParticlesEnabled must fall back to false");

		// 开关切换互不干扰：单独切换击球瞬间粒子不影响拖尾开关，反之亦然
		defaults.pingPongHitParticlesEnabled = !defaults.pingPongHitParticlesEnabled;
		assertTrue(defaults.pingPongHitParticlesEnabled);
		org.junit.jupiter.api.Assertions.assertFalse(defaults.pingPongBallTrailEnabled);
		defaults.pingPongHitParticlesEnabled = !defaults.pingPongHitParticlesEnabled;
		org.junit.jupiter.api.Assertions.assertFalse(defaults.pingPongHitParticlesEnabled);

		io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.Data roundTrip =
				gson.fromJson("{\"pingPongHitParticlesEnabled\":true}",
						io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings.Data.class);
		assertTrue(roundTrip.pingPongHitParticlesEnabled);

		// 校验全部 6 类击球瞬间粒子编码映射（必杀/长胶怪球/弧圈/下旋/侧旋/普通清脆击球）
		assertEquals(PingPongSpinPhysics.HIT_VFX_SMASH,
				PingPongSpinPhysics.classifyHitBurstVfxKind(false, false, false,
						true, false, 0.9F, 0.0F, 0.0F, 0.0F));
		assertEquals(PingPongSpinPhysics.HIT_VFX_WEIRD_PIPS,
				PingPongSpinPhysics.classifyHitBurstVfxKind(true, false, true,
						false, false, -0.8F, 0.0F, 0.06F, 0.0F));
		assertEquals(PingPongSpinPhysics.HIT_VFX_LOOP,
				PingPongSpinPhysics.classifyHitBurstVfxKind(false, true, false,
						false, false, 0.85F, 0.0F, 0.0F, 0.0F));
		assertEquals(PingPongSpinPhysics.HIT_VFX_BACKSPIN,
				PingPongSpinPhysics.classifyHitBurstVfxKind(false, false, true,
						false, false, -0.45F, 0.0F, 0.0F, 0.0F));
		assertEquals(PingPongSpinPhysics.HIT_VFX_SIDESPIN,
				PingPongSpinPhysics.classifyHitBurstVfxKind(false, false, false,
						false, true, 0.15F, 0.60F, 0.0F, 0.0F));
		assertEquals(PingPongSpinPhysics.HIT_VFX_CRISP,
				PingPongSpinPhysics.classifyHitBurstVfxKind(false, false, false,
						false, false, 0.15F, 0.10F, 0.0F, 0.0F));
	}
}
