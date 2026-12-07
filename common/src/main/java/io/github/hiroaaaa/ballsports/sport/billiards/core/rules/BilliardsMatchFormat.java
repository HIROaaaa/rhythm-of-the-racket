package io.github.hiroaaaa.ballsports.sport.billiards.core.rules;

/**
 * Match seat format: 1v1 singles (2 seats) or 2v2 doubles (4 seats: A1/B1/A2/B2).
 */
public enum BilliardsMatchFormat {
	SINGLES(0, 2, "gui.ballsports.billiards.format.singles"),
	DOUBLES(1, 4, "gui.ballsports.billiards.format.doubles");

	public final int id;
	private final int seatCount;
	private final String langKey;

	BilliardsMatchFormat(int id, int seatCount, String langKey) {
		this.id = id;
		this.seatCount = seatCount;
		this.langKey = langKey;
	}

	public int seatCount() {
		return this.seatCount;
	}

	public String langKey() {
		return this.langKey;
	}

	public BilliardsMatchFormat toggle() {
		return this == DOUBLES ? SINGLES : DOUBLES;
	}

	public static BilliardsMatchFormat byId(int id) {
		return id == 1 ? DOUBLES : SINGLES;
	}
}
