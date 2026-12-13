package io.github.hiroaaaa.ballsports.sport.billiards.core.ai;

/** Stable IDs match the shared maid controls and saved table overrides. */
public enum BilliardsDifficulty {
	EASY(0, 2.8, 0.13, 2, 5),
	NORMAL(1, 1.25, 0.065, 3, 4),
	HARD(2, 0.38, 0.027, 4, 3),
	LUNATIC(3, 0.10, 0.009, 5, 2),
	EXTREME(4, 0.003, 0.0005, 7, 1);

	public final int id;
	public final double yawErrorDegrees;
	public final double powerError;
	public final int candidateLimit;
	public final int aimTicks;

	BilliardsDifficulty(int id, double yawErrorDegrees, double powerError, int candidateLimit, int aimTicks) {
		this.id = id;
		this.yawErrorDegrees = yawErrorDegrees;
		this.powerError = powerError;
		this.candidateLimit = candidateLimit;
		this.aimTicks = aimTicks;
	}

	public static BilliardsDifficulty byId(int id) {
		switch (id) {
			case 0: return EASY;
			case 2: return HARD;
			case 3: return LUNATIC;
			case 4: return EXTREME;
			default: return NORMAL;
		}
	}

	public static BilliardsDifficulty resolve(int table, int maid, int global) {
		return byId(table >= 0 ? table : maid >= 0 ? maid : global);
	}
}
