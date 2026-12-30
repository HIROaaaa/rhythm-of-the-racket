package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import java.util.UUID;

public final class VolleyballMatchLogic {
    public enum Shot { TOSS, SERVE, BUMP, SET, SPIKE, BLOCK, DIVE_LEFT, DIVE_RIGHT }

    public static final int CANCEL_DIVE = 4;
    public static final int DIVE = 12, RECOVERY = 22;
    public static final int RALLY_IDLE_TIMEOUT_TICKS = 400;

    public static boolean rallyTimedOut(int age, int lastHit) {
        return age - lastHit > RALLY_IDLE_TIMEOUT_TICKS;
    }

    // Tightened cylindrical hit envelopes relative to actor center (X/Z) and eye Y.
    public static final double NORMAL_HIT_HORIZ_RADIUS = 1.55;
    public static final double NORMAL_HIT_MIN_DY = -1.65;
    public static final double NORMAL_HIT_MAX_DY = 1.45;
    public static final double SPIKE_HIT_HORIZ_RADIUS = 1.80;
    public static final double SPIKE_HIT_MIN_DY = -1.20;
    public static final double SPIKE_HIT_MAX_DY = 1.65;

    // Tightened dive-save envelope relative to player feet Y along horizontal dive direction.
    public static final double DIVE_CENTER_OFFSET = 0.80;
    public static final double DIVE_SAVE_RADIUS = 1.05;
    public static final double DIVE_MIN_Y = 0.0;
    public static final double DIVE_MAX_Y = 1.45;
    public static final double DIVE_MIN_DOT = -0.10;

    public static boolean inHitRange(double dx, double dyFromEye, double dz, boolean spike) {
        double maxH = spike ? SPIKE_HIT_HORIZ_RADIUS : NORMAL_HIT_HORIZ_RADIUS;
        double minY = spike ? SPIKE_HIT_MIN_DY : NORMAL_HIT_MIN_DY;
        double maxY = spike ? SPIKE_HIT_MAX_DY : NORMAL_HIT_MAX_DY;
        return dx * dx + dz * dz <= maxH * maxH + 1e-9 && dyFromEye >= minY - 1e-9 && dyFromEye <= maxY + 1e-9;
    }

    public static boolean inDiveSaveRange(double dx, double dyFromFeet, double dz, double dirX, double dirZ) {
        if (dyFromFeet < DIVE_MIN_Y - 1e-9 || dyFromFeet > DIVE_MAX_Y + 1e-9) {
            return false;
        }
        double dot = dx * dirX + dz * dirZ;
        if (dot < DIVE_MIN_DOT - 1e-9) {
            return false;
        }
        double ox = dx - dirX * DIVE_CENTER_OFFSET;
        double oz = dz - dirZ * DIVE_CENTER_OFFSET;
        return ox * ox + oz * oz <= DIVE_SAVE_RADIUS * DIVE_SAVE_RADIUS + 1e-9;
    }

    public static float diveYaw(int side, int forward) {
        return (float)(-.58*Math.toDegrees(Math.atan2(side,.35*Integer.signum(forward))));
    }

    public static float diveEnvelope(float progress) {
        float u = Math.max(0,Math.min(1,Math.min(progress/.35F,(1-progress)/.4F)));
        return u*u*(3-2*u);
    }

    public static int dive(boolean enabled, boolean active, boolean grounded, int remaining,
                           boolean jumpEdge, boolean left, boolean right) {
        if (!enabled || !active || !grounded || remaining > 0 || !jumpEdge || left == right) return 0;
        return left ? 1 : -1;
    }

    public static boolean ready(boolean toss, int elapsed) {
        return elapsed >= (toss ? 5 : 4);
    }

    public static Shot playerShot(boolean spike, boolean toss, boolean block, boolean overhead) {
        if (spike) return Shot.SPIKE;
        if (toss) return Shot.SERVE;
        if (block) return Shot.BLOCK;
        return overhead ? Shot.SET : Shot.BUMP;
    }

    public static final double DRAG = .992, GRAVITY = .038;

    public static final class Flight {
        public final double speed, lift;

        Flight(double speed, double lift) {
            this.speed = speed;
            this.lift = lift;
        }
    }

    /** Baseline contact needs lift to cross the tape. A downhill approach spike cannot reach it. */
    public static Flight spikeServe(double power, double pitch, double aboveTape) {
        double charge = Math.max(0,Math.min(1,power));
        double lift = .40 - .22*charge - .08*Math.max(-.7, Math.min(2, aboveTape));
        return new Flight(.48 + .51*charge, lift - .08*Math.max(-1,Math.min(1,pitch/60)));
    }

    public static Flight spike(double power, double pitch, double aboveTape) {
        // The HUD represents tier one as 1/9 and tier nine as full power.
        double total = .305 + 1.935*Math.max(0, Math.min(1, power));
        double steepness = Math.max(0, Math.min(1, aboveTape/2));
        double angle = Math.toRadians(6 + steepness*(6 + 20*Math.max(0, Math.min(1, pitch/60))));
        return new Flight(total*Math.cos(angle), -total*Math.sin(angle));
    }

    public static int substeps(double speed) {
        return Math.max(1,(int)Math.ceil(speed/.12));
    }

    public static boolean maidSpike(boolean airborne, double aboveTape) {
        return airborne && aboveTape > .2;
    }

    // Distances and incoming speed are positive towards the receiving team's court.
    public static boolean canBlock(Shot incoming, boolean opponent, boolean airborne,
                                   double actor, double ball, double aboveTape, double towards, double vy) {
        return opponent && airborne && actor >= 0 && actor <= 1.1 && Math.abs(ball) <= .35
                && aboveTape >= -.15 && towards > 0 && vy <= 0
                && incoming != Shot.TOSS && incoming != Shot.SERVE;
    }

    public static boolean legalContact(Shot shot, double actor, double ball, boolean block) {
        return actor >= 0 && (shot == Shot.BLOCK ? block : ball >= 0);
    }

    public static boolean canServe(UUID actor, UUID server, boolean playing, boolean live, long pause) {
        return actor.equals(server) && playing && !live && pause <= 0;
    }

    public static int openingTeam(int first, int games) {
        return (first + games) & 1;
    }
    public int side, touches;
    private UUID last;
    private boolean serving;

    public boolean isServeFlight() { return serving; }

    public String contact(UUID hitter, int team, Shot shot) {
        if (team != side) {
            last = null;
            touches = 0;
            side = team;
        }
        if (shot == Shot.BLOCK) {
            last = null;
        } else {
            if (hitter.equals(last)) return "double";
            if (++touches > 3) return "four";
            last = hitter;
        }
        serving = shot == Shot.SERVE;
        return null;
    }

    public static int rotate(int slot, int size, boolean gainedServe) {
        return gainedServe ? (slot + 1) % size : slot;
    }

    public static boolean won(int a, int b, int target) {
        return Math.max(a, b) >= target && Math.abs(a - b) >= 2;
    }

    public static int landing(int side, boolean crossed, boolean inside, double u) {
        return crossed && inside && side * u < 0 ? side : -side;
    }
}
