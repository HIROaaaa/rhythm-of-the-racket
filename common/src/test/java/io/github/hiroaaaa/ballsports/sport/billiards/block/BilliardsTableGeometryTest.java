package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import org.junit.jupiter.api.Test;

import static io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry.BLOCKS_PER_METER;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BilliardsTableGeometryTest {
	@Test
	void allSixPocketFramesAreSolidInTheirOwnPartsAtEveryRotation() {
		for (TableDimensions dims : new TableDimensions[]{TableDimensions.STANDARD_CHINESE_EIGHT_BALL, TableDimensions.snooker()}) {
			for (PocketZone pocket : dims.pockets()) {
				double px = pocket.x() * BLOCKS_PER_METER;
				double pz = pocket.z() * BLOCKS_PER_METER;
				double outerX = Math.copySign(dims.halfLength() * BLOCKS_PER_METER + 0.256, px);
				double outerZ = Math.copySign(dims.halfWidth() * BLOCKS_PER_METER + 0.256, pz);
				for (int[] facing : new int[][]{{1, 0}, {0, 1}, {-1, 0}, {0, -1}}) {
					assertTrue(contains(dims, facing, px, 0.86, outerZ), pocket.name() + " exterior trim");
					if (pocket.isCorner()) {
						assertTrue(contains(dims, facing, outerX, 0.84, outerZ), pocket.name() + " outer corner");
						assertTrue(contains(dims, facing, outerX, 0.86, pz), pocket.name() + " end face");
					}
					double radius = pocket.openingRadius() * BLOCKS_PER_METER;
					for (int i = 0; i < 16; i++) {
						double angle = i * Math.PI / 8.0;
						double x = px + Math.cos(angle) * radius * 0.999;
						double z = pz + Math.sin(angle) * radius * 0.999;
						assertFalse(contains(dims, facing, x, 0.848, z), pocket.name() + " open rim");
					}
					assertFalse(contains(dims, facing, px, 0.845, pz), pocket.name() + " well opening");
				}
			}
		}
	}

	private static boolean contains(TableDimensions dims, int[] facing, double x, double y, double z) {
		double worldX = 0.5 + x * facing[0] - z * facing[1];
		double worldZ = 0.5 + x * facing[1] + z * facing[0];
		int dx = (int) Math.floor(worldX);
		int dz = (int) Math.floor(worldZ);
		for (BilliardsTableGeometry.Bounds box : BilliardsTableGeometry.collisionSlice(dims, facing[0], facing[1], dx, dz)) {
			if (box.minX <= worldX - dx && worldX - dx <= box.maxX
					&& box.minY <= y && y <= box.maxY
					&& box.minZ <= worldZ - dz && worldZ - dz <= box.maxZ) {
				return true;
			}
		}
		return false;
	}
}
