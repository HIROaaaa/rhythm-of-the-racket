package io.github.hiroaaaa.ballsports.sport.badminton.core;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class BadmintonMaidPolicyTest {

	@Test
	public void freePlayReturnsStraightServesWhileOfficialMatchesEnforceLeaveRule() {
		assertFalse(BadmintonMaidPolicy.shouldApplyServeLeaveRule(false, false));
		assertFalse(BadmintonMaidPolicy.shouldApplyServeLeaveRule(true, true));
		assertTrue(BadmintonMaidPolicy.shouldApplyServeLeaveRule(true, false));
	}

	@Test
	public void officialMatchUsesUuidIdentityInsteadOfPhysicalHalfSide() {
		UUID maid = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID opp = UUID.fromString("00000000-0000-0000-0000-000000000002");
		UUID partner = UUID.fromString("00000000-0000-0000-0000-000000000003");

		// Opponent stepped over the net (hitterSide == selfSide) in official singles: maid still hits back.
		assertTrue(BadmintonMaidPolicy.isIncomingFromOpponent(maid, opp, null, 1, 1, true));
		// Partner's shot is NOT incoming from opponent.
		assertFalse(BadmintonMaidPolicy.isIncomingFromOpponent(maid, partner, partner, -1, 1, true));
		// Self shot is NEVER incoming from opponent.
		assertFalse(BadmintonMaidPolicy.isIncomingFromOpponent(maid, maid, null, -1, 1, true));
		// Free play falls back to side sign.
		assertFalse(BadmintonMaidPolicy.isIncomingFromOpponent(maid, opp, null, 1, 1, false));
		assertTrue(BadmintonMaidPolicy.isIncomingFromOpponent(maid, opp, null, -1, 1, false));
	}

	@Test
	public void hitterSidePrefersExplicitThenMatchAssignmentOverPhysicalPosition() {
		assertEquals(-1, BadmintonMaidPolicy.resolveHitterSide(-1, 1, 1));
		assertEquals(1, BadmintonMaidPolicy.resolveHitterSide(0, 1, -1));
		assertEquals(-1, BadmintonMaidPolicy.resolveHitterSide(0, 0, -1));
	}

	@Test
	public void freePlayServerAssignmentSupportsMaidVsPlayerAndMaidVsMaid() {
		UUID low = UUID.fromString("00000000-0000-0000-0000-000000000001");
		UUID high = UUID.fromString("00000000-0000-0000-0000-000000000002");

		assertTrue(BadmintonMaidPolicy.shouldAssignFreePlayServer(false, false, true, false, low, null));
		assertTrue(BadmintonMaidPolicy.shouldAssignFreePlayServer(true, true, true, true, low, high));
		assertFalse(BadmintonMaidPolicy.shouldAssignFreePlayServer(true, true, true, true, high, low));
		// Player without shuttlecock lets the maid serve in free play.
		assertTrue(BadmintonMaidPolicy.shouldAssignFreePlayServer(true, false, true, false, low, high));
		assertFalse(BadmintonMaidPolicy.shouldAssignFreePlayServer(true, false, true, true, low, high));
		assertFalse(BadmintonMaidPolicy.shouldAssignFreePlayServer(true, false, false, false, low, high));
	}

	@Test
	public void strikerEligibilityExcludesSittingBusyAndNonParticipantMaids() {
		assertTrue(BadmintonMaidPolicy.isStrikerEligible(true, true, true, true, false, true, true));
		assertFalse(BadmintonMaidPolicy.isStrikerEligible(true, true, true, false, false, false, false));
		assertFalse(BadmintonMaidPolicy.isStrikerEligible(true, true, true, true, true, false, false));
		assertFalse(BadmintonMaidPolicy.isStrikerEligible(true, true, true, true, false, true, false));
		assertFalse(BadmintonMaidPolicy.isStrikerEligible(true, false, true, true, false, false, false));
		assertFalse(BadmintonMaidPolicy.isStrikerEligible(true, true, false, true, false, false, false));
		assertFalse(BadmintonMaidPolicy.isStrikerEligible(false, true, true, true, false, false, false));
	}

	@Test
	public void liveShuttleAndLoadedMissingCoreRulesWorkCorrectly() {
		assertTrue(BadmintonMaidPolicy.isBetterShuttle(false, false, 0.0, false, 100.0));
		assertTrue(BadmintonMaidPolicy.isBetterShuttle(true, false, 1.0, true, 900.0));
		assertFalse(BadmintonMaidPolicy.isBetterShuttle(true, true, 25.0, false, 1.0));
		assertTrue(BadmintonMaidPolicy.isBetterShuttle(true, true, 25.0, true, 9.0));

		assertFalse(BadmintonMaidPolicy.shouldEvictCourtEntry(false, false));
		assertFalse(BadmintonMaidPolicy.shouldEvictCourtEntry(true, true));
		assertTrue(BadmintonMaidPolicy.shouldEvictCourtEntry(true, false));
	}
}
