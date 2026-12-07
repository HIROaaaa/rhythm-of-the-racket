package io.github.hiroaaaa.ballsports.sport.billiards.core.physics;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Deterministic 2D/3D billiards rigid-body physics engine (pure Java, zero MC imports):
 * adaptive substepping, sliding-to-rolling transition, equal-mass ball-ball collisions,
 * rail restitution with English throw, pocket funneling, and rest convergence.
 */
public final class BilliardsPhysics {

	public static final double DEFAULT_DT = 1.0 / 240.0;
	public static final double GRAVITY = 9.81;
	public static final double MU_SLIDE = 0.20;
	public static final double MU_ROLL = 0.015;
	public static final double BALL_RESTITUTION = 0.98;
	public static final double CUSHION_RESTITUTION = 0.80;
	public static final double CUSHION_ENGLISH_FACTOR = 0.28;
	public static final double POCKET_FUNNEL_ACCEL = 1.80;
	public static final double MIN_SHOT_SPEED = 0.45;
	public static final double CONTROL_SHOT_SPEED = 6.80;
	public static final double MAX_SHOT_SPEED = 10.50;
	public static final double SLIP_EPS = 0.02;
	public static final double STOP_SPEED_EPS = 0.008;
	public static final double STOP_SPIN_EPS = 0.35;
	public static final double MAX_SIM_SECONDS = 30.0;

	public interface TraceRecorder {
		void onBallCollision(BallState a, BallState b);

		void onRailCollision(BallState ball);

		void onBallPocketed(BallState ball, PocketZone pocket);
	}

	public static final class ShotTrace {
		private final BallId firstHitBall;
		private final List<BallId> pocketedOrder;
		private final boolean anyRailAfterFirstContact;
		private final Set<BallId> objectBallsHitRail;
		private final int totalBallCollisions;
		private final int totalRailCollisions;
		private final double simulatedSeconds;
		private final boolean settled;

		public ShotTrace(BallId firstHitBall,
						 List<BallId> pocketedOrder,
						 boolean anyRailAfterFirstContact,
						 Set<BallId> objectBallsHitRail,
						 int totalBallCollisions,
						 int totalRailCollisions,
						 double simulatedSeconds,
						 boolean settled) {
			this.firstHitBall = firstHitBall;
			this.pocketedOrder = Collections.unmodifiableList(new ArrayList<BallId>(pocketedOrder));
			this.anyRailAfterFirstContact = anyRailAfterFirstContact;
			this.objectBallsHitRail = Collections.unmodifiableSet(new LinkedHashSet<BallId>(objectBallsHitRail));
			this.totalBallCollisions = totalBallCollisions;
			this.totalRailCollisions = totalRailCollisions;
			this.simulatedSeconds = simulatedSeconds;
			this.settled = settled;
		}

		public BallId firstHitBall() {
			return this.firstHitBall;
		}

		public List<BallId> pocketedOrder() {
			return this.pocketedOrder;
		}

		public boolean anyRailAfterFirstContact() {
			return this.anyRailAfterFirstContact;
		}

		public Set<BallId> objectBallsHitRail() {
			return this.objectBallsHitRail;
		}

		public int totalBallCollisions() {
			return this.totalBallCollisions;
		}

		public int totalRailCollisions() {
			return this.totalRailCollisions;
		}

		public double simulatedSeconds() {
			return this.simulatedSeconds;
		}

		public boolean isSettled() {
			return this.settled;
		}
	}

	private static final class MutableTraceRecorder implements TraceRecorder {
		BallId firstHitBall;
		final List<BallId> pocketedOrder = new ArrayList<BallId>();
		boolean anyRailAfterFirstContact;
		final Set<BallId> objectBallsHitRail = new LinkedHashSet<BallId>();
		int totalBallCollisions;
		int totalRailCollisions;

		@Override
		public void onBallCollision(BallState a, BallState b) {
			this.totalBallCollisions++;
			if (this.firstHitBall == null) {
				if (a.id().isCueBall() && b.id().isObjectBall()) {
					this.firstHitBall = b.id();
				} else if (b.id().isCueBall() && a.id().isObjectBall()) {
					this.firstHitBall = a.id();
				}
			}
		}

		@Override
		public void onRailCollision(BallState ball) {
			this.totalRailCollisions++;
			if (this.firstHitBall != null) {
				this.anyRailAfterFirstContact = true;
			}
			if (ball.id().isObjectBall()) {
				this.objectBallsHitRail.add(ball.id());
			}
		}

		@Override
		public void onBallPocketed(BallState ball, PocketZone pocket) {
			this.pocketedOrder.add(ball.id());
		}

		ShotTrace build(double simulatedSeconds, boolean settled) {
			return new ShotTrace(
					this.firstHitBall,
					this.pocketedOrder,
					this.anyRailAfterFirstContact,
					this.objectBallsHitRail,
					this.totalBallCollisions,
					this.totalRailCollisions,
					simulatedSeconds,
					settled);
		}
	}

	private BilliardsPhysics() {
	}

	/**
	 * Strikes the cue ball with initial velocity, topspin/backspin, and side English.
	 */
	public static void applyShot(BallState cueBall, ShotInput input, TableDimensions dims) {
		if (cueBall == null || input == null || dims == null) {
			return;
		}
		double effPower = input.effectivePower();
		if (effPower <= 1.0e-6) {
			cueBall.stop();
			return;
		}
		// Keep low-to-medium positional control calibrated while ramping smoothly to explosive break speeds near full power.
		double v0 = MIN_SHOT_SPEED
				+ (CONTROL_SHOT_SPEED - MIN_SHOT_SPEED) * Math.pow(effPower, 1.15)
				+ (MAX_SHOT_SPEED - CONTROL_SHOT_SPEED) * Math.pow(effPower, 7.0);
		double ux = Math.cos(input.yaw());
		double uz = Math.sin(input.yaw());
		double r = dims.ballRadius();

		cueBall.setVelocity(v0 * ux, v0 * uz);
		cueBall.setSpinDirection(ux, uz);
		cueBall.setSpinTop((v0 / r) * (1.25 * input.effectiveTipY()));
		cueBall.setSpinSide((v0 / r) * (1.35 * input.effectiveTipX()));
	}

	public static boolean isTableAtRest(List<BallState> balls, TableDimensions dims) {
		double r = dims.ballRadius();
		for (int i = 0; i < balls.size(); i++) {
			if (balls.get(i).isMoving(STOP_SPEED_EPS, STOP_SPIN_EPS, r)) {
				return false;
			}
		}
		return true;
	}

	public static void step(List<BallState> balls, TableDimensions dims, double dt) {
		step(balls, dims, dt, BALL_RESTITUTION, null);
	}

	public static void step(List<BallState> balls, TableDimensions dims, double dt, TraceRecorder recorder) {
		step(balls, dims, dt, BALL_RESTITUTION, recorder);
	}

	public static void step(List<BallState> balls,
							TableDimensions dims,
							double dt,
							double ballRestitution,
							TraceRecorder recorder) {
		if (dt <= 0.0 || balls == null || balls.isEmpty()) {
			return;
		}
		double maxSpeed = 0.0;
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (!b.isPocketed()) {
				double spd = b.speed();
				if (spd > maxSpeed) {
					maxSpeed = spd;
				}
			}
		}
		double maxStepDist = Math.max(1.0e-4, 0.25 * dims.ballRadius());
		int substeps = Math.max(1, (int) Math.ceil((maxSpeed * dt) / maxStepDist));
		if (substeps > 96) {
			substeps = 96;
		}
		double subDt = dt / substeps;
		for (int s = 0; s < substeps; s++) {
			stepSubstep(balls, dims, subDt, ballRestitution, recorder);
		}
	}

	public static ShotTrace simulateShot(List<BallState> balls, TableDimensions dims, ShotInput input) {
		BallState cue = findCueBall(balls);
		if (cue == null || cue.isPocketed()) {
			return new ShotTrace(null, Collections.<BallId>emptyList(), false,
					Collections.<BallId>emptySet(), 0, 0, 0.0, true);
		}
		applyShot(cue, input, dims);
		MutableTraceRecorder recorder = new MutableTraceRecorder();
		double t = 0.0;
		int maxSteps = (int) Math.ceil(MAX_SIM_SECONDS / DEFAULT_DT);
		boolean settled = false;
		for (int i = 0; i < maxSteps; i++) {
			step(balls, dims, DEFAULT_DT, BALL_RESTITUTION, recorder);
			t += DEFAULT_DT;
			if (isTableAtRest(balls, dims)) {
				settled = true;
				break;
			}
		}
		return recorder.build(t, settled);
	}

	private static BallState findCueBall(List<BallState> balls) {
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.id().isCueBall()) {
				return b;
			}
		}
		return null;
	}

	private static void stepSubstep(List<BallState> balls,
									TableDimensions dims,
									double dt,
									double ballRestitution,
									TraceRecorder recorder) {
		int count = balls.size();
		for (int i = 0; i < count; i++) {
			BallState b = balls.get(i);
			if (b.isPocketed()) {
				continue;
			}
			b.setPosition(b.x() + b.vx() * dt, b.z() + b.vz() * dt);
		}

		resolvePockets(balls, dims, dt, recorder);
		resolveCushions(balls, dims, recorder);
		resolveBallCollisions(balls, dims, ballRestitution, recorder);
		resolveFrictionAndSpin(balls, dims, dt);
		enforceHardTableBounds(balls, dims, recorder);
	}

	private static void resolvePockets(List<BallState> balls,
									   TableDimensions dims,
									   double dt,
									   TraceRecorder recorder) {
		List<PocketZone> pockets = dims.pockets();
		double r = dims.ballRadius();
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed()) {
				continue;
			}
			boolean inMouth = dims.isInsideAnyPocketMouth(b.x(), b.z());
			boolean pastThroat = Math.abs(b.x()) > dims.halfLength() - r * 0.35
					|| Math.abs(b.z()) > dims.halfWidth() - r * 0.35;
			for (int p = 0; p < pockets.size(); p++) {
				PocketZone pocket = pockets.get(p);
				double dx = pocket.x() - b.x();
				double dz = pocket.z() - b.z();
				double dist = Math.hypot(dx, dz);
				boolean backstopCapture = inMouth && pastThroat && dist <= pocket.funnelRadius() * 1.15;
				if (dist <= pocket.captureRadius() || backstopCapture) {
					b.markPocketed(pocket.id());
					if (recorder != null) {
						recorder.onBallPocketed(b, pocket);
					}
					break;
				}
				if (dist <= pocket.funnelRadius() && dist > 1.0e-7) {
					double pull = POCKET_FUNNEL_ACCEL * dt;
					b.setVelocity(b.vx() + (dx / dist) * pull, b.vz() + (dz / dist) * pull);
				}
			}
		}
	}

	private static void enforceHardTableBounds(List<BallState> balls,
											   TableDimensions dims,
											   TraceRecorder recorder) {
		double r = dims.ballRadius();
		double minX = -dims.halfLength() + r;
		double maxX = dims.halfLength() - r;
		double minZ = -dims.halfWidth() + r;
		double maxZ = dims.halfWidth() - r;

		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed()) {
				continue;
			}
			if (!Double.isFinite(b.x()) || !Double.isFinite(b.z())
					|| !Double.isFinite(b.vx()) || !Double.isFinite(b.vz())) {
				b.setPosition(0.0, 0.0);
				b.stop();
				continue;
			}
			boolean outsideBed = b.x() < -dims.halfLength() || b.x() > dims.halfLength()
					|| b.z() < -dims.halfWidth() || b.z() > dims.halfWidth();
			boolean outsidePlayable = !dims.isInsideAnyPocketMouth(b.x(), b.z())
					&& (b.x() < minX || b.x() > maxX || b.z() < minZ || b.z() > maxZ);
			if (!outsideBed && !outsidePlayable) {
				continue;
			}

			PocketZone nearest = dims.findNearestPocket(b.x(), b.z());
			if (nearest != null && nearest.distanceTo(b.x(), b.z()) <= nearest.funnelRadius() * 1.25) {
				b.markPocketed(nearest.id());
				if (recorder != null) {
					recorder.onBallPocketed(b, nearest);
				}
				continue;
			}

			boolean hitRail = false;
			double cx = Math.max(minX, Math.min(maxX, b.x()));
			double cz = Math.max(minZ, Math.min(maxZ, b.z()));
			if (b.x() < minX) {
				b.setPosition(minX, cz);
				hitRail |= bounceSingleCushion(b, 1.0, 0.0, r);
			} else if (b.x() > maxX) {
				b.setPosition(maxX, cz);
				hitRail |= bounceSingleCushion(b, -1.0, 0.0, r);
			}
			if (b.z() < minZ) {
				b.setPosition(cx, minZ);
				hitRail |= bounceSingleCushion(b, 0.0, 1.0, r);
			} else if (b.z() > maxZ) {
				b.setPosition(cx, maxZ);
				hitRail |= bounceSingleCushion(b, 0.0, -1.0, r);
			}
			b.setPosition(Math.max(minX, Math.min(maxX, b.x())), Math.max(minZ, Math.min(maxZ, b.z())));
			if (hitRail && recorder != null) {
				recorder.onRailCollision(b);
			}
		}
	}

	private static void resolveCushions(List<BallState> balls,
										TableDimensions dims,
										TraceRecorder recorder) {
		double r = dims.ballRadius();
		double minX = -dims.halfLength() + r;
		double maxX = dims.halfLength() - r;
		double minZ = -dims.halfWidth() + r;
		double maxZ = dims.halfWidth() - r;

		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed() || dims.isInsideAnyPocketMouth(b.x(), b.z())) {
				continue;
			}
			boolean hitRail = false;
			if (b.x() < minX) {
				b.setPosition(minX, b.z());
				hitRail |= bounceSingleCushion(b, 1.0, 0.0, r);
			} else if (b.x() > maxX) {
				b.setPosition(maxX, b.z());
				hitRail |= bounceSingleCushion(b, -1.0, 0.0, r);
			}
			if (b.z() < minZ) {
				b.setPosition(b.x(), minZ);
				hitRail |= bounceSingleCushion(b, 0.0, 1.0, r);
			} else if (b.z() > maxZ) {
				b.setPosition(b.x(), maxZ);
				hitRail |= bounceSingleCushion(b, 0.0, -1.0, r);
			}
			if (hitRail && recorder != null) {
				recorder.onRailCollision(b);
			}
		}
	}

	private static boolean bounceSingleCushion(BallState b, double nx, double nz, double r) {
		double vn = b.vx() * nx + b.vz() * nz;
		if (vn >= 0.0) {
			return false;
		}
		double tx = nz;
		double tz = -nx;
		double vt = b.vx() * tx + b.vz() * tz;

		double vnAfter = -CUSHION_RESTITUTION * vn;
		double vtAfter = vt * 0.96 + CUSHION_ENGLISH_FACTOR * b.spinSide() * r;

		b.setVelocity(vnAfter * nx + vtAfter * tx, vnAfter * nz + vtAfter * tz);
		b.setSpinSide(b.spinSide() * 0.45);
		b.setSpinTop(b.spinTop() * 0.70);
		double spd = b.speed();
		if (spd > 1.0e-6) {
			b.setSpinDirection(b.vx() / spd, b.vz() / spd);
		}
		return true;
	}

	private static void resolveBallCollisions(List<BallState> balls,
											  TableDimensions dims,
											  double restitution,
											  TraceRecorder recorder) {
		double minDist = 2.0 * dims.ballRadius();
		double minDistSq = minDist * minDist;
		int count = balls.size();

		for (int iter = 0; iter < 2; iter++) {
			for (int i = 0; i < count; i++) {
				BallState a = balls.get(i);
				if (a.isPocketed()) {
					continue;
				}
				for (int j = i + 1; j < count; j++) {
					BallState b = balls.get(j);
					if (b.isPocketed()) {
						continue;
					}
					double dx = b.x() - a.x();
					double dz = b.z() - a.z();
					double distSq = dx * dx + dz * dz;
					if (distSq >= minDistSq) {
						continue;
					}
					double dist = Math.sqrt(distSq);
					double nx;
					double nz;
					if (dist > 1.0e-9) {
						nx = dx / dist;
						nz = dz / dist;
					} else {
						nx = 1.0;
						nz = 0.0;
					}
					double overlap = minDist - dist;
					if (overlap > 0.0) {
						double half = 0.5 * overlap;
						a.setPosition(a.x() - nx * half, a.z() - nz * half);
						b.setPosition(b.x() + nx * half, b.z() + nz * half);
					}

					double rvx = b.vx() - a.vx();
					double rvz = b.vz() - a.vz();
					double relNormal = rvx * nx + rvz * nz;
					if (relNormal < 0.0) {
						double jImpulse = -0.5 * (1.0 + restitution) * relNormal;
						a.setVelocity(a.vx() - jImpulse * nx, a.vz() - jImpulse * nz);
						b.setVelocity(b.vx() + jImpulse * nx, b.vz() + jImpulse * nz);
						if (recorder != null) {
							recorder.onBallCollision(a, b);
						}
					}
				}
			}
		}
	}

	private static void resolveFrictionAndSpin(List<BallState> balls, TableDimensions dims, double dt) {
		double r = dims.ballRadius();
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed()) {
				continue;
			}
			double dx = b.spinDirX();
			double dz = b.spinDirZ();
			double px = -dz;
			double pz = dx;

			double vAlong = b.vx() * dx + b.vz() * dz;
			double vPerp = b.vx() * px + b.vz() * pz;

			double spinLinear = b.spinTop() * r;
			double slipAlong = vAlong - spinLinear;
			double slipMag = Math.hypot(slipAlong, vPerp);

			if (slipMag > SLIP_EPS) {
				double maxDelta = 3.5 * MU_SLIDE * GRAVITY * dt;
				if (Math.abs(slipAlong) > 1.0e-7) {
					double deltaSlip = -Math.signum(slipAlong) * Math.min(Math.abs(slipAlong), maxDelta);
					vAlong += (2.0 / 7.0) * deltaSlip;
					double nextSpinLinear = spinLinear - (5.0 / 7.0) * deltaSlip;
					b.setSpinTop(nextSpinLinear / r);
				}
				if (Math.abs(vPerp) > 1.0e-7) {
					double perpDrop = Math.min(Math.abs(vPerp), MU_SLIDE * GRAVITY * dt);
					vPerp -= Math.signum(vPerp) * perpDrop;
				}
				b.setVelocity(vAlong * dx + vPerp * px, vAlong * dz + vPerp * pz);
			} else {
				double speed = b.speed();
				if (speed > 1.0e-6) {
					double decel = MU_ROLL * GRAVITY * dt;
					double nextSpeed = Math.max(0.0, speed - decel);
					double ratio = nextSpeed / speed;
					b.setVelocity(b.vx() * ratio, b.vz() * ratio);
					if (nextSpeed > 1.0e-6) {
						b.setSpinDirection(b.vx() / nextSpeed, b.vz() / nextSpeed);
						b.setSpinTop(nextSpeed / r);
					} else {
						b.setSpinTop(0.0);
					}
				} else {
					b.setSpinTop(0.0);
				}
			}

			double sideSpin = b.spinSide();
			if (Math.abs(sideSpin) > 1.0e-6) {
				double sideDrop = Math.min(Math.abs(sideSpin), (1.6 + 0.85 * Math.abs(sideSpin)) * dt);
				b.setSpinSide(sideSpin - Math.signum(sideSpin) * sideDrop);
			}

			if (!b.isMoving(STOP_SPEED_EPS, STOP_SPIN_EPS, r)) {
				b.stop();
			}
		}
	}
}
