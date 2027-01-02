package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Playing bed dimensions and pocket layout in table-local meters (origin at table center,
 * +X toward foot rack, +Z across width).
 */
public final class TableDimensions {

	public static final TableDimensions STANDARD_CHINESE_EIGHT_BALL =
			new TableDimensions(1.27, 0.635, 0.028575, -0.635, 0.635, 0.088, 0.073, 0.071, 0.009);
	public static final TableDimensions STANDARD_SNOOKER =
			new TableDimensions(1.7845, 0.889, 0.02625, -1.0475, 0.89225, 0.080, 0.066, 0.063, 0.017);

	private final double halfLength;
	private final double halfWidth;
	private final double ballRadius;
	private final double headStringX;
	private final double footSpotX;
	private final List<PocketZone> pockets;
	private final List<Cushion> cushions;

	private TableDimensions(double halfLength, double halfWidth, double ballRadius,
							double headStringX, double footSpotX,
							double cornerMouth, double sideMouth, double openingRadius, double knuckle) {
		this.halfLength = halfLength;
		this.halfWidth = halfWidth;
		this.ballRadius = ballRadius;
		this.headStringX = headStringX;
		this.footSpotX = footSpotX;

		// Keep the aiming centers on the bisectors of the straight pocket mouths.
		double cornerOffset = openingRadius / Math.sqrt(2.0);
		double cornerX = halfLength + cornerOffset;
		double cornerZ = halfWidth + cornerOffset;
		double sideZ = halfWidth + openingRadius;
		this.pockets = Collections.unmodifiableList(Arrays.asList(
				new PocketZone(0, "CORNER_TOP_LEFT", -cornerX, -cornerZ, openingRadius, knuckle, cornerMouth, true),
				new PocketZone(1, "CORNER_TOP_RIGHT", cornerX, -cornerZ, openingRadius, knuckle, cornerMouth, true),
				new PocketZone(2, "CORNER_BOTTOM_LEFT", -cornerX, cornerZ, openingRadius, knuckle, cornerMouth, true),
				new PocketZone(3, "CORNER_BOTTOM_RIGHT", cornerX, cornerZ, openingRadius, knuckle, cornerMouth, true),
				new PocketZone(4, "SIDE_TOP", 0.0, -sideZ, openingRadius, knuckle, sideMouth, false),
				new PocketZone(5, "SIDE_BOTTOM", 0.0, sideZ, openingRadius, knuckle, sideMouth, false)));

		double sideEnd = halfLength - cornerMouth;
		double endSpan = halfWidth - cornerMouth;
		this.cushions = Collections.unmodifiableList(Arrays.asList(
				new Cushion(true, -halfWidth, -sideEnd, -sideMouth),
				new Cushion(true, -halfWidth, sideMouth, sideEnd),
				new Cushion(true, halfWidth, -sideEnd, -sideMouth),
				new Cushion(true, halfWidth, sideMouth, sideEnd),
				new Cushion(false, -halfLength, -endSpan, endSpan),
				new Cushion(false, halfLength, -endSpan, endSpan)));
	}

	public List<Cushion> cushions() {
		return this.cushions;
	}

	/** A straight cushion nose with finite endpoints at the pocket jaws. */
	public static final class Cushion {
		public final boolean alongX;
		public final double edge;
		public final double start;
		public final double end;

		private Cushion(boolean alongX, double edge, double start, double end) {
			this.alongX = alongX;
			this.edge = edge;
			this.start = start;
			this.end = end;
		}
	}

	public double halfLength() {
		return this.halfLength;
	}

	public double halfWidth() {
		return this.halfWidth;
	}

	public double length() {
		return this.halfLength * 2.0;
	}

	public double width() {
		return this.halfWidth * 2.0;
	}

	public double ballRadius() {
		return this.ballRadius;
	}

	public double headStringX() {
		return this.headStringX;
	}

	public double footSpotX() {
		return this.footSpotX;
	}

	public List<PocketZone> pockets() {
		return this.pockets;
	}

	public static TableDimensions snooker() {
		return STANDARD_SNOOKER;
	}

	public boolean isSnooker() {
		return this.halfLength > 1.5;
	}

	public double footprintHalfLenBlocks() {
		return isSnooker() ? 3.50 : 2.50;
	}

	public double footprintHalfWidBlocks() {
		return isSnooker() ? 2.50 : 1.50;
	}

	public double snookerDRadius() {
		return isSnooker() ? 0.292 : 0.292 * this.halfWidth / STANDARD_SNOOKER.halfWidth;
	}

	public double snookerRedApexX() {
		return this.footSpotX + 2.0 * this.ballRadius + 0.008;
	}

	public double[] snookerSpot(BallId id) {
		if (id == null) {
			return new double[]{0.0, 0.0};
		}
		double dR = snookerDRadius();
		switch (id) {
			case SNOOKER_YELLOW:
				return new double[]{this.headStringX, dR};
			case SNOOKER_GREEN:
				return new double[]{this.headStringX, -dR};
			case SNOOKER_BROWN:
				return new double[]{this.headStringX, 0.0};
			case SNOOKER_BLUE:
				return new double[]{0.0, 0.0};
			case SNOOKER_PINK:
				return new double[]{this.footSpotX, 0.0};
			case SNOOKER_BLACK:
				return new double[]{1.4605 * this.halfLength / STANDARD_SNOOKER.halfLength, 0.0};
			default:
				return new double[]{this.footSpotX, 0.0};
		}
	}

	public boolean isInsideSnookerD(double x, double z) {
		double dR = snookerDRadius();
		if (dR <= 0.0) {
			return false;
		}
		if (x > this.headStringX + 1.0e-6) {
			return false;
		}
		return Math.hypot(x - this.headStringX, z) <= dR + 1.0e-6;
	}

	/**
	 * Table-local X direction (+1 foot end / -1 head end) where the triangular return tray sits.
	 */
	public double ballTrayEndSign() {
		return 1.0;
	}

	public boolean isCueBallOppositeTray() {
		return Math.signum(this.headStringX) * ballTrayEndSign() < 0.0;
	}

	public PocketZone findNearestPocket(double x, double z) {
		PocketZone nearest = null;
		double bestDist = Double.POSITIVE_INFINITY;
		for (int i = 0; i < this.pockets.size(); i++) {
			PocketZone p = this.pockets.get(i);
			double d = p.distanceTo(x, z);
			if (d < bestDist) {
				bestDist = d;
				nearest = p;
			}
		}
		return nearest;
	}

	/** True in the approach to a recessed well, including the space just beyond the bed. */
	public boolean isInsideAnyPocketMouth(double x, double z) {
		for (PocketZone pocket : this.pockets) {
			if (pocket.nearMouth(x, z, ballRadius)) {
				return true;
			}
		}
		return false;
	}
}
