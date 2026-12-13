package io.github.hiroaaaa.ballsports.sport.baseball.core;

public enum BaseballPitchType {
	FASTBALL(35, 178, 0),
	CURVEBALL(29, -222, 30),
	SLIDER(31, -40, 215),
	CHANGEUP(25, 65, -36);

	public final double speed, backspin, sidespin;

	BaseballPitchType(double speed, double backspin, double sidespin) {
		this.speed = speed;
		this.backspin = backspin;
		this.sidespin = sidespin;
	}

	public double speedAt(int ticks) {
		return speed * (0.3 + 0.7 * Math.min(20, Math.max(0, ticks)) / 20.0);
	}
}
