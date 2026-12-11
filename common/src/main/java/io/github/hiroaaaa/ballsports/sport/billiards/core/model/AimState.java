package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

/**
 * Immutable aiming snapshot reserved for interactive stance, rest-cue reach, and optional aim guide.
 */
public final class AimState {

	private final double yaw;
	private final double elevation;
	private final double power;
	private final double tipX;
	private final double tipY;
	private final boolean usingRestCue;
	private final boolean aimGuideEnabled;
	private final double restReachBonus;
	private final double restPrecisionScale;

	public AimState(double yaw,
					double power,
					double tipX,
					double tipY,
					boolean usingRestCue,
					boolean aimGuideEnabled) {
		this(yaw, power, tipX, tipY, usingRestCue, aimGuideEnabled, 0.0);
	}

	public AimState(double yaw, double power, double tipX, double tipY, boolean usingRestCue,
					boolean aimGuideEnabled, double elevation) {
		ShotInput normalized = new ShotInput(yaw, power, tipX, tipY, usingRestCue, elevation);
		this.elevation = normalized.elevation();
		this.yaw = normalized.yaw();
		this.power = normalized.power();
		this.tipX = normalized.tipX();
		this.tipY = normalized.tipY();
		this.usingRestCue = usingRestCue;
		this.aimGuideEnabled = aimGuideEnabled;
		this.restReachBonus = normalized.restReachExtension();
		this.restPrecisionScale = normalized.restAccuracyModifier();
	}

	public static AimState initialDefault() {
		return new AimState(0.0, 0.50, 0.0, 0.0, false, false);
	}

	public double yaw() {
		return this.yaw;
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

	public boolean isAimGuideEnabled() {
		return this.aimGuideEnabled;
	}

	public double restReachBonus() {
		return this.restReachBonus;
	}

	public double restPrecisionScale() {
		return this.restPrecisionScale;
	}

	public ShotInput toShotInput() {
		return new ShotInput(this.yaw, this.power, this.tipX, this.tipY, this.usingRestCue, this.elevation);
	}
}
