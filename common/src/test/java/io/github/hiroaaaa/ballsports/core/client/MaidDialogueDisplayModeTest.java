package io.github.hiroaaaa.ballsports.core.client;

import com.google.gson.Gson;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaidDialogueDisplayModeTest {

	private final Gson gson = new Gson();

	@AfterEach
	void tearDown() {
		MaidDialogueDisplayMode.clearBubbleSink();
		MaidDialogueDisplayMode.resetBridge();
	}

	@Test
	void defaultsAndJsonRoundTripPreserveValidModeAndFallbackInvalidValues() {
		BallSportsClientSettings.Data defaults = new BallSportsClientSettings.Data();
		assertEquals("DEFAULT", defaults.maidDialogueDisplayMode);
		assertEquals(MaidDialogueDisplayMode.Mode.DEFAULT,
				MaidDialogueDisplayMode.Mode.parseOrDefault(defaults.maidDialogueDisplayMode));

		defaults.maidDialogueDisplayMode = MaidDialogueDisplayMode.Mode.MAID_BUBBLE.name();
		String json = gson.toJson(defaults);
		BallSportsClientSettings.Data parsed = gson.fromJson(json, BallSportsClientSettings.Data.class);
		assertEquals("MAID_BUBBLE", parsed.maidDialogueDisplayMode);
		assertEquals(MaidDialogueDisplayMode.Mode.MAID_BUBBLE,
				MaidDialogueDisplayMode.Mode.parseOrDefault(parsed.maidDialogueDisplayMode));

		assertEquals(MaidDialogueDisplayMode.Mode.MAID_BUBBLE,
				MaidDialogueDisplayMode.Mode.parseOrDefault("  maid_bubble "));
		assertEquals(MaidDialogueDisplayMode.Mode.DEFAULT, MaidDialogueDisplayMode.Mode.parseOrDefault(null));
		assertEquals(MaidDialogueDisplayMode.Mode.DEFAULT, MaidDialogueDisplayMode.Mode.parseOrDefault(""));
		assertEquals(MaidDialogueDisplayMode.Mode.DEFAULT, MaidDialogueDisplayMode.Mode.parseOrDefault("UNKNOWN_MODE"));

		assertEquals(MaidDialogueDisplayMode.Mode.MAID_BUBBLE, MaidDialogueDisplayMode.Mode.DEFAULT.next());
		assertEquals(MaidDialogueDisplayMode.Mode.DEFAULT, MaidDialogueDisplayMode.Mode.MAID_BUBBLE.next());
	}

	@Test
	void defaultModeAlwaysUsesFallbackAndNeverInvokesBubbleSink() {
		AtomicInteger bubbleCalls = new AtomicInteger();
		AtomicInteger fallbackCalls = new AtomicInteger();

		boolean suppressed = MaidDialogueDisplayMode.dispatch(
				MaidDialogueDisplayMode.Mode.DEFAULT,
				42,
				"voice.ballsports.maid_serve_1",
				(entityId, key) -> {
					bubbleCalls.incrementAndGet();
					return true;
				},
				fallbackCalls::incrementAndGet);

		assertFalse(suppressed);
		assertEquals(0, bubbleCalls.get());
		assertEquals(1, fallbackCalls.get());
	}

	@Test
	void maidBubbleModeSuppressesFallbackWhenSinkSucceeds() {
		List<String> received = new ArrayList<String>();
		AtomicInteger fallbackCalls = new AtomicInteger();

		boolean suppressed = MaidDialogueDisplayMode.dispatch(
				MaidDialogueDisplayMode.Mode.MAID_BUBBLE,
				77,
				"voice.ballsports.maid_win_1",
				(entityId, key) -> {
					received.add(entityId + ":" + key);
					return true;
				},
				fallbackCalls::incrementAndGet);

		assertTrue(suppressed);
		assertEquals(1, received.size());
		assertEquals("77:voice.ballsports.maid_win_1", received.get(0));
		assertEquals(0, fallbackCalls.get());
	}

	@Test
	void maidBubbleModeFallsBackWhenSinkMissingEntityUnresolvedOrThrows() {
		AtomicInteger fallbackCalls = new AtomicInteger();

		// No TLM bridge registered
		assertFalse(MaidDialogueDisplayMode.dispatch(
				MaidDialogueDisplayMode.Mode.MAID_BUBBLE,
				77,
				"voice.ballsports.maid_win_1",
				null,
				fallbackCalls::incrementAndGet));
		assertEquals(1, fallbackCalls.get());

		// Unknown / missing entity ID
		assertFalse(MaidDialogueDisplayMode.dispatch(
				MaidDialogueDisplayMode.Mode.MAID_BUBBLE,
				-1,
				"voice.ballsports.maid_win_1",
				(entityId, key) -> true,
				fallbackCalls::incrementAndGet));
		assertEquals(2, fallbackCalls.get());

		// Sink returns false (e.g. maid unloaded, out of range, or bubbles disabled)
		assertFalse(MaidDialogueDisplayMode.dispatch(
				MaidDialogueDisplayMode.Mode.MAID_BUBBLE,
				77,
				"voice.ballsports.maid_win_1",
				(entityId, key) -> false,
				fallbackCalls::incrementAndGet));
		assertEquals(3, fallbackCalls.get());

		// Sink throws unexpectedly (never silently drops dialogue)
		assertFalse(MaidDialogueDisplayMode.dispatch(
				MaidDialogueDisplayMode.Mode.MAID_BUBBLE,
				77,
				"voice.ballsports.maid_win_1",
				(entityId, key) -> {
					throw new IllegalStateException("boom");
				},
				fallbackCalls::incrementAndGet));
		assertEquals(4, fallbackCalls.get());
	}

	@Test
	void bubbleSlotTrackerReplacesSameMaidWithoutStackingAndKeepsOtherMaidsIndependent() {
		MaidDialogueDisplayMode.BubbleSlotTracker tracker = new MaidDialogueDisplayMode.BubbleSlotTracker();

		assertNull(tracker.getPrevious(10));
		assertNull(tracker.replace(10, 1000L));
		assertEquals(Long.valueOf(1000L), tracker.getPrevious(10));

		// Consecutive line from same maid returns the prior key to remove before inserting the new one
		assertEquals(Long.valueOf(1000L), tracker.replace(10, 2000L));
		assertEquals(Long.valueOf(2000L), tracker.getPrevious(10));
		assertEquals(1, tracker.size());

		// Second maid keeps its own independent slot
		assertNull(tracker.replace(20, 3000L));
		assertEquals(2, tracker.size());
		assertEquals(Long.valueOf(2000L), tracker.getPrevious(10));
		assertEquals(Long.valueOf(3000L), tracker.getPrevious(20));

		tracker.clear();
		assertEquals(0, tracker.size());
		assertNull(tracker.getPrevious(10));
	}
}
