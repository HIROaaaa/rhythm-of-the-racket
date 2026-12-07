package io.github.hiroaaaa.ballsports.sport.billiards.core.ai;

import io.github.hiroaaaa.ballsports.sport.billiards.core.model.BilliardsStanceLogic;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;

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
	public static final double MAID_STAND_ARRIVAL_TOLERANCE_BLOCKS = 0.45;
	public static final int MAID_APPROACH_REPLAN_TICKS = 70;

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
