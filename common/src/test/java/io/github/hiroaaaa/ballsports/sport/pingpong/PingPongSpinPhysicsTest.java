package io.github.hiroaaaa.ballsports.sport.pingpong;

import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongSpinPhysics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure-Java unit tests verifying Stage 1 four-stage spin & weird-ball physics:
 * flight Magnus amplification, wobble, sinkBias, table bounce second-bounce mutation,
 * opponent spin-eating / spin-reversal / damping, and intuitive spin inputs.
 */
public class PingPongSpinPhysicsTest {

	@Test
	void flightMagnusAmplifiesTopspinDipBackspinLiftAndSidespinCurve() {
		PingPongSpinPhysics.FlightAccel neutral = PingPongSpinPhysics.computeFlightAcceleration(
				0.50, 0.0, 0.0, 0.0F, 0.0F, 0.0F, 0.0F, 4, 1.0);
		assertEquals(0.0, neutral.ax, 1.0e-6);
		assertEquals(0.0, neutral.ay, 1.0e-6);
		assertEquals(0.0, neutral.az, 1.0e-6);

		PingPongSpinPhysics.FlightAccel top = PingPongSpinPhysics.computeFlightAcceleration(
				0.50, 0.0, 0.0, 1.2F, 0.0F, 0.0F, 0.0F, 4, 1.0);
		assertTrue(top.ay < -0.015, "Topspin should produce decisive downward Magnus dip, got " + top.ay);

		PingPongSpinPhysics.FlightAccel back = PingPongSpinPhysics.computeFlightAcceleration(
				0.50, 0.0, 0.0, -1.2F, 0.0F, 0.0F, 0.0F, 4, 1.0);
		assertTrue(back.ay > 0.010 && back.ay <= PingPongSpinPhysics.BASE_GRAVITY * 0.72 + 1.0e-6,
				"Backspin should lift smoothly below gravity, got " + back.ay);

		// Traveling along +X (1, 0, 0) => right axis = (-fz, 0, fx) = (0, 0, +1)
		PingPongSpinPhysics.FlightAccel side = PingPongSpinPhysics.computeFlightAcceleration(
				0.50, 0.0, 0.0, 0.0F, 1.1F, 0.0F, 0.0F, 4, 1.0);
		assertTrue(side.az > 0.012, "Positive sidespin along +X should curve toward +Z (right), got " + side.az);
	}

	@Test
	void weirdBallWobbleOscillatesAndSinkBiasDropsLateFlight() {
		PingPongSpinPhysics.FlightAccel w1 = PingPongSpinPhysics.computeFlightAcceleration(
				0.42, 0.0, 0.0, 0.0F, 0.0F, 0.07F, 0.0F, 1, 1.0);
		PingPongSpinPhysics.FlightAccel w3 = PingPongSpinPhysics.computeFlightAcceleration(
				0.42, 0.0, 0.0, 0.0F, 0.0F, 0.07F, 0.0F, 3, 1.0);
		assertTrue(w1.az > 0.0 && w3.az < 0.0, "Sinusoidal wobble should reverse sign across ticks");

		PingPongSpinPhysics.FlightAccel sinkEarly = PingPongSpinPhysics.computeFlightAcceleration(
				0.45, 0.0, 0.0, 0.0F, 0.0F, 0.0F, 0.12F, 1, 1.0);
		PingPongSpinPhysics.FlightAccel sinkLate = PingPongSpinPhysics.computeFlightAcceleration(
				0.45, 0.0, 0.0, 0.0F, 0.0F, 0.0F, 0.12F, 6, 1.0);
		assertEquals(0.0, sinkEarly.ay, 1.0e-6, "Early tick clears net before sink kicks in");
		assertTrue(sinkLate.ay < -0.015, "Late flight sinkBias should pull sharply downward, got " + sinkLate.ay);
	}

	@Test
	void tableBounceMutationsProduceSurgeBrakeKickbackSideKickAndSinkCompression() {
		PingPongSpinPhysics.BounceMutationResult topBounce = PingPongSpinPhysics.applyTableBounceMutation(
				0.50, 0.20, 0.0, 1.35F, 0.0F, 0.0F, 0.0F, false);
		assertTrue(topBounce.vx > 0.50 * 1.12 && topBounce.vx <= 0.50 * 1.25,
				"Strong topspin bounce should accelerate +12%..+24%, got vx=" + topBounce.vx);
		assertTrue(topBounce.vy < 0.20, "Topspin bounce should stay lower, got vy=" + topBounce.vy);
		assertEquals(1.35F * 0.70F, topBounce.topSpin, 1.0e-4F);

		PingPongSpinPhysics.BounceMutationResult chopBounce = PingPongSpinPhysics.applyTableBounceMutation(
				0.45, 0.20, 0.0, -0.80F, 0.0F, 0.0F, 0.0F, false);
		assertTrue(chopBounce.vx < 0.45 * 0.80 && chopBounce.vx > 0.45 * 0.60,
				"Strong backspin should brake 20%-35%, got vx=" + chopBounce.vx);

		PingPongSpinPhysics.BounceMutationResult extremeChop = PingPongSpinPhysics.applyTableBounceMutation(
				0.20, 0.20, 0.0, -1.35F, 0.0F, 0.0F, 0.0F, false);
		assertTrue(extremeChop.vx < 0.0,
				"Extreme backspin drop shot (<= -1.1F) should kick back backward, got vx=" + extremeChop.vx);

		PingPongSpinPhysics.BounceMutationResult sideBounce = PingPongSpinPhysics.applyTableBounceMutation(
				0.45, 0.20, 0.0, 0.0F, 1.1F, 0.0F, 0.0F, false);
		assertTrue(sideBounce.vz > 0.10, "Strong sidespin should kick sideways on bounce, got vz=" + sideBounce.vz);

		PingPongSpinPhysics.BounceMutationResult deadSinkBounce = PingPongSpinPhysics.applyTableBounceMutation(
				0.45, 0.20, 0.0, 0.05F, 0.0F, 0.0F, 0.10F, false);
		assertTrue(deadSinkBounce.vy <= 0.145, "Dead/sink ball should compress bounce height, got vy=" + deadSinkBounce.vy);
	}

	@Test
	void receiveContactRespectsSpinSensitivityReverseFactorAndDamping() {
		PaddlePhysicsProfile inverted = PaddlePhysicsProfile.BASELINE;
		PaddlePhysicsProfile antiSpin = new PaddlePhysicsProfile(
				0.90, 0.35, 0.35, 0.20, -0.55, 0.015, 0.04, 1.05, 0.0, 1.0);
		PaddlePhysicsProfile longPips = new PaddlePhysicsProfile(
				0.92, 0.22, 0.30, 0.25, -0.85, 0.065, 0.03, 1.05, 0.5, 1.0);

		PingPongSpinPhysics.ReceiveContactResult resInv = PingPongSpinPhysics.resolveReceiveContact(
				0.60, 1.2F, 1.0F, 0.2F, 0.0F, 0.5, false, inverted, 0.0);
		PingPongSpinPhysics.ReceiveContactResult resAnti = PingPongSpinPhysics.resolveReceiveContact(
				0.60, 1.2F, 1.0F, 0.2F, 0.0F, 0.5, false, antiSpin, 0.0);
		PingPongSpinPhysics.ReceiveContactResult resLP = PingPongSpinPhysics.resolveReceiveContact(
				0.60, 1.2F, 1.0F, 0.2F, 0.0F, 0.5, false, longPips, 0.0);

		// Anti-spin & long pips resist eating incoming spin far better than inverted
		assertTrue(resAnti.spinElevationBiasRad < resInv.spinElevationBiasRad * 0.30);
		assertTrue(Math.abs(resAnti.spinLateralDeflectRad) < Math.abs(resInv.spinLateralDeflectRad) * 0.30);

		// Incoming speed damping noticeably softens rebound speed
		assertTrue(resAnti.speedScale < 0.70, "Anti-spin should noticeably absorb fast shots, got " + resAnti.speedScale);

		// Long pips spin reversal turns strong incoming topspin (+1.2) into heavy outgoing backspin
		assertTrue(resLP.outTopSpin < -0.90F, "Long pips should reverse +1.2 topspin to heavy backspin, got " + resLP.outTopSpin);
		assertTrue(resLP.outWobbleAmp >= 0.06F && resLP.outWobbleAmp <= PingPongSpinPhysics.MAX_WOBBLE);
	}

	@Test
	void intuitiveSpinInputsRespondToForwardSneakStrafeAndYawSwipe() {
		PingPongSpinPhysics.ActiveSpinInput loopForward = PingPongSpinPhysics.computeIntuitiveActiveSpin(
				true, false, false, false, 0.2, 0.0, 0.85, 1, false, 0, 0.0, false);
		PingPongSpinPhysics.ActiveSpinInput shiftDrive = PingPongSpinPhysics.computeIntuitiveActiveSpin(
				false, true, false, false, 0.0, 0.0, 0.35, 0, true, 0, 0.0, false);
		PingPongSpinPhysics.ActiveSpinInput sideSwipe = PingPongSpinPhysics.computeIntuitiveActiveSpin(
				false, true, false, false, 0.0, 0.0, 0.60, 0, false, 1, 15.0, false);

		assertTrue(loopForward.topSpin > 1.1F, "Forward loop should create strong topspin, got " + loopForward.topSpin);
		assertTrue(shiftDrive.topSpin < -0.35F, "Sneaking drive should pivot toward backspin, got " + shiftDrive.topSpin);
		assertTrue(sideSwipe.sideSpin > 0.85F, "Right strafe + right yaw swipe should whip strong +sideSpin");
	}
}
