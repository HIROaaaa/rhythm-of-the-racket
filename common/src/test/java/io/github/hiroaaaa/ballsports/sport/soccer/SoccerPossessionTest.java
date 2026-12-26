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
        assertTrue(SoccerPossessionState.DribbleMode.SHIELD.maxPushSpeed >= 5.0);
        assertTrue(SoccerPossessionState.DribbleMode.NORMAL.maxPushSpeed >= 8.2);
        assertTrue(SoccerPossessionState.DribbleMode.SPRINT_KNOCK.maxPushSpeed >= 12.0);

        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        double shieldU = simulateDribbleAheadDistance(field, true, false);
        double normalU = simulateDribbleAheadDistance(field, false, false);
        double sprintU = simulateDribbleAheadDistance(field, false, true);

        assertTrue(shieldU < normalU && normalU < sprintU,
                "Expected SHIELD < NORMAL < SPRINT lead distance under Speed I pace, got "
                        + shieldU + ", " + normalU + ", " + sprintU);
    }

    private static double simulateDribbleAheadDistance(SoccerFieldSpec field, boolean sneak, boolean sprint) {
        UUID carrier = UUID.randomUUID();
        SoccerPossessionState pos = new SoccerPossessionState();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(0.3, field.ballRadius, 0.0);
        ball.onGround = true;
        assertTrue(pos.tryAcquire(carrier, 0.0, 0.0, sneak, sprint, 0.3, ball.y, ball, 0L));

        // Speed I player pace: sneak ~1.6 m/s, walk ~5.2 m/s, sprint ~6.7 m/s.
        double carrierSpeed = sneak ? 1.6 : (sprint ? 6.7 : 5.2);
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
    void lobHeaderVolleyAndActiveTackleWorkCorrectly() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        SoccerPossessionState st = new SoccerPossessionState();

        // Lob / chip produces lofted trajectory with gentle backspin.
        SoccerPhysics.BallState lob = new SoccerPhysics.BallState();
        lob.setPosition(0.0, 0.19, 0.0);
        assertTrue(st.executeKick(p1, SoccerPossessionState.KickAction.LOB, 0.65F,
                1.0, 0.0, -4.0, 0.0F, lob, 10L));
        assertTrue(lob.vy > 5.0, "Lob must loft ball strongly upward, vy=" + lob.vy);
        assertTrue(lob.ww > 0.0, "Lob must impart gentle backspin along +U, ww=" + lob.ww);

        // Glancing downward header when looking down.
        SoccerPhysics.BallState header = new SoccerPhysics.BallState();
        header.setPosition(0.0, 1.5, 0.0);
        assertTrue(st.executeKick(p1, SoccerPossessionState.KickAction.HEADER, 0.7F,
                1.0, 0.0, 14.0, 0.0F, header, 20L));
        assertTrue(header.speed() >= SoccerPossessionState.HEADER_MIN_SPEED
                && header.speed() <= SoccerPossessionState.HEADER_MAX_SPEED + 0.1);
        assertTrue(header.vy < 0.0, "Downward header should drive ball downward, vy=" + header.vy);

        // Volley shot bonus increases velocity cleanly without exceeding CCD speed envelope.
        SoccerPhysics.BallState normalShot = new SoccerPhysics.BallState();
        SoccerPhysics.BallState volleyShot = new SoccerPhysics.BallState();
        assertTrue(st.executeKick(p1, SoccerPossessionState.KickAction.SHOOT, 0.7F,
                1.0, 0.0, 0.0, 0.0F, normalShot, 30L, false));
        assertTrue(st.executeKick(p1, SoccerPossessionState.KickAction.SHOOT, 0.7F,
                1.0, 0.0, 0.0, 0.0F, volleyShot, 40L, true));
        assertTrue(volleyShot.speed() > normalShot.speed() && volleyShot.speed() <= 35.0);

        // Active standing tackle: out-of-range -> protected -> poke loose (sneaking) -> clean steal (exposed).
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(0.0, 0.19, 0.0);
        st.reset(100L);
        assertTrue(st.tryAcquire(p1, 0.0, 0.0, false, false, true, 0.4, 0.19, ball, 100L));
        assertEquals(SoccerPossessionState.TackleOutcome.OUT_OF_RANGE,
                st.tryPlayerTackle(p2, 4.0, 0.0, 0.0, 0.0, -1.0, 0.0, 0.19, false, ball, 115L));
        assertEquals(SoccerPossessionState.TackleOutcome.PROTECTED,
                st.tryPlayerTackle(p2, 1.4, 0.0, 0.0, 0.0, -1.0, 0.0, 0.19, false, ball, 103L));
        assertEquals(SoccerPossessionState.TackleOutcome.POKE_LOOSE,
                st.tryPlayerTackle(p2, 1.4, 0.0, 0.0, 0.0, -1.0, 0.0, 0.19, true, ball, 115L));
        assertNull(st.carrierId());

        st.reset(200L);
        ball.setPosition(0.0, 0.19, 0.0);
        assertTrue(st.tryAcquire(p1, 0.0, 0.0, false, false, true, 0.4, 0.19, ball, 200L));
        assertEquals(SoccerPossessionState.TackleOutcome.CLEAN_STEAL,
                st.tryPlayerTackle(p2, 1.5, 0.0, -3.0, 0.0, -1.0, 0.0, 0.19, false, ball, 215L));
        assertEquals(p2, st.carrierId());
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

        // Steal cooldown / protection window blocks instant ping-pong back to A.
        assertFalse(st.tryAcquire(a, 0.0, 0.0, false, false, 0.4, 0.19, ball, 13L));
        assertFalse(st.tryAcquire(a, 0.0, 0.0, false, false, 0.4, 0.19, ball, 12L + SoccerPossessionState.STEAL_COOLDOWN_TICKS - 1));
        assertTrue(st.tryAcquire(a, 0.0, 0.0, false, false, 0.4, 0.19, ball, 12L + SoccerPossessionState.STEAL_COOLDOWN_TICKS));
        assertEquals(a, st.carrierId());

        // Human players receive a longer steal-protection window (22 ticks).
        st.reset(100L);
        assertTrue(st.tryAcquire(a, 0.0, 0.0, false, false, true, 0.4, 0.19, ball, 100L));
        assertFalse(st.canStealNow(b, 100L + SoccerPossessionState.PLAYER_STEAL_PROTECTION_TICKS - 1));
        assertTrue(st.canStealNow(b, 100L + SoccerPossessionState.PLAYER_STEAL_PROTECTION_TICKS));

        // Disconnect clears carrier cleanly.
        st.releaseIfCarrier(a, 130L);
        assertEquals(SoccerPossessionState.State.FREE, st.state());
        assertNull(st.carrierId());
    }

    @Test
    void dribbleTouchUsesLocalYNotRawWorldY() {
        UUID player = UUID.randomUUID();
        SoccerPossessionState pos = new SoccerPossessionState();
        SoccerPhysics.BallState freeBall = new SoccerPhysics.BallState();
        freeBall.setPosition(10.0, 64.19, 10.0);
        freeBall.onGround = true;

        assertTrue(pos.tryAcquire(player, 4.0, 0.0, false, false, true, 0.5, 0.19, freeBall, 0L));
        assertEquals(SoccerPossessionState.TouchResult.PUSH,
                pos.applyDribbleTouch(freeBall, 0.19, 9.8, 10.0, 4.0, 0.0, 1.0, 0.0, false, false, 0L));
        assertEquals(player, pos.carrierId(), "Must retain possession at world Y=64.19 when localY=0.19");

        // Truly high overhead ball breaks possession cleanly.
        assertEquals(SoccerPossessionState.TouchResult.NONE,
                pos.applyDribbleTouch(freeBall, 2.4, 9.8, 10.0, 4.0, 0.0, 1.0, 0.0, false, false, 10L));
        assertNull(pos.carrierId());
    }

    @Test
    void betweenTouchesBallRollsOnPureInertiaWithZeroMagneticLateralPull() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        UUID carrier = UUID.randomUUID();
        SoccerPossessionState pos = new SoccerPossessionState();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(0.5, field.ballRadius, 0.0);
        ball.onGround = true;
        assertTrue(pos.tryAcquire(carrier, 4.0, 0.0, false, false, 0.5, ball.y, ball, 0L));

        // First forward push triggers immediately.
        assertEquals(SoccerPossessionState.TouchResult.PUSH,
                pos.applyDribbleTouch(ball, 0.0, 0.0, 4.0, 0.0, 1.0, 0.0, false, false, 0L));
        // Now inject slight lateral velocity & look slightly sideways: between touch beats (ticks 1..2),
        // velocity MUST stay 100% untouched (zero magnetic centering pull!).
        ball.vu = 4.2;
        ball.vw = 1.6;
        for (int t = 1; t < SoccerPossessionState.DribbleMode.NORMAL.minCutbackTicks; t++) {
            double vuBefore = ball.vu;
            double vwBefore = ball.vw;
            SoccerPossessionState.TouchResult r = pos.applyDribbleTouch(
                    ball, 0.2, 0.0, 4.0, 0.0, 0.85, -0.52, false, false, t);
            assertEquals(SoccerPossessionState.TouchResult.NONE, r);
            assertEquals(vuBefore, ball.vu, 0.0, "Non-touch tick must not alter vu");
            assertEquals(vwBefore, ball.vw, 0.0, "Non-touch tick must not alter vw (no magnet pull)");
        }
    }

    @Test
    void sharpCutbackBrakesOldMomentumAndStratifiesShieldNormalSprint() {
        assertTrue(SoccerPossessionState.DribbleMode.SHIELD.touchIntervalTicks
                < SoccerPossessionState.DribbleMode.NORMAL.touchIntervalTicks);
        assertTrue(SoccerPossessionState.DribbleMode.NORMAL.touchIntervalTicks
                < SoccerPossessionState.DribbleMode.SPRINT_KNOCK.touchIntervalTicks);
        assertTrue(SoccerPossessionState.DribbleMode.SHIELD.cutbackBrakeKeep
                < SoccerPossessionState.DribbleMode.NORMAL.cutbackBrakeKeep);
        assertTrue(SoccerPossessionState.DribbleMode.NORMAL.cutbackBrakeKeep
                < SoccerPossessionState.DribbleMode.SPRINT_KNOCK.cutbackBrakeKeep);

        double shieldResidual = measureCutbackLateralSkid(true, false, 5.0);
        double normalResidual = measureCutbackLateralSkid(false, false, 6.5);
        double sprintResidual = measureCutbackLateralSkid(false, true, 9.5);

        assertTrue(shieldResidual < normalResidual && normalResidual < sprintResidual,
                "Expected SHIELD < NORMAL < SPRINT lateral skid on 90-deg cutback, got "
                        + shieldResidual + ", " + normalResidual + ", " + sprintResidual);
    }

    private static double measureCutbackLateralSkid(boolean sneak, boolean sprint, double initialVu) {
        UUID carrier = UUID.randomUUID();
        SoccerPossessionState pos = new SoccerPossessionState();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(0.6, SoccerFieldSpec.DEFAULT_BALL_RADIUS, 0.0);
        ball.setVelocity(0.0, 0.0, 0.0);
        ball.onGround = true;
        assertTrue(pos.tryAcquire(carrier, 0.0, 0.0, sneak, sprint, 0.6, ball.y, ball, 0L));
        // Push once so lastTouchTick is recorded at tick 0.
        pos.applyDribbleTouch(ball, 0.0, 0.0, initialVu * 0.5, 0.0, 1.0, 0.0, sneak, sprint, 0L);
        ball.vu = initialVu;
        ball.vw = 0.0;
        // Sharp 90-degree turn toward +W after minCutbackTicks.
        SoccerPossessionState.DribbleMode mode = SoccerPossessionState.DribbleMode.fromInput(sneak, sprint);
        SoccerPossessionState.TouchResult res = pos.applyDribbleTouch(
                ball, 0.0, 0.0, 0.0, initialVu * 0.4, 0.0, 1.0, sneak, sprint, mode.minCutbackTicks);
        assertEquals(SoccerPossessionState.TouchResult.CUTBACK, res);
        assertTrue(ball.vw > 0.5, "Cutback must impulse ball toward new +W heading");
        // Residual velocity along old +U axis measures momentum skid.
        return Math.abs(ball.vu);
    }

    @Test
    void nonCarrierCannotKickOrStopControlledBallWhileStealStillWorks() {
        UUID carrier = UUID.randomUUID();
        UUID opponent = UUID.randomUUID();
        SoccerPossessionState pos = new SoccerPossessionState();
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(0.5, SoccerFieldSpec.DEFAULT_BALL_RADIUS, 0.0);
        ball.setVelocity(1.5, 0.0, 0.2);
        ball.onGround = true;

        assertTrue(pos.tryAcquire(carrier, 2.0, 0.0, false, false, true, 0.4, ball.y, ball, 10L));
        assertEquals(carrier, pos.carrierId());
        double vuBefore = ball.vu;
        double vwBefore = ball.vw;

        for (SoccerPossessionState.KickAction act : SoccerPossessionState.KickAction.values()) {
            assertFalse(pos.executeKick(opponent, act, 1.0f, 1.0, 0.0, 10.0, 0.0f, ball, 12L),
                    "Non-carrier must not be able to execute " + act + " on a controlled ball");
        }
        assertEquals(carrier, pos.carrierId());
        assertEquals(vuBefore, ball.vu, 1e-9);
        assertEquals(vwBefore, ball.vw, 1e-9);

        // Legitimate tackle/steal after protection expires still works.
        long afterProtect = 10L + SoccerPossessionState.PLAYER_STEAL_PROTECTION_TICKS;
        assertTrue(pos.tryAcquire(opponent, 2.0, 0.0, false, false, true, 0.4, ball.y, ball, afterProtect));
        assertEquals(opponent, pos.carrierId());
    }
}
