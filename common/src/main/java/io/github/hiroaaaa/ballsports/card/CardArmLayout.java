package io.github.hiroaaaa.ballsports.card;

/**
 * First-person card-table arm pose layout aligned with vanilla 70° perspective projection
 * and PlayerEntityModel Steve (4×12×4) / Alex (3×12×4) proportions.
 */
public final class CardArmLayout {
    public static final double HAND_FOV = 70.0;
    private static final double TAN_HALF_FOV = Math.tan(Math.toRadians(HAND_FOV * 0.5));

    private CardArmLayout() {}

    public static final class Pose {
        public final float tx, ty, tz;
        public final float rxDeg, ryDeg, rzDeg;
        public final float armCenterX, armLength;
        public final double screenX, screenY;

        Pose(float tx, float ty, float tz, float rxDeg, float ryDeg, float rzDeg,
             float armCenterX, float armLength, double screenX, double screenY) {
            this.tx = tx;
            this.ty = ty;
            this.tz = tz;
            this.rxDeg = rxDeg;
            this.ryDeg = ryDeg;
            this.rzDeg = rzDeg;
            this.armCenterX = armCenterX;
            this.armLength = armLength;
            this.screenX = screenX;
            this.screenY = screenY;
        }
    }

    public static Pose leftArm(int width, int height, double aspect,
                               int fanCenterX, int fanBottomY, boolean slim) {
        double sx = clamp(fanCenterX - width * 0.04, width * 0.14, width * 0.42);
        double sy = clamp(fanBottomY + Math.max(4.0, height * 0.015), height * 0.72, height * 0.93);
        return buildPose(width, height, aspect, sx, sy, 1.02, -58.0f, 28.0f, -32.0f, slim);
    }

    public static Pose rightArm(int width, int height, double aspect,
                                int mx, int my, int hoveredX, int hoveredY, int cardWidth,
                                boolean hovering, float pick, float flick, boolean slim) {
        double p = clamp(pick, 0.0, 1.0);
        double f = clamp(flick, 0.0, 1.0);
        double baseX;
        double baseY;
        if (hovering) {
            double clearMargin = Math.max(26.0, width * 0.052);
            baseX = clamp(hoveredX + cardWidth + clearMargin, width * 0.25, width * 0.92);
            baseY = clamp(hoveredY + cardWidth * 1.52 + 5.0 * p, height * 0.54, height * 0.93);
        } else {
            baseX = clamp(mx + width * 0.08, width * 0.74, width * 0.90);
            baseY = clamp(my + height * 0.06, height * 0.76, height * 0.90);
        }
        double sx = CardLayout.mix(baseX, width * 0.56, f);
        double sy = CardLayout.mix(baseY, height * 0.65, f);
        double depth = CardLayout.mix(hovering ? 1.04 : 1.00, 0.92, f) - 0.03 * p;
        float rxDeg = (float) (-58.0 - 4.0 * f);
        float ryDeg = (float) (-28.0 - 4.0 * f);
        float rzDeg = (float) ((hovering ? 40.0 : 34.0) + 12.0 * f - 4.0 * p);
        return buildPose(width, height, aspect, sx, sy, depth, rxDeg, ryDeg, rzDeg, slim);
    }

    private static Pose buildPose(int width, int height, double aspect,
                                  double sx, double sy, double depth,
                                  float rxDeg, float ryDeg, float rzDeg, boolean slim) {
        double safeAspect = Math.max(0.5, aspect);
        double halfH = depth * TAN_HALF_FOV;
        double halfW = halfH * safeAspect;
        double ndcX = 2.0 * (sx / Math.max(1, width)) - 1.0;
        double ndcY = 1.0 - 2.0 * (sy / Math.max(1, height));
        float tx = (float) (ndcX * halfW);
        float ty = (float) (ndcY * halfH);
        float tz = (float) (-depth);
        float armCenterX = slim ? 0.34375f : 0.375f;
        float armLength = slim ? 0.78125f : 0.75f;
        return new Pose(tx, ty, tz, rxDeg, ryDeg, rzDeg, armCenterX, armLength, sx, sy);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
