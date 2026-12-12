package io.github.hiroaaaa.ballsports.core.match;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MaidPlayStateTest {
	@Test
	void matchEndOrResetDoesNotImmediatelyBecomeFreePlay() {
		MaidPlayState state = new MaidPlayState();
		assertTrue(state.update(true, true, false, true));
		assertFalse(state.update(false, false, false, true));
		assertFalse(state.update(false, false, false, true));
		assertTrue(state.update(false, false, true, true));
	}

	@Test
	void bystandersAndIdleMaidsAreFreeToFollow() {
		MaidPlayState state = new MaidPlayState();
		assertFalse(state.update(true, false, true, true));
		assertFalse(state.update(false, false, false, false));
		assertTrue(state.update(false, false, false, true));
		assertFalse(state.update(false, false, false, false));
	}
}
