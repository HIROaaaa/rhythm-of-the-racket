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
	void straightWellsMeetTheBedAndBothJaws() {
		for (TableDimensions dims : new TableDimensions[]{TableDimensions.STANDARD_CHINESE_EIGHT_BALL, TableDimensions.snooker()}) {
			for (PocketZone p : dims.pockets()) {
				List<BilliardsPocketMesh.Segment> segments = BilliardsPocketMesh.segments(dims, p);
				int jaws = 0;
				int slopes = 0;
				boolean exterior = false;
				int bedEdges = 0;
				for (int i = 0; i < segments.size(); i++) {
					BilliardsPocketMesh.Segment a = segments.get(i);
					BilliardsPocketMesh.Segment b = segments.get((i + 1) % segments.size());
					assertTrue((a.x == b.x) != (a.z == b.z), "vertical wall must have one straight horizontal axis");
					if (a.surface != BilliardsTableGeometry.Surface.RAIL_TRIM) {
						assertEquals(a.outerX, a.x);
						assertEquals(a.outerZ, a.z);
					}
					assertTrue(Math.abs(a.z) <= (Math.abs(p.z()) + p.openingRadius()) * BLOCKS_PER_METER + 1e-6);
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
					if (a.surface == BilliardsTableGeometry.Surface.FELT) {
						bedEdges++;
						assertEquals(FELT_HEIGHT_BLOCKS, a.outerY);
						assertEquals(FELT_HEIGHT_BLOCKS, b.outerY);
					}
				}
				assertEquals(2, jaws);
				assertEquals(2, slopes);
				assertTrue(exterior);
				assertEquals(2, bedEdges);
			}
		}
	}
}
