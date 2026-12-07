package io.github.hiroaaaa.ballsports.sport.pingpong.physics;

/**
 * Pure-Java four-stage ping-pong spin & weird-ball physics engine:
 * 1) Independent normalized spin state: topSpin [-1.5..+1.5], sideSpin [-1.5..+1.5],
 *    wobbleAmp [0..0.08], sinkBias [0..0.14], flightAge.
 * 2) Flight Magnus amplification + sinusoidal wobble + mid-flight sink drop.
 * 3) Table-bounce second-bounce mutation (topspin surge, backspin brake/kickback, sidespin kick, sink compression).
 * 4) Opponent receive spin-eating & damping via {@link PaddlePhysicsProfile}.
 *
 * Strictly zero Minecraft imports so JUnit tests run cleanly without bootstrap.
 */
public final class PingPongSpinPhysics {

	public static final float MAX_SPIN = 1.5F;
	public static final float MAX_WOBBLE = 0.08F;
	public static final float MAX_SINK_BIAS = 0.14F;

	/** Standard gravity reference (matches PingPongPhysics.GRAVITY = 0.025). */
	public static final double BASE_GRAVITY = 0.025;
	/** Magnified Magnus coefficient for crisp topspin dip / backspin float over 6-14 tick flights. */
	public static final double FLIGHT_MAGNUS_ACCEL_K = 0.036;
	/** Lateral Magnus coefficient for visible sidespin curve in flight. */
	public static final double FLIGHT_SIDE_MAGNUS_K = 0.032;
	/** Spin retained across a table bounce (~70%). */
	public static final float BOUNCE_SPIN_RETENTION = 0.70F;

	public static final byte HIT_VFX_CRISP = 0;
	public static final byte HIT_VFX_SMASH = 1;
	public static final byte HIT_VFX_WEIRD_PIPS = 2;
	public static final byte HIT_VFX_LOOP = 3;
	public static final byte HIT_VFX_BACKSPIN = 4;
	public static final byte HIT_VFX_SIDESPIN = 5;

	private PingPongSpinPhysics() {
	}

	/** Pure-Java classification of client hit-burst particle kind (zero Minecraft imports). */
	public static byte classifyHitBurstVfxKind(boolean weirdPipsRubber, boolean loopStroke,
											   boolean backspinStroke, boolean smashShot, boolean wasServe,
											   float outTop, float outSide, float outWobble, float outSink) {
		if (smashShot && !wasServe) {
			return HIT_VFX_SMASH;
		}
		if (outWobble >= 0.032F || outSink >= 0.060F || weirdPipsRubber) {
			return HIT_VFX_WEIRD_PIPS;
		}
		if (loopStroke || outTop >= 0.55F) {
			return HIT_VFX_LOOP;
		}
		if (backspinStroke || outTop <= -0.35F) {
			return HIT_VFX_BACKSPIN;
		}
		if (Math.abs(outSide) >= 0.42F) {
			return HIT_VFX_SIDESPIN;
		}
		return HIT_VFX_CRISP;
	}

	/** Flight acceleration output in blocks/tick^2. */
	public static final class FlightAccel {
		public final double ax;
		public final double ay;
		public final double az;

		public FlightAccel(double ax, double ay, double az) {
			this.ax = ax;
			this.ay = ay;
			this.az = az;
		}
	}

	/** Table-bounce second-bounce mutated velocity + retained spin state. */
	public static final class BounceMutationResult {
		public final double vx;
		public final double vy;
		public final double vz;
		public final float topSpin;
		public final float sideSpin;
		public final float wobbleAmp;
		public final float sinkBias;

		public BounceMutationResult(double vx, double vy, double vz,
									float topSpin, float sideSpin, float wobbleAmp, float sinkBias) {
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.topSpin = topSpin;
			this.sideSpin = sideSpin;
			this.wobbleAmp = wobbleAmp;
			this.sinkBias = sinkBias;
		}
	}

	/** Intuitive hitter active spin output prior to rubber scaling. */
	public static final class ActiveSpinInput {
		public final float topSpin;
		public final float sideSpin;

		public ActiveSpinInput(float topSpin, float sideSpin) {
			this.topSpin = topSpin;
			this.sideSpin = sideSpin;
		}
	}

	/** Receive-contact result applying paddle spin sensitivity, reverse factor, damping, and weird-ball traits. */
	public static final class ReceiveContactResult {
		public final double speedScale;
		public final float outTopSpin;
		public final float outSideSpin;
		public final float outWobbleAmp;
		public final float outSinkBias;
		public final double spinElevationBiasRad;
		public final double spinLateralDeflectRad;

		public ReceiveContactResult(double speedScale,
									float outTopSpin,
									float outSideSpin,
									float outWobbleAmp,
									float outSinkBias,
									double spinElevationBiasRad,
									double spinLateralDeflectRad) {
			this.speedScale = speedScale;
			this.outTopSpin = outTopSpin;
			this.outSideSpin = outSideSpin;
			this.outWobbleAmp = outWobbleAmp;
			this.outSinkBias = outSinkBias;
			this.spinElevationBiasRad = spinElevationBiasRad;
			this.spinLateralDeflectRad = spinLateralDeflectRad;
		}
	}

	public static float clampSpin(double value) {
		if (Double.isNaN(value)) {
			return 0.0F;
		}
		return (float) Math.max(-MAX_SPIN, Math.min(MAX_SPIN, value));
	}

	public static float clampWobble(double value) {
		if (Double.isNaN(value)) {
			return 0.0F;
		}
		return (float) Math.max(0.0, Math.min(MAX_WOBBLE, value));
	}

	public static float clampSinkBias(double value) {
		if (Double.isNaN(value)) {
			return 0.0F;
		}
		return (float) Math.max(0.0, Math.min(MAX_SINK_BIAS, value));
	}

	/**
	 * Computes mid-flight Magnus acceleration (topSpin dip / backspin lift, sideSpin banana curve),
	 * weird-ball sinusoidal wobble, and late-flight sinkBias drop.
	 *
	 * @param gravityScale ratio {@code currentGravity / BASE_GRAVITY} so Giant & Standard tables scale cleanly
	 */
	public static FlightAccel computeFlightAcceleration(double vx, double vy, double vz,
														float topSpin, float sideSpin,
														float wobbleAmp, float sinkBias,
														int flightAge, double gravityScale) {
		double gScale = Math.max(0.25, gravityScale);
		double horiz = Math.hypot(vx, vz);
		if (horiz < 1.0e-5) {
			return new FlightAccel(0.0, 0.0, 0.0);
		}
		double fx = vx / horiz;
		double fz = vz / horiz;
		// Right-hand side axis = horizDir x up = (-fz, 0, fx)
		double rx = -fz;
		double rz = fx;

		// Normalized effective speed factor so slow shots still curve perceptibly and fast shots dip strongly.
		double effectiveHoriz = Math.max(0.22, horiz / Math.sqrt(gScale));
		double rawTopAccel = -topSpin * FLIGHT_MAGNUS_ACCEL_K * effectiveHoriz * gScale;
		// Cap upward backspin lift strictly below local gravity so chops float smoothly rather than soaring upward.
		double maxUpLift = BASE_GRAVITY * gScale * 0.72;
		double topAccelY = Math.min(maxUpLift, rawTopAccel);

		double sideAccel = sideSpin * FLIGHT_SIDE_MAGNUS_K * effectiveHoriz * gScale;
		double ax = rx * sideAccel;
		double az = rz * sideAccel;
		double ay = topAccelY;

		if (wobbleAmp > 1.0e-4F) {
			double latWobble = wobbleAmp * 0.42 * Math.sin(flightAge * 1.25) * gScale;
			double vertWobble = wobbleAmp * 0.22 * Math.cos(flightAge * 1.65) * gScale;
			ax += rx * latWobble;
			az += rz * latWobble;
			ay += vertWobble;
		}

		if (sinkBias > 1.0e-4F) {
			double sinkPhase = Math.max(0.0, Math.min(1.0, (flightAge - 2.0) / 3.0));
			ay -= sinkBias * 0.16 * sinkPhase * gScale;
		}

		return new FlightAccel(ax, ay, az);
	}

	/**
	 * Applies second-bounce mutations when hitting the table surface:
	 * - Strong topspin: horizontal speed +12%..+24%, suppressed bounce height.
	 * - Strong backspin: horizontal speed -20%..-35%, low bounce, kickback when topSpin <= -1.1F.
	 * - Strong sidespin: sideways kick along right axis.
	 * - Dead/low-spin sink: compressed vertical bounce.
	 * Retains 70% spin post-bounce.
	 */
	public static BounceMutationResult applyTableBounceMutation(double vx, double vy, double vz,
																float inTopSpin, float inSideSpin,
																float inWobbleAmp, float inSinkBias,
																boolean isGiant) {
		double outVx = vx;
		double outVy = vy;
		double outVz = vz;

		double horiz = Math.hypot(vx, vz);
		if (horiz > 1.0e-5) {
			double fx = vx / horiz;
			double fz = vz / horiz;
			double rx = -fz;
			double rz = fx;
			double targetHoriz = horiz;

			if (inTopSpin > 0.15F) {
				double tNorm = Math.max(0.0, Math.min(1.0, (inTopSpin - 0.15) / 1.35));
				double boost = 0.24 * Math.pow(tNorm, 0.72);
				targetHoriz = horiz * (1.0 + boost);
				outVy = outVy * (1.0 - 0.16 * tNorm);
			} else if (inTopSpin < -0.15F) {
				double bNorm = Math.max(0.0, Math.min(1.0, (-inTopSpin - 0.15) / 1.35));
				double brake = 0.20 + 0.15 * bNorm;
				targetHoriz = horiz * (1.0 - brake);
				outVy = outVy * (1.0 - 0.14 * bNorm);
				if (inTopSpin <= -1.10F) {
					double extremeFrac = Math.max(0.0, Math.min(1.0, (-inTopSpin - 1.10) / 0.40));
					double backImpulse = (0.14 + 0.10 * extremeFrac) * (isGiant ? 2.2 : 1.0);
					targetHoriz = targetHoriz - backImpulse;
				}
			}

			outVx = fx * targetHoriz;
			outVz = fz * targetHoriz;

			if (Math.abs(inSideSpin) >= 0.15F) {
				double refHoriz = Math.min(horiz, isGiant ? 1.50 : 0.65);
				double sideKick = inSideSpin * (0.085 + 0.090 * refHoriz);
				outVx += rx * sideKick;
				outVz += rz * sideKick;
			}
		}

		if (Math.abs(inTopSpin) < 0.22F && inSinkBias >= 0.025F) {
			double sNorm = Math.min(1.0, inSinkBias / 0.10);
			outVy = outVy * (1.0 - 0.30 * sNorm);
		}

		float nextTop = clampSpin(inTopSpin * BOUNCE_SPIN_RETENTION);
		float nextSide = clampSpin(inSideSpin * BOUNCE_SPIN_RETENTION);
		float nextWobble = clampWobble(inWobbleAmp * 0.45F);
		float nextSink = clampSinkBias(inSinkBias * 0.35F);
		return new BounceMutationResult(outVx, outVy, outVz, nextTop, nextSide, nextWobble, nextSink);
	}

	/**
	 * Maps intuitive player inputs (stroke type, scroll-wheel tilt/sideTilt, forward W, Shift sneak,
	 * A/D strafe, mouse yaw swipe, and swing power) into desired normalized spin [-1.5..+1.5].
	 */
	public static ActiveSpinInput computeIntuitiveActiveSpin(boolean isLoop,
															  boolean isDrive,
															  boolean isPush,
															  boolean isChop,
															  double tilt,
															  double sideTilt,
															  double power,
															  int forwardInput,
															  boolean sneaking,
															  int strafeDir,
															  double yawDeltaDeg,
															  boolean smashMode) {
		double p = Math.max(0.0, Math.min(1.0, power));
		double t = Math.max(-1.0, Math.min(1.0, tilt));
		double s = Math.max(-1.0, Math.min(1.0, sideTilt));

		double top = 0.0;
		if (smashMode) {
			top = 1.25 + 0.20 * Math.max(0.0, t);
		} else if (isChop) {
			top = -0.82 - 0.42 * p + 0.25 * t;
		} else if (isPush) {
			top = -0.45 - 0.35 * p + 0.32 * t;
		} else if (isLoop) {
			top = 0.72 + 0.48 * p + 0.30 * t;
		} else if (isDrive) {
			top = 0.22 + 0.30 * p + 0.42 * t;
		} else {
			top = 0.55 * t;
		}

		// Intuitive movement modifiers: W forward boosts topspin, Shift/S biases toward backspin chop.
		if (!isChop && !isPush) {
			if (sneaking) {
				top -= 0.72 + 0.28 * (1.0 - p);
			} else if (forwardInput > 0) {
				top += 0.22 + 0.14 * p;
			} else if (forwardInput < 0) {
				top -= 0.20;
			}
		} else if (sneaking) {
			top -= 0.22;
		}

		// Soft touch without forward drive nudges toward float/light spin; high speed/charge adds topspin brush.
		if (p >= 0.72 && !isChop && !isPush && !sneaking) {
			top += 0.14 * ((p - 0.72) / 0.28);
		}

		// Side spin combines manual Alt+scroll (sideTilt), A/D strafe, and short horizontal mouse swipe.
		double yawContribution = Math.max(-0.55, Math.min(0.55, yawDeltaDeg / 22.0));
		double strafeContribution = strafeDir * 0.45;
		double wheelSide = s * 0.78;
		double side = wheelSide + strafeContribution + yawContribution;

		return new ActiveSpinInput(clampSpin(top), clampSpin(side));
	}

	/**
	 * Resolves opponent receive contact: applies spin sensitivity (spin eating), speed damping,
	 * spin generation / spin reversal formula, and output weird-ball wobble/sink parameters.
	 *
	 * @param counterMitigation 0.0 = raw passive block (eats full incoming spin), 0.35..0.65 = active counter-brush
	 */
	public static ReceiveContactResult resolveReceiveContact(double inSpeed,
															   float inTopSpin,
															   float inSideSpin,
															   float activeTopSpin,
															   float activeSideSpin,
															   double power,
															   boolean flatOrSmash,
															   PaddlePhysicsProfile profile,
															   double counterMitigation) {
		PaddlePhysicsProfile p = profile != null ? profile : PaddlePhysicsProfile.BASELINE;
		double speedRatio = Math.min(1.0, Math.max(0.0, inSpeed) / 0.60);
		double speedScale = p.speedMul() * (1.0 - p.incomingSpeedDamping() * speedRatio);
		speedScale = Math.max(0.50, Math.min(1.35, speedScale));

		double outTop = activeTopSpin * p.spinGenMul() + inTopSpin * p.spinReverseFactor();
		double outSide = activeSideSpin * p.spinGenMul() + inSideSpin * p.spinReverseFactor();

		double mitigation = Math.max(0.0, Math.min(0.85, counterMitigation));
		double sens = p.spinSensitivity() * (1.0 - mitigation);

		// Eating strong incoming topspin pops the ball higher; eating heavy backspin drags the ball down.
		double topEatRad = inTopSpin * sens * Math.toRadians(7.5);
		// Eating sidespin deflects horizontally.
		double sideEatRad = inSideSpin * sens * Math.toRadians(9.5);

		double spinContrast = Math.min(0.02, (Math.abs(inTopSpin) + Math.abs(inSideSpin)) * 0.008);
		double wobble = p.wobbleOut() + (p.spinReverseFactor() < -0.35 ? spinContrast : 0.0);

		double pwr = Math.max(0.0, Math.min(1.0, power));
		double sink;
		if (flatOrSmash || Math.abs(activeTopSpin) < 0.45F) {
			sink = p.sinkBiasOut() * (0.75 + 0.25 * pwr);
		} else {
			sink = p.sinkBiasOut() * 0.30;
		}

		return new ReceiveContactResult(
				speedScale,
				clampSpin(outTop),
				clampSpin(outSide),
				clampWobble(wobble),
				clampSinkBias(sink),
				topEatRad,
				sideEatRad);
	}

	/**
	 * Converts normalized (topSpin, sideSpin) into an equivalent visual 3D angular velocity vector
	 * for seam rotation rendering and legacy compatibility.
	 */
	public static double[] toVisualSpinVector(double forwardX, double forwardZ, float topSpin, float sideSpin) {
		double horiz = Math.hypot(forwardX, forwardZ);
		double fx = horiz > 1.0e-5 ? forwardX / horiz : 1.0;
		double fz = horiz > 1.0e-5 ? forwardZ / horiz : 0.0;
		// topspinAxis = up x flatForward = (fz, 0, -fx)
		double tx = fz;
		double tz = -fx;
		double spinScale = 3.4;
		return new double[]{
				tx * topSpin * spinScale,
				-sideSpin * spinScale,
				tz * topSpin * spinScale
		};
	}
}
