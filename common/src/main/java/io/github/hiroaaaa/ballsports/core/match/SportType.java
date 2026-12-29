package io.github.hiroaaaa.ballsports.core.match;

/**
 * 球类运动项目类型枚举（供记分牌、体力系统与赛制裁判通用抽象调用）。
 */
public enum SportType {
	PINGPONG(0, "pingpong", 11, Integer.MAX_VALUE),
	BADMINTON(1, "badminton", 21, 30),
	BILLIARDS(2, "billiards", 1, 1),
	VOLLEYBALL(3, "volleyball", io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig.INDOOR.points, Integer.MAX_VALUE),
	SOCCER(4, "soccer", 3, Integer.MAX_VALUE),
	HOCKEY(5, "hockey", 5, Integer.MAX_VALUE);

	public final int id;
	public final String pathName;
	public final int defaultTargetPoints;
	public final int winPointsCap;

	SportType(int id, String pathName, int defaultTargetPoints, int winPointsCap) {
		this.id = id;
		this.pathName = pathName;
		this.defaultTargetPoints = defaultTargetPoints;
		this.winPointsCap = winPointsCap;
	}

	public static SportType byId(int id) {
		for (SportType t : values()) {
			if (t.id == id) {
				return t;
			}
		}
		return PINGPONG;
	}

	public boolean isBadminton() {
		return this == BADMINTON;
	}

	public boolean isPingPong() {
		return this == PINGPONG;
	}

	public String translationKey() {
		return "sport.ballsports." + this.pathName;
	}
}
