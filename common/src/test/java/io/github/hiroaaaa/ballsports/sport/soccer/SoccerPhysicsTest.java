package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerPhysicsTest {

    @Test
    void highSpeedShotHitsGoalPostsAndCrossbarWithoutTunneling() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        double postW = field.halfGoalWidth;

        // 50 m/s straight into right post of BLUE goal (+u, +w)
        SoccerPhysics.BallState ballRight = new SoccerPhysics.BallState();
        ballRight.setPosition(field.halfLength - 1.5, 1.2, postW);
        ballRight.setVelocity(50.0, 0.0, 0.0);
        boolean postHit = false;
        double maxU = -999.0;
        for (int t = 0; t < 4; t++) {
            List<SoccerPhysics.Event> evs = SoccerPhysics.stepTick(ballRight, field, true);
            for (SoccerPhysics.Event e : evs) {
                if (e.kind == SoccerPhysics.EventKind.POST_HIT) postHit = true;
            }
            maxU = Math.max(maxU, ballRight.u);
        }
        assertTrue(postHit, "50 m/s shot must collide with right goalpost");
        assertTrue(maxU < field.halfLength, "Ball must reflect off post and never tunnel past goal line, maxU=" + maxU);
        assertTrue(ballRight.vu < 0.0, "Normal reflection must reverse u-velocity, vu=" + ballRight.vu);

        // 50 m/s straight into left post (-w)
        SoccerPhysics.BallState ballLeft = new SoccerPhysics.BallState();
        ballLeft.setPosition(field.halfLength - 1.5, 1.2, -postW);
        ballLeft.setVelocity(50.0, 0.0, 0.0);
        boolean leftHit = false;
        for (int t = 0; t < 4; t++) {
            for (SoccerPhysics.Event e : SoccerPhysics.stepTick(ballLeft, field, true)) {
                if (e.kind == SoccerPhysics.EventKind.POST_HIT) leftHit = true;
            }
        }
        assertTrue(leftHit, "50 m/s shot must collide with left goalpost");
        assertTrue(ballLeft.vu < 0.0, "Left post hit must rebound back into pitch");

        // 50 m/s straight into crossbar
        SoccerPhysics.BallState bar = new SoccerPhysics.BallState();
        bar.setPosition(field.halfLength - 1.5, field.goalHeight, 0.0);
        bar.setVelocity(50.0, 0.0, 0.0);
        boolean barHit = false;
        for (int t = 0; t < 4; t++) {
            for (SoccerPhysics.Event e : SoccerPhysics.stepTick(bar, field, true)) {
                if (e.kind == SoccerPhysics.EventKind.POST_HIT) barHit = true;
            }
        }
        assertTrue(barHit, "50 m/s shot must collide with crossbar");
        assertTrue(bar.u < field.halfLength, "Crossbar hit must not tunnel into goal");
    }

    @Test
    void highSpeedShotHitsBackNetAndDampsInsidePocket() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(field.halfLength - 1.2, 1.2, 0.0);
        ball.setVelocity(50.0, 0.0, 0.0);

        boolean netHit = false;
        boolean goalScored = false;
        double maxU = -999.0;
        for (int t = 0; t < 20; t++) {
            for (SoccerPhysics.Event e : SoccerPhysics.stepTick(ball, field, true)) {
                if (e.kind == SoccerPhysics.EventKind.NET_HIT) netHit = true;
                if (e.kind == SoccerPhysics.EventKind.GOAL_SCORED) goalScored = true;
            }
            maxU = Math.max(maxU, ball.u);
        }
        assertTrue(goalScored, "50 m/s center shot inside frame must register GOAL_SCORED");
        assertTrue(netHit, "Shot must collide with back net");
        assertTrue(maxU <= field.halfLength + field.goalDepth + 0.01,
                "Ball must not tunnel through back net, maxU=" + maxU);
        assertTrue(ball.speed() < 5.0, "Goal net must heavily damp 50 m/s shot, remaining=" + ball.speed());
    }

    @Test
    void highSpeedShotBouncesOffPerimeterWallWithoutTunneling() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(0.0, 0.8, field.halfWidth - 1.5);
        ball.setVelocity(0.0, 0.0, 50.0);
        boolean wallHit = false;
        double maxW = 0.0;
        for (int t = 0; t < 4; t++) {
            for (SoccerPhysics.Event e : SoccerPhysics.stepTick(ball, field, true)) {
                if (e.kind == SoccerPhysics.EventKind.WALL_HIT) wallHit = true;
            }
            maxW = Math.max(maxW, ball.w);
        }
        assertTrue(wallHit, "50 m/s shot must collide with side wall");
        assertTrue(maxW <= field.halfWidth + 0.01, "Ball must not tunnel past side wall, maxW=" + maxW);
        assertTrue(ball.vw < 0.0, "Ball must bounce back inward");
    }

    @Test
    void strictGoalLineCrossingRules() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        double r = field.ballRadius;

        // 50% over line (ball center right on line) -> NOT a goal
        assertEquals(SoccerFieldSpec.TEAM_NONE, field.checkGoalScored(field.halfLength, 1.0, 0.0));
        // 99% over line -> NOT a goal
        assertEquals(SoccerFieldSpec.TEAM_NONE, field.checkGoalScored(field.halfLength + r * 0.98, 1.0, 0.0));
        // 100% fully past line inside opening -> GOAL for RED into BLUE goal
        assertEquals(SoccerFieldSpec.TEAM_RED, field.checkGoalScored(field.halfLength + r, 1.0, 0.0));
        // Mirror RED goal (-u)
        assertEquals(SoccerFieldSpec.TEAM_NONE, field.checkGoalScored(-field.halfLength - r * 0.98, 1.0, 0.0));
        assertEquals(SoccerFieldSpec.TEAM_BLUE, field.checkGoalScored(-field.halfLength - r, 1.0, 0.0));

        // Outside post width or above crossbar -> NOT a goal
        assertEquals(SoccerFieldSpec.TEAM_NONE,
                field.checkGoalScored(field.halfLength + r + 0.2, 1.0, field.halfGoalWidth));
        assertEquals(SoccerFieldSpec.TEAM_NONE,
                field.checkGoalScored(field.halfLength + r + 0.2, field.goalHeight, 0.0));
    }

    @Test
    void groundRollingFrictionAndBounceAttenuationConvergeToStop() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(-10.0, 2.2, 0.0);
        ball.setVelocity(12.0, 0.0, 0.0);

        int bounces = 0;
        for (int t = 0; t < 160; t++) {
            for (SoccerPhysics.Event e : SoccerPhysics.stepTick(ball, field, false)) {
                if (e.kind == SoccerPhysics.EventKind.GROUND_BOUNCE) bounces++;
            }
        }
        assertTrue(bounces >= 1, "Elevated ball must bounce on turf");
        assertTrue(ball.onGround, "Ball must settle to grounded rolling and rest");
        assertEquals(field.ballRadius, ball.y, 1.0e-3);
        assertEquals(0.0, ball.speed(), 0.12, "Rolling friction must bring ball to rest");
    }

    @Test
    void magnusCurveCreatesOppositeLateralDeflection() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        SoccerPhysics.BallState leftSpin = new SoccerPhysics.BallState();
        leftSpin.setPosition(-12.0, 1.5, 0.0);
        leftSpin.setVelocity(22.0, 2.0, 0.0);
        leftSpin.setSpin(0.0, 24.0, 0.0);

        SoccerPhysics.BallState rightSpin = new SoccerPhysics.BallState();
        rightSpin.setPosition(-12.0, 1.5, 0.0);
        rightSpin.setVelocity(22.0, 2.0, 0.0);
        rightSpin.setSpin(0.0, -24.0, 0.0);

        for (int t = 0; t < 14; t++) {
            SoccerPhysics.stepTick(leftSpin, field, false);
            SoccerPhysics.stepTick(rightSpin, field, false);
        }
        assertTrue(Math.abs(leftSpin.w) > 0.35, "Magnus spin must bend trajectory laterally, w=" + leftSpin.w);
        assertEquals(-leftSpin.w, rightSpin.w, 1.0e-3, "Opposite spin must bend symmetrically");
    }
}
