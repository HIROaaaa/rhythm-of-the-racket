package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Flight;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice.Motion.Phase;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice.Round.Event;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PracticeTest {
	@Test
	void twoBeepsAtTenTickSpacingThenExactlyOneRound() {
		for (int interval : Practice.INTERVALS) for (int limit : Practice.LIMITS) {
			Practice.Round round = new Practice.Round();
			for (int i=0; i<100; i++) assertEquals(Event.WAIT,round.advance(false,limit,interval));
			int n = limit == 0 ? 14 : limit;
			for (int t=0; t<=20+n*interval; t++) {
				Event e = round.advance(true,limit,interval);
				if (t == 20+n*interval && limit != 0) assertEquals(Event.END,e);
				else if (limit == 0 || t < n*interval) {
					int phase = t%interval;
					assertEquals(phase == 0 || phase == 10 ? Event.BEEP : phase == 20 ? Event.FIRE : Event.WAIT,e);
				} else assertEquals(Event.WAIT,e);
			}
			assertEquals(limit == 0 ? n+1 : limit, round.pitches);
		}
	}

	@Test
	void allMachinePitchesConvergeOnSpreadAcrossStrikeZone() {
		double depth = Practice.MACHINE-0.68-0.54;
		Set<Integer> locations = new HashSet<>();
		for (int tier=0; tier<4; tier++) for (BaseballPitchType type : BaseballPitchType.values()) {
			for (int ix=-1; ix<=1; ix++) for (int iy=-1; iy<=1; iy++) {
				V offset = Practice.scatter(ix,iy,tier);
				assertTrue(Math.abs(offset.x)<=Batting.WIDTH && Math.abs(offset.y)<=Batting.HEIGHT);
				V goal = offset.add(new V(0,1.1-0.72,depth));
				Flight flight = Practice.aim(goal,type,Practice.speed(tier),tier==3);
				assertNotNull(flight);
				Practice.Crossing cross = Practice.predict(flight,new V(0,0,1),depth);
				assertNotNull(cross);
				assertEquals(goal.x,cross.point.x,0.012);
				assertEquals(goal.y,cross.point.y,0.012);
				locations.add((int)Math.round(cross.point.x*100)*1000+(int)Math.round(cross.point.y*100));
			}
		}
		assertTrue(locations.size()>=30);
	}

	@Test
	void cageClearanceAndPlateAlignment() {
		assertEquals(13, Practice.HALF*2+1);
		assertEquals(32, Practice.WALL-Practice.BACK+1);
		assertEquals(21, Practice.ROOF+1);
		assertTrue(Practice.BACK <= -5 && Practice.MACHINE < Practice.WALL);
		V plate = new V(-0.72,0,0).add(Batting.zone(0,0));
		assertEquals(0,plate.x,1e-8);
		Flight drive = BaseballPhysics.hit(0,0.29,0,38,0,0).flight(new V(0,0,1));
		Practice.Crossing wall = Practice.predict(drive,new V(0,0,1),Practice.WALL-0.5-plate.z);
		assertNotNull(wall);
		double y = wall.point.y+plate.y;
		assertTrue(y>=10 && y<13,"height at wall "+y);
		assertTrue(y < Practice.ROOF-1);
	}

	@Test
	void onlyUninterruptedHitsQualify() {
		assertTrue(Practice.homer(true,true,true,22,12));
		assertFalse(Practice.homer(false,true,true,22,25));
		assertFalse(Practice.homer(true,false,true,22,30));
		assertTrue(Practice.homer(true,true,false,110,30));
		assertFalse(Practice.homer(true,true,false,109,30));
		assertFalse(Practice.homer(true,true,false,125,42));
	}

	@Test
	void mustWalkThenSettleAndWindUpBeforePitch() {
		Practice.Motion m = new Practice.Motion();
		for (int i=0; i<100; i++) assertEquals(Phase.WALK,m.advance(false,true,true,4));
		for (int i=0; i<4; i++) assertEquals(Phase.WALK,m.advance(true,false,false,4));
		assertEquals(Phase.READY,m.advance(true,false,false,4));
		assertEquals(Phase.READY,m.advance(true,true,false,4));
		for (int i=1;i<Practice.WINDUP;i++) assertEquals(Phase.WINDUP,m.advance(true,true,true,4));
		assertEquals(Phase.RELEASE,m.advance(true,true,true,4));
		for (int i=0;i<Practice.RECOVERY;i++) assertEquals(Phase.FOLLOW,m.advance(true,true,true,4));
		assertEquals(Phase.REST,m.advance(true,true,true,4));
		assertEquals(Phase.WALK,m.advance(false,true,true,4));
		assertEquals(0,m.tick);
	}

	@Test
	void fiveTiersIncreaseSpeedAccuracyAndPitchVariety() {
		int previous = 0;
		for (int tier=0;tier<5;tier++) {
			int breaks = 0;
			for (int i=0;i<100;i++) if (Practice.pitchType(tier,i/100.0)!=0) breaks++;
			assertTrue(breaks > previous);
			previous = breaks;
			if (tier==0) continue;
			assertTrue(Practice.pitchSpeed(tier)>Practice.pitchSpeed(tier-1));
			assertTrue(Practice.pitchSpread(tier)<Practice.pitchSpread(tier-1));
			assertTrue(Practice.timingError(tier)<Practice.timingError(tier-1));
			assertTrue(Practice.aimError(tier)<Practice.aimError(tier-1));
		}
	}
}
