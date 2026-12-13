package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

import java.util.List;

/** Cue contact and clearance in table-local meters, with the bed at y = 0. */
public final class BilliardsCueGeometry {

	public static final double MAX_ELEVATION = Math.PI / 2.0;
	public static final float BLOCKS_PER_METER = 1.60F;
	public static final float FELT_HEIGHT_BLOCKS = 0.855F;
	public static final float RAIL_TOP_BLOCKS = 0.916F;
	public static final float CUSHION_HEIGHT_BLOCKS = 0.047F;
	public static final float CUSHION_DEPTH_BLOCKS = 0.056F;
	public static final float RAIL_DEPTH_BLOCKS = 0.210F;
	public static final double FRONT_GRIP = 0.23;
	public static final double REAR_GRIP = 0.75;
	public static final double READY_GAP = 0.023;
	public static final double MAX_PULLBACK = 0.38;
	public static final float CUE_LENGTH_BLOCKS = 1.50F;
	public static final double CUE_LENGTH = CUE_LENGTH_BLOCKS / (double) BLOCKS_PER_METER;
	private static final double[] SECTION_ENDS = {0.17, 0.51, CUE_LENGTH + READY_GAP + MAX_PULLBACK};
	private static final double[] SECTION_RADII = {0.006, 0.011, 0.016};

	private BilliardsCueGeometry() {
	}

	public static double clampElevation(double radians) {
		return Double.isNaN(radians) ? 0.0 : Math.max(0.0, Math.min(MAX_ELEVATION, radians));
	}

	public static final class Axis {
		public final double x, y, z;
		public final double rearX, rearY, rearZ;

		private Axis(double x, double y, double z, double rearX, double rearY, double rearZ) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.rearX = rearX;
			this.rearY = rearY;
			this.rearZ = rearZ;
		}
	}

	// A negative gap is follow-through beyond contact. Keep the tip above the cloth on steep shots.
	public static double strokeGap(Axis axis, double stroke) {
		double limit = axis.rearY > 0.0 ? Math.max(0.0, (axis.y - SECTION_RADII[0]) / axis.rearY) : 0.10;
		double offset = Double.isFinite(stroke) ? stroke : 0.0;
		return Math.max(-Math.min(0.10, limit), READY_GAP - Math.max(-0.25, offset));
	}

	public static Axis axis(BallState cue, double radius, double yaw, double elevation, double tipX, double tipY) {
		double ux = Math.cos(yaw);
		double uz = Math.sin(yaw);
		double sin = Math.sin(elevation);
		double cos = Math.cos(elevation);
		double rearX = -ux * cos;
		double rearZ = -uz * cos;
		double side = tipX * radius;
		double up = tipY * radius;
		double depth = Math.sqrt(Math.max(0.0, radius * radius - side * side - up * up));
		return new Axis(cue.x() + depth * rearX - side * uz + up * sin * ux,
				cue.y() + radius + depth * sin + up * cos,
				cue.z() + depth * rearZ + side * ux + up * sin * uz,
				rearX, sin, rearZ);
	}

	public static double safeElevation(TableDimensions dims, List<BallState> balls, BallState cue,
									   double yaw, double requested, double tipX, double tipY) {
		double elevation = clampElevation(requested);
		if (cue == null || cue.isPocketed() || isClear(dims, balls, cue, yaw, elevation, tipX, tipY)) {
			return elevation;
		}
		double low = elevation;
		double high = elevation;
		// Walk upward to the first clear interval so the rail and jaw gaps remain usable.
		do {
			low = high;
			high = Math.min(MAX_ELEVATION, high + Math.toRadians(2.0));
		} while (high < MAX_ELEVATION && !isClear(dims, balls, cue, yaw, high, tipX, tipY));
		for (int i = 0; i < 10; i++) {
			double mid = (low + high) * 0.5;
			if (isClear(dims, balls, cue, yaw, mid, tipX, tipY)) {
				high = mid;
			} else {
				low = mid;
			}
		}
		return high;
	}

	public static boolean isClear(TableDimensions dims, List<BallState> balls, BallState cue,
								  double yaw, double elevation, double tipX, double tipY) {
		double radius = dims.ballRadius();
		Axis axis = axis(cue, radius, yaw, elevation, tipX, tipY);
		double start = 0.0;
		for (int i = 0; i < SECTION_ENDS.length; i++) {
			double end = SECTION_ENDS[i];
			double pad = SECTION_RADII[i];
			if (axis.y + start * axis.rearY < pad) {
				return false;
			}
			for (BallState ball : balls) {
				if (ball.id().isCueBall() || ball.isPocketed()) {
					continue;
				}
				double dx = ball.x() - axis.x;
				double dy = ball.y() + radius - axis.y;
				double dz = ball.z() - axis.z;
				double t = Math.max(start, Math.min(end, dx * axis.rearX + dy * axis.rearY + dz * axis.rearZ));
				double x = dx - t * axis.rearX;
				double y = dy - t * axis.rearY;
				double z = dz - t * axis.rearZ;
				double clearance = pad + radius;
				if (x * x + y * y + z * z < clearance * clearance) {
					return false;
				}
			}
			for (TableDimensions.Cushion rail : dims.cushions()) {
				double noseDepth = CUSHION_DEPTH_BLOCKS / BLOCKS_PER_METER;
				double woodDepth = RAIL_DEPTH_BLOCKS / BLOCKS_PER_METER;
				double noseHeight = CUSHION_HEIGHT_BLOCKS / BLOCKS_PER_METER;
				double woodHeight = (RAIL_TOP_BLOCKS - FELT_HEIGHT_BLOCKS) / BLOCKS_PER_METER;
				if (hitsRail(axis, rail, start, end, pad, 0.0, noseDepth, noseHeight)
						|| hitsRail(axis, rail, start, end, pad, noseDepth, noseDepth + woodDepth, woodHeight)) {
					return false;
				}
			}
			start = end;
		}
		return true;
	}

	private static boolean hitsRail(Axis axis, TableDimensions.Cushion rail, double start, double end,
									double pad, double inner, double outer, double height) {
		double side = Math.signum(rail.edge);
		double edge1 = rail.edge + side * inner;
		double edge2 = rail.edge + side * outer;
		double acrossMin = Math.min(edge1, edge2) - pad;
		double acrossMax = Math.max(edge1, edge2) + pad;
		double along = rail.alongX ? axis.x : axis.z;
		double across = rail.alongX ? axis.z : axis.x;
		double alongDir = rail.alongX ? axis.rearX : axis.rearZ;
		double acrossDir = rail.alongX ? axis.rearZ : axis.rearX;
		double alongMin = rail.start - pad;
		double alongMax = rail.end + pad;
		if (Math.abs(alongDir) > 1.0e-9) {
			double a = (alongMin - along) / alongDir;
			double b = (alongMax - along) / alongDir;
			start = Math.max(start, Math.min(a, b));
			end = Math.min(end, Math.max(a, b));
		} else if (along < alongMin || along > alongMax) {
			return false;
		}
		if (Math.abs(acrossDir) > 1.0e-9) {
			double a = (acrossMin - across) / acrossDir;
			double b = (acrossMax - across) / acrossDir;
			start = Math.max(start, Math.min(a, b));
			end = Math.min(end, Math.max(a, b));
		} else if (across < acrossMin || across > acrossMax) {
			return false;
		}
		return start <= end && axis.y + axis.rearY * start < height + pad;
	}
}
