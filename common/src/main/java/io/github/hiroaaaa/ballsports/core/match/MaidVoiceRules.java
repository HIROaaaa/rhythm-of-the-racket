package io.github.hiroaaaa.ballsports.core.match;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.Map;
import java.util.UUID;

public final class MaidVoiceRules {
	public enum Game {
		PINGPONG(20), BADMINTON(32), BILLIARDS(16), MAHJONG(12), BASEBALL(28), CARDS(14);

		public final int radius;

		Game(int radius) {
			this.radius = radius;
		}

		/** The sound asset supplies spatial rolloff. Fade the last quarter before the hard cutoff. */
		public float volume(double distanceSquared) {
			if (!(distanceSquared >= 0 && distanceSquared < radius * radius)) return 0;
			return (float) Math.min(1, 4 * (1 - Math.sqrt(distanceSquared) / radius));
		}
	}

	public enum Line {
		SERVE("business_serve", 2, "GOLD"),
		RALLY("business_rally", 3, "GOLD"),
		PLAYER_POINT("business_player_score", 3, "GOLD"),
		MAID_POINT("business_maid_score", 1, "YELLOW"),
		CONGRATS("business_match_end", 1, "GOLD"),
		HAPPY("normal_win_happy", 4, "GREEN"),
		TAUNT("normal_taunt", 6, "LIGHT_PURPLE"),
		LOSE("normal_lose", 5, "YELLOW");

		private final String stem;
		public final int count;
		public final String color;

		Line(String stem, int count, String color) {
			this.stem = stem;
			this.count = count;
			this.color = color;
		}

		public String slot(int index) {
			return stem + (this == CONGRATS ? "" : "_" + (index + 1));
		}
	}

	public static final String NAME_COLOR = "AQUA";
	public static final String ID_COLOR = "GRAY";

	public static String idSuffix(int id) {
		return " #" + id + "] ";
	}

	// 192 ticks for the longest recording plus a 0.4 second guard.
	public static final int LINE_TICKS = 200;
	private static final int NATIVE_LEAD_TICKS = 60;
	private final Map<UUID, Long> nativeUntil = new HashMap<UUID, Long>();

	public static boolean canSpeak(boolean silent, float frequency, boolean canceled) {
		return !silent && frequency > 0 && !canceled;
	}

	public static int postponeAmbient(int current) {
		return Math.min(current, -LINE_TICKS);
	}

	public boolean allowNative(UUID maid, long now) {
		if (now - speakers.getOrDefault(maid, -1000L) < LINE_TICKS) return false;
		nativeUntil.entrySet().removeIf(e -> e.getValue() <= now);
		nativeUntil.put(maid, now + NATIVE_LEAD_TICKS);
		return true;
	}

	/** The sound engine owns each instance. Do not retain an unloaded entity through its sound. */
	public static final class Channels<K, S> {
		private final Map<K, WeakReference<S>> current = new WeakHashMap<>();
		private final Map<K, Integer> currentPriority = new WeakHashMap<>();
		private final Map<S, Boolean> retired = new WeakHashMap<>();

		public synchronized boolean start(K maid, S next, boolean sports, Predicate<S> playing, Consumer<S> stop) {
			WeakReference<S> ref = current.get(maid);
			S previous = ref == null ? null : ref.get();
			if (previous != null) {
				if (playing.test(previous) && !sports) return false;
				retired.put(previous, Boolean.TRUE);
				stop.accept(previous);
			}
			current.put(maid, new WeakReference<>(next));
			currentPriority.put(maid, Integer.valueOf(sports ? 2 : 0));
			return true;
		}

		/**
		 * Priority-aware per-maid channel preemption:
		 * allows a new voice when nothing is playing or {@code priority >= activePriority},
		 * gently retiring the superseded voice so two lines never overlap from the same maid.
		 */
		public synchronized boolean startPriority(K maid, S next, int priority, Predicate<S> playing, Consumer<S> stop) {
			WeakReference<S> ref = current.get(maid);
			S previous = ref == null ? null : ref.get();
			if (previous != null) {
				if (playing.test(previous)) {
					int active = currentPriority.getOrDefault(maid, Integer.valueOf(0)).intValue();
					if (priority < active) {
						return false;
					}
					retired.put(previous, Boolean.TRUE);
					stop.accept(previous);
				}
			}
			current.put(maid, new WeakReference<>(next));
			currentPriority.put(maid, Integer.valueOf(priority));
			return true;
		}

		public synchronized boolean retired(S sound) {
			return retired.containsKey(sound);
		}
	}

	private final Map<UUID, Long> speakers = new HashMap<UUID, Long>();
	private final Map<String, Long> venues = new HashMap<String, Long>();

	public long delay(UUID maid, String venue, long now, boolean finale) {
		long speaker = speakers.getOrDefault(maid, -1000L) + (finale ? LINE_TICKS : 440);
		long table = venues.getOrDefault(venue, -1000L) + (finale ? LINE_TICKS : 300);
		return Math.max(0, Math.max(nativeUntil.getOrDefault(maid, 0L), Math.max(speaker, table)) - now);
	}

	public void record(UUID maid, String venue, long now) {
		speakers.entrySet().removeIf(e -> now - e.getValue() >= 440);
		venues.entrySet().removeIf(e -> now - e.getValue() >= 300);
		speakers.put(maid, now);
		venues.put(venue, now);
	}

	public static Line result(boolean business, boolean won, boolean finale) {
		if (business) return won ? Line.MAID_POINT : finale ? Line.CONGRATS : Line.PLAYER_POINT;
		if (finale) return won ? Line.HAPPY : Line.LOSE;
		return won ? Line.TAUNT : null;
	}

	public static double missChance(boolean smash, boolean sharpServe, boolean keyPoint) {
		return Math.min(0.85, (smash ? 0.60 : sharpServe ? 0.35 : 0.025) + (keyPoint ? 0.25 : 0));
	}
}
