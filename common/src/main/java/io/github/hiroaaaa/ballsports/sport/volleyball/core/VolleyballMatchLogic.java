package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import java.util.UUID;

public final class VolleyballMatchLogic {
    public enum Shot { TOSS, SERVE, BUMP, SET, SPIKE, BLOCK, DIVE_LEFT, DIVE_RIGHT }

    public static final int DIVE = 12, RECOVERY = 22;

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

    public static double speed(boolean spike, boolean high, double power) {
        return spike ? (high ? 1.08 : .85) + .4*power : .25 + .36*power;
    }

    public static double lift(boolean spike, boolean high, double power) {
        return spike ? (high ? -.27-.22*power : -.06) : .44+.12*power;
    }

    public static final double DRAG = .992, GRAVITY = .038;

    public static final class Flight {
        public final double speed, lift;

        private Flight(double speed, double lift) {
            this.speed = speed;
            this.lift = lift;
        }
    }

    // Discrete drag and gravity use the same move-then-accelerate order as the ball.
    public static Flight attack(double distance, double rise, double netFraction, double netRise, double maxSpeed) {
        for (int ticks=3; ticks<=32; ticks++) {
            double run = (1-Math.pow(DRAG,ticks))/(1-DRAG);
            double speed = distance/run;
            double lift = (rise+GRAVITY*(ticks-run)/(1-DRAG))/run;
            if (speed>maxSpeed || lift<-.85) continue;
            double toNet = run*netFraction;
            double time = Math.log(1-toNet*(1-DRAG))/Math.log(DRAG);
            if (lift*toNet-GRAVITY*(time-toNet)/(1-DRAG) >= netRise)
                return new Flight(speed,lift);
        }
        // Below the tape and too close to clear it, allow a genuine net fault.
        return new Flight(maxSpeed,.18);
    }

    public static boolean canServe(UUID actor, UUID server, boolean playing, boolean live, long pause) {
        return actor.equals(server) && playing && !live && pause <= 0;
    }

    public static int openingTeam(int first, int games) {
        return (first + games) & 1;
    }
    public int side, touches;
    private UUID last;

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
