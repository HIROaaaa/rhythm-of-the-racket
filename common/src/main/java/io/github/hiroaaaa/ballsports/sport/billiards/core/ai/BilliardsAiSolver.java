package io.github.hiroaaaa.ballsports.sport.billiards.core.ai;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics.ShotTrace;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.PocketZone;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsGameMode;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.ShotOutcome;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;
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
	// Power multiplier, lateral tip offset, vertical tip offset. Both signs of English are
	// evaluated independently because cushion throw changes the post-impact cue path.
	private static final double[][] HARD_STROKES = {
			{1.0, 0, 0}, {1.20, 0, 0}, {0.95, 0, 0.52}, {1.15, 0, 0.52}, {1.07, 0, -0.58}, {1.30, 0, -0.58}
	};
	private static final double[][] EXTREME_STROKES = {
			{1.0, 0, 0}, {0.83, 0, 0}, {1.19, 0, 0}, {1.34, 0, 0},
			{1.07, 0, -0.66}, {1.32, 0, -0.66}, {0.90, 0, 0.68}, {1.09, 0, 0.68},
			{1.04, -0.34, 0.22}, {1.04, 0.34, 0.22}, {1.24, -0.42, -0.24}, {1.24, 0.42, -0.24}
	};
	private static final double[][] SNOOKER_ADVANCED_STROKES = {
			{1.0, 0, 0}, {0.90, 0, 0}, {1.15, 0, 0},
			{1.05, 0, -0.58}, {1.02, 0, 0.58}, {1.10, -0.28, 0.15}, {1.10, 0.28, 0.15}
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
				: skillAccuracy >= 0.90 ? BilliardsDifficulty.LUNATIC
				: skillAccuracy >= 0.80 ? BilliardsDifficulty.HARD
				: skillAccuracy >= 0.55 ? BilliardsDifficulty.NORMAL : BilliardsDifficulty.EASY;
		return planShot(dims, balls, legalTargets, mode, isBreakShot, difficulty, false, yaw -> true);
	}

	public static ShotInput planShot(TableDimensions dims, List<BallState> balls, List<BallState> legalTargets,
									BilliardsGameMode mode, boolean breaking, BilliardsDifficulty difficulty,
									boolean rest, DoublePredicate reachableYaw) {
		List<BallState> targets = legalTargets != null ? legalTargets : Collections.<BallState>emptyList();
		BallGroup group = BallGroup.OPEN;
		boolean solids = false;
		boolean stripes = false;
		for (BallState target : targets) {
			solids |= target.id().isSolid();
			stripes |= target.id().isStripe();
		}
		if (mode == BilliardsGameMode.EIGHT_BALL && solids != stripes) {
			group = solids ? BallGroup.SOLIDS : BallGroup.STRIPES;
		} else if (mode == BilliardsGameMode.EIGHT_BALL && !targets.isEmpty() && targets.get(0).id().isEightBall()) {
			group = BallGroup.SOLIDS;
			for (BallState ball : balls) {
				if (ball.id().isSolid() && !ball.isPocketed()) {
					group = BallGroup.STRIPES;
					break;
				}
			}
		}
		SnookerTargetPhase phase = targets.isEmpty() || targets.get(0).id().isSnookerRed()
				? SnookerTargetPhase.RED : targets.size() > 1 ? SnookerTargetPhase.ANY_COLOR : SnookerTargetPhase.COLOR_CLEARANCE;
		int clearance = phase == SnookerTargetPhase.COLOR_CLEARANCE && targets.get(0).id().isSnookerColor()
				? targets.get(0).id().number - BallId.SNOOKER_YELLOW.number : 0;
		BilliardsMatchEngine match = new BilliardsMatchEngine(mode, BilliardsMatchFormat.SINGLES, dims, balls,
				PlayerSeat.PLAYER_ONE, group, group.opposite(), breaking ? MatchPhase.BREAK_READY : MatchPhase.IN_PROGRESS,
				null, 0, 0, phase, clearance, 0, 0);
		return planShot(match, targets, difficulty, rest, reachableYaw);
	}

	public static ShotInput planShot(BilliardsMatchEngine match, BilliardsDifficulty difficulty,
									boolean rest, DoublePredicate reachableYaw) {
		return planShot(match, match.legalTargetBalls(), difficulty, rest, reachableYaw);
	}

	private static ShotInput planShot(BilliardsMatchEngine match, List<BallState> targets,
									 BilliardsDifficulty difficulty, boolean rest, DoublePredicate reachableYaw) {
		TableDimensions dims = match.dimensions();
		List<BallState> balls = match.balls();
		BilliardsGameMode mode = match.mode();
		BallState cue = findCueBall(balls);
		if (cue == null || cue.isPocketed()) {
			return null;
		}
		if (match.phase() == MatchPhase.BREAK_READY) {
			if (mode == BilliardsGameMode.SNOOKER) {
				ShotInput snookerBreak = solveSnookerBreak(match, cue, targets, rest, reachableYaw);
				if (snookerBreak != null) {
					return snookerBreak;
				}
			}
			BallState apex = findBreakTarget(balls, mode, targets);
			if (apex == null) {
				return null;
			}
			double yaw = Math.atan2(apex.z() - cue.z(), apex.x() - cue.x());
			return reachableYaw.test(yaw) ? withClearance(dims, balls, cue, yaw, 1.0, 0.0, 0.0, rest, 0.0) : null;
		}

		ShotInput best = findPot(match, cue, potLines(dims, balls, cue, targets, false), difficulty, rest, reachableYaw);
		if (best == null && difficulty.id >= BilliardsDifficulty.LUNATIC.id) {
			best = findPot(match, cue, potLines(dims, balls, cue, targets, true), difficulty, rest, reachableYaw);
		}
		return best != null ? best : safetyShot(match, cue, targets, difficulty, rest, reachableYaw);
	}

	public static boolean isSnookerBreakCueBlocked(TableDimensions dims, List<BallState> balls) {
		if (dims == null || balls == null) {
			return false;
		}
		BallState cue = findCueBall(balls);
		if (cue == null || cue.isPocketed()) {
			return false;
		}
		double r = dims.ballRadius();
		double diameter = 2.0 * r;
		double clearance = diameter * 0.98;
		double[] cutFractions = new double[]{0.0, 0.65, -0.65, 0.85, -0.85};
		for (int i = 0; i < balls.size(); i++) {
			BallState ball = balls.get(i);
			if (ball.isPocketed() || !ball.id().isSnookerRed()) {
				continue;
			}
			double dx = ball.x() - cue.x();
			double dz = ball.z() - cue.z();
			double dist = Math.hypot(dx, dz);
			if (dist < 1.0e-4) {
				continue;
			}
			double ux = dx / dist;
			double uz = dz / dist;
			for (int c = 0; c < cutFractions.length; c++) {
				double f = cutFractions[c];
				double root = Math.sqrt(1.0 - f * f);
				double gx = ball.x() - diameter * (root * ux - f * uz);
				double gz = ball.z() - diameter * (root * uz + f * ux);
				if (isSegmentClear(balls, cue.x(), cue.z(), gx, gz, clearance, cue.id(), ball.id())) {
					return false;
				}
			}
		}
		return true;
	}

	private static ShotInput solveSnookerBreak(BilliardsMatchEngine match,
											   BallState cue,
											   List<BallState> legalTargets,
											   boolean rest,
											   DoublePredicate reachableYaw) {
		TableDimensions dims = match.dimensions();
		List<BallState> balls = match.balls();
		List<BallState> reds = new ArrayList<BallState>();
		List<BallState> source = legalTargets != null && !legalTargets.isEmpty() ? legalTargets : balls;
		for (int i = 0; i < source.size(); i++) {
			BallState b = source.get(i);
			if (!b.isPocketed() && b.id().isSnookerRed()) {
				reds.add(b);
			}
		}
		if (reds.isEmpty()) {
			return null;
		}
		Collections.sort(reds, new Comparator<BallState>() {
			@Override
			public int compare(BallState a, BallState b) {
				int cx = Double.compare(a.x(), b.x());
				return cx != 0 ? cx : Double.compare(Math.abs(a.z()), Math.abs(b.z()));
			}
		});
		double r = dims.ballRadius();
		double diameter = 2.0 * r;
		double clearance = diameter * 0.98;
		double[] cutFractions = new double[]{0.0, 0.65, -0.65, 0.85, -0.85};
		for (int i = 0; i < reds.size(); i++) {
			BallState red = reds.get(i);
			double dx = red.x() - cue.x();
			double dz = red.z() - cue.z();
			double dist = Math.hypot(dx, dz);
			if (dist < 1.0e-4) {
				continue;
			}
			double ux = dx / dist;
			double uz = dz / dist;
			for (int c = 0; c < cutFractions.length; c++) {
				double f = cutFractions[c];
				double root = Math.sqrt(1.0 - f * f);
				double gx = red.x() - diameter * (root * ux - f * uz);
				double gz = red.z() - diameter * (root * uz + f * ux);
				if (!isSegmentClear(balls, cue.x(), cue.z(), gx, gz, clearance, cue.id(), red.id())) {
					continue;
				}
				double yaw = Math.atan2(gz - cue.z(), gx - cue.x());
				if (!reachableYaw.test(yaw)) {
					continue;
				}
				ShotInput cand = withClearance(dims, balls, cue, yaw, 1.0, 0.0, 0.0, rest, 0.0);
				if (cand != null && !trialMatch(match).playShot(cand).isFoul()) {
					return cand;
				}
			}
		}
		List<ShotInput> kicks = findOneRailKickShots(dims, balls, cue, reds);
		for (int i = 0; i < kicks.size() && i < 8; i++) {
			double yaw = kicks.get(i).yaw();
			if (!reachableYaw.test(yaw)) {
				continue;
			}
			ShotInput cand = withClearance(dims, balls, cue, yaw, 1.0, 0.0, 0.0, rest, 0.0);
			if (cand != null && !trialMatch(match).playShot(cand).isFoul()) {
				return cand;
			}
		}
		return null;
	}

	/**
	 * Decides whether the AI/maid incoming opponent asks the offender to replay from the
	 * restored pre-shot snapshot after a Snooker "Foul and a Miss".
	 */
	public static boolean shouldAskSnookerMissReplay(BilliardsMatchEngine match, BilliardsDifficulty difficulty) {
		if (match == null || !match.isSnookerMissDecisionPending()) {
			return false;
		}
		if (match.consecutiveSnookerMisses() >= BilliardsMatchEngine.MAX_CONSECUTIVE_MISSES) {
			return false;
		}
		if (difficulty == BilliardsDifficulty.EASY) {
			return false;
		}
		// If the cue ball is in hand (D-zone) or a clear legal pot exists, play on directly.
		if (match.phase() == MatchPhase.BALL_IN_HAND) {
			return false;
		}
		BilliardsMatchEngine trial = trialMatch(match);
		List<BallState> targets = trial.legalTargetBalls();
		BallState cue = findCueBall(trial.balls());
		if (cue != null && !cue.isPocketed()) {
			TableDimensions dims = trial.dimensions();
			for (int i = 0; i < targets.size(); i++) {
				BallState t = targets.get(i);
				if (!t.isPocketed() && isSegmentClear(trial.balls(), cue.x(), cue.z(), t.x(), t.z(),
						2.0 * dims.ballRadius(), cue.id(), t.id())) {
					return false;
				}
			}
		}
		// Current position is snookered: Normal+ asks the offender to replay and earn points.
		return true;
	}

	/** Worker input is a detached board. Stand collision checks stay on the game thread. */
	public static ShotInput planMaidShot(BilliardsMatchEngine board, BilliardsDifficulty difficulty,
										 boolean useRest, double yawSample, double powerSample) {
		return planMaidShot(board, difficulty, useRest, yawSample, powerSample, board != null ? board.consecutiveSnookerMisses() : 0);
	}

	public static ShotInput planMaidShot(BilliardsMatchEngine board, BilliardsDifficulty difficulty,
										 boolean useRest, double yawSample, double powerSample, int missAttempt) {
		if (board == null || Thread.currentThread().isInterrupted()) return null;
		BallState cue = board.findBall(BallId.CUE_BALL);
		if (cue == null || cue.isPocketed()) {
			return null;
		}
		TableDimensions dims = board.dimensions();
		boolean breaking = board.phase() == MatchPhase.BREAK_READY;
		DoublePredicate reachable = yaw -> !Thread.currentThread().isInterrupted()
				&& standDistance(dims, cue, yaw) <= BilliardsStanceLogic.maxCueReachMeters(dims, true);
		if (missAttempt > 0 && board.mode() == BilliardsGameMode.SNOOKER) {
			// Cycle escape kick angles/powers across forced replays so AI never repeats an identical miss.
			List<ShotInput> kicks = findOneRailKickShots(dims, board.balls(), cue, board.legalTargetBalls());
			double[] kickPowers = new double[]{0.62, 0.78, 0.52, 0.88};
			if (!kicks.isEmpty()) {
				int start = missAttempt % kicks.size();
				for (int step = 0; step < kicks.size(); step++) {
					ShotInput cand = kicks.get((start + step) % kicks.size());
					if (!reachable.test(cand.yaw())) {
						continue;
					}
					double p = kickPowers[(missAttempt + step) % kickPowers.length];
					ShotInput varied = withClearance(dims, board.balls(), cue, cand.yaw(), p, 0.0, 0.0, true, 0.0);
					if (varied != null && !trialMatch(board).playShot(varied).isFoul()) {
						return varied;
					}
				}
			}
			ShotInput rec = recoveryShot(board, reachable);
			if (rec != null) {
				double offset = ((missAttempt & 1) == 0 ? 1.0 : -1.0) * 0.06 * Math.min(3, missAttempt);
				double variedYaw = rec.yaw() + offset;
				if (reachable.test(variedYaw)) {
					ShotInput varied = withClearance(dims, board.balls(), cue, variedYaw, Math.min(0.9, rec.power() + 0.08), 0.0, 0.0, true, 0.0);
					if (varied != null) {
						return varied;
					}
				}
				return rec;
			}
		}
		ShotInput shot = planShot(board, difficulty, useRest && !breaking, reachable);
		if (breaking || shot == null || Thread.currentThread().isInterrupted()) {
			return shot;
		}
		if (!useRest && standDistance(dims, cue, shot.yaw()) > BilliardsStanceLogic.maxCueReachMeters(dims, false)) {
			shot = planShot(board, difficulty, true, reachable);
			if (shot == null) {
				return null;
			}
		}
		ShotInput adjusted = applyExecutionError(dims, board.balls(), shot, difficulty, yawSample, powerSample);
		return reachable.test(adjusted.yaw()) ? adjusted : shot;
	}

	private static double standDistance(TableDimensions dims, BallState cue, double yaw) {
		double scale = BilliardsCueGeometry.BLOCKS_PER_METER;
		double[] stand = BilliardsMaidStateLogic.computeSafeStandLocalBlocks(cue.x(), cue.z(), yaw,
				scale, dims.footprintHalfLenBlocks(), dims.footprintHalfWidBlocks(),
				BilliardsMaidStateLogic.SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS);
		return Math.hypot(stand[0] / scale - cue.x(), stand[1] / scale - cue.z());
	}

	public static BilliardsMatchEngine trialMatch(BilliardsMatchEngine match) {
		BilliardsMatchEngine copy = new BilliardsMatchEngine(match.mode(), match.format(), match.dimensions(), match.balls(),
				match.currentTeam(), match.eightBallGroupOf(PlayerSeat.PLAYER_ONE), match.eightBallGroupOf(PlayerSeat.PLAYER_TWO),
				match.phase(), match.winner(), match.turnTracker().teamASubIndex(), match.turnTracker().teamBSubIndex(),
				match.snookerTargetPhase(), match.snookerClearanceIndex(), match.teamAScore(), match.teamBScore());
		if (match.consecutiveSnookerMisses() > 0) {
			copy.restoreSnookerMissState(false, null, match.consecutiveSnookerMisses(), 0);
		}
		return copy;
	}

	private static ShotInput findPot(BilliardsMatchEngine match, BallState cue, List<PotLine> lines,
									BilliardsDifficulty difficulty, boolean rest, DoublePredicate reachableYaw) {
		TableDimensions dims = match.dimensions();
		List<BallState> balls = match.balls();
		lines.sort(Comparator.comparingDouble((PotLine line) -> line.rank).reversed());
		ShotInput best = null;
		double bestScore = Double.NEGATIVE_INFINITY;
		int considered = 0;
		int limit = match.mode() == BilliardsGameMode.SNOOKER
				? Math.min(difficulty.candidateLimit, difficulty == BilliardsDifficulty.EXTREME ? 5 : 4)
				: difficulty.candidateLimit;
		boolean advanced = difficulty.id >= BilliardsDifficulty.LUNATIC.id;
		double[][] strokes = advanced
				? (match.mode() == BilliardsGameMode.SNOOKER ? SNOOKER_ADVANCED_STROKES : EXTREME_STROKES)
				: difficulty == BilliardsDifficulty.HARD ? HARD_STROKES : BASIC_STROKES;
		for (PotLine line : lines) {
			if (!reachableYaw.test(line.yaw) || (advanced && line.cosine < 0.33)) {
				continue;
			}
			if (considered++ >= limit) {
				break;
			}
			double basePower = powerFor(line, rest);
			for (double[] stroke : strokes) {
				if (Thread.currentThread().isInterrupted()) {
					return null;
				}
				ShotInput input = withClearance(dims, balls, cue, line.yaw, clamp(basePower * stroke[0], 0.10, 0.88),
						stroke[1], stroke[2], rest, 0.0);
				if (input == null) {
					continue;
				}
				BilliardsMatchEngine trial = trialMatch(match);
				BilliardsMatchEngine.PreShotSnapshot before = trial.beginShot();
				ShotTrace trace = BilliardsPhysics.simulateShot(trial.balls(), dims, input);
				if (trace.firstHitBall() != line.target || !trace.pocketedOrder().contains(line.target)) {
					continue;
				}
				ShotOutcome outcome = trial.evaluateShotTrace(trace, before);
				if (outcome.isFoul()) {
					continue;
				}
				double score = line.rank - input.power() * 0.46 + trace.pocketedOrder().size() * 0.3;
				if (outcome.winner() == match.currentTeam()) {
					score += 10.0;
				} else if (advanced || difficulty == BilliardsDifficulty.HARD) {
					score += (advanced ? 1.65 : 0.65) * nextPosition(trial);
					score += trial.lastSnookerPointsScored() * 0.08;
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
					double offsetX = 0.22 * pocket.captureRadius() * Math.cos(left);
					double offsetZ = 0.22 * pocket.captureRadius() * Math.sin(left);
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
		if (!dims.findNearestPocket(pocketX, pocketZ).acceptsLine(target.x(), target.z(), pocketX, pocketZ, diameter / 2)) return;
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

	private static double nextPosition(BilliardsMatchEngine trial) {
		TableDimensions dims = trial.dimensions();
		BallState cue = findCueBall(trial.balls());
		List<BallState> next = trial.legalTargetBalls();
		double best = -2.5;
		for (BallState target : next) {
			if (isSegmentClear(trial.balls(), cue.x(), cue.z(), target.x(), target.z(),
					2.0 * dims.ballRadius(), cue.id(), target.id())) {
				best = -0.6;
				break;
			}
		}
		for (PotLine line : potLines(dims, trial.balls(), cue, next, false)) {
			double distancePenalty = Math.abs(line.cueDistance - 0.48) * 0.65;
			best = Math.max(best, 2.5 * line.cosine - distancePenalty - 0.56 * line.objectDistance);
		}
		double railGap = Math.min(dims.halfLength() - Math.abs(cue.x()),
				dims.halfWidth() - Math.abs(cue.z())) - dims.ballRadius();
		return best - 1.8 * clamp(1.0 - railGap / 0.10, 0.0, 1.0);
	}

	private static ShotInput safetyShot(BilliardsMatchEngine match, BallState cue, List<BallState> targets,
										BilliardsDifficulty difficulty, boolean rest, DoublePredicate reachableYaw) {
		TableDimensions dims = match.dimensions();
		List<BallState> balls = match.balls();
		boolean advanced = difficulty.id >= BilliardsDifficulty.LUNATIC.id;
		ShotInput best = null;
		double bestScore = Double.NEGATIVE_INFINITY;
		List<BallState> clearTargets = new ArrayList<BallState>();
		List<BallState> massedTargets = new ArrayList<BallState>();
		for (int i = 0; i < targets.size(); i++) {
			BallState target = targets.get(i);
			if (target.isPocketed()) {
				continue;
			}
			double yaw = Math.atan2(target.z() - cue.z(), target.x() - cue.x());
			if (!reachableYaw.test(yaw)) {
				continue;
			}
			if (isSegmentClear(balls, cue.x(), cue.z(), target.x(), target.z(),
					2.0 * dims.ballRadius(), cue.id(), target.id())) {
				clearTargets.add(target);
			} else if (difficulty.ordinal() >= BilliardsDifficulty.HARD.ordinal()) {
				massedTargets.add(target);
			}
		}
		List<BallState> ordered = new ArrayList<BallState>(clearTargets.size() + massedTargets.size());
		ordered.addAll(clearTargets);
		ordered.addAll(massedTargets);
		int limit = Math.max(difficulty.candidateLimit, clearTargets.isEmpty() ? 0 : 4);
		int tried = 0;
		for (BallState target : ordered) {
			if (tried++ >= limit) {
				break;
			}
			double yaw = Math.atan2(target.z() - cue.z(), target.x() - cue.x());
			boolean clear = isSegmentClear(balls, cue.x(), cue.z(), target.x(), target.z(),
					2.0 * dims.ballRadius(), cue.id(), target.id());
			double distance = Math.max(1.0e-4, Math.hypot(target.x() - cue.x(), target.z() - cue.z()));
			double cut = Math.asin(Math.min(0.90, 1.58 * dims.ballRadius() / distance));
			double[] offsets = advanced && clear ? new double[]{0.0, cut, -cut} : new double[]{0.0};
			for (double offset : offsets) {
				if (!reachableYaw.test(yaw + offset)) {
					continue;
				}
				double[] powers = !clear ? new double[]{0.72, 0.89}
						: (dims.isSnooker() && distance > 1.8 ? new double[]{0.30, 0.40, 0.52} : new double[]{0.20, 0.26, 0.34});
				for (double power : powers) {
					double angle = clear ? 0.0 : Math.toRadians(power < 0.8 ? 38.0 : 51.0);
					ShotInput input = withClearance(dims, balls, cue, yaw + offset, power, 0.0, -0.12, rest, angle);
					if (input == null) {
						continue;
					}
					BilliardsMatchEngine trial = trialMatch(match);
					ShotOutcome result = trial.playShot(input);
					if (result.isFoul()) {
						continue;
					}
					double score = result.turnContinues() || result.winner() != null ? 8.0
							: -nextPosition(trial) - power * 0.75;
					if (score > bestScore) {
						best = input;
						bestScore = score;
					}
				}
			}
		}
		if (best != null) {
			return best;
		}
		return recoveryShot(match, reachableYaw);
	}

	/** A finite anchor restricts the search to the current stance after a failed approach. */
	public static ShotInput planMaidRecovery(BilliardsMatchEngine board, long blockedStands, double anchor) {
		BallState cue = findCueBall(board.balls());
		if (cue == null || cue.isPocketed()) return null;
		TableDimensions dims = board.dimensions();
		return recoveryShot(board, yaw -> Double.isFinite(anchor)
				? BilliardsMaidStateLogic.isMaidAlignedWithShot(yaw, anchor, true)
				: (blockedStands & BilliardsApproach.standSector(yaw)) == 0
						&& standDistance(dims, cue, yaw) <= BilliardsStanceLogic.maxCueReachMeters(dims, true));
	}

	/** Escapes snookers via clear targets, multi-rail kicks, reachable sweeps, or an emergency strike. */
	public static ShotInput recoveryShot(BilliardsMatchEngine match, DoublePredicate reachableYaw) {
		if (Thread.currentThread().isInterrupted()) return null;
		TableDimensions dims = match.dimensions();
		List<BallState> balls = match.balls();
		BallState cue = findCueBall(balls);
		if (cue == null || cue.isPocketed() || match.phase() == MatchPhase.BALL_IN_HAND
				|| match.phase() == MatchPhase.FINISHED || match.isPractice()) {
			return null;
		}
		if (match.phase() == MatchPhase.BREAK_READY) {
			return planShot(match, BilliardsDifficulty.NORMAL, false, reachableYaw);
		}
		List<BallState> targets = match.legalTargetBalls();
		for (int i = 0; i < targets.size(); i++) {
			if (Thread.currentThread().isInterrupted()) return null;
			BallState target = targets.get(i);
			if (target.isPocketed() || !isSegmentClear(balls, cue.x(), cue.z(), target.x(), target.z(),
					2.0 * dims.ballRadius(), cue.id(), target.id())) {
				continue;
			}
			double dist = Math.max(1.0e-4, Math.hypot(target.x() - cue.x(), target.z() - cue.z()));
			double baseYaw = Math.atan2(target.z() - cue.z(), target.x() - cue.x());
			double cut = Math.asin(Math.min(0.85, 1.15 * dims.ballRadius() / dist));
			double[] yawTrials = new double[]{baseYaw, baseYaw + cut, baseYaw - cut};
			double[] powerTrials = (dims.isSnooker() && dist > 1.8)
					? new double[]{0.48, 0.68, 0.36}
					: new double[]{0.39, 0.58, 0.28};
			for (int y = 0; y < yawTrials.length; y++) {
				if (Thread.currentThread().isInterrupted()) return null;
				if (!reachableYaw.test(yawTrials[y])) {
					continue;
				}
				for (int p = 0; p < powerTrials.length; p++) {
					if (Thread.currentThread().isInterrupted()) return null;
					ShotInput contact = withClearance(dims, balls, cue, yawTrials[y], powerTrials[p], 0.0, 0.0, true, 0.0);
					if (contact != null && !trialMatch(match).playShot(contact).isFoul()) {
						return contact;
					}
				}
			}
		}
		List<ShotInput> kicks = findOneRailKickShots(dims, balls, cue, targets);
		double[] kickPowers = new double[]{0.65, 0.82};
		for (int i = 0; i < kicks.size() && i < 16; i++) {
			if (Thread.currentThread().isInterrupted()) return null;
			double yaw = kicks.get(i).yaw();
			if (!reachableYaw.test(yaw)) {
				continue;
			}
			for (int p = 0; p < kickPowers.length; p++) {
				if (Thread.currentThread().isInterrupted()) return null;
				ShotInput input = withClearance(dims, balls, cue, yaw, kickPowers[p], 0.0, 0.0, true, 0.0);
				if (input != null && !trialMatch(match).playShot(input).isFoul()) {
					return input;
				}
			}
		}
		double[] sweepPowers = new double[]{0.48, 0.80};
		for (int step = 0; step < 36; step++) {
			if (Thread.currentThread().isInterrupted()) {
				return null;
			}
			double yaw = -Math.PI + step * (2.0 * Math.PI / 36.0);
			if (!reachableYaw.test(yaw)) {
				continue;
			}
			for (int p = 0; p < sweepPowers.length; p++) {
				if (Thread.currentThread().isInterrupted()) return null;
				ShotInput sweep = withClearance(dims, balls, cue, yaw, sweepPowers[p], 0.0, 0.0, true, 0.0);
				if (sweep != null && !trialMatch(match).playShot(sweep).isFoul()) {
					return sweep;
				}
			}
		}
		// Guaranteed non-null emergency strike when no foul-free escape exists.
		ShotInput emergency = null;
		for (int i = 0; i < targets.size(); i++) {
			if (Thread.currentThread().isInterrupted()) return null;
			BallState target = targets.get(i);
			if (target.isPocketed()) {
				continue;
			}
			double yaw = Math.atan2(target.z() - cue.z(), target.x() - cue.x());
			if (!reachableYaw.test(yaw)) {
				continue;
			}
			ShotInput cand = withClearance(dims, balls, cue, yaw, 0.45, 0.0, 0.0, true, 0.0);
			if (cand != null) {
				ShotTrace trace = BilliardsPhysics.simulateShot(copyBalls(balls), dims, cand);
				if (trace.offTable().isEmpty() && !trace.pocketedOrder().contains(BallId.CUE_BALL)) {
					return cand;
				}
				if (emergency == null) {
					emergency = cand;
				}
			}
		}
		for (int step = 0; step < 36; step++) {
			if (Thread.currentThread().isInterrupted()) return null;
			double yaw = -Math.PI + step * (2.0 * Math.PI / 36.0);
			if (!reachableYaw.test(yaw)) {
				continue;
			}
			ShotInput cand = withClearance(dims, balls, cue, yaw, 0.45, 0.0, 0.0, true, 0.0);
			if (cand != null) {
				ShotTrace trace = BilliardsPhysics.simulateShot(copyBalls(balls), dims, cand);
				if (trace.offTable().isEmpty() && !trace.pocketedOrder().contains(BallId.CUE_BALL)) {
					return cand;
				}
				if (emergency == null) {
					emergency = cand;
				}
			}
		}
		return emergency;
	}

	public static ShotInput applyExecutionError(TableDimensions dims, List<BallState> balls, ShotInput shot,
												BilliardsDifficulty difficulty, double yawSample, double powerSample) {
		double yaw = shot.yaw() + Math.toRadians(difficulty.yawErrorDegrees) * clamp(yawSample, -1.0, 1.0);
		double power = shot.power() * (1.0 + difficulty.powerError * clamp(powerSample, -1.0, 1.0));
		ShotInput adjusted = withClearance(dims, balls, findCueBall(balls), yaw, power, shot.tipX(), shot.tipY(),
				shot.isUsingRestCue(), shot.elevation());
		return adjusted != null ? adjusted : shot;
	}

	public static ShotInput edgeShot(BilliardsMatchEngine match, double anchor) {
		BallState cue = findCueBall(match.balls());
		for (int offset : new int[]{0, 5, -5, 10, -10, 15, -15, 20, -20}) {
			ShotInput shot = withClearance(match.dimensions(), match.balls(), cue,
					anchor + Math.toRadians(offset), 0.55, 0, 0, true, 0);
			if (shot != null) return shot;
		}
		return null;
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
			// A packed D can block every radial sample. Search between rings and along the baulk line.
			for (double x = dims.headStringX(); x >= dims.headStringX() - dims.snookerDRadius(); x -= r / 4.0) {
				for (double z = -dims.snookerDRadius(); z <= dims.snookerDRadius(); z += r / 4.0) {
					if (SnookerRuleEngine.isValidSnookerDPlacement(dims, balls, x, z)) {
						return new double[]{x, z};
					}
				}
			}
			return null;
		}

		if (!behindHeadString && !targets.isEmpty()) {
			List<PocketZone> pockets = dims.pockets();
			for (int t = 0; t < targets.size(); t++) {
				BallState target = targets.get(t);
				for (int p = 0; p < pockets.size(); p++) {
					PocketZone pocket = pockets.get(p);
					if (!pocket.acceptsLine(target.x(), target.z(), pocket.x(), pocket.z(), r)) continue;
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
		return null;
	}

	private static final class ScoredKick {
		final double pathLen;
		final ShotInput shot;

		ScoredKick(double pathLen, ShotInput shot) {
			this.pathLen = pathLen;
			this.shot = shot;
		}
	}

	private static List<ShotInput> findOneRailKickShots(TableDimensions dims,
														List<BallState> balls,
														BallState cue,
														List<BallState> targets) {
		double r = dims.ballRadius();
		double railPosX = dims.halfLength() - r;
		double railNegX = -railPosX;
		double railPosZ = dims.halfWidth() - r;
		double railNegZ = -railPosZ;
		double clearance = 2.0 * r * 0.92;
		// Normal speed drops faster at the cushion than tangential speed.
		double rebound = BilliardsPhysics.CUSHION_TANGENTIAL_RETENTION / BilliardsPhysics.CUSHION_RESTITUTION;

		List<ScoredKick> scored = new ArrayList<ScoredKick>();

		for (int i = 0; i < targets.size(); i++) {
			BallState target = targets.get(i);
			double[][] mirrorCandidates = new double[][]{
					{railPosX + rebound * (railPosX - target.x()), target.z(), 0.0, railPosX},
					{railNegX + rebound * (railNegX - target.x()), target.z(), 0.0, railNegX},
					{target.x(), railPosZ + rebound * (railPosZ - target.z()), 1.0, railPosZ},
					{target.x(), railNegZ + rebound * (railNegZ - target.z()), 1.0, railNegZ}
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
				scored.add(new ScoredKick(pathLen,
						ShotInput.standard(Math.atan2(bz - cue.z(), bx - cue.x()), 0.65, 0.0, 0.0)));
			}
		}
		Collections.sort(scored, new Comparator<ScoredKick>() {
			@Override
			public int compare(ScoredKick a, ScoredKick b) {
				return Double.compare(a.pathLen, b.pathLen);
			}
		});
		List<ShotInput> out = new ArrayList<ShotInput>(scored.size());
		for (int i = 0; i < scored.size(); i++) {
			out.add(scored.get(i).shot);
		}
		return out;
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
