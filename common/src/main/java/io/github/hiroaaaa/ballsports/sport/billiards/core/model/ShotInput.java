package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

/**
 * Immutable shot execution parameters with miscue circle clamping and rest-cue modifiers.
 */
public final class ShotInput {

	private final double yaw;
	private final double power;
	private final double elevation;
	private final double tipX;
	private final double tipY;
	private final boolean usingRestCue;

	public ShotInput(double yaw, double power, double tipX, double tipY, boolean usingRestCue) {
		this(yaw, power, tipX, tipY, usingRestCue, 0.0);
	}

	public ShotInput(double yaw, double power, double tipX, double tipY, boolean usingRestCue, double elevation) {
		this.elevation = BilliardsCueGeometry.clampElevation(elevation);
		this.yaw = Double.isFinite(yaw) ? yaw : 0.0;
		this.power = clamp(power, 0.0, 1.0);
		double clampedX = clamp(tipX, -1.0, 1.0);
		double clampedY = clamp(tipY, -1.0, 1.0);
		double r = Math.hypot(clampedX, clampedY);
		if (r > 0.85) {
			double scale = 0.85 / r;
			clampedX *= scale;
			clampedY *= scale;
		}
		this.tipX = clampedX;
		this.tipY = clampedY;
		this.usingRestCue = usingRestCue;
	}

	public static ShotInput standard(double yaw, double power, double tipX, double tipY) {
		return new ShotInput(yaw, power, tipX, tipY, false);
	}

	public double yaw() {
		return this.yaw;
	}

	public double elevation() {
		return this.elevation;
	}

	public double power() {
		return this.power;
	}

	public double tipX() {
		return this.tipX;
	}

	public double tipY() {
		return this.tipY;
	}

	public boolean isUsingRestCue() {
		return this.usingRestCue;
	}

	public double effectivePower() {
		return this.usingRestCue ? this.power * 0.92 : this.power;
	}

	public double effectiveTipX() {
		return this.usingRestCue ? this.tipX * 0.80 : this.tipX;
	}

	public double effectiveTipY() {
		return this.usingRestCue ? this.tipY * 0.80 : this.tipY;
	}

	public double restReachExtension() {
		return this.usingRestCue ? 0.65 : 0.0;
	}

	public double restAccuracyModifier() {
		return this.usingRestCue ? 0.90 : 1.0;
	}

	private static double clamp(double v, double min, double max) {
		if (Double.isNaN(v)) {
			return min;
		}
		return Math.max(min, Math.min(max, v));
	}
}
