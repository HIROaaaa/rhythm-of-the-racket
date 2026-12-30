package io.github.hiroaaaa.ballsports.sport.badminton.core;

import java.util.UUID;

/**
 * Pure policy helpers for badminton maid AI opponent selection, serve rules,
 * hitter-side resolution, striker eligibility, and shuttle/court selection.
 */
public final class BadmintonMaidPolicy {
	private BadmintonMaidPolicy() {
	}

	/** Roll once before the windup. 0 is a short serve, 1 a drive and 2 a deep serve. */
	public static int serveStyle(int tier, boolean doubles, double receiverDepth, int previous, double roll) {
		double crowding = Math.max(-1, Math.min(1, (6.5 - receiverDepth) / 3.5));
		double deep = (doubles ? 0.38 : 0.78) - tier * (doubles ? 0.025 : 0.08)
				+ crowding * tier * 0.055;
		double drive = Math.max(0, tier - 1) * 0.065;
		double shortServe = 1.0 - deep - drive;
		double repeat = 1.0 - tier * 0.17;
		if (previous == 0) shortServe *= repeat;
		if (previous == 1) drive *= repeat;
		if (previous == 2) deep *= repeat;
		double pick = roll * (shortServe + drive + deep);
		return pick < shortServe ? 0 : pick < shortServe + drive ? 1 : 2;
	}

	/**
	 * Apply diagonal/service-box leave rules only in official scored matches,
	 * so maids return straight serves naturally during free play and no-rules rallies.
	 */
	public static boolean shouldApplyServeLeaveRule(boolean hasActiveMatch, boolean isNoRulesMode) {
		return hasActiveMatch && !isNoRulesMode;
	}

	/**
	 * Resolve the shooter's court side sign, prioritizing an explicit side override
	 * and official match assignment over physical position (prevents wrong-half lockouts).
	 */
	public static int resolveHitterSide(int explicitSide, int matchAssignedSide, int physicalHalfSide) {
		if (explicitSide != 0) {
			return explicitSide;
		}
		if (matchAssignedSide != 0) {
			return matchAssignedSide;
		}
		return physicalHalfSide;
	}

	/**
	 * Determine whether the current shuttle shot came from an opposing player/team.
	 * In official scored matches (singles/doubles), UUID identity overrides side sign so
	 * an opponent hitting from the wrong half never locks out the maid's return.
	 */
	public static boolean isIncomingFromOpponent(UUID selfId, UUID hitterId, UUID partnerId,
												 int hitterSide, int selfSide, boolean officialMatch) {
		if (selfId != null && selfId.equals(hitterId)) {
			return false;
		}
		if (officialMatch && hitterId != null) {
			return partnerId == null || !partnerId.equals(hitterId);
		}
		if (hitterSide != 0) {
			return hitterSide != selfSide;
		}
		return hitterId != null;
	}

	/**
	 * Decide who serves during free play (no active scoreboard match).
	 */
	public static boolean shouldAssignFreePlayServer(boolean opponentPresent, boolean opponentIsMaid,
													 boolean selfHasShuttle, boolean opponentHasShuttle,
													 UUID selfId, UUID opponentId) {
		if (!opponentPresent) {
			return true;
		}
		if (opponentIsMaid) {
			return selfId != null && opponentId != null && selfId.compareTo(opponentId) < 0;
		}
		return selfHasShuttle && !opponentHasShuttle;
	}

	/**
	 * Decide whether a maid can be assigned as a shuttle striker.
	 */
	public static boolean isStrikerEligible(boolean alive, boolean hasBadmintonRacket,
											boolean hasSportsTask, boolean canBrainMove,
											boolean busyAtOtherMode, boolean officialMatch,
											boolean isMatchParticipant) {
		if (!alive || !hasBadmintonRacket || !hasSportsTask || !canBrainMove || busyAtOtherMode) {
			return false;
		}
		if (officialMatch && !isMatchParticipant) {
			return false;
		}
		return true;
	}

	/**
	 * Returns true if the candidate shuttle should replace the currently chosen shuttle.
	 * Live shuttles (not returning and not point-ended) always beat dead ones; ties break by distance.
	 */
	public static boolean isBetterShuttle(boolean hasCurrent, boolean currentLive, double currentDistSq,
										  boolean candidateLive, double candidateDistSq) {
		if (!hasCurrent) {
			return true;
		}
		if (candidateLive != currentLive) {
			return candidateLive;
		}
		return candidateDistSq < currentDistSq;
	}

	/**
	 * Cached court entries are skipped/evicted once their chunk is loaded and the core block is gone.
	 */
	public static boolean shouldEvictCourtEntry(boolean chunkLoaded, boolean coreBlockPresent) {
		return chunkLoaded && !coreBlockPresent;
	}
}
