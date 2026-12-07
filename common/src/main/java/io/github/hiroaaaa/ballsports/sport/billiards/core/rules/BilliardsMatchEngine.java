package io.github.hiroaaaa.ballsports.sport.billiards.core.rules;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.BallGroup;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.ShotOutcome;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.SnookerRuleEngine.SnookerTargetPhase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Unified match facade coordinating game mode (8-Ball / 9-Ball / Snooker),
 * table dimensions, sub-engine rule execution, and 1v1 / 2v2 seat rotation.
 */
public final class BilliardsMatchEngine {

	public static final class PreShotSnapshot {
		final boolean wasOnEightBefore;
		final BallId nineLowestBefore;
		final SnookerTargetPhase snookerPhaseBefore;
		final int snookerClearanceBefore;
		final PlayerSeat shooterTeamBefore;

		PreShotSnapshot(boolean wasOnEightBefore,
						BallId nineLowestBefore,
						SnookerTargetPhase snookerPhaseBefore,
						int snookerClearanceBefore,
						PlayerSeat shooterTeamBefore) {
			this.wasOnEightBefore = wasOnEightBefore;
			this.nineLowestBefore = nineLowestBefore;
			this.snookerPhaseBefore = snookerPhaseBefore;
			this.snookerClearanceBefore = snookerClearanceBefore;
			this.shooterTeamBefore = shooterTeamBefore;
		}
	}

	private final BilliardsGameMode mode;
	private final TableDimensions dims;
	private final DoublesTurnTracker turnTracker;
	private final EightBallRuleEngine eightBall;
	private final NineBallRuleEngine nineBall;
	private final SnookerRuleEngine snooker;

	public BilliardsMatchEngine(BilliardsGameMode mode,
								BilliardsMatchFormat format,
								TableDimensions dims) {
		this.mode = mode != null ? mode : BilliardsGameMode.EIGHT_BALL;
		this.dims = dims != null ? dims : (this.mode == BilliardsGameMode.SNOOKER
				? TableDimensions.snooker()
				: TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
		this.turnTracker = new DoublesTurnTracker(format);
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			this.eightBall = null;
			this.nineBall = new NineBallRuleEngine(this.dims);
			this.snooker = null;
		} else if (this.mode == BilliardsGameMode.SNOOKER) {
			this.eightBall = null;
			this.nineBall = null;
			this.snooker = new SnookerRuleEngine(this.dims);
		} else {
			this.eightBall = new EightBallRuleEngine(this.dims);
			this.nineBall = null;
			this.snooker = null;
		}
	}

	public BilliardsMatchEngine(BilliardsGameMode mode,
								BilliardsMatchFormat format,
								TableDimensions dims,
								List<BallState> loadedBalls,
								PlayerSeat shooter,
								BallGroup p1Group,
								BallGroup p2Group,
								MatchPhase phase,
								PlayerSeat winner,
								int teamASub,
								int teamBSub,
								SnookerTargetPhase snookerPhase,
								int snookerClearanceIdx,
								int scoreA,
								int scoreB) {
		this.mode = mode != null ? mode : BilliardsGameMode.EIGHT_BALL;
		this.dims = dims != null ? dims : (this.mode == BilliardsGameMode.SNOOKER
				? TableDimensions.snooker()
				: TableDimensions.STANDARD_CHINESE_EIGHT_BALL);
		this.turnTracker = new DoublesTurnTracker(format);
		this.turnTracker.restoreSubIndices(teamASub, teamBSub);
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			this.eightBall = null;
			this.nineBall = new NineBallRuleEngine(this.dims, loadedBalls, shooter, phase);
			this.nineBall.restoreWinner(winner);
			this.snooker = null;
		} else if (this.mode == BilliardsGameMode.SNOOKER) {
			this.eightBall = null;
			this.nineBall = null;
			this.snooker = new SnookerRuleEngine(
					this.dims, loadedBalls, shooter, phase, snookerPhase, snookerClearanceIdx, scoreA, scoreB);
			this.snooker.restoreWinner(winner);
		} else {
			this.eightBall = new EightBallRuleEngine(this.dims, loadedBalls, shooter, p1Group, p2Group, phase);
			this.eightBall.restoreWinner(winner);
			this.nineBall = null;
			this.snooker = null;
		}
	}

	public BilliardsGameMode mode() {
		return this.mode;
	}

	public BilliardsMatchFormat format() {
		return this.turnTracker.format();
	}

	public void setFormat(BilliardsMatchFormat format) {
		this.turnTracker.setFormat(format);
	}

	public DoublesTurnTracker turnTracker() {
		return this.turnTracker;
	}

	public TableDimensions dimensions() {
		return this.dims;
	}

	public List<BallState> balls() {
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return this.nineBall.balls();
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			return this.snooker.balls();
		}
		return this.eightBall.balls();
	}

	public BallState findBall(BallId id) {
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return this.nineBall.findBall(id);
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			return this.snooker.findBall(id);
		}
		return this.eightBall.findBall(id);
	}

	public PlayerSeat currentTeam() {
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return this.nineBall.currentShooter();
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			return this.snooker.currentShooter();
		}
		return this.eightBall.currentShooter();
	}

	public int currentSeatIndex() {
		return this.turnTracker.activeSeatIndex(currentTeam());
	}

	public MatchPhase phase() {
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return this.nineBall.phase();
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			return this.snooker.phase();
		}
		return this.eightBall.phase();
	}

	public PlayerSeat winner() {
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return this.nineBall.winner();
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			return this.snooker.winner();
		}
		return this.eightBall.winner();
	}

	public BallGroup eightBallGroupOf(PlayerSeat seat) {
		return this.eightBall != null ? this.eightBall.groupOf(seat) : BallGroup.OPEN;
	}

	public boolean isFreeBallInD() {
		return this.mode == BilliardsGameMode.SNOOKER && this.phase() == MatchPhase.BALL_IN_HAND;
	}

	public int teamAScore() {
		return this.snooker != null ? this.snooker.scoreTeamA() : 0;
	}

	public int teamBScore() {
		return this.snooker != null ? this.snooker.scoreTeamB() : 0;
	}

	public SnookerTargetPhase snookerTargetPhase() {
		return this.snooker != null ? this.snooker.targetPhase() : SnookerTargetPhase.RED;
	}

	public int snookerClearanceIndex() {
		return this.snooker != null ? this.snooker.clearanceColorIndex() : 0;
	}

	public BallId snookerClearanceColor() {
		return this.snooker != null ? this.snooker.currentClearanceColor() : null;
	}

	public int lastSnookerPointsScored() {
		return this.snooker != null ? this.snooker.lastPointsScored() : 0;
	}

	public int lastSnookerFoulPenalty() {
		return this.snooker != null ? this.snooker.lastFoulPenalty() : 0;
	}

	public List<BallId> lastRespottedBalls() {
		if (this.snooker != null) {
			return this.snooker.lastRespottedBalls();
		}
		return Collections.emptyList();
	}

	public BallId nineBallLowestTarget() {
		return this.nineBall != null ? this.nineBall.lowestRemainingBall() : null;
	}

	public List<BallState> legalTargetBalls() {
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return this.nineBall.legalTargetBalls();
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			return this.snooker.legalTargetBalls();
		}
		BallGroup group = this.eightBall.groupOf(this.eightBall.currentShooter());
		List<BallState> list = new ArrayList<BallState>();
		BallState eight = null;
		List<BallState> all = this.eightBall.balls();
		for (int i = 0; i < all.size(); i++) {
			BallState b = all.get(i);
			if (b.isPocketed() || b.id().isCueBall()) {
				continue;
			}
			if (b.id().isEightBall()) {
				eight = b;
				continue;
			}
			if (group.matches(b.id())) {
				list.add(b);
			}
		}
		if (list.isEmpty() && group != BallGroup.OPEN && eight != null) {
			list.add(eight);
		}
		return list;
	}

	public boolean placeCueBall(double x, double z) {
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return this.nineBall.placeCueBall(x, z);
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			return this.snooker.placeCueBall(x, z);
		}
		return this.eightBall.placeCueBall(x, z);
	}

	public PreShotSnapshot prepareBeforeShot() {
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return new PreShotSnapshot(false, this.nineBall.lowestRemainingBall(),
					SnookerTargetPhase.RED, 0, this.nineBall.currentShooter());
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			return new PreShotSnapshot(false, null,
					this.snooker.targetPhase(), this.snooker.clearanceColorIndex(), this.snooker.currentShooter());
		}
		BallGroup g = this.eightBall.groupOf(this.eightBall.currentShooter());
		boolean onEight = (this.eightBall.phase() == MatchPhase.IN_PROGRESS)
				&& g != BallGroup.OPEN
				&& this.eightBall.remainingGroupBalls(g) == 0;
		return new PreShotSnapshot(onEight, null, SnookerTargetPhase.RED, 0, this.eightBall.currentShooter());
	}

	public ShotOutcome evaluateShotTrace(BilliardsPhysics.ShotTrace trace, PreShotSnapshot snap) {
		ShotOutcome outcome;
		PlayerSeat prevTeam = snap != null ? snap.shooterTeamBefore : currentTeam();
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			outcome = this.nineBall.evaluateShotTrace(trace, snap != null ? snap.nineLowestBefore : null);
		} else if (this.mode == BilliardsGameMode.SNOOKER) {
			outcome = this.snooker.evaluateShotTrace(
					trace,
					snap != null ? snap.snookerPhaseBefore : SnookerTargetPhase.RED,
					snap != null ? snap.snookerClearanceBefore : 0);
		} else {
			outcome = this.eightBall.evaluateShotTrace(trace, snap != null && snap.wasOnEightBefore);
		}
		this.turnTracker.onTurnResolved(prevTeam, outcome.nextShooter(), outcome.turnContinues());
		return outcome;
	}

	public ShotOutcome playShot(ShotInput input) {
		PreShotSnapshot snap = prepareBeforeShot();
		BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(balls(), this.dims, input);
		return evaluateShotTrace(trace, snap);
	}

	public EightBallRuleEngine asEightBallOrNull() {
		return this.eightBall;
	}
}
