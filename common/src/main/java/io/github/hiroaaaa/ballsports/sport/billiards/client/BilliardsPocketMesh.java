package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry.PocketEdge;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry.Surface;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry.pocketWall;

/** The vertical well follows the rail ends and the inner edges of the frame. */
final class BilliardsPocketMesh {
	private static final List<List<Segment>> POOL = build(TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
	private static final List<List<Segment>> SNOOKER = build(TableDimensions.snooker());

	static final class Segment {
		final float x, z, outerX, outerZ, outerY;
		final Surface surface;
		final boolean exterior;

		Segment(PocketEdge a, PocketZone pocket) {
			outerX = a.x;
			outerZ = a.z;
			outerY = a.top;
			x = pocket.isCorner() ? clip(a.x, pocketWall(pocket, pocket.x())) : a.x;
			z = clip(a.z, pocketWall(pocket, pocket.z()));
			surface = a.surface;
			exterior = a.exterior;
		}
	}

	private static float clip(float coordinate, float wall) {
		return wall > 0 ? Math.min(coordinate, wall) : Math.max(coordinate, wall);
	}

	static List<Segment> segments(TableDimensions dims, PocketZone pocket) {
		return (dims.isSnooker() ? SNOOKER : POOL).get(pocket.id());
	}

	private static List<List<Segment>> build(TableDimensions dims) {
		List<List<Segment>> result = new ArrayList<>();
		for (PocketZone pocket : dims.pockets()) {
			List<PocketEdge> outline = BilliardsTableGeometry.pocketOutline(dims, pocket);
			List<Segment> segments = new ArrayList<>();
			for (PocketEdge edge : outline) {
				segments.add(new Segment(edge, pocket));
			}
			result.add(Collections.unmodifiableList(segments));
		}
		return result;
	}
}
