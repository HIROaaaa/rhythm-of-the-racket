package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

/**
 * Billiards ball identifiers covering standard pool (0-15) and Snooker (reds 1-15, colors 16-21).
 */
public enum BallId {
	CUE_BALL(0),
	BALL_1(1),
	BALL_2(2),
	BALL_3(3),
	BALL_4(4),
	BALL_5(5),
	BALL_6(6),
	BALL_7(7),
	BALL_8(8),
	BALL_9(9),
	BALL_10(10),
	BALL_11(11),
	BALL_12(12),
	BALL_13(13),
	BALL_14(14),
	BALL_15(15),
	SNOOKER_YELLOW(16),
	SNOOKER_GREEN(17),
	SNOOKER_BROWN(18),
	SNOOKER_BLUE(19),
	SNOOKER_PINK(20),
	SNOOKER_BLACK(21);

	public static final int TOTAL_COUNT = 22;
	public static final BallId[] SNOOKER_COLOR_ORDER = new BallId[]{
			SNOOKER_YELLOW, SNOOKER_GREEN, SNOOKER_BROWN, SNOOKER_BLUE, SNOOKER_PINK, SNOOKER_BLACK
	};

	public final int number;

	BallId(int number) {
		this.number = number;
	}

	public boolean isCueBall() {
		return this.number == 0;
	}

	public boolean isSolid() {
		return this.number >= 1 && this.number <= 7;
	}

	public boolean isEightBall() {
		return this.number == 8;
	}

	public boolean isStripe() {
		return this.number >= 9 && this.number <= 15;
	}

	public boolean isObjectBall() {
		return this.number >= 1;
	}

	public boolean isSnookerRed() {
		return this.number >= 1 && this.number <= 15;
	}

	public boolean isSnookerColor() {
		return this.number >= 16 && this.number <= 21;
	}

	public int snookerPoints() {
		if (this.number == 0) {
			return 0;
		}
		if (this.number <= 15) {
			return 1;
		}
		return this.number - 14;
	}

	public static BallId byNumber(int number) {
		BallId[] all = values();
		if (number < 0 || number >= all.length) {
			throw new IllegalArgumentException("Invalid ball number: " + number);
		}
		return all[number];
	}
}
