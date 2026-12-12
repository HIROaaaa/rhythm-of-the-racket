package io.github.hiroaaaa.ballsports.sport.billiards.core.physics;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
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
 * rail restitution with English throw, recessed pocket capture, and rest convergence.
 */
public final class BilliardsPhysics {

	public static final double DEFAULT_DT = 1.0 / 240.0;
	public static final double TABLE_TICK_SECONDS = 1.0 / 20.0;
	public static final double GRAVITY = 9.81;
	public static final double MU_SLIDE = 0.20;
	public static final double MU_ROLL = 0.015;
	private static final double CLOTH_BOUNCE = 0.26;
	private static final double LANDING_SPEED_EPS = 0.16;
	public static final double BALL_RESTITUTION = 0.98;
	public static final double CUSHION_RESTITUTION = 0.80;
	public static final double CUSHION_TANGENTIAL_RETENTION = 0.96;
	public static final double CUSHION_ENGLISH_FACTOR = 0.28;
	private static final double CONTROL_OFFSET = 0.45;
	private static final double RAIL_HEIGHT = (BilliardsCueGeometry.RAIL_TOP_BLOCKS
			- BilliardsCueGeometry.FELT_HEIGHT_BLOCKS) / BilliardsCueGeometry.BLOCKS_PER_METER;
	private static final double FRAME_DEPTH = (BilliardsCueGeometry.CUSHION_DEPTH_BLOCKS
			+ BilliardsCueGeometry.RAIL_DEPTH_BLOCKS) / BilliardsCueGeometry.BLOCKS_PER_METER;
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

		default void onBallImpact(double normalSpeed) {
		}

		default void onBallOffTable(BallState ball) {
		}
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
		private final Set<BallId> offTable;

		public Set<BallId> offTable() {
			return this.offTable;
		}

		public ShotTrace(BallId firstHitBall,
						 List<BallId> pocketedOrder,
						 boolean anyRailAfterFirstContact,
						 Set<BallId> objectBallsHitRail,
						 int totalBallCollisions,
						 int totalRailCollisions,
						 double simulatedSeconds,
						 boolean settled) {
			this(firstHitBall, pocketedOrder, anyRailAfterFirstContact, objectBallsHitRail, totalBallCollisions,
					totalRailCollisions, simulatedSeconds, settled, Collections.<BallId>emptySet());
		}

		public ShotTrace(BallId firstHitBall, List<BallId> pocketedOrder, boolean anyRailAfterFirstContact,
						 Set<BallId> objectBallsHitRail, int totalBallCollisions, int totalRailCollisions,
						 double simulatedSeconds, boolean settled, Set<BallId> offTable) {
			this.offTable = Collections.unmodifiableSet(new LinkedHashSet<BallId>(offTable));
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
		final Set<BallId> offTable = new LinkedHashSet<BallId>();

		@Override
		public void onBallOffTable(BallState ball) {
			this.offTable.add(ball.id());
		}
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
					settled, this.offTable);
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
		double v0 = shotSpeed(effPower);
		double ux = Math.cos(input.yaw());
		double uz = Math.sin(input.yaw());
		double r = dims.ballRadius();

		double elevation = input.elevation();
		double sin = Math.sin(elevation);
		double cos = Math.cos(elevation);
		cueBall.setVelocity(v0 * cos * ux, v0 * cos * uz);

		// An inclined strike converts part of the downward impulse into rebound off the slate.
		// At steep elevations a soft strike keeps the cue ball in contact for massé.
		double jumpWindow = Math.max(0.0, Math.min((Math.toDegrees(elevation) - 16.0) / 18.0,
				(80.0 - Math.toDegrees(elevation)) / 16.0));
		double lift = Math.max(0.0, v0 * sin - 0.85) * 0.38 * Math.min(1.0, jumpWindow)
				* (1.0 - 0.55 * Math.abs(input.effectiveTipX()));
		cueBall.setVerticalMotion(0.0, lift >= LANDING_SPEED_EPS ? lift : 0.0);

		// Elevated English tilts the spin axis. The resulting lateral contact slip bends the path.
		double roll = (v0 / r) * 1.25 * input.effectiveTipY() * cos;
		double lateralRoll = (v0 / r) * 1.35 * input.effectiveTipX() * sin;
		cueBall.setSpinDirection(roll * ux - lateralRoll * uz, roll * uz + lateralRoll * ux);
		cueBall.setSpinTop(Math.hypot(roll, lateralRoll));
		cueBall.setSpinSide((v0 / r) * 1.35 * input.effectiveTipX() * cos);
	}

	public static double shotSpeed(double power) {
		double control = CONTROL_OFFSET + (CONTROL_SHOT_SPEED - CONTROL_OFFSET) * Math.pow(power, 1.15)
				+ (MAX_SHOT_SPEED - CONTROL_SHOT_SPEED) * Math.pow(power, 7.0);
		if (power >= 0.30) {
			return control;
		}
		// Blend short safety strokes into the existing positional and break calibration.
		double soft = power * (3.25 - 2.0 * power);
		double t = Math.max(0.0, (power - 0.15) / 0.15);
		return soft + (control - soft) * t * t * (3.0 - 2.0 * t);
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
				double spd = Math.hypot(b.speed(), b.vy());
				if (spd > maxSpeed) {
					maxSpeed = spd;
				}
			}
		}
		double maxStepDist = Math.max(1.0e-4, 0.25 * dims.ballRadius());
		int substeps = (int) Math.ceil(Math.max(dt / DEFAULT_DT, maxSpeed * dt / maxStepDist));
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
		int maxSteps = (int) Math.ceil(MAX_SIM_SECONDS / TABLE_TICK_SECONDS);
		boolean settled = false;
		for (int i = 0; i < maxSteps; i++) {
			step(balls, dims, TABLE_TICK_SECONDS, BALL_RESTITUTION, recorder);
			t += TABLE_TICK_SECONDS;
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
			b.advanceRotation(dt);
			b.setPosition(b.x() + b.vx() * dt, b.z() + b.vz() * dt);
			advanceHeight(b, dims, dt);
		}

		resolveTableContacts(balls, dims, recorder);
		resolveBallCollisions(balls, dims, ballRestitution, recorder);
		resolveTableContacts(balls, dims, recorder);
		resolveFrictionAndSpin(balls, dims, dt);
	}

	private static void advanceHeight(BallState ball, TableDimensions dims, double dt) {
		if (ball.y() == 0.0 && ball.vy() <= 0.0) {
			ball.setVerticalMotion(0.0, 0.0);
			return;
		}
		double nextY = ball.y() + (ball.vy() - 0.5 * GRAVITY * dt) * dt;
		double nextVy = ball.vy() - GRAVITY * dt;
		if (nextY > 0.0) {
			ball.setVerticalMotion(nextY, nextVy);
			return;
		}
		// The recessed well has no cloth at this height to produce a rebound.
		if (Math.abs(ball.x()) > dims.halfLength() || Math.abs(ball.z()) > dims.halfWidth()) {
			PocketZone pocket = dims.findNearestPocket(ball.x(), ball.z());
			if (pocket.captures(ball.x(), ball.z())) {
				ball.setVerticalMotion(0.0, 0.0);
				return;
			}
		}
		double impactSpeed = Math.sqrt(ball.vy() * ball.vy() + 2.0 * GRAVITY * ball.y());
		double rebound = CLOTH_BOUNCE * impactSpeed;
		ball.setVerticalMotion(0.0, rebound >= LANDING_SPEED_EPS ? rebound : 0.0);
		ball.setVelocity(ball.vx() * 0.91, ball.vz() * 0.91);
	}

	private static void resolveTableContacts(List<BallState> balls, TableDimensions dims, TraceRecorder recorder) {
		double r = dims.ballRadius();
		for (BallState ball : balls) {
			if (ball.isPocketed()) {
				continue;
			}
			if (!Double.isFinite(ball.x()) || !Double.isFinite(ball.z())
					|| !Double.isFinite(ball.vx()) || !Double.isFinite(ball.vz())
					|| !Double.isFinite(ball.y()) || !Double.isFinite(ball.vy())) {
				ball.setPosition(0.0, 0.0);
				ball.stop();
				continue;
			}
			// y is the height of the ball bottom. Above the wood there is no cushion normal.
			double beyond = Math.max(Math.abs(ball.x()) - dims.halfLength(), Math.abs(ball.z()) - dims.halfWidth());
			if (ball.y() > RAIL_HEIGHT) {
				if (beyond >= FRAME_DEPTH) {
					removeOffTable(ball, recorder);
				}
				continue;
			}
			// A descending ball landing on the frame cannot be projected back through the rail.
			if (beyond > 0 && ball.y() > 0 && ball.vy() < 0 && !dims.isInsideAnyPocketMouth(ball.x(), ball.z())) {
				removeOffTable(ball, recorder);
				continue;
			}
			// Once supported by neither bed nor jaw, the ball drops before any rail response.
			if (beyond > 0 && ball.y() == 0.0 && ball.vy() == 0.0) {
				PocketZone pocket = dims.findNearestPocket(ball.x(), ball.z());
				if (pocket.captures(ball.x(), ball.z())) {
					ball.markPocketed(pocket.id());
					if (recorder != null) {
						recorder.onBallPocketed(ball, pocket);
					}
					continue;
				}
			}
			boolean hitRail = false;
			for (TableDimensions.Cushion cushion : dims.cushions()) {
				hitRail |= resolveCushion(ball, cushion, r);
			}
			if (hitRail && recorder != null) {
				recorder.onRailCollision(ball);
			}
			if (Math.abs(ball.x()) <= dims.halfLength() && Math.abs(ball.z()) <= dims.halfWidth()) {
				continue;
			}
			if (!dims.isInsideAnyPocketMouth(ball.x(), ball.z())) {
				// Recover escaped or legacy positions at the bed boundary without awarding a pot.
				double x = clamp(ball.x(), -dims.halfLength() + r, dims.halfLength() - r);
				double z = clamp(ball.z(), -dims.halfWidth() + r, dims.halfWidth() - r);
				double dx = x - ball.x();
				double dz = z - ball.z();
				double distance = Math.hypot(dx, dz);
				ball.setPosition(x, z);
				if (bounceSingleCushion(ball, dx / distance, dz / distance, r) && recorder != null) {
					recorder.onRailCollision(ball);
				}
			}
		}
	}

	private static void removeOffTable(BallState ball, TraceRecorder recorder) {
		ball.markPocketed(BallState.OFF_TABLE);
		if (recorder != null) {
			recorder.onBallOffTable(ball);
		}
	}

	private static boolean resolveCushion(BallState ball, TableDimensions.Cushion cushion, double radius) {
		double along = cushion.alongX ? ball.x() : ball.z();
		double across = cushion.alongX ? ball.z() : ball.x();
		double inward = -Math.signum(cushion.edge);
		double alongOffset = along - clamp(along, cushion.start, cushion.end);
		// The jaw extends outward from the nose, following the end face of the rail.
		double acrossOffset = across - cushion.edge;
		if (alongOffset != 0.0 && acrossOffset * inward < 0.0) {
			acrossOffset = 0.0;
		}
		double distance = Math.hypot(alongOffset, acrossOffset);
		if (distance >= radius) {
			return false;
		}
		// Past half a radius of clearance, slide along the straight jaw instead of
		// reflecting the incoming speed off a circular end cap.
		if (Math.abs(alongOffset) >= radius * 0.5 && (cushion.alongX ? ball.vz() : ball.vx()) * inward < 0) {
			double normal = Math.signum(alongOffset);
			double shift = normal * (radius - Math.abs(alongOffset));
			double lateral = cushion.alongX ? ball.vx() : ball.vz();
			ball.setPosition(ball.x() + (cushion.alongX ? shift : 0), ball.z() + (cushion.alongX ? 0 : shift));
			if (normal * lateral < 0) {
				ball.setVelocity(cushion.alongX ? -0.18 * lateral : ball.vx(), cushion.alongX ? ball.vz() : -0.18 * lateral);
				return true;
			}
			return false;
		}
		double nAlong = alongOffset == 0.0 ? 0.0 : alongOffset / distance;
		double nAcross = alongOffset == 0.0 ? inward : acrossOffset / distance;
		double penetration = radius - (alongOffset == 0.0 ? acrossOffset * inward : distance);
		double nx = cushion.alongX ? nAlong : nAcross;
		double nz = cushion.alongX ? nAcross : nAlong;
		ball.setPosition(ball.x() + nx * penetration, ball.z() + nz * penetration);
		return bounceSingleCushion(ball, nx, nz, radius);
	}

	private static double clamp(double value, double min, double max) {
		return Math.max(min, Math.min(max, value));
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
		double vtAfter = vt * CUSHION_TANGENTIAL_RETENTION + CUSHION_ENGLISH_FACTOR * b.spinSide() * r;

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
					double dy = b.y() - a.y();
					double distSq = dx * dx + dy * dy + dz * dz;
					if (distSq >= minDistSq) {
						continue;
					}
					double dist = Math.sqrt(distSq);
					double nx;
					double ny;
					double nz;
					if (dist > 1.0e-9) {
						nx = dx / dist;
						ny = dy / dist;
						nz = dz / dist;
					} else {
						nx = 1.0;
						ny = 0.0;
						nz = 0.0;
					}
					double overlap = minDist - dist;
					if (overlap > 0.0) {
						// The bed holds the lower ball up during overlap correction.
						double aShift = 0.5 * overlap;
						double bShift = aShift;
						if (ny > 0.0 && a.y() < ny * aShift) {
							aShift = a.y() / ny;
							bShift = overlap - aShift;
						}
						if (ny < 0.0 && b.y() < -ny * bShift) {
							bShift = b.y() / -ny;
							aShift = overlap - bShift;
						}
						a.setPosition(a.x() - nx * aShift, a.z() - nz * aShift);
						b.setPosition(b.x() + nx * bShift, b.z() + nz * bShift);
						a.setVerticalMotion(a.y() - ny * aShift, a.vy());
						b.setVerticalMotion(b.y() + ny * bShift, b.vy());
					}

					double rvx = b.vx() - a.vx();
					double rvz = b.vz() - a.vz();
					double relNormal = rvx * nx + (b.vy() - a.vy()) * ny + rvz * nz;
					if (relNormal < 0.0) {
						// The contact impulse passes through both centers and applies no torque.
						double jImpulse = -0.5 * (1.0 + restitution) * relNormal;
						a.setVelocity(a.vx() - jImpulse * nx, a.vz() - jImpulse * nz);
						b.setVelocity(b.vx() + jImpulse * nx, b.vz() + jImpulse * nz);
						applyVerticalImpulse(a, -jImpulse * ny);
						applyVerticalImpulse(b, jImpulse * ny);
						if (recorder != null) {
							recorder.onBallImpact(-relNormal);
							recorder.onBallCollision(a, b);
						}
					}
				}
			}
		}
	}

	private static void applyVerticalImpulse(BallState ball, double impulse) {
		double vy = ball.vy() + impulse;
		ball.setVerticalMotion(ball.y(), ball.y() > 0.0 ? vy : Math.max(0.0, vy));
	}

	private static void resolveFrictionAndSpin(List<BallState> balls, TableDimensions dims, double dt) {
		double r = dims.ballRadius();
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed() || b.y() > 0.0 || b.vy() > 0.0) {
				continue;
			}
			double spinX = b.spinTop() * b.spinDirX() * r;
			double spinZ = b.spinTop() * b.spinDirZ() * r;
			double slipX = b.vx() - spinX;
			double slipZ = b.vz() - spinZ;
			double slip = Math.hypot(slipX, slipZ);
			if (slip > SLIP_EPS) {
				// Cloth friction opposes the full contact slip vector and generates the ball's own roll.
				double impulse = Math.min(slip / 3.5, MU_SLIDE * GRAVITY * dt) / slip;
				b.setVelocity(b.vx() - impulse * slipX, b.vz() - impulse * slipZ);
				spinX += 2.5 * impulse * slipX;
				spinZ += 2.5 * impulse * slipZ;
			} else {
				double speed = b.speed();
				double ratio = speed > 0.0 ? Math.max(0.0, 1.0 - MU_ROLL * GRAVITY * dt / speed) : 0.0;
				b.setVelocity(b.vx() * ratio, b.vz() * ratio);
				spinX = b.vx();
				spinZ = b.vz();
			}
			b.setSpinDirection(spinX, spinZ);
			b.setSpinTop(Math.hypot(spinX, spinZ) / r);

			double sideSpin = b.spinSide();
			if (Math.abs(sideSpin) > 1.0e-6) {
				double sideDrop = Math.min(Math.abs(sideSpin), (1.6 + 0.85 * Math.abs(sideSpin)) * dt);
				b.setSpinSide(sideSpin - Math.signum(sideSpin) * sideDrop);
			}

			// Pure side spin cannot restart a stationary ball on level cloth.
			if (b.y() == 0.0 && Math.abs(b.vy()) < STOP_SPEED_EPS
					&& b.speed() < STOP_SPEED_EPS && Math.abs(b.spinTop()) * r < STOP_SPEED_EPS) {
				b.stop();
			}
		}
	}
}
