package io.github.hiroaaaa.ballsports.sport.baseball.core;

public final class BaseballHitResult {
	public enum Kind { HOME_RUN, LINE_DRIVE, GROUNDER, POP_UP, FOUL, SWING_MISS }

	public final Kind kind;
	/** m/s, degrees relative to the horizon and field center, rad/s. */
	public final double exitVelocity, launchAngle, sprayAngle, backspin, sidespin;

	BaseballHitResult(Kind kind, double speed, double launch, double spray, double back, double side) {
		this.kind = kind;
		exitVelocity = speed;
		launchAngle = launch;
		sprayAngle = spray;
		backspin = back;
		sidespin = side;
	}

	public BaseballPhysics.Flight flight(BaseballPhysics.V forward) {
		double azimuth = Math.atan2(forward.z, forward.x) - Math.toRadians(sprayAngle);
		double elevation = Math.toRadians(launchAngle);
		double horizontal = Math.cos(elevation);
		return BaseballPhysics.launch(new BaseballPhysics.V(horizontal * Math.cos(azimuth),
				Math.sin(elevation), horizontal * Math.sin(azimuth)), exitVelocity, backspin, sidespin);
	}
}
