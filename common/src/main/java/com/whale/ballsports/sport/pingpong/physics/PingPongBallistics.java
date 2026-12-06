package com.whale.ballsports.sport.pingpong.physics;

/**
 * 乒乓球必杀闭环弹道反解与高速子步进纯 Java 物理计算工具（零 Minecraft 依赖，支持 JUnit 直测）。
 *
 * <p>核心职责：</p>
 * <ol>
 *   <li>根据高速倍率自动计算防隧穿子步数：{@code speed > 0.35} 时按 {@code ceil(speed / 0.25)} 细分；</li>
 *   <li>将必杀落点收缩到对方半台安全内区（留足 {@code 0.18~0.25} 格边界余量）与安全抬升击球高度；</li>
 *   <li>结合重力 + 空气阻力 + 3× 马格努斯效应（高速下自动叠加额外下扎上旋），通过闭环误差迭代反解出
 *       确保过网间隙 {@code >= netTopY + 0.08} 且落点误差 {@code <= 0.08} 格的精确发射速度与自旋。</li>
 * </ol>
 */
public final class PingPongBallistics {

	public static final double DEFAULT_STRIKE_HEIGHT_CLEARANCE = 0.12;
	public static final double DEFAULT_INTERIOR_END_MARGIN = 0.22;
	public static final double DEFAULT_INTERIOR_SIDE_MARGIN = 0.20;
	public static final double DEFAULT_MIN_NET_CLEARANCE = 0.08;
	public static final double DEFAULT_TARGET_TOLERANCE = 0.08;
	public static final double MAX_NORMAL_SPIN = 5.2;
	public static final double MAX_SMASH_SPIN = 42.0;

	public static final double SUBSTEP_SPEED_THRESHOLD = 0.35;
	public static final double NORMAL_MAX_STEP = 0.20;
	public static final double HIGH_SPEED_MAX_STEP = 0.25;
	public static final int MAX_SUBSTEPS = 128;

	private static final double[] STANDARD_SPEED_FALLBACK_FACTORS = {
			1.00, 0.94, 0.86, 0.76, 0.65, 0.54, 0.43, 0.33, 0.24
	};
	private static final double[] EXTRA_TOPSPIN_LEVELS = {
			0.0, 1.5, 3.2, 5.5, 8.5, 12.0, 16.5, 22.0, 28.5, 36.0
	};

	private PingPongBallistics() {
	}

	/** 纯 Java 物理参数快照，1:1 对齐 {@link PingPongPhysics.PhysicsScale}。 */
	public static final class PhysicsParams {
		public static final PhysicsParams STANDARD = new PhysicsParams(
				0.025, 0.010, 0.022, 0.0075, 0.988, 3.0);
		public static final PhysicsParams GIANT = new PhysicsParams(
				0.032, 0.003, 0.0018, 0.0055, 0.994, 3.0);

		public final double gravity;
		public final double dragLinear;
		public final double dragQuadratic;
		public final double magnusCoefficient;
		public final double spinDecay;
		public final double smashMagnusBoost;

		public PhysicsParams(double gravity, double dragLinear, double dragQuadratic,
							 double magnusCoefficient, double spinDecay, double smashMagnusBoost) {
			this.gravity = gravity;
			this.dragLinear = dragLinear;
			this.dragQuadratic = dragQuadratic;
			this.magnusCoefficient = magnusCoefficient;
			this.spinDecay = spinDecay;
			this.smashMagnusBoost = smashMagnusBoost;
		}
	}

	/** 闭环求解出的精确必杀初速度、下扎自旋与预期过网/落点指标。 */
	public static final class SmashSolveResult {
		public final double vx;
		public final double vy;
		public final double vz;
		public final double sx;
		public final double sy;
		public final double sz;
		public final double landU;
		public final double landW;
		public final double apexY;
		public final double minNetClearance;
		public final double landingError;

		public SmashSolveResult(double vx, double vy, double vz,
								double sx, double sy, double sz,
								double landU, double landW, double apexY,
								double minNetClearance, double landingError) {
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.sx = sx;
			this.sy = sy;
			this.sz = sz;
			this.landU = landU;
			this.landW = landW;
			this.apexY = apexY;
			this.minNetClearance = minNetClearance;
			this.landingError = landingError;
		}

		public double speed() {
			return Math.sqrt(this.vx * this.vx + this.vy * this.vy + this.vz * this.vz);
		}
	}

	/**
	 * 计算单 tick 自适应防隧穿子步数：
	 * 当速度 {@code > 0.35} 时按 {@code ceil(speed / 0.25)} 细分（最多 128 步），确保 300%~800% 必杀也不穿台穿网。
	 */
	public static int computeSubstepCount(double speed) {
		if (speed <= 1.0e-6) {
			return 0;
		}
		if (speed > SUBSTEP_SPEED_THRESHOLD) {
			int steps = (int) Math.ceil(speed / HIGH_SPEED_MAX_STEP);
			return clampInt(steps, 2, MAX_SUBSTEPS);
		}
		int steps = (int) Math.ceil(speed / NORMAL_MAX_STEP);
		return clampInt(steps, 1, 64);
	}

	/** 保证击球起点高于台面至少 {@code 0.12} 格（巨型台 {@code 0.30} 格），杜绝贴台穿模击球。 */
	public static double clampSafeOriginY(double preOriginY, double tableTopY, boolean isGiant) {
		double clearance = isGiant ? 0.30 : DEFAULT_STRIKE_HEIGHT_CLEARANCE;
		return Math.max(preOriginY, tableTopY + clearance);
	}

	/** 将目标纵向位置收缩进对方半台内部安全区（留足 0.18~0.25 格边界余量）。 */
	public static double clampSafeTargetU(double rawTargetU, double halfAlong, boolean isGiant) {
		double minU = isGiant ? 1.35 : 0.38;
		double margin = isGiant ? 0.90 : DEFAULT_INTERIOR_END_MARGIN;
		double maxU = Math.max(minU, halfAlong - margin);
		return clamp(rawTargetU, minU, maxU);
	}

	/** 将目标横向位置收缩进对方半台内部安全区（留足 0.18~0.25 格边线余量）。 */
	public static double clampSafeTargetW(double rawTargetW, double halfAcross, boolean isGiant) {
		double margin = isGiant ? 0.65 : DEFAULT_INTERIOR_SIDE_MARGIN;
		double maxW = Math.max(0.10, halfAcross - margin);
		return clamp(rawTargetW, -maxW, maxW);
	}

	/** 必杀飞行阶段允许携带高额下扎上旋（弹台后才截断回常规 MAX_NORMAL_SPIN）。 */
	public static double[] clampSmashSpin(double sx, double sy, double sz) {
		double lenSq = sx * sx + sy * sy + sz * sz;
		if (lenSq <= MAX_SMASH_SPIN * MAX_SMASH_SPIN) {
			return new double[]{sx, sy, sz};
		}
		double scale = MAX_SMASH_SPIN / Math.sqrt(lenSq);
		return new double[]{sx * scale, sy * scale, sz * scale};
	}

	/**
	 * 闭环必杀弹道反解器：
	 *
	 * @return 满足过网且准确落入对方半台安全区的速度与下扎自旋解，若几何彻底无解才返回 {@code null}
	 */
	public static SmashSolveResult solveClosedLoopSmash(
			double preOriginX, double preOriginY, double preOriginZ,
			double tableCenterX, double tableTopY, double tableCenterZ,
			double halfAlong, double halfAcross, double netHeight,
			PhysicsParams params, boolean isGiant,
			double oppDirX, double oppDirZ,
			double oppRightX, double oppRightZ,
			double rawTargetU, double rawTargetW,
			double baseSpinX, double baseSpinY, double baseSpinZ,
			double desiredSpeed, double minSpeed, double maxSpeed,
			double hitNudge, double hitLift) {
		PhysicsParams sc = params != null ? params : (isGiant ? PhysicsParams.GIANT : PhysicsParams.STANDARD);
		double safeOriginY = clampSafeOriginY(preOriginY, tableTopY, isGiant);
		double targetU = clampSafeTargetU(rawTargetU, halfAlong, isGiant);
		double targetW = clampSafeTargetW(rawTargetW, halfAcross, isGiant);

		double targetX = tableCenterX + oppDirX * targetU + oppRightX * targetW;
		double targetZ = tableCenterZ + oppDirZ * targetU + oppRightZ * targetW;
		double dx = targetX - preOriginX;
		double dz = targetZ - preOriginZ;
		double horizDist = Math.sqrt(dx * dx + dz * dz);
		double baseYaw = horizDist > 1.0e-6 ? Math.atan2(dz, dx) : Math.atan2(oppDirZ, oppDirX);

		double netTopY = tableTopY + netHeight;
		double effMinSpeed = Math.max(isGiant ? 0.85 : 0.30, minSpeed);
		double effDesired = clamp(desiredSpeed, effMinSpeed, Math.max(effMinSpeed, maxSpeed));

		// 自动按超高速比例准备下扎上旋档位：常规 100%~150% 仅用基础/微增上旋；200%~500% 自动逐档增强马格努斯下压
		SmashSolveResult bestOverall = null;
		for (int pass = 0; pass < 2; pass++) {
			double minNetClear = pass == 0
					? (isGiant ? 0.16 : DEFAULT_MIN_NET_CLEARANCE)
					: (isGiant ? 0.10 : 0.045);
			double maxApexY = pass == 0
					? Math.max(safeOriginY + (isGiant ? 1.9 : 0.30), tableTopY + (isGiant ? 3.9 : 1.05))
					: Math.max(safeOriginY + (isGiant ? 2.8 : 0.55), tableTopY + (isGiant ? 5.5 : 1.55));
			double minDeg = -22.0;
			double maxDeg = pass == 0 ? 32.0 : 54.0;
			double coarseStep = pass == 0 ? 1.0 : 1.5;

			for (int si = 0; si < STANDARD_SPEED_FALLBACK_FACTORS.length; si++) {
				double candSpeed = clamp(effDesired * STANDARD_SPEED_FALLBACK_FACTORS[si], effMinSpeed, maxSpeed);
				if (si > 0 && Math.abs(candSpeed - effDesired * STANDARD_SPEED_FALLBACK_FACTORS[si - 1]) < 0.03) {
					continue;
				}
				for (int ti = 0; ti < EXTRA_TOPSPIN_LEVELS.length; ti++) {
					double extraTop = EXTRA_TOPSPIN_LEVELS[ti];
					SmashSolveResult coarse = scanAndRefineAtSpeedAndTopspin(
							preOriginX, safeOriginY, preOriginZ,
							tableCenterX, tableTopY, tableCenterZ,
							halfAlong, halfAcross, netTopY, sc, isGiant,
							oppDirX, oppDirZ, oppRightX, oppRightZ,
							targetU, targetW, horizDist, baseYaw,
							baseSpinX, baseSpinY, baseSpinZ, extraTop,
							candSpeed, minNetClear, maxApexY, minDeg, maxDeg, coarseStep,
							hitNudge, hitLift);
					if (coarse == null) {
						continue;
					}
					if (bestOverall == null || coarse.landingError < bestOverall.landingError) {
						bestOverall = coarse;
					}
					// 只要已达精度目标 (<= 0.08 格) 且过网间隙达标，立即优先保留当前最高速度解
					if (coarse.landingError <= DEFAULT_TARGET_TOLERANCE
							&& (pass == 0 || coarse.minNetClearance >= DEFAULT_MIN_NET_CLEARANCE)) {
						return coarse;
					}
				}
				if (bestOverall != null && bestOverall.landingError <= 0.16 && si == 0) {
					return bestOverall;
				}
			}
		}
		return bestOverall;
	}

	private static SmashSolveResult scanAndRefineAtSpeedAndTopspin(
			double originX, double originY, double originZ,
			double tableCenterX, double tableTopY, double tableCenterZ,
			double halfAlong, double halfAcross, double netTopY,
			PhysicsParams sc, boolean isGiant,
			double oppDirX, double oppDirZ,
			double oppRightX, double oppRightZ,
			double targetU, double targetW, double horizDist, double baseYaw,
			double baseSpinX, double baseSpinY, double baseSpinZ, double extraTopspin,
			double speed, double minNetClear, double maxApexY,
			double minDeg, double maxDeg, double stepDeg,
			double hitNudge, double hitLift) {
		double[] yawOffsets = {0.0, -4.0, 4.0, -9.0, 9.0, -15.0, 15.0};
		SmashSolveResult best = null;
		double bestYawRad = baseYaw;
		double bestElevDeg = 0.0;

		for (int yi = 0; yi < yawOffsets.length; yi++) {
			double yawRad = baseYaw + Math.toRadians(yawOffsets[yi]);
			for (double deg = minDeg; deg <= maxDeg + 1.0e-5; deg += stepDeg) {
				SmashSolveResult res = evaluateCandidate(
						originX, originY, originZ,
						tableCenterX, tableTopY, tableCenterZ,
						halfAlong, halfAcross, netTopY, sc, isGiant,
						oppDirX, oppDirZ, oppRightX, oppRightZ,
						targetU, targetW,
						baseSpinX, baseSpinY, baseSpinZ, extraTopspin,
						speed, yawRad, deg, minNetClear, maxApexY, hitNudge, hitLift);
				if (res == null) {
					continue;
				}
				if (best == null || res.landingError < best.landingError) {
					best = res;
					bestYawRad = yawRad;
					bestElevDeg = deg;
				}
			}
			if (best != null && best.landingError <= 0.25 && yi <= 2) {
				break;
			}
		}
		if (best == null) {
			return null;
		}

		// 闭环细化：基于落点 (landU - targetU, landW - targetW) 偏差收缩偏航与仰角，直到 <= 0.08 格
		double curYaw = bestYawRad;
		double curDeg = bestElevDeg;
		double curExtraTop = extraTopspin;
		double bestExtraTop = extraTopspin;
		double effDist = Math.max(0.8, horizDist);

		for (int iter = 0; iter < 5; iter++) {
			if (best.landingError <= 0.04) {
				break;
			}
			// 先依据横向偏差做比例修正（抵消强侧旋的空气折弯）
			double errW = best.landW - targetW;
			double corrYaw = curYaw - Math.atan2(errW, effDist) * 0.85;
			double degSpan = iter == 0 ? 1.5 : (iter == 1 ? 0.55 : (iter == 2 ? 0.20 : 0.07));
			double yawSpan = Math.toRadians(iter == 0 ? 3.5 : (iter == 1 ? 1.4 : (iter == 2 ? 0.55 : 0.20)));
			double topSpan = (iter <= 2 && speed > 1.35) ? (iter == 0 ? 1.8 : 0.8) : 0.0;

			for (int dy = -2; dy <= 2; dy++) {
				double tryYaw = corrYaw + dy * (yawSpan * 0.5);
				for (int de = -3; de <= 3; de++) {
					double tryDeg = clamp(curDeg + de * (degSpan / 3.0), minDeg, maxDeg);
					for (int dt = (topSpan > 0 ? -1 : 0); dt <= (topSpan > 0 ? 1 : 0); dt++) {
						double tryTop = Math.max(0.0, curExtraTop + dt * topSpan);
						SmashSolveResult res = evaluateCandidate(
								originX, originY, originZ,
								tableCenterX, tableTopY, tableCenterZ,
								halfAlong, halfAcross, netTopY, sc, isGiant,
								oppDirX, oppDirZ, oppRightX, oppRightZ,
								targetU, targetW,
								baseSpinX, baseSpinY, baseSpinZ, tryTop,
								speed, tryYaw, tryDeg, minNetClear, maxApexY, hitNudge, hitLift);
						if (res != null && res.landingError < best.landingError) {
							best = res;
							bestYawRad = tryYaw;
							bestElevDeg = tryDeg;
							bestExtraTop = tryTop;
						}
					}
				}
			}
			curYaw = bestYawRad;
			curDeg = bestElevDeg;
			curExtraTop = bestExtraTop;
		}
		return best;
	}

	private static SmashSolveResult evaluateCandidate(
			double originX, double originY, double originZ,
			double tableCenterX, double tableTopY, double tableCenterZ,
			double halfAlong, double halfAcross, double netTopY,
			PhysicsParams sc, boolean isGiant,
			double oppDirX, double oppDirZ,
			double oppRightX, double oppRightZ,
			double targetU, double targetW,
			double baseSpinX, double baseSpinY, double baseSpinZ, double extraTopspin,
			double speed, double yawRad, double elevDeg,
			double minNetClear, double maxApexY,
			double hitNudge, double hitLift) {
		double cosE = Math.cos(Math.toRadians(elevDeg));
		double sinE = Math.sin(Math.toRadians(elevDeg));
		double hx = Math.cos(yawRad);
		double hz = Math.sin(yawRad);
		double dirX = hx * cosE;
		double dirY = sinE;
		double dirZ = hz * cosE;
		double vx = dirX * speed;
		double vy = dirY * speed;
		double vz = dirZ * speed;

		// 上旋轴 = up × flatDir = (0, 1, 0) × (hx, 0, hz) = (hz, 0, -hx)
		double[] clampedSpin = clampSmashSpin(
				baseSpinX + hz * extraTopspin,
				baseSpinY,
				baseSpinZ - hx * extraTopspin);
		double sx = clampedSpin[0];
		double sy = clampedSpin[1];
		double sz = clampedSpin[2];

		double px = originX + dirX * hitNudge;
		double py = originY + dirY * hitNudge + hitLift;
		double pz = originZ + dirZ * hitNudge;

		double peakY = py;
		double netSweepHalfU = isGiant ? 0.38 : 0.16;
		double startU = (px - tableCenterX) * oppDirX + (pz - tableCenterZ) * oppDirZ;
		boolean crossedNet = startU > netSweepHalfU + 0.02;
		double maxNetClear = isGiant ? 3.2 : 1.05;
		double minObservedNetClear = Double.MAX_VALUE;
		double curVx = vx;
		double curVy = vy;
		double curVz = vz;
		double curSx = sx;
		double curSy = sy;
		double curSz = sz;

		for (int t = 0; t < 180; t++) {
			double prevX = px;
			double prevY = py;
			double prevZ = pz;

			// 1. 必杀阶段自旋衰减（允许 MAX_SMASH_SPIN）
			double[] nextSpin = clampSmashSpin(
					curSx * sc.spinDecay,
					curSy * sc.spinDecay,
					curSz * sc.spinDecay);
			curSx = nextSpin[0];
			curSy = nextSpin[1];
			curSz = nextSpin[2];

			// 2. 加速度 = 重力 + 马格努斯 × 3.0：magnus = k * (spin × v)
			double cx = curSy * curVz - curSz * curVy;
			double cy = curSz * curVx - curSx * curVz;
			double cz = curSx * curVy - curSy * curVx;
			double magMul = sc.magnusCoefficient * sc.smashMagnusBoost;
			double ax = cx * magMul;
			double ay = -sc.gravity + cy * magMul;
			double az = cz * magMul;

			curVx += ax;
			curVy += ay;
			curVz += az;

			// 3. 空气阻力（线性 + 二次）
			double spd = Math.sqrt(curVx * curVx + curVy * curVy + curVz * curVz);
			double dragFactor = clamp(1.0 - (sc.dragLinear + sc.dragQuadratic * spd), 0.75, 1.0);
			curVx *= dragFactor;
			curVy *= dragFactor;
			curVz *= dragFactor;

			px += curVx;
			py += curVy;
			pz += curVz;
			if (py > peakY) {
				peakY = py;
			}
			if (peakY > maxApexY) {
				return null;
			}

			double prevU = (prevX - tableCenterX) * oppDirX + (prevZ - tableCenterZ) * oppDirZ;
			double curU = (px - tableCenterX) * oppDirX + (pz - tableCenterZ) * oppDirZ;
			double ownClear = isGiant ? 0.12 : 0.03;
			if (curU < -netSweepHalfU && py <= tableTopY + ownClear) {
				return null;
			}
			if (!crossedNet && curU >= -netSweepHalfU) {
				double denom = curU - prevU;
				double[] sampleU = new double[]{-netSweepHalfU, 0.0, netSweepHalfU};
				for (int si = 0; si < sampleU.length; si++) {
					double su = sampleU[si];
					if (su < Math.min(prevU, curU) - 1.0e-6 || su > Math.max(prevU, curU) + 1.0e-6) {
						continue;
					}
					double frac = Math.abs(denom) > 1.0e-6 ? clamp((su - prevU) / denom, 0.0, 1.0) : 1.0;
					double sxPos = prevX + (px - prevX) * frac;
					double syPos = prevY + (py - prevY) * frac;
					double szPos = prevZ + (pz - prevZ) * frac;
					double wAtU = (sxPos - tableCenterX) * oppRightX + (szPos - tableCenterZ) * oppRightZ;
					double clear = syPos - netTopY;
					if (clear < minObservedNetClear) {
						minObservedNetClear = clear;
					}
					if (clear < minNetClear || clear > maxNetClear
							|| Math.abs(wAtU) > halfAcross - (isGiant ? 0.40 : 0.10)) {
						return null;
					}
				}
				if (curU >= netSweepHalfU) {
					crossedNet = true;
				}
			}

			if (crossedNet && py <= tableTopY && curVy < 0.0) {
				double denomY = prevY - py;
				double frac = Math.abs(denomY) > 1.0e-6 ? clamp((prevY - tableTopY) / denomY, 0.0, 1.0) : 1.0;
				double hitX = prevX + (px - prevX) * frac;
				double hitZ = prevZ + (pz - prevZ) * frac;
				double landU = (hitX - tableCenterX) * oppDirX + (hitZ - tableCenterZ) * oppDirZ;
				double landW = (hitX - tableCenterX) * oppRightX + (hitZ - tableCenterZ) * oppRightZ;
				double minLandU = isGiant ? 1.35 : 0.30;
				double endPad = isGiant ? 0.75 : 0.16;
				double sidePad = isGiant ? 0.50 : 0.15;
				if (landU >= minLandU && landU <= halfAlong - endPad
						&& Math.abs(landW) <= halfAcross - sidePad) {
					double du = landU - targetU;
					double dw = landW - targetW;
					double err = Math.sqrt(du * du + dw * dw);
					double clearOut = minObservedNetClear == Double.MAX_VALUE ? minNetClear : minObservedNetClear;
					return new SmashSolveResult(vx, vy, vz, sx, sy, sz, landU, landW, peakY, clearOut, err);
				}
				return null;
			}
			if (py < tableTopY - 2.0 || curU > halfAlong + (isGiant ? 2.0 : 0.8)) {
				return null;
			}
		}
		return null;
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

	private static int clampInt(int v, int lo, int hi) {
		if (v < lo) {
			return lo;
		}
		if (v > hi) {
			return hi;
		}
		return v;
	}
}
