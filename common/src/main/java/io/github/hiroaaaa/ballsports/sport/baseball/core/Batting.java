package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;

/** Batter coordinates in metres: right, up, towards the pitcher. Time in game ticks. */
public final class Batting {
	public static final int CONTACT = 3, END = 15;
	public static final float SIDE = 80;
	public static final double WIDTH = 0.34, HEIGHT = 0.42;
	public boolean active;
	public float bodyLockYaw, aimX, aimY;
	private float dx, dy;
	private int slot;

	public void enter(float yaw, int selected) {
		active = true;
		slot = selected;
		bodyLockYaw = yaw + SIDE;
		aimX = aimY = dx = dy = 0;
	}

	/** The menu itself belongs to vanilla. Only the gameplay press releases the stance. */
	public boolean leaveForMenu(boolean press, boolean screenOpen) {
		if (!active || !press || screenOpen) return false;
		active = false;
		return true;
	}

	/** Only the pending interaction may open the machine. Any intervening screen invalidates it. */
	public static final class MachineRequest {
		private long block, expires;
		private boolean pending;

		public void begin(long pos, long now) {
			block = pos;
			expires = now + 40;
			pending = true;
		}

		public void cancel() { pending = false; }

		public boolean accept(long pos, long now, boolean blocked) {
			if (!pending || block != pos) return false;
			cancel();
			return !blocked && now <= expires;
		}
	}

	public boolean check(boolean safe, int selected) {
		active &= safe && slot == selected;
		return active;
	}

	public float head(float yaw) {
		float delta = (yaw - bodyLockYaw) % 360;
		if (delta > 180) delta -= 360;
		if (delta < -180) delta += 360;
		return bodyLockYaw + Math.max(-88, Math.min(86, delta));
	}

	public static float limit(float value) {
		return Float.isFinite(value) ? Math.max(-1, Math.min(1, value)) : 0;
	}

	public void steer(float horizontal, float vertical) {
		dx = 0.52F * dx + 0.085F * limit(horizontal);
		dy = 0.52F * dy + 0.085F * limit(vertical);
		aimX = limit(aimX + dx);
		aimY = limit(aimY + dy);
		if (Math.abs(aimX) == 1 || Math.abs(dx) < 0.002F) dx = 0;
		if (Math.abs(aimY) == 1 || Math.abs(dy) < 0.002F) dy = 0;
	}

	public static double smooth(double t) {
		t = Math.min(1, Math.max(0, t));
		return t * t * (3 - 2 * t);
	}

	public static V zone(double x, double y) {
		return new V(0.72 + WIDTH * x, 1.10 + HEIGHT * y, 0.54);
	}

	public static final class Pose {
		public final V grip, axis, sweet;
		public final double turn, crouch, pivot;

		private Pose(V grip, V axis, double turn, double crouch, double pivot) {
			this.grip = grip;
			this.axis = axis.unit();
			this.sweet = grip.add(this.axis.scale(0.84));
			this.turn = turn;
			this.crouch = crouch;
			this.pivot = pivot;
		}

		/** Two bone IK with an outward elbow pole and a relaxed free hand outside stance. */
		public V[] arm(boolean right, double body, double weight) {
			double side = right ? 1 : -1;
			double yaw = body + Math.toRadians(turn);
			V shoulder = new V(side * 0.335 * Math.cos(yaw), 1.30 - crouch, -side * 0.335 * Math.sin(yaw));
			V wrist = hand(right);
			if (!right) wrist = mix(shoulder.add(new V(-0.04, -0.60, 0.06)), wrist, weight);
			V reach = wrist.add(shoulder.scale(-1));
			V pole = new V(side * 0.65, -1, -0.45);
			V normal = reach.unit();
			V bend = pole.add(normal.scale(-normal.dot(pole))).unit();
			double height = Math.sqrt(Math.max(0.001, 0.34*0.34 - reach.dot(reach)*0.25));
			V elbow = shoulder.add(reach.scale(0.5)).add(bend.scale(height));
			return new V[] { shoulder, elbow, wrist };
		}

		public V hand(boolean right) {
			return grip.add(axis.scale(right ? 0.095 : -0.095));
		}
	}

	private static V mix(V a, V b, double t) {
		return a.scale(1 - t).add(b.scale(t));
	}

	/** All cameras and the swept contact test sample the same grip and barrel axis. */
	public static Pose pose(double x, double y, double tick, double blend) {
		double load = smooth(tick) * (1 - smooth((tick - 1) / 2));
		double recover = smooth((tick - 8) / 7);
		double sweep = smooth((tick - 1) / 4);
		double finish = smooth((tick - 3) / 3);
		double turn = (12 * load - 107 * smooth((tick - 0.7) / 4.6)) * (1 - recover);
		V ready = new V(0.39 + 0.09*x, 1.38 + 0.19*y, -0.20 + 0.13*x - 0.10*load);
		V upright = new V(-0.16 + 0.23*x, 0.93 + 0.14*y, -0.44 + 0.28*y - 0.18*load);
		V target = zone(x, y);
		double angle = 0.30 + (sweep - 0.5) * 3.5;
		V barrel = new V(Math.cos(angle), 0.16*y + 0.44*finish, Math.sin(angle)).unit();
		V impact = target.add(new V(Math.cos(0.30), 0.16*y, Math.sin(0.30)).unit().scale(-0.84));
		V through = mix(impact, new V(-0.42, 1.43 + 0.10*y, -0.09), finish);
		double extend = smooth((tick - 0.9) / 2.1);
		// Move around the chest rather than interpolating through it between shoulders.
		double arc = 4 * extend * (1 - extend);
		V grip = mix(ready, through, extend * (1 - recover))
				.add(new V(0.30*arc, 0, 0.23*arc + 2.35*recover*(1-recover) + 0.40*finish*(1-finish)));
		V axis = mix(upright, mix(barrel, new V(-0.62, 0.66, -0.46), smooth((tick - 4) / 2.7)),
				smooth((tick - 1) / 1.6) * (1 - recover));
		return new Pose(mix(new V(0.39, 1.07, 0.22), grip, blend),
				mix(new V(0.21, 0.66, -0.69), axis, blend), turn * blend,
				(0.065 - 0.04*y + 0.035*load) * blend, sweep * (1 - recover) * blend);
	}

	public static final class Contact {
		public final double horizontal, height, timing;

		private Contact(V offset, double tick) {
			horizontal = offset.x / 0.37;
			height = offset.y / 0.185;
			timing = (CONTACT - tick) / 20;
		}
	}

	/** Minimize relative distance over both moving segments. Defer a still approaching
	 * endpoint to the next substep so the leading edge cannot steal a centered hit. */
	public Contact sweep(V start, V end, double tick, double duration) {
		if (tick < 1 || tick >= 5 || end.z >= start.z) return null;
		V a = start.add(pose(aimX, aimY, tick, 1).sweet.scale(-1));
		V b = end.add(pose(aimX, aimY, tick + duration, 1).sweet.scale(-1));
		V d = b.add(a.scale(-1));
		double t = -a.dot(d) / Math.max(1e-12, d.dot(d));
		if (t > 1 && tick + duration < 5) return null;
		t = Math.max(0, Math.min(1, t));
		V gap = a.add(d.scale(t));
		Contact hit = new Contact(gap, tick + t * duration);
		return hit.horizontal * hit.horizontal + hit.height * hit.height + gap.z * gap.z / 0.04 <= 1 ? hit : null;
	}
}
