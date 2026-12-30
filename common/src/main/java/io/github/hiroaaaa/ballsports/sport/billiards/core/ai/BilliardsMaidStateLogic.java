package io.github.hiroaaaa.ballsports.sport.billiards.core.ai;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsCueGeometry;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.BilliardsMatchFormat;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.DoublesTurnTracker;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Pure-Java seat arbitration, perimeter safe-corridor geometry, approach-timeout fallback,
 * and rest-cue selection helpers for Touhou Little Maid billiards opponents.
 */
public final class BilliardsMaidStateLogic {

	public enum SeatKind {
		OPEN,
		PLAYER,
		MAID
	}

	public static final double TABLE_FOOTPRINT_HALF_LEN_BLOCKS = 2.50;
	public static final double TABLE_FOOTPRINT_HALF_WID_BLOCKS = 1.50;
	public static final double SAFE_CORRIDOR_MIN_MARGIN_BLOCKS = 0.75;
	public static final double SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS = 0.85;
	public static final double SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS = 0.90;
	public static final double MAID_WAYPOINT_ADVANCE_TOLERANCE_BLOCKS = 0.38;
	public static final double MAID_STAND_ARRIVAL_TOLERANCE_BLOCKS = 0.30;
	public static final int MAID_APPROACH_REPLAN_TICKS = 36;
	public static final int DEFAULT_MAID_DIFFICULTY = 1;

	private static final String[] DIFFICULTY_LANG_KEYS = new String[]{
			"gui.ballsports.maid.difficulty.easy",
			"gui.ballsports.maid.difficulty.normal",
			"gui.ballsports.maid.difficulty.hard",
			"gui.ballsports.maid.difficulty.lunatic",
			"gui.ballsports.maid.difficulty.godlike"
	};

	private BilliardsMaidStateLogic() {
	}

	public static String seatLabelKey(PlayerSeat seat, SeatKind kind) {
		return seatLabelKey(BilliardsMatchFormat.SINGLES, seat == PlayerSeat.PLAYER_TWO ? 1 : 0, kind);
	}

	public static String seatLabelKey(BilliardsMatchFormat format, int seatIndex, SeatKind kind) {
		SeatKind effKind = kind != null ? kind : SeatKind.OPEN;
		if (format == BilliardsMatchFormat.DOUBLES) {
			int idx = Math.max(0, Math.min(3, seatIndex));
			String prefix;
			if (idx == 0) {
				prefix = "a1";
			} else if (idx == 1) {
				prefix = "b1";
			} else if (idx == 2) {
				prefix = "a2";
			} else {
				prefix = "b2";
			}
			if (effKind == SeatKind.PLAYER) {
				return "message.ballsports.billiards.seat." + prefix + "_player";
			}
			if (effKind == SeatKind.MAID) {
				return "message.ballsports.billiards.seat." + prefix + "_maid";
			}
			return "message.ballsports.billiards.seat." + prefix + "_open";
		}
		boolean p2 = (seatIndex % 2) != 0;
		if (effKind == SeatKind.PLAYER) {
			return p2 ? "message.ballsports.billiards.seat.p2_player" : "message.ballsports.billiards.seat.p1_player";
		}
		if (effKind == SeatKind.MAID) {
			return p2 ? "message.ballsports.billiards.seat.p2_maid" : "message.ballsports.billiards.seat.p1_maid";
		}
		return p2 ? "message.ballsports.billiards.seat.p2_open" : "message.ballsports.billiards.seat.p1_open";
	}

	public static boolean isInsideTableExclusionZone(double localBlockX, double localBlockZ, double marginBlocks) {
		return isInsideTableExclusionZone(localBlockX, localBlockZ,
				TABLE_FOOTPRINT_HALF_LEN_BLOCKS, TABLE_FOOTPRINT_HALF_WID_BLOCKS, marginBlocks);
	}

	public static boolean isInsideTableExclusionZone(double localBlockX,
													 double localBlockZ,
													 double halfLenBlocks,
													 double halfWidBlocks,
													 double marginBlocks) {
		double m = Double.isFinite(marginBlocks) ? Math.max(0.0, marginBlocks) : 0.0;
		return Math.abs(localBlockX) < (halfLenBlocks + m)
				&& Math.abs(localBlockZ) < (halfWidBlocks + m);
	}

	public static double[] computeSafeStandLocalBlocks(double cueLocalMetersX,
													   double cueLocalMetersZ,
													   double localYaw,
													   double renderScale,
													   double marginBlocks) {
		return computeSafeStandLocalBlocks(cueLocalMetersX, cueLocalMetersZ, localYaw, renderScale,
				TABLE_FOOTPRINT_HALF_LEN_BLOCKS, TABLE_FOOTPRINT_HALF_WID_BLOCKS, marginBlocks);
	}

	public static double[] computeSafeStandLocalBlocks(double cueLocalMetersX,
													   double cueLocalMetersZ,
													   double localYaw,
													   double renderScale,
													   double halfLenBlocks,
													   double halfWidBlocks,
													   double marginBlocks) {
		double scale = (Double.isFinite(renderScale) && renderScale > 0.1) ? renderScale : 1.60;
		double m = Double.isFinite(marginBlocks)
				? Math.max(SAFE_CORRIDOR_MIN_MARGIN_BLOCKS, marginBlocks)
				: SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS;
		double cx = Double.isFinite(cueLocalMetersX) ? cueLocalMetersX * scale : 0.0;
		double cz = Double.isFinite(cueLocalMetersZ) ? cueLocalMetersZ * scale : 0.0;
		double ux = Math.cos(localYaw);
		double uz = Math.sin(localYaw);
		if (Math.hypot(ux, uz) < 1.0e-6) {
			ux = 1.0;
			uz = 0.0;
		}

		double boundX = halfLenBlocks + m;
		double boundZ = halfWidBlocks + m;

		double tx = Math.abs(ux) > 1.0e-5 ? (ux > 0.0 ? (cx + boundX) / ux : (boundX - cx) / (-ux)) : 12.0;
		double tz = Math.abs(uz) > 1.0e-5 ? (uz > 0.0 ? (cz + boundZ) / uz : (boundZ - cz) / (-uz)) : 12.0;
		double tExit = Math.max(0.75, Math.min(tx, tz)) + 0.04;

		double bx = cx - ux * tExit;
		double bz = cz - uz * tExit;
		if (isInsideTableExclusionZone(bx, bz, halfLenBlocks, halfWidBlocks, SAFE_CORRIDOR_MIN_MARGIN_BLOCKS - 1.0e-4)) {
			return projectOutsideTableZone(bx, bz, halfLenBlocks, halfWidBlocks, m);
		}
		return new double[]{bx, bz};
	}

	public static double[] projectOutsideTableZone(double localBlockX, double localBlockZ, double marginBlocks) {
		return projectOutsideTableZone(localBlockX, localBlockZ,
				TABLE_FOOTPRINT_HALF_LEN_BLOCKS, TABLE_FOOTPRINT_HALF_WID_BLOCKS, marginBlocks);
	}

	public static double[] projectOutsideTableZone(double localBlockX,
												   double localBlockZ,
												   double halfLenBlocks,
												   double halfWidBlocks,
												   double marginBlocks) {
		double m = Double.isFinite(marginBlocks)
				? Math.max(SAFE_CORRIDOR_MIN_MARGIN_BLOCKS, marginBlocks)
				: SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS;
		double bx = Double.isFinite(localBlockX) ? localBlockX : 0.0;
		double bz = Double.isFinite(localBlockZ) ? localBlockZ : 0.0;
		double boundX = halfLenBlocks + m;
		double boundZ = halfWidBlocks + m;
		if (!isInsideTableExclusionZone(bx, bz, halfLenBlocks, halfWidBlocks, m)) {
			return new double[]{bx, bz};
		}
		double penX = boundX - Math.abs(bx);
		double penZ = boundZ - Math.abs(bz);
		if (penZ <= penX) {
			double sz = bz >= 0.0 ? 1.0 : -1.0;
			return new double[]{bx, sz * boundZ};
		}
		double sx = bx >= 0.0 ? 1.0 : -1.0;
		return new double[]{sx * boundX, bz};
	}

	/**
	 * When a direct straight path cuts across the 5x3 table, emits an exterior corner waypoint
	 * along the safe perimeter corridor; otherwise returns null.
	 */
	public static double[] computePerimeterWaypointLocalBlocks(double curBx,
															   double curBz,
															   double targetBx,
															   double targetBz,
															   double marginBlocks) {
		double m = Double.isFinite(marginBlocks)
				? Math.max(SAFE_CORRIDOR_MIN_MARGIN_BLOCKS, marginBlocks)
				: SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS;
		double innerX = TABLE_FOOTPRINT_HALF_LEN_BLOCKS + 0.45;
		double innerZ = TABLE_FOOTPRINT_HALF_WID_BLOCKS + 0.45;
		boolean crossesInner = false;
		final int samples = 8;
		for (int i = 1; i < samples; i++) {
			double t = (double) i / (double) samples;
			double sx = curBx + (targetBx - curBx) * t;
			double sz = curBz + (targetBz - curBz) * t;
			if (Math.abs(sx) < innerX && Math.abs(sz) < innerZ) {
				crossesInner = true;
				break;
			}
		}
		if (!crossesInner) {
			return null;
		}
		double cornerX = TABLE_FOOTPRINT_HALF_LEN_BLOCKS + m + 0.15;
		double cornerZ = TABLE_FOOTPRINT_HALF_WID_BLOCKS + m + 0.15;
		double sideZ;
		if (Math.abs(curBz) > 0.25) {
			sideZ = curBz >= 0.0 ? 1.0 : -1.0;
		} else {
			sideZ = targetBz >= 0.0 ? 1.0 : -1.0;
		}
		double sideX;
		if (Math.abs(curBx + targetBx) > 0.2) {
			sideX = (curBx + targetBx) >= 0.0 ? 1.0 : -1.0;
		} else {
			sideX = curBx >= 0.0 ? 1.0 : -1.0;
		}
		return new double[]{sideX * cornerX, sideZ * cornerZ};
	}

	public static int clampMaidDifficulty(int id) {
		if (id < 0) {
			return 0;
		}
		if (id >= DIFFICULTY_LANG_KEYS.length) {
			return DIFFICULTY_LANG_KEYS.length - 1;
		}
		return id;
	}

	public static int nextTableDifficulty(int id) {
		return id < 0 ? 0 : id >= DIFFICULTY_LANG_KEYS.length - 1 ? -1 : id + 1;
	}

	/** Replanning changes the stroke, but only a new shot may extend the turn deadline. */
	public static final class Turn {
		private int sequence;
		private long start;
		private long lastProgress;
		private BilliardsDifficulty difficulty;

		public boolean update(int shotSequence, BilliardsDifficulty effective, long now) {
			if (difficulty == null || sequence != shotSequence) {
				start = lastProgress = now;
				sequence = shotSequence;
			} else if (difficulty == effective) {
				return false;
			}
			difficulty = effective;
			return true;
		}

		public void reset() {
			difficulty = null;
		}

		public boolean needsFallback(long now) {
			return now - start >= MAID_APPROACH_REPLAN_TICKS;
		}

		public void progress(long now) {
			lastProgress = now;
		}

		public boolean blocked(long now) {
			return now - lastProgress >= 160 || now - start >= MAX_TURN_TICKS;
		}

		public boolean isActive() {
			return difficulty != null;
		}

		public long startTick() {
			return start;
		}

		public long lastProgressTick() {
			return lastProgress;
		}

		public int sequence() {
			return sequence;
		}
	}

	public static boolean isActiveStrokePhase(Phase phase) {
		return phase != null && phase != Phase.IDLE && phase != Phase.WALKING;
	}

	public static final int MAX_TURN_TICKS = 600;

	public enum Phase {
		IDLE(0), WALKING(0), ALIGNING(8), AIMING(26), PULLBACK(12), STRIKING(4), FOLLOW_THROUGH(14);

		public final int duration;

		Phase(int duration) {
			this.duration = duration;
		}

		public boolean cueVisible() {
			return ordinal() >= AIMING.ordinal();
		}

		public double blend(double tick) {
			if (this == AIMING) return smooth(tick / 5);
			if (this == FOLLOW_THROUGH) return smooth((duration - tick) / 5);
			return cueVisible() ? 1 : 0;
		}

		public double offset(double tick, double power) {
			double pull = 0.13 + 0.11 * Math.max(0, Math.min(1, power));
			double contact = BilliardsCueGeometry.READY_GAP;
			switch (this) {
				case AIMING:
					double wave = Math.sin(Math.PI * 2 * tick / duration);
					return -0.075 * wave * wave;
				case PULLBACK:
					return -pull * smooth(tick / (duration - 2));
				case STRIKING:
					return -pull + (pull + contact) * Math.pow(tick / duration, 2);
				case FOLLOW_THROUGH:
					return (contact + 0.064 * smooth(tick / 2)) * blend(tick);
				default:
					return 0;
			}
		}

		private static double smooth(double t) {
			t = Math.max(0, Math.min(1, t));
			return t * t * (3 - 2 * t);
		}
	}

	public static final class Stroke {
		private Phase phase = Phase.IDLE;
		private int ticks;

		public Phase phase() { return phase; }
		public int ticks() { return ticks; }

		public void reset() {
			phase = Phase.IDLE;
			ticks = 0;
		}

		public void walk() {
			phase = Phase.WALKING;
			ticks = 0;
		}

		public boolean advance(boolean settled, boolean aligned) {
			return advance(settled, aligned, BilliardsDifficulty.EXTREME);
		}

		/** Difficulty affects lining up, but never shortens the visible stroke. */
		public boolean advance(boolean settled, boolean aligned, BilliardsDifficulty difficulty) {
			if (phase == Phase.IDLE) return false;
			if (phase == Phase.FOLLOW_THROUGH) {
				if (++ticks >= phase.duration) reset();
				return false;
			}
			if (!settled || (phase.cueVisible() && !aligned)) {
				walk();
				return false;
			}
			int duration = phase.duration + (phase == Phase.ALIGNING ? 2 * (difficulty.aimTicks - 1) : 0);
			if (++ticks < duration) return false;
			if (phase == Phase.ALIGNING && !aligned) {
				ticks = duration;
				return false;
			}
			phase = Phase.values()[phase.ordinal() + 1];
			ticks = 0;
			return phase == Phase.FOLLOW_THROUGH;
		}
	}

	public static int nextMaidDifficulty(int id) {
		return (clampMaidDifficulty(id) + 1) % DIFFICULTY_LANG_KEYS.length;
	}

	public static String maidDifficultyLangKey(int id) {
		return DIFFICULTY_LANG_KEYS[clampMaidDifficulty(id)];
	}

	public static boolean segmentIntersectsTableObstacle(double x0,
														 double z0,
														 double x1,
														 double z1,
														 double marginBlocks) {
		return segmentIntersectsTableObstacle(x0, z0, x1, z1,
				TABLE_FOOTPRINT_HALF_LEN_BLOCKS, TABLE_FOOTPRINT_HALF_WID_BLOCKS, marginBlocks);
	}

	public static boolean segmentIntersectsTableObstacle(double x0,
														 double z0,
														 double x1,
														 double z1,
														 double halfLenBlocks,
														 double halfWidBlocks,
														 double marginBlocks) {
		double hx = halfLenBlocks + Math.max(0.0, marginBlocks);
		double hz = halfWidBlocks + Math.max(0.0, marginBlocks);
		// Clip the segment against both open slabs, including short corner crossings.
		double lo = 0, hi = 1;
		if (x0 == x1) {
			if (Math.abs(x0) >= hx) return false;
		} else {
			double a = (-hx - x0) / (x1 - x0), b = (hx - x0) / (x1 - x0);
			lo = Math.max(lo, Math.min(a, b));
			hi = Math.min(hi, Math.max(a, b));
		}
		if (z0 == z1) return lo < hi && Math.abs(z0) < hz;
		double a = (-hz - z0) / (z1 - z0), b = (hz - z0) / (z1 - z0);
		return Math.max(lo, Math.min(a, b)) < Math.min(hi, Math.max(a, b));
	}

	public static List<double[]> computePerimeterWaypointsLocalBlocks(double curBx,
																	  double curBz,
																	  double targetBx,
																	  double targetBz,
																	  double marginBlocks) {
		return computePerimeterWaypointsLocalBlocks(curBx, curBz, targetBx, targetBz,
				TABLE_FOOTPRINT_HALF_LEN_BLOCKS, TABLE_FOOTPRINT_HALF_WID_BLOCKS, marginBlocks);
	}

	/**
	 * Generates an ordered, obstacle-free outer-corridor waypoint queue around a table footprint.
	 */
	public static List<double[]> computePerimeterWaypointsLocalBlocks(double curBx,
																	  double curBz,
																	  double targetBx,
																	  double targetBz,
																	  double halfLenBlocks,
																	  double halfWidBlocks,
																	  double marginBlocks) {
		return route(curBx, curBz, targetBx, targetBz, halfLenBlocks, halfWidBlocks, marginBlocks, point -> true);
	}

	public static List<double[]> route(double curBx, double curBz, double targetBx, double targetBz,
			double halfLenBlocks, double halfWidBlocks, double marginBlocks, java.util.function.Predicate<double[]> usable) {
		double m = Double.isFinite(marginBlocks)
				? Math.max(SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS, marginBlocks)
				: SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS;
		double obstacleMargin = 0.55;
		List<double[]> direct = new ArrayList<double[]>(1);
		if (isInsideTableExclusionZone(curBx, curBz, halfLenBlocks, halfWidBlocks, obstacleMargin)) {
			double[] exit = projectOutsideTableZone(curBx, curBz, halfLenBlocks, halfWidBlocks, m);
			List<double[]> onward = route(exit[0], exit[1], targetBx, targetBz,
					halfLenBlocks, halfWidBlocks, m, usable);
			if (onward.isEmpty()) return direct;
			direct.add(exit);
			direct.addAll(onward);
			return direct;
		}
		if (!segmentIntersectsTableObstacle(curBx, curBz, targetBx, targetBz,
				halfLenBlocks, halfWidBlocks, obstacleMargin)) {
			direct.add(new double[]{targetBx, targetBz});
			return direct;
		}

		double cx = halfLenBlocks + m;
		double cz = halfWidBlocks + m;
		double[][] corners = new double[][]{
				{cx, -cz},
				{cx, cz},
				{-cx, cz},
				{-cx, -cz}
		};

		List<double[]> bestPath = null;
		double bestLen = Double.POSITIVE_INFINITY;

		boolean[] open = new boolean[4];
		for (int i = 0; i < 4; i++) open[i] = usable.test(corners[i]);
		for (int first = 0; first < 4; first++) {
			for (int direction : new int[]{1, -1}) {
				List<double[]> path = new ArrayList<double[]>();
				double x = curBx, z = curBz, length = 0;
				for (int n = 0; n < 4; n++) {
					int index = (first + direction * n + 4) % 4;
					double[] corner = corners[index];
					if (!open[index] || segmentIntersectsTableObstacle(x, z, corner[0], corner[1],
							halfLenBlocks, halfWidBlocks, obstacleMargin)) break;
					length += Math.hypot(corner[0] - x, corner[1] - z);
					path.add(corner);
					x = corner[0];
					z = corner[1];
					double total = length + Math.hypot(targetBx - x, targetBz - z);
					if (total < bestLen && !segmentIntersectsTableObstacle(x, z, targetBx, targetBz,
							halfLenBlocks, halfWidBlocks, obstacleMargin)) {
						bestLen = total;
						bestPath = new ArrayList<double[]>(path);
						bestPath.add(new double[]{targetBx, targetBz});
					}
				}
			}
		}
		return bestPath == null ? direct : bestPath;
	}

	public static double[] computeOutwardPushNormalLocalBlocks(double localBlockX, double localBlockZ) {
		return computeOutwardPushNormalLocalBlocks(localBlockX, localBlockZ,
				TABLE_FOOTPRINT_HALF_LEN_BLOCKS, TABLE_FOOTPRINT_HALF_WID_BLOCKS);
	}

	public static double[] computeOutwardPushNormalLocalBlocks(double localBlockX,
															   double localBlockZ,
															   double halfLenBlocks,
															   double halfWidBlocks) {
		double dx = Math.abs(localBlockX) - halfLenBlocks;
		double dz = Math.abs(localBlockZ) - halfWidBlocks;
		if (dx >= dz) {
			return new double[]{localBlockX >= 0.0 ? 1.0 : -1.0, 0.0};
		}
		return new double[]{0.0, localBlockZ >= 0.0 ? 1.0 : -1.0};
	}

	public static boolean canMaidClaimSeat(int activeSeatIndex,
										   MatchPhase phase,
										   boolean shotInProgress,
										   UUID maidUuid,
										   UUID[] seatUuids,
										   SeatKind[] seatKinds,
										   UUID[] boundMaidUuids,
										   boolean humanNearHoldingCue) {
		if (shotInProgress || phase == null || phase == MatchPhase.FINISHED || maidUuid == null
				|| seatUuids == null || seatKinds == null || boundMaidUuids == null) {
			return false;
		}
		if (activeSeatIndex < 0 || activeSeatIndex >= seatUuids.length) {
			return false;
		}
		for (int i = 0; i < boundMaidUuids.length; i++) {
			if (i != activeSeatIndex && maidUuid.equals(boundMaidUuids[i])) {
				return false;
			}
		}
		UUID activeBound = boundMaidUuids[activeSeatIndex];
		if (activeBound != null) {
			return activeBound.equals(maidUuid);
		}
		for (int i = 0; i < seatUuids.length; i++) {
			if (i != activeSeatIndex && maidUuid.equals(seatUuids[i])) {
				return false;
			}
		}
		if (seatUuids[activeSeatIndex] != null) {
			return seatKinds[activeSeatIndex] == SeatKind.MAID && seatUuids[activeSeatIndex].equals(maidUuid);
		}
		if (activeSeatIndex == 0 && phase == MatchPhase.BREAK_READY && humanNearHoldingCue) {
			return false;
		}
		return true;
	}

	public static boolean canMaidClaimTurn(PlayerSeat currentShooter,
										   MatchPhase phase,
										   boolean shotInProgress,
										   UUID maidUuid,
										   UUID seatOneUuid,
										   boolean seatOneIsMaid,
										   UUID seatTwoUuid,
										   boolean seatTwoIsMaid,
										   boolean humanNearHoldingCue) {
		if (shotInProgress || phase == null || phase == MatchPhase.FINISHED || maidUuid == null) {
			return false;
		}
		if (currentShooter == PlayerSeat.PLAYER_TWO) {
			if (seatOneUuid != null && seatOneUuid.equals(maidUuid)) {
				return false;
			}
			return seatTwoUuid == null || (seatTwoIsMaid && seatTwoUuid.equals(maidUuid));
		}
		if (seatOneUuid != null) {
			return seatOneIsMaid && seatOneUuid.equals(maidUuid);
		}
		return !humanNearHoldingCue && (seatTwoUuid == null || !seatTwoUuid.equals(maidUuid));
	}

	public static boolean hasReachedStandPosition(double horizDistToStand) {
		return horizDistToStand >= 0 && horizDistToStand <= MAID_STAND_ARRIVAL_TOLERANCE_BLOCKS;
	}

	public static boolean settled(double distance, double speed, boolean grounded) {
		return grounded && hasReachedStandPosition(distance) && speed >= 0 && speed <= 0.035;
	}

	public static boolean shouldFinishApproach(double horizDistToStand,
												double horizDistToTableCenter,
												int approachTicks) {
		return hasReachedStandPosition(horizDistToStand);
	}

	public static boolean hasApproachTimedOut(int approachTicks) {
		return approachTicks >= MAID_APPROACH_REPLAN_TICKS;
	}

	public static double computeMaidAnchorYaw(double maidLocalMetersX,
											  double maidLocalMetersZ,
											  double cueLocalMetersX,
											  double cueLocalMetersZ) {
		double dx = cueLocalMetersX - maidLocalMetersX;
		double dz = cueLocalMetersZ - maidLocalMetersZ;
		if (Math.hypot(dx, dz) < 1.0e-5) {
			return 0.0;
		}
		return Math.atan2(dz, dx);
	}

	public static double alignMaidShotYawToStance(double desiredShotYaw,
												  double maidAnchorYaw,
												  boolean usingRestCue) {
		return BilliardsStanceLogic.clampYawToStanceCone(desiredShotYaw, maidAnchorYaw, usingRestCue);
	}

	public static boolean isMaidAlignedWithShot(double desiredShotYaw,
												double maidAnchorYaw,
												boolean usingRestCue) {
		double diff = Math.abs(BilliardsStanceLogic.shortestArcDiffRad(desiredShotYaw, maidAnchorYaw));
		return diff <= BilliardsStanceLogic.maxStanceYawOffsetRad(usingRestCue) + 1.0e-4;
	}

	public static boolean shouldMaidUseRestCue(boolean holdingRestItem,
											   double reachMeters,
											   boolean approachTimedOut) {
		return holdingRestItem || reachMeters > 1.75 || approachTimedOut;
	}

	public static boolean shouldKeepTableSelectionOnFinish(boolean boundHere, boolean seatedHere) {
		return boundHere || seatedHere;
	}

	public static int chooseBreakingSeatOnRerack(int seatCount,
												 UUID initiatorUuid,
												 UUID[] seatUuids,
												 SeatKind[] seatKinds,
												 UUID[] boundMaidUuids) {
		if (seatCount <= 0 || seatUuids == null || seatKinds == null || boundMaidUuids == null) {
			return 0;
		}
		int limit = Math.min(seatCount, Math.min(seatUuids.length, Math.min(seatKinds.length, boundMaidUuids.length)));
		if (initiatorUuid != null) {
			for (int i = 0; i < limit; i++) {
				if (initiatorUuid.equals(seatUuids[i]) && seatKinds[i] != SeatKind.MAID && boundMaidUuids[i] == null) {
					return i;
				}
			}
		}
		for (int i = 0; i < limit; i++) {
			if (boundMaidUuids[i] == null && seatKinds[i] != SeatKind.MAID) {
				return i;
			}
		}
		return 0;
	}

	public enum BindResult {
		SUCCESS,
		SERIES_LOCKED,
		OTHER_TABLE_SERIES_LOCKED,
		MAID_UNAVAILABLE,
		INVALID_SEAT
	}

	public static boolean shouldReleaseDynamicSeatOnBehaviorStop(boolean validSportsState, boolean practiceMode) {
		return practiceMode || !validSportsState;
	}

	public static void applyBindMaidToSeat(int maxSeats,
										   int seatIndex,
										   UUID maidUuid,
										   UUID[] seatUuids,
										   SeatKind[] seatKinds,
										   UUID[] boundMaidUuids) {
		if (maidUuid == null || seatUuids == null || seatKinds == null || boundMaidUuids == null) {
			return;
		}
		int limit = Math.min(maxSeats, Math.min(seatUuids.length, Math.min(seatKinds.length, boundMaidUuids.length)));
		if (seatIndex < 0 || seatIndex >= limit) {
			return;
		}
		for (int i = 0; i < limit; i++) {
			if (maidUuid.equals(boundMaidUuids[i])) {
				boundMaidUuids[i] = null;
			}
			if (maidUuid.equals(seatUuids[i])) {
				seatUuids[i] = null;
				seatKinds[i] = SeatKind.OPEN;
			}
		}
		boundMaidUuids[seatIndex] = maidUuid;
		seatUuids[seatIndex] = maidUuid;
		seatKinds[seatIndex] = SeatKind.MAID;
	}

	public static UUID applyUnbindSeat(int maxSeats,
									   int seatIndex,
									   UUID[] seatUuids,
									   SeatKind[] seatKinds,
									   UUID[] boundMaidUuids) {
		if (seatUuids == null || seatKinds == null || boundMaidUuids == null) {
			return null;
		}
		int limit = Math.min(maxSeats, Math.min(seatUuids.length, Math.min(seatKinds.length, boundMaidUuids.length)));
		if (seatIndex < 0 || seatIndex >= limit) {
			return null;
		}
		UUID removed = boundMaidUuids[seatIndex];
		if (removed == null && seatKinds[seatIndex] == SeatKind.MAID) {
			removed = seatUuids[seatIndex];
		}
		boundMaidUuids[seatIndex] = null;
		if (seatKinds[seatIndex] == SeatKind.MAID || (removed != null && removed.equals(seatUuids[seatIndex]))) {
			seatUuids[seatIndex] = null;
			seatKinds[seatIndex] = SeatKind.OPEN;
		}
		if (removed != null) {
			for (int i = 0; i < limit; i++) {
				if (removed.equals(boundMaidUuids[i])) {
					boundMaidUuids[i] = null;
				}
				if (removed.equals(seatUuids[i]) && seatKinds[i] == SeatKind.MAID) {
					seatUuids[i] = null;
					seatKinds[i] = SeatKind.OPEN;
				}
			}
		}
		return removed;
	}

	public static boolean applyUnbindMaidByUuid(int maxSeats,
												  UUID maidUuid,
												  UUID[] seatUuids,
												  SeatKind[] seatKinds,
												  UUID[] boundMaidUuids) {
		if (maidUuid == null || seatUuids == null || seatKinds == null || boundMaidUuids == null) {
			return false;
		}
		int limit = Math.min(maxSeats, Math.min(seatUuids.length, Math.min(seatKinds.length, boundMaidUuids.length)));
		boolean changed = false;
		for (int i = 0; i < limit; i++) {
			if (maidUuid.equals(boundMaidUuids[i])) {
				boundMaidUuids[i] = null;
				changed = true;
			}
			if (maidUuid.equals(seatUuids[i])) {
				seatUuids[i] = null;
				seatKinds[i] = SeatKind.OPEN;
				changed = true;
			}
		}
		return changed;
	}

	public static boolean repairBoundSeats(int maxSeats,
										   UUID[] seatUuids,
										   SeatKind[] seatKinds,
										   UUID[] boundMaidUuids) {
		if (seatUuids == null || seatKinds == null || boundMaidUuids == null) {
			return false;
		}
		int limit = Math.min(maxSeats, Math.min(seatUuids.length, Math.min(seatKinds.length, boundMaidUuids.length)));
		boolean changed = false;
		for (int i = 0; i < limit; i++) {
			UUID bound = boundMaidUuids[i];
			if (bound == null) {
				continue;
			}
			for (int j = i + 1; j < limit; j++) {
				if (bound.equals(boundMaidUuids[j])) {
					boundMaidUuids[j] = null;
					changed = true;
				}
			}
			if (!bound.equals(seatUuids[i]) || seatKinds[i] != SeatKind.MAID) {
				seatUuids[i] = bound;
				seatKinds[i] = SeatKind.MAID;
				changed = true;
			}
			for (int j = 0; j < limit; j++) {
				if (j != i && bound.equals(seatUuids[j])) {
					seatUuids[j] = null;
					seatKinds[j] = SeatKind.OPEN;
					changed = true;
				}
			}
		}
		return changed;
	}

	public static void preserveMaidSeatsOnRerack(int maxSeats,
												 UUID[] seatUuids,
												 SeatKind[] seatKinds,
												 UUID[] boundMaidUuids) {
		if (seatUuids == null || seatKinds == null || boundMaidUuids == null) {
			return;
		}
		int limit = Math.min(maxSeats, Math.min(seatUuids.length, Math.min(seatKinds.length, boundMaidUuids.length)));
		for (int i = 0; i < limit; i++) {
			if (boundMaidUuids[i] != null) {
				seatUuids[i] = boundMaidUuids[i];
				seatKinds[i] = SeatKind.MAID;
			} else if (seatKinds[i] == SeatKind.MAID && seatUuids[i] != null) {
				// Keep dynamically seated maid selection across rack resets until explicitly unassigned.
			} else {
				seatUuids[i] = null;
				seatKinds[i] = SeatKind.OPEN;
			}
		}
		repairBoundSeats(maxSeats, seatUuids, seatKinds, boundMaidUuids);
	}
}
