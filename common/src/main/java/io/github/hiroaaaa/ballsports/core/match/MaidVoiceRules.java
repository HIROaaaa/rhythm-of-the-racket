package io.github.hiroaaaa.ballsports.core.match;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class MaidVoiceRules {
	public enum Game {
		PINGPONG(20), BADMINTON(32), BILLIARDS(16), MAHJONG(12);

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

	// The longest recorded line lasts 9.6 seconds at normal pitch.
	private final Map<UUID, Long> speakers = new HashMap<UUID, Long>();
	private final Map<String, Long> venues = new HashMap<String, Long>();

	public long delay(UUID maid, String venue, long now, boolean finale) {
		long speaker = speakers.getOrDefault(maid, -1000L) + (finale ? 200 : 440);
		long table = venues.getOrDefault(venue, -1000L) + (finale ? 200 : 300);
		return Math.max(0, Math.max(speaker, table) - now);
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
