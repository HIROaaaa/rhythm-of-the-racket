package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.BLOCKS_PER_METER;
import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.FELT_HEIGHT_BLOCKS;
import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.RAIL_TOP_BLOCKS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BilliardsPocketMeshTest {
	@Test
	void eachWellIsContinuousAndTangentToTheBed() {
		for (TableDimensions dims : new TableDimensions[]{TableDimensions.STANDARD_CHINESE_EIGHT_BALL, TableDimensions.snooker()}) {
			for (PocketZone p : dims.pockets()) {
				List<BilliardsPocketMesh.Segment> segments = BilliardsPocketMesh.segments(dims, p);
				double angle = 0;
				int jaws = 0;
				int slopes = 0;
				boolean exterior = false;
				boolean tangent = false;
				for (int i = 0; i < segments.size(); i++) {
					BilliardsPocketMesh.Segment a = segments.get(i);
					BilliardsPocketMesh.Segment b = segments.get((i + 1) % segments.size());
					assertEquals(p.openingRadius(), p.distanceTo(a.x / BLOCKS_PER_METER, a.z / BLOCKS_PER_METER), 1e-6);
					double arc = 2 * Math.asin(Math.hypot(b.x - a.x, b.z - a.z) / (2 * p.openingRadius() * BLOCKS_PER_METER));
					assertTrue(arc < Math.toRadians(8));
					angle += arc;
					assertTrue(a.outerY >= FELT_HEIGHT_BLOCKS && a.outerY <= RAIL_TOP_BLOCKS);
					if (a.surface == BilliardsTableGeometry.Surface.CUSHION) {
						if (a.surface != b.surface) {
							jaws++;
						}
						if (a.outerY != b.outerY) {
							slopes++;
						}
					}
					if (a.exterior) {
						exterior = true;
						assertEquals(RAIL_TOP_BLOCKS, a.outerY);
						assertEquals(a.outerY, b.outerY);
					}
					tangent |= Math.hypot(a.x - a.outerX, a.z - a.outerZ) < 1e-6;
				}
				assertEquals(2 * Math.PI, angle, 1e-5);
				assertEquals(2, jaws);
				assertTrue(slopes >= 4);
				assertTrue(exterior);
				assertTrue(tangent);
			}
		}
	}
}
