package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PaddlePhysicsProfile;

import java.util.Objects;

/**
 * Dual-sided custom paddle configuration: blade + red forehand rubber + black backhand rubber + activeSide (0/1).
 * Persisted via 1.20.1 ItemStack NBT in {@link io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem}.
 */
public final class PaddleConfig {

	public static final int SIDE_FOREHAND_RED = 0;
	public static final int SIDE_BACKHAND_BLACK = 1;

	public static final PaddleConfig DEFAULT = new PaddleConfig(
			BladeType.VISCARIA, RubberType.INVERTED, RubberType.INVERTED, SIDE_FOREHAND_RED);

	private final BladeType blade;
	private final RubberType forehandRubber;
	private final RubberType backhandRubber;
	private final int activeSide;

	public PaddleConfig(BladeType blade, RubberType forehandRubber, RubberType backhandRubber, int activeSide) {
		this.blade = blade != null ? blade : BladeType.VISCARIA;
		this.forehandRubber = forehandRubber != null ? forehandRubber : RubberType.INVERTED;
		this.backhandRubber = backhandRubber != null ? backhandRubber : RubberType.INVERTED;
		this.activeSide = (activeSide & 1);
	}

	public BladeType blade() {
		return this.blade;
	}

	public RubberType forehandRubber() {
		return this.forehandRubber;
	}

	public RubberType backhandRubber() {
		return this.backhandRubber;
	}

	public int activeSide() {
		return this.activeSide;
	}

	public boolean isBackhandSideActive() {
		return this.activeSide == SIDE_BACKHAND_BLACK;
	}

	public RubberType activeRubber() {
		return isBackhandSideActive() ? this.backhandRubber : this.forehandRubber;
	}

	public RubberType inactiveRubber() {
		return isBackhandSideActive() ? this.forehandRubber : this.backhandRubber;
	}

	/**
	 * Resolves which rubber sheet faces the ball for a forehand vs backhand stroke,
	 * respecting whether the paddle is currently twiddled ({@link #activeSide}).
	 */
	public RubberType rubberForStroke(boolean backhandShot) {
		return backhandShot ? inactiveRubber() : activeRubber();
	}

	/** Swaps the active hitting face (0 <-> 1) when twiddling (B key). */
	public PaddleConfig twiddled() {
		return new PaddleConfig(this.blade, this.forehandRubber, this.backhandRubber, this.activeSide ^ 1);
	}

	/** Replaces the rubber on the currently active side while preserving the blade & opposite side. */
	public PaddleConfig withRubberOnActiveSide(RubberType nextRubber) {
		RubberType replacement = nextRubber != null ? nextRubber : RubberType.INVERTED;
		if (isBackhandSideActive()) {
			return new PaddleConfig(this.blade, this.forehandRubber, replacement, this.activeSide);
		}
		return new PaddleConfig(this.blade, replacement, this.backhandRubber, this.activeSide);
	}

	/** Resolves static default profile for tooltips, tests, and AI baselines. */
	public PaddlePhysicsProfile resolveBaseProfile() {
		return this.blade.buildProfile(activeRubber(), 0.55, false, false, false, false, false, 0.35);
	}

	/** Resolves dynamic situational profile taking swing type, power, distance, and incoming speed into account. */
	public PaddlePhysicsProfile resolveProfile(double power,
											   boolean isLoop,
											   boolean isDrive,
											   boolean isPush,
											   boolean isChop,
											   boolean isFarTable,
											   double incomingSpeed) {
		return this.blade.buildProfile(activeRubber(), power, isLoop, isDrive, isPush, isChop, isFarTable, incomingSpeed);
	}

	/** Resolves situational profile for a specific forehand/backhand stroke face (respecting twiddle state). */
	public PaddlePhysicsProfile resolveProfileForHand(boolean backhandShot,
													  double power,
													  boolean isLoop,
													  boolean isDrive,
													  boolean isPush,
													  boolean isChop,
													  boolean isFarTable,
													  double incomingSpeed) {
		return this.blade.buildProfile(rubberForStroke(backhandShot), power, isLoop, isDrive, isPush, isChop, isFarTable, incomingSpeed);
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		if (!(obj instanceof PaddleConfig)) {
			return false;
		}
		PaddleConfig other = (PaddleConfig) obj;
		return this.activeSide == other.activeSide
				&& this.blade == other.blade
				&& this.forehandRubber == other.forehandRubber
				&& this.backhandRubber == other.backhandRubber;
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.blade, this.forehandRubber, this.backhandRubber, this.activeSide);
	}
}
