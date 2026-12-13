package io.github.hiroaaaa.ballsports.sport.baseball.core;

public enum BaseballPitchType {
	FASTBALL(44, 205, 0),
	CURVEBALL(35, -265, 35),
	SLIDER(39, -45, 255),
	CHANGEUP(31, 75, -42);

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
