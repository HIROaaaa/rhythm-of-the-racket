package io.github.hiroaaaa.ballsports.sport.billiards.core.ai;

import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.MatchPhase;
import io.github.hiroaaaa.ballsports.sport.billiards.core.rules.EightBallRuleEngine.PlayerSeat;

import java.util.UUID;

/**
 * Pure-Java seat arbitration, approach-timeout fallback, and rest-cue selection helpers
 * for Touhou Little Maid billiards opponents.
 */
public final class BilliardsMaidStateLogic {

	private BilliardsMaidStateLogic() {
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

	public static boolean shouldFinishApproach(double horizDistToStand,
												double horizDistToTableCenter,
												int approachTicks) {
		if (!Double.isFinite(horizDistToStand) || !Double.isFinite(horizDistToTableCenter)) {
			return false;
		}
		if (horizDistToStand <= 0.85) {
			return true;
		}
		return approachTicks >= 55 && horizDistToTableCenter <= 4.6;
	}

	public static boolean shouldMaidUseRestCue(boolean holdingRestItem,
											   double reachMeters,
											   boolean approachTimedOut) {
		return holdingRestItem || reachMeters > 1.75 || approachTimedOut;
	}
}
