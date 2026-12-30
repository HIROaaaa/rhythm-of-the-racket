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

	public static final int MAX_CONSECUTIVE_MISSES = 3;

	public static final class SnookerMissSnapshot {
		final List<BallState> balls;
		final MatchPhase phaseBefore;
		final SnookerTargetPhase targetPhaseBefore;
		final int clearanceIdxBefore;
		final PlayerSeat shooterTeamBefore;
		final int teamASubBefore;
		final int teamBSubBefore;
		final boolean cueRepositionOpenBefore;
		final int penaltyAwarded;

		public SnookerMissSnapshot(List<BallState> balls,
								   MatchPhase phaseBefore,
								   SnookerTargetPhase targetPhaseBefore,
								   int clearanceIdxBefore,
								   PlayerSeat shooterTeamBefore,
								   int teamASubBefore,
								   int teamBSubBefore,
								   boolean cueRepositionOpenBefore,
								   int penaltyAwarded) {
			List<BallState> copies = new ArrayList<BallState>(balls.size());
			for (int i = 0; i < balls.size(); i++) {
				copies.add(balls.get(i).copy());
			}
			this.balls = Collections.unmodifiableList(copies);
			this.phaseBefore = phaseBefore != null ? phaseBefore : MatchPhase.IN_PROGRESS;
			this.targetPhaseBefore = targetPhaseBefore != null ? targetPhaseBefore : SnookerTargetPhase.RED;
			this.clearanceIdxBefore = clearanceIdxBefore;
			this.shooterTeamBefore = shooterTeamBefore != null ? shooterTeamBefore : PlayerSeat.PLAYER_ONE;
			this.teamASubBefore = teamASubBefore & 1;
			this.teamBSubBefore = teamBSubBefore & 1;
			this.cueRepositionOpenBefore = cueRepositionOpenBefore;
			this.penaltyAwarded = penaltyAwarded;
		}

		public List<BallState> copyBalls() {
			List<BallState> copies = new ArrayList<BallState>(this.balls.size());
			for (int i = 0; i < this.balls.size(); i++) {
				copies.add(this.balls.get(i).copy());
			}
			return copies;
		}

		public MatchPhase phaseBefore() { return this.phaseBefore; }
		public SnookerTargetPhase targetPhaseBefore() { return this.targetPhaseBefore; }
		public int clearanceIdxBefore() { return this.clearanceIdxBefore; }
		public PlayerSeat shooterTeamBefore() { return this.shooterTeamBefore; }
		public int teamASubBefore() { return this.teamASubBefore; }
		public int teamBSubBefore() { return this.teamBSubBefore; }
		public boolean cueRepositionOpenBefore() { return this.cueRepositionOpenBefore; }
		public int penaltyAwarded() { return this.penaltyAwarded; }
	}

	public static final class PreShotSnapshot {
		final boolean wasOnEightBefore;
		final BallId nineLowestBefore;
		final SnookerTargetPhase snookerPhaseBefore;
		final int snookerClearanceBefore;
		final PlayerSeat shooterTeamBefore;
		final List<BallState> snookerBallsBefore;
		final MatchPhase snookerMatchPhaseBefore;
		final int teamASubBefore;
		final int teamBSubBefore;
		final boolean cueRepositionOpenBefore;
		final int scoreABefore;
		final int scoreBBefore;
		final int maxPointsBefore;

		PreShotSnapshot(boolean wasOnEightBefore,
						BallId nineLowestBefore,
						SnookerTargetPhase snookerPhaseBefore,
						int snookerClearanceBefore,
						PlayerSeat shooterTeamBefore) {
			this(wasOnEightBefore, nineLowestBefore, snookerPhaseBefore, snookerClearanceBefore,
					shooterTeamBefore, null, null, 0, 0, false, 0, 0, 0);
		}

		public PreShotSnapshot(boolean wasOnEightBefore,
						BallId nineLowestBefore,
						SnookerTargetPhase snookerPhaseBefore,
						int snookerClearanceBefore,
						PlayerSeat shooterTeamBefore,
						List<BallState> snookerBallsBefore,
						MatchPhase snookerMatchPhaseBefore,
						int teamASubBefore,
						int teamBSubBefore,
						boolean cueRepositionOpenBefore,
						int scoreABefore,
						int scoreBBefore,
						int maxPointsBefore) {
			this.wasOnEightBefore = wasOnEightBefore;
			this.nineLowestBefore = nineLowestBefore;
			this.snookerPhaseBefore = snookerPhaseBefore;
			this.snookerClearanceBefore = snookerClearanceBefore;
			this.shooterTeamBefore = shooterTeamBefore;
			this.snookerBallsBefore = snookerBallsBefore;
			this.snookerMatchPhaseBefore = snookerMatchPhaseBefore;
			this.teamASubBefore = teamASubBefore;
			this.teamBSubBefore = teamBSubBefore;
			this.cueRepositionOpenBefore = cueRepositionOpenBefore;
			this.scoreABefore = scoreABefore;
			this.scoreBBefore = scoreBBefore;
			this.maxPointsBefore = maxPointsBefore;
		}

		public boolean wasOnEightBefore() { return wasOnEightBefore; }
		public BallId nineLowestBefore() { return nineLowestBefore; }
		public SnookerTargetPhase snookerPhaseBefore() { return snookerPhaseBefore; }
		public int snookerClearanceBefore() { return snookerClearanceBefore; }
		public PlayerSeat shooterTeamBefore() { return shooterTeamBefore; }
		public List<BallState> snookerBallsBefore() { return snookerBallsBefore; }
		public MatchPhase snookerMatchPhaseBefore() { return snookerMatchPhaseBefore; }
		public int teamASubBefore() { return teamASubBefore; }
		public int teamBSubBefore() { return teamBSubBefore; }
		public boolean cueRepositionOpenBefore() { return cueRepositionOpenBefore; }
		public int scoreABefore() { return scoreABefore; }
		public int scoreBBefore() { return scoreBBefore; }
		public int maxPointsBefore() { return maxPointsBefore; }
	}

	private final BilliardsGameMode mode;
	private final TableDimensions dims;
	private final DoublesTurnTracker turnTracker;
	private final EightBallRuleEngine eightBall;
	private final NineBallRuleEngine nineBall;
	private final SnookerRuleEngine snooker;

	private boolean cueRepositionOpen;
	private boolean practice;
	private int practiceStreak;
	private boolean snookerMissDecisionPending;
	private SnookerMissSnapshot pendingSnookerMiss;
	private int pendingSnookerMissPenalty;
	private int consecutiveSnookerMisses;

	public boolean isSnookerMissDecisionPending() {
		return !this.practice && this.mode == BilliardsGameMode.SNOOKER && this.snookerMissDecisionPending;
	}

	public SnookerMissSnapshot pendingSnookerMissSnapshot() {
		return this.pendingSnookerMiss;
	}

	public int consecutiveSnookerMisses() {
		return this.consecutiveSnookerMisses;
	}

	public int pendingSnookerMissPenalty() {
		return this.pendingSnookerMissPenalty;
	}

	public void restoreSnookerMissState(boolean pending, SnookerMissSnapshot snapshot, int consecutiveMisses, int penalty) {
		this.snookerMissDecisionPending = pending && !this.practice && this.mode == BilliardsGameMode.SNOOKER;
		this.pendingSnookerMiss = this.snookerMissDecisionPending ? snapshot : null;
		this.consecutiveSnookerMisses = Math.max(0, Math.min(MAX_CONSECUTIVE_MISSES, consecutiveMisses));
		this.pendingSnookerMissPenalty = this.snookerMissDecisionPending ? Math.max(0, penalty) : 0;
	}

	public boolean resolveSnookerMissDecision(boolean askReplay) {
		if (!isSnookerMissDecisionPending() || this.snooker == null) {
			return false;
		}
		SnookerMissSnapshot snap = this.pendingSnookerMiss;
		this.snookerMissDecisionPending = false;
		this.pendingSnookerMiss = null;
		this.pendingSnookerMissPenalty = 0;
		if (askReplay) {
			if (snap == null) {
				this.consecutiveSnookerMisses = 0;
				return false;
			}
			this.snooker.restoreStateFromSnapshot(
					snap.balls, snap.phaseBefore, snap.targetPhaseBefore, snap.clearanceIdxBefore, snap.shooterTeamBefore);
			this.turnTracker.restoreSubIndices(snap.teamASubBefore, snap.teamBSubBefore);
			this.cueRepositionOpen = snap.cueRepositionOpenBefore && snap.phaseBefore == MatchPhase.IN_PROGRESS;
		} else {
			this.consecutiveSnookerMisses = 0;
		}
		return true;
	}

	public void restorePractice(boolean enabled, int streak) {
		this.practice = enabled;
		this.practiceStreak = enabled ? Math.max(0, streak) : 0;
		if (enabled) {
			this.snookerMissDecisionPending = false;
			this.pendingSnookerMiss = null;
			this.pendingSnookerMissPenalty = 0;
			this.consecutiveSnookerMisses = 0;
		}
	}

	public boolean isPractice() {
		return this.practice;
	}

	public int practiceStreak() {
		return this.practiceStreak;
	}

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

	public static BilliardsMatchEngine rackFor(BilliardsGameMode mode, BilliardsMatchFormat format,
											  TableDimensions dims, int breakingSeat) {
		BilliardsMatchEngine rack = new BilliardsMatchEngine(mode, format, dims);
		if (breakingSeat == 0) {
			return rack;
		}
		return new BilliardsMatchEngine(mode, format, dims, rack.balls(), DoublesTurnTracker.teamOfSeat(breakingSeat),
				BallGroup.OPEN, BallGroup.OPEN, MatchPhase.BREAK_READY, null,
				breakingSeat == 2 ? 1 : 0, breakingSeat == 3 ? 1 : 0, SnookerTargetPhase.RED, 0, 0, 0);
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
		if (this.practice) {
			return MatchPhase.IN_PROGRESS;
		}
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return this.nineBall.phase();
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			return this.snooker.phase();
		}
		return this.eightBall.phase();
	}

	public PlayerSeat winner() {
		if (this.practice) {
			return null;
		}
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
		return !this.practice && this.mode == BilliardsGameMode.SNOOKER && canPlaceCueBall();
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

	public boolean canPlaceCueBall() {
		if (isSnookerMissDecisionPending()) {
			return false;
		}
		MatchPhase phase = phase();
		return this.practice || phase == MatchPhase.BALL_IN_HAND || phase == MatchPhase.BREAK_READY
				|| (phase == MatchPhase.IN_PROGRESS && this.cueRepositionOpen);
	}

	public boolean canNudgeCueBall() {
		if (isSnookerMissDecisionPending()) {
			return false;
		}
		BallState cue = findBall(BallId.CUE_BALL);
		return (this.practice || this.cueRepositionOpen || phase() == MatchPhase.BREAK_READY) && cue != null && !cue.isPocketed();
	}

	public boolean isCueRepositionOpen() {
		return this.cueRepositionOpen;
	}

	public void setCueRepositionOpen(boolean open) {
		this.cueRepositionOpen = open && phase() == MatchPhase.IN_PROGRESS;
	}

	public boolean isLegalCueBallPlacement(double x, double z) {
		return canPlaceCueBall() && (!this.practice && this.mode == BilliardsGameMode.SNOOKER
				? SnookerRuleEngine.isValidSnookerDPlacement(this.dims, balls(), x, z)
				: EightBallRuleEngine.isValidCueBallPlacement(this.dims, balls(), x, z,
						phase() == MatchPhase.BREAK_READY));
	}

	public boolean placeCueBall(double x, double z) {
		if (!isLegalCueBallPlacement(x, z)) {
			return false;
		}
		if (this.practice || this.cueRepositionOpen) {
			BallState cue = findBall(BallId.CUE_BALL);
			if (cue == null) {
				return false;
			}
			cue.placeOnTable(x, z);
			return true;
		}
		boolean inHand = phase() == MatchPhase.BALL_IN_HAND;
		boolean placed;
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			placed = this.nineBall.placeCueBall(x, z);
		} else if (this.mode == BilliardsGameMode.SNOOKER) {
			placed = this.snooker.placeCueBall(x, z);
		} else {
			placed = this.eightBall.placeCueBall(x, z);
		}
		this.cueRepositionOpen = placed && inHand;
		return placed;
	}

	public boolean nudgeCueBall(int dx, int dz) {
		if (!canNudgeCueBall() || dx < -1 || dx > 1 || dz < -1 || dz > 1 || (dx == 0 && dz == 0)) {
			return false;
		}
		BallState cue = findBall(BallId.CUE_BALL);
		double step = 0.002 / Math.hypot(dx, dz);
		return placeCueBall(cue.x() + dx * step, cue.z() + dz * step);
	}

	public PreShotSnapshot beginShot() {
		this.cueRepositionOpen = false;
		return prepareBeforeShot();
	}

	public PreShotSnapshot prepareBeforeShot() {
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			return new PreShotSnapshot(false, this.nineBall.lowestRemainingBall(),
					SnookerTargetPhase.RED, 0, this.nineBall.currentShooter());
		}
		if (this.mode == BilliardsGameMode.SNOOKER) {
			List<BallState> current = this.snooker.balls();
			List<BallState> copies = new ArrayList<BallState>(current.size());
			for (int i = 0; i < current.size(); i++) {
				copies.add(current.get(i).copy());
			}
			SnookerTargetPhase sp = this.snooker.targetPhase();
			int ci = this.snooker.clearanceColorIndex();
			int maxPts = this.snooker.maxPointsRemaining(sp, ci);
			return new PreShotSnapshot(false, null, sp, ci, this.snooker.currentShooter(),
					copies, this.snooker.phase(), this.turnTracker.teamASubIndex(), this.turnTracker.teamBSubIndex(),
					this.cueRepositionOpen, this.snooker.scoreTeamA(), this.snooker.scoreTeamB(), maxPts);
		}
		BallGroup g = this.eightBall.groupOf(this.eightBall.currentShooter());
		boolean onEight = (this.eightBall.phase() == MatchPhase.IN_PROGRESS)
				&& g != BallGroup.OPEN
				&& this.eightBall.remainingGroupBalls(g) == 0;
		return new PreShotSnapshot(onEight, null, SnookerTargetPhase.RED, 0, this.eightBall.currentShooter());
	}

	public ShotOutcome evaluateShotTrace(BilliardsPhysics.ShotTrace trace, PreShotSnapshot snap) {
		this.cueRepositionOpen = false;
		if (this.practice) {
			List<BallId> potted = new ArrayList<BallId>();
			for (BallId id : trace.pocketedOrder()) {
				if (id.isObjectBall()) {
					potted.add(id);
				}
			}
			this.practiceStreak = potted.isEmpty() ? 0 : this.practiceStreak + potted.size();
			restorePracticeCue();
			return new ShotOutcome(false, EightBallRuleEngine.FoulType.NONE, true, false, false,
					currentTeam(), MatchPhase.IN_PROGRESS, null, potted);
		}
		ShotOutcome outcome;
		PlayerSeat prevTeam = snap != null ? snap.shooterTeamBefore : currentTeam();
		if (this.mode == BilliardsGameMode.NINE_BALL) {
			outcome = this.nineBall.evaluateShotTrace(trace, snap != null ? snap.nineLowestBefore : null);
		} else if (this.mode == BilliardsGameMode.SNOOKER) {
			SnookerTargetPhase phaseBefore = snap != null ? snap.snookerPhaseBefore : SnookerTargetPhase.RED;
			int clearanceBefore = snap != null ? snap.snookerClearanceBefore : 0;
			outcome = this.snooker.evaluateShotTrace(trace, phaseBefore, clearanceBefore);
			if (outcome.isFoul() && outcome.foulType() != EightBallRuleEngine.FoulType.BALL_OFF_TABLE
					&& snap != null && snap.snookerBallsBefore != null) {
				int postMax = this.snooker.maxPointsRemaining(this.snooker.targetPhase(), this.snooker.clearanceColorIndex());
				boolean eligible = SnookerRuleEngine.isMissEligible(
						trace.firstHitBall(),
						phaseBefore,
						clearanceBefore,
						snap.scoreABefore,
						snap.scoreBBefore,
						this.snooker.scoreTeamA(),
						this.snooker.scoreTeamB(),
						snap.maxPointsBefore,
						postMax,
						this.consecutiveSnookerMisses,
						MAX_CONSECUTIVE_MISSES);
				if (eligible) {
					int penalty = this.snooker.lastFoulPenalty();
					this.pendingSnookerMiss = new SnookerMissSnapshot(
							snap.snookerBallsBefore,
							snap.snookerMatchPhaseBefore,
							phaseBefore,
							clearanceBefore,
							snap.shooterTeamBefore,
							snap.teamASubBefore,
							snap.teamBSubBefore,
							snap.cueRepositionOpenBefore,
							penalty);
					this.snookerMissDecisionPending = true;
					this.pendingSnookerMissPenalty = penalty;
					this.consecutiveSnookerMisses++;
				} else {
					this.snookerMissDecisionPending = false;
					this.pendingSnookerMiss = null;
					this.pendingSnookerMissPenalty = 0;
					this.consecutiveSnookerMisses = 0;
				}
			} else {
				this.snookerMissDecisionPending = false;
				this.pendingSnookerMiss = null;
				this.pendingSnookerMissPenalty = 0;
				this.consecutiveSnookerMisses = 0;
			}
		} else {
			outcome = this.eightBall.evaluateShotTrace(trace, snap != null && snap.wasOnEightBefore);
		}
		this.turnTracker.onTurnResolved(prevTeam, outcome.nextShooter(), outcome.turnContinues());
		return outcome;
	}

	private void restorePracticeCue() {
		BallState cue = findBall(BallId.CUE_BALL);
		if (cue == null || !cue.isPocketed()) {
			return;
		}
		double cueX = this.dims.headStringX();
		if (this.mode == BilliardsGameMode.SNOOKER) {
			cueX -= this.dims.snookerDRadius() * 0.55;
		}
		if (placeCueBall(cueX, 0.0)) {
			return;
		}
		double step = this.dims.ballRadius();
		for (double x = -this.dims.halfLength() + step; x <= this.dims.halfLength() - step; x += step) {
			for (double z = -this.dims.halfWidth() + step; z <= this.dims.halfWidth() - step; z += step) {
				if (placeCueBall(x, z)) {
					return;
				}
			}
		}
	}

	public boolean expireTurn() {
		if (this.practice || phase() == MatchPhase.FINISHED) {
			return false;
		}
		this.snookerMissDecisionPending = false;
		this.pendingSnookerMiss = null;
		this.pendingSnookerMissPenalty = 0;
		this.consecutiveSnookerMisses = 0;
		PlayerSeat previous = currentTeam();
		this.cueRepositionOpen = false;
		if (this.eightBall != null) {
			this.eightBall.expireTurn();
		} else if (this.nineBall != null) {
			this.nineBall.expireTurn();
		} else {
			this.snooker.expireTurn();
		}
		this.turnTracker.onTurnResolved(previous, currentTeam(), false);
		return true;
	}

	public ShotOutcome playShot(ShotInput input) {
		PreShotSnapshot snap = beginShot();
		BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(balls(), this.dims, input);
		return evaluateShotTrace(trace, snap);
	}

	public EightBallRuleEngine asEightBallOrNull() {
		return this.eightBall;
	}
}
