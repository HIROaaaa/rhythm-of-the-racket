package io.github.hiroaaaa.ballsports.sport.soccer.core;

/** Match-local sprint reserve. Use measured ground travel, never a held key against a wall. */
public final class SoccerStamina {
    private float energy = 100;
    private boolean tired;
    private int recoveryDelay;
    private double lastX = Double.NaN, lastZ;

    public void tick(double x, double z, boolean live, boolean sprinting, boolean carrying) {
        double speed = Math.hypot(x - lastX, z - lastZ) * 20;
        lastX = x;
        lastZ = z;
        if (!live || !Double.isFinite(speed) || speed > 16) {
            recoveryDelay = 0;
            recover(.55F);
        } else if (!tired && sprinting && speed > 5.1) {
            spend(carrying ? .56F : .44F);
        } else if (recoveryDelay > 0) {
            recoveryDelay--;
        } else {
            recover(speed < 1 ? .62F : speed < 4.8 ? .38F : .14F);
        }
    }

    public void spend(float amount) {
        energy = Math.max(0, energy - amount);
        recoveryDelay = 20;
        if (energy <= 0) tired = true;
    }

    private void recover(float amount) {
        energy = Math.min(100, energy + amount);
        if (energy >= 28) tired = false;
    }

    public boolean tired() { return tired; }
    public int percent() { return Math.round(energy); }
}
