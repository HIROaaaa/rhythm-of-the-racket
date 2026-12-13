package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Flight;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

public final class Practice {
	public static final int MACHINE = 18, WALL = 22, BACK = -9, HALF = 6, ROOF = 20;
	public static final int WARNING = 20, WINDUP = 24, RECOVERY = 12;
	public static final int[] INTERVALS = {60, 70, 80, 90};
	public static final int[] LIMITS = {5, 10, 0};
	private static final double[] SPEEDS = {70/3.6, 90/3.6, 110/3.6, 125/3.6};

	private Practice() {}

	public static int roof(int x) { return ROOF - Math.abs(x)/2; }

	public static boolean clearLane(int x, int y, int z) {
		return y > 0 && y <= 3 && Math.abs(x) <= 1 && z >= BACK && z <= 2;
	}

	public static boolean ready(boolean player, boolean active, boolean waiting) {
		return player ? active : waiting;
	}

	public static int stock(int size, IntPredicate hasBall) {
		for (int i = 0; i < size; i++) if (hasBall.test(i)) return i;
		return -1;
	}

	public static boolean release(int slot, BooleanSupplier spawn, IntConsumer consume) {
		if (slot < 0 || !spawn.getAsBoolean()) return false;
		consume.accept(slot);
		return true;
	}

	/** Repeated pose heartbeats cannot restart or fast-forward an already playing swing. */
	public static final class SwingClock {
		private double sequence = Double.NEGATIVE_INFINITY;
		private double start = Double.NEGATIVE_INFINITY;

		public void sync(double id, double age, double now) {
			if (id <= sequence) return;
			sequence = id;
			start = now - (age < Batting.END ? Math.min(1, age) : Batting.END);
		}

		public double elapsed(double now) { return now - start; }
	}

	public static final class Round {
		public int pitches, hits, homers;
		private int countdown = WARNING;
		public enum Event { WAIT, BEEP, FIRE, END }

		public Event advance(boolean ready, int limit, int interval) {
			boolean done = limit > 0 && pitches >= limit;
			if (!ready && !done) {
				countdown = WARNING;
				return Event.WAIT;
			}
			if (countdown == 0) {
				if (done) return Event.END;
				pitches++;
				countdown = interval - 1;
				return Event.FIRE;
			}
			int left = countdown--;
			return !done && (left == WARNING || left == 10) ? Event.BEEP : Event.WAIT;
		}
	}

	public static boolean homer(boolean struck, boolean direct, boolean board, double distance, double angle) {
		return struck && direct && (board || distance >= 110 && angle >= 25 && angle <= 35);
	}

	public static V scatter(double x, double y, int tier) {
		double spread = 0.52 + 0.14 * tier;
		return new V(x * Batting.WIDTH * spread, y * Batting.HEIGHT * spread, 0);
	}

	public static double speed(int tier) { return SPEEDS[tier]; }

	/** Iterate the actual drag/Magnus integrator, correcting the release direction at the plate plane. */
	public static Flight aim(V target, BaseballPitchType type, double fastSpeed, boolean magic) {
		// Keep slow off-speed pitches above the minimum carry speed for a full lane.
		double ratio = type.speed / BaseballPitchType.FASTBALL.speed;
		double speed = fastSpeed * (1 - (1-ratio)*Math.min(1,fastSpeed/34));
		double spin = magic ? 1.36 : 1;
		V horizontal = new V(target.x, 0, target.z);
		V direction = horizontal.unit();
		V guess = target;
		Flight result = null;
		for (int pass = 0; pass < 12; pass++) {
			result = BaseballPhysics.launch(guess, speed, type.backspin*spin, type.sidespin*spin);
			Crossing crossing = predict(result, direction, horizontal.length());
			if (crossing == null) return null;
			V error = target.add(crossing.point.scale(-1));
			if (error.length() < 0.002) break;
			guess = guess.add(error);
		}
		return result;
	}

	public static final class Crossing {
		public final V point;
		public final double ticks;

		Crossing(V point, double ticks) {
			this.point = point;
			this.ticks = ticks;
		}
	}

	public static Crossing predict(Flight flight, V forward, double distance) {
		return integrate(flight, forward, distance, null);
	}

	public static List<V> trace(Flight flight, V forward, double distance) {
		List<V> points = new ArrayList<>();
		points.add(BaseballPhysics.ZERO);
		Crossing end = integrate(flight, forward, distance, points);
		if (end == null) return Collections.emptyList();
		points.add(end.point);
		return points;
	}

	private static Crossing integrate(Flight flight, V forward, double distance, List<V> points) {
		if (distance <= 0) return null;
		V p = BaseballPhysics.ZERO;
		for (int i = 0; i < 220; i++) {
			flight = flight.step();
			V delta = flight.velocity.scale(BaseballPhysics.DT);
			double along = delta.dot(forward);
			if (along <= 0) return null;
			double t = (distance - p.dot(forward)) / along;
			if (t <= 1) return new Crossing(p.add(delta.scale(t)), (i+t)/BaseballPhysics.STEPS);
			p = p.add(delta);
			if (points != null && i%3 == 2) points.add(p);
		}
		return null;
	}

	public static int pitchType(int tier, double roll) {
		double fast = 0.90 - tier*0.17;
		return roll < fast ? 0 : Math.min(3, 1 + (int) ((roll-fast)*3/(1-fast)));
	}

	public static double pitchSpeed(int tier) { return 20 + tier*3.75; }
	public static double pitchSpread(int tier) { return 1.55 - tier*0.21; }
	public static double aimError(int tier) { return 0.52 - tier*0.125; }
	public static double timingError(int tier) { return 2.15 - tier*0.52; }

	public static final class Motion {
		public enum Phase { WALK, READY, WINDUP, RELEASE, FOLLOW, REST }
		public int tick;
		private int still;

		public Phase advance(boolean positioned, boolean pitcher, boolean target, int tier) {
			if (!positioned) {
				still = tick = 0;
				return Phase.WALK;
			}
			if (++still < 5) return Phase.WALK;
			if (!pitcher || !target) {
				tick = 0;
				return Phase.READY;
			}
			if (++tick > 96 - tier*5) tick = 1;
			if (tick < WINDUP) return Phase.WINDUP;
			if (tick == WINDUP) return Phase.RELEASE;
			return tick <= WINDUP + RECOVERY ? Phase.FOLLOW : Phase.REST;
		}
	}
}
