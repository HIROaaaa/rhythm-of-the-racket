package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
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
	void roundVerticalWellsMeetTangentJawsAtEveryRotation() {
		for (TableDimensions dims : new TableDimensions[]{TableDimensions.STANDARD_CHINESE_EIGHT_BALL, TableDimensions.snooker()}) {
			for (PocketZone p : dims.pockets()) {
				List<BilliardsPocketMesh.Segment> segments = BilliardsPocketMesh.segments(dims, p);
				double radius = p.openingRadius() * BLOCKS_PER_METER;
				assertTrue(segments.size() >= 24);
				for (int j = 0; j < 2; j++) {
					PocketZone.Jaw jaw = p.jaw(j);
					double u = jaw.tangentU + jaw.length * jaw.cos;
					double v = jaw.tangentV + jaw.length * jaw.sin;
					double x = (jaw.x0 + jaw.ux * u + jaw.vx * v) * BLOCKS_PER_METER;
					double z = (jaw.z0 + jaw.uz * u + jaw.vz * v) * BLOCKS_PER_METER;
					assertTrue(segments.stream().anyMatch(a -> Math.hypot(a.x - x, a.z - z) < 1e-6));
				}
				for (int[] dir : new int[][]{{1, 0}, {0, 1}, {-1, 0}, {0, -1}}) {
					int jaws = 0;
					int corners = 0;
					double arc = 0;
					for (int i = 0; i < segments.size(); i++) {
						BilliardsPocketMesh.Segment a = segments.get(i);
						BilliardsPocketMesh.Segment b = segments.get((i + 1) % segments.size());
						double dx = a.x - p.x() * BLOCKS_PER_METER;
						double dz = a.z - p.z() * BLOCKS_PER_METER;
						double x = dx * dir[0] - dz * dir[1];
						double z = dx * dir[1] + dz * dir[0];
						assertEquals(radius, Math.hypot(x, z), 1e-6);
						assertEquals(-x / radius, a.inwardX * dir[0] - a.inwardZ * dir[1], 2e-6);
						assertEquals(-z / radius, a.inwardX * dir[1] + a.inwardZ * dir[0], 2e-6);
						double angle = 2 * Math.asin(Math.hypot(b.x - a.x, b.z - a.z) / (2 * radius));
						assertTrue(angle > 0 && angle < Math.toRadians(10));
						arc += angle;
						assertTrue(a.top(a.surface) >= FELT_HEIGHT_BLOCKS && a.top(a.surface) <= RAIL_TOP_BLOCKS);
						if (a.surface == BilliardsTableGeometry.Surface.CUSHION
								&& (a.outerY == FELT_HEIGHT_BLOCKS || b.outerY == FELT_HEIGHT_BLOCKS)) {
							jaws++;
							assertTrue(a.top(a.surface) > FELT_HEIGHT_BLOCKS && b.top(a.surface) > FELT_HEIGHT_BLOCKS);
						}
						if (a.exterior) {
							assertEquals(1.0, Math.hypot(a.fasciaX, a.fasciaZ));
							assertEquals(RAIL_TOP_BLOCKS, a.outerY);
							double outer = BilliardsCueGeometry.CUSHION_DEPTH_BLOCKS
									+ BilliardsCueGeometry.RAIL_DEPTH_BLOCKS;
							for (BilliardsTableGeometry.RailBand band : BilliardsTableGeometry.railBands()) {
								double overX = Math.abs(a.outerX + a.fasciaX * band.depth / 2) - dims.halfLength() * BLOCKS_PER_METER - outer;
								double overZ = Math.abs(a.outerZ + a.fasciaZ * band.depth / 2) - dims.halfWidth() * BLOCKS_PER_METER - outer;
								assertTrue(Math.hypot(Math.max(0, overX), Math.max(0, overZ)) <= band.depth / 2 + 1e-6);
							}
							if (b.exterior && a.fasciaX != b.fasciaX) {
								corners++;
								assertEquals(0, a.fasciaX * b.fasciaX + a.fasciaZ * b.fasciaZ, 1e-6);
							}
						}
					}
					assertEquals(2 * Math.PI, arc, 1e-5);
					assertEquals(2, jaws);
					assertEquals(p.isCorner() ? 1 : 0, corners);
				}
			}
		}
	}
}
