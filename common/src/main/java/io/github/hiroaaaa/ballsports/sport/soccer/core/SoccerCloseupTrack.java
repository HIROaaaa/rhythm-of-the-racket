package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.ArrayList;
import java.util.List;

/** Read-only samples from the scoring dry run. Only the viewer changes the playback clock. */
public final class SoccerCloseupTrack {
    public static final int TAIL = 6;
    public final int goalTick, coreTicks, team;
    public final double[] points;
    private int elapsed;

    public SoccerCloseupTrack(SoccerFieldSpec field, SoccerGoalPredictor.PredictionResult result,
                              SoccerGoalPredictor.Scratch sc) {
        goalTick = result.goalTick;
        team = result.scoringTeam;
        double distance = Math.hypot(result.impactU - sc.trajU[0], result.impactW - sc.trajW[0]);
        coreTicks = duration(distance, sc.trajSpeed[0], goalTick);
        points = new double[3 * (goalTick + TAIL + 1)];
        SoccerPhysics.BallState tail = sc.simCopy.copy();
        SoccerPhysics.Scratch scratch = new SoccerPhysics.Scratch();
        List<SoccerPhysics.Event> events = new ArrayList<SoccerPhysics.Event>(4);
        for (int i = 0; i <= goalTick + TAIL; i++) {
            if (i > goalTick) SoccerPhysics.stepTick(tail, field, false, true, events, scratch);
            points[3*i] = i <= goalTick ? sc.trajU[i] : tail.u;
            points[3*i+1] = i <= goalTick ? sc.trajY[i] : tail.y;
            points[3*i+2] = i <= goalTick ? sc.trajW[i] : tail.w;
        }
    }

    public static int duration(double distance, double speed, int goalTick) {
        int preferred = (int) Math.round(23 + .48 * distance + 5 * distance / Math.max(1, speed));
        return Math.max(goalTick + 1, Math.max(24, Math.min(40, preferred)));
    }

    public boolean matches(SoccerPhysics.BallState actual) {
        int i = ++elapsed * 3;
        if (elapsed > goalTick || actual.scoringTeam != (elapsed == goalTick ? team : 0)) return false;
        return Math.hypot(actual.u - points[i], actual.w - points[i+2]) <= .20
                && Math.abs(actual.y - points[i+1]) <= .15;
    }
}
