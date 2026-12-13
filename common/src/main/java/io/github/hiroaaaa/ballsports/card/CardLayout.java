package io.github.hiroaaaa.ballsports.card;

public enum CardLayout {
    SQUARE(0x166954), OVAL(0x184467), PARTY(0x762954), DEALER(0x176d72);

    public final int felt;
    CardLayout(int felt) { this.felt = felt; }

    // Clockwise from the straight dealer edge. All surfaces are star-shaped about the pedestal.
    public double radius(double angle) {
        double x = Math.abs(Math.sin(angle)), z = Math.cos(angle);
        switch (this) {
            case SQUARE: return 1.06 / Math.max(x, Math.abs(z));
            case OVAL: return 1 / Math.hypot(x / 1.49, z / 1.08);
            case DEALER: return Math.min(1.44, z > 0 ? .54 / z : 1.44);
            default: return 1.38 / Math.cos(Math.IEEEremainder(angle, Math.PI / 4));
        }
    }

    public double angle(int index, int seats) {
        if (this == DEALER && index > 0) return Math.PI * (.45 + 1.1 * (index - 1) / (seats - 2));
        return 2 * Math.PI * index / seats;
    }

    public double distance(int index, int seats) {
        if (this == DEALER && index == 0) return 1.11;
        return radius(angle(index, seats)) + .56;
    }

    public static double seatScale(int i, int before, int after, double t) {
        return i >= before ? smooth((t-.75)*4) : i >= after ? smooth(1-t*4) : 1;
    }

    public double seatAngle(CardLayout target, int i, int before, int after, double t) {
        if (i >= before) return target.angle(i,after);
        if (i >= after) return angle(i,before);
        return mix(angle(i,before),target.angle(i,after),smooth((t-.25)*2));
    }

    public double seatRadius(CardLayout target, double angle, double t) {
        return mix(radius(angle),target.radius(angle),t) + .56 + .15*Math.sin(Math.PI*t);
    }

    /** Transient navigation progress. Restarting a brain cannot touch seat ownership. */
    public static final class Approach {
        private double best=Double.MAX_VALUE;
        private int stalled;

        public void reset() {
            stalled=0;
            best=Double.MAX_VALUE;
        }

        public boolean needsRecovery(double distance) {
            if (distance<best-.08) {
                best=distance;
                stalled=0;
            }
            if (++stalled<240) return false;
            reset();
            return true;
        }
    }

    public static double progress(long start, long now, float partial) {
        if (start < 0 || now < start) return 1;
        double t = Math.min(1, (now - start + partial) / 20.0);
        return smooth(t);
    }

    public static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    public static double mix(double a, double b, double t) { return a + (b - a) * t; }
}
