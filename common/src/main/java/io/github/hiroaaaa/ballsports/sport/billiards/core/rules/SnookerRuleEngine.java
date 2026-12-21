package io.github.hiroaaaa.ballsports.sport.billiards.core.rules;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.FoulType;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.ShotOutcome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java Snooker rule engine (22 balls: cue, 15 reds, 6 colors Yellow..Black):
 * enforces baulk D placement, alternating red->color scoring with color respot while reds remain,
 * ordered Yellow->Black clearance, and 4..7 point foul penalties.
 */
public final class SnookerRuleEngine {

	public enum SnookerTargetPhase {
		RED,
		ANY_COLOR,
		COLOR_CLEARANCE
	}

	private final TableDimensions dims;
	private final List<BallState> balls;
	private PlayerSeat currentShooter;
	private MatchPhase phase;
	private PlayerSeat winner;
	private SnookerTargetPhase targetPhase;
	private int clearanceColorIndex;
	private int scoreTeamA;
	private int scoreTeamB;
	private int lastPointsScored;
	private int lastFoulPenalty;
	private final List<BallId> lastRespottedBalls = new ArrayList<BallId>();

	public SnookerRuleEngine(TableDimensions dims) {
		this(dims, createInitialRack(dims), PlayerSeat.PLAYER_ONE,
				MatchPhase.BREAK_READY, SnookerTargetPhase.RED, 0, 0, 0);
	}

	public SnookerRuleEngine(TableDimensions dims,
							 List<BallState> customBalls,
							 PlayerSeat shooter,
							 MatchPhase phase,
							 SnookerTargetPhase targetPhase,
							 int clearanceColorIndex,
							 int scoreTeamA,
							 int scoreTeamB) {
		this.dims = dims;
		this.balls = new ArrayList<BallState>(customBalls.size());
		for (int i = 0; i < customBalls.size(); i++) {
			this.balls.add(customBalls.get(i).copy());
		}
		this.currentShooter = shooter != null ? shooter : PlayerSeat.PLAYER_ONE;
		this.phase = phase != null ? phase : MatchPhase.IN_PROGRESS;
		this.targetPhase = targetPhase != null ? targetPhase : SnookerTargetPhase.RED;
		this.clearanceColorIndex = Math.max(0, Math.min(BallId.SNOOKER_COLOR_ORDER.length, clearanceColorIndex));
		this.scoreTeamA = Math.max(0, scoreTeamA);
		this.scoreTeamB = Math.max(0, scoreTeamB);
	}

	/**
	 * Builds the 22-ball Snooker starting layout: cue ball in D, 15 reds behind pink, 6 colors on spots.
	 */
	public static List<BallState> createInitialRack(TableDimensions dims) {
		List<BallState> rack = new ArrayList<BallState>(BallId.TOTAL_COUNT);
		double cueX = dims.headStringX() - dims.snookerDRadius() * 0.45;
		double cueZ = dims.snookerDRadius() * 0.50;
		rack.add(new BallState(BallId.CUE_BALL, cueX, cueZ));

		double r = dims.ballRadius();
		double spacing = 2.0 * r + 0.0005;
		double rowDx = spacing * Math.sqrt(3.0) * 0.5;
		double apexX = dims.snookerRedApexX();

		int redNum = 1;
		for (int row = 0; row < 5; row++) {
			double x = apexX + row * rowDx;
			double startZ = -0.5 * row * spacing;
			for (int col = 0; col <= row; col++) {
				double z = startZ + col * spacing;
				rack.add(new BallState(BallId.byNumber(redNum++), x, z));
			}
		}

		for (int i = 0; i < BallId.SNOOKER_COLOR_ORDER.length; i++) {
			BallId color = BallId.SNOOKER_COLOR_ORDER[i];
			double[] spot = dims.snookerSpot(color);
			rack.add(new BallState(color, spot[0], spot[1]));
		}
		return rack;
	}

	public static boolean isValidSnookerDPlacement(TableDimensions dims,
													 List<BallState> balls,
													 double x,
													 double z) {
		return dims.isInsideSnookerD(x, z)
				&& EightBallRuleEngine.isValidCueBallPlacement(dims, balls, x, z, false);
	}

	public TableDimensions dimensions() {
		return this.dims;
	}

	public List<BallState> balls() {
		return this.balls;
	}

	public BallState findBall(BallId id) {
		for (int i = 0; i < this.balls.size(); i++) {
			BallState b = this.balls.get(i);
			if (b.id() == id) {
				return b;
			}
		}
		return null;
	}

	void expireTurn() {
		BallId ballOn = this.targetPhase == SnookerTargetPhase.COLOR_CLEARANCE ? currentClearanceColor() : null;
		this.lastPointsScored = 0;
		this.lastFoulPenalty = ballOn == null ? 4 : Math.max(4, ballOn.snookerPoints());
		switchTurnPostMiss();
		this.phase = MatchPhase.BALL_IN_HAND;
		addScore(this.currentShooter, this.lastFoulPenalty);
	}

	public PlayerSeat currentShooter() {
		return this.currentShooter;
	}

	public MatchPhase phase() {
		return this.phase;
	}

	public PlayerSeat winner() {
		return this.winner;
	}

	public void restoreWinner(PlayerSeat winnerSeat) {
		this.winner = winnerSeat;
	}

	public SnookerTargetPhase targetPhase() {
		return this.targetPhase;
	}

	public int clearanceColorIndex() {
		return this.clearanceColorIndex;
	}

	public int scoreTeamA() {
		return this.scoreTeamA;
	}

	public int scoreTeamB() {
		return this.scoreTeamB;
	}

	public int lastPointsScored() {
		return this.lastPointsScored;
	}

	public int lastFoulPenalty() {
		return this.lastFoulPenalty;
	}

	public List<BallId> lastRespottedBalls() {
		return Collections.unmodifiableList(this.lastRespottedBalls);
	}

	public int redsRemaining() {
		int count = 0;
		for (int i = 0; i < this.balls.size(); i++) {
			BallState b = this.balls.get(i);
			if (!b.isPocketed() && b.id().isSnookerRed()) {
				count++;
			}
		}
		return count;
	}

	public BallId currentClearanceColor() {
		if (this.clearanceColorIndex < 0 || this.clearanceColorIndex >= BallId.SNOOKER_COLOR_ORDER.length) {
			return null;
		}
		return BallId.SNOOKER_COLOR_ORDER[this.clearanceColorIndex];
	}

	public List<BallState> legalTargetBalls() {
		List<BallState> targets = new ArrayList<BallState>();
		if (this.targetPhase == SnookerTargetPhase.RED) {
			for (int i = 0; i < this.balls.size(); i++) {
				BallState b = this.balls.get(i);
				if (!b.isPocketed() && b.id().isSnookerRed()) {
					targets.add(b);
				}
			}
			if (!targets.isEmpty()) {
				return targets;
			}
			this.targetPhase = SnookerTargetPhase.COLOR_CLEARANCE;
		}
		if (this.targetPhase == SnookerTargetPhase.ANY_COLOR) {
			for (int i = 0; i < this.balls.size(); i++) {
				BallState b = this.balls.get(i);
				if (!b.isPocketed() && b.id().isSnookerColor()) {
					targets.add(b);
				}
			}
			return targets;
		}
		syncClearanceIndexToRemaining();
		BallId targetId = currentClearanceColor();
		if (targetId != null) {
			BallState colorBall = findBall(targetId);
			if (colorBall != null && !colorBall.isPocketed()) {
				targets.add(colorBall);
			}
		}
		return targets;
	}

	public boolean placeCueBall(double x, double z) {
		if (this.phase != MatchPhase.BALL_IN_HAND && this.phase != MatchPhase.BREAK_READY) {
			return false;
		}
		if (!isValidSnookerDPlacement(this.dims, this.balls, x, z)) {
			return false;
		}
		BallState cue = findBall(BallId.CUE_BALL);
		if (cue == null) {
			return false;
		}
		cue.placeOnTable(x, z);
		if (this.phase == MatchPhase.BALL_IN_HAND) {
			this.phase = MatchPhase.IN_PROGRESS;
		}
		return true;
	}

	public int maxPointsRemaining(SnookerTargetPhase effPhase, int effClearance) {
		SnookerTargetPhase phase = effPhase != null ? effPhase : this.targetPhase;
		int reds = redsRemaining();
		if (phase == SnookerTargetPhase.RED) {
			return reds * 8 + 27;
		}
		if (phase == SnookerTargetPhase.ANY_COLOR) {
			return 7 + reds * 8 + 27;
		}
		int idx = Math.max(0, Math.min(BallId.SNOOKER_COLOR_ORDER.length - 1, effClearance));
		int sum = 0;
		for (int i = idx; i < BallId.SNOOKER_COLOR_ORDER.length; i++) {
			BallState b = findBall(BallId.SNOOKER_COLOR_ORDER[i]);
			if (b != null && !b.isPocketed()) {
				sum += b.id().snookerPoints();
			}
		}
		return sum;
	}

	public static boolean isMissEligible(BallId firstHit,
										 SnookerTargetPhase effPhase,
										 int effClearance,
										 int preScoreA,
										 int preScoreB,
										 int postScoreA,
										 int postScoreB,
										 int preMaxPoints,
										 int postMaxPoints,
										 int consecutiveMisses,
										 int maxConsecutiveMisses) {
		if (consecutiveMisses >= maxConsecutiveMisses) {
			return false;
		}
		// Standard WPBSA exclusion: no Miss call when snookers are required before or after the foul.
		if (Math.abs(preScoreA - preScoreB) > preMaxPoints || Math.abs(postScoreA - postScoreB) > postMaxPoints) {
			return false;
		}
		if (firstHit == null) {
			return true;
		}
		if (effPhase == SnookerTargetPhase.RED) {
			return !firstHit.isSnookerRed();
		}
		if (effPhase == SnookerTargetPhase.ANY_COLOR) {
			return !firstHit.isSnookerColor();
		}
		int idx = Math.max(0, Math.min(BallId.SNOOKER_COLOR_ORDER.length - 1, effClearance));
		return firstHit != BallId.SNOOKER_COLOR_ORDER[idx];
	}

	public void restoreStateFromSnapshot(List<BallState> savedBalls,
										 MatchPhase restoredPhase,
										 SnookerTargetPhase restoredTargetPhase,
										 int restoredClearanceIdx,
										 PlayerSeat restoredShooter) {
		this.balls.clear();
		for (int i = 0; i < savedBalls.size(); i++) {
			this.balls.add(savedBalls.get(i).copy());
		}
		this.phase = restoredPhase != null ? restoredPhase : MatchPhase.IN_PROGRESS;
		this.targetPhase = restoredTargetPhase != null ? restoredTargetPhase : SnookerTargetPhase.RED;
		this.clearanceColorIndex = Math.max(0, Math.min(BallId.SNOOKER_COLOR_ORDER.length - 1, restoredClearanceIdx));
		this.currentShooter = restoredShooter != null ? restoredShooter : PlayerSeat.PLAYER_ONE;
		this.winner = null;
		this.lastPointsScored = 0;
		this.lastRespottedBalls.clear();
	}

	public ShotOutcome playShot(ShotInput input) {
		if (this.phase == MatchPhase.FINISHED) {
			return new ShotOutcome(false, FoulType.NONE, false, false, false,
					this.currentShooter, this.phase, this.winner, Collections.<BallId>emptyList());
		}
		if (this.phase == MatchPhase.BALL_IN_HAND) {
			return new ShotOutcome(true, FoulType.SCRATCH_CUE_BALL, false, true, false,
					this.currentShooter, this.phase, this.winner, Collections.<BallId>emptyList());
		}
		SnookerTargetPhase phaseBefore = this.targetPhase;
		int clearanceBefore = this.clearanceColorIndex;
		BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(this.balls, this.dims, input);
		return evaluateShotTrace(trace, phaseBefore, clearanceBefore);
	}

	public ShotOutcome evaluateShotTrace(BilliardsPhysics.ShotTrace trace,
										 SnookerTargetPhase phaseBefore,
										 int clearanceIdxBefore) {
		this.lastPointsScored = 0;
		this.lastFoulPenalty = 0;
		this.lastRespottedBalls.clear();

		SnookerTargetPhase effPhase = phaseBefore != null ? phaseBefore : this.targetPhase;
		int effClearance = Math.max(0, Math.min(BallId.SNOOKER_COLOR_ORDER.length - 1, clearanceIdxBefore));
		List<BallId> pocketed = trace.pocketedOrder();
		boolean cueScratched = pocketed.contains(BallId.CUE_BALL) || trace.offTable().contains(BallId.CUE_BALL);

		List<BallId> pocketedReds = new ArrayList<BallId>();
		List<BallId> pocketedColors = new ArrayList<BallId>();
		for (int i = 0; i < pocketed.size(); i++) {
			BallId id = pocketed.get(i);
			if (id.isSnookerRed()) {
				pocketedReds.add(id);
			} else if (id.isSnookerColor()) {
				pocketedColors.add(id);
			}
		}

		BallId firstHit = trace.firstHitBall();
		for (BallId id : trace.offTable()) {
			if (id.isSnookerColor()) {
				pocketedColors.add(id);
			}
		}
		FoulType foul = trace.offTable().isEmpty()
				? detectFoul(effPhase, effClearance, firstHit, cueScratched, pocketedReds, pocketedColors)
				: FoulType.BALL_OFF_TABLE;
		if (foul != FoulType.NONE) {
			int penalty = computeFoulPenalty(effPhase, effClearance, firstHit, pocketedReds, pocketedColors);
			addScore(this.currentShooter.opposite(), penalty);
			this.lastFoulPenalty = penalty;
			respotColorsList(pocketedColors);

			this.currentShooter = this.currentShooter.opposite();
			if (redsRemaining() > 0) {
				this.targetPhase = SnookerTargetPhase.RED;
			} else {
				syncClearanceIndexToRemaining();
				this.targetPhase = SnookerTargetPhase.COLOR_CLEARANCE;
			}
			this.phase = cueScratched ? MatchPhase.BALL_IN_HAND : MatchPhase.IN_PROGRESS;
			return new ShotOutcome(true, foul, false, cueScratched, false,
					this.currentShooter, this.phase, null, pocketed);
		}

		if (effPhase == SnookerTargetPhase.RED) {
			if (!pocketedReds.isEmpty()) {
				int pts = pocketedReds.size();
				addScore(this.currentShooter, pts);
				this.lastPointsScored = pts;
				this.targetPhase = SnookerTargetPhase.ANY_COLOR;
				this.phase = MatchPhase.IN_PROGRESS;
				return new ShotOutcome(false, FoulType.NONE, true, false, false,
						this.currentShooter, this.phase, null, pocketed);
			}
			switchTurnPostMiss();
			return new ShotOutcome(false, FoulType.NONE, false, false, false,
					this.currentShooter, this.phase, null, pocketed);
		}

		if (effPhase == SnookerTargetPhase.ANY_COLOR) {
			if (pocketedColors.size() == 1) {
				BallId potted = pocketedColors.get(0);
				int pts = potted.snookerPoints();
				addScore(this.currentShooter, pts);
				this.lastPointsScored = pts;
				respotColor(potted);
				this.lastRespottedBalls.add(potted);
				if (redsRemaining() > 0) {
					this.targetPhase = SnookerTargetPhase.RED;
				} else {
					syncClearanceIndexToRemaining();
					this.targetPhase = SnookerTargetPhase.COLOR_CLEARANCE;
				}
				this.phase = MatchPhase.IN_PROGRESS;
				return new ShotOutcome(false, FoulType.NONE, true, false, false,
						this.currentShooter, this.phase, null, pocketed);
			}
			switchTurnPostMiss();
			return new ShotOutcome(false, FoulType.NONE, false, false, false,
					this.currentShooter, this.phase, null, pocketed);
		}

		// COLOR_CLEARANCE
		BallId targetColor = BallId.SNOOKER_COLOR_ORDER[effClearance];
		if (pocketedColors.size() == 1 && pocketedColors.get(0) == targetColor) {
			int pts = targetColor.snookerPoints();
			addScore(this.currentShooter, pts);
			this.lastPointsScored = pts;
			this.clearanceColorIndex = effClearance + 1;
			syncClearanceIndexToRemaining();
			if (this.clearanceColorIndex >= BallId.SNOOKER_COLOR_ORDER.length) {
				if (this.scoreTeamA == this.scoreTeamB) {
					respotColor(BallId.SNOOKER_BLACK);
					this.lastRespottedBalls.add(BallId.SNOOKER_BLACK);
					this.clearanceColorIndex = BallId.SNOOKER_COLOR_ORDER.length - 1;
					this.targetPhase = SnookerTargetPhase.COLOR_CLEARANCE;
					this.currentShooter = this.currentShooter.opposite();
					this.phase = MatchPhase.BALL_IN_HAND;
					return new ShotOutcome(false, FoulType.NONE, false, true, false,
							this.currentShooter, this.phase, null, pocketed);
				}
				this.winner = this.scoreTeamA > this.scoreTeamB ? PlayerSeat.PLAYER_ONE : PlayerSeat.PLAYER_TWO;
				this.phase = MatchPhase.FINISHED;
				return new ShotOutcome(false, FoulType.NONE, false, false, false,
						this.currentShooter, this.phase, this.winner, pocketed);
			}
			this.targetPhase = SnookerTargetPhase.COLOR_CLEARANCE;
			this.phase = MatchPhase.IN_PROGRESS;
			return new ShotOutcome(false, FoulType.NONE, true, false, false,
					this.currentShooter, this.phase, null, pocketed);
		}

		switchTurnPostMiss();
		return new ShotOutcome(false, FoulType.NONE, false, false, false,
				this.currentShooter, this.phase, null, pocketed);
	}

	private void switchTurnPostMiss() {
		this.currentShooter = this.currentShooter.opposite();
		if (redsRemaining() > 0) {
			this.targetPhase = SnookerTargetPhase.RED;
		} else {
			syncClearanceIndexToRemaining();
			this.targetPhase = SnookerTargetPhase.COLOR_CLEARANCE;
		}
		this.phase = MatchPhase.IN_PROGRESS;
	}

	private FoulType detectFoul(SnookerTargetPhase effPhase,
								int effClearance,
								BallId firstHit,
								boolean cueScratched,
								List<BallId> pocketedReds,
								List<BallId> pocketedColors) {
		if (cueScratched) {
			return FoulType.SCRATCH_CUE_BALL;
		}
		if (firstHit == null) {
			return FoulType.NO_BALL_HIT;
		}
		if (effPhase == SnookerTargetPhase.RED) {
			if (!firstHit.isSnookerRed() || !pocketedColors.isEmpty()) {
				return FoulType.WRONG_FIRST_CONTACT;
			}
			return FoulType.NONE;
		}
		if (effPhase == SnookerTargetPhase.ANY_COLOR) {
			if (!firstHit.isSnookerColor() || !pocketedReds.isEmpty() || pocketedColors.size() > 1) {
				return FoulType.WRONG_FIRST_CONTACT;
			}
			if (pocketedColors.size() == 1 && pocketedColors.get(0) != firstHit) {
				return FoulType.WRONG_FIRST_CONTACT;
			}
			return FoulType.NONE;
		}
		BallId target = BallId.SNOOKER_COLOR_ORDER[effClearance];
		if (firstHit != target || !pocketedReds.isEmpty() || pocketedColors.size() > 1) {
			return FoulType.WRONG_FIRST_CONTACT;
		}
		if (pocketedColors.size() == 1 && pocketedColors.get(0) != target) {
			return FoulType.WRONG_FIRST_CONTACT;
		}
		return FoulType.NONE;
	}

	private int computeFoulPenalty(SnookerTargetPhase effPhase,
								   int effClearance,
								   BallId firstHit,
								   List<BallId> pocketedReds,
								   List<BallId> pocketedColors) {
		int penalty = 4;
		if (effPhase == SnookerTargetPhase.COLOR_CLEARANCE) {
			penalty = Math.max(penalty, BallId.SNOOKER_COLOR_ORDER[effClearance].snookerPoints());
		}
		if (firstHit != null) {
			penalty = Math.max(penalty, firstHit.snookerPoints());
		}
		for (int i = 0; i < pocketedReds.size(); i++) {
			penalty = Math.max(penalty, pocketedReds.get(i).snookerPoints());
		}
		for (int i = 0; i < pocketedColors.size(); i++) {
			penalty = Math.max(penalty, pocketedColors.get(i).snookerPoints());
		}
		return Math.max(4, Math.min(7, penalty));
	}

	private void addScore(PlayerSeat team, int points) {
		if (points <= 0) {
			return;
		}
		if (team == PlayerSeat.PLAYER_TWO) {
			this.scoreTeamB += points;
		} else {
			this.scoreTeamA += points;
		}
	}

	private void syncClearanceIndexToRemaining() {
		while (this.clearanceColorIndex < BallId.SNOOKER_COLOR_ORDER.length) {
			BallState b = findBall(BallId.SNOOKER_COLOR_ORDER[this.clearanceColorIndex]);
			if (b != null && !b.isPocketed()) {
				break;
			}
			this.clearanceColorIndex++;
		}
	}

	private void respotColorsList(List<BallId> colors) {
		for (int i = 0; i < colors.size(); i++) {
			BallId c = colors.get(i);
			respotColor(c);
			this.lastRespottedBalls.add(c);
		}
	}

	private void respotColor(BallId colorId) {
		BallState ball = findBall(colorId);
		if (ball == null) {
			return;
		}
		double[] ownSpot = this.dims.snookerSpot(colorId);
		if (isSpotClear(ownSpot[0], ownSpot[1], colorId)) {
			ball.placeOnTable(ownSpot[0], ownSpot[1]);
			return;
		}
		for (int i = BallId.SNOOKER_COLOR_ORDER.length - 1; i >= 0; i--) {
			double[] altSpot = this.dims.snookerSpot(BallId.SNOOKER_COLOR_ORDER[i]);
			if (isSpotClear(altSpot[0], altSpot[1], colorId)) {
				ball.placeOnTable(altSpot[0], altSpot[1]);
				return;
			}
		}
		double step = this.dims.ballRadius() * 2.05;
		for (int k = 1; k < 24; k++) {
			double cx = ownSpot[0] + k * step;
			if (cx <= this.dims.halfLength() - this.dims.ballRadius() && isSpotClear(cx, ownSpot[1], colorId)) {
				ball.placeOnTable(cx, ownSpot[1]);
				return;
			}
			double bx = ownSpot[0] - k * step;
			if (bx >= -this.dims.halfLength() + this.dims.ballRadius() && isSpotClear(bx, ownSpot[1], colorId)) {
				ball.placeOnTable(bx, ownSpot[1]);
				return;
			}
		}
		ball.placeOnTable(ownSpot[0], ownSpot[1]);
	}

	private boolean isSpotClear(double x, double z, BallId ignoreId) {
		double minDist = this.dims.ballRadius() * 2.0 + 1.0e-4;
		for (int i = 0; i < this.balls.size(); i++) {
			BallState b = this.balls.get(i);
			if (b.isPocketed() || b.id() == ignoreId) {
				continue;
			}
			if (Math.hypot(b.x() - x, b.z() - z) < minDist) {
				return false;
			}
		}
		return true;
	}
}
