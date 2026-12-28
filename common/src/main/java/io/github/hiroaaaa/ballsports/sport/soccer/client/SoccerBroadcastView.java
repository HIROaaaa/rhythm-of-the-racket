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
        // Offset perpendicular to the shot line. At the byline this keeps the camera on the pitch.
        double direction = Math.signum(goalU);
        double along = Math.abs(goalU - kickerU) / Math.max(.01, distance);
        double cross = Math.abs(kickerW) / Math.max(.01, distance);
        double height = angle == Angle.CLOSE ? 2.9 : angle == Angle.WING ? 4.25 : angle == Angle.BOX ? 3.3 : 3.85;
        height += .25 * pan;
        double offset = 5.4 + distance * .62 - .45 * pan;
        double mid = .45 + .09 * pan;
        double eyeU = kickerU + (goalU - kickerU) * mid - direction * cross * offset;
        u = direction * Math.min(Math.abs(goalU) - 1.2, eyeU * direction);
        w = kickerW * (1 - mid) + side * Math.max(1, along * offset);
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
