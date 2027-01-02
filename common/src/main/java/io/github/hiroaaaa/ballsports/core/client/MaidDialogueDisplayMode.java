package io.github.hiroaaaa.ballsports.core.client;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Controls whether maid dialogue lines are displayed via the default chat/HUD subtitle pipeline
 * or redirected to Touhou Little Maid overhead chat bubbles through a soft-dependency bridge.
 */
public final class MaidDialogueDisplayMode {

	public static final int BUBBLE_DURATION_TICKS = 80;
	public static final int BUBBLE_PRIORITY = 10;

	public enum Mode {
		DEFAULT("gui.ballsports.settings.maid_dialogue_mode.default"),
		MAID_BUBBLE("gui.ballsports.settings.maid_dialogue_mode.maid_bubble");

		private final String translationKey;

		Mode(String translationKey) {
			this.translationKey = translationKey;
		}

		public String translationKey() {
			return translationKey;
		}

		public Mode next() {
			return this == DEFAULT ? MAID_BUBBLE : DEFAULT;
		}

		public static Mode parseOrDefault(String raw) {
			if (raw == null) {
				return DEFAULT;
			}
			String normalized = raw.trim().toUpperCase(Locale.ROOT);
			if (MAID_BUBBLE.name().equals(normalized)) {
				return MAID_BUBBLE;
			}
			return DEFAULT;
		}
	}

	@FunctionalInterface
	public interface BubbleSink {
		boolean show(int speakerEntityId, String translationKey);
	}

	/**
	 * Tracks the most recently emitted client bubble key per maid entity ID so consecutive lines
	 * from the same maid replace the previous bubble instead of stacking.
	 */
	public static final class BubbleSlotTracker {
		private final Map<Integer, Long> lastKeyByEntity = new HashMap<Integer, Long>();

		public Long getPrevious(int entityId) {
			return lastKeyByEntity.get(Integer.valueOf(entityId));
		}

		public Long replace(int entityId, long nextKey) {
			return lastKeyByEntity.put(Integer.valueOf(entityId), Long.valueOf(nextKey));
		}

		public void remove(int entityId) {
			lastKeyByEntity.remove(Integer.valueOf(entityId));
		}

		public void clear() {
			lastKeyByEntity.clear();
		}

		public int size() {
			return lastKeyByEntity.size();
		}
	}

	private static volatile BubbleSink bubbleSink;
	private static volatile Runnable resetHook;
	private static volatile java.util.function.IntPredicate tabletopBubbleSuppressor;

	private MaidDialogueDisplayMode() {
	}

	public static void registerBubbleSink(BubbleSink sink) {
		bubbleSink = sink;
	}

	public static void clearBubbleSink() {
		bubbleSink = null;
	}

	public static void registerResetHook(Runnable hook) {
		resetHook = hook;
	}

	public static void registerTabletopBubbleSuppressor(java.util.function.IntPredicate suppressor) {
		tabletopBubbleSuppressor = suppressor;
	}

	public static void clearTabletopBubbleSuppressor() {
		tabletopBubbleSuppressor = null;
	}

	/**
	 * Returns {@code true} when a tabletop screen ({@code FolioActionScreen}, {@code RoundScreen},
	 * or {@code CardSpectatorScreen}) is actively rendering this maid's dialogue in its top-layer
	 * 2D overlay so TLM's lower-layer 3D world chat bubble must be suppressed to prevent ghosting.
	 */
	public static boolean isTabletop3DBubbleSuppressed(int maidEntityId) {
		java.util.function.IntPredicate pred = tabletopBubbleSuppressor;
		return pred != null && maidEntityId >= 0 && pred.test(maidEntityId);
	}

	public static void resetBridge() {
		Runnable hook = resetHook;
		if (hook != null) {
			hook.run();
		}
	}

	public static boolean hasBubbleSink() {
		return bubbleSink != null;
	}

	/**
	 * Dispatches a maid dialogue line according to {@code mode}.
	 * Returns {@code true} only when the overhead bubble bridge handled the line and suppressed
	 * the default chat/subtitle fallback.
	 */
	public static boolean dispatch(Mode mode, int speakerEntityId, String translationKey,
								   BubbleSink sink, Runnable fallback) {
		if (mode == Mode.MAID_BUBBLE && sink != null && speakerEntityId >= 0
				&& translationKey != null && !translationKey.isEmpty()) {
			boolean shown = false;
			try {
				shown = sink.show(speakerEntityId, translationKey);
			} catch (Throwable ignored) {
				shown = false;
			}
			if (shown) {
				return true;
			}
		}
		if (fallback != null) {
			fallback.run();
		}
		return false;
	}

	public static boolean tryDispatchClient(int speakerEntityId, String translationKey, Runnable fallback) {
		return dispatch(BallSportsClientSettings.getMaidDialogueDisplayMode(),
				speakerEntityId, translationKey, bubbleSink, fallback);
	}
}
