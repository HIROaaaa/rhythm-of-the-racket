package io.github.hiroaaaa.ballsports.sport.pingpong.physics;

/**
 * Pure-Java physics profile for a ping-pong paddle (blade + active rubber + passive bonuses).
 * No Minecraft/NeoForge imports so it can be verified directly in JUnit tests.
 */
public final class PaddlePhysicsProfile {

	public static final PaddlePhysicsProfile BASELINE = new PaddlePhysicsProfile(
			1.0, 0.0, 1.0, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 1.0);

	private final double speedMul;
	private final double incomingSpeedDamping;
	private final double spinGenMul;
	private final double spinSensitivity;
	private final double spinReverseFactor;
	private final double wobbleOut;
	private final double sinkBiasOut;
	private final double hitRadiusMul;
	private final double arcBonus;
	private final double cooldownMul;

	public PaddlePhysicsProfile(double speedMul,
								double incomingSpeedDamping,
								double spinGenMul,
								double spinSensitivity,
								double spinReverseFactor,
								double wobbleOut,
								double sinkBiasOut,
								double hitRadiusMul,
								double arcBonus,
								double cooldownMul) {
		this.speedMul = clamp(speedMul, 0.60, 1.50);
		this.incomingSpeedDamping = clamp(incomingSpeedDamping, -0.25, 0.65);
		this.spinGenMul = clamp(spinGenMul, 0.15, 1.65);
		this.spinSensitivity = clamp(spinSensitivity, 0.10, 1.40);
		this.spinReverseFactor = clamp(spinReverseFactor, -1.10, 0.50);
		this.wobbleOut = clamp(wobbleOut, 0.0, 0.08);
		this.sinkBiasOut = clamp(sinkBiasOut, 0.0, 0.14);
		this.hitRadiusMul = clamp(hitRadiusMul, 0.85, 1.35);
		this.arcBonus = clamp(arcBonus, -6.0, 8.0);
		this.cooldownMul = clamp(cooldownMul, 0.70, 1.30);
	}

	public double speedMul() {
		return this.speedMul;
	}

	public double incomingSpeedDamping() {
		return this.incomingSpeedDamping;
	}

	public double spinGenMul() {
		return this.spinGenMul;
	}

	public double spinSensitivity() {
		return this.spinSensitivity;
	}

	public double spinReverseFactor() {
		return this.spinReverseFactor;
	}

	public double wobbleOut() {
		return this.wobbleOut;
	}

	public double sinkBiasOut() {
		return this.sinkBiasOut;
	}

	public double hitRadiusMul() {
		return this.hitRadiusMul;
	}

	public double arcBonus() {
		return this.arcBonus;
	}

	public double cooldownMul() {
		return this.cooldownMul;
	}

	/** Combines this base profile with additive/multiplicative deltas (e.g. rubber + blade modifiers). */
	public PaddlePhysicsProfile combineWithMultipliers(double speedScale,
													   double incomingDampingAdd,
													   double spinGenScale,
													   double spinSensScale,
													   double spinReverseAdd,
													   double wobbleAdd,
													   double sinkAdd,
													   double hitRadiusScale,
													   double arcBonusAdd,
													   double cooldownScale) {
		return new PaddlePhysicsProfile(
				this.speedMul * speedScale,
				this.incomingSpeedDamping + incomingDampingAdd,
				this.spinGenMul * spinGenScale,
				this.spinSensitivity * spinSensScale,
				this.spinReverseFactor + spinReverseAdd,
				this.wobbleOut + wobbleAdd,
				this.sinkBiasOut + sinkAdd,
				this.hitRadiusMul * hitRadiusScale,
				this.arcBonus + arcBonusAdd,
				this.cooldownMul * cooldownScale);
	}

	public PaddlePhysicsProfile withSpeedAndSpin(double nextSpeedMul, double nextSpinGenMul) {
		return new PaddlePhysicsProfile(
				nextSpeedMul,
				this.incomingSpeedDamping,
				nextSpinGenMul,
				this.spinSensitivity,
				this.spinReverseFactor,
				this.wobbleOut,
				this.sinkBiasOut,
				this.hitRadiusMul,
				this.arcBonus,
				this.cooldownMul);
	}

	private static double clamp(double value, double min, double max) {
		if (Double.isNaN(value)) {
			return min;
		}
		return Math.max(min, Math.min(max, value));
	}
}
