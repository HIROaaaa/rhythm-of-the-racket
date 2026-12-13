package io.github.hiroaaaa.ballsports.sport.billiards.core.rules;

import java.util.UUID;

public final class BilliardsTablePlay {
	private static final int FORMAL_SHOT_SECONDS = 30;

	private BilliardsTablePlay() {
	}

	public static boolean acceptsSeries(boolean practice, boolean snookerTable, boolean snookerRule) {
		return !practice && snookerTable == snookerRule;
	}

	public static boolean canHumanPlay(boolean practice, boolean seriesPlayable, boolean maidSeat, UUID seated, UUID player) {
		return practice || (seriesPlayable && !maidSeat && (seated == null || seated.equals(player)));
	}

	public static int shotLimit(boolean practice, boolean series, int configuredSeconds) {
		return practice ? 0 : series && configuredSeconds == 0 ? FORMAL_SHOT_SECONDS : configuredSeconds;
	}

	public static long turnDurationTicks(int limitSeconds, boolean maidTurn, int minMaidTicks) {
		if (limitSeconds <= 0) {
			return 0L;
		}
		long base = 20L * limitSeconds;
		return maidTurn ? Math.max(base, minMaidTicks) : base;
	}

	public static boolean isClockExpired(long nowTick, long deadlineTick) {
		return deadlineTick > 0L && nowTick >= deadlineTick;
	}
}
