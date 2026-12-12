package io.github.hiroaaaa.ballsports.core.match;

/** Rules and rack-to-rack scoring shared by billiards boards and their configuration. */
public final class BilliardsSeries {
	public enum Rule {
		EIGHT_BALL("eight_ball"), NINE_BALL("nine_ball"), SNOOKER("snooker");

		private final String key;

		Rule(String key) {
			this.key = "gui.ballsports.billiards.mode." + key;
		}

		public String translationKey() {
			return this.key;
		}

		public static Rule byId(int id) {
			return id >= 0 && id < values().length ? values()[id] : null;
		}

		public Rule next() {
			Rule[] rules = values();
			return rules[(ordinal() + 1) % rules.length];
		}
	}

	public static boolean acceptsMode(int mode) {
		return ScoreboardMatchMode.normalize(SportType.BILLIARDS, mode) == mode;
	}

	public static int normalizeBestOf(int bestOf) {
		return bestOf == 1 || bestOf == 3 || bestOf == 5 || bestOf == 7 ? bestOf : 3;
	}

	public static int firstBreakingSeat(boolean[] maids, boolean doubles) {
		for (int i = 0; i < (doubles ? 4 : 2); i++) {
			if (!maids[i]) {
				return i;
			}
		}
		return 0;
	}

	public static Result awardRack(int a, int b, int bestOf, int breaker, int winner, boolean winnerBreaks) {
		int target = (normalizeBestOf(bestOf) + 1) / 2;
		if (a < 0 || b < 0 || a >= target || b >= target || winner < 0 || winner > 1 || breaker < 0 || breaker > 1) {
			throw new IllegalArgumentException("Invalid billiards rack result");
		}
		int nextA = a + (winner == 0 ? 1 : 0);
		int nextB = b + (winner == 1 ? 1 : 0);
		return new Result(nextA, nextB, winnerBreaks ? winner : 1 - breaker, nextA >= target || nextB >= target);
	}

	public static final class Result {
		public final int a, b, nextBreaker;
		public final boolean finished;

		private Result(int a, int b, int nextBreaker, boolean finished) {
			this.a = a;
			this.b = b;
			this.nextBreaker = nextBreaker;
			this.finished = finished;
		}
	}

	private BilliardsSeries() {
	}
}
