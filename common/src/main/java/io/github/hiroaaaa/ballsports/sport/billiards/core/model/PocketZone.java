package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

/**
 * Immutable pocket geometry descriptor shared by the well mesh and ball-center capture test.
 */
public final class PocketZone {

	private final int id;
	private final String name;
	private final double x;
	private final double z;
	private final Jaw[] jaws;
	private final double openingRadius;
	private final boolean corner;
	private final double mouth;
	private final double lipOffset;

	public PocketZone(int id,
					  String name,
					  double x,
					  double z,
					  double openingRadius,
					  double knuckle,
					  double mouth,
					  boolean corner) {
		this.id = id;
		this.name = name;
		this.x = x;
		this.z = z;
		this.mouth = mouth;
		this.lipOffset = corner ? openingRadius / Math.sqrt(2.0) : openingRadius;
		this.openingRadius = openingRadius;
		this.corner = corner;
		double sx = Math.signum(x), sz = Math.signum(z);
		double edgeX = x - sx * lipOffset, edgeZ = z - sz * lipOffset;
		jaws = new Jaw[]{
				new Jaw(corner ? edgeX - sx * mouth : -mouth, edgeZ, corner ? sx : 1, 0, 0, sz, knuckle),
				corner ? new Jaw(edgeX, edgeZ - sz * mouth, 0, sz, sx, 0, knuckle)
						: new Jaw(mouth, edgeZ, -1, 0, 0, sz, knuckle)
		};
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
		return openingRadius;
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
		double dx = bx - x, dz = bz - z;
		return dx * dx + dz * dz < openingRadius * openingRadius - 1e-14;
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

	public Jaw jaw(int index) { return jaws[index]; }

	/** Local u runs along the rail toward the opening, v points out of the bed.
	 * The facing is tangent to the round nose and ends exactly on the liner. */
	public final class Jaw {
		public final double x0, z0, ux, uz, vx, vz, radius, angle, length, cos, sin;
		public final double tangentU, tangentV;

		private Jaw(double x0, double z0, double ux, double uz, double vx, double vz, double radius) {
			this.x0 = x0;
			this.z0 = z0;
			this.ux = ux;
			this.uz = uz;
			this.vx = vx;
			this.vz = vz;
			this.radius = radius;
			double inset = corner ? 0.028 : 0.022;
			double fraction = 1 - openingRadius / distanceTo(x0 + inset * vx, z0 + inset * vz);
			double u = fraction * ((x - x0) * ux + (z - z0) * uz);
			double v = inset + fraction * ((x - x0) * vx + (z - z0) * vz - inset);
			length = Math.sqrt(u * u + v * (v - 2 * radius));
			angle = Math.atan2(v - radius, u) + Math.atan2(radius, length);
			cos = Math.cos(angle);
			sin = Math.sin(angle);
			tangentU = radius * sin;
			tangentV = radius * (1 - cos);
		}

		public double u(double bx, double bz) { return (bx - x0) * ux + (bz - z0) * uz; }
		public double v(double bx, double bz) { return (bx - x0) * vx + (bz - z0) * vz; }

		// Signed clearance on the playable side, shared by simulation and shot planning.
		public double clearance(double u, double v) {
			if (u <= 0) return -v;
			double along = u * cos + (v - radius) * sin;
			if (along < 0) return Math.hypot(u, v - radius) - radius;
			if (along > length) return Math.hypot(u - tangentU - length * cos, v - tangentV - length * sin);
			return u * sin - v * cos - tangentV;
		}
	}

	/** Check the object-ball ray only until its first intersection with the actual hole. */
	public boolean acceptsLine(double bx, double bz, double aimX, double aimZ, double r) {
		double dx = aimX - bx, dz = aimZ - bz;
		double dist = Math.hypot(dx, dz);
		if (dist < 1e-9) return false;
		dx /= dist;
		dz /= dist;
		double cross = (x - bx) * dz - (z - bz) * dx;
		double chord = openingRadius * openingRadius - cross * cross;
		if (chord <= 0) return false;
		double end = (x - bx) * dx + (z - bz) * dz - Math.sqrt(chord);
		if (end <= 0) return false;
		for (Jaw jaw : jaws) {
			// Only the final approach can intersect either finite cheek.
			for (double t = end; t >= Math.max(0, end - 0.20); t -= 0.003) {
				double px = bx + dx * t, pz = bz + dz * t;
				if (jaw.clearance(jaw.u(px, pz), jaw.v(px, pz)) < r + 0.0001) return false;
			}
		}
		return true;
	}
}
