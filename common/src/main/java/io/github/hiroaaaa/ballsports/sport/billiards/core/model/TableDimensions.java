package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Playing bed dimensions and pocket layout in table-local meters (origin at table center,
 * +X toward foot rack, +Z across width).
 */
public final class TableDimensions {

	public static final TableDimensions STANDARD_CHINESE_EIGHT_BALL = new TableDimensions(
			1.27,
			0.635,
			0.028575,
			-0.635,
			0.635,
			0.068,
			0.062,
			Collections.unmodifiableList(Arrays.asList(
					new PocketZone(0, "CORNER_TOP_LEFT", -1.288, -0.653, 0.074, 0.112, true),
					new PocketZone(1, "CORNER_TOP_RIGHT", 1.288, -0.653, 0.074, 0.112, true),
					new PocketZone(2, "CORNER_BOTTOM_LEFT", -1.288, 0.653, 0.074, 0.112, true),
					new PocketZone(3, "CORNER_BOTTOM_RIGHT", 1.288, 0.653, 0.074, 0.112, true),
					new PocketZone(4, "SIDE_TOP", 0.0, -0.665, 0.076, 0.112, false),
					new PocketZone(5, "SIDE_BOTTOM", 0.0, 0.665, 0.076, 0.112, false)
			))
	);

	public static final TableDimensions STANDARD_SNOOKER = new TableDimensions(
			1.7845,
			0.889,
			0.02625,
			-1.0475,
			0.89225,
			0.064,
			0.058,
			Collections.unmodifiableList(Arrays.asList(
					new PocketZone(0, "CORNER_TOP_LEFT", -1.798, -0.903, 0.068, 0.104, true),
					new PocketZone(1, "CORNER_TOP_RIGHT", 1.798, -0.903, 0.068, 0.104, true),
					new PocketZone(2, "CORNER_BOTTOM_LEFT", -1.798, 0.903, 0.068, 0.104, true),
					new PocketZone(3, "CORNER_BOTTOM_RIGHT", 1.798, 0.903, 0.068, 0.104, true),
					new PocketZone(4, "SIDE_TOP", 0.0, -0.914, 0.070, 0.104, false),
					new PocketZone(5, "SIDE_BOTTOM", 0.0, 0.914, 0.070, 0.104, false)
			))
	);

	private final double halfLength;
	private final double halfWidth;
	private final double ballRadius;
	private final double headStringX;
	private final double footSpotX;
	private final double cornerMouthClearance;
	private final double sideMouthClearance;
	private final List<PocketZone> pockets;

	public TableDimensions(double halfLength,
						   double halfWidth,
						   double ballRadius,
						   double headStringX,
						   double footSpotX,
						   double cornerMouthClearance,
						   double sideMouthClearance,
						   List<PocketZone> pockets) {
		this.halfLength = halfLength;
		this.halfWidth = halfWidth;
		this.ballRadius = ballRadius;
		this.headStringX = headStringX;
		this.footSpotX = footSpotX;
		this.cornerMouthClearance = cornerMouthClearance;
		this.sideMouthClearance = sideMouthClearance;
		this.pockets = pockets;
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
		return isSnooker() ? 0.292 : 0.0;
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
				return new double[]{1.4605, 0.0};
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

	/**
	 * Returns true when a ball center lies inside any pocket mouth opening,
	 * bypassing flat rail reflection so the pocket funnel can capture it cleanly.
	 */
	public boolean isInsideAnyPocketMouth(double x, double z) {
		boolean inCornerMouth = Math.abs(x) >= (this.halfLength - this.cornerMouthClearance)
				&& Math.abs(z) >= (this.halfWidth - this.cornerMouthClearance);
		if (inCornerMouth) {
			return true;
		}
		return Math.abs(x) <= this.sideMouthClearance
				&& Math.abs(z) >= (this.halfWidth - this.ballRadius * 1.6);
	}
}
