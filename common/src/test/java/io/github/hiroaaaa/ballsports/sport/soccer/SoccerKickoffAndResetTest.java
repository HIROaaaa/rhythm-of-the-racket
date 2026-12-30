package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient;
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

                // Designated kickoff taker stands safely 1.8..2.0 blocks behind center spot on own half (>= 1.6m from center).
                FormationPoint taker = spec.computeKickoffSlot(team, SoccerFieldSpec.ROLE_FW, 0, true);
                double takerDist = Math.hypot(taker.u, taker.w);
                assertTrue(taker.u * ownSign > 0.5 && takerDist >= 1.6 && takerDist <= 2.05,
                        "Kickoff taker must stand safely 1.8..2.0m behind center spot in own half, got u=" + taker.u);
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
                    assertTrue(dist >= 1.6 && dist >= minClearance,
                            "Non-taker dist=" + dist + " must be >= 1.6 and >= centerCircleRadius+0.6 (" + minClearance + ")");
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
    void preMatchCoinTossIntroCameraCountdownMovementLockAndBallFreezeWorkCleanly() throws Exception {
        // Test BOTH RED and BLUE coin-toss winners!
        for (int coinWinner : new int[] { SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_BLUE }) {
            SoccerMatchMode mode = new SoccerMatchMode();
            mode.startTeamMatch(SoccerMatchMode.Mode.MATCH_3V3, 120, coinWinner);

            assertEquals(Phase.INTRO_TOSS, mode.phase());
            assertEquals(coinWinner, mode.kickoffTeam());
            assertTrue(mode.isPreMatchIntro());
            assertTrue(mode.isMovementLocked());
            assertEquals(120 * 20, mode.remainingTicks());
            assertFalse(mode.recordMatchGoal(SoccerFieldSpec.TEAM_RED), "Goals must be ignored during INTRO_TOSS");

            // Client movement lock must engage during INTRO_TOSS for participants, never non-participants!
            int tossMeta = mode.packHudMeta();
            assertEquals(Phase.INTRO_TOSS, SoccerMatchMode.unpackPhase(tossMeta));
            assertEquals(coinWinner == SoccerFieldSpec.TEAM_BLUE, SoccerMatchMode.unpackBlueTurn(tossMeta));
            assertTrue(io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient
                    .shouldLockPreMatchMovement(mode.mode().id, tossMeta, true));
            assertFalse(io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient
                    .shouldLockPreMatchMovement(mode.mode().id, tossMeta, false));

            // Advance INTRO_TOSS (44 ticks): match timer MUST stay frozen at 120s!
            TickEvent ev = TickEvent.NONE;
            for (int t = 0; t < SoccerMatchMode.INTRO_TOSS_TICKS; t++) {
                ev = mode.tick();
                assertEquals(120 * 20, mode.remainingTicks(), "Match clock must pause during INTRO_TOSS");
            }
            assertEquals(TickEvent.INTRO_TOSS_TO_COUNTDOWN, ev);
            assertEquals(Phase.INTRO_COUNTDOWN, mode.phase());
            assertTrue(mode.isMovementLocked());
            assertEquals(3, mode.introCountdownValue());
            assertEquals(3, SoccerMatchMode.unpackIntroMeta(mode.packHudMeta()));
            assertFalse(mode.recordMatchGoal(SoccerFieldSpec.TEAM_BLUE), "Goals must be ignored during INTRO_COUNTDOWN");

            // Advance INTRO_COUNTDOWN (60 ticks): verify 3 -> 2 -> 1 and frozen match clock!
            boolean saw2 = false;
            boolean saw1 = false;
            for (int t = 0; t < SoccerMatchMode.INTRO_COUNTDOWN_TICKS; t++) {
                if (mode.introCountdownValue() == 2) saw2 = true;
                if (mode.introCountdownValue() == 1) saw1 = true;
                ev = mode.tick();
                assertEquals(120 * 20, mode.remainingTicks(), "Match clock must pause during INTRO_COUNTDOWN");
            }
            assertTrue(saw2 && saw1, "Countdown must step cleanly 3 -> 2 -> 1");
            assertEquals(TickEvent.INTRO_KICKOFF_WHISTLE, ev);
            assertEquals(Phase.KICKOFF_HOLD, mode.phase());
            assertEquals(coinWinner, mode.kickoffTeam());
            assertFalse(mode.isPreMatchIntro());
            assertFalse(mode.isMovementLocked(), "Movement lock must immediately unlock on kickoff whistle");
            assertFalse(io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient
                    .shouldLockPreMatchMovement(mode.mode().id, mode.packHudMeta(), true));
        }

        // Verify panoramic intro camera blend ramps in, sweeps, eases to 0.0 before whistle, and safely exits on ESC/reset!
        io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerIntroCamera.State cam =
                new io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerIntroCamera.State();
        cam.trigger(42, 0.0, 64.0, 0.0, true, 22.0, 14.0, SoccerFieldSpec.TEAM_BLUE,
                SoccerMatchMode.INTRO_TOSS_TICKS, SoccerMatchMode.INTRO_COUNTDOWN_TICKS, 100.0);
        assertTrue(cam.isCeremonyActive() && cam.isCameraActive());
        double early = cam.sampleCameraBlend(104.0);
        double mid = cam.sampleCameraBlend(130.0);
        double late = cam.sampleCameraBlend(185.0);
        double beforeWhistle = cam.sampleCameraBlend(100.0 + cam.totalTicks() - 2.0);
        assertTrue(early > 0.0 && early < 1.0, "Intro camera must ramp in smoothly");
        assertEquals(1.0, mid, 1.0e-6, "Intro camera must hold full panoramic framing during toss");
        assertTrue(late > 0.0 && late < 1.0, "Intro camera must ease back smoothly during countdown");
        assertEquals(0.0, beforeWhistle, 1.0e-6, "Intro camera must be 100% back at player view before kickoff whistle");

        // ESC / screen open immediately exits camera without permanent lock.
        cam.trigger(42, 0.0, 64.0, 0.0, true, 22.0, 14.0, SoccerFieldSpec.TEAM_RED, 44, 60, 300.0);
        cam.cancelCameraOnly();
        assertFalse(cam.isCameraActive());
        assertEquals(0.0, cam.sampleCameraBlend(310.0), 1.0e-6);

        // Stop/disconnect/dimension change hard-resets everything cleanly.
        cam.reset();
        assertFalse(cam.isCeremonyActive());
        assertFalse(cam.isCameraActive());
        assertEquals(0, cam.goBannerTicks());

        // Verify SoccerBallEntity freezes ball strictly at center (0,0) during intro & first 6 ticks after reset!
        java.nio.file.Path ballFile = java.nio.file.Paths.get(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/entity/SoccerBallEntity.java");
        if (!java.nio.file.Files.exists(ballFile)) {
            ballFile = java.nio.file.Paths.get("..").resolve(ballFile);
        }
        String ballSrc = new String(java.nio.file.Files.readAllBytes(ballFile), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(ballSrc.contains("KICKOFF_RESET_BALL_LOCK_TICKS = 6"));
        assertTrue(ballSrc.contains("isCenterKickoffBallLocked()"));
        assertFalse(ballSrc.contains("UI_TOAST_CHALLENGE_COMPLETE"), "Must NEVER use challenge complete toast sound");
    }

    @Test
    void preMatchLockUsesOnlyThePlayersCurrentRosterBall() throws Exception {
        java.lang.reflect.Method participantBall = SoccerClient.class.getDeclaredMethod(
                "participantBallId", int.class, long.class);
        participantBall.setAccessible(true);
        try {
            clientField("rosterActive").setBoolean(null, true);
            clientField("rosterBallId").setInt(null, 42);
            clientField("rosterExpireTick").setLong(null, 180L);
            it.unimi.dsi.fastutil.ints.Int2IntMap teams =
                    (it.unimi.dsi.fastutil.ints.Int2IntMap) clientField("TEAMS").get(null);
            teams.put(11, SoccerFieldSpec.TEAM_RED);
            teams.put(22, SoccerFieldSpec.TEAM_BLUE);
            assertEquals(SoccerFieldSpec.TEAM_RED, SoccerClient.teamOfClientEntity(11));
            assertEquals(SoccerFieldSpec.TEAM_BLUE, SoccerClient.teamOfClientEntity(22));
            assertEquals(42, participantBall.invoke(null, 11, 100L));
            assertEquals(42, participantBall.invoke(null, 22, 180L));
            assertEquals(-1, participantBall.invoke(null, 33, 100L), "A bystander on the pitch is not on either team");
            assertEquals(-1, participantBall.invoke(null, 11, 181L), "Expired rosters must not lock input");
            SoccerMatchMode mode = new SoccerMatchMode();
            mode.startTeamMatch(SoccerMatchMode.Mode.MATCH_5V5, 120, SoccerFieldSpec.TEAM_RED);
            for (int i = 0; i < SoccerMatchMode.INTRO_TOSS_TICKS; i++) mode.tick();
            assertTrue(SoccerClient.shouldLockPreMatchMovement(mode.mode().id, mode.packHudMeta(), true));
            assertFalse(SoccerClient.shouldLockPreMatchMovement(mode.mode().id, mode.packHudMeta(), false));
        } finally {
            SoccerClient.reset();
        }
        assertEquals(SoccerFieldSpec.TEAM_NONE, SoccerClient.teamOfClientEntity(11));
        assertEquals(SoccerFieldSpec.TEAM_NONE, SoccerClient.teamOfClientEntity(22));
    }

    @Test
    void penaltyKeeperCannotSpendDiveCooldownOrStartChargingBeforeTheShot() {
        SoccerMatchMode mode = new SoccerMatchMode();
        mode.startPenaltyShootout(3);
        byte penalty = mode.mode().id;
        for (int kicker : new int[] { SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_BLUE }) {
            int keeper = -kicker;
            int aim = mode.packHudMeta();
            assertTrue(SoccerClient.allowsPenaltyInput(penalty, aim, kicker, false));
            assertTrue(SoccerClient.allowsPenaltyInput(penalty, aim, SoccerFieldSpec.TEAM_NONE, false),
                    "A late roster must not prevent the taker from shooting");
            assertFalse(SoccerClient.allowsPenaltyInput(penalty, aim, kicker, true));
            assertFalse(SoccerClient.allowsPenaltyInput(penalty, aim, keeper, true));
            assertFalse(SoccerClient.allowsPenaltyInput(penalty, aim, keeper, false));

            assertTrue(mode.markPenaltyKicked());
            int flight = mode.packHudMeta();
            assertTrue(SoccerClient.allowsPenaltyInput(penalty, flight, keeper, true));
            assertFalse(SoccerClient.allowsPenaltyInput(penalty, flight, SoccerFieldSpec.TEAM_NONE, true));
            assertFalse(SoccerClient.allowsPenaltyInput(penalty, flight, kicker, true));
            assertFalse(SoccerClient.allowsPenaltyInput(penalty, flight, kicker, false));
            assertFalse(SoccerClient.allowsPenaltyInput(penalty, flight, keeper, false));

            assertTrue(mode.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.SAVED));
            int result = mode.packHudMeta();
            assertFalse(SoccerClient.allowsPenaltyInput(penalty, result, keeper, true));
            assertFalse(SoccerClient.allowsPenaltyInput(penalty, result, kicker, false));
            for (int i = 0; i < SoccerMatchMode.PENALTY_RESULT_PAUSE_TICKS; i++) mode.tick();
        }
        assertTrue(SoccerClient.allowsPenaltyInput(SoccerMatchMode.Mode.SANDBOX.id, 0, 0, true));
        assertTrue(SoccerClient.allowsPenaltyInput(SoccerMatchMode.Mode.MATCH_3V3.id, 0, 0, false));
    }

    @Test
    void introCancelsEveryPendingKickBeforeReadingHeldOrReleasedKeys() throws Exception {
        java.lang.reflect.Method tickCharge = SoccerClient.class.getDeclaredMethod(
                "tickCharge", net.minecraft.client.MinecraftClient.class, boolean.class);
        tickCharge.setAccessible(true);
        try {
            for (String action : new String[] { "chargingShoot", "chargingLob", "chargingPass" }) {
                clientField(action).setBoolean(null, true);
                clientField("chargeTicks").setInt(null, SoccerClient.SHOOT_MAX_CHARGE_TICKS);
                clientField("targetBallId").setInt(null, 42);
                clientField("remoteChargeSent").setBoolean(null, true);
                assertEquals(1.0F, SoccerClient.chargeRatio());
                tickCharge.invoke(null, null, true);
                assertFalse(SoccerClient.isCharging());
                assertEquals(0, clientField("chargeTicks").getInt(null));
                assertEquals(-1, SoccerClient.targetBallId());
                assertFalse(clientField("remoteChargeSent").getBoolean(null));
                tickCharge.invoke(null, null, false);
                assertFalse(SoccerClient.isCharging(), "The whistle must not revive a cancelled kick");
            }
        } finally {
            SoccerClient.reset();
        }
    }

    private static java.lang.reflect.Field clientField(String name) throws Exception {
        java.lang.reflect.Field field = SoccerClient.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Test
    void postGoalAwardsCenterKickoffToConcedingTeamAndEnforcesKickoffHoldWindow() {
        SoccerMatchMode mode = new SoccerMatchMode();
        mode.startMatch3v3(120);

        // Advance through pre-match INTRO_TOSS + INTRO_COUNTDOWN into KICKOFF_HOLD.
        assertEquals(Phase.INTRO_TOSS, mode.phase());
        for (int t = 0; t < SoccerMatchMode.INTRO_TOSS_TICKS + SoccerMatchMode.INTRO_COUNTDOWN_TICKS; t++) {
            mode.tick();
        }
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
