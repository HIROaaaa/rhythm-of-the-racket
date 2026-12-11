package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;

final class BilliardsTableShapes {
	private static final int OFFSET = 3;
	private static final int SPAN = 2 * OFFSET + 1;
	private static final VoxelShape[][][] POOL = build(TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
	private static final VoxelShape[][][] SNOOKER = build(TableDimensions.STANDARD_SNOOKER);

	private BilliardsTableShapes() {
	}

	static VoxelShape get(boolean snooker, Direction facing, int dx, int dz) {
		return (snooker ? SNOOKER : POOL)[facing.ordinal()][dx + OFFSET][dz + OFFSET];
	}

	private static VoxelShape[][][] build(TableDimensions dims) {
		VoxelShape[][][] shapes = new VoxelShape[Direction.values().length][SPAN][SPAN];
		for (Direction facing : Direction.Type.HORIZONTAL) {
			for (int dx = -OFFSET; dx <= OFFSET; dx++) {
				for (int dz = -OFFSET; dz <= OFFSET; dz++) {
					shapes[facing.ordinal()][dx + OFFSET][dz + OFFSET] = slice(dims, facing, dx, dz);
				}
			}
		}
		return shapes;
	}

	private static VoxelShape slice(TableDimensions dims, Direction facing, int dx, int dz) {
		int fx = facing.getOffsetX();
		int fz = facing.getOffsetZ();
		VoxelShape shape = VoxelShapes.empty();
		for (BilliardsTableGeometry.Piece box : BilliardsTableGeometry.pieces(dims)) {
			double x = 0.5 - dx + box.x * fx - box.z * fz;
			double z = 0.5 - dz + box.x * fz + box.z * fx;
			double hx = 0.5 * (box.width * Math.abs(fx) + box.depth * Math.abs(fz));
			double hz = 0.5 * (box.width * Math.abs(fz) + box.depth * Math.abs(fx));
			double minX = Math.max(0.0, x - hx);
			double minZ = Math.max(0.0, z - hz);
			double maxX = Math.min(1.0, x + hx);
			double maxZ = Math.min(1.0, z + hz);
			if (maxX > minX && maxZ > minZ) {
				shape = VoxelShapes.union(shape,
						VoxelShapes.cuboid(minX, box.y, minZ, maxX, box.y + box.height, maxZ));
			}
		}
		return shape.simplify();
	}
}
