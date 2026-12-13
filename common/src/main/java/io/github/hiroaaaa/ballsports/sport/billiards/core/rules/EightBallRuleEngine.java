package io.github.hiroaaaa.ballsports.sport.billiards.core.rules;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallId;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BallState;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.ShotInput;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.TableDimensions;
import io.github.hiroaaaa.ballsports.sport.billiards.core.physics.BilliardsPhysics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java Chinese 8-Ball rule state machine:
 * triangle rack creation, legal break evaluation, open-table group assignment,
 * foul detection, ball-in-hand placement checks, and 8-ball win/loss resolution.
 */
public final class EightBallRuleEngine {

	public enum PlayerSeat {
		PLAYER_ONE,
		PLAYER_TWO;

		public PlayerSeat opposite() {
			return this == PLAYER_ONE ? PLAYER_TWO : PLAYER_ONE;
		}
	}

	public enum BallGroup {
		OPEN,
		SOLIDS,
		STRIPES;

		public boolean matches(BallId id) {
			if (id == null || !id.isObjectBall()) {
				return false;
			}
			if (this == OPEN) {
				return id.isSolid() || id.isStripe();
			}
			if (this == SOLIDS) {
				return id.isSolid();
			}
			return id.isStripe();
		}

		public BallGroup opposite() {
			if (this == SOLIDS) {
				return STRIPES;
			}
			if (this == STRIPES) {
				return SOLIDS;
			}
			return OPEN;
		}
	}

	public enum MatchPhase {
		BREAK_READY,
		IN_PROGRESS,
		BALL_IN_HAND,
		FINISHED
	}

	public enum FoulType {
		NONE,
		SCRATCH_CUE_BALL,
		NO_BALL_HIT,
		WRONG_FIRST_CONTACT,
		NO_RAIL_OR_POCKET,
		ILLEGAL_BREAK,
		EARLY_EIGHT_BALL,
		BALL_OFF_TABLE
	}

	public static final class ShotOutcome {
		private final boolean foul;
		private final FoulType foulType;
		private final boolean turnContinues;
		private final boolean ballInHandNext;
		private final boolean groupsAssignedNow;
		private final PlayerSeat nextShooter;
		private final MatchPhase nextPhase;
		private final PlayerSeat winner;
		private final List<BallId> pocketedBalls;

		public ShotOutcome(boolean foul,
						   FoulType foulType,
						   boolean turnContinues,
						   boolean ballInHandNext,
						   boolean groupsAssignedNow,
						   PlayerSeat nextShooter,
						   MatchPhase nextPhase,
						   PlayerSeat winner,
						   List<BallId> pocketedBalls) {
			this.foul = foul;
			this.foulType = foulType;
			this.turnContinues = turnContinues;
			this.ballInHandNext = ballInHandNext;
			this.groupsAssignedNow = groupsAssignedNow;
			this.nextShooter = nextShooter;
			this.nextPhase = nextPhase;
			this.winner = winner;
			this.pocketedBalls = Collections.unmodifiableList(new ArrayList<BallId>(pocketedBalls));
		}

		public boolean isFoul() {
			return this.foul;
		}

		public FoulType foulType() {
			return this.foulType;
		}

		public boolean turnContinues() {
			return this.turnContinues;
		}

		public boolean isBallInHandNext() {
			return this.ballInHandNext;
		}

		public boolean groupsAssignedNow() {
			return this.groupsAssignedNow;
		}

		public PlayerSeat nextShooter() {
			return this.nextShooter;
		}

		public MatchPhase nextPhase() {
			return this.nextPhase;
		}

		public PlayerSeat winner() {
			return this.winner;
		}

		public List<BallId> pocketedBalls() {
			return this.pocketedBalls;
		}
	}

	private final TableDimensions dims;
	private final List<BallState> balls;
	private PlayerSeat currentShooter;
	private BallGroup playerOneGroup;
	private BallGroup playerTwoGroup;
	private MatchPhase phase;
	private PlayerSeat winner;
	private boolean breakBehindHeadStringOnly;

	public EightBallRuleEngine(TableDimensions dims) {
		this(dims, createInitialRack(dims), PlayerSeat.PLAYER_ONE,
				BallGroup.OPEN, BallGroup.OPEN, MatchPhase.BREAK_READY);
	}

	public EightBallRuleEngine(TableDimensions dims,
							   List<BallState> customBalls,
							   PlayerSeat shooter,
							   BallGroup p1Group,
							   BallGroup p2Group,
							   MatchPhase phase) {
		this.dims = dims;
		this.balls = new ArrayList<BallState>(customBalls.size());
		for (int i = 0; i < customBalls.size(); i++) {
			this.balls.add(customBalls.get(i).copy());
		}
		this.currentShooter = shooter != null ? shooter : PlayerSeat.PLAYER_ONE;
		BallGroup[] normalizedGroups = normalizeGroupPair(p1Group, p2Group);
		this.playerOneGroup = normalizedGroups[0];
		this.playerTwoGroup = normalizedGroups[1];
		this.phase = phase != null ? phase : MatchPhase.IN_PROGRESS;
		this.winner = null;
		this.breakBehindHeadStringOnly = (this.phase == MatchPhase.BREAK_READY);
	}

	/**
	 * Builds the standard 16-ball Chinese 8-Ball rack:
	 * cue ball on head spot, 1-ball at apex, 8-ball at center, opposite groups on back corners.
	 */
	public static List<BallState> createInitialRack(TableDimensions dims) {
		List<BallState> rack = new ArrayList<BallState>(16);
		rack.add(new BallState(BallId.CUE_BALL, dims.headStringX(), 0.0));

		double r = dims.ballRadius();
		double spacing = 2.0 * r + 0.0005;
		double rowDx = spacing * Math.sqrt(3.0) * 0.5;
		double apexX = dims.footSpotX();

		BallId[][] rows = new BallId[][]{
				{BallId.BALL_1},
				{BallId.BALL_9, BallId.BALL_2},
				{BallId.BALL_3, BallId.BALL_8, BallId.BALL_10},
				{BallId.BALL_11, BallId.BALL_4, BallId.BALL_12, BallId.BALL_5},
				{BallId.BALL_7, BallId.BALL_13, BallId.BALL_6, BallId.BALL_14, BallId.BALL_15}
		};

		for (int row = 0; row < rows.length; row++) {
			double x = apexX + row * rowDx;
			double startZ = -0.5 * row * spacing;
			for (int col = 0; col < rows[row].length; col++) {
				double z = startZ + col * spacing;
				rack.add(new BallState(rows[row][col], x, z));
			}
		}
		return rack;
	}

	public static boolean isValidCueBallPlacement(TableDimensions dims,
												  List<BallState> balls,
												  double x,
												  double z,
												  boolean behindHeadString) {
		if (!Double.isFinite(x) || !Double.isFinite(z)) {
			return false;
		}
		double r = dims.ballRadius();
		if (x < -dims.halfLength() + r || x > dims.halfLength() - r
				|| z < -dims.halfWidth() + r || z > dims.halfWidth() - r) {
			return false;
		}
		if (behindHeadString && x > dims.headStringX()) {
			return false;
		}
		for (int p = 0; p < dims.pockets().size(); p++) {
			if (dims.pockets().get(p).captures(x, z)) {
				return false;
			}
		}
		double minDist = 2.0 * r + 1.0e-4;
		for (int i = 0; i < balls.size(); i++) {
			BallState b = balls.get(i);
			if (b.id().isCueBall() || b.isPocketed()) {
				continue;
			}
			if (Math.hypot(b.x() - x, b.z() - z) < minDist) {
				return false;
			}
		}
		return true;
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

	public BallGroup groupOf(PlayerSeat seat) {
		return seat == PlayerSeat.PLAYER_ONE ? this.playerOneGroup : this.playerTwoGroup;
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

	public int remainingGroupBalls(BallGroup group) {
		if (group == null || group == BallGroup.OPEN) {
			return 0;
		}
		int count = 0;
		for (int i = 0; i < this.balls.size(); i++) {
			BallState b = this.balls.get(i);
			if (!b.isPocketed() && group.matches(b.id())) {
				count++;
			}
		}
		return count;
	}

	public boolean placeCueBall(double x, double z) {
		if (this.phase != MatchPhase.BALL_IN_HAND && this.phase != MatchPhase.BREAK_READY) {
			return false;
		}
		boolean behind = (this.phase == MatchPhase.BREAK_READY) && this.breakBehindHeadStringOnly;
		if (!isValidCueBallPlacement(this.dims, this.balls, x, z, behind)) {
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
		BallGroup myGroup = groupOf(this.currentShooter);
		boolean wasOnEightBeforeShot = (this.phase == MatchPhase.IN_PROGRESS)
				&& myGroup != BallGroup.OPEN
				&& remainingGroupBalls(myGroup) == 0;
		BilliardsPhysics.ShotTrace trace = BilliardsPhysics.simulateShot(this.balls, this.dims, input);
		return evaluateShotTrace(trace, wasOnEightBeforeShot);
	}

	public ShotOutcome evaluateShotTrace(BilliardsPhysics.ShotTrace trace) {
		BallGroup myGroup = groupOf(this.currentShooter);
		boolean wasOnEight = (this.phase == MatchPhase.IN_PROGRESS)
				&& myGroup != BallGroup.OPEN
				&& remainingGroupBalls(myGroup) == 0;
		return evaluateShotTrace(trace, wasOnEight);
	}

	public ShotOutcome evaluateShotTrace(BilliardsPhysics.ShotTrace trace, boolean wasOnEightBeforeShot) {
		List<BallId> pocketed = trace.pocketedOrder();
		boolean cueScratched = pocketed.contains(BallId.CUE_BALL);
		boolean eightPocketed = pocketed.contains(BallId.BALL_8);
		if (!trace.offTable().isEmpty()) {
			boolean breakShot = this.phase == MatchPhase.BREAK_READY;
			this.breakBehindHeadStringOnly = false;
			this.currentShooter = this.currentShooter.opposite();
			if (eightPocketed || trace.offTable().contains(BallId.BALL_8)) {
				if (!breakShot) {
					this.winner = this.currentShooter;
					this.phase = MatchPhase.FINISHED;
					return new ShotOutcome(true, FoulType.BALL_OFF_TABLE, false, false, false,
							this.currentShooter, this.phase, this.winner, pocketed);
				}
				respotEightBall();
			}
			this.phase = MatchPhase.BALL_IN_HAND;
			return new ShotOutcome(true, FoulType.BALL_OFF_TABLE, false, true, false,
					this.currentShooter, this.phase, null, pocketed);
		}

		List<BallId> pocketedNonEight = new ArrayList<BallId>();
		for (int i = 0; i < pocketed.size(); i++) {
			BallId id = pocketed.get(i);
			if (!id.isCueBall() && !id.isEightBall()) {
				pocketedNonEight.add(id);
			}
		}

		if (this.phase == MatchPhase.BREAK_READY) {
			return evaluateBreak(trace, pocketed, pocketedNonEight, cueScratched, eightPocketed);
		}
		return evaluateNormalShot(trace, pocketed, pocketedNonEight, cueScratched, eightPocketed, wasOnEightBeforeShot);
	}

	private ShotOutcome evaluateBreak(BilliardsPhysics.ShotTrace trace,
									  List<BallId> pocketed,
									  List<BallId> pocketedNonEight,
									  boolean cueScratched,
									  boolean eightPocketed) {
		boolean legalBreak = trace.firstHitBall() != null
				&& (!pocketedNonEight.isEmpty() || trace.objectBallsHitRail().size() >= 4);

		if (eightPocketed) {
			respotEightBall();
		}

		this.breakBehindHeadStringOnly = false;
		if (cueScratched) {
			this.currentShooter = this.currentShooter.opposite();
			this.phase = MatchPhase.BALL_IN_HAND;
			return new ShotOutcome(true, FoulType.SCRATCH_CUE_BALL, false, true, false,
					this.currentShooter, this.phase, null, pocketed);
		}
		if (!legalBreak) {
			this.currentShooter = this.currentShooter.opposite();
			this.phase = MatchPhase.BALL_IN_HAND;
			return new ShotOutcome(true, FoulType.ILLEGAL_BREAK, false, true, false,
					this.currentShooter, this.phase, null, pocketed);
		}

		this.phase = MatchPhase.IN_PROGRESS;
		boolean keepTurn = !pocketedNonEight.isEmpty();
		if (!keepTurn) {
			this.currentShooter = this.currentShooter.opposite();
		}
		return new ShotOutcome(false, FoulType.NONE, keepTurn, false, false,
				this.currentShooter, this.phase, null, pocketed);
	}

	private ShotOutcome evaluateNormalShot(BilliardsPhysics.ShotTrace trace,
										   List<BallId> pocketed,
										   List<BallId> pocketedNonEight,
										   boolean cueScratched,
										   boolean eightPocketed,
										   boolean wasOnEightBeforeShot) {
		BallGroup myGroup = groupOf(this.currentShooter);
		FoulType foulType = detectNormalFoul(trace, pocketedNonEight, cueScratched, eightPocketed, myGroup, wasOnEightBeforeShot);

		if (eightPocketed) {
			if (!wasOnEightBeforeShot) {
				this.winner = this.currentShooter.opposite();
				this.phase = MatchPhase.FINISHED;
				return new ShotOutcome(true, FoulType.EARLY_EIGHT_BALL, false, false, false,
						this.currentShooter, this.phase, this.winner, pocketed);
			}
			if (foulType != FoulType.NONE) {
				this.winner = this.currentShooter.opposite();
				this.phase = MatchPhase.FINISHED;
				return new ShotOutcome(true, foulType, false, false, false,
						this.currentShooter, this.phase, this.winner, pocketed);
			}
			this.winner = this.currentShooter;
			this.phase = MatchPhase.FINISHED;
			return new ShotOutcome(false, FoulType.NONE, false, false, false,
					this.currentShooter, this.phase, this.winner, pocketed);
		}

		if (foulType != FoulType.NONE) {
			this.currentShooter = this.currentShooter.opposite();
			this.phase = MatchPhase.BALL_IN_HAND;
			return new ShotOutcome(true, foulType, false, true, false,
					this.currentShooter, this.phase, null, pocketed);
		}

		boolean groupsAssignedNow = false;
		boolean keepTurn = false;
		if (myGroup == BallGroup.OPEN) {
			if (!pocketedNonEight.isEmpty()) {
				BallId first = pocketedNonEight.get(0);
				BallGroup assigned = first.isSolid() ? BallGroup.SOLIDS : BallGroup.STRIPES;
				assignGroup(this.currentShooter, assigned);
				groupsAssignedNow = true;
				keepTurn = true;
			}
		} else {
			for (int i = 0; i < pocketedNonEight.size(); i++) {
				if (myGroup.matches(pocketedNonEight.get(i))) {
					keepTurn = true;
					break;
				}
			}
		}

		if (!keepTurn) {
			this.currentShooter = this.currentShooter.opposite();
		}
		this.phase = MatchPhase.IN_PROGRESS;
		return new ShotOutcome(false, FoulType.NONE, keepTurn, false, groupsAssignedNow,
				this.currentShooter, this.phase, null, pocketed);
	}

	private FoulType detectNormalFoul(BilliardsPhysics.ShotTrace trace,
									  List<BallId> pocketedNonEight,
									  boolean cueScratched,
									  boolean eightPocketed,
									  BallGroup myGroup,
									  boolean wasOnEightBeforeShot) {
		if (cueScratched) {
			return FoulType.SCRATCH_CUE_BALL;
		}
		BallId firstHit = trace.firstHitBall();
		if (firstHit == null) {
			return FoulType.NO_BALL_HIT;
		}
		if (myGroup == BallGroup.OPEN) {
			if (firstHit.isEightBall()) {
				return FoulType.WRONG_FIRST_CONTACT;
			}
		} else if (wasOnEightBeforeShot) {
			if (!firstHit.isEightBall()) {
				return FoulType.WRONG_FIRST_CONTACT;
			}
		} else if (!myGroup.matches(firstHit)) {
			return FoulType.WRONG_FIRST_CONTACT;
		}

		boolean anyObjectPocketed = !pocketedNonEight.isEmpty() || eightPocketed;
		if (!trace.anyRailAfterFirstContact() && !anyObjectPocketed) {
			return FoulType.NO_RAIL_OR_POCKET;
		}
		return FoulType.NONE;
	}

	public static BallGroup[] normalizeGroupPair(BallGroup p1, BallGroup p2) {
		BallGroup g1 = p1 != null ? p1 : BallGroup.OPEN;
		BallGroup g2 = p2 != null ? p2 : BallGroup.OPEN;
		if (g1 != BallGroup.OPEN && g2 == BallGroup.OPEN) {
			return new BallGroup[]{g1, g1.opposite()};
		}
		if (g2 != BallGroup.OPEN && g1 == BallGroup.OPEN) {
			return new BallGroup[]{g2.opposite(), g2};
		}
		if (g1 != BallGroup.OPEN && g1 == g2) {
			return new BallGroup[]{g1, g1.opposite()};
		}
		return new BallGroup[]{g1, g2};
	}

	private void assignGroup(PlayerSeat shooter, BallGroup group) {
		if (this.playerOneGroup != BallGroup.OPEN || this.playerTwoGroup != BallGroup.OPEN
				|| group == null || group == BallGroup.OPEN) {
			return;
		}
		if (shooter == PlayerSeat.PLAYER_ONE) {
			this.playerOneGroup = group;
			this.playerTwoGroup = group.opposite();
		} else {
			this.playerTwoGroup = group;
			this.playerOneGroup = group.opposite();
		}
	}

	private void respotEightBall() {
		BallState eight = findBall(BallId.BALL_8);
		if (eight == null) {
			return;
		}
		double step = this.dims.ballRadius() * 2.05;
		for (int k = 0; k < 20; k++) {
			double cx = this.dims.footSpotX() + k * step;
			if (cx > this.dims.halfLength() - this.dims.ballRadius()) {
				break;
			}
			if (isSpotClear(cx, 0.0, BallId.BALL_8)) {
				eight.placeOnTable(cx, 0.0);
				return;
			}
		}
		eight.placeOnTable(this.dims.footSpotX(), 0.0);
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
