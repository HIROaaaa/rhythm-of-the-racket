package io.github.hiroaaaa.ballsports.sport.billiards.core.ai;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java billiards AI shot and free-ball placement solver:
 * scans legal targets, computes ghost-ball cut angles with line-of-sight clearance,
 * and falls back to 1-rail kick or safety shots when snookered.
 */
public final class BilliardsAiSolver {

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
		BallState cue = findCueBall(balls);
		if (cue == null || cue.isPocketed()) {
			return ShotInput.standard(0.0, 0.5, 0.0, 0.0);
		}
		BilliardsGameMode effMode = mode != null ? mode : BilliardsGameMode.EIGHT_BALL;
		if (isBreakShot) {
			if (effMode == BilliardsGameMode.SNOOKER) {
				BallState wingRed = findWingRed(balls);
				if (wingRed != null) {
					double edgeZ = wingRed.z() + (wingRed.z() >= 0.0 ? 1.0 : -1.0) * (dims.ballRadius() * 1.45);
					double yaw = Math.atan2(edgeZ - cue.z(), wingRed.x() - cue.x());
					return ShotInput.standard(yaw, 0.56, 0.0, -0.20);
				}
			}
			BallState apex = findBreakTarget(balls, cue);
			if (apex != null) {
				double yaw = Math.atan2(apex.z() - cue.z(), apex.x() - cue.x());
				return ShotInput.standard(yaw, 0.95, 0.0, 0.10);
			}
			return ShotInput.standard(0.0, 0.95, 0.0, 0.10);
		}

		List<BallState> targets = (legalTargets != null) ? legalTargets : Collections.<BallState>emptyList();
		if (targets.isEmpty()) {
			return ShotInput.standard(0.0, 0.5, 0.0, 0.0);
		}

		double r = dims.ballRadius();
		double bestPotScore = Double.NEGATIVE_INFINITY;
		ShotInput bestPotShot = null;
		List<PocketZone> pockets = dims.pockets();

		for (int tIdx = 0; tIdx < targets.size(); tIdx++) {
			BallState target = targets.get(tIdx);
			for (int pIdx = 0; pIdx < pockets.size(); pIdx++) {
				PocketZone pocket = pockets.get(pIdx);
				double tpDx = pocket.x() - target.x();
				double tpDz = pocket.z() - target.z();
				double dTP = Math.hypot(tpDx, tpDz);
				if (dTP < 1.0e-5) {
					continue;
				}
				double uTPx = tpDx / dTP;
				double uTPz = tpDz / dTP;

				double gx = target.x() - uTPx * (2.0 * r);
				double gz = target.z() - uTPz * (2.0 * r);
				if (!isGhostInsideBed(dims, gx, gz, r)) {
					continue;
				}

				double cgDx = gx - cue.x();
				double cgDz = gz - cue.z();
				double dCG = Math.hypot(cgDx, cgDz);
				if (dCG < 1.0e-5) {
					continue;
				}
				double uCGx = cgDx / dCG;
				double uCGz = cgDz / dCG;

				double cosCut = uCGx * uTPx + uCGz * uTPz;
				if (cosCut <= 0.22) {
					continue;
				}

				if (!isSegmentClear(balls, cue.x(), cue.z(), gx, gz, 2.0 * r * 0.96, cue.id(), target.id())) {
					continue;
				}
				if (!isSegmentClear(balls, target.x(), target.z(), pocket.x(), pocket.z(),
						2.0 * r * 0.96, cue.id(), target.id())) {
					continue;
				}

				double valueBonus = (effMode == BilliardsGameMode.SNOOKER)
						? 0.14 * target.id().snookerPoints()
						: 0.0;
				double score = cosCut * 2.2 - 0.32 * (dCG + dTP) + valueBonus;
				if (score > bestPotScore) {
					bestPotScore = score;
					double yaw = Math.atan2(cgDz, cgDx);
					double power = clamp(0.32 + 0.16 * (dCG + dTP) + 0.18 * (1.0 - cosCut), 0.35, 0.85);
					double tipY = clamp(0.15 * Math.max(0.0, skillAccuracy), -0.8, 0.8);
					bestPotShot = ShotInput.standard(yaw, power, 0.0, tipY);
				}
			}
		}

		if (bestPotShot != null) {
			return bestPotShot;
		}

		// Fallback 1: direct clear hit on a legal target
		double bestDirectDist = Double.POSITIVE_INFINITY;
		ShotInput directShot = null;
		for (int i = 0; i < targets.size(); i++) {
			BallState target = targets.get(i);
			if (isSegmentClear(balls, cue.x(), cue.z(), target.x(), target.z(),
					2.0 * r * 0.96, cue.id(), target.id())) {
				double d = Math.hypot(target.x() - cue.x(), target.z() - cue.z());
				if (d < bestDirectDist) {
					bestDirectDist = d;
					directShot = ShotInput.standard(Math.atan2(target.z() - cue.z(), target.x() - cue.x()),
							0.55, 0.0, 0.0);
				}
			}
		}
		if (directShot != null) {
			return directShot;
		}

		// Fallback 2: 1-cushion kick shot around obstructing balls
		ShotInput kickShot = findOneRailKickShot(dims, balls, cue, targets);
		if (kickShot != null) {
			return kickShot;
		}

		// Final fallback: aim toward nearest legal target
		BallState nearest = targets.get(0);
		double minDist = Math.hypot(nearest.x() - cue.x(), nearest.z() - cue.z());
		for (int i = 1; i < targets.size(); i++) {
			BallState cand = targets.get(i);
			double d = Math.hypot(cand.x() - cue.x(), cand.z() - cue.z());
			if (d < minDist) {
				minDist = d;
				nearest = cand;
			}
		}
		return ShotInput.standard(Math.atan2(nearest.z() - cue.z(), nearest.x() - cue.x()), 0.60, 0.0, 0.0);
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

	private static BallState findWingRed(List<BallState> balls) {
		BallState wing = null;
		double maxAbsZ = -1.0;
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (!b.isPocketed() && b.id().isSnookerRed()) {
				double az = Math.abs(b.z());
				if (az > maxAbsZ) {
					maxAbsZ = az;
					wing = b;
				}
			}
		}
		return wing;
	}

	private static BallState findBreakTarget(List<BallState> balls, BallState cue) {
		BallState closest = null;
		double bestDist = Double.POSITIVE_INFINITY;
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.isPocketed() || b.id().isCueBall()) {
				continue;
			}
			if (b.id() == BallId.BALL_1) {
				return b;
			}
			double d = Math.hypot(b.x() - cue.x(), b.z() - cue.z());
			if (d < bestDist) {
				bestDist = d;
				closest = b;
			}
		}
		return closest;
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
			double t = ((b.x() - ax) * abx + (b.z() - az) * abz) / lenSq;
			if (t <= 0.0 || t >= 1.0) {
				continue;
			}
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
