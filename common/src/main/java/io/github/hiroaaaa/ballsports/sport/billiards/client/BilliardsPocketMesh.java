package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry.PocketEdge;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry.Surface;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.BLOCKS_PER_METER;
import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.CUSHION_HEIGHT_BLOCKS;
import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.FELT_HEIGHT_BLOCKS;
import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.RAIL_TOP_BLOCKS;

/** Radial strips keep each rail seam while the liner follows a circular cylinder. */
final class BilliardsPocketMesh {
	private static final List<List<Segment>> POOL = build(TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
	private static final List<List<Segment>> SNOOKER = build(TableDimensions.snooker());

	static final class Segment {
		final float x, z, outerX, outerZ, outerY;
		final float inwardX, inwardZ, fasciaX, fasciaZ;
		final Surface surface;
		final boolean exterior;

		Segment(PocketEdge a, PocketEdge b, float t, float[] start, float[] end, float cx, float cz, float radius) {
			outerX = a.x + (b.x - a.x) * t;
			outerZ = a.z + (b.z - a.z) * t;
			outerY = a.top + (b.top - a.top) * t;
			float dx = start[0] + (end[0] - start[0]) * t;
			float dz = start[1] + (end[1] - start[1]) * t;
			float distance = (float) Math.hypot(dx, dz);
			inwardX = dx / distance;
			inwardZ = dz / distance;
			x = cx - inwardX * radius;
			z = cz - inwardZ * radius;
			surface = a.surface;
			exterior = a.exterior;
			fasciaX = exterior && a.x == b.x ? Math.signum(a.x) : 0;
			fasciaZ = exterior && a.z == b.z ? Math.signum(a.z) : 0;
		}

		float top(Surface face) {
			if (face != Surface.CUSHION) return outerY;
			float t = (outerY - FELT_HEIGHT_BLOCKS) / (RAIL_TOP_BLOCKS - FELT_HEIGHT_BLOCKS);
			return outerY + (1 - t) * CUSHION_HEIGHT_BLOCKS;
		}
	}

	static List<Segment> segments(TableDimensions dims, PocketZone pocket) {
		return (dims.isSnooker() ? SNOOKER : POOL).get(pocket.id());
	}

	private static List<List<Segment>> build(TableDimensions dims) {
		List<List<Segment>> result = new ArrayList<>();
		for (PocketZone pocket : dims.pockets()) {
			List<PocketEdge> outline = BilliardsTableGeometry.pocketOutline(dims, pocket);
			List<Segment> segments = new ArrayList<>();
			float cx = (float) (pocket.x() * BLOCKS_PER_METER);
			float cz = (float) (pocket.z() * BLOCKS_PER_METER);
			float radius = (float) (pocket.openingRadius() * BLOCKS_PER_METER);
			for (int i = 0; i < outline.size(); i++) {
				PocketEdge a = outline.get(i);
				PocketEdge b = outline.get((i + 1) % outline.size());
				float[] start = radial(pocket, a, cx, cz);
				float[] end = radial(pocket, b, cx, cz);
				int count = (int) Math.ceil(Math.hypot(end[0] - start[0], end[1] - start[1]) / (radius * 0.12));
				for (int j = 0; j < count; j++) {
					segments.add(new Segment(a, b, (float) j / count, start, end, cx, cz, radius));
				}
			}
			result.add(Collections.unmodifiableList(segments));
		}
		return result;
	}

	private static float[] radial(PocketZone pocket, PocketEdge edge, float cx, float cz) {
		for (int i = 0; i < 2; i++) {
			PocketZone.Jaw jaw = pocket.jaw(i);
			if (Math.hypot(edge.x - jaw.x0 * BLOCKS_PER_METER, edge.z - jaw.z0 * BLOCKS_PER_METER) > 1e-6) continue;
			double u = jaw.tangentU + jaw.length * jaw.cos, v = jaw.tangentV + jaw.length * jaw.sin;
			return new float[]{cx - (float) ((jaw.x0 + jaw.ux * u + jaw.vx * v) * BLOCKS_PER_METER),
					cz - (float) ((jaw.z0 + jaw.uz * u + jaw.vz * v) * BLOCKS_PER_METER)};
		}
		return new float[]{cx - edge.x, cz - edge.z};
	}
}
