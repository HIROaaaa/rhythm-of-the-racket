package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VolleySessionHealthTest {

    @Test
    void longContinuousDoublesMatchNeverTimesOutWithPresentParticipantsAndActiveRallies() {
        VolleySessionHealth health = new VolleySessionHealth();
        int lastHit = 0;
        for (int tick = 0; tick < 72000; tick++) { // 60 minutes at 20 TPS
            assertTrue(health.tickCourt(true, true, true));
            boolean betweenRallies = (tick % 600) < 20;
            assertFalse(health.shouldRecoverBall(!betweenRallies, !betweenRallies, false, false));
            for (int seat = 0; seat < VolleySessionHealth.MAX_SEATS; seat++) {
                assertTrue(health.tickSeat(seat, true, seat >= 1, true));
            }
            if (tick % 50 == 0) {
                lastHit = tick;
            }
            assertFalse(VolleyballMatchLogic.rallyTimedOut(tick, lastHit));
        }
    }

    @Test
    void activeRallyPastTwentySecondsDoesNotTimeoutButIdleBallDoes() {
        assertFalse(VolleyballMatchLogic.rallyTimedOut(450, 410));
        assertFalse(VolleyballMatchLogic.rallyTimedOut(1200, 800));
        assertTrue(VolleyballMatchLogic.rallyTimedOut(401, 0));
        assertTrue(VolleyballMatchLogic.rallyTimedOut(1201, 800));
    }

    @Test
    void transientMaidAndPlayerAbsencesRecoverWithoutAbortingMatch() {
        VolleySessionHealth health = new VolleySessionHealth();
        // Maid temporarily leaves chunk or touches a vehicle for 40 ticks, then returns.
        for (int t = 0; t < 40; t++) {
            assertTrue(health.tickSeat(2, true, true, false));
        }
        assertEquals(40, health.seatAbsentTicks(2));
        assertTrue(health.tickSeat(2, true, true, true));
        assertEquals(0, health.seatAbsentTicks(2));

        // Player briefly dies and respawns within 60 seconds.
        for (int t = 0; t < VolleySessionHealth.PLAYER_ABSENT_GRACE_TICKS; t++) {
            assertTrue(health.tickSeat(0, true, false, false));
        }
        assertTrue(health.tickSeat(0, true, false, true));
        assertEquals(0, health.seatAbsentTicks(0));
    }

    @Test
    void permanentAbsenceOrBrokenLoadedCourtEventuallyTerminatesMatch() {
        VolleySessionHealth health = new VolleySessionHealth();
        // Unloaded court chunk must not abort.
        assertTrue(health.tickCourt(true, false, false));
        // Loaded and genuinely broken court aborts immediately.
        assertFalse(health.tickCourt(true, true, false));

        // Missing court reference gets grace window before aborting.
        health.reset();
        for (int t = 0; t < VolleySessionHealth.COURT_MISSING_GRACE_TICKS; t++) {
            assertTrue(health.tickCourt(false, false, false));
        }
        assertFalse(health.tickCourt(false, false, false));

        // Permanently absent maid aborts after MAID_ABSENT_GRACE_TICKS.
        health.reset();
        for (int t = 0; t < VolleySessionHealth.MAID_ABSENT_GRACE_TICKS; t++) {
            assertTrue(health.tickSeat(1, true, true, false));
        }
        assertFalse(health.tickSeat(1, true, true, false));

        // Permanently absent human player aborts after PLAYER_ABSENT_GRACE_TICKS.
        health.reset();
        for (int t = 0; t < VolleySessionHealth.PLAYER_ABSENT_GRACE_TICKS; t++) {
            assertTrue(health.tickSeat(0, true, false, false));
        }
        assertFalse(health.tickSeat(0, true, false, false));
    }

    @Test
    void lostOrOrphanedBallRecoversInsteadOfAbortingMatch() {
        VolleySessionHealth health = new VolleySessionHealth();
        // Missing ball waits 60 ticks then asks caller to clear and re-issue.
        for (int t = 0; t < VolleySessionHealth.BALL_MISSING_RECOVER_TICKS; t++) {
            assertFalse(health.shouldRecoverBall(true, false, false, false));
            assertTrue(health.isWaitingForBallRecovery());
        }
        assertTrue(health.shouldRecoverBall(true, false, false, false));
        assertFalse(health.isWaitingForBallRecovery());

        // Orphaned dead ball still referenced by volley.live also recovers.
        for (int t = 0; t < VolleySessionHealth.BALL_MISSING_RECOVER_TICKS; t++) {
            assertFalse(health.shouldRecoverBall(true, true, false, true));
        }
        assertTrue(health.shouldRecoverBall(true, true, false, true));

        // Wrong entity type recovers immediately without waiting.
        assertTrue(health.shouldRecoverBall(true, true, true, false));

        // No live ball during serve pause stays healthy and clears pending counter.
        assertFalse(health.shouldRecoverBall(false, false, false, false));
        assertEquals(0, health.ballMissingTicks());
    }
}
