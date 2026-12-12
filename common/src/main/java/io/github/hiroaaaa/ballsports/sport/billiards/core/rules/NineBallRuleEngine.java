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
 * Pure-Java American 9-Ball rule engine:
 * diamond 1-9 rack, lowest-numbered ball first-contact enforcement,
 * legal 9-ball pot win (including Golden 9 / combos), and foul 9-ball respot + ball-in-hand.
 */
public final class NineBallRuleEngine {

	private final TableDimensions dims;
	private final List<BallState> balls;
	private PlayerSeat currentShooter;
	private MatchPhase phase;
	private PlayerSeat winner;
	private boolean breakBehindHeadStringOnly;

	public NineBallRuleEngine(TableDimensions dims) {
		this(dims, createInitialRack(dims), PlayerSeat.PLAYER_ONE, MatchPhase.BREAK_READY);
	}

	public NineBallRuleEngine(TableDimensions dims,
							  List<BallState> customBalls,
							  PlayerSeat shooter,
							  MatchPhase phase) {
		this.dims = dims;
		this.balls = new ArrayList<BallState>(customBalls.size());
		for (int i = 0; i < customBalls.size(); i++) {
			this.balls.add(customBalls.get(i).copy());
		}
		this.currentShooter = shooter != null ? shooter : PlayerSeat.PLAYER_ONE;
		this.phase = phase != null ? phase : MatchPhase.IN_PROGRESS;
		this.winner = null;
		this.breakBehindHeadStringOnly = (this.phase == MatchPhase.BREAK_READY);
	}

	/**
	 * Builds the 10-ball American 9-Ball diamond rack (1 at apex, 9 at center).
	 */
	public static List<BallState> createInitialRack(TableDimensions dims) {
		List<BallState> rack = new ArrayList<BallState>(10);
		rack.add(new BallState(BallId.CUE_BALL, dims.headStringX(), 0.0));

		double r = dims.ballRadius();
		double spacing = 2.0 * r + 0.0005;
		double rowDx = spacing * Math.sqrt(3.0) * 0.5;
		double apexX = dims.footSpotX();

		BallId[][] rows = new BallId[][]{
				{BallId.BALL_1},
				{BallId.BALL_2, BallId.BALL_3},
				{BallId.BALL_4, BallId.BALL_9, BallId.BALL_5},
				{BallId.BALL_6, BallId.BALL_7},
				{BallId.BALL_8}
		};

		for (int row = 0; row < rows.length; row++) {
			double x = apexX + row * rowDx;
			int cols = rows[row].length;
			double startZ = -0.5 * (cols - 1) * spacing;
			for (int col = 0; col < cols; col++) {
				double z = startZ + col * spacing;
				rack.add(new BallState(rows[row][col], x, z));
			}
		}
		return rack;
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
		this.currentShooter = this.currentShooter.opposite();
		this.phase = MatchPhase.BALL_IN_HAND;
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

	public BallId lowestRemainingBall() {
		BallId best = null;
		for (int i = 0; i < this.balls.size(); i++) {
			BallState b = this.balls.get(i);
			if (b.isPocketed() || !b.id().isObjectBall()) {
				continue;
			}
			if (best == null || b.id().number < best.number) {
				best = b.id();
			}
		}
		return best;
	}

	public List<BallState> legalTargetBalls() {
		BallId lowest = lowestRemainingBall();
		if (lowest == null) {
			return Collections.emptyList();
		}
		BallState b = findBall(lowest);
		if (b == null || b.isPocketed()) {
			return Collections.emptyList();
		}
		List<BallState> list = new ArrayList<BallState>(1);
		list.add(b);
		return list;
	}

	public boolean placeCueBall(double x, double z) {
		if (this.phase != MatchPhase.BALL_IN_HAND && this.phase != MatchPhase.BREAK_READY) {
			return false;
		}
		boolean behind = (this.phase == MatchPhase.BREAK_READY) && this.breakBehindHeadStringOnly;
		if (!EightBallRuleEngine.isValidCueBallPlacement(this.dims, this.balls, x, z, behind)) {
			return false;
		}
		BallState cue = findBall(BallId.CUE_BALL);
		if (cue == null) {
			return false;
		}
		cue.placeOnTable(x, z);
		if (this.phase == MatchPhase.BALL_IN_HAND) {
			this.phase = MatchPhase.IN_PROGRESS;
			this.breakBehindHeadStringOnly = false;
		}
		return true;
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
		BallId lowestBefore = lowestRemainingBall();
		BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(this.balls, this.dims, input);
		return evaluateShotTrace(trace, lowestBefore);
	}

	public ShotOutcome evaluateShotTrace(BilliardsPhysics.ShotTrace trace, BallId lowestBeforeShot) {
		List<BallId> pocketed = trace.pocketedOrder();
		boolean cueScratched = pocketed.contains(BallId.CUE_BALL);
		boolean ninePocketed = pocketed.contains(BallId.BALL_9);

		List<BallId> pocketedObjects = new ArrayList<BallId>();
		for (int i = 0; i < pocketed.size(); i++) {
			BallId id = pocketed.get(i);
			if (!id.isCueBall()) {
				pocketedObjects.add(id);
			}
		}

		BallId expectedTarget = lowestBeforeShot != null ? lowestBeforeShot : lowestRemainingBall();
		boolean isBreak = (this.phase == MatchPhase.BREAK_READY);
		this.breakBehindHeadStringOnly = false;

		FoulType foul = trace.offTable().isEmpty()
				? detectFoul(trace, expectedTarget, cueScratched, !pocketedObjects.isEmpty(), isBreak)
				: FoulType.BALL_OFF_TABLE;
		if (foul != FoulType.NONE) {
			if (ninePocketed || trace.offTable().contains(BallId.BALL_9)) {
				respotNineBall();
			}
			this.currentShooter = this.currentShooter.opposite();
			this.phase = MatchPhase.BALL_IN_HAND;
			return new ShotOutcome(true, foul, false, true, false,
					this.currentShooter, this.phase, null, pocketed);
		}

		if (ninePocketed) {
			this.winner = this.currentShooter;
			this.phase = MatchPhase.FINISHED;
			return new ShotOutcome(false, FoulType.NONE, false, false, false,
					this.currentShooter, this.phase, this.winner, pocketed);
		}

		this.phase = MatchPhase.IN_PROGRESS;
		boolean keepTurn = !pocketedObjects.isEmpty();
		if (!keepTurn) {
			this.currentShooter = this.currentShooter.opposite();
		}
		return new ShotOutcome(false, FoulType.NONE, keepTurn, false, false,
				this.currentShooter, this.phase, null, pocketed);
	}

	private FoulType detectFoul(BilliardsPhysics.ShotTrace trace,
								BallId lowestTarget,
								boolean cueScratched,
								boolean anyObjectPocketed,
								boolean isBreak) {
		if (cueScratched) {
			return FoulType.SCRATCH_CUE_BALL;
		}
		BallId firstHit = trace.firstHitBall();
		if (firstHit == null) {
			return FoulType.NO_BALL_HIT;
		}
		if (lowestTarget != null && firstHit != lowestTarget) {
			return FoulType.WRONG_FIRST_CONTACT;
		}
		if (isBreak) {
			if (!anyObjectPocketed && trace.objectBallsHitRail().size() < 4) {
				return FoulType.ILLEGAL_BREAK;
			}
			return FoulType.NONE;
		}
		if (!trace.anyRailAfterFirstContact() && !anyObjectPocketed) {
			return FoulType.NO_RAIL_OR_POCKET;
		}
		return FoulType.NONE;
	}

	private void respotNineBall() {
		BallState nine = findBall(BallId.BALL_9);
		if (nine == null) {
			return;
		}
		double step = this.dims.ballRadius() * 2.05;
		for (int k = 0; k < 20; k++) {
			double cx = this.dims.footSpotX() + k * step;
			if (cx > this.dims.halfLength() - this.dims.ballRadius()) {
				break;
			}
			if (isSpotClear(cx, 0.0, BallId.BALL_9)) {
				nine.placeOnTable(cx, 0.0);
				return;
			}
		}
		nine.placeOnTable(this.dims.footSpotX(), 0.0);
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
