package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchRules;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerNetDeform;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerNetDeformAndRulesTest {

    @Test
    void netRipplePeaksOnImpactPinsEdgesAndDecaysToZero() {
        SoccerNetDeform deform = new SoccerNetDeform();
        deform.trigger(18.0, 1.4, 0.0, 26.0, 100.0);

        double peak = deform.displacement(18.0, 1.4, 0.0, 1.0, 101.0);
        assertTrue(Math.abs(peak) > 0.25, "Impact center must visibly bulge, peak=" + peak);
        assertEquals(0.0, deform.displacement(18.0, 1.4, 0.0, 0.0, 101.0), 1.0e-9,
                "Frame edges (edgePin=0) must remain strictly pinned");
        assertTrue(deform.hasActive(105.0));

        double afterDecay = deform.displacement(18.0, 1.4, 0.0, 1.0, 100.0 + SoccerNetDeform.DURATION_TICKS);
        assertEquals(0.0, afterDecay, 1.0e-9, "Ripple must decay cleanly to zero");
        assertFalse(deform.hasActive(100.0 + SoccerNetDeform.DURATION_TICKS + 1.0));
    }

    @Test
    void matchRulesHandleGoalLockAutoResetPenaltyAndScoreClear() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        SoccerMatchRules rules = new SoccerMatchRules();

        rules.recordGoal(SoccerFieldSpec.TEAM_RED);
        rules.recordGoal(SoccerFieldSpec.TEAM_BLUE); // ignored during goal lock
        assertEquals(1, rules.scoreRed());
        assertEquals(0, rules.scoreBlue());
        assertTrue(rules.isGoalLocked());

        boolean triggeredReset = false;
        for (int i = 0; i < SoccerMatchRules.GOAL_LOCK_TICKS; i++) {
            if (rules.tick()) triggeredReset = true;
        }
        assertTrue(triggeredReset, "Countdown must signal center reset exactly once on expiry");
        assertFalse(rules.isGoalLocked());

        rules.placeAtPenaltySpot(ball, field, 1);
        assertEquals(field.halfLength - field.penaltySpotDist, ball.u, 1.0e-6);
        assertEquals(field.ballRadius, ball.y, 1.0e-6);
        assertEquals(0.0, ball.speed(), 1.0e-6);

        rules.resetScores();
        assertEquals(0, rules.scoreRed());
        assertEquals(0, rules.scoreBlue());
    }

    @Test
    void fieldSpecHandlesRotationAndWideGoalRenderBounds() {
        SoccerFieldSpec zField = SoccerFieldSpec.standard(10.5, 64.0, -20.5, false);
        double wx = zField.toWorldX(12.0, -3.5);
        double wz = zField.toWorldZ(12.0, -3.5);
        assertEquals(12.0, zField.toLocalU(wx, wz), 1.0e-9);
        assertEquals(-3.5, zField.toLocalW(wx, wz), 1.0e-9);

        double[] b = zField.goalRenderBounds(1, 1.5);
        // Box must contain goal mouth front corners, back corners, and crossbar height + inflate.
        double frontU = zField.halfLength;
        double backU = zField.halfLength + zField.goalDepth;
        double[] corners = {
                zField.toWorldX(frontU, -zField.halfGoalWidth), zField.toWorldZ(frontU, -zField.halfGoalWidth),
                zField.toWorldX(backU, zField.halfGoalWidth), zField.toWorldZ(backU, zField.halfGoalWidth),
        };
        assertTrue(b[0] <= Math.min(corners[0], corners[2]) && b[3] >= Math.max(corners[0], corners[2]));
        assertTrue(b[2] <= Math.min(corners[1], corners[3]) && b[5] >= Math.max(corners[1], corners[3]));
        assertTrue(b[4] >= zField.originY + zField.goalHeight + 1.0);
    }
}
