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

		// 平直一体拍柄尺寸与连续插接校验（CX=8, CZ=8 对称，无分段台阶且稳稳插入拍面底缘 y=4.70）
		assertEquals(16.0F,
				com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_X0
						+ com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_X1,
				1.0e-5F);
		assertEquals(16.0F,
				com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_Z0
						+ com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_Z1,
				1.0e-5F);
		assertTrue(com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_Y0 == 0.0F);
		assertTrue(com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_Y1 > 4.70F);
		assertTrue(com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_X0
				< com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_STRIPE_X0);
		assertTrue(com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_STRIPE_X0
				< com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_STRIPE_X1);
		assertTrue(com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_STRIPE_X1
				< com.whale.ballsports.sport.pingpong.client.PaddleBakedModel.HANDLE_X1);
	}
}
