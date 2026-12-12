package io.github.hiroaaaa.ballsports.sport.billiards.core.physics;

/** Per-table tick mix. Reserve headroom even when a break saturates both voices. */
public final class BilliardsImpactAudio {
	private double first;
	private double second;

	public void clear() {
		first = second = 0;
	}

	public void record(double speed) {
		if (!Double.isFinite(speed) || speed < 0.015) {
			return;
		}
		if (speed > first) {
			second = first;
			first = speed;
		} else if (speed > second) {
			second = speed;
		}
	}

	public int size() {
		return second > 0 ? 2 : first > 0 ? 1 : 0;
	}

	public double speed(int voice) {
		return voice == 0 ? first : second;
	}

	private static float intensity(double speed) {
		return (float) Math.sqrt(Math.min(1, speed / 8));
	}

	public float volume(int voice) {
		return (voice == 0 ? 0.68F : 0.29F) * intensity(speed(voice));
	}

	public static float pitch(double speed) {
		return 0.95F + 0.1F * intensity(speed);
	}

	public static float cueVolume(double power) {
		return 0.06F + 0.78F * (float) Math.pow(Math.min(1, Math.max(0, power)), 0.65);
	}
}
