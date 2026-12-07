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
			0.072,
			0.068,
			Collections.unmodifiableList(Arrays.asList(
					new PocketZone(0, "CORNER_TOP_LEFT", -1.27, -0.635, 0.056, 0.088, true),
					new PocketZone(1, "CORNER_TOP_RIGHT", 1.27, -0.635, 0.056, 0.088, true),
					new PocketZone(2, "CORNER_BOTTOM_LEFT", -1.27, 0.635, 0.056, 0.088, true),
					new PocketZone(3, "CORNER_BOTTOM_RIGHT", 1.27, 0.635, 0.056, 0.088, true),
					new PocketZone(4, "SIDE_TOP", 0.0, -0.649, 0.060, 0.092, false),
					new PocketZone(5, "SIDE_BOTTOM", 0.0, 0.649, 0.060, 0.092, false)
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
