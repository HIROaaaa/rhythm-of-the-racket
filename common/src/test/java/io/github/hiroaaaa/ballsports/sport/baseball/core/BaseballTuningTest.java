package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Flight;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class BaseballTuningTest {
	private static final V IN = new V(0,0,-1);
	private static final V START = new V(0.72,0.72,17.32);

	@Test
	void previewIsTheExactReleaseAndCannotSurviveReset() {
		Practice.Round round = new Practice.Round();
		for (BaseballPitchType type : BaseballPitchType.values()) for (int tier=0;tier<4;tier++) {
			V goal = Batting.zone(-0.64,0.58);
			Practice.Pitch preview = round.prepare(START,goal,type,tier,IN,16.78);
			assertNotNull(preview);
			Practice.Pitch fired = round.take();
			assertSame(preview,fired);
			assertSame(START,fired.start);
			assertSame(preview.flight.velocity,fired.flight.velocity);
			assertSame(preview.flight.spin,fired.flight.spin);
			V last = preview.samples.get(preview.samples.size()-1);
			V crossing = Practice.predict(fired.flight,IN,16.78).point;
			assertEquals(last.x,crossing.x);
			assertEquals(last.y,crossing.y);
			assertEquals(last.z,crossing.z);
			assertNull(round.take());
			round.prepare(START,goal,type,tier,IN,16.78);
			round.advance(false,0,60);
			assertNull(round.take());
			round.prepare(START,goal,type,tier,IN,16.78);
			round.cancel();
			assertNull(round.take());
			Practice.Pitch fresh = round.prepare(START,goal,BaseballPitchType.SLIDER,3,IN,16.78);
			assertNotSame(preview,fresh);
			assertEquals(BaseballPitchType.SLIDER,round.take().type);
		}
	}

	private static BaseballHitResult simulate(V start, Flight ball, int tier, Random random, boolean advanced) {
		Batting bat = new Batting();
		double dx = (random.nextDouble()*2-1)*Practice.aimError(tier);
		double dy = (random.nextDouble()*2-1)*Practice.aimError(tier);
		double delay = (random.nextDouble()*2-1)*Practice.timingError(tier);
		V p = start;
		double swing = Double.NaN;
		for (int tick=0;tick<32;tick++) {
			if (Double.isNaN(swing)) {
				Practice.Crossing cross = Practice.predict(ball,IN,p.z-0.54);
				if (cross == null) return null;
				V point = p.add(cross.point);
				double until = Practice.track(bat,tier,point.x,point.y,cross.ticks,advanced,dx,dy,delay);
				if (until<1) swing = tick+until-(advanced ? 1 : 0);
			}
			for (int i=0;i<BaseballPhysics.STEPS;i++) {
				ball = ball.step();
				V next = p.add(ball.velocity.scale(BaseballPhysics.DT));
				double phase = tick-swing+(double)i/BaseballPhysics.STEPS;
				if (!Double.isNaN(swing)) {
					Batting.Contact hit = bat.sweep(p,next,phase,1.0/BaseballPhysics.STEPS);
					// For a batter facing +Z the horizontal spin axis points along -X.
					if (hit != null) return BaseballPhysics.hit(hit.horizontal,hit.height,hit.timing,
							ball.velocity.length(),-ball.spin.x,ball.spin.y);
				}
				p = next;
			}
		}
		return null;
	}

	@Test
	void difficultyAcrossAllBreakingPitches() {
		int n = 1600;
		int previousHits=0, previousSweet=0, previousHomers=0, previousStrikes=0;
		for (int tier=0;tier<5;tier++) {
			Random random = new Random(3327);
			int hits=0, sweet=0, homers=0, strikes=0;
			double error=0;
			for (int i=0;i<n;i++) {
				BaseballPitchType type = BaseballPitchType.values()[i%4];
				V target = Batting.zone(2*random.nextDouble()-1,2*random.nextDouble()-1);
				V start = i%32<16 ? START : new V(0.72+Math.sin(i)*1.4,1.65,6.5+i%11);
				Flight incoming = Practice.aim(target.add(start.scale(-1)),type,Practice.speed((i/4)%4),(i/4)%4==3);
				BaseballHitResult h = simulate(start,incoming,tier,random,(i/32)%2==0);
				if (h != null && h.kind != BaseballHitResult.Kind.SWING_MISS && h.kind != BaseballHitResult.Kind.FOUL) {
					hits++;
					if (h.exitVelocity>=45 && Math.abs(h.sprayAngle)<15) sweet++;
					if (h.kind==BaseballHitResult.Kind.HOME_RUN) homers++;
				}
				double x = Practice.corner(2*random.nextDouble()-1);
				double y = Practice.corner(2*random.nextDouble()-1);
				V intended = Batting.zone(x,y);
				V goal = Batting.zone(x+(2*random.nextDouble()-1)*Practice.pitchSpread(tier),
						y+(2*random.nextDouble()-1)*Practice.pitchSpread(tier));
				V release = new V(0.44,1.65,17.56);
				Flight pitch = Practice.aim(goal.add(release.scale(-1)),type,Practice.pitchSpeed(tier),false);
				V plate = Practice.predict(pitch,IN,release.z-0.54).point.add(release);
				error += plate.add(intended.scale(-1)).length();
				if (Math.abs(plate.x-0.72)<=Batting.WIDTH && Math.abs(plate.y-1.1)<=Batting.HEIGHT) strikes++;
			}
			System.out.printf("tier %d / %d fair %d sweet %d HR %d strikes %d mean %.5fm%n",
					tier,n,hits,sweet,homers,strikes,error/n);
			if (tier==4) {
				assertTrue(hits>previousHits+10 && hits>=n*0.99);
				assertTrue(sweet>previousSweet+100 && sweet>=n*0.95);
				assertTrue(homers>previousHomers+150 && homers>=n*0.70);
				assertTrue(strikes>previousStrikes+50 && strikes==n && error/n<0.006);
			}
			assertTrue(hits>previousHits && sweet>previousSweet && homers>previousHomers && strikes>previousStrikes);
			previousHits=hits;
			previousSweet=sweet;
			previousHomers=homers;
			previousStrikes=strikes;
		}
	}
}
