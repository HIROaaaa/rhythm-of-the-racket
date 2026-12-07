package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

/**
 * Mutable per-ball physics state in table-local coordinates.
 */
public final class BallState {

	private final BallId id;
	private double x;
	private double z;
	private double vx;
	private double vz;
	private double spinTop;
	private double spinSide;
	private double spinDirX;
	private double spinDirZ;
	private boolean pocketed;
	private int pocketId;

	public BallState(BallId id, double x, double z) {
		this.id = id;
		this.x = x;
		this.z = z;
		this.spinDirX = 1.0;
		this.spinDirZ = 0.0;
		this.pocketId = -1;
	}

	private BallState(BallState src) {
		this.id = src.id;
		this.x = src.x;
		this.z = src.z;
		this.vx = src.vx;
		this.vz = src.vz;
		this.spinTop = src.spinTop;
		this.spinSide = src.spinSide;
		this.spinDirX = src.spinDirX;
		this.spinDirZ = src.spinDirZ;
		this.pocketed = src.pocketed;
		this.pocketId = src.pocketId;
	}

	public BallState copy() {
		return new BallState(this);
	}

	public BallId id() {
		return this.id;
	}

	public double x() {
		return this.x;
	}

	public double z() {
		return this.z;
	}

	public double vx() {
		return this.vx;
	}

	public double vz() {
		return this.vz;
	}

	public double spinTop() {
		return this.spinTop;
	}

	public double spinSide() {
		return this.spinSide;
	}

	public double spinDirX() {
		return this.spinDirX;
	}

	public double spinDirZ() {
		return this.spinDirZ;
	}

	public boolean isPocketed() {
		return this.pocketed;
	}

	public int pocketId() {
		return this.pocketId;
	}

	public void setPosition(double x, double z) {
		this.x = x;
		this.z = z;
	}

	public void setVelocity(double vx, double vz) {
		this.vx = vx;
		this.vz = vz;
	}

	public void setSpinTop(double spinTop) {
		this.spinTop = spinTop;
	}

	public void setSpinSide(double spinSide) {
		this.spinSide = spinSide;
	}

	public void setSpinDirection(double dx, double dz) {
		double len = Math.hypot(dx, dz);
		if (len > 1.0e-9) {
			this.spinDirX = dx / len;
			this.spinDirZ = dz / len;
		}
	}

	public double speed() {
		return Math.hypot(this.vx, this.vz);
	}

	public boolean isMoving(double speedEps, double spinEps, double ballRadius) {
		if (this.pocketed) {
			return false;
		}
		return speed() >= speedEps
				|| Math.abs(this.spinTop) * ballRadius >= speedEps
				|| Math.abs(this.spinSide) >= spinEps;
	}

	public void stop() {
		this.vx = 0.0;
		this.vz = 0.0;
		this.spinTop = 0.0;
		this.spinSide = 0.0;
	}

	public void markPocketed(int pocketId) {
		this.pocketed = true;
		this.pocketId = pocketId;
		stop();
	}

	public void placeOnTable(double x, double z) {
		this.x = x;
		this.z = z;
		this.pocketed = false;
		this.pocketId = -1;
		stop();
	}
}
