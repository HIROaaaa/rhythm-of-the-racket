package io.github.hiroaaaa.ballsports.sport.billiards.core.rules;

/**
 * Supported billiards rulesets: Chinese 8-Ball, American 9-Ball, and Snooker.
 */
public enum BilliardsGameMode {
	EIGHT_BALL(0, "gui.ballsports.billiards.mode.eight_ball"),
	NINE_BALL(1, "gui.ballsports.billiards.mode.nine_ball"),
	SNOOKER(2, "gui.ballsports.billiards.mode.snooker");

	public final int id;
	private final String langKey;

	BilliardsGameMode(int id, String langKey) {
		this.id = id;
		this.langKey = langKey;
	}

	public String langKey() {
		return this.langKey;
	}

	public BilliardsGameMode nextStandardMode() {
		return this == NINE_BALL ? EIGHT_BALL : NINE_BALL;
	}

	public static BilliardsGameMode byId(int id) {
		BilliardsGameMode[] vals = values();
		for (int i = 0; i < vals.length; i++) {
			if (vals[i].id == id) {
				return vals[i];
			}
		}
		return EIGHT_BALL;
	}
}
