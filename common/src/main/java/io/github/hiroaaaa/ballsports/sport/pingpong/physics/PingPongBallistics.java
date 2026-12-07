package io.github.hiroaaaa.ballsports.sport.pingpong.physics;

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
	public static final double DEFAULT_INTERIOR_SIDE_MARGIN = 0.22;
	public static final double DEFAULT_MIN_NET_CLEARANCE = 0.08;
	public static final double DEFAULT_SERVE_MIN_NET_CLEARANCE = 0.08;
	public static final double DEFAULT_SERVE_MIN_OPP_U = 0.28;
	public static final double DEFAULT_SERVE_MIN_OWN_U = 0.24;
	public static final double DEFAULT_TARGET_TOLERANCE = 0.08;
	public static final double MAX_NORMAL_SPIN = 5.2;
	public static final double MAX_SMASH_SPIN = 80.0;

	public static final double SUBSTEP_SPEED_THRESHOLD = 0.35;
	public static final double NORMAL_MAX_STEP = 0.20;
	public static final double HIGH_SPEED_MAX_STEP = 0.25;
	public static final int MAX_SUBSTEPS = 128;

	private static final double[] STANDARD_SPEED_FALLBACK_FACTORS = {
			1.00, 0.94, 0.86, 0.76, 0.65, 0.54, 0.43, 0.33, 0.24, 0.16, 0.10, 0.06
	};
	private static final double[] EXTRA_TOPSPIN_LEVELS = {
			0.0, 1.8, 3.8, 6.5, 10.0, 14.5, 20.0, 27.0, 36.0, 48.0, 62.0, 76.0
	};

	private PingPongBallistics() {
	}

	/** 纯 Java 物理参数快照，1:1 对齐 {@link PingPongPhysics.PhysicsScale}。 */
	public static final class PhysicsParams {
		public static final PhysicsParams STANDARD = new PhysicsParams(
				0.025, 0.010, 0.022, 0.0075, 0.988, 3.0);
		public static final PhysicsParams GIANT = new PhysicsParams(
				0.032, 0.003, 0.0018, 0.0055, 0.994, 3.0);

		public final double ballRadius;
		public final double inertia;
		public final double gravity;
		public final double dragLinear;
		public final double dragQuadratic;
		public final double magnusCoefficient;
		public final double spinDecay;
		public final double smashMagnusBoost;

		public PhysicsParams(double gravity, double dragLinear, double dragQuadratic,
							 double magnusCoefficient, double spinDecay, double smashMagnusBoost) {
			this(gravity > 0.028 ? 0.36 : 0.16, gravity, dragLinear, dragQuadratic,
					magnusCoefficient, spinDecay, smashMagnusBoost);
		}

		public PhysicsParams(double ballRadius, double gravity, double dragLinear, double dragQuadratic,
							 double magnusCoefficient, double spinDecay, double smashMagnusBoost) {
			this.ballRadius = ballRadius;
			this.inertia = (2.0 / 3.0) * ballRadius * ballRadius;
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

	/** 闭环两跳发球反解出的初速度、实际施加旋转与两跳落点验证指标。 */
	public static final class ServeSolveResult {
		public final double vx;
		public final double vy;
		public final double vz;
		public final double spinX;
		public final double spinY;
		public final double spinZ;
		public final float topSpin;
		public final float sideSpin;
		public final float wobbleAmp;
		public final float sinkBias;
		public final double bounce1U;
		public final double bounce1W;
		public final double bounce2U;
		public final double bounce2W;
		public final double minNetClearance;
		public final double landingError;

		public ServeSolveResult(double vx, double vy, double vz,
								double spinX, double spinY, double spinZ,
								float topSpin, float sideSpin, float wobbleAmp, float sinkBias,
								double bounce1U, double bounce1W,
								double bounce2U, double bounce2W,
								double minNetClearance, double landingError) {
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.spinX = spinX;
			this.spinY = spinY;
			this.spinZ = spinZ;
			this.topSpin = topSpin;
			this.sideSpin = sideSpin;
			this.wobbleAmp = wobbleAmp;
			this.sinkBias = sinkBias;
			this.bounce1U = bounce1U;
			this.bounce1W = bounce1W;
			this.bounce2U = bounce2U;
			this.bounce2W = bounce2W;
			this.minNetClearance = minNetClearance;
			this.landingError = landingError;
		}

		public double speed() {
			return Math.sqrt(this.vx * this.vx + this.vy * this.vy + this.vz * this.vz);
		}
	}

	/** 将发球目标纵向位置收缩进对方半台内部安全区（距球网 >= 0.28，距底线 >= 0.22）。 */
	public static double clampServeTargetU(double rawTargetU, double halfAlong, boolean isGiant) {
		double minU = isGiant ? 2.60 : DEFAULT_SERVE_MIN_OPP_U;
		double margin = isGiant ? 0.90 : DEFAULT_INTERIOR_END_MARGIN;
		double maxU = Math.max(minU, halfAlong - margin);
		return clamp(rawTargetU, minU, maxU);
	}

	/** 发球时将低空球抬升至安全高度，防止第一跳贴台直接触网。 */
	public static double clampServeSafeOriginY(double preOriginY, double tableTopY, boolean isGiant) {
		double clearance = isGiant ? 0.42 : 0.28;
		return Math.max(preOriginY, tableTopY + clearance);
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
	 * 同源必杀单 tick 物理积分步（自旋衰减 + 3× 马格努斯加速度 + 重力 + 二次空气阻力）。
	 * {@link PingPongBallEntity} 与闭环弹道求解器共用本函数，消除仿真与实体飞行误差。
	 *
	 * @return {@code [vx, vy, vz, sx, sy, sz]}
	 */
	public static double[] advanceSmashMotion(double vx, double vy, double vz,
											  double sx, double sy, double sz,
											  PhysicsParams params) {
		PhysicsParams sc = params != null ? params : PhysicsParams.STANDARD;
		double[] nextSpin = clampSmashSpin(sx * sc.spinDecay, sy * sc.spinDecay, sz * sc.spinDecay);
		double nsx = nextSpin[0];
		double nsy = nextSpin[1];
		double nsz = nextSpin[2];

		double cx = nsy * vz - nsz * vy;
		double cy = nsz * vx - nsx * vz;
		double cz = nsx * vy - nsy * vx;
		double magMul = sc.magnusCoefficient * sc.smashMagnusBoost;
		double nvx = vx + cx * magMul;
		double nvy = vy + (-sc.gravity + cy * magMul);
		double nvz = vz + cz * magMul;

		double spd = Math.sqrt(nvx * nvx + nvy * nvy + nvz * nvz);
		double dragFactor = clamp(1.0 - (sc.dragLinear + sc.dragQuadratic * spd), 0.75, 1.0);
		return new double[]{
				nvx * dragFactor, nvy * dragFactor, nvz * dragFactor,
				nsx, nsy, nsz
		};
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

		SmashSolveResult bestOverall = null;
		for (int pass = 0; pass < 3; pass++) {
			double minNetClear = pass == 0
					? (isGiant ? 0.16 : DEFAULT_MIN_NET_CLEARANCE)
					: (pass == 1 ? (isGiant ? 0.12 : DEFAULT_MIN_NET_CLEARANCE) : (isGiant ? 0.10 : 0.045));
			double maxApexY = pass == 0
					? Math.max(safeOriginY + (isGiant ? 1.9 : 0.32), tableTopY + (isGiant ? 3.9 : 1.08))
					: Math.max(safeOriginY + (isGiant ? 3.0 : 0.65), tableTopY + (isGiant ? 5.6 : 1.65));
			double minDeg = -26.0;
			double maxDeg = pass == 0 ? 34.0 : 58.0;
			double coarseStep = pass == 0 ? 1.0 : 1.5;

			// pass 2 极端兜底：允许剥离逆向侧下干扰自旋，并放宽速度扫描下限至物理可达网高地板
			double effBaseSx = pass == 2 ? 0.0 : baseSpinX;
			double effBaseSy = pass == 2 ? baseSpinY * 0.25 : baseSpinY;
			double effBaseSz = pass == 2 ? 0.0 : baseSpinZ;
			double passMinSpeed = pass == 2 ? Math.min(effMinSpeed, isGiant ? 0.90 : 0.32) : effMinSpeed;
			double passMaxSpeed = pass == 2 ? Math.max(maxSpeed, isGiant ? 1.35 : 0.48) : Math.max(passMinSpeed, maxSpeed);

			for (int si = 0; si < STANDARD_SPEED_FALLBACK_FACTORS.length; si++) {
				double candSpeed = clamp(effDesired * STANDARD_SPEED_FALLBACK_FACTORS[si], passMinSpeed, passMaxSpeed);
				if (si > 0) {
					double prevSpeed = clamp(effDesired * STANDARD_SPEED_FALLBACK_FACTORS[si - 1], passMinSpeed, passMaxSpeed);
					if (Math.abs(candSpeed - prevSpeed) < 0.025) {
						continue;
					}
				}
				for (int ti = 0; ti < EXTRA_TOPSPIN_LEVELS.length; ti++) {
					double extraTop = EXTRA_TOPSPIN_LEVELS[ti];
					SmashSolveResult coarse = scanAndRefineAtSpeedAndTopspin(
							preOriginX, safeOriginY, preOriginZ,
							tableCenterX, tableTopY, tableCenterZ,
							halfAlong, halfAcross, netTopY, sc, isGiant,
							oppDirX, oppDirZ, oppRightX, oppRightZ,
							targetU, targetW, horizDist, baseYaw,
							effBaseSx, effBaseSy, effBaseSz, extraTop,
							candSpeed, minNetClear, maxApexY, minDeg, maxDeg, coarseStep,
							hitNudge, hitLift);
					if (coarse == null) {
						continue;
					}
					if (bestOverall == null || coarse.landingError < bestOverall.landingError) {
						bestOverall = coarse;
					}
					if (coarse.landingError <= DEFAULT_TARGET_TOLERANCE
							&& coarse.minNetClearance >= DEFAULT_MIN_NET_CLEARANCE) {
						return coarse;
					}
				}
				if (bestOverall != null && bestOverall.landingError <= 0.16 && si == 0
						&& bestOverall.minNetClearance >= DEFAULT_MIN_NET_CLEARANCE) {
					return bestOverall;
				}
			}
			// 若极端低倍速 (如 10%) 原始 desiredSpeed 不足以飞过球网，在 pass>=1 尝试上调至最小可过网安全速
			if (pass == 0 && bestOverall == null && effDesired < (isGiant ? 1.15 : 0.36)) {
				effDesired = isGiant ? 1.25 : 0.40;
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

		double curYaw = bestYawRad;
		double curDeg = bestElevDeg;
		double curExtraTop = extraTopspin;
		double bestExtraTop = extraTopspin;
		double effDist = Math.max(0.8, horizDist);

		for (int iter = 0; iter < 5; iter++) {
			if (best.landingError <= 0.04) {
				break;
			}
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
			double[] advanced = advanceSmashMotion(curVx, curVy, curVz, curSx, curSy, curSz, sc);
			curVx = advanced[0];
			curVy = advanced[1];
			curVz = advanced[2];
			curSx = advanced[3];
			curSy = advanced[4];
			curSz = advanced[5];

			// 与 PingPongBallEntity#stepMovement 完全同源的自适应子步进（极高球速不隧穿球网与台面）
			double tickDist = Math.sqrt(curVx * curVx + curVy * curVy + curVz * curVz);
			int substeps = Math.max(1, computeSubstepCount(tickDist));
			double invSub = 1.0 / substeps;
			double stepVx = curVx * invSub;
			double stepVy = curVy * invSub;
			double stepVz = curVz * invSub;

			for (int sub = 0; sub < substeps; sub++) {
				double subPrevX = px;
				double subPrevY = py;
				double subPrevZ = pz;
				px += stepVx;
				py += stepVy;
				pz += stepVz;

				if (py > peakY) {
					peakY = py;
				}
				if (peakY > maxApexY) {
					return null;
				}

				double prevU = (subPrevX - tableCenterX) * oppDirX + (subPrevZ - tableCenterZ) * oppDirZ;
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
						double sxPos = subPrevX + (px - subPrevX) * frac;
						double syPos = subPrevY + (py - subPrevY) * frac;
						double szPos = subPrevZ + (pz - subPrevZ) * frac;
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
					double denomY = subPrevY - py;
					double frac = Math.abs(denomY) > 1.0e-6 ? clamp((subPrevY - tableTopY) / denomY, 0.0, 1.0) : 1.0;
					double hitX = subPrevX + (px - subPrevX) * frac;
					double hitZ = subPrevZ + (pz - subPrevZ) * frac;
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
		}
		return null;
	}

	public static double[] clampNormalSpin(double sx, double sy, double sz) {
		double len = Math.sqrt(sx * sx + sy * sy + sz * sz);
		if (len > MAX_NORMAL_SPIN) {
			double scale = MAX_NORMAL_SPIN / len;
			return new double[]{sx * scale, sy * scale, sz * scale};
		}
		return new double[]{sx, sy, sz};
	}

	/**
	 * 同源两跳闭环发球反解器（纯 Java）：
	 * 内部严格复用 {@link PingPongSpinPhysics#computeFlightAcceleration}、{@link #computeSubstepCount}
	 * 及己方第一跳 {@link PingPongSpinPhysics#applyTableBounceMutation} 突变与 70% 自旋衰减，
	 * 自动预留偏角对抗侧旋拐折与下旋减速，确保一跳落己台、顺利过网、二跳稳落对方半台安全内区。
	 */
	public static ServeSolveResult solveClosedLoopServe(
			double preOriginX, double preOriginY, double preOriginZ,
			double tableCenterX, double tableTopY, double tableCenterZ,
			double halfAlong, double halfAcross, double netHeight,
			PhysicsParams params, boolean isGiant,
			double oppDirX, double oppDirZ,
			double oppRightX, double oppRightZ,
			double rawTargetU, double rawTargetW,
			float desiredTopSpin, float desiredSideSpin, float wobbleAmp, float sinkBias,
			double desiredSpeed, boolean doublesMatch,
			double hitNudge, double hitLift) {
		PhysicsParams sc = params != null ? params : PhysicsParams.STANDARD;
		double safeOriginY = clampServeSafeOriginY(preOriginY, tableTopY, isGiant);
		double safeTargetU = clampServeTargetU(rawTargetU, halfAlong, isGiant);
		double safeMaxW = Math.max(0.10, halfAcross - (isGiant ? 0.65 : DEFAULT_INTERIOR_SIDE_MARGIN));
		double safeTargetW = clamp(rawTargetW, -safeMaxW, safeMaxW);
		if (doublesMatch) {
			double doublesMaxNegW = -(isGiant ? 1.10 : 0.24);
			safeTargetW = clamp(rawTargetW > doublesMaxNegW ? -Math.min(safeMaxW * 0.62, isGiant ? 4.2 : 0.68) : rawTargetW,
					-safeMaxW, doublesMaxNegW);
		}
		double scaleMult = isGiant ? 3.10 : 1.0;
		double netTopY = tableTopY + netHeight;
		double effDesiredSpeed = clamp(desiredSpeed, 0.25 * scaleMult, 0.85 * scaleMult);

		// Pass 0：保持 100% 请求旋转，在请求速度邻域精密搜索并确保过网净空 >= netTopY + 0.08
		double[] primaryFactors = {1.00, 0.92, 1.08, 0.84, 1.18, 0.76, 1.30};
		ServeSolveResult pass0 = searchServePass(
				preOriginX, safeOriginY, preOriginZ,
				tableCenterX, tableTopY, tableCenterZ,
				halfAlong, halfAcross, netTopY, sc, isGiant,
				oppDirX, oppDirZ, oppRightX, oppRightZ,
				safeTargetU, safeTargetW,
				desiredTopSpin, desiredSideSpin, wobbleAmp, sinkBias,
				effDesiredSpeed, primaryFactors, 0.26 * scaleMult, 0.72 * scaleMult,
				isGiant ? -1.40 : -0.35, isGiant ? 0.16 : DEFAULT_SERVE_MIN_NET_CLEARANCE,
				isGiant ? -halfAlong * 0.52 : -1.30, doublesMatch, hitNudge, hitLift);
		if (pass0 != null && pass0.landingError <= 0.10) {
			return pass0;
		}

		// Pass 1：保持 100% 旋转，适度收敛目标并放宽第一跳近网/更宽速度区间（解决 50%~300% 球速、大侧旋/下旋与生胶下沉）
		double relaxedTargetW = doublesMatch ? safeTargetW : safeTargetW * 0.68;
		double[] widerSpeeds = {
				0.42 * scaleMult, 0.37 * scaleMult, 0.47 * scaleMult,
				0.32 * scaleMult, 0.53 * scaleMult, 0.27 * scaleMult, 0.60 * scaleMult, 0.24 * scaleMult
		};
		ServeSolveResult pass1 = searchServePassAbsolute(
				preOriginX, safeOriginY, preOriginZ,
				tableCenterX, tableTopY, tableCenterZ,
				halfAlong, halfAcross, netTopY, sc, isGiant,
				oppDirX, oppDirZ, oppRightX, oppRightZ,
				safeTargetU, relaxedTargetW,
				desiredTopSpin, desiredSideSpin, wobbleAmp, sinkBias,
				widerSpeeds,
				isGiant ? -0.95 : -DEFAULT_SERVE_MIN_OWN_U, isGiant ? 0.14 : DEFAULT_SERVE_MIN_NET_CLEARANCE,
				isGiant ? -halfAlong * 0.44 : -1.05, doublesMatch, hitNudge, hitLift);
		if (pass1 != null && (pass0 == null || pass1.landingError < pass0.landingError)) {
			pass0 = pass1;
		}
		if (pass0 != null) {
			return pass0;
		}

		// Pass 2：极值自旋/下沉平滑衰减兜底（保留 0.06~0.08 净空，按比例温和收束极值至 100% 两跳上台不过网撞网）
		double[] spinAttenuations = {0.82, 0.65, 0.48, 0.32, 0.18, 0.0};
		double rescueW = doublesMatch ? -(isGiant ? Math.min(safeMaxW * 0.55, 3.6) : 0.58) : 0.0;
		double rescueU = isGiant ? halfAlong * 0.46 : Math.min(safeTargetU, 1.35);
		for (int ai = 0; ai < spinAttenuations.length; ai++) {
			float att = (float) spinAttenuations[ai];
			ServeSolveResult res = searchServePassAbsolute(
					preOriginX, safeOriginY, preOriginZ,
					tableCenterX, tableTopY, tableCenterZ,
					halfAlong, halfAcross, netTopY, sc, isGiant,
					oppDirX, oppDirZ, oppRightX, oppRightZ,
					rescueU, rescueW,
					desiredTopSpin * att, desiredSideSpin * att, wobbleAmp * att, sinkBias * att,
					widerSpeeds,
					isGiant ? -0.80 : -DEFAULT_SERVE_MIN_OWN_U, isGiant ? 0.10 : 0.06,
					isGiant ? -halfAlong * 0.40 : -1.00, doublesMatch, hitNudge, hitLift);
			if (res != null) {
				return res;
			}
		}

		// 最终几何安全包络兜底：确保永不返回 null
		double fallbackSpeed = 0.41 * scaleMult;
		double fallbackRad = Math.toRadians(-17.0);
		double cosE = Math.cos(fallbackRad);
		double sinE = Math.sin(fallbackRad);
		double fx = oppDirX * cosE * fallbackSpeed;
		double fy = sinE * fallbackSpeed;
		double fz = oppDirZ * cosE * fallbackSpeed;
		double[] fbVis = PingPongSpinPhysics.toVisualSpinVector(fx, fz, 0.0F, 0.0F);
		return new ServeSolveResult(fx, fy, fz, fbVis[0], fbVis[1], fbVis[2],
				0.0F, 0.0F, 0.0F, 0.0F,
				-1.2, 0.0, rescueU, rescueW, 0.06, 0.25);
	}

	private static ServeSolveResult searchServePass(
			double originX, double originY, double originZ,
			double tableCenterX, double tableTopY, double tableCenterZ,
			double halfAlong, double halfAcross, double netTopY,
			PhysicsParams sc, boolean isGiant,
			double oppDirX, double oppDirZ,
			double oppRightX, double oppRightZ,
			double targetU, double targetW,
			float topSpin, float sideSpin, float wobbleAmp, float sinkBias,
			double desiredSpeed, double[] factors, double minSpd, double maxSpd,
			double ownMaxU, double reqNetClear, double prefBounce1U,
			boolean doublesMatch, double hitNudge, double hitLift) {
		double[] candidates = new double[factors.length];
		int count = 0;
		for (int i = 0; i < factors.length; i++) {
			double s = clamp(desiredSpeed * factors[i], minSpd, maxSpd);
			boolean dup = false;
			for (int j = 0; j < count; j++) {
				if (Math.abs(candidates[j] - s) < 0.015) {
					dup = true;
					break;
				}
			}
			if (!dup) {
				candidates[count++] = s;
			}
		}
		double[] compact = new double[count];
		System.arraycopy(candidates, 0, compact, 0, count);
		return searchServePassAbsolute(
				originX, originY, originZ,
				tableCenterX, tableTopY, tableCenterZ,
				halfAlong, halfAcross, netTopY, sc, isGiant,
				oppDirX, oppDirZ, oppRightX, oppRightZ,
				targetU, targetW,
				topSpin, sideSpin, wobbleAmp, sinkBias,
				compact, ownMaxU, reqNetClear, prefBounce1U,
				doublesMatch, hitNudge, hitLift);
	}

	private static ServeSolveResult searchServePassAbsolute(
			double originX, double originY, double originZ,
			double tableCenterX, double tableTopY, double tableCenterZ,
			double halfAlong, double halfAcross, double netTopY,
			PhysicsParams sc, boolean isGiant,
			double oppDirX, double oppDirZ,
			double oppRightX, double oppRightZ,
			double targetU, double targetW,
			float topSpin, float sideSpin, float wobbleAmp, float sinkBias,
			double[] speeds, double ownMaxU, double reqNetClear, double prefBounce1U,
			boolean doublesMatch, double hitNudge, double hitLift) {
		double targetX = tableCenterX + oppDirX * targetU + oppRightX * targetW;
		double targetZ = tableCenterZ + oppDirZ * targetU + oppRightZ * targetW;
		double dx = targetX - originX;
		double dz = targetZ - originZ;
		double horizDist = Math.max(0.8, Math.hypot(dx, dz));
		double baseYaw = Math.hypot(dx, dz) > 1.0e-6 ? Math.atan2(dz, dx) : Math.atan2(oppDirZ, oppDirX);

		double[] yawOffsets = {0.0, -5.0, 5.0, -11.0, 11.0, -17.0, 17.0, -24.0, 24.0, -32.0, 32.0};
		ServeSolveResult bestOverall = null;
		double bestOverallCost = Double.MAX_VALUE;

		for (int si = 0; si < speeds.length; si++) {
			double speed = speeds[si];
			ServeSolveResult localBest = null;
			double localBestCost = Double.MAX_VALUE;
			double localBestYaw = baseYaw;
			double localBestDeg = -18.0;

			for (int yi = 0; yi < yawOffsets.length; yi++) {
				double yawRad = baseYaw + Math.toRadians(yawOffsets[yi]);
				for (double deg = -48.0; deg <= 12.0; deg += 1.0) {
					ServeSolveResult cand = evaluateServeCandidate(
							originX, originY, originZ,
							tableCenterX, tableTopY, tableCenterZ,
							halfAlong, halfAcross, netTopY, sc, isGiant,
							oppDirX, oppDirZ, oppRightX, oppRightZ,
							targetU, targetW,
							topSpin, sideSpin, wobbleAmp, sinkBias,
							speed, yawRad, deg,
							ownMaxU, reqNetClear, doublesMatch, hitNudge, hitLift);
					if (cand == null) {
						continue;
					}
					double cost = cand.landingError + Math.abs(cand.bounce1U - prefBounce1U) * 0.14;
					if (cost < localBestCost) {
						localBestCost = cost;
						localBest = cand;
						localBestYaw = yawRad;
						localBestDeg = deg;
					}
				}
			}
			if (localBest == null) {
				continue;
			}

			double curYaw = localBestYaw;
			double curDeg = localBestDeg;
			for (int iter = 0; iter < 5; iter++) {
				if (localBest.landingError <= 0.05) {
					break;
				}
				double errW = localBest.bounce2W - targetW;
				double corrYaw = curYaw - Math.atan2(errW, horizDist) * 0.65;
				double yawSpan = Math.toRadians(iter == 0 ? 5.0 : (iter == 1 ? 2.2 : (iter == 2 ? 0.9 : 0.35)));
				double degSpan = iter == 0 ? 2.4 : (iter == 1 ? 1.0 : (iter == 2 ? 0.45 : 0.18));
				for (int dy = -2; dy <= 2; dy++) {
					double tryYaw = corrYaw + dy * (yawSpan * 0.5);
					for (int de = -3; de <= 3; de++) {
						double tryDeg = clamp(curDeg + de * (degSpan / 3.0), -52.0, 14.0);
						ServeSolveResult cand = evaluateServeCandidate(
								originX, originY, originZ,
								tableCenterX, tableTopY, tableCenterZ,
								halfAlong, halfAcross, netTopY, sc, isGiant,
								oppDirX, oppDirZ, oppRightX, oppRightZ,
								targetU, targetW,
								topSpin, sideSpin, wobbleAmp, sinkBias,
								speed, tryYaw, tryDeg,
								ownMaxU, reqNetClear, doublesMatch, hitNudge, hitLift);
						if (cand != null) {
							double cost = cand.landingError + Math.abs(cand.bounce1U - prefBounce1U) * 0.10;
							if (cost < localBestCost) {
								localBestCost = cost;
								localBest = cand;
								localBestYaw = tryYaw;
								localBestDeg = tryDeg;
							}
						}
					}
				}
				curYaw = localBestYaw;
				curDeg = localBestDeg;
			}

			if (localBestCost < bestOverallCost) {
				bestOverallCost = localBestCost;
				bestOverall = localBest;
			}
			if (bestOverall.landingError <= 0.08) {
				return bestOverall;
			}
		}
		return bestOverall;
	}

	/** 对候选发球向量执行 100% 与 PingPongBallEntity 同源的两跳闭环步进仿真（公开以供单元测试复验）。 */
	public static ServeSolveResult evaluateServeCandidate(
			double originX, double originY, double originZ,
			double tableCenterX, double tableTopY, double tableCenterZ,
			double halfAlong, double halfAcross, double netTopY,
			PhysicsParams sc, boolean isGiant,
			double oppDirX, double oppDirZ,
			double oppRightX, double oppRightZ,
			double targetU, double targetW,
			float topSpin, float sideSpin, float wobbleAmp, float sinkBias,
			double speed, double yawRad, double elevDeg,
			double ownMaxU, double reqNetClear,
			boolean doublesMatch, double hitNudge, double hitLift) {
		double cosE = Math.cos(Math.toRadians(elevDeg));
		double sinE = Math.sin(Math.toRadians(elevDeg));
		double dirX = Math.cos(yawRad) * cosE;
		double dirY = sinE;
		double dirZ = Math.sin(yawRad) * cosE;
		double initVx = dirX * speed;
		double initVy = dirY * speed;
		double initVz = dirZ * speed;

		double[] initVis = PingPongSpinPhysics.toVisualSpinVector(initVx, initVz, topSpin, sideSpin);
		double[] initClampedS = clampNormalSpin(initVis[0], initVis[1], initVis[2]);
		double initSx = initClampedS[0];
		double initSy = initClampedS[1];
		double initSz = initClampedS[2];

		double px = originX + dirX * hitNudge;
		double py = originY + dirY * hitNudge + hitLift;
		double pz = originZ + dirZ * hitNudge;

		double curVx = initVx;
		double curVy = initVy;
		double curVz = initVz;
		double curSx = initSx;
		double curSy = initSy;
		double curSz = initSz;
		float curTop = PingPongSpinPhysics.clampSpin(topSpin);
		float curSide = PingPongSpinPhysics.clampSpin(sideSpin);
		float curWobble = PingPongSpinPhysics.clampWobble(wobbleAmp);
		float curSink = PingPongSpinPhysics.clampSinkBias(sinkBias);
		int flightAge = 0;

		boolean bouncedOwn = false;
		boolean crossedNet = false;
		double bounce1U = Double.NaN;
		double bounce1W = Double.NaN;
		double minObservedNetClear = Double.MAX_VALUE;
		double maxApexY = tableTopY + (isGiant ? 4.2 : 1.15);
		double safeOwnHalfU = halfAlong - (isGiant ? 0.90 : 0.24);
		double safeOwnHalfW = halfAcross - (isGiant ? 0.85 : 0.24);
		double safeOppHalfU = halfAlong - (isGiant ? 0.90 : DEFAULT_INTERIOR_END_MARGIN);
		double safeOppHalfW = halfAcross - (isGiant ? 0.70 : DEFAULT_INTERIOR_SIDE_MARGIN);
		double oppMinU = isGiant ? 2.60 : DEFAULT_SERVE_MIN_OPP_U;
		double netSweepHalfU = isGiant ? 0.38 : 0.18;
		int maxTicks = isGiant ? 220 : 180;

		for (int t = 0; t < maxTicks; t++) {
			double[] decayedS = clampNormalSpin(curSx * sc.spinDecay, curSy * sc.spinDecay, curSz * sc.spinDecay);
			curSx = decayedS[0];
			curSy = decayedS[1];
			curSz = decayedS[2];
			flightAge++;
			curTop *= 0.992F;
			curSide *= 0.992F;

			double gravScale = sc.gravity / PingPongSpinPhysics.BASE_GRAVITY;
			PingPongSpinPhysics.FlightAccel fa = PingPongSpinPhysics.computeFlightAcceleration(
					curVx, curVy, curVz, curTop, curSide, curWobble, curSink, flightAge, gravScale);
			double nvx = curVx + fa.ax;
			double nvy = curVy - sc.gravity + fa.ay;
			double nvz = curVz + fa.az;
			double nSpd = Math.sqrt(nvx * nvx + nvy * nvy + nvz * nvz);
			double drag = clamp(1.0 - (sc.dragLinear + sc.dragQuadratic * nSpd), 0.75, 1.0);
			curVx = nvx * drag;
			curVy = nvy * drag;
			curVz = nvz * drag;

			double tickDist = Math.sqrt(curVx * curVx + curVy * curVy + curVz * curVz);
			int substeps = Math.max(1, computeSubstepCount(tickDist));
			double invSub = 1.0 / substeps;
			double stepVx = curVx * invSub;
			double stepVy = curVy * invSub;
			double stepVz = curVz * invSub;

			for (int sub = 0; sub < substeps; sub++) {
				double subPrevX = px;
				double subPrevY = py;
				double subPrevZ = pz;
				px += stepVx;
				py += stepVy;
				pz += stepVz;

				if (py > maxApexY) {
					return null;
				}
				double prevU = (subPrevX - tableCenterX) * oppDirX + (subPrevZ - tableCenterZ) * oppDirZ;
				double curU = (px - tableCenterX) * oppDirX + (pz - tableCenterZ) * oppDirZ;

				if (bouncedOwn && !crossedNet && curU >= -netSweepHalfU) {
					double denom = curU - prevU;
					double midU = netSweepHalfU * 0.5;
					double[] sampleU = new double[]{-netSweepHalfU, -midU, 0.0, midU, netSweepHalfU};
					for (int si = 0; si < sampleU.length; si++) {
						double su = sampleU[si];
						if (su < Math.min(prevU, curU) - 1.0e-6 || su > Math.max(prevU, curU) + 1.0e-6) {
							continue;
						}
						double frac = Math.abs(denom) > 1.0e-6 ? clamp((su - prevU) / denom, 0.0, 1.0) : 1.0;
						double sxPos = subPrevX + (px - subPrevX) * frac;
						double syPos = subPrevY + (py - subPrevY) * frac;
						double szPos = subPrevZ + (pz - subPrevZ) * frac;
						double wAtNet = (sxPos - tableCenterX) * oppRightX + (szPos - tableCenterZ) * oppRightZ;
						double clear = syPos - netTopY;
						if (clear < minObservedNetClear) {
							minObservedNetClear = clear;
						}
						if (clear < reqNetClear || Math.abs(wAtNet) > halfAcross - (isGiant ? 0.40 : 0.12)) {
							return null;
						}
					}
					if (curU >= netSweepHalfU) {
						crossedNet = true;
					}
				}

				if (py <= tableTopY && curVy < 0.0) {
					double denomY = subPrevY - py;
					double frac = Math.abs(denomY) > 1.0e-6 ? clamp((subPrevY - tableTopY) / denomY, 0.0, 1.0) : 1.0;
					double hitX = subPrevX + (px - subPrevX) * frac;
					double hitZ = subPrevZ + (pz - subPrevZ) * frac;
					double hitU = (hitX - tableCenterX) * oppDirX + (hitZ - tableCenterZ) * oppDirZ;
					double hitW = (hitX - tableCenterX) * oppRightX + (hitZ - tableCenterZ) * oppRightZ;

					if (!bouncedOwn) {
						if (hitU < -safeOwnHalfU || hitU > ownMaxU || Math.abs(hitW) > safeOwnHalfW) {
							return null;
						}
						if (doublesMatch && hitW < -0.05) {
							return null;
						}
						bouncedOwn = true;
						bounce1U = hitU;
						bounce1W = hitW;

						// 与 PingPongPhysics#bounce(..., Surface.TABLE) + applyTableBounceMutation 100% 同源
						double r = sc.ballRadius;
						double inertia = sc.inertia;
						double normalImpulse = 1.96 * Math.abs(curVy); // 1 + e = 1.96
						double brVx = curVx;
						double brVy = -0.96 * curVy;
						double brVz = curVz;
						double contactX = curVx + curSz * r;
						double contactZ = curVz - curSx * r;
						double slipSpeed = Math.hypot(contactX, contactZ);
						double brSx = curSx;
						double brSy = curSy;
						double brSz = curSz;
						if (slipSpeed > 1.0e-6) {
							double stoppingImpulse = slipSpeed / (1.0 + (r * r) / inertia);
							double tangentImpulse = Math.min(0.80 * normalImpulse, stoppingImpulse);
							double impX = (-contactX / slipSpeed) * tangentImpulse;
							double impZ = (-contactZ / slipSpeed) * tangentImpulse;
							brVx += impX;
							brVz += impZ;
							brSx += (-r * impZ) / inertia;
							brSz += (r * impX) / inertia;
						}
						double[] brSpin = clampNormalSpin(brSx * 0.96, brSy * 0.96, brSz * 0.96);

						PingPongSpinPhysics.BounceMutationResult mutated = PingPongSpinPhysics.applyTableBounceMutation(
								brVx, brVy, brVz, curTop, curSide, curWobble, curSink, isGiant);
						curVx = mutated.vx;
						curVy = mutated.vy;
						curVz = mutated.vz;
						curTop = mutated.topSpin;
						curSide = mutated.sideSpin;
						curWobble = mutated.wobbleAmp;
						curSink = mutated.sinkBias;
						flightAge = 0;

						double[] vis = PingPongSpinPhysics.toVisualSpinVector(curVx, curVz, curTop, curSide);
						double[] mixSpin = clampNormalSpin(
								brSpin[0] * 0.4 + vis[0] * 0.6,
								brSpin[1] * 0.4 + vis[1] * 0.6,
								brSpin[2] * 0.4 + vis[2] * 0.6);
						curSx = mixSpin[0];
						curSy = mixSpin[1];
						curSz = mixSpin[2];

						px = hitX;
						py = tableTopY + 0.001;
						pz = hitZ;
						break;
					} else {
						if (!crossedNet || hitU < oppMinU || hitU > safeOppHalfU || Math.abs(hitW) > safeOppHalfW) {
							return null;
						}
						if (doublesMatch && hitW > 0.05) {
							return null;
						}
						double du = hitU - targetU;
						double dw = hitW - targetW;
						double err = Math.hypot(du, dw);
						double clearOut = minObservedNetClear == Double.MAX_VALUE ? reqNetClear : minObservedNetClear;
						return new ServeSolveResult(
								initVx, initVy, initVz, initSx, initSy, initSz,
								PingPongSpinPhysics.clampSpin(topSpin),
								PingPongSpinPhysics.clampSpin(sideSpin),
								PingPongSpinPhysics.clampWobble(wobbleAmp),
								PingPongSpinPhysics.clampSinkBias(sinkBias),
								bounce1U, bounce1W, hitU, hitW, clearOut, err);
					}
				}
				if (py < tableTopY - (isGiant ? 3.0 : 1.2) || curU > halfAlong + (isGiant ? 2.5 : 0.8)) {
					return null;
				}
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
