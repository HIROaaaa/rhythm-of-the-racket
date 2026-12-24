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
		public static final long DEFAULT_MAX_DURATION_MS = 8000L;

		private static final class Slot<S> {
			final WeakReference<S> sound;
			final int priority;
			final long expiresAtMs;

			Slot(S sound, int priority, long expiresAtMs) {
				this.sound = new WeakReference<>(sound);
				this.priority = priority;
				this.expiresAtMs = expiresAtMs;
			}
		}

		private final Map<K, Slot<S>> slots = new WeakHashMap<>();
		private final Map<S, Boolean> retired = new WeakHashMap<>();

		private static long nowMillis() {
			return System.nanoTime() / 1_000_000L;
		}

		public synchronized boolean start(K maid, S next, boolean sports, Predicate<S> playing, Consumer<S> stop) {
			long now = nowMillis();
			Slot<S> slot = slots.get(maid);
			S previous = slot == null ? null : slot.sound.get();
			if (previous != null && previous != next) {
				boolean expired = slot.expiresAtMs > 0L && now >= slot.expiresAtMs;
				boolean alive = !expired && playing.test(previous);
				if (alive && !sports) return false;
				if (alive || expired) {
					retired.put(previous, Boolean.TRUE);
					stop.accept(previous);
				}
			}
			slots.put(maid, new Slot<>(next, sports ? 2 : 0, now + DEFAULT_MAX_DURATION_MS));
			return true;
		}

		/**
		 * Priority-aware per-maid channel preemption with wall-clock expiration:
		 * clears stopped/expired slots immediately, stops and replaces any active sound when
		 * {@code priority >= activePriority}, and only blocks when a strictly higher-priority
		 * voice (such as match-end VICTORY/DEFEAT) is genuinely still playing within its time cap.
		 */
		public synchronized boolean startPriority(K maid, S next, int priority, Predicate<S> playing, Consumer<S> stop) {
			return startPriority(maid, next, priority, nowMillis(), DEFAULT_MAX_DURATION_MS, playing, stop);
		}

		public synchronized boolean startPriority(K maid, S next, int priority, long nowMs, long maxDurationMs,
												  Predicate<S> playing, Consumer<S> stop) {
			Slot<S> slot = slots.get(maid);
			if (slot != null) {
				S previous = slot.sound.get();
				if (previous != null && previous != next) {
					boolean expired = slot.expiresAtMs > 0L && nowMs >= slot.expiresAtMs;
					boolean alive = !expired && playing.test(previous);
					if (alive && priority < slot.priority) {
						return false;
					}
					if (alive || expired) {
						retired.put(previous, Boolean.TRUE);
						stop.accept(previous);
					}
				}
			}
			long expires = maxDurationMs > 0L ? nowMs + maxDurationMs : 0L;
			slots.put(maid, new Slot<>(next, priority, expires));
			return true;
		}

		public synchronized void clear(K maid, Consumer<S> stop) {
			Slot<S> slot = slots.remove(maid);
			if (slot != null) {
				S previous = slot.sound.get();
				if (previous != null) {
					retired.put(previous, Boolean.TRUE);
					if (stop != null) stop.accept(previous);
				}
			}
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
