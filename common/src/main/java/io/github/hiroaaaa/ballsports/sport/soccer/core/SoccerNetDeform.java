package io.github.hiroaaaa.ballsports.sport.soccer.core;

/**
 * Lightweight client-side goal net spring-ripple deformation math (pure Java 8, zero MC imports).
 * Computes vertex displacement from up to 4 recent impact ripples using Gaussian spatial falloff
 * and damped sinusoidal rebound, strictly pinned to 0 along the posts, crossbar, and turf line.
 */
public final class SoccerNetDeform {
    public static final int MAX_RIPPLES = 4;
    public static final double DURATION_TICKS = 28.0;
    private static final double SIGMA_SQ = 1.15 * 1.15;
    private static final double OMEGA = 0.78;
    private static final double DAMPING = 0.14;
    private static final double MAX_BULGE = 0.62;

    private final double[] hitU = new double[MAX_RIPPLES];
    private final double[] hitY = new double[MAX_RIPPLES];
    private final double[] hitW = new double[MAX_RIPPLES];
    private final double[] amp = new double[MAX_RIPPLES];
    private final double[] startTick = new double[MAX_RIPPLES];
    private final boolean[] active = new boolean[MAX_RIPPLES];
    private int cursor;

    public void trigger(double localU, double localY, double localW, double impactSpeed, double nowTick) {
        double strength = Math.min(MAX_BULGE, Math.max(0.08, impactSpeed * 0.022));
        int idx = cursor;
        cursor = (cursor + 1) % MAX_RIPPLES;
        hitU[idx] = localU;
        hitY[idx] = localY;
        hitW[idx] = localW;
        amp[idx] = strength;
        startTick[idx] = nowTick;
        active[idx] = true;
    }

    public void clear() {
        for (int i = 0; i < MAX_RIPPLES; i++) {
            active[i] = false;
            amp[i] = 0.0;
        }
    }

    private static final double INV_TWO_SIGMA_SQ = 1.0 / (2.0 * SIGMA_SQ);

    /** Precomputed per-frame ripple envelopes so rendering hoists exp/sin once per active ripple. */
    public static final class RippleFrame {
        final double[] hu = new double[MAX_RIPPLES];
        final double[] hy = new double[MAX_RIPPLES];
        final double[] hw = new double[MAX_RIPPLES];
        final double[] coeff = new double[MAX_RIPPLES];
        int count;

        public boolean isActive() {
            return count > 0;
        }
    }

    public boolean prepareFrame(double nowTick, RippleFrame out) {
        int c = 0;
        for (int i = 0; i < MAX_RIPPLES; i++) {
            if (!active[i]) {
                continue;
            }
            double t = nowTick - startTick[i];
            if (t < 0.0 || t >= DURATION_TICKS) {
                active[i] = false;
                continue;
            }
            double envelope = Math.exp(-DAMPING * t) * (1.0 - t / DURATION_TICKS);
            double wave = Math.sin(OMEGA * t + 0.65);
            out.hu[c] = hitU[i];
            out.hy[c] = hitY[i];
            out.hw[c] = hitW[i];
            out.coeff[c] = amp[i] * envelope * wave;
            c++;
        }
        out.count = c;
        return c > 0;
    }

    public static double displacementFromFrame(double localU, double localY, double localW,
                                               double edgePin, RippleFrame frame) {
        if (edgePin <= 0.0 || frame.count == 0) {
            return 0.0;
        }
        double total = 0.0;
        for (int i = 0; i < frame.count; i++) {
            double du = localU - frame.hu[i];
            double dy = localY - frame.hy[i];
            double dw = localW - frame.hw[i];
            double distSq = du * du + dy * dy + dw * dw;
            total += frame.coeff[i] * Math.exp(-distSq * INV_TWO_SIGMA_SQ);
        }
        double clamped = Math.max(-MAX_BULGE, Math.min(MAX_BULGE, total));
        return clamped * Math.min(1.0, edgePin);
    }

    public boolean hasActive(double nowTick) {
        for (int i = 0; i < MAX_RIPPLES; i++) {
            if (!active[i]) continue;
            double dt = nowTick - startTick[i];
            if (dt < 0.0 || dt >= DURATION_TICKS) {
                active[i] = false;
                continue;
            }
            return true;
        }
        return false;
    }

    /**
     * Returns scalar outward bulge magnitude for a net vertex at (localU, localY, localW).
     * edgePin in [0..1] smoothly pins frame edges (posts, crossbar, ground) to zero displacement.
     */
    public double displacement(double localU, double localY, double localW, double edgePin, double nowTick) {
        if (edgePin <= 0.0) {
            return 0.0;
        }
        double total = 0.0;
        for (int i = 0; i < MAX_RIPPLES; i++) {
            if (!active[i]) continue;
            double t = nowTick - startTick[i];
            if (t < 0.0 || t >= DURATION_TICKS) {
                active[i] = false;
                continue;
            }
            double du = localU - hitU[i];
            double dy = localY - hitY[i];
            double dw = localW - hitW[i];
            double distSq = du * du + dy * dy + dw * dw;
            double spatial = Math.exp(-distSq / (2.0 * SIGMA_SQ));
            double envelope = Math.exp(-DAMPING * t) * (1.0 - t / DURATION_TICKS);
            double wave = Math.sin(OMEGA * t + 0.65);
            total += amp[i] * spatial * envelope * wave;
        }
        double clamped = Math.max(-MAX_BULGE, Math.min(MAX_BULGE, total));
        return clamped * Math.min(1.0, edgePin);
    }
}
