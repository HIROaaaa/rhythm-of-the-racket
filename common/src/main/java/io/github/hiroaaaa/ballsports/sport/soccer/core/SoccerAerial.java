package io.github.hiroaaaa.ballsports.sport.soccer.core;

/** Ball centre heights in metres. Jump impulses are entity blocks/tick, ball velocities m/s. */
public final class SoccerAerial {
    public enum Strike { GROUND, HEADER, VOLLEY, FLYING_KICK, MISS }
    public enum Reception { NONE, THIGH, CHEST, HEAD }

    public static Reception reception(double height, double range, double verticalSpeed, boolean front) {
        if (!front || range > .86 || verticalSpeed > 2 || height < .60 || height > 2.05) return Reception.NONE;
        return height >= 1.45 ? Reception.HEAD : height >= .98 ? Reception.CHEST : Reception.THIGH;
    }

    public enum Phase { TAKEOFF, AIRBORNE, CONTACT, RECOVERY }
    public static final double JUMP = .46;

    private SoccerAerial() {}

    public static Strike classify(double above, double local, double distance, boolean front,
                                  boolean grounded, boolean header, float charge) {
        if (header) return front && distance <= 1.35 && local >= 1.45 && local <= 2.35
                ? Strike.HEADER : Strike.MISS;
        if (grounded && local >= .55 && local < 1.15) return distance <= 1.55 ? Strike.VOLLEY : Strike.MISS;
        if (above >= .95 && above <= 2.35 && front && distance <= 2.35 && (!grounded || charge >= .65F)) {
            return Strike.FLYING_KICK;
        }
        if (local >= 1.45 && local <= 2.35 && front && distance <= 1.35) return Strike.HEADER;
        return local < 1.15 ? Strike.GROUND : Strike.MISS;
    }

    public static double jumpVelocity(boolean grounded, double current) {
        return grounded ? JUMP : current;
    }

    public static Phase phase(int elapsed, boolean grounded, boolean struck) {
        if (struck || elapsed > 7 || grounded && elapsed > 1) return Phase.RECOVERY;
        if (elapsed == 0) return Phase.TAKEOFF;
        return grounded || elapsed < 2 ? Phase.AIRBORNE : Phase.CONTACT;
    }

    public static boolean contact(double above, double local, double distance, boolean front) {
        return front && above >= .95 && above <= 2.35 && local >= .18 && local <= 1.38 && distance <= 1.32;
    }

    public static double chance(int tier) {
        return tier == 4 ? .96 : tier == 3 ? .76 : tier == 2 ? .46 : tier == 1 ? .08 : .01;
    }

    /** Predict the earliest foot intercept, with a vanilla jump and a stationary takeoff point. */
    public static int arrival(SoccerPhysics.BallState incoming, SoccerFieldSpec field, double u, double w) {
        SoccerPhysics.BallState b = incoming.copy();
        double feet = 0, vy = JUMP;
        for (int t = 1; t <= 6; t++) {
            feet += vy;
            vy = (vy - .08) * .98;
            for (int j = 0; j < 8; j++) SoccerPhysics.stepFastForward(b, field, SoccerPhysics.TICK_DT / 8);
            if (b.onGround || b.y <= field.ballRadius) break;
            if (t >= 2 && contact(b.y, b.y - feet, Math.hypot(b.u - u, b.w - w), true)) return t;
        }
        return -1;
    }
}
