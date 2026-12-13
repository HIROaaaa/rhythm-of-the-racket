package io.github.hiroaaaa.ballsports.sport.billiards.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BilliardsPlayerStanceTest {
	@Test
	void cueAndBothArmsStayOutsideTheTorsoAtHorizontalAndRaisedAngles() {
		for (boolean leftHanded : new boolean[]{false, true}) {
			for (double elevation : new double[]{0, 0.38, 0.85, Math.PI / 2}) {
				for (double aimYaw : new double[]{-0.39, 0, 0.39}) {
					for (double pullback : new double[]{0.0, 6.0}) {
						assertClear(elevation, aimYaw, pullback, leftHanded, false);
						assertClear(elevation, aimYaw, pullback, leftHanded, true);
					}
				}
			}
		}
	}

	@Test
	void bridgeReachesForwardAndDownToAnAvailableTableContact() {
		BilliardsPlayerStance.Point tip = new BilliardsPlayerStance.Point(0.0, 8.0, -27.0);
		BilliardsPlayerStance.Point butt = new BilliardsPlayerStance.Point(0.0, 8.0, -1.4);
		BilliardsPlayerStance.Point rear = new BilliardsPlayerStance.Point(-1.6, 8.7, -6.5);
		BilliardsPlayerStance.Point front = new BilliardsPlayerStance.Point(1.6, 8.7, -21.0);
		BilliardsPlayerStance.Result pose = BilliardsPlayerStance.solve(tip, butt, rear, front,
				0.0, 0.0, false, false, 1.0);
		assertEquals(front.x, pose.bridge.hand.x, 1e-9);
		assertEquals(front.y, pose.bridge.hand.y, 1e-9);
		assertEquals(front.z, pose.bridge.hand.z, 1e-9);
		assertTrue(pose.bridge.hand.z < pose.bridge.shoulder.z);
		assertTrue(pose.bridge.hand.y > pose.bridge.shoulder.y);
		assertTrue(pose.toTorso(pose.rear.hand).x < -4.25);
	}

	private static void assertClear(double elevation, double aimYaw, double pullback,
									boolean leftHanded, boolean rest) {
		BilliardsPlayerStance.Point back = new BilliardsPlayerStance.Point(
				Math.sin(aimYaw) * Math.cos(elevation), -Math.sin(elevation),
				Math.cos(aimYaw) * Math.cos(elevation));
		BilliardsPlayerStance.Point contact = new BilliardsPlayerStance.Point(0.0, 8.0, -26.0);
		BilliardsPlayerStance.Point tip = contact.add(back.multiply(pullback));
		BilliardsPlayerStance.Point butt = tip.add(back.multiply(25.6));
		BilliardsPlayerStance.Point rear = tip.add(back.multiply(20.5));
		BilliardsPlayerStance.Point front = contact.add(back.multiply(6.0));
		BilliardsPlayerStance.Result pose = BilliardsPlayerStance.solve(
				tip, butt, rear, front, aimYaw, elevation, leftHanded, rest, 1.0);
		double sign = leftHanded ? 1.0 : -1.0;
		assertTrue(sign * pose.toTorso(tip).x > 4.7);
		assertTrue(sign * pose.toTorso(butt).x > 4.7);
		assertFalse(entersTorso(pose, tip, butt), "cue at " + elevation);
		assertFalse(entersTorso(pose, pose.bridge.shoulder, pose.bridge.hand), "bridge at " + elevation);
		assertFalse(entersTorso(pose, pose.rear.shoulder, pose.rear.hand), "rear arm at " + elevation);
	}

	private static boolean entersTorso(BilliardsPlayerStance.Result pose,
									   BilliardsPlayerStance.Point start, BilliardsPlayerStance.Point end) {
		BilliardsPlayerStance.Point a = pose.toTorso(start);
		BilliardsPlayerStance.Point line = pose.toTorso(end).subtract(a);
		double[] from = {a.x, a.y, a.z};
		double[] delta = {line.x, line.y, line.z};
		double[] low = {-4.25, -0.25, -2.25};
		double[] high = {4.25, 12.25, 2.25};
		double entry = 0.0;
		double exit = 1.0;
		for (int axis = 0; axis < 3; axis++) {
			if (Math.abs(delta[axis]) < 1e-9) {
				if (from[axis] < low[axis] || from[axis] > high[axis]) {
					return false;
				}
			} else {
				double t0 = (low[axis] - from[axis]) / delta[axis];
				double t1 = (high[axis] - from[axis]) / delta[axis];
				entry = Math.max(entry, Math.min(t0, t1));
				exit = Math.min(exit, Math.max(t0, t1));
			}
		}
		return entry <= exit;
	}
}
