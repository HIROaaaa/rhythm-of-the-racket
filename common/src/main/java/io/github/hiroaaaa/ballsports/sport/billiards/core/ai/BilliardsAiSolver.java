package io.github.hiroaaaa.ballsports.sport.billiards.core.ai;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics.ShotTrace;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoublePredicate;

/**
 * Pure-Java billiards AI shot and free-ball placement solver:
 * scans legal targets, computes ghost-ball cut angles with line-of-sight clearance,
 * and falls back to 1-rail kick or safety shots when snookered.
 */
public final class BilliardsAiSolver {
	private static final double[][] BASIC_STROKES = {{1.0, 0.0, 0.0}, {1.22, 0.0, 0.0}};
	private static final double[][] HARD_STROKES = {{1.0, 0.0, 0.0}, {1.20, 0.0, 0.0}, {1.05, 0.0, 0.47}};
	private static final double[][] EXTREME_STROKES = {
			{1.0, 0.0, 0.0}, {0.83, 0.0, 0.0}, {1.19, 0.0, 0.0}, {1.34, 0.0, 0.0},
			{1.07, 0.0, -0.66}, {1.09, 0.0, 0.68}, {1.04, -0.34, 0.22}, {1.04, 0.34, 0.22}
	};

	private BilliardsAiSolver() {
	}

	public static ShotInput solveShot(TableDimensions dims,
									  List<BallState> balls,
									  BallGroup shooterGroup,
									  boolean isBreakShot) {
		return solveShot(dims, balls, shooterGroup, isBreakShot, 1.0);
	}

	public static ShotInput solveShot(TableDimensions dims,
									  List<BallState> balls,
									  BallGroup shooterGroup,
									  boolean isBreakShot,
									  double skillAccuracy) {
		List<BallState> targets = gatherLegalTargets(balls, shooterGroup);
		return solveShotForMode(dims, balls, targets, BilliardsGameMode.EIGHT_BALL, isBreakShot, skillAccuracy);
	}

	public static ShotInput solveShotForMode(TableDimensions dims,
											 List<BallState> balls,
											 List<BallState> legalTargets,
											 BilliardsGameMode mode,
											 boolean isBreakShot,
											 double skillAccuracy) {
		BilliardsDifficulty difficulty = skillAccuracy >= 0.98 ? BilliardsDifficulty.EXTREME
				: skillAccuracy >= 0.80 ? BilliardsDifficulty.HARD
				: skillAccuracy >= 0.55 ? BilliardsDifficulty.NORMAL : BilliardsDifficulty.EASY;
		return planShot(dims, balls, legalTargets, mode, isBreakShot, difficulty, false, yaw -> true);
	}

	public static ShotInput planShot(TableDimensions dims, List<BallState> balls, List<BallState> legalTargets,
									BilliardsGameMode mode, boolean breaking, BilliardsDifficulty difficulty,
									boolean rest, DoublePredicate reachableYaw) {
		BallState cue = findCueBall(balls);
		if (cue == null || cue.isPocketed()) {
			return null;
		}
		if (breaking) {
			BallState apex = findBreakTarget(balls, mode, legalTargets);
			if (apex == null) {
				return null;
			}
			return withClearance(dims, balls, cue, Math.atan2(apex.z() - cue.z(), apex.x() - cue.x()),
					1.0, 0.0, 0.0, rest, 0.0);
		}

		List<BallState> targets = legalTargets != null ? legalTargets : Collections.<BallState>emptyList();
		ShotInput best = findPot(dims, balls, cue, potLines(dims, balls, cue, targets, false),
				mode, difficulty, rest, reachableYaw);
		if (best == null && difficulty == BilliardsDifficulty.EXTREME) {
			best = findPot(dims, balls, cue, potLines(dims, balls, cue, targets, true),
					mode, difficulty, rest, reachableYaw);
		}
		return best != null ? best : safetyShot(dims, balls, cue, targets, difficulty, rest, reachableYaw);
	}

	private static ShotInput findPot(TableDimensions dims, List<BallState> balls, BallState cue,
									List<PotLine> lines, BilliardsGameMode mode, BilliardsDifficulty difficulty,
									boolean rest, DoublePredicate reachableYaw) {
		lines.sort(Comparator.comparingDouble((PotLine line) -> line.rank).reversed());
		ShotInput best = null;
		double bestScore = Double.NEGATIVE_INFINITY;
		int considered = 0;
		double[][] strokes = difficulty == BilliardsDifficulty.EXTREME ? EXTREME_STROKES
				: difficulty == BilliardsDifficulty.HARD ? HARD_STROKES : BASIC_STROKES;
		for (PotLine line : lines) {
			if (!reachableYaw.test(line.yaw)) {
				continue;
			}
			if (considered++ >= difficulty.candidateLimit) {
				break;
			}
			double basePower = powerFor(line, rest);
			for (double[] stroke : strokes) {
				ShotInput input = withClearance(dims, balls, cue, line.yaw, clamp(basePower * stroke[0], 0.10, 0.88),
						stroke[1], stroke[2], rest, 0.0);
				if (input == null) {
					continue;
				}
				List<BallState> copy = copyBalls(balls);
				ShotTrace trace = BilliardsPhysics.simulateShot(copy, dims, input);
				if (!trace.offTable().isEmpty() || trace.firstHitBall() != line.target || !trace.pocketedOrder().contains(line.target)
						|| trace.pocketedOrder().contains(BallId.CUE_BALL)
						|| !legalPots(mode, line.target, trace)) {
					continue;
				}
				double score = line.rank - input.power() * 0.46 + trace.pocketedOrder().size() * 0.3;
				if (difficulty == BilliardsDifficulty.EXTREME || difficulty == BilliardsDifficulty.HARD) {
					score += (difficulty == BilliardsDifficulty.EXTREME ? 1.65 : 0.65)
							* nextPosition(dims, copy, mode, line.target);
				}
				if (score > bestScore) {
					best = input;
					bestScore = score;
				}
			}
		}
		return best;
	}

	private static final class PotLine {
		final BallId target;
		final double yaw, cueDistance, objectDistance, cosine, rank;

		PotLine(BallId target, double yaw, double cueDistance, double objectDistance, double cosine) {
			this.target = target;
			this.yaw = yaw;
			this.cueDistance = cueDistance;
			this.objectDistance = objectDistance;
			this.cosine = cosine;
			this.rank = 2.3 * cosine - 0.39 * cueDistance - 0.52 * objectDistance;
		}
	}

	private static List<PotLine> potLines(TableDimensions dims, List<BallState> balls, BallState cue,
										 List<BallState> targets, boolean offCenter) {
		List<PotLine> lines = new ArrayList<PotLine>();
		double diameter = 2.0 * dims.ballRadius();
		for (BallState target : targets) {
			if (target.isPocketed() || target.id().isCueBall()) {
				continue;
			}
			for (PocketZone pocket : dims.pockets()) {
				if (offCenter) {
					double left = Math.atan2(pocket.z() - target.z(), pocket.x() - target.x()) + Math.PI / 2.0;
					double offsetX = 0.48 * pocket.captureRadius() * Math.cos(left);
					double offsetZ = 0.48 * pocket.captureRadius() * Math.sin(left);
					addPotLine(lines, dims, balls, cue, target, pocket.x() + offsetX, pocket.z() + offsetZ, diameter);
					addPotLine(lines, dims, balls, cue, target, pocket.x() - offsetX, pocket.z() - offsetZ, diameter);
				} else {
					addPotLine(lines, dims, balls, cue, target, pocket.x(), pocket.z(), diameter);
				}
			}
		}
		return lines;
	}

	private static void addPotLine(List<PotLine> lines, TableDimensions dims, List<BallState> balls,
								   BallState cue, BallState target, double pocketX, double pocketZ, double diameter) {
		double dx = pocketX - target.x();
		double dz = pocketZ - target.z();
		double objectDistance = Math.hypot(dx, dz);
		if (objectDistance < 1.0e-6) {
			return;
		}
		double nx = dx / objectDistance;
		double nz = dz / objectDistance;
		double gx = target.x() - diameter * nx;
		double gz = target.z() - diameter * nz;
		double cx = gx - cue.x();
		double cz = gz - cue.z();
		double cueDistance = Math.hypot(cx, cz);
		double cosine = (cx * nx + cz * nz) / Math.max(1.0e-6, cueDistance);
		if (cosine > 0.20 && isGhostInsideBed(dims, gx, gz, dims.ballRadius())
				&& isSegmentClear(balls, cue.x(), cue.z(), gx, gz, diameter, cue.id(), target.id())
				&& isSegmentClear(balls, target.x(), target.z(), pocketX, pocketZ, diameter, target.id(), null)) {
			lines.add(new PotLine(target.id(), Math.atan2(cz, cx), cueDistance, objectDistance, cosine));
		}
	}

	private static double powerFor(PotLine line, boolean rest) {
		double objectSpeed = Math.sqrt(0.28 + 2.0 * BilliardsPhysics.MU_ROLL * BilliardsPhysics.GRAVITY * line.objectDistance)
				* 1.40;
		double minImpact = objectSpeed / (0.99 * line.cosine);
		double cueSpeed = Math.sqrt(minImpact * minImpact
				+ 2.0 * BilliardsPhysics.MU_ROLL * BilliardsPhysics.GRAVITY * line.cueDistance) + 0.36;
		double low = 0.0;
		double high = 1.0;
		for (int i = 0; i < 16; i++) {
			double power = (low + high) * 0.5;
			double v = BilliardsPhysics.shotSpeed(rest ? power * 0.92 : power);
			if (v < cueSpeed) {
				low = power;
			} else {
				high = power;
			}
		}
		return clamp(high, 0.13, 0.85);
	}

	private static boolean legalPots(BilliardsGameMode mode, BallId target, ShotTrace trace) {
		for (BallId id : trace.pocketedOrder()) {
			if (mode == BilliardsGameMode.EIGHT_BALL && id.isEightBall() && !target.isEightBall()) {
				return false;
			}
			if (mode == BilliardsGameMode.SNOOKER && id != target && !(id.isSnookerRed() && target.isSnookerRed())) {
				return false;
			}
		}
		return true;
	}

	private static double nextPosition(TableDimensions dims, List<BallState> copy,
									   BilliardsGameMode mode, BallId potted) {
		BallState cue = findCueBall(copy);
		List<BallState> next = new ArrayList<BallState>();
		if (mode == BilliardsGameMode.NINE_BALL) {
			BallState lowest = null;
			for (BallState b : copy) {
				if (b.id().isObjectBall() && !b.isPocketed() && (lowest == null || b.id().number < lowest.id().number)) {
					lowest = b;
				}
			}
			if (lowest != null) {
				next.add(lowest);
			}
		} else {
			for (BallState b : copy) {
				if (b.isPocketed() || b.id().isCueBall()) {
					continue;
				}
				if (mode == BilliardsGameMode.SNOOKER ? b.id().isSnookerRed() != potted.isSnookerRed()
						: potted.isSolid() ? b.id().isSolid() : potted.isStripe() && b.id().isStripe()) {
					next.add(b);
				}
			}
			if (next.isEmpty() && mode != BilliardsGameMode.SNOOKER && !potted.isEightBall()) {
				for (BallState b : copy) {
					if (b.id().isEightBall() && !b.isPocketed()) {
						next.add(b);
					}
				}
			}
		}
		double best = next.isEmpty() ? 0.0 : -0.55;
		for (PotLine line : potLines(dims, copy, cue, next, false)) {
			best = Math.max(best, line.rank);
		}
		return best;
	}

	private static ShotInput safetyShot(TableDimensions dims, List<BallState> balls, BallState cue,
										List<BallState> targets, BilliardsDifficulty difficulty,
										boolean rest, DoublePredicate reachableYaw) {
		ShotInput best = null;
		double bestScore = Double.NEGATIVE_INFINITY;
		int tried = 0;
		for (BallState target : targets) {
			if (target.isPocketed() || tried++ >= difficulty.candidateLimit) {
				continue;
			}
			double yaw = Math.atan2(target.z() - cue.z(), target.x() - cue.x());
			if (!reachableYaw.test(yaw)) {
				continue;
			}
			boolean clear = isSegmentClear(balls, cue.x(), cue.z(), target.x(), target.z(),
					2.0 * dims.ballRadius(), cue.id(), target.id());
			if (!clear && difficulty.ordinal() < BilliardsDifficulty.HARD.ordinal()) {
				continue;
			}
			double[] angles = clear ? new double[]{0.0} : new double[]{Math.toRadians(38.0), Math.toRadians(51.0)};
			for (double angle : angles) {
				double[] powers = clear ? new double[]{0.22, 0.37, 0.52} : new double[]{0.72, 0.89};
				for (double power : powers) {
					ShotInput input = withClearance(dims, balls, cue, yaw, power, 0.0, -0.12, rest, angle);
					if (input == null) {
						continue;
					}
					List<BallState> copy = copyBalls(balls);
					ShotTrace trace = BilliardsPhysics.simulateShot(copy, dims, input);
					if (!trace.offTable().isEmpty() || trace.firstHitBall() != target.id() || trace.pocketedOrder().contains(BallId.CUE_BALL)) {
						continue;
					}
					BallState leave = findCueBall(copy);
					double railDistance = Math.min(dims.halfLength() - Math.abs(leave.x()),
							dims.halfWidth() - Math.abs(leave.z()));
					double score = (trace.anyRailAfterFirstContact() || !trace.pocketedOrder().isEmpty() ? 3.0 : 0.0)
							- railDistance * 2.0 - power * 0.55;
					if (score > bestScore) {
						best = input;
						bestScore = score;
					}
				}
			}
		}
		if (bestScore > 0.0) {
			return best;
		}
		ShotInput kick = findOneRailKickShot(dims, balls, cue, targets);
		if (kick != null && reachableYaw.test(kick.yaw())) {
			ShotInput input = withClearance(dims, balls, cue, kick.yaw(), kick.power(), 0.0, 0.0, rest, 0.0);
			if (input != null) {
				ShotTrace trace = BilliardsPhysics.simulateShot(copyBalls(balls), dims, input);
				for (BallState target : targets) {
					if (trace.offTable().isEmpty() && trace.firstHitBall() == target.id() && !trace.pocketedOrder().contains(BallId.CUE_BALL)) {
						return input;
					}
				}
			}
		}
		// When contact is impossible, move the cue ball toward a rail at controlled pace.
		return best != null ? best : railEscape(dims, balls, cue, rest, reachableYaw);
	}

	private static ShotInput railEscape(TableDimensions dims, List<BallState> balls, BallState cue,
										boolean rest, DoublePredicate reachableYaw) {
		double[][] points = {{dims.halfLength(), cue.z()}, {-dims.halfLength(), cue.z()},
				{cue.x(), dims.halfWidth()}, {cue.x(), -dims.halfWidth()}};
		ShotInput best = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		for (double[] point : points) {
			double yaw = Math.atan2(point[1] - cue.z(), point[0] - cue.x());
			double dist = Math.hypot(point[0] - cue.x(), point[1] - cue.z());
			if (dist < bestDistance && reachableYaw.test(yaw) && !dims.isInsideAnyPocketMouth(point[0], point[1])
					&& isSegmentClear(balls, cue.x(), cue.z(), point[0], point[1], 2.0 * dims.ballRadius(), cue.id(), null)) {
				ShotInput input = withClearance(dims, balls, cue, yaw, 0.16 + dist * 0.08, 0.0, 0.0, rest, 0.0);
				if (input != null) {
					best = input;
					bestDistance = dist;
				}
			}
		}
		return best;
	}

	public static ShotInput applyExecutionError(TableDimensions dims, List<BallState> balls, ShotInput shot,
												BilliardsDifficulty difficulty, double yawSample, double powerSample) {
		double yaw = shot.yaw() + Math.toRadians(difficulty.yawErrorDegrees) * clamp(yawSample, -1.0, 1.0);
		double power = shot.power() * (1.0 + difficulty.powerError * clamp(powerSample, -1.0, 1.0));
		ShotInput adjusted = withClearance(dims, balls, findCueBall(balls), yaw, power, shot.tipX(), shot.tipY(),
				shot.isUsingRestCue(), shot.elevation());
		if (adjusted != null && difficulty == BilliardsDifficulty.EXTREME) {
			ShotTrace trial = BilliardsPhysics.simulateShot(copyBalls(balls), dims, adjusted);
			if (!trial.offTable().isEmpty() || trial.firstHitBall() == null || trial.pocketedOrder().contains(BallId.CUE_BALL)
					|| !trial.pocketedOrder().contains(trial.firstHitBall())) {
				ShotTrace original = BilliardsPhysics.simulateShot(copyBalls(balls), dims, shot);
				if (original.offTable().isEmpty() && original.firstHitBall() != null && original.pocketedOrder().contains(original.firstHitBall())
						&& !original.pocketedOrder().contains(BallId.CUE_BALL)) {
					return shot;
				}
			}
		}
		return adjusted != null ? adjusted : shot;
	}

	private static ShotInput withClearance(TableDimensions dims, List<BallState> balls, BallState cue,
										  double yaw, double power, double x, double z, boolean rest, double elevation) {
		if (cue == null) {
			return null;
		}
		double pitch = BilliardsCueGeometry.safeElevation(dims, balls, cue, yaw, elevation, x, z);
		return BilliardsCueGeometry.isClear(dims, balls, cue, yaw, pitch, x, z)
				? new ShotInput(yaw, power, x, z, rest, pitch) : null;
	}

	private static List<BallState> copyBalls(List<BallState> balls) {
		List<BallState> copy = new ArrayList<BallState>(balls.size());
		for (BallState ball : balls) {
			copy.add(ball.copy());
		}
		return copy;
	}

	/**
	 * Picks a valid ball-in-hand cue position, preferring a straight line behind a legal target.
	 */
	public static double[] chooseFreeBallPlacement(TableDimensions dims,
												   List<BallState> balls,
												   BallGroup shooterGroup,
												   boolean behindHeadString) {
		List<BallState> targets = gatherLegalTargets(balls, shooterGroup);
		return chooseFreeBallPlacementForMode(dims, balls, targets, behindHeadString, false);
	}

	public static double[] chooseFreeBallPlacementForMode(TableDimensions dims,
														  List<BallState> balls,
														  List<BallState> legalTargets,
														  boolean behindHeadString,
														  boolean insideSnookerD) {
		List<BallState> targets = legalTargets != null ? legalTargets : Collections.<BallState>emptyList();
		double r = dims.ballRadius();
		double bestScore = Double.NEGATIVE_INFINITY;
		double bestX = insideSnookerD ? (dims.headStringX() - dims.snookerDRadius() * 0.50) : dims.headStringX();
		double bestZ = 0.0;
		boolean found = false;

		if (insideSnookerD) {
			double dR = Math.max(r * 2.0, dims.snookerDRadius() - r * 1.15);
			for (int ir = 1; ir <= 4; ir++) {
				double rad = dR * (ir / 4.0);
				for (int ia = -4; ia <= 4; ia++) {
					double ang = Math.PI + (ia * Math.PI * 0.42 / 4.0);
					double cx = dims.headStringX() + Math.cos(ang) * rad;
					double cz = Math.sin(ang) * rad;
					if (!SnookerRuleEngine.isValidSnookerDPlacement(dims, balls, cx, cz)) {
						continue;
					}
					double score = 0.0;
					for (int t = 0; t < targets.size(); t++) {
						BallState target = targets.get(t);
						if (isSegmentClear(balls, cx, cz, target.x(), target.z(), 2.0 * r * 0.96,
								BallId.CUE_BALL, target.id())) {
							score = Math.max(score, 10.0 - Math.hypot(target.x() - cx, target.z() - cz));
						}
					}
					if (!found || score > bestScore) {
						bestScore = score;
						bestX = cx;
						bestZ = cz;
						found = true;
					}
				}
			}
			if (found) {
				return new double[]{bestX, bestZ};
			}
			return new double[]{dims.headStringX() - dims.snookerDRadius() * 0.45, 0.0};
		}

		if (!behindHeadString && !targets.isEmpty()) {
			List<PocketZone> pockets = dims.pockets();
			for (int t = 0; t < targets.size(); t++) {
				BallState target = targets.get(t);
				for (int p = 0; p < pockets.size(); p++) {
					PocketZone pocket = pockets.get(p);
					double dx = pocket.x() - target.x();
					double dz = pocket.z() - target.z();
					double dist = Math.hypot(dx, dz);
					if (dist < 1.0e-5) {
						continue;
					}
					double ux = dx / dist;
					double uz = dz / dist;
					double cx = target.x() - ux * (0.28 + 2.0 * r);
					double cz = target.z() - uz * (0.28 + 2.0 * r);
					if (EightBallRuleEngine.isValidCueBallPlacement(dims, balls, cx, cz, false)
							&& isSegmentClear(balls, cx, cz, target.x(), target.z(), 2.0 * r * 0.96,
							BallId.CUE_BALL, target.id())) {
						double score = 10.0 - dist;
						if (score > bestScore) {
							bestScore = score;
							bestX = cx;
							bestZ = cz;
							found = true;
						}
					}
				}
			}
		}
		if (found) {
			return new double[]{bestX, bestZ};
		}

		double maxX = behindHeadString ? dims.headStringX() : (dims.halfLength() - r * 1.5);
		double minX = -dims.halfLength() + r * 1.5;
		double maxZ = dims.halfWidth() - r * 1.5;
		double minZ = -maxZ;
		for (int ix = 0; ix <= 12; ix++) {
			double x = minX + (maxX - minX) * (ix / 12.0);
			for (int iz = 0; iz <= 8; iz++) {
				double z = minZ + (maxZ - minZ) * (iz / 8.0);
				if (EightBallRuleEngine.isValidCueBallPlacement(dims, balls, x, z, behindHeadString)) {
					return new double[]{x, z};
				}
			}
		}
		return new double[]{dims.headStringX(), 0.0};
	}

	private static ShotInput findOneRailKickShot(TableDimensions dims,
												 List<BallState> balls,
												 BallState cue,
												 List<BallState> targets) {
		double r = dims.ballRadius();
		double railPosX = dims.halfLength() - r;
		double railNegX = -railPosX;
		double railPosZ = dims.halfWidth() - r;
		double railNegZ = -railPosZ;
		double clearance = 2.0 * r * 0.92;

		double bestDist = Double.POSITIVE_INFINITY;
		ShotInput best = null;

		for (int i = 0; i < targets.size(); i++) {
			BallState target = targets.get(i);
			double[][] mirrorCandidates = new double[][]{
					{2.0 * railPosX - target.x(), target.z(), 0.0, railPosX},
					{2.0 * railNegX - target.x(), target.z(), 0.0, railNegX},
					{target.x(), 2.0 * railPosZ - target.z(), 1.0, railPosZ},
					{target.x(), 2.0 * railNegZ - target.z(), 1.0, railNegZ}
			};
			for (int m = 0; m < mirrorCandidates.length; m++) {
				double mx = mirrorCandidates[m][0];
				double mz = mirrorCandidates[m][1];
				boolean zWall = mirrorCandidates[m][2] > 0.5;
				double railCoord = mirrorCandidates[m][3];

				double bx;
				double bz;
				if (zWall) {
					double denom = mz - cue.z();
					if (Math.abs(denom) < 1.0e-6) {
						continue;
					}
					double t = (railCoord - cue.z()) / denom;
					if (t <= 0.05 || t >= 0.95) {
						continue;
					}
					bx = cue.x() + t * (mx - cue.x());
					bz = railCoord;
					if (Math.abs(bx) > railPosX - r) {
						continue;
					}
				} else {
					double denom = mx - cue.x();
					if (Math.abs(denom) < 1.0e-6) {
						continue;
					}
					double t = (railCoord - cue.x()) / denom;
					if (t <= 0.05 || t >= 0.95) {
						continue;
					}
					bx = railCoord;
					bz = cue.z() + t * (mz - cue.z());
					if (Math.abs(bz) > railPosZ - r) {
						continue;
					}
				}

				if (dims.isInsideAnyPocketMouth(bx, bz)) {
					continue;
				}
				if (!isSegmentClear(balls, cue.x(), cue.z(), bx, bz, clearance, cue.id(), target.id())) {
					continue;
				}
				if (!isSegmentClear(balls, bx, bz, target.x(), target.z(), clearance, cue.id(), target.id())) {
					continue;
				}
				double pathLen = Math.hypot(bx - cue.x(), bz - cue.z())
						+ Math.hypot(target.x() - bx, target.z() - bz);
				if (pathLen < bestDist) {
					bestDist = pathLen;
					best = ShotInput.standard(Math.atan2(bz - cue.z(), bx - cue.x()), 0.65, 0.0, 0.0);
				}
			}
		}
		return best;
	}

	private static BallState findCueBall(List<BallState> balls) {
		for (int i = 0; i < balls.size(); i++) {
			if (balls.get(i).id().isCueBall()) {
				return balls.get(i);
			}
		}
		return null;
	}

	private static BallState findBreakTarget(List<BallState> balls,
											BilliardsGameMode mode, List<BallState> legal) {
		List<BallState> targets = mode == BilliardsGameMode.NINE_BALL && legal != null ? legal : balls;
		BallState apex = null;
		for (BallState ball : targets) {
			if (ball.isPocketed() || ball.id().isCueBall()
					|| (mode == BilliardsGameMode.SNOOKER && !ball.id().isSnookerRed())) {
				continue;
			}
			if (apex == null || ball.x() < apex.x()
					|| (ball.x() == apex.x() && Math.abs(ball.z()) < Math.abs(apex.z()))) {
				apex = ball;
			}
		}
		return apex;
	}

	private static List<BallState> gatherLegalTargets(List<BallState> balls, BallGroup group) {
		List<BallState> targets = new ArrayList<BallState>();
		BallGroup g = group != null ? group : BallGroup.OPEN;
		BallState eight = null;
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed() || b.id().isCueBall()) {
				continue;
			}
			if (b.id().isEightBall()) {
				eight = b;
				continue;
			}
			if (g.matches(b.id())) {
				targets.add(b);
			}
		}
		if (targets.isEmpty() && g != BallGroup.OPEN && eight != null) {
			targets.add(eight);
		}
		return targets;
	}

	private static boolean isGhostInsideBed(TableDimensions dims, double gx, double gz, double r) {
		return gx >= -dims.halfLength() + r * 0.5
				&& gx <= dims.halfLength() - r * 0.5
				&& gz >= -dims.halfWidth() + r * 0.5
				&& gz <= dims.halfWidth() - r * 0.5;
	}

	private static boolean isSegmentClear(List<BallState> balls,
										  double ax, double az,
										  double bx, double bz,
										  double clearance,
										  BallId ignoreA,
										  BallId ignoreB) {
		double abx = bx - ax;
		double abz = bz - az;
		double lenSq = abx * abx + abz * abz;
		if (lenSq < 1.0e-9) {
			return true;
		}
		double clearanceSq = clearance * clearance;
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed() || b.id() == ignoreA || b.id() == ignoreB) {
				continue;
			}
			double t = clamp(((b.x() - ax) * abx + (b.z() - az) * abz) / lenSq, 0.0, 1.0);
			double projX = ax + t * abx;
			double projZ = az + t * abz;
			double dx = b.x() - projX;
			double dz = b.z() - projZ;
			if (dx * dx + dz * dz < clearanceSq) {
				return false;
			}
		}
		return true;
	}

	private static double clamp(double v, double min, double max) {
		return Math.max(min, Math.min(max, v));
	}
}
