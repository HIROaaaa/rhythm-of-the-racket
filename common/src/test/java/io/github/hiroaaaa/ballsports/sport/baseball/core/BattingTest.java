package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BattingTest {
	@Test
	void stanceLocksOnlyBodyAndExitsOnSlotOrUnsafePlayer() {
		Batting b = new Batting();
		assertFalse(b.active);
		b.enter(170, 2);
		assertTrue(b.check(true, 2));
		assertEquals(250, b.bodyLockYaw);
		assertEquals(170, b.head(170));
		assertEquals(190, b.head(-170));
		assertEquals(162, b.head(140));
		assertEquals(336, b.head(-10));
		for (int i = -720; i <= 720; i++) {
			assertTrue(Math.abs(b.head(i) - 250) <= 88);
			assertEquals(250, b.bodyLockYaw);
		}
		assertFalse(b.check(true, 3));
		assertFalse(b.check(true, 2));
		b.enter(0, 2);
		assertFalse(b.check(false, 2));
	}

	@Test
	void movementAcceleratesCoastsAndStopsAtEdges() {
		Batting b = new Batting();
		b.enter(0, 0);
		b.steer(-1, 1);
		float first = b.aimY;
		b.steer(-1, 1);
		assertTrue(b.aimY > 2*first);
		float before = b.aimY;
		b.steer(0, 0);
		assertTrue(b.aimY > before && b.aimY < before + first);
		for (int i = 0; i < 30; i++) b.steer(0, 0);
		float hold = b.aimY;
		b.steer(0, 0);
		assertEquals(hold, b.aimY);
		assertEquals(-hold, b.aimX);
		for (int i = 0; i < 30; i++) b.steer(1, -1);
		assertEquals(1, b.aimX);
		assertEquals(-1, b.aimY);
		assertEquals(0, Batting.limit(Float.NaN));
	}

	private BaseballHitResult cross(double time, double height) {
		Batting b = new Batting();
		V before = Batting.pose(0, 0, time-0.1, 1).sweet.add(new V(0, height, 0.36));
		V after = Batting.pose(0, 0, time+0.1, 1).sweet.add(new V(0, height, -0.36));
		Batting.Contact hit = b.sweep(before, after, time-0.1, 0.2);
		assertNotNull(hit);
		return BaseballPhysics.hit(hit.horizontal, hit.height, hit.timing, 40, 0, 0);
	}

	@Test
	void sweptWindowMapsTimeAndHeight() {
		assertEquals(BaseballHitResult.Kind.HOME_RUN, cross(3, 0.054).kind);
		assertEquals(BaseballHitResult.Kind.GROUNDER, cross(3, -0.05).kind);
		assertTrue(cross(3.9, 0).sprayAngle < 0);
		assertTrue(cross(2.1, 0).sprayAngle > 0);
		Batting b = new Batting();
		V target = Batting.zone(0, 0);
		V start = target.add(new V(0, 0, 0.3));
		V end = target.add(new V(0, 0, -0.3));
		assertNotNull(b.sweep(start, end, 2.9, 0.2));
		assertNull(b.sweep(end, start, 2.9, 0.2));
		assertNull(b.sweep(start, end, 0, 0.2));
		assertNull(b.sweep(start, end, 5, 0.2));
		b.aimY = 1;
		assertNull(b.sweep(start, end, 2.9, 0.2));
	}

	@Test
	void bothViewsShareFiniteGripAndElbowsThroughoutSwing() {
		for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) {
			assertEquals(0, Batting.pose(x,y,3,1).sweet.add(Batting.zone(x,y).scale(-1)).length(), 1e-8);
			for (int i = 0; i <= 150; i++) for (int step = 0; step <= 4; step++) {
				double blend = step / 4.0;
				Batting.Pose p = Batting.pose(x,y,i/10.0,blend);
				assertEquals(1, p.axis.length(), 1e-8);
				assertTrue(Double.isFinite(p.turn + p.pivot + p.crouch + p.sweet.length()));
				for (boolean right : new boolean[] {false,true}) {
					V[] arm = p.arm(right, Math.toRadians(80), blend);
					for (V point : arm) assertTrue(Double.isFinite(point.length()));
					if (step == 4) assertEquals(0, arm[2].add(p.hand(right).scale(-1)).length(), 1e-8);
				}
			}
			assertEquals(0, Batting.pose(x,y,15,1).turn, 1e-8);
			assertEquals(0, Batting.pose(x,y,0,1).grip.add(Batting.pose(x,y,15,1).grip.scale(-1)).length(), 1e-8);
		}
	}
}
