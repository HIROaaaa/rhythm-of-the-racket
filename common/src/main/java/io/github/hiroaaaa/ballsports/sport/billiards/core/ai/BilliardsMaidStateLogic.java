package io.github.hiroaaaa.ballsports.sport.billiards.core.ai;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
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
	public static final double MAID_WAYPOINT_ADVANCE_TOLERANCE_BLOCKS = 0.65;
	public static final double MAID_STAND_ARRIVAL_TOLERANCE_BLOCKS = 0.45;
	public static final int MAID_APPROACH_REPLAN_TICKS = 70;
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
		boolean p2 = seat == PlayerSeat.PLAYER_TWO;
		if (kind == SeatKind.PLAYER) {
			return p2 ? "message.ballsports.billiards.seat.p2_player" : "message.ballsports.billiards.seat.p1_player";
		}
		if (kind == SeatKind.MAID) {
			return p2 ? "message.ballsports.billiards.seat.p2_maid" : "message.ballsports.billiards.seat.p1_maid";
		}
		return p2 ? "message.ballsports.billiards.seat.p2_open" : "message.ballsports.billiards.seat.p1_open";
	}

	public static boolean isInsideTableExclusionZone(double localBlockX, double localBlockZ, double marginBlocks) {
		double m = Double.isFinite(marginBlocks) ? Math.max(0.0, marginBlocks) : 0.0;
		return Math.abs(localBlockX) < (TABLE_FOOTPRINT_HALF_LEN_BLOCKS + m)
				&& Math.abs(localBlockZ) < (TABLE_FOOTPRINT_HALF_WID_BLOCKS + m);
	}

	/**
	 * Computes a safe perimeter stand point in table-local blocks outside the 5x3 table
	 * by at least {@code SAFE_CORRIDOR_MIN_MARGIN_BLOCKS} (>= 0.75 blocks).
	 */
	public static double[] computeSafeStandLocalBlocks(double cueLocalMetersX,
													   double cueLocalMetersZ,
													   double localYaw,
													   double renderScale,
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

		double boundX = TABLE_FOOTPRINT_HALF_LEN_BLOCKS + m;
		double boundZ = TABLE_FOOTPRINT_HALF_WID_BLOCKS + m;

		double tx = Math.abs(ux) > 1.0e-5 ? (ux > 0.0 ? (cx + boundX) / ux : (boundX - cx) / (-ux)) : 12.0;
		double tz = Math.abs(uz) > 1.0e-5 ? (uz > 0.0 ? (cz + boundZ) / uz : (boundZ - cz) / (-uz)) : 12.0;
		double tExit = Math.max(0.75, Math.min(tx, tz)) + 0.04;

		double bx = cx - ux * tExit;
		double bz = cz - uz * tExit;
		if (isInsideTableExclusionZone(bx, bz, SAFE_CORRIDOR_MIN_MARGIN_BLOCKS - 1.0e-4)) {
			return projectOutsideTableZone(bx, bz, m);
		}
		return new double[]{bx, bz};
	}

	public static double[] projectOutsideTableZone(double localBlockX, double localBlockZ, double marginBlocks) {
		double m = Double.isFinite(marginBlocks)
				? Math.max(SAFE_CORRIDOR_MIN_MARGIN_BLOCKS, marginBlocks)
				: SAFE_CORRIDOR_DEFAULT_MARGIN_BLOCKS;
		double bx = Double.isFinite(localBlockX) ? localBlockX : 0.0;
		double bz = Double.isFinite(localBlockZ) ? localBlockZ : 0.0;
		double boundX = TABLE_FOOTPRINT_HALF_LEN_BLOCKS + m;
		double boundZ = TABLE_FOOTPRINT_HALF_WID_BLOCKS + m;
		if (!isInsideTableExclusionZone(bx, bz, m)) {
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
		double hx = TABLE_FOOTPRINT_HALF_LEN_BLOCKS + Math.max(0.0, marginBlocks);
		double hz = TABLE_FOOTPRINT_HALF_WID_BLOCKS + Math.max(0.0, marginBlocks);
		final int samples = 24;
		for (int i = 0; i <= samples; i++) {
			double t = (double) i / (double) samples;
			double sx = x0 + (x1 - x0) * t;
			double sz = z0 + (z1 - z0) * t;
			if (Math.abs(sx) < hx && Math.abs(sz) < hz) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Generates an ordered, obstacle-free outer-corridor waypoint queue around the 5x3 table
	 * using its 4 expanded corners (+/-3.40, +/-2.40) so maids walk smoothly around corners
	 * instead of pushing directly against table sides.
	 */
	public static List<double[]> computePerimeterWaypointsLocalBlocks(double curBx,
																	  double curBz,
																	  double targetBx,
																	  double targetBz,
																	  double marginBlocks) {
		double m = Double.isFinite(marginBlocks)
				? Math.max(SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS, marginBlocks)
				: SAFE_CORRIDOR_CORNER_MARGIN_BLOCKS;
		double obstacleMargin = 0.55;
		List<double[]> direct = new ArrayList<double[]>(1);
		if (!segmentIntersectsTableObstacle(curBx, curBz, targetBx, targetBz, obstacleMargin)) {
			direct.add(new double[]{targetBx, targetBz});
			return direct;
		}

		double cx = TABLE_FOOTPRINT_HALF_LEN_BLOCKS + m;
		double cz = TABLE_FOOTPRINT_HALF_WID_BLOCKS + m;
		double[][] corners = new double[][]{
				{cx, -cz},
				{cx, cz},
				{-cx, cz},
				{-cx, -cz}
		};

		List<double[]> bestPath = null;
		double bestLen = Double.POSITIVE_INFINITY;

		// Single intermediate corner candidates
		for (int i = 0; i < 4; i++) {
			double[] c = corners[i];
			if (!segmentIntersectsTableObstacle(curBx, curBz, c[0], c[1], obstacleMargin)
					&& !segmentIntersectsTableObstacle(c[0], c[1], targetBx, targetBz, obstacleMargin)) {
				double len = Math.hypot(c[0] - curBx, c[1] - curBz) + Math.hypot(targetBx - c[0], targetBz - c[1]);
				if (len < bestLen) {
					bestLen = len;
					bestPath = new ArrayList<double[]>(2);
					bestPath.add(c);
					bestPath.add(new double[]{targetBx, targetBz});
				}
			}
		}

		// Adjacent double-corner perimeter paths (CW and CCW around the table)
		for (int i = 0; i < 4; i++) {
			int[] nextIndices = new int[]{(i + 1) % 4, (i + 3) % 4};
			for (int n = 0; n < nextIndices.length; n++) {
				int j = nextIndices[n];
				double[] c1 = corners[i];
				double[] c2 = corners[j];
				if (!segmentIntersectsTableObstacle(curBx, curBz, c1[0], c1[1], obstacleMargin)
						&& !segmentIntersectsTableObstacle(c2[0], c2[1], targetBx, targetBz, obstacleMargin)) {
					double len = Math.hypot(c1[0] - curBx, c1[1] - curBz)
							+ Math.hypot(c2[0] - c1[0], c2[1] - c1[1])
							+ Math.hypot(targetBx - c2[0], targetBz - c2[1]);
					if (len < bestLen) {
						bestLen = len;
						bestPath = new ArrayList<double[]>(3);
						bestPath.add(c1);
						bestPath.add(c2);
						bestPath.add(new double[]{targetBx, targetBz});
					}
				}
			}
		}

		if (bestPath != null) {
			return bestPath;
		}
		int nearest = 0;
		double nearestDist = Double.POSITIVE_INFINITY;
		for (int i = 0; i < 4; i++) {
			double d = Math.hypot(corners[i][0] - curBx, corners[i][1] - curBz);
			if (d < nearestDist) {
				nearestDist = d;
				nearest = i;
			}
		}
		List<double[]> fallback = new ArrayList<double[]>(2);
		fallback.add(corners[nearest]);
		fallback.add(new double[]{targetBx, targetBz});
		return fallback;
	}

	public static double[] computeOutwardPushNormalLocalBlocks(double localBlockX, double localBlockZ) {
		double dx = Math.abs(localBlockX) - TABLE_FOOTPRINT_HALF_LEN_BLOCKS;
		double dz = Math.abs(localBlockZ) - TABLE_FOOTPRINT_HALF_WID_BLOCKS;
		if (dx >= dz) {
			return new double[]{localBlockX >= 0.0 ? 1.0 : -1.0, 0.0};
		}
		return new double[]{0.0, localBlockZ >= 0.0 ? 1.0 : -1.0};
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
		return Double.isFinite(horizDistToStand) && horizDistToStand <= MAID_STAND_ARRIVAL_TOLERANCE_BLOCKS;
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
}
