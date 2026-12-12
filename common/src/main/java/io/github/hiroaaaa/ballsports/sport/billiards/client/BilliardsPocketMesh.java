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

/** Radial strips connecting the circular well to the bed, beveled jaws and exterior frame. */
final class BilliardsPocketMesh {
	private static final List<List<Segment>> POOL = build(TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
	private static final List<List<Segment>> SNOOKER = build(TableDimensions.snooker());

	static final class Segment {
		final float x, z, outerX, outerZ, outerY;
		final Surface surface;
		final boolean exterior;

		Segment(float cx, float cz, float radius, PocketEdge a, PocketEdge b, float t) {
			outerX = a.x + (b.x - a.x) * t;
			outerZ = a.z + (b.z - a.z) * t;
			outerY = a.top + (b.top - a.top) * t;
			double scale = radius / Math.hypot(outerX - cx, outerZ - cz);
			x = (float) (cx + (outerX - cx) * scale);
			z = (float) (cz + (outerZ - cz) * scale);
			surface = a.surface;
			exterior = a.exterior;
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
				int count = (int) Math.ceil(Math.hypot(b.x - a.x, b.z - a.z) / (radius * 0.12));
				for (int j = 0; j < count; j++) {
					segments.add(new Segment(cx, cz, radius, a, b, (float) j / count));
				}
			}
			result.add(Collections.unmodifiableList(segments));
		}
		return result;
	}
}
