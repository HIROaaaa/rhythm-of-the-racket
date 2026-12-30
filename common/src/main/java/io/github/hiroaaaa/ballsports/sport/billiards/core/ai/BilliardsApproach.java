package io.github.hiroaaaa.ballsports.sport.billiards.core.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** Table-local coordinates are in blocks. A route rebuild must not restart the stall deadline. */
public final class BilliardsApproach {
	public enum Action { MOVE, REPLAN, RECOVER }

	private long since = -1;
	private double x, z;
	private boolean replanned;

	public void reset() {
		since = -1;
		replanned = false;
	}

	public Action update(long now, double px, double pz) {
		if (since < 0 || Math.hypot(px - x, pz - z) >= 0.15) {
			since = now;
			x = px;
			z = pz;
			replanned = false;
		}
		if (now - since >= 70) return Action.RECOVER;
		if (!replanned && now - since >= 30) {
			replanned = true;
			return Action.REPLAN;
		}
		return Action.MOVE;
	}

	/** One bit per ten degrees, matching the recovery sweep across the -pi/pi boundary. */
	public static long standSector(double yaw) {
		return 1L << Math.floorMod(Math.round(yaw * 18 / Math.PI), 36L);
	}

	public static double[] nearest(double cx, double cz, double yaw, double scale, double halfL, double halfW,
			boolean rest, Predicate<double[]> usable) {
		double[] ideal = BilliardsMaidStateLogic.computeSafeStandLocalBlocks(cx, cz, yaw, scale, halfL, halfW, 0.85);
		if (usable.test(ideal)) return ideal;
		List<double[]> samples = new ArrayList<double[]>();
		for (double margin : new double[]{0.85, 0.80, 0.75, 1.05}) {
			for (int angle : new int[]{0, 5, -5, 10, -10, 15, -15, 20, -20}) {
				if ((angle == 0 && margin == 0.85) || (!rest && Math.abs(angle) > 15)) continue;
				samples.add(BilliardsMaidStateLogic.computeSafeStandLocalBlocks(cx, cz,
						yaw + Math.toRadians(angle), scale, halfL, halfW, margin));
			}
		}
		samples.sort(Comparator.comparingDouble(p -> Math.hypot(p[0] - ideal[0], p[1] - ideal[1])));
		for (double[] point : samples) if (usable.test(point)) return point;
		return null;
	}
}
