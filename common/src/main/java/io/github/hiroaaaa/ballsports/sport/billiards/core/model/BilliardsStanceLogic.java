package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

import java.util.List;

/**
 * Pure-Java billiards bridge stance kinematics, control math, stroke curve,
 * and optional ghost-ball / rail-reflection aim guide geometry (zero MC dependencies).
 */
public final class BilliardsStanceLogic {

	public static final double FINE_MOUSE_SENSITIVITY = 0.0012;
	public static final double MOUSE_TIP_SENSITIVITY = 0.0022;
	public static final double COARSE_AD_RAD_PER_TICK = Math.toRadians(0.10);
	public static final double FINE_AD_RAD_PER_TICK = COARSE_AD_RAD_PER_TICK * 0.22;
	public static final double FAST_AD_RAD_PER_TICK = COARSE_AD_RAD_PER_TICK * 3.0;
	public static final double MAX_STANCE_YAW_OFFSET_DEG = 15.0;
	public static final double MAX_REST_STANCE_YAW_OFFSET_DEG = 20.0;
	public static final double STANCE_TRANSITION_SECONDS = 0.30;
	private static final int FINE_POWER_STEP = 1;
	private static final int FAST_POWER_STEP = 10;
	public static final double MIN_POWER = 0.01;
	public static final double MAX_POWER = 1.00;
	public static final double DEFAULT_POWER = 0.50;
	public static final double TIP_SCROLL_STEP = 0.12;
	public static final double MAX_TIP_OFFSET = 0.85;
	public static final double BASE_REACH_METERS = 2.05;
	public static final double REST_REACH_BONUS_METERS = 0.65;
	public static final double SNOOKER_BASE_REACH_METERS = 2.90;
	public static final double SNOOKER_REST_REACH_METERS = 5.45;
	public static final double STANCE_EXIT_MAX_DIST_BLOCKS = 5.5;

	public static final class AimGuidePreview {
		private final double startX;
		private final double startZ;
		private final double ghostX;
		private final double ghostZ;
		private final boolean hitBall;
		private final BallId hitBallId;
		private final double targetCenterX;
		private final double targetCenterZ;
		private final double objDirX;
		private final double objDirZ;
		private final double cueSepDirX;
		private final double cueSepDirZ;
		private final double reflectDirX;
		private final double reflectDirZ;

		public AimGuidePreview(double startX,
							   double startZ,
							   double ghostX,
							   double ghostZ,
							   boolean hitBall,
							   BallId hitBallId,
							   double targetCenterX,
							   double targetCenterZ,
							   double objDirX,
							   double objDirZ,
							   double cueSepDirX,
							   double cueSepDirZ,
							   double reflectDirX,
							   double reflectDirZ) {
			this.startX = startX;
			this.startZ = startZ;
			this.ghostX = ghostX;
			this.ghostZ = ghostZ;
			this.hitBall = hitBall;
			this.hitBallId = hitBallId;
			this.targetCenterX = targetCenterX;
			this.targetCenterZ = targetCenterZ;
			this.objDirX = objDirX;
			this.objDirZ = objDirZ;
			this.cueSepDirX = cueSepDirX;
			this.cueSepDirZ = cueSepDirZ;
			this.reflectDirX = reflectDirX;
			this.reflectDirZ = reflectDirZ;
		}

		public double startX() {
			return this.startX;
		}

		public double startZ() {
			return this.startZ;
		}

		public double ghostX() {
			return this.ghostX;
		}

		public double ghostZ() {
			return this.ghostZ;
		}

		public boolean hitBall() {
			return this.hitBall;
		}

		public BallId hitBallId() {
			return this.hitBallId;
		}

		public double targetCenterX() {
			return this.targetCenterX;
		}

		public double targetCenterZ() {
			return this.targetCenterZ;
		}

		public double objDirX() {
			return this.objDirX;
		}

		public double objDirZ() {
			return this.objDirZ;
		}

		public double cueSepDirX() {
			return this.cueSepDirX;
		}

		public double cueSepDirZ() {
			return this.cueSepDirZ;
		}

		public double reflectDirX() {
			return this.reflectDirX;
		}

		public double reflectDirZ() {
			return this.reflectDirZ;
		}
	}

	private BilliardsStanceLogic() {
	}

	public static double wrapRadians(double angle) {
		if (!Double.isFinite(angle)) {
			return 0.0;
		}
		double wrapped = angle % (Math.PI * 2.0);
		if (wrapped <= -Math.PI) {
			wrapped += Math.PI * 2.0;
		} else if (wrapped > Math.PI) {
			wrapped -= Math.PI * 2.0;
		}
		return wrapped;
	}

	public static double wrapDegrees(double deg) {
		if (!Double.isFinite(deg)) {
			return 0.0;
		}
		double wrapped = deg % 360.0;
		if (wrapped <= -180.0) {
			wrapped += 360.0;
		} else if (wrapped > 180.0) {
			wrapped -= 360.0;
		}
		return wrapped;
	}

	public static double maxStanceYawOffsetDeg(boolean usingRestCue) {
		return usingRestCue ? MAX_REST_STANCE_YAW_OFFSET_DEG : MAX_STANCE_YAW_OFFSET_DEG;
	}

	public static double maxStanceYawOffsetRad(boolean usingRestCue) {
		return Math.toRadians(maxStanceYawOffsetDeg(usingRestCue));
	}

	public static double shortestArcDiffRad(double currentYawRad, double anchorYawRad) {
		return wrapRadians(currentYawRad - anchorYawRad);
	}

	/**
	 * Clamps candidate aim yaw inside the stance cone (+/-15 deg standard, +/-20 deg rest cue)
	 * using shortest-arc angular difference around +/-pi seams.
	 */
	public static double clampYawToStanceCone(double candidateYawRad, double anchorYawRad, boolean usingRestCue) {
		double maxOff = maxStanceYawOffsetRad(usingRestCue);
		double diff = shortestArcDiffRad(candidateYawRad, anchorYawRad);
		double clamped = clamp(diff, -maxOff, maxOff);
		return wrapRadians(anchorYawRad + clamped);
	}

	public static double applyClampedOrbitYaw(double currentYawRad,
											  double anchorYawRad,
											  int adDirection,
											  boolean fineModifier,
											  boolean fastModifier,
											  boolean usingRestCue,
											  double tickFraction) {
		double stepped = applyOrbitYaw(currentYawRad, adDirection, fineModifier, fastModifier, tickFraction);
		return clampYawToStanceCone(stepped, anchorYawRad, usingRestCue);
	}

	public static boolean isAtYawClampLimit(double currentYawRad,
											double anchorYawRad,
											int adDirection,
											boolean usingRestCue) {
		if (adDirection == 0) {
			return false;
		}
		double maxOff = maxStanceYawOffsetRad(usingRestCue);
		double diff = shortestArcDiffRad(currentYawRad, anchorYawRad);
		if (adDirection > 0) {
			return diff >= maxOff - 1.0e-4;
		}
		return diff <= -maxOff + 1.0e-4;
	}

	public static double applyMouseFineYaw(double currentYaw, double deltaX, boolean usingRestCue) {
		if (!Double.isFinite(deltaX) || deltaX == 0.0) {
			return wrapRadians(currentYaw);
		}
		double scale = usingRestCue ? 0.90 : 1.0;
		return wrapRadians(currentYaw + deltaX * FINE_MOUSE_SENSITIVITY * scale);
	}

	public static double applyCoarseOrbitYaw(double currentYaw, int adDirection, double tickFraction) {
		return applyOrbitYaw(currentYaw, adDirection, false, false, tickFraction);
	}

	public static double applyOrbitYaw(double currentYaw, int adDirection, boolean fineModifier, boolean fastModifier, double tickFraction) {
		if (adDirection == 0 || tickFraction <= 0.0 || !Double.isFinite(tickFraction)) {
			return wrapRadians(currentYaw);
		}
		double dir = adDirection > 0 ? 1.0 : -1.0;
		double speed = fineModifier ? FINE_AD_RAD_PER_TICK : fastModifier ? FAST_AD_RAD_PER_TICK : COARSE_AD_RAD_PER_TICK;
		return wrapRadians(currentYaw + dir * speed * tickFraction);
	}

	/**
	 * Maps mouse movement directly to cue-tip English offsets (tipX: left/right, tipY: draw/follow)
	 * clamped inside the miscue-safe circle (radius 0.85).
	 */
	public static double[] applyMouseTipOffset(double curTipX, double curTipY, double deltaX, double deltaY) {
		double nx = clamp(curTipX + (Double.isFinite(deltaX) ? deltaX : 0.0) * MOUSE_TIP_SENSITIVITY, -1.0, 1.0);
		double ny = clamp(curTipY - (Double.isFinite(deltaY) ? deltaY : 0.0) * MOUSE_TIP_SENSITIVITY, -1.0, 1.0);
		double r = Math.hypot(nx, ny);
		if (r > MAX_TIP_OFFSET && r > 1.0e-9) {
			double scale = MAX_TIP_OFFSET / r;
			nx *= scale;
			ny *= scale;
		}
		return new double[]{nx, ny};
	}

	public static double stepStanceProgress(double current, boolean targetActive, double dtSeconds) {
		double c = clamp(current, 0.0, 1.0);
		if (!Double.isFinite(dtSeconds) || dtSeconds <= 0.0) {
			return c;
		}
		double step = dtSeconds / STANCE_TRANSITION_SECONDS;
		return targetActive ? clamp(c + step, 0.0, 1.0) : clamp(c - step, 0.0, 1.0);
	}

	public static double smoothStanceCurve(double progress) {
		return smoothstep(progress);
	}

	public static double adjustPowerByScroll(double currentPower, double scrollDelta) {
		return adjustPowerByScroll(currentPower, scrollDelta, false);
	}

	public static double adjustPowerByScroll(double currentPower, double scrollDelta, boolean quick) {
		int percent = powerPercent(currentPower);
		if (Double.isFinite(scrollDelta) && scrollDelta != 0.0) {
			int step = quick ? FAST_POWER_STEP : FINE_POWER_STEP;
			percent += scrollDelta > 0.0 ? step : -step;
		}
		return clamp(percent / 100.0, MIN_POWER, MAX_POWER);
	}

	public static int powerPercent(double power) {
		return (int) Math.round(100.0 * clamp(Double.isFinite(power) ? power : DEFAULT_POWER, MIN_POWER, MAX_POWER));
	}

	public static double adjustTipByScroll(double currentTip, double scrollDelta) {
		double cur = clamp(currentTip, -0.85, 0.85);
		if (!Double.isFinite(scrollDelta) || scrollDelta == 0.0) {
			return cur;
		}
		double step = scrollDelta > 0.0 ? TIP_SCROLL_STEP : -TIP_SCROLL_STEP;
		return clamp(cur + step, -0.85, 0.85);
	}

	public static double maxCueReachMeters(boolean usingRestCue) {
		return BASE_REACH_METERS + (usingRestCue ? REST_REACH_BONUS_METERS : 0.0);
	}

	public static double maxCueReachMeters(TableDimensions dims, boolean usingRestCue) {
		if (dims != null && dims.isSnooker()) {
			return usingRestCue ? SNOOKER_REST_REACH_METERS : SNOOKER_BASE_REACH_METERS;
		}
		return maxCueReachMeters(usingRestCue);
	}

	public static AimState buildAimState(double yaw,
										 double power,
										 double tipX,
										 double tipY,
										 boolean usingRestCue,
										 boolean aimGuideEnabled) {
		return new AimState(yaw, clamp(power, MIN_POWER, MAX_POWER), tipX, tipY, usingRestCue, aimGuideEnabled);
	}

	public static ShotInput buildShotInput(AimState state) {
		return state == null ? AimState.initialDefault().toShotInput() : state.toShotInput();
	}

	public static final long STROKE_DURATION_NANOS = 550_000_000L;

	public static boolean strokeActive(long start, long now) {
		return start != 0L && now - start >= 0L && now - start < STROKE_DURATION_NANOS;
	}

	/**
	 * Three-phase cue stroke offset curve in meters along the shooting axis:
	 * pullback (-), rapid forward impact (+), and smooth return to 0.
	 */
	public static double computeStrokeOffset(double progress, double power) {
		if (!Double.isFinite(progress) || progress <= 0.0 || progress >= 1.0) {
			return 0.0;
		}
		double p = Double.isFinite(power) ? clamp(power, 0.0, 1.0) : DEFAULT_POWER;
		double maxPullback = -(0.17 + 0.08 * p);
		double maxThrust = 0.08 + 0.04 * p;
		if (progress <= 0.32) {
			double t = smoothstep(progress / 0.32);
			return t * maxPullback;
		}
		if (progress <= 0.54) {
			double t = smoothstep((progress - 0.32) / 0.22);
			return maxPullback + (maxThrust - maxPullback) * t;
		}
		double t = smoothstep((progress - 0.54) / 0.46);
		return maxThrust * (1.0 - t);
	}

	/** Aim geometry depends on the ordered live ball positions, not spin or interpolation. */
	public static final class AimCache {
		private final BallId[] ids = new BallId[BallId.TOTAL_COUNT];
		private final double[] x = new double[ids.length];
		private final double[] z = new double[ids.length];
		private int count = -1;
		private TableDimensions dimensions;
		private double angle;
		private AimGuidePreview preview;

		public AimGuidePreview update(TableDimensions dims, List<BallState> balls, double yaw) {
			if (balls.size() > ids.length) return computeAimGuide(dims, balls, yaw);
			boolean changed = dimensions != dims || angle != yaw || count != balls.size();
			for (int i = 0; i < balls.size(); i++) {
				BallState ball = balls.get(i);
				if (ball == null) return computeAimGuide(dims, balls, yaw);
				BallId id = ball.isPocketed() ? null : ball.id();
				if (ids[i] != id || x[i] != ball.x() || z[i] != ball.z()) changed = true;
			}
			if (changed) {
				dimensions = dims;
				angle = yaw;
				count = balls.size();
				for (int i = 0; i < count; i++) {
					BallState ball = balls.get(i);
					ids[i] = ball.isPocketed() ? null : ball.id();
					x[i] = ball.x();
					z[i] = ball.z();
				}
				preview = computeAimGuide(dims, balls, yaw);
			}
			return preview;
		}
	}

	public static AimGuidePreview computeAimGuide(TableDimensions dims, List<BallState> balls, double yaw) {
		if (dims == null || balls == null) {
			return null;
		}
		BallState cue = null;
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b != null && b.id().isCueBall()) {
				cue = b;
				break;
			}
		}
		if (cue == null || cue.isPocketed()) {
			return null;
		}

		double r = dims.ballRadius();
		double ux = Math.cos(yaw);
		double uz = Math.sin(yaw);
		double cx = cue.x();
		double cz = cue.z();

		// 1. Find earliest rail contact within play bed
		double minX = -dims.halfLength() + r;
		double maxX = dims.halfLength() - r;
		double minZ = -dims.halfWidth() + r;
		double maxZ = dims.halfWidth() - r;

		double railT = Double.POSITIVE_INFINITY;
		boolean reflectX = false;
		boolean reflectZ = false;
		if (Math.abs(ux) > 1.0e-7) {
			double tx = (ux > 0.0 ? (maxX - cx) : (minX - cx)) / ux;
			if (tx >= 0.0 && tx < railT) {
				railT = tx;
				reflectX = true;
				reflectZ = false;
			}
		}
		if (Math.abs(uz) > 1.0e-7) {
			double tz = (uz > 0.0 ? (maxZ - cz) : (minZ - cz)) / uz;
			if (tz >= 0.0) {
				if (Math.abs(tz - railT) <= 1.0e-6) {
					reflectX = true;
					reflectZ = true;
				} else if (tz < railT) {
					railT = tz;
					reflectX = false;
					reflectZ = true;
				}
			}
		}
		if (!Double.isFinite(railT) || railT < 0.0) {
			railT = 0.0;
		}

		// 2. Find earliest object ball intersection (ray vs circle radius = 2*r)
		double bestBallT = railT;
		BallState hitTarget = null;
		double collisionRadSq = (2.0 * r) * (2.0 * r);
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b == null || b.isPocketed() || b.id().isCueBall()) {
				continue;
			}
			double ocX = cx - b.x();
			double ocZ = cz - b.z();
			double halfB = ocX * ux + ocZ * uz;
			if (halfB > 0.0) {
				continue;
			}
			double cVal = ocX * ocX + ocZ * ocZ - collisionRadSq;
			double disc = halfB * halfB - cVal;
			if (disc < 0.0) {
				continue;
			}
			double t = -halfB - Math.sqrt(disc);
			if (t >= 0.0 && t < bestBallT) {
				bestBallT = t;
				hitTarget = b;
			}
		}

		double gx = cx + ux * bestBallT;
		double gz = cz + uz * bestBallT;
		if (hitTarget != null) {
			double ox = hitTarget.x() - gx;
			double oz = hitTarget.z() - gz;
			double oLen = Math.hypot(ox, oz);
			if (oLen > 1.0e-6) {
				ox /= oLen;
				oz /= oLen;
			} else {
				ox = ux;
				oz = uz;
			}
			double dot = ux * ox + uz * oz;
			double tx = ux - dot * ox;
			double tz = uz - dot * oz;
			double tLen = Math.hypot(tx, tz);
			if (tLen > 1.0e-4) {
				tx /= tLen;
				tz /= tLen;
			} else {
				tx = 0.0;
				tz = 0.0;
			}
			return new AimGuidePreview(
					cx, cz, gx, gz,
					true, hitTarget.id(),
					hitTarget.x(), hitTarget.z(),
					ox, oz,
					tx, tz,
					0.0, 0.0);
		}

		double refX = reflectX ? -ux : ux;
		double refZ = reflectZ ? -uz : uz;
		return new AimGuidePreview(
				cx, cz, gx, gz,
				false, null,
				0.0, 0.0,
				0.0, 0.0,
				0.0, 0.0,
				refX, refZ);
	}

	private static double smoothstep(double t) {
		double c = clamp(t, 0.0, 1.0);
		return c * c * (3.0 - 2.0 * c);
	}

	private static double clamp(double v, double min, double max) {
		if (Double.isNaN(v)) {
			return min;
		}
		return Math.max(min, Math.min(max, v));
	}
}
