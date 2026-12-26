package io.github.hiroaaaa.ballsports.core.match;

final class ScoreboardMatchMode {
	static final int SINGLES = 0;
	static final int DOUBLES = 1;
	static final int NO_RULES = 2;

	static final int SOCCER_3V3 = 0;
	static final int SOCCER_5V5 = 1;
	static final int SOCCER_PENALTY = 2;

	private ScoreboardMatchMode() {
	}

	static SportType nextSport(SportType sport) {
		switch (sport) {
			case PINGPONG:
				return SportType.BADMINTON;
			case BADMINTON:
				return SportType.BILLIARDS;
			case BILLIARDS:
				return SportType.VOLLEYBALL;
			case VOLLEYBALL:
				return SportType.SOCCER;
			default:
				return SportType.PINGPONG;
		}
	}

	static int onSportSwitch(SportType sport, int previousMode) {
		if (sport == SportType.PINGPONG) {
			return normalize(sport, previousMode);
		}
		return SINGLES;
	}

	static int normalize(SportType sport, int mode) {
		return mode >= SINGLES && mode <= lastMode(sport) ? mode : SINGLES;
	}

	static int nextMode(SportType sport, int mode) {
		return mode >= SINGLES && mode < lastMode(sport) ? mode + 1 : SINGLES;
	}

	private static int lastMode(SportType sport) {
		return sport == SportType.BILLIARDS || sport == SportType.VOLLEYBALL ? DOUBLES : NO_RULES;
	}
}
