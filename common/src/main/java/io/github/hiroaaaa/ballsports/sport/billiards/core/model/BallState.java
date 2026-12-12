package io.github.hiroaaaa.ballsports.sport.billiards.core.model;

/**
 * Mutable per-ball physics state in table-local coordinates.
 */
public final class BallState {

	/** Removed from play without entering a numbered pocket. */
	public static final int OFF_TABLE = -2;

	private final BallId id;
	private double x;
	private double z;
	private double y;
	private double vy;
	private double vx;
	private double vz;
	private double spinTop;
	private double spinSide;
	private double spinDirX;
	private double spinDirZ;
	private double rotationX;
	private double rotationY;
	private double rotationZ;
	private double rotationW = 1.0;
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
		this.y = src.y;
		this.vy = src.vy;
		this.vx = src.vx;
		this.vz = src.vz;
		this.spinTop = src.spinTop;
		this.spinSide = src.spinSide;
		this.spinDirX = src.spinDirX;
		this.spinDirZ = src.spinDirZ;
		this.rotationX = src.rotationX;
		this.rotationY = src.rotationY;
		this.rotationZ = src.rotationZ;
		this.rotationW = src.rotationW;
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

	/** Height above the center of a ball resting on the cloth, in meters. */
	public double y() {
		return this.y;
	}

	public double vy() {
		return this.vy;
	}

	public void setVerticalMotion(double y, double vy) {
		this.y = Math.max(0.0, y);
		this.vy = vy;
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

	public double angularX() {
		return this.spinDirZ * this.spinTop;
	}

	public double angularY() {
		return this.spinSide;
	}

	public double angularZ() {
		return -this.spinDirX * this.spinTop;
	}

	public double rotationX() {
		return this.rotationX;
	}

	public double rotationY() {
		return this.rotationY;
	}

	public double rotationZ() {
		return this.rotationZ;
	}

	public double rotationW() {
		return this.rotationW;
	}

	public void setRotation(double x, double y, double z, double w) {
		double norm = Math.sqrt(x * x + y * y + z * z + w * w);
		if (Double.isFinite(norm) && norm > 1.0e-9) {
			this.rotationX = x / norm;
			this.rotationY = y / norm;
			this.rotationZ = z / norm;
			this.rotationW = w / norm;
		}
	}

	public void advanceRotation(double dt) {
		double ax = angularX();
		double ay = angularY();
		double az = angularZ();
		double speed = Math.sqrt(ax * ax + ay * ay + az * az);
		if (speed <= 1.0e-9) {
			return;
		}
		double halfAngle = speed * dt * 0.5;
		double scale = Math.sin(halfAngle) / speed;
		double x = ax * scale;
		double y = ay * scale;
		double z = az * scale;
		double w = Math.cos(halfAngle);
		setRotation(
				w * rotationX + x * rotationW + y * rotationZ - z * rotationY,
				w * rotationY - x * rotationZ + y * rotationW + z * rotationX,
				w * rotationZ + x * rotationY - y * rotationX + z * rotationW,
				w * rotationW - x * rotationX - y * rotationY - z * rotationZ);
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
		return this.y > 0.0 || Math.abs(this.vy) >= speedEps || speed() >= speedEps
				|| Math.abs(this.spinTop) * ballRadius >= speedEps
				|| Math.abs(this.spinSide) >= spinEps;
	}

	public void stop() {
		setVerticalMotion(0.0, 0.0);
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
