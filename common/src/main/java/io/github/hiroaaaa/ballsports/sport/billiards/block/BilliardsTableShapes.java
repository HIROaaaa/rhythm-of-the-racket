package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import net.minecraft.util.function.BooleanBiFunction;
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
		for (BilliardsTableGeometry.Bounds box : BilliardsTableGeometry.collisionSlice(dims, fx, fz, dx, dz)) {
			shape = VoxelShapes.combine(shape,
					VoxelShapes.cuboid(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ),
					BooleanBiFunction.OR);
		}
		return shape.simplify();
	}
}
