package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballHitResult.Kind;

/** SI units. One block is one metre. Angular velocity follows the right-hand rule. */
public final class BaseballPhysics {
	public static final int STEPS = 5;
	public static final double DT = 0.05 / STEPS;
	public static final V UP = new V(0, 1, 0);
	public static final V ZERO = new V(0, 0, 0);

	private BaseballPhysics() {}

	public static final class V {
		public final double x, y, z;

		public V(double x, double y, double z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}

		public V add(V v) { return new V(x + v.x, y + v.y, z + v.z); }
		public V scale(double k) { return new V(x * k, y * k, z * k); }
		public double dot(V v) { return x * v.x + y * v.y + z * v.z; }
		public V cross(V v) { return new V(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x); }
		public double length() { return Math.sqrt(dot(this)); }
		public V unit() { return length() < 1e-9 ? ZERO : scale(1 / length()); }
	}

	public static final class Flight {
		public final V velocity, spin;

		public Flight(V velocity, V spin) {
			this.velocity = velocity;
			this.spin = spin;
		}

		public Flight step() {
			// Quadratic drag and a linear lift coefficient in the spin parameter R*w/v.
			V v = velocity;
			V acceleration = UP.scale(-9.80665).add(v.scale(-0.0061 * v.length()))
					.add(spin.cross(v).scale(0.00066));
			return new Flight(v.add(acceleration.scale(DT)), spin.scale(1 - 0.04 * DT));
		}

		public Flight collide(V normal, Surface surface) {
			double incoming = -velocity.dot(normal);
			if (incoming <= 0) return this;
			V tangent = velocity.add(normal.scale(incoming));
			boolean rolling = normal.y > 0 && incoming * surface.bounce < 0.55;
			double loss = rolling ? surface.friction * 9.80665 * DT : incoming * 0.15;
			double speed = tangent.length();
			V slide = speed <= loss ? ZERO : tangent.scale(1 - loss / speed);
			if (rolling) return new Flight(slide, normal.cross(slide).scale(1 / 0.037));
			return new Flight(slide.add(normal.scale(incoming * surface.bounce)), spin.scale(0.62));
		}
	}

	public enum Surface {
		GRASS(0.32, 0.42), DIRT(0.46, 0.3), HARD(0.64, 0.18);

		final double bounce, friction;

		Surface(double bounce, double friction) {
			this.bounce = bounce;
			this.friction = friction;
		}
	}

	public static Flight launch(V direction, double speed, double back, double side) {
		V aim = direction.unit();
		V axis = aim.cross(UP).unit();
		return new Flight(aim.scale(speed), axis.scale(back).add(axis.cross(aim).scale(side)));
	}

	public static Flight pitch(BaseballPitchType type, int ticks, V direction) {
		double speed = type.speedAt(ticks);
		double charge = speed / type.speed;
		return launch(direction, speed, type.backspin * charge, type.sidespin * charge);
	}

	/** Normalized offsets relative to the contact envelope. Positive height means contact below
	 * the ball center. Timing is signed seconds late. Incoming spin is in the outgoing frame. */
	public static BaseballHitResult hit(double horizontal, double height, double timing,
			double speed, double back, double side) {
		double late = timing / 0.12;
		double radius = horizontal * horizontal + height * height;
		if (radius > 1 || Math.abs(late) > 1) return new BaseballHitResult(Kind.SWING_MISS, 0, 0, 0, 0, 0);
		double quality = Math.max(0.15, 1 - 0.62 * radius - 0.55 * late * late);
		double exit = (45.8 + 0.16 * Math.min(50, Math.max(0, speed))) * quality;
		double launch = 9 + 72 * height + 0.006 * back;
		double spray = 66 * late + 55 * horizontal + 0.01 * side;
		double spin = (85 + 610 * height) * quality + 0.14 * back;
		Kind kind;
		if (Math.abs(spray) >= 45 || Math.abs(late) > 0.85 || Math.abs(horizontal) > 0.9) kind = Kind.FOUL;
		else if (launch < 0) kind = Kind.GROUNDER;
		else if (launch >= 40) kind = Kind.POP_UP;
		else if (launch >= 25 && launch <= 35 && exit >= 45 && spin >= 180 && Math.abs(spray) <= 25) kind = Kind.HOME_RUN;
		else kind = Kind.LINE_DRIVE;
		return new BaseballHitResult(kind, exit, launch, spray, spin, 4 * spray + 0.18 * side);
	}

	/** Closest approach on a swept segment, relative to the player's eyes. */
	public static boolean canCatch(boolean glove, V start, V delta, V look) {
		if (!glove || delta.dot(look) >= 0 || start.dot(look) <= 0) return false;
		V offset = start.add(look.scale(-0.85)).add(UP.scale(0.35));
		double t = Math.max(0, Math.min(1, -offset.dot(delta) / delta.dot(delta)));
		V closest = offset.add(delta.scale(t));
		return closest.dot(closest) <= 0.8 * 0.8;
	}
}
