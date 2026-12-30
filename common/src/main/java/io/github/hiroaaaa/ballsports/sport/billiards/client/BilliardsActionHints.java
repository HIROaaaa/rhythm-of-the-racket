package io.github.hiroaaaa.ballsports.sport.billiards.client;

public final class BilliardsActionHints {
	private BilliardsActionHints() {
	}

	public static String key(boolean practice, boolean aiming, boolean canPlace, boolean inD) {
		return key(practice, aiming, canPlace, inD, false);
	}

	public static String key(boolean practice, boolean aiming, boolean canPlace, boolean inD, boolean missDecision) {
		if (practice) {
			return aiming ? "hud.ballsports.billiards.practice.aim" : "hud.ballsports.billiards.practice.ready";
		}
		if (missDecision) {
			return "hud.ballsports.billiards.prompt.snooker_miss_decision";
		}
		if (aiming) {
			return "hud.ballsports.billiards.action.aim";
		}
		if (canPlace) {
			return inD ? "hud.ballsports.billiards.prompt.ball_in_d" : "hud.ballsports.billiards.prompt.ball_in_hand";
		}
		return "hud.ballsports.billiards.prompt.right_click";
	}
}
