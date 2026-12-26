package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec.FormationPoint;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode.Phase;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode.TickEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerKickoffAndResetTest {

    @Test
    void kickoffFormationsPlaceOwnHalfAndKeepNonTakersOutsideCenterCircleAcrossAllPitches() {
        SoccerFieldSpec[] pitches = new SoccerFieldSpec[] {
                SoccerFieldSpec.standard(0.0, 64.0, 0.0, true),
                SoccerFieldSpec.standard5v5(100.0, 70.0, -50.0, false),
                SoccerFieldSpec.custom(0.0, 64.0, 0.0, true, 26.0, 18.0),
                SoccerFieldSpec.custom(0.0, 64.0, 0.0, false, 78.0, 50.0)
        };
        int[] roles = new int[] {
                SoccerFieldSpec.ROLE_FW, SoccerFieldSpec.ROLE_LMF, SoccerFieldSpec.ROLE_RMF,
                SoccerFieldSpec.ROLE_DF, SoccerFieldSpec.ROLE_LDF, SoccerFieldSpec.ROLE_RDF, SoccerFieldSpec.ROLE_GK
        };

        for (SoccerFieldSpec spec : pitches) {
            double minClearance = spec.centerCircleRadius + SoccerFieldSpec.KICKOFF_DEFENDER_CLEARANCE;
            for (int team : new int[] { SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_BLUE }) {
                double ownSign = team == SoccerFieldSpec.TEAM_BLUE ? 1.0 : -1.0;

                // Designated kickoff taker stands right behind center spot on own half.
                FormationPoint taker = spec.computeKickoffSlot(team, SoccerFieldSpec.ROLE_FW, 0, true);
                assertTrue(taker.u * ownSign > 0.5 && Math.abs(taker.u) <= 1.2,
                        "Kickoff taker should stand right next to center spot in own half, got u=" + taker.u);
                assertEquals(0.0, taker.w, 1.0e-6);

                // Every non-taker (especially opposing team) stays strictly inside own half & outside center circle + 0.6.
                for (int r = 0; r < roles.length; r++) {
                    FormationPoint p = spec.computeKickoffSlot(team, roles[r], r, false);
                    assertTrue(p.u * ownSign > 0.5,
                            "Non-taker must be in own half for team=" + team + " role=" + roles[r] + " u=" + p.u);
                    assertTrue(Math.abs(p.u) <= spec.halfLength - 1.0,
                            "Non-taker must stay inside pitch length, u=" + p.u);
                    assertTrue(Math.abs(p.w) <= spec.halfWidth - 1.0,
                            "Non-taker must stay inside pitch width, w=" + p.w);
                    double dist = Math.hypot(p.u, p.w);
                    assertTrue(dist >= minClearance,
                            "Non-taker dist=" + dist + " must be >= centerCircleRadius+0.6 (" + minClearance + ")");
                }
            }
        }
    }

    @Test
    void penaltyFormationsPositionKickerGoalkeeperAndSidelineSpectatorsCleanly() {
        SoccerFieldSpec spec = SoccerFieldSpec.standard(0.0, 64.0, 0.0, true);
        for (int defSide : new int[] { SoccerFieldSpec.TEAM_BLUE, SoccerFieldSpec.TEAM_RED }) {
            FormationPoint kicker = spec.computePenaltySlot(defSide, true, false, 0);
            FormationPoint gk = spec.computePenaltySlot(defSide, false, true, 0);
            double spotU = spec.penaltySpotU(defSide);
            assertEquals(0.0, kicker.w, 1.0e-6);
            assertTrue(Math.abs(kicker.u - (spotU - defSide * 1.15)) < 0.05);
            assertEquals(0.0, gk.w, 1.0e-6);
            assertTrue(Math.abs(gk.u - defSide * (spec.halfLength - 0.95)) < 0.05);

            for (int idx = 0; idx < 6; idx++) {
                FormationPoint s = spec.computePenaltySlot(defSide, false, false, idx);
                assertTrue(Math.abs(s.w) >= spec.halfGoalWidth + 2.0 && Math.abs(s.w) <= spec.halfWidth - 1.5,
                        "Spectator must stand cleanly along outer sideline, got w=" + s.w);
                assertTrue(Math.abs(s.u) <= spec.halfLength - spec.penaltyAreaDepth - 1.5,
                        "Spectator must stand outside the penalty box, got u=" + s.u);
            }
        }
    }

    @Test
    void kickoffHoldEncroachmentDetectionAndClampingKeepScoringTeamOutsideCircle() {
        SoccerFieldSpec spec = SoccerFieldSpec.standard(0.0, 64.0, 0.0, true);
        double minClear = spec.centerCircleRadius + SoccerFieldSpec.KICKOFF_DEFENDER_CLEARANCE;

        // Kickoff team (BLUE) is NEVER blocked by encroachment check.
        assertFalse(spec.isEncroachingKickoffHold(0.5, 0.0, SoccerFieldSpec.TEAM_BLUE, SoccerFieldSpec.TEAM_BLUE));
        // Scoring team (RED) stepping into center circle or crossing halfway IS encroaching!
        assertTrue(spec.isEncroachingKickoffHold(-2.0, 0.0, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_BLUE));
        assertTrue(spec.isEncroachingKickoffHold(1.0, 6.0, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_BLUE));
        assertFalse(spec.isEncroachingKickoffHold(-8.0, 0.0, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_BLUE));

        double[] clamped = new double[2];
        spec.clampOutsideKickoffHold(-1.5, 0.8, SoccerFieldSpec.TEAM_RED, clamped);
        assertTrue(clamped[0] < 0.0, "Clamped RED actor must stay in RED (-u) half");
        assertTrue(Math.hypot(clamped[0], clamped[1]) >= minClear,
                "Clamped RED actor must stay outside center circle + 0.6");
    }

    @Test
    void postGoalAwardsCenterKickoffToConcedingTeamAndEnforcesKickoffHoldWindow() {
        SoccerMatchMode mode = new SoccerMatchMode();
        mode.startMatch3v3(120);

        // Initial match start enters KICKOFF_HOLD with RED kicking off.
        assertEquals(Phase.KICKOFF_HOLD, mode.phase());
        assertEquals(SoccerFieldSpec.TEAM_RED, mode.kickoffTeam());
        assertEquals(SoccerMatchMode.KICKOFF_HOLD_TICKS, mode.kickoffHoldTicks());
        assertEquals(Phase.KICKOFF_HOLD, SoccerMatchMode.unpackPhase(mode.packHudMeta()));
        assertFalse(SoccerMatchMode.unpackBlueTurn(mode.packHudMeta()));

        // Conceding/kickoff team's first touch releases KICKOFF_HOLD immediately.
        assertTrue(mode.releaseKickoffHold());
        assertEquals(Phase.PLAYING, mode.phase());
        assertFalse(mode.isKickoffHold());

        // RED scores -> 50-tick GOAL_LOCK celebration window -> KICKOFF_RESET with BLUE (conceding team) kicking off!
        assertTrue(mode.recordMatchGoal(SoccerFieldSpec.TEAM_RED));
        assertEquals(Phase.GOAL_LOCK, mode.phase());
        assertEquals(SoccerMatchMode.GOAL_LOCK_TICKS, mode.goalLockTicks());
        assertEquals(50, SoccerMatchMode.GOAL_LOCK_TICKS);
        assertEquals(SoccerFieldSpec.TEAM_BLUE, mode.kickoffTeam());

        TickEvent resetEv = TickEvent.NONE;
        for (int t = 0; t < SoccerMatchMode.GOAL_LOCK_TICKS; t++) {
            resetEv = mode.tick();
            if (t < SoccerMatchMode.GOAL_LOCK_TICKS - 1) {
                assertEquals(TickEvent.NONE, resetEv);
            }
        }
        assertEquals(TickEvent.KICKOFF_RESET, resetEv);
        assertEquals(Phase.KICKOFF_HOLD, mode.phase());
        assertEquals(SoccerFieldSpec.TEAM_BLUE, mode.kickoffTeam());
        assertTrue(SoccerMatchMode.unpackBlueTurn(mode.packHudMeta()),
                "HUD metadata must indicate BLUE center kickoff after RED scores");

        // If untouched, KICKOFF_HOLD auto-expires after 60 ticks and resumes PLAYING.
        for (int t = 0; t < SoccerMatchMode.KICKOFF_HOLD_TICKS; t++) {
            assertEquals(TickEvent.NONE, mode.tick());
        }
        assertEquals(Phase.PLAYING, mode.phase());

        // BLUE scores -> after GOAL_LOCK, RED (conceding team) receives center kickoff!
        assertTrue(mode.recordMatchGoal(SoccerFieldSpec.TEAM_BLUE));
        assertEquals(SoccerFieldSpec.TEAM_RED, mode.kickoffTeam());
        for (int t = 0; t < SoccerMatchMode.GOAL_LOCK_TICKS; t++) {
            resetEv = mode.tick();
        }
        assertEquals(TickEvent.KICKOFF_RESET, resetEv);
        assertEquals(Phase.KICKOFF_HOLD, mode.phase());
        assertEquals(SoccerFieldSpec.TEAM_RED, mode.kickoffTeam());
        assertFalse(SoccerMatchMode.unpackBlueTurn(mode.packHudMeta()));
    }
}
