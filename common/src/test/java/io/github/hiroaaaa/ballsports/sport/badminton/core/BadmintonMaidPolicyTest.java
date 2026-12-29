package io.github.hiroaaaa.ballsports.sport.badminton.core;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class BadmintonMaidPolicyTest {
	@Test
	void serveMixAdaptsToTheReceiverAndAvoidsRepeatingTheSameTrick() {
		int previous = -1;
		for (int tier = 0; tier <= 4; tier++) {
			int near = deepCount(tier, false, 3, -1);
			int far = deepCount(tier, false, 10, -1);
			assertTrue(far > 0 && near < 1000);
			assertTrue(near - far > previous, "Receiver awareness tier " + tier);
			assertTrue(deepCount(tier, true, 6, -1) < deepCount(tier, false, 6, -1));
			if (tier >= 2) assertTrue(deepCount(tier, false, 6, 2) < deepCount(tier, false, 6, 0));
			previous = near - far;
		}
	}

	private int deepCount(int tier, boolean doubles, double depth, int previous) {
		int deep = 0;
		for (int i = 0; i < 1000; i++) {
			int style = BadmintonMaidPolicy.serveStyle(tier, doubles, depth, previous, (i + 0.5) / 1000);
			assertTrue(style >= 0 && style <= 2);
			if (style == 2) deep++;
		}
		return deep;
	}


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

	@Test
	public void maidsUsePlayerBadmintonRacketAndDedicatedMaidRacketIsRemoved() throws Exception {
		String[] filesToCheck = {
				"../compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidBallSportsTask.java",
				"../compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidPingPongCompat.java",
				"../compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/badminton/MaidBadmintonBehavior.java",
				"../compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/badminton/BadmintonPredictionCache.java",
				"src/main/java/io/github/hiroaaaa/ballsports/core/registry/ModItems.java",
				"src/main/java/io/github/hiroaaaa/ballsports/sport/badminton/item/BadmintonRacketItem.java"
		};
		for (String rel : filesToCheck) {
			String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
					java.nio.charset.StandardCharsets.UTF_8);
			assertFalse(src.contains("MaidBadmintonRacketItem"), rel + " must not reference MaidBadmintonRacketItem");
			assertFalse(src.contains("MAID_BADMINTON_RACKET"), rel + " must not reference MAID_BADMINTON_RACKET");
			assertTrue(src.contains("BadmintonRacketItem"), rel + " must accept player BadmintonRacketItem");
		}
		assertFalse(java.nio.file.Files.exists(java.nio.file.Paths.get(
				"src/main/java/io/github/hiroaaaa/ballsports/sport/badminton/item/MaidBadmintonRacketItem.java")));
		assertTrue(BadmintonMaidPolicy.isStrikerEligible(true, true, true, true, false, false, false));
	}
}
