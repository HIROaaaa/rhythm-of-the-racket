package io.github.hiroaaaa.ballsports.sport.baseball.core;

import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;

/** Maid model space in blocks: right, up, forward. The bat wraps around model Y = -1. */
public final class MaidBatPose {
	public static final float SCALE = 0.60F;
	private static final double KNOB = -6*SCALE/16, TIP = 24*SCALE/16;
	// 8-pixel head including hair, bat cross-section diagonal and a visible air gap.
	private static final double CLEARANCE = 0.46 + 0.091 + 0.025;
	public final V axis;
	public final float pitch, rightYaw, leftYaw;
	public final boolean carrying;

	private MaidBatPose(double azimuth, double elevation, double lift, double right, double left, boolean carry) {
		double a = Math.toRadians(azimuth), e = Math.toRadians(elevation);
		axis = new V(Math.sin(a)*Math.cos(e), Math.sin(e), Math.cos(a)*Math.cos(e));
		pitch = (float)Math.toRadians(-lift);
		rightYaw = (float)Math.toRadians(right);
		leftYaw = (float)Math.toRadians(left);
		carrying = carry;
	}

	public static MaidBatPose carry() {
		return new MaidBatPose(54,-29,19,28,0,true);
	}

	public static MaidBatPose swing(double x, double y, double tick) {
		double load = Batting.smooth(tick)*(1-Batting.smooth((tick-1)/2));
		double strike = Batting.smooth((tick-1)/2);
		double finish = Batting.smooth((tick-3)/3);
		double hold = 1-Batting.smooth((tick-8)/7);
		double through = (strike-finish)*hold, follow = finish*hold;
		double ready = 1-through-follow;
		double azimuth = (60+6*x)*ready + 8*load - 67*follow;
		double elevation = (40+7*y)*ready + 7*y*through + 34*follow;
		double lift = 61+9*y + 3*load - 10*through + 5*follow;
		return new MaidBatPose(azimuth,elevation,lift,
				-14+6*x+5*load-18*through-37*follow,48+5*x-13*through-27*follow,false);
	}

	/** Straight-arm fallback for a rig without an explicit hand locator. */
	public V wrist(double length, double shoulder) {
		double reach = -Math.sin(pitch)*length;
		return new V(shoulder+Math.sin(rightYaw)*reach,17.5/16-Math.cos(pitch)*length,Math.cos(rightYaw)*reach);
	}

	/** Translate along the nearest separating normal only if the actual animated hand needs it. */
	public V safeGrip(V hand, V head) {
		V relative = hand.add(head.scale(-1));
		double along = Math.max(KNOB, Math.min(TIP,-relative.dot(axis)));
		V nearest = relative.add(axis.scale(along));
		double distance = nearest.length();
		if (distance >= CLEARANCE) return hand;
		V normal = distance > 1e-8 ? nearest.scale(1/distance) : axis.cross(BaseballPhysics.UP).unit();
		return hand.add(normal.scale(CLEARANCE-distance));
	}
}
