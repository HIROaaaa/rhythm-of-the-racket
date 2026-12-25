package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerPossessionTest {

    @Test
    void sneakFirstTouchAbsorbsMuchMoreSpeedThanSprint() {
        UUID player = UUID.randomUUID();
        SoccerPhysics.BallState shieldBall = new SoccerPhysics.BallState();
        shieldBall.setPosition(0.5, 0.19, 0.0);
        shieldBall.setVelocity(-16.0, 0.0, 0.0);

        SoccerPhysics.BallState sprintBall = new SoccerPhysics.BallState();
        sprintBall.setPosition(0.5, 0.19, 0.0);
        sprintBall.setVelocity(-16.0, 0.0, 0.0);

        SoccerPossessionState shieldState = new SoccerPossessionState();
        SoccerPossessionState sprintState = new SoccerPossessionState();

        assertTrue(shieldState.tryAcquire(player, 0.0, 0.0, true, false, 0.5, 0.19, shieldBall, 10L));
        assertTrue(sprintState.tryAcquire(player, 0.0, 0.0, false, true, 0.5, 0.19, sprintBall, 10L));

        assertEquals(SoccerPossessionState.DribbleMode.SHIELD, shieldState.dribbleMode());
        assertEquals(SoccerPossessionState.DribbleMode.SPRINT_KNOCK, sprintState.dribbleMode());
        assertTrue(shieldBall.horizontalSpeed() < sprintBall.horizontalSpeed() * 0.55,
                "Sneak first-touch must absorb much more incoming speed than sprint knock-on");
    }

    @Test
    void dribbleModesMaintainLeadDistanceHierarchyWithoutWeldingPosition() {
        assertTrue(SoccerPossessionState.DribbleMode.SHIELD.leadDist
                < SoccerPossessionState.DribbleMode.NORMAL.leadDist);
        assertTrue(SoccerPossessionState.DribbleMode.NORMAL.leadDist
                < SoccerPossessionState.DribbleMode.SPRINT_KNOCK.leadDist);

        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        double shieldU = simulateDribbleAheadDistance(field, true, false);
        double normalU = simulateDribbleAheadDistance(field, false, false);
        double sprintU = simulateDribbleAheadDistance(field, false, true);

        assertTrue(shieldU < normalU && normalU < sprintU,
                "Expected SHIELD < NORMAL < SPRINT lead distance, got "
                        + shieldU + ", " + normalU + ", " + sprintU);
    }

    private static double simulateDribbleAheadDistance(SoccerFieldSpec field, boolean sneak, boolean sprint) {
        UUID carrier = UUID.randomUUID();
        SoccerPossessionState pos = new SoccerPossessionState();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(0.3, field.ballRadius, 0.0);
        ball.onGround = true;
        assertTrue(pos.tryAcquire(carrier, 0.0, 0.0, sneak, sprint, 0.3, ball.y, ball, 0L));

        double carrierSpeed = sneak ? 1.8 : (sprint ? 5.8 : 4.1);
        double cu = 0.0;
        for (int t = 1; t <= 16; t++) {
            cu += carrierSpeed * SoccerPhysics.TICK_DT;
            double beforeU = ball.u;
            pos.applySoftDribble(ball, cu, 0.0, carrierSpeed, 0.0, 1.0, 0.0, sneak, sprint, t);
            // Verify applySoftDribble never welds/teleports ball position directly.
            assertEquals(beforeU, ball.u, 0.0, "Soft dribble must push via velocity/impulse, not setPos");
            SoccerPhysics.stepTick(ball, field, false);
        }
        return ball.u - cu;
    }

    @Test
    void chargeReleaseExecutesImmediatelyAndYawSwipeControlsCurlOnly() {
        UUID kicker = UUID.randomUUID();
        SoccerPossessionState state = new SoccerPossessionState();
        SoccerPhysics.BallState shotNoSwipe = new SoccerPhysics.BallState();
        shotNoSwipe.setPosition(0.0, 0.19, 0.0);
        assertTrue(state.executeKick(kicker, SoccerPossessionState.KickAction.SHOOT, 1.0F,
                1.0, 0.0, 0.0, 0.0F, shotNoSwipe, 20L));
        assertEquals(SoccerPossessionState.State.RELEASE_GRACE, state.state());
        assertTrue(shotNoSwipe.speed() >= 30.0, "Full charge shoot must reach >= 30 m/s immediately");
        assertEquals(0.0, shotNoSwipe.wy, 1.0e-6, "Zero yaw swipe must produce zero side-spin curl");

        SoccerPhysics.BallState shotSwipe = new SoccerPhysics.BallState();
        shotSwipe.setPosition(0.0, 0.19, 0.0);
        assertTrue(state.executeKick(kicker, SoccerPossessionState.KickAction.SHOOT, 0.85F,
                1.0, 0.0, -5.0, 12.0F, shotSwipe, 30L));
        assertTrue(Math.abs(shotSwipe.wy) > 10.0, "Yaw swipe at release must impart strong Magnus side-spin");

        SoccerPhysics.BallState pass = new SoccerPhysics.BallState();
        pass.setPosition(0.0, 0.19, 0.0);
        assertTrue(state.executeKick(kicker, SoccerPossessionState.KickAction.PASS, 0.5F,
                1.0, 0.0, 0.0, 0.0F, pass, 40L));
        assertTrue(pass.speed() >= SoccerPossessionState.PASS_MIN_SPEED
                && pass.speed() <= SoccerPossessionState.PASS_MAX_SPEED);
        assertTrue(pass.vy < 1.5, "Short pass must stay driven near turf, vy=" + pass.vy);
    }

    @Test
    void releaseGraceStealCooldownAndDisconnectPreventFlicker() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        SoccerPossessionState st = new SoccerPossessionState();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(0.0, 0.19, 0.0);

        // Kicker cannot immediately re-acquire during RELEASE_GRACE.
        assertTrue(st.executeKick(a, SoccerPossessionState.KickAction.SHOOT, 0.4F, 1.0, 0.0, 5.0, 0.0F, ball, 10L));
        assertFalse(st.tryAcquire(a, 0.0, 0.0, false, false, 0.5, 0.19, ball, 12L));
        // Opponent B can intercept immediately.
        assertTrue(st.tryAcquire(b, 0.0, 0.0, false, false, 0.5, 0.19, ball, 12L));
        assertEquals(b, st.carrierId());

        // Steal cooldown blocks instant ping-pong back to A on the next tick.
        assertFalse(st.tryAcquire(a, 0.0, 0.0, false, false, 0.4, 0.19, ball, 13L));
        assertTrue(st.tryAcquire(a, 0.0, 0.0, false, false, 0.4, 0.19, ball, 25L));
        assertEquals(a, st.carrierId());

        // Disconnect clears carrier cleanly.
        st.releaseIfCarrier(a, 26L);
        assertEquals(SoccerPossessionState.State.FREE, st.state());
        assertNull(st.carrierId());
    }
}
