package io.github.hiroaaaa.ballsports.sport.soccer.client;

/** Camera and gaze in pitch coordinates. The shot origin stays fixed during the follow. */
public final class SoccerBroadcastView {
    public enum Angle { CLOSE, WING, BOX, LONG }
    public final Angle angle;
    public final double u, y, w, focusU, focusY, focusW;
    public final int side;

    public SoccerBroadcastView(double kickerU, double kickerW, double goalU, double ballU, double ballY,
                               double ballW, double pan, boolean flying) {
        double distance = Math.hypot(goalU - kickerU, kickerW);
        angle = distance < 5 ? Angle.CLOSE : Math.abs(kickerW) > 8 ? Angle.WING
                : distance < 13 ? Angle.BOX : Angle.LONG;
        side = kickerW >= 0 ? -1 : 1;
        double back, offset, height;
        switch (angle) {
            case CLOSE:
                back = 3.9 - .45 * pan;
                offset = 4.25 - .4 * pan;
                height = 2.90 + .18 * pan;
                break;
            case WING:
                boolean byline = Math.abs(goalU - kickerU) < 3.5;
                back = (byline ? Math.max(12, Math.abs(kickerW) * 1.05) : Math.max(9, Math.abs(kickerW) * .68)) - .65 * pan;
                offset = byline ? Math.abs(kickerW) * .70 : 4.7 + .6 * pan;
                height = 4.35 + .20 * pan;
                break;
            case BOX:
                back = 5.3 - .55 * pan;
                offset = 4.05 - .35 * pan;
                height = 3.22 + .25 * pan;
                break;
            default:
                back = 5.9 - 1.15 * pan;
                offset = 4.25 - .65 * pan;
                height = 3.85 + .45 * pan;
        }
        double direction = Math.signum(goalU);
        u = direction * Math.min(Math.abs(goalU) - 1.2, kickerU * direction - back);
        w = kickerW + side * offset;
        double high = Math.min(6.5, Math.max(3, ballY + 1.8));
        double lift = flying ? 1 : Math.max(0, Math.min(1, (ballY - 2.1) / .65));
        y = height + lift * (high - height);

        // Blend unit rays so a distant goal does not push the kicker outside the near edge.
        double near = .48 / length(kickerU-u, 1-y, kickerW-w);
        double far = .40 / length(goalU-u, 1.25-y, -w);
        double follow = .12 / length(ballU-u, ballY-y, ballW-w);
        double sum = near + far + follow;
        focusU = (near*kickerU + far*goalU + follow*ballU) / sum;
        focusY = (near + far*1.25 + follow*ballY) / sum;
        focusW = (near*kickerW + follow*ballW) / sum;
    }

    public static double clearance(double hitDistance) {
        return Math.max(0, hitDistance - .24);
    }

    private static double length(double u, double y, double w) {
        return Math.max(.01, Math.sqrt(u*u + y*y + w*w));
    }
}
