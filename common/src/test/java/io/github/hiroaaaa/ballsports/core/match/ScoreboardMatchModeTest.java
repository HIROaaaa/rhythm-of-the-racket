package io.github.hiroaaaa.ballsports.core.match;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScoreboardMatchModeTest {
	@Test
	void repeatedlySwitchesFromNoRulesToBilliardsAndBack() {
		SportType sport = SportType.PINGPONG;
		int mode = 2;
		for (int round = 0; round < 5; round++) {
			sport = ScoreboardMatchMode.nextSport(sport);
			assertEquals(SportType.BADMINTON, sport);
			mode = ScoreboardMatchMode.onSportSwitch(sport, mode);
			assertEquals(0, mode);
			mode = ScoreboardMatchMode.nextMode(sport, ScoreboardMatchMode.nextMode(sport, mode));
			assertEquals(2, mode);

			sport = ScoreboardMatchMode.nextSport(sport);
			assertEquals(SportType.BILLIARDS, sport);
			mode = ScoreboardMatchMode.onSportSwitch(sport, mode);
			assertEquals(0, mode);
			mode = ScoreboardMatchMode.nextMode(sport, mode);
			assertEquals(1, mode);
			mode = ScoreboardMatchMode.nextMode(sport, mode);
			assertEquals(0, mode);

			sport = ScoreboardMatchMode.nextSport(sport);
			assertEquals(SportType.VOLLEYBALL, sport);
			assertEquals(0, ScoreboardMatchMode.nextMode(sport, 1));
			sport = ScoreboardMatchMode.nextSport(sport);
			assertEquals(SportType.SOCCER, sport);
			mode = ScoreboardMatchMode.onSportSwitch(sport, mode);
			assertEquals(ScoreboardMatchMode.SOCCER_3V3, mode);
			mode = ScoreboardMatchMode.nextMode(sport, mode);
			assertEquals(ScoreboardMatchMode.SOCCER_5V5, mode);
			mode = ScoreboardMatchMode.nextMode(sport, mode);
			assertEquals(ScoreboardMatchMode.SOCCER_PENALTY, mode);
			mode = ScoreboardMatchMode.nextMode(sport, mode);
			assertEquals(ScoreboardMatchMode.SOCCER_3V3, mode);
			sport = ScoreboardMatchMode.nextSport(sport);
			assertEquals(SportType.PINGPONG, sport);
			mode = ScoreboardMatchMode.onSportSwitch(sport, mode);
			assertEquals(0, mode);
			mode = ScoreboardMatchMode.nextMode(sport, ScoreboardMatchMode.nextMode(sport, mode));
			assertEquals(2, mode);
		}
	}

	@Test
	void normalizesLegacyBilliardsNoRulesAndInvalidModesOnLoad() {
		assertEquals(0, ScoreboardMatchMode.normalize(SportType.BILLIARDS, 2));
		assertEquals(0, ScoreboardMatchMode.normalize(SportType.BILLIARDS, 7));
		assertEquals(0, ScoreboardMatchMode.normalize(SportType.BADMINTON, -1));
		assertEquals(1, ScoreboardMatchMode.normalize(SportType.BILLIARDS, 1));
		assertEquals(2, ScoreboardMatchMode.normalize(SportType.PINGPONG, 2));
		assertEquals(2, ScoreboardMatchMode.normalize(SportType.BADMINTON, 2));
		assertEquals(0, ScoreboardMatchMode.nextMode(SportType.BILLIARDS, 2));
		assertEquals(0, ScoreboardMatchMode.normalize(SportType.SOCCER, -1));
		assertEquals(0, ScoreboardMatchMode.normalize(SportType.SOCCER, 9));
		assertEquals(1, ScoreboardMatchMode.normalize(SportType.SOCCER, 1));
		assertEquals(2, ScoreboardMatchMode.normalize(SportType.SOCCER, 2));
	}
}
