package io.github.hiroaaaa.ballsports.sport.billiards.client;

/** Player model pixels (+Y down, +Z back). The torso frame follows the shot axis. */
final class BilliardsPlayerStance {
	private static final double CUE_SIDE_CLEARANCE = 6.5;
	private static final double BRIDGE_FRONT_CLEARANCE = 3.75;
	private static final double ARM_LENGTH = 10.0;
	private static final double MAX_ARM_LENGTH = 13.5;

	private BilliardsPlayerStance() {
	}

	static Result solve(Point tip, Point butt, Point rearGrip, Point bridgeGrip, double rearYaw,
						double elevation, boolean leftHanded, boolean rest, double blend) {
		double side = leftHanded ? 1.0 : -1.0;
		double pitch = (Math.toRadians(rest ? 24.0 : 45.0) - 0.24 * elevation) * blend;
		Point lateral = new Point(Math.cos(rearYaw), 0.0, -Math.sin(rearYaw));
		Point rearward = new Point(Math.sin(rearYaw), 0.0, Math.cos(rearYaw));
		Point down = new Point(0.0, Math.cos(pitch), 0.0).add(rearward.multiply(Math.sin(pitch)));
		Point back = rearward.multiply(Math.cos(pitch)).add(new Point(0.0, -Math.sin(pitch), 0.0));

		// Translate hips and shoulders together. Keeping both cue endpoints outboard also clears the entire shaft.
		double cueSide = Math.min(side * tip.dot(lateral), side * butt.dot(lateral));
		Point hip = lateral.multiply(side * (cueSide - CUE_SIDE_CLEARANCE))
				.add(new Point(0.0, 12.0 + (rest ? 0.35 : 1.40) * blend, 0.0));
		Point neck = hip.add(down.multiply(-12.0));

		// The bridge crosses toward the shaft ahead of the chest. The grip stays under the shaft when reachable.
		Point bridgeShoulder = toModel(neck, lateral, down, back, -side * 5.45, 1.3, -BRIDGE_FRONT_CLEARANCE);
		Point bridgeReach = bridgeGrip.subtract(bridgeShoulder);
		double across = bridgeReach.dot(lateral);
		double ahead = -bridgeReach.dot(rearward);
		double forwardReach = Math.sqrt(Math.max(0.0,
				MAX_ARM_LENGTH * MAX_ARM_LENGTH - across * across - bridgeReach.y * bridgeReach.y));
		Point slide = rearward.multiply(-Math.min(7.0, Math.max(0.0, ahead - forwardReach)));
		hip = hip.add(slide);
		neck = neck.add(slide);
		bridgeShoulder = bridgeShoulder.add(slide);
		Point bridgeHand = bridgeGrip.add(rearward.multiply(Math.min(0.0,
				(-BRIDGE_FRONT_CLEARANCE - bridgeGrip.subtract(neck).dot(back)) / Math.cos(pitch))));
		Point rearShoulder = toModel(neck, lateral, down, back, side * 5.8, 2.0, 0.0);
		Point rearHand = rearGrip.add(lateral.multiply(side * Math.max(0.0,
				5.8 - side * rearGrip.subtract(neck).dot(lateral))));
		return new Result(hip, neck, lateral, down, back, rearYaw, pitch,
				new Arm(bridgeShoulder, bridgeHand), new Arm(rearShoulder, rearHand));
	}

	private static Point toModel(Point neck, Point lateral, Point down, Point back, double x, double y, double z) {
		return neck.add(lateral.multiply(x)).add(down.multiply(y)).add(back.multiply(z));
	}

	static final class Result {
		final Point hip;
		final Point neck;
		final double yaw;
		final double pitch;
		final Arm bridge;
		final Arm rear;
		private final Point lateral;
		private final Point down;
		private final Point back;

		private Result(Point hip, Point neck, Point lateral, Point down, Point back, double yaw, double pitch,
					   Arm bridge, Arm rear) {
			this.hip = hip;
			this.neck = neck;
			this.lateral = lateral;
			this.down = down;
			this.back = back;
			this.yaw = yaw;
			this.pitch = pitch;
			this.bridge = bridge;
			this.rear = rear;
		}

		Point toTorso(Point point) {
			Point offset = point.subtract(neck);
			return new Point(offset.dot(lateral), offset.dot(down), offset.dot(back));
		}
	}

	static final class Arm {
		final Point shoulder;
		final Point hand;
		final double yaw;
		final double pitch;
		final double scale;

		private Arm(Point shoulder, Point target) {
			this.shoulder = shoulder;
			Point direction = target.subtract(shoulder);
			double horizontal = Math.hypot(direction.x, direction.z);
			double length = Math.hypot(horizontal, direction.y);
			double reach = Math.min(length, MAX_ARM_LENGTH);
			this.hand = length == 0.0 ? shoulder : shoulder.add(direction.multiply(reach / length));
			this.pitch = Math.atan2(horizontal, direction.y);
			this.yaw = Math.atan2(direction.x, direction.z);
			this.scale = Math.max(0.001, reach / ARM_LENGTH);
		}
	}

	static final class Point {
		final double x;
		final double y;
		final double z;

		Point(double x, double y, double z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}

		Point add(Point other) {
			return new Point(x + other.x, y + other.y, z + other.z);
		}

		Point subtract(Point other) {
			return new Point(x - other.x, y - other.y, z - other.z);
		}

		Point multiply(double factor) {
			return new Point(x * factor, y * factor, z * factor);
		}

		double dot(Point other) {
			return x * other.x + y * other.y + z * other.z;
		}
	}
}
