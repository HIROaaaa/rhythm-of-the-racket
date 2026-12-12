package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.BLOCKS_PER_METER;
import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.CUSHION_DEPTH_BLOCKS;
import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.RAIL_DEPTH_BLOCKS;

/** Radial strips from the circular well to the exact edges of the bed and rail ends. */
final class BilliardsPocketMesh {
	private static final List<List<Segment>> POOL = build(TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
	private static final List<List<Segment>> SNOOKER = build(TableDimensions.snooker());

	static final class Segment {
		final float x, z, outerX, outerZ;
		final boolean raised, exterior;

		Segment(PocketZone pocket, double ox, double oz, boolean raised, boolean exterior) {
			double scale = pocket.openingRadius() / pocket.distanceTo(ox, oz);
			x = (float) ((pocket.x() + (ox - pocket.x()) * scale) * BLOCKS_PER_METER);
			z = (float) ((pocket.z() + (oz - pocket.z()) * scale) * BLOCKS_PER_METER);
			outerX = (float) (ox * BLOCKS_PER_METER);
			outerZ = (float) (oz * BLOCKS_PER_METER);
			this.raised = raised;
			this.exterior = exterior;
		}
	}

	static List<Segment> segments(TableDimensions dims, PocketZone pocket) {
		return (dims.isSnooker() ? SNOOKER : POOL).get(pocket.id());
	}

	private static List<List<Segment>> build(TableDimensions dims) {
		List<List<Segment>> result = new ArrayList<>();
		double nose = CUSHION_DEPTH_BLOCKS / BLOCKS_PER_METER;
		double depth = (CUSHION_DEPTH_BLOCKS + RAIL_DEPTH_BLOCKS) / BLOCKS_PER_METER;
		double x = dims.halfLength();
		double z = dims.halfWidth();
		double end = 0;
		double side = 0;
		double jaw = 0;
		for (TableDimensions.Cushion rail : dims.cushions()) {
			if (rail.alongX && rail.start > 0) {
				end = rail.end;
				side = rail.start;
			} else if (!rail.alongX) {
				jaw = rail.end;
			}
		}
		// Trace the positive quadrant from the rail's inner edge, via the bed, to the opposite rail.
		double[][] corner = {
				{end, z + nose}, {end, z}, {x, z}, {x, jaw},
				{x + nose, jaw}, {x + depth, jaw}, {x + depth, z + depth}, {end, z + depth}
		};
		double[][] middle = {
				{-side, z + nose}, {-side, z}, {0, z}, {side, z},
				{side, z + nose}, {side, z + depth}, {0, z + depth}, {-side, z + depth}
		};
		for (PocketZone p : dims.pockets()) {
			double[][] points = p.isCorner() ? corner : middle;
			List<Segment> segments = new ArrayList<>();
			for (int i = 0; i < points.length; i++) {
				double[] a = points[i];
				double[] b = points[(i + 1) % points.length];
				// Uniform steps on each straight boundary bound the angular error on the well.
				int count = (int) Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]) / (p.openingRadius() * 0.12));
				for (int j = 0; j < count; j++) {
					double t = (double) j / count;
					double ox = a[0] + (b[0] - a[0]) * t;
					double oz = a[1] + (b[1] - a[1]) * t;
					segments.add(new Segment(p, p.x() < 0 ? -ox : ox, Math.copySign(oz, p.z()),
							i >= 4, i == 5 || i == 6));
				}
			}
			result.add(Collections.unmodifiableList(segments));
		}
		return result;
	}
}
