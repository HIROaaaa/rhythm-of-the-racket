package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

/**
 * Standard 16-ball set for Chinese 8-Ball (cue ball 0, solids 1-7, 8-ball 8, stripes 9-15).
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
	BALL_15(15);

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
		return this.number >= 1 && this.number <= 15;
	}

	public static BallId byNumber(int number) {
		BallId[] all = values();
		if (number < 0 || number >= all.length) {
			throw new IllegalArgumentException("Invalid ball number: " + number);
		}
		return all[number];
	}
}
