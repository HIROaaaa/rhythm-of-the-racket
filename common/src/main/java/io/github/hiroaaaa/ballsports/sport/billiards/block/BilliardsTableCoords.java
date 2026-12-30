package io.github.hiroaaaa.ballsports.sport.billiards.block;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Shared server/client coordinate transforms between table-local metric coordinates
 * and world space. The table geometry and block collision shapes use the same origin and scale.
 */
public final class BilliardsTableCoords {

	public static final float RENDER_SCALE = BilliardsCueGeometry.BLOCKS_PER_METER;
	public static final float FELT_Y = BilliardsCueGeometry.FELT_HEIGHT_BLOCKS;
	public static final float RAIL_TOP_Y = BilliardsCueGeometry.RAIL_TOP_BLOCKS;
	public static final float BALL_R = (float) (TableDimensions.STANDARD_CHINESE_EIGHT_BALL.ballRadius() * RENDER_SCALE);

	private BilliardsTableCoords() {
	}

	public static Vec3d localToWorld(BlockPos center, Direction facing, double lx, double lz) {
		return localToWorld(center, facing, lx, lz, TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
	}

	public static Vec3d localToWorld(BlockPos center,
									 Direction facing,
									 double lx,
									 double lz,
									 TableDimensions dims) {
		double fx = facing.getOffsetX();
		double fz = facing.getOffsetZ();
		double rx = -facing.getOffsetZ();
		double rz = facing.getOffsetX();
		double ballR = dims != null ? (dims.ballRadius() * RENDER_SCALE) : BALL_R;
		double wx = center.getX() + 0.5 + (lx * fx + lz * rx) * RENDER_SCALE;
		double wy = center.getY() + FELT_Y + ballR;
		double wz = center.getZ() + 0.5 + (lx * fz + lz * rz) * RENDER_SCALE;
		return new Vec3d(wx, wy, wz);
	}

	public static double[] worldToLocal(BlockPos center, Direction facing, double wx, double wz) {
		double dx = (wx - (center.getX() + 0.5)) / RENDER_SCALE;
		double dz = (wz - (center.getZ() + 0.5)) / RENDER_SCALE;
		double fx = facing.getOffsetX();
		double fz = facing.getOffsetZ();
		double rx = -facing.getOffsetZ();
		double rz = facing.getOffsetX();
		double lx = dx * fx + dz * fz;
		double lz = dx * rx + dz * rz;
		return new double[]{lx, lz};
	}

	public static Vec3d localYawToWorldDir(Direction facing, double localYaw) {
		double fx = facing.getOffsetX();
		double fz = facing.getOffsetZ();
		double rx = -facing.getOffsetZ();
		double rz = facing.getOffsetX();
		double cos = Math.cos(localYaw);
		double sin = Math.sin(localYaw);
		return new Vec3d(cos * fx + sin * rx, 0.0, cos * fz + sin * rz).normalize();
	}

	public static double worldDirToLocalYaw(Direction facing, double wx, double wz) {
		double fx = facing.getOffsetX();
		double fz = facing.getOffsetZ();
		double rx = -facing.getOffsetZ();
		double rz = facing.getOffsetX();
		double lx = wx * fx + wz * fz;
		double lz = wx * rx + wz * rz;
		return Math.atan2(lz, lx);
	}

	public static float localYawToMcYawDeg(Direction facing, double localYaw) {
		Vec3d dir = localYawToWorldDir(facing, localYaw);
		return (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
	}

	public static double mcYawDegToLocalYaw(Direction facing, float mcYawDeg) {
		double rad = Math.toRadians(mcYawDeg);
		double wx = -Math.sin(rad);
		double wz = Math.cos(rad);
		return worldDirToLocalYaw(facing, wx, wz);
	}

	private static final java.util.Map<World, java.util.Set<BilliardsTableBlockEntity>> LOADED_TABLES =
			java.util.Collections.synchronizedMap(new java.util.WeakHashMap<World, java.util.Set<BilliardsTableBlockEntity>>());

	public static void registerTable(World world, BilliardsTableBlockEntity table) {
		if (world == null || table == null || table.isRemoved()) {
			return;
		}
		LOADED_TABLES.computeIfAbsent(world,
				w -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(table);
	}

	public static void unregisterTable(World world, BilliardsTableBlockEntity table) {
		if (table == null) {
			return;
		}
		if (world != null) {
			java.util.Set<BilliardsTableBlockEntity> set = LOADED_TABLES.get(world);
			if (set != null) {
				set.remove(table);
			}
		} else {
			synchronized (LOADED_TABLES) {
				for (java.util.Set<BilliardsTableBlockEntity> set : LOADED_TABLES.values()) {
					set.remove(table);
				}
			}
		}
	}

	public static void clearWorld(World world) {
		if (world != null) {
			LOADED_TABLES.remove(world);
		}
	}

	public static void clearAll() {
		LOADED_TABLES.clear();
	}

	public static BilliardsTableBlockEntity findNearestTable(World world, Vec3d pos, double maxCenterDist) {
		if (world == null || pos == null || maxCenterDist <= 0.0) {
			return null;
		}
		java.util.Set<BilliardsTableBlockEntity> indexed = LOADED_TABLES.get(world);
		if (indexed == null || indexed.isEmpty()) {
			return null;
		}
		double bestDistSq = maxCenterDist * maxCenterDist;
		BilliardsTableBlockEntity best = null;
		java.util.Iterator<BilliardsTableBlockEntity> it = indexed.iterator();
		while (it.hasNext()) {
			BilliardsTableBlockEntity table = it.next();
			if (table == null || table.isRemoved() || table.getWorld() != world) {
				it.remove();
				continue;
			}
			BlockPos tPos = table.getPos();
			if (!world.isChunkLoaded(tPos)) {
				continue;
			}
			double distSq = Vec3d.ofCenter(tPos).squaredDistanceTo(pos);
			if (distSq <= bestDistSq) {
				bestDistSq = distSq;
				best = table;
			}
		}
		return best;
	}
}
