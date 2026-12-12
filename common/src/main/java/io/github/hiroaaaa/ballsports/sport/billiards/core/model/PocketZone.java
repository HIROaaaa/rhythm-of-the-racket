package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

/**
 * Immutable pocket geometry descriptor shared by the well mesh and ball-center capture test.
 */
public final class PocketZone {

	private final int id;
	private final String name;
	private final double x;
	private final double z;
	private final double captureRadius;
	private final double openingRadius;
	private final boolean corner;

	public PocketZone(int id,
					  String name,
					  double x,
					  double z,
					  double openingRadius,
					  double ballRadius,
					  boolean corner) {
		this.id = id;
		this.name = name;
		this.x = x;
		this.z = z;
		this.captureRadius = openingRadius - ballRadius;
		this.openingRadius = openingRadius;
		this.corner = corner;
	}

	public int id() {
		return this.id;
	}

	public String name() {
		return this.name;
	}

	public double x() {
		return this.x;
	}

	public double z() {
		return this.z;
	}

	public double captureRadius() {
		return this.captureRadius;
	}

	public double openingRadius() {
		return this.openingRadius;
	}

	public boolean isCorner() {
		return this.corner;
	}

	public double distanceTo(double bx, double bz) {
		return Math.hypot(bx - this.x, bz - this.z);
	}

	public boolean captures(double bx, double bz) {
		return distanceTo(bx, bz) <= this.captureRadius;
	}
}
