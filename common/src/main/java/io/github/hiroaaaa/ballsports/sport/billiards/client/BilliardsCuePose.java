package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import static io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords.FELT_Y;
import static io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableCoords.RENDER_SCALE;

final class BilliardsCuePose {
	final BilliardsCueGeometry.Axis axis;
	final double yaw;
	final double elevation;
	final double gap;
	final Vec3d side;

	private BilliardsCuePose(BilliardsCueGeometry.Axis axis, double yaw, double elevation, double stroke) {
		this.axis = axis;
		this.yaw = yaw;
		this.elevation = elevation;
		this.gap = BilliardsCueGeometry.strokeGap(axis, stroke);
		this.side = new Vec3d(-Math.sin(yaw), 0.0, Math.cos(yaw));
	}

	static BilliardsCuePose resolve(BilliardsTableBlockEntity table, double yaw, double elevation, double stroke,
								  double tipX, double tipY, boolean locked, double x, double z) {
		if (!Double.isFinite(yaw) || !Double.isFinite(tipX) || !Double.isFinite(tipY)
				|| (locked && (!Double.isFinite(x) || !Double.isFinite(z)))) {
			return null;
		}
		BallState cue = locked ? new BallState(BallId.CUE_BALL, x, z)
				: table.getMatchEngine().findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return null;
		}
		double pitch = BilliardsCueGeometry.clampElevation(elevation);
		if (!locked) {
			pitch = BilliardsCueGeometry.safeElevation(table.getDimensions(), table.getBalls(), cue,
					yaw, pitch, tipX, tipY);
			if (!BilliardsCueGeometry.isClear(table.getDimensions(), table.getBalls(), cue, yaw, pitch, tipX, tipY)) {
				return null;
			}
		}
		return new BilliardsCuePose(BilliardsCueGeometry.axis(cue, table.getDimensions().ballRadius(),
				yaw, pitch, tipX, tipY), yaw, pitch, stroke);
	}

	Vec3d point(double distance) {
		return new Vec3d((axis.x + axis.rearX * distance) * RENDER_SCALE,
				FELT_Y + (axis.y + axis.rearY * distance) * RENDER_SCALE,
				(axis.z + axis.rearZ * distance) * RENDER_SCALE);
	}

	Vec3d tip() {
		return point(gap);
	}

	Vec3d butt() {
		return point(gap + BilliardsCueGeometry.CUE_LENGTH);
	}

	Vec3d hand(boolean bridge, boolean left) {
		double distance = bridge ? BilliardsCueGeometry.FRONT_GRIP : BilliardsCueGeometry.REAR_GRIP + gap;
		Vec3d grip = point(distance);
		double elevationScale = Math.sin(elevation);
		double y = bridge ? FELT_Y + 0.043 : Math.max(FELT_Y + 0.043, grip.y - 0.034 - 0.036 * elevationScale);
		return new Vec3d(grip.x, y, grip.z).add(side.multiply(left ? -0.094 : 0.094));
	}

	static Vec3d toWorld(BilliardsTableBlockEntity table, Vec3d point) {
		Direction facing = table.getFacing();
		int x = facing.getOffsetX();
		int z = facing.getOffsetZ();
		return new Vec3d(table.getPos().getX() + 0.5 + point.x * x - point.z * z,
				table.getPos().getY() + point.y,
				table.getPos().getZ() + 0.5 + point.x * z + point.z * x);
	}
}
