package io.github.hiroaaaa.ballsports.sport.pingpong.core;

/** Sideways distances and velocity are measured along the hitter's right axis. */
public final class PingPongTargeting {
	private PingPongTargeting() {
	}

	public static double attackSide(int tier, double across, double velocity, double width, double roll) {
		double leadTicks = Math.max(0, tier - 1) * 1.5;
		double lead = Math.max(-width * 0.32, Math.min(width * 0.32, velocity * leadTicks));
		double defender = across + lead;
		if (Math.abs(defender) < width * 0.06) return roll < 0.5 ? -1 : 1;
		double openChance = Math.min(0.92, 0.50 + 0.105 * tier);
		return (defender > 0) == (roll < openChance) ? -1 : 1;
	}

	public static double giantLane(int tier, double across, double velocity, double width, double roll, double placement) {
		double reach = 0.52 + 0.12 * tier;
		double offset = width * reach * (0.35 + 0.65 * placement);
		return attackSide(tier, across, velocity, width, roll) * offset;
	}
}
