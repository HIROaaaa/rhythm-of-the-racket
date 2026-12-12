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
	private final double mouth;
	private final double lipOffset;

	public PocketZone(int id,
					  String name,
					  double x,
					  double z,
					  double openingRadius,
					  double ballRadius,
					  double mouth,
					  boolean corner) {
		this.id = id;
		this.name = name;
		this.x = x;
		this.z = z;
		this.mouth = mouth;
		this.lipOffset = corner ? openingRadius / Math.sqrt(2.0) : openingRadius;
		this.captureRadius = mouth - ballRadius * 0.5;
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
		return contains(bx, bz, 1.0e-9, captureRadius);
	}

	// Bank-shot planning tests the center line one ball radius inside the cushion.
	boolean nearMouth(double bx, double bz, double radius) {
		return contains(bx, bz, -radius - 1.0e-9, mouth);
	}

	private boolean contains(double bx, double bz, double minDepth, double width) {
		double dz = (bz - z) * Math.signum(z);
		double dx = corner ? (bx - x) * Math.signum(x) : -Math.abs(bx);
		double depth = (corner ? Math.max(dx, dz) : dz) + lipOffset;
		double lateral = corner ? -Math.min(dx, dz) - lipOffset : Math.abs(bx);
		return depth > minDepth && depth <= lipOffset + openingRadius && lateral <= width;
	}
}
