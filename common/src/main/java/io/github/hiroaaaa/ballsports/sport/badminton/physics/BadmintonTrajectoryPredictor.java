package io.github.hiroaaaa.ballsports.sport.badminton.physics;

/**
 * 羽毛球含二次空气阻力与杀球减阻阶段的纯 Java 落点预测与出界放球判定工具（零 Minecraft 依赖）。
 *
 * <p>物理参数与步进公式 1:1 对齐 {@link BadmintonPhysics}（{@code GRAVITY = 0.022}、
 * {@code QUADRATIC_DRAG = 0.082}、{@code SMASH_DRAG_SCALE = 0.74}、{@code MAX_STEP = 0.20}、
 * 精确 {@code floorY} 插值落点），同时支持东西向（{@code alongX = true}）与南北向（{@code alongX = false}）球场。</p>
 */
public final class BadmintonTrajectoryPredictor {

	public static final double SHUTTLE_RADIUS = 0.12;
	public static final double GRAVITY = 0.022;
	public static final double QUADRATIC_DRAG = 0.082;
	public static final double SMASH_DRAG_SCALE = 0.74;
	public static final double MAX_STEP = 0.20;
	public static final int SMASH_FLIGHT_TICKS = 10;
	public static final int MAX_PREDICTION_TICKS = 240;

	public static final double COURT_HALF_ALONG = 12.5;
	public static final double COURT_HALF_ACROSS_DOUBLES = 6.5;
	public static final double COURT_HALF_ACROSS_SINGLES = 5.5;
	public static final double FRONT_SERVICE_LINE_U = 3.5;
	public static final double DOUBLES_LONG_SERVICE_LINE_U = 11.0;

	/** 白线压线容差：球体半径 0.12 + 压线宽容 0.18 = 0.30。 */
	public static final double LINE_TOLERANCE = SHUTTLE_RADIUS + 0.18;
	/** 明确出界放球外缘：越过 validHalf + 0.30 即主动让过不追，压线擦边 (<= 0.25) 仍保守回击。 */
	public static final double CLEAR_OUT_MARGIN = 0.30;

	private BadmintonTrajectoryPredictor() {
	}

	/** 羽毛球落点预测结果（含场地局部坐标 landU / landW 与精确触地标记）。 */
	public static final class LandingPrediction {
		public final double landX;
		public final double landY;
		public final double landZ;
		public final double landU;
		public final double landW;
		public final double landOppRight;
		public final int landTick;
		public final boolean hasGroundLanding;

		public LandingPrediction(double landX, double landY, double landZ,
								 double landU, double landW, double landOppRight,
								 int landTick, boolean hasGroundLanding) {
			this.landX = landX;
			this.landY = landY;
			this.landZ = landZ;
			this.landU = landU;
			this.landW = landW;
			this.landOppRight = landOppRight;
			this.landTick = landTick;
			this.hasGroundLanding = hasGroundLanding;
		}
	}

	/** 沿旋转球场（alongX = true 东西长轴，false 南北长轴）前向推演完整轨迹并反解精确落点。 */
	public static LandingPrediction predictLanding(
			double startX, double startY, double startZ,
			double velX, double velY, double velZ,
			boolean smashShot, int smashFlightTicks,
			double courtCenterX, double floorY, double courtCenterZ,
			boolean alongX, int maidSideSign) {
		int s = maidSideSign >= 0 ? 1 : -1;
		double uAxisX = alongX ? 1.0 : 0.0;
		double uAxisZ = alongX ? 0.0 : 1.0;
		double maidAxisX = uAxisX * s;
		double maidAxisZ = uAxisZ * s;
		double wAxisX = alongX ? 0.0 : 1.0;
		double wAxisZ = alongX ? 1.0 : 0.0;
		// serviceRightAxis(s) = (-s * uAxis) × (0, 1, 0) = (-(-s*uz), 0, -s*ux) = (s*uz, 0, -s*ux)
		double rightAxisX = s * uAxisZ;
		double rightAxisZ = -s * uAxisX;

		double px = startX;
		double py = startY;
		double pz = startZ;
		double vx = velX;
		double vy = velY;
		double vz = velZ;
		int remSmash = smashShot ? Math.max(0, smashFlightTicks) : 0;

		for (int t = 1; t <= MAX_PREDICTION_TICKS; t++) {
			// 1. 速度更新：先叠加重力，再按半隐式二次阻力 v / (1 + k * |v|)（1:1 对齐 BadmintonPhysics.advanceSingleTick）
			int nextSmash = remSmash > 0 ? remSmash - 1 : 0;
			boolean smashPhase = smashShot && nextSmash > 0;
			remSmash = nextSmash;

			double vyGrav = vy - GRAVITY;
			double spd = Math.sqrt(vx * vx + vyGrav * vyGrav + vz * vz);
			if (spd < 1.0e-7 || !Double.isFinite(spd)) {
				vx = 0.0;
				vy = 0.0;
				vz = 0.0;
				if (py <= floorY) {
					double relX = px - courtCenterX;
					double relZ = pz - courtCenterZ;
					return new LandingPrediction(
							px, py, pz,
							relX * maidAxisX + relZ * maidAxisZ,
							relX * wAxisX + relZ * wAxisZ,
							relX * rightAxisX + relZ * rightAxisZ,
							t, true);
				}
				continue;
			}
			double dragCoeff = smashPhase ? (QUADRATIC_DRAG * SMASH_DRAG_SCALE) : QUADRATIC_DRAG;
			double damp = 1.0 / (1.0 + dragCoeff * spd);
			vx *= damp;
			vy = vyGrav * damp;
			vz *= damp;

			// 2. 子步移动 + floorY 精确相交插值（1:1 对齐 BadmintonPhysics.advanceSingleTick）
			double moveLen = Math.sqrt(vx * vx + vy * vy + vz * vz);
			if (moveLen >= 1.0e-6 && Double.isFinite(moveLen)) {
				int steps = Math.max(1, Math.min(32, (int) Math.ceil(moveLen / MAX_STEP)));
				double sx = vx / steps;
				double sy = vy / steps;
				double sz = vz / steps;
				for (int i = 0; i < steps; i++) {
					double prevY = py;
					double nx = px + sx;
					double ny = py + sy;
					double nz = pz + sz;
					if (ny <= floorY) {
						double dy = prevY - ny;
						double frac = dy > 1.0e-6 ? clamp((prevY - floorY) / dy, 0.0, 1.0) : 1.0;
						double lx = px + sx * frac;
						double lz = pz + sz * frac;
						double ly = prevY + (ny - prevY) * frac;
						double relX = lx - courtCenterX;
						double relZ = lz - courtCenterZ;
						double landU = relX * maidAxisX + relZ * maidAxisZ;
						double landW = relX * wAxisX + relZ * wAxisZ;
						double landRight = relX * rightAxisX + relZ * rightAxisZ;
						return new LandingPrediction(lx, ly, lz, landU, landW, landRight, t, true);
					}
					px = nx;
					py = ny;
					pz = nz;
				}
			}
		}

		double relX = px - courtCenterX;
		double relZ = pz - courtCenterZ;
		double endU = relX * maidAxisX + relZ * maidAxisZ;
		double endW = relX * wAxisX + relZ * wAxisZ;
		double endRight = relX * rightAxisX + relZ * rightAxisZ;
		return new LandingPrediction(px, py, pz, endU, endW, endRight, MAX_PREDICTION_TICKS, false);
	}

	/** 根据难度等级计算放球边界留量：高难精准识别 (>0.30 放掉)，普通略宽松 (0.34)，简单允许极少量误判 (0.42)。 */
	public static double leaveMarginForDifficultyOrdinal(int difficultyOrdinal) {
		if (difficultyOrdinal >= 2) {
			return CLEAR_OUT_MARGIN;
		}
		return difficultyOrdinal == 1 ? 0.34 : 0.42;
	}

	/** 判定已知场地落点是否应放球不追（严格区分明确出界与压线可打球；含发球短球/双打后发球线/错区）。 */
	public static boolean shouldLeaveLanding(double landU, double landW, double landOppRight,
											 boolean hasGroundLanding,
											 double halfAlong, double halfAcross, boolean doubles,
											 double leaveMargin, boolean isServe, boolean expectRightBox) {
		if (!hasGroundLanding || landU < 0.0) {
			return false;
		}
		double validHalfU = halfAlong + LINE_TOLERANCE;
		double validHalfW = halfAcross + LINE_TOLERANCE;
		if (landU > (validHalfU + leaveMargin) || Math.abs(landW) > (validHalfW + leaveMargin)) {
			return true;
		}
		if (!isServe) {
			return false;
		}
		if (landU < (FRONT_SERVICE_LINE_U - LINE_TOLERANCE - leaveMargin)) {
			return true;
		}
		if (doubles && landU > (DOUBLES_LONG_SERVICE_LINE_U + LINE_TOLERANCE + leaveMargin)) {
			return true;
		}
		double diagErr = expectRightBox ? -landOppRight : landOppRight;
		return diagErr > (LINE_TOLERANCE + leaveMargin);
	}

	private static double clamp(double v, double lo, double hi) {
		if (v < lo) {
			return lo;
		}
		if (v > hi) {
			return hi;
		}
		return v;
	}
}
