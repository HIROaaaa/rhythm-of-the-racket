package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Flight;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Surface;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import org.junit.jupiter.api.Test;

import static io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballHitResult.Kind.*;
import static io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.*;
import static io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType.*;
import static org.junit.jupiter.api.Assertions.*;

class BaseballPhysicsTest {
	private static final V AIM = new V(0, 0, 1);

	private V plate(BaseballPitchType type) {
		Flight f = pitch(type, 20, AIM);
		V p = ZERO;
		for (int i = 1; i <= 100; i++) {
			f = f.step();
			p = p.add(f.velocity.scale(DT));
			if (p.z >= 18.44) return new V(p.x, p.y, i * DT);
		}
		throw new AssertionError(type);
	}

	@Test
	void pitchesSeparateAtPlate() {
		V fast = plate(FASTBALL);
		assertTrue(fast.y - plate(CURVEBALL).y > 1.4);
		assertTrue(plate(SLIDER).x - fast.x > 0.55);
		assertTrue(plate(CHANGEUP).z - fast.z > 0.15);
		assertTrue(FASTBALL.speedAt(0) < FASTBALL.speedAt(10));
		assertEquals(35, FASTBALL.speedAt(200));
	}

	@Test
	void sweetSpotCarriesBeyondFence() {
		BaseballHitResult hit = hit(0, 0.29, 0, 40, 0, 0);
		assertEquals(HOME_RUN, hit.kind);
		assertTrue(hit.launchAngle >= 25 && hit.launchAngle <= 35);
		assertTrue(hit.exitVelocity > 48 && hit.backspin > 220);
		Flight f = hit.flight(AIM);
		V p = UP;
		for (int i = 0; i < 1200 && p.y > 0; i++) {
			f = f.step();
			p = p.add(f.velocity.scale(DT));
		}
		assertTrue(p.y <= 0);
		assertTrue(p.z > 120 && p.z < 190, "carry " + p.z);
	}

	@Test
	void contactAndTiming() {
		assertEquals(LINE_DRIVE, hit(0, 0, 0, 40, 0, 0).kind);
		assertEquals(GROUNDER, hit(0, -0.3, 0, 40, 0, 0).kind);
		assertEquals(POP_UP, hit(0, 0.7, 0, 40, 0, 0).kind);
		assertEquals(FOUL, hit(0.94, 0, 0, 40, 0, 0).kind);
		assertEquals(FOUL, hit(0, 0, -0.1, 40, 0, 0).kind);
		assertTrue(hit(0, 0, 0.1, 40, 0, 0).sprayAngle > 45);
		assertEquals(SWING_MISS, hit(0, 0, 0.13, 40, 0, 0).kind);
		assertEquals(SWING_MISS, hit(0.8, 0.8, 0, 40, 0, 0).kind);
		assertTrue(hit(0, 0, 0, 40, 200, 0).backspin > hit(0, 0, 0, 40, -200, 0).backspin);
	}

	@Test
	void sweptGloveOnlyInFront() {
		V incoming = AIM.scale(-3);
		assertTrue(canCatch(true, AIM.scale(2), incoming, AIM));
		assertFalse(canCatch(false, AIM.scale(2), incoming, AIM));
		assertFalse(canCatch(true, AIM.scale(-1), incoming, AIM));
		assertFalse(canCatch(true, AIM, AIM, AIM));
		assertFalse(canCatch(true, AIM.add(UP), incoming, AIM));
	}

	@Test
	void bounceAndRoll() {
		Flight impact = new Flight(new V(0, -10, 4), ZERO);
		assertTrue(impact.collide(UP, Surface.GRASS).velocity.y < impact.collide(UP, Surface.DIRT).velocity.y);
		assertTrue(impact.collide(UP, Surface.DIRT).velocity.y < impact.collide(UP, Surface.HARD).velocity.y);
		Flight roll = new Flight(AIM, ZERO).step();
		assertTrue(roll.collide(UP, Surface.GRASS).velocity.z < roll.collide(UP, Surface.HARD).velocity.z);
		for (int i = 0; i < 100; i++) roll = roll.collide(UP, Surface.HARD).step();
		assertEquals(0, roll.velocity.z);
	}
}
