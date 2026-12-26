package io.github.hiroaaaa.ballsports.sport.pingpong.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PingPongTargetingTest {
	@Test
	void widerTablesRewardReadingTheOpenLaneWithoutPerfectPrediction() {
		int previous = 0;
		for (int tier = 0; tier < 5; tier++) {
			int open = 0;
			for (int i = 0; i < 1000; i++) {
				double roll = (i + 0.5) / 1000;
				double w = PingPongTargeting.giantLane(tier, 4, 0, 8, roll, 0.8);
				assertEquals(-w, PingPongTargeting.giantLane(tier, -4, 0, 8, roll, 0.8));
				assertTrue(Math.abs(w) <= 8);
				if (w < 0) open++;
			}
			assertTrue(open > previous && open < 1000, "Open lanes at tier " + tier);
			previous = open;
		}
	}

	@Test
	void readsRecoveryMotionOnlyAtHigherLevels() {
		assertEquals(PingPongTargeting.giantLane(1, 0.8, 0, 8, 0.1, 0.7),
				PingPongTargeting.giantLane(1, 0.8, -0.42, 8, 0.1, 0.7));
		assertTrue(PingPongTargeting.giantLane(4, 0.8, 0, 8, 0.1, 0.7) < 0);
		assertTrue(PingPongTargeting.giantLane(4, 0.8, -0.42, 8, 0.1, 0.7) > 0);
	}
}
