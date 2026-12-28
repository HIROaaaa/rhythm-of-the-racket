package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.ExecutionOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.KickIntent;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.Role;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TeamPhase;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerTacticalAiTest {

    @Test
    void tacticalControllerThrottlesUpdatesAssignsSinglePresserAndAppliesHysteresis() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        SoccerTacticalController tc = new SoccerTacticalController();

        UUID redPlayer = UUID.randomUUID();
        UUID redDf = UUID.randomUUID();
        UUID redGk = UUID.randomUUID();
        UUID blueFw = UUID.randomUUID();
        UUID blueDf = UUID.randomUUID();
        UUID blueGk = UUID.randomUUID();

        List<AgentSnapshot> agents = Arrays.asList(
                new AgentSnapshot(redPlayer, SoccerFieldSpec.TEAM_RED, Role.FW, -2.0, 0.0, 0, 0, true),
                new AgentSnapshot(redDf, SoccerFieldSpec.TEAM_RED, Role.DF, -6.0, -1.0, 0, 0, false),
                new AgentSnapshot(redGk, SoccerFieldSpec.TEAM_RED, Role.GK, -14.5, 0.0, 0, 0, false),
                new AgentSnapshot(blueFw, SoccerFieldSpec.TEAM_BLUE, Role.FW, 2.0, 0.2, 0, 0, false),
                new AgentSnapshot(blueDf, SoccerFieldSpec.TEAM_BLUE, Role.DF, 5.0, -0.2, 0, 0, false),
                new AgentSnapshot(blueGk, SoccerFieldSpec.TEAM_BLUE, Role.GK, 14.5, 0.0, 0, 0, false)
        );
        BallSnapshot ball = new BallSnapshot(0.0, 0.19, 0.0, 0, 0, 0, redPlayer, SoccerFieldSpec.TEAM_RED);

        assertTrue(tc.updateIfDue(10L, false, field, ball, agents));
        assertFalse(tc.updateIfDue(12L, false, field, ball, agents), "Must stay throttled between 5-tick slices");
        assertTrue(tc.updateIfDue(15L, false, field, ball, agents));

        assertEquals(TeamPhase.ATTACKING, tc.teamPhase(SoccerFieldSpec.TEAM_RED));
        assertEquals(TeamPhase.DEFENDING, tc.teamPhase(SoccerFieldSpec.TEAM_BLUE));

        // Exactly ONE BLUE AI outfield presser (blueFw is closer than blueDf).
        assertEquals(blueFw, tc.primaryPresser(SoccerFieldSpec.TEAM_BLUE));
        int bluePressCount = 0;
        for (UUID id : new UUID[]{blueFw, blueDf, blueGk}) {
            TacticalOrder o = tc.orderFor(id);
            assertNotNull(o);
            if (o.primaryPresser) bluePressCount++;
        }
        assertEquals(1, bluePressCount, "Team must assign strictly one primary presser to prevent dog-piling");

        // Hysteresis keeps blueFw pressing even if blueDf moves only 0.6m closer.
        List<AgentSnapshot> slightlyCloser = Arrays.asList(
                new AgentSnapshot(redPlayer, SoccerFieldSpec.TEAM_RED, Role.FW, -2.0, 0.0, 0, 0, true),
                new AgentSnapshot(blueFw, SoccerFieldSpec.TEAM_BLUE, Role.FW, 2.6, 0.0, 0, 0, false),
                new AgentSnapshot(blueDf, SoccerFieldSpec.TEAM_BLUE, Role.DF, 2.0, 0.0, 0, 0, false),
                new AgentSnapshot(blueGk, SoccerFieldSpec.TEAM_BLUE, Role.GK, 14.5, 0.0, 0, 0, false)
        );
        assertTrue(tc.updateIfDue(20L, false, field, ball, slightlyCloser));
        assertEquals(blueFw, tc.primaryPresser(SoccerFieldSpec.TEAM_BLUE), "Hysteresis must prevent flip-flop");
    }

    @Test
    void roleExecutorHandlesGkNonPerfectSavesFwShootingAndOneTwoThroughBall() {
        // Easy/center shot vs fast corner thunderbolt.
        assertTrue(SoccerRoleExecutor.evaluateGkSaveSuccess(0.2, 0.8, 12.0, 0.72, 0.50));
        assertFalse(SoccerRoleExecutor.evaluateGkSaveSuccess(1.9, 1.8, 30.0, 0.60, 0.40),
                "Fast corner shot must be able to beat GK (non-100% saves)");
        assertFalse(SoccerRoleExecutor.evaluateGkSaveSuccess(3.5, 0.5, 10.0, 0.84, 0.0),
                "Shots well outside max GK dive reach (2.00m) must not be saved");

        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        UUID fwId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        UUID oppDfId = UUID.randomUUID();
        AgentSnapshot fw = new AgentSnapshot(fwId, SoccerFieldSpec.TEAM_RED, Role.FW, 9.0, 1.0, 0, 0, false);
        AgentSnapshot player = new AgentSnapshot(playerId, SoccerFieldSpec.TEAM_RED, Role.FW, 11.5, -2.5, 4.0, 0.0, true);
        AgentSnapshot oppDf = new AgentSnapshot(oppDfId, SoccerFieldSpec.TEAM_BLUE, Role.DF, 6.0, 2.0, 0, 0, false);
        List<AgentSnapshot> agents = Arrays.asList(fw, player, oppDf);
        BallSnapshot ballHeldByFw = new BallSnapshot(9.3, 0.19, 1.0, 0, 0, 0, fwId, SoccerFieldSpec.TEAM_RED);
        TacticalOrder attackOrder = new TacticalOrder(fwId, Role.FW, TeamPhase.ATTACKING, false, 10.0, 1.0);

        // With active one-two target running forward into open space -> THROUGH_PASS!
        ExecutionOrder oneTwoOrder = SoccerRoleExecutor.decide(fw, attackOrder, field, ballHeldByFw, agents, null, player, 0.6);
        assertEquals(KickIntent.THROUGH_PASS, oneTwoOrder.kickIntent);

        // Without one-two target, after settling, human teammate open with clear lane gets priority link-up pass!
        ExecutionOrder linkUpOrder = SoccerRoleExecutor.decide(fw, attackOrder, field, ballHeldByFw, agents, null, null, 0.6);
        assertTrue(linkUpOrder.kickIntent == KickIntent.PASS || linkUpOrder.kickIntent == KickIntent.THROUGH_PASS,
                "Expected maid to prioritize passing to open human teammate, got " + linkUpOrder.kickIntent);

        // Solo FW without teammate inside shooting range -> SHOOT at far corner!
        List<AgentSnapshot> soloAgents = Arrays.asList(fw, oppDf);
        ExecutionOrder shootOrder = SoccerRoleExecutor.decide(fw, attackOrder, field, ballHeldByFw, soloAgents, null, null, 0.6);
        assertEquals(KickIntent.SHOOT, shootOrder.kickIntent);
        assertTrue(shootOrder.aimU > 0.0 && shootOrder.aimW < 0.0, "FW on +W side should aim toward far -W corner");
    }

    @Test
    void jockeyDefenseCooldownsSettleHoldDeadlockClearAnd5v5FormationWork() {
        // 5v5 dynamic roles and wide spacing >= 4.0 blocks.
        Role[] r5 = SoccerTacticalController.assignFormationRoles(5, true);
        assertArrayEquals(new Role[]{Role.LMF, Role.RMF, Role.LDF, Role.RDF, Role.GK}, r5);
        assertTrue(SoccerTacticalController.MIN_TEAMMATE_SPACING >= 4.0);
        assertEquals(82, SoccerRoleExecutor.tackleCooldownForDifficulty(0));
        assertEquals(70, SoccerRoleExecutor.tackleCooldownForDifficulty(1));
        assertEquals(58, SoccerRoleExecutor.tackleCooldownForDifficulty(2));
        assertEquals(48, SoccerRoleExecutor.tackleCooldownForDifficulty(3));
        assertEquals(40, SoccerRoleExecutor.tackleCooldownForDifficulty(4));

        // Sneak shielding and cutback protection sharply suppress tackle success.
        assertTrue(SoccerRoleExecutor.evaluateTackleSuccess(1, false, false, 0.35));
        assertFalse(SoccerRoleExecutor.evaluateTackleSuccess(1, true, false, 0.35));
        assertFalse(SoccerRoleExecutor.evaluateTackleSuccess(1, false, true, 0.35));

        SoccerFieldSpec field5 = SoccerFieldSpec.forPreset(SoccerFieldSpec.Preset.STANDARD_5V5, 0, 64, 0, true);
        UUID player = UUID.randomUUID();
        UUID blueDf = UUID.randomUUID();
        UUID redMaid = UUID.randomUUID();
        List<AgentSnapshot> agents = Arrays.asList(
                new AgentSnapshot(player, SoccerFieldSpec.TEAM_RED, Role.LMF, 0.0, 0.0, 0, 0, true),
                new AgentSnapshot(redMaid, SoccerFieldSpec.TEAM_RED, Role.RMF, 0.8, 0.6, 0, 0, false),
                new AgentSnapshot(blueDf, SoccerFieldSpec.TEAM_BLUE, Role.DF, 1.5, 0.2, 0, 0, false)
        );
        BallSnapshot playerBall = new BallSnapshot(0.2, 0.19, 0.0, 0, 0, 0, player, SoccerFieldSpec.TEAM_RED);
        TacticalOrder pressOrder = new TacticalOrder(blueDf, Role.DF, TeamPhase.DEFENDING, true, 6.0, 0.0);

        // Jockey standoff: when tackle is on cooldown, defender holds ~1.8..2.4m goal-side instead of diving into carrier.
        ExecutionOrder jockey = SoccerRoleExecutor.decide(agents.get(2), pressOrder, field5, playerBall, agents,
                null, null, 0.6, 0, false, false);
        assertFalse(jockey.attemptSteal, "Must never attempt steal while tackle is unavailable");
        double standoff = Math.hypot(jockey.moveU - playerBall.u, jockey.moveW - playerBall.w);
        assertTrue(standoff >= SoccerRoleExecutor.JOCKEY_MIN_DIST - 0.05
                && standoff <= SoccerRoleExecutor.JOCKEY_MAX_DIST + 0.05,
                "Jockey standoff must stay in 1.8..2.4m, got " + standoff);

        // Settle-and-look-up hold: newly acquired ball (heldTicks = 2) must NOT kick immediately on tick 1.
        BallSnapshot maidBall = new BallSnapshot(0.8, 0.19, 0.6, 0, 0, 0, redMaid, SoccerFieldSpec.TEAM_RED);
        TacticalOrder holdOrder = new TacticalOrder(redMaid, Role.RMF, TeamPhase.ATTACKING, false, 8.0, 4.0);
        ExecutionOrder settling = SoccerRoleExecutor.decide(agents.get(1), holdOrder, field5, maidBall, agents,
                null, null, 0.6, 2, false, false);
        assertEquals(KickIntent.NONE, settling.kickIntent, "Maid must settle and look up before kicking");

        // Deadlock tracker: 2 AI maids stuck close around the ball for 30 ticks triggers decisive clearance.
        SoccerTacticalController tc = new SoccerTacticalController();
        boolean triggered = false;
        for (int t = 0; t < SoccerTacticalController.DEADLOCK_TRIGGER_TICKS; t++) {
            if (tc.tickDeadlockCheck(maidBall, agents)) {
                triggered = true;
            }
        }
        assertTrue(triggered, "Two AI maids stalled near the ball for 1.5s must trigger anti-deadlock clearance");
        ExecutionOrder clear = SoccerRoleExecutor.decide(agents.get(1), holdOrder, field5, maidBall, agents,
                null, null, 0.6, 2, true, false);
        assertEquals(KickIntent.CLEAR, clear.kickIntent);
    }

    @Test
    void oneTwoTrackerTriggersOnForwardRunAndDiscardsOnExpiryOrTurnover() {
        SoccerOneTwoTracker tracker = new SoccerOneTwoTracker();
        UUID player = UUID.randomUUID();
        UUID maid = UUID.randomUUID();
        UUID opp = UUID.randomUUID();

        tracker.recordPass(player, SoccerFieldSpec.TEAM_RED, 1.0, 0.0, 0.0, 100L);
        assertTrue(tracker.isActive());
        tracker.onPossessionChanged(maid, SoccerFieldSpec.TEAM_RED, 108L);
        assertTrue(tracker.isConfirmedReceived());

        // Not enough forward run yet -> false.
        assertFalse(tracker.shouldTriggerReturnPass(maid, 112L, 1.0, 0.0, 4.0));
        // Marked tightly by defender -> false.
        assertFalse(tracker.shouldTriggerReturnPass(maid, 112L, 4.5, 0.0, 1.0));
        // Active forward run + open space -> true!
        assertTrue(tracker.shouldTriggerReturnPass(maid, 114L, 4.5, 0.0, 3.5));

        // Expiry discards cleanly.
        assertTrue(tracker.expireIfStale(100L + SoccerOneTwoTracker.WINDOW_TICKS + 1L));
        assertFalse(tracker.isActive());

        // Opponent turnover discards immediately.
        tracker.recordPass(player, SoccerFieldSpec.TEAM_RED, 1.0, 0.0, 0.0, 200L);
        tracker.onPossessionChanged(opp, SoccerFieldSpec.TEAM_BLUE, 205L);
        assertFalse(tracker.isActive());
    }

    @Test
    void dialogueGuardDropsStaleEventsAndEnforcesPerMaidAndTeamCooldowns() {
        SoccerDialogueGuard guard = new SoccerDialogueGuard();
        UUID m1 = UUID.randomUUID();
        UUID m2 = UUID.randomUUID();

        // Stale event (> 20 ticks old) dropped silently.
        assertFalse(guard.tryAcquire(m1, "voice.ballsports.soccer.shoot", 50L, 80L));

        // Fresh event accepted once.
        assertTrue(guard.tryAcquire(m1, "voice.ballsports.soccer.shoot", 100L, 102L));
        // Same maid within cooldown blocked (even with different key).
        assertFalse(guard.tryAcquire(m1, "voice.ballsports.soccer.one_two", 110L, 110L));
        // Teammate with SAME event key within team cooldown blocked.
        assertFalse(guard.tryAcquire(m2, "voice.ballsports.soccer.shoot", 110L, 110L));
        // Teammate with DIFFERENT key allowed!
        assertTrue(guard.tryAcquire(m2, "voice.ballsports.soccer.call_press_ack", 110L, 110L));
        // Same maid after cooldown passes allowed again.
        assertTrue(guard.tryAcquire(m1, "voice.ballsports.soccer.shoot", 200L, 200L));
    }

    @Test
    void maidSpeedHardCapsMatchSpeedIIPlayerAndScaleAcrossFiveTiersWithBehaviorStratification() {
        double[] expectedSprint = new double[] { 5.40, 6.10, 6.80, 7.35, 7.85 };
        double[] expectedJog = new double[] { 4.20, 4.70, 5.30, 5.80, 6.20 };
        double[] expectedGk = new double[] { 3.40, 3.85, 4.30, 4.75, 5.20 };
        double[] expectedDiveReach = new double[] { 1.40, 1.65, 1.90, 2.15, 2.30 };
        int[] expectedGkReact = new int[] { 12, 9, 7, 6, 5 };

        double prevSprint = 0.0;
        double prevJog = 0.0;
        double prevGk = 0.0;
        double prevReach = 0.0;
        int prevReact = 99;
        int prevSettle = 99;
        int prevWindup = 99;
        for (int diff = 0; diff <= 4; diff++) {
            double sprintCap = SoccerRoleExecutor.maxSprintSpeedMs(diff);
            double jogCap = SoccerRoleExecutor.maxJogSpeedMs(diff);
            double gkCap = SoccerRoleExecutor.maxGkSpeedMs(diff);
            double diveReach = SoccerRoleExecutor.gkDiveReach(diff);
            int gkReact = SoccerRoleExecutor.gkReactionTicks(diff);
            int settle = SoccerRoleExecutor.settleTicksForDifficulty(diff, false);
            int windup = SoccerRoleExecutor.tackleWindupForDifficulty(diff);

            assertEquals(expectedSprint[diff], sprintCap, 1.0e-6);
            assertEquals(expectedJog[diff], jogCap, 1.0e-6);
            assertEquals(expectedGk[diff], gkCap, 1.0e-6);
            assertEquals(expectedDiveReach[diff], diveReach, 1.0e-6);
            assertEquals(expectedGkReact[diff], gkReact);
            assertEquals(new int[]{24, 22, 21, 19, 18}[diff], SoccerRoleExecutor.gkRecoveryTicks(diff));
            assertEquals(new int[]{60, 56, 52, 49, 45}[diff], SoccerRoleExecutor.gkDiveCooldownTicks(diff));
            assertEquals(new int[]{82, 70, 58, 48, 40}[diff], SoccerRoleExecutor.tackleCooldownForDifficulty(diff));

            assertTrue(sprintCap > prevSprint && jogCap > prevJog && gkCap > prevGk && diveReach > prevReach);
            assertTrue(gkReact < prevReact && settle < prevSettle && windup < prevWindup);
            prevSprint = sprintCap;
            prevJog = jogCap;
            prevGk = gkCap;
            prevReach = diveReach;
            prevReact = gkReact;
            prevSettle = settle;
            prevWindup = windup;
        }
        assertTrue(SoccerRoleExecutor.settleTicksForDifficulty(4, true) <= 4, "GODLIKE must play crisp one-touch!");

        // Velocity clamp math enforces hard cap strictly.
        double[] out = new double[2];
        assertTrue(SoccerRoleExecutor.clampHorizontalVelocity(7.0, 8.0, 7.85, out));
        assertEquals(7.85, Math.hypot(out[0], out[1]), 1.0e-6);
        assertFalse(SoccerRoleExecutor.clampHorizontalVelocity(2.0, 2.0, 7.85, out));
        assertEquals(2.0, out[0], 1.0e-6);
        assertEquals(2.0, out[1], 1.0e-6);
    }

    @Test
    void antiOobAiNeverPassesToOutOfBoundsPlayerAndCombinesMaidToMaidWithGkClearoutAndLaneCutting() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault(); // 44x28, halfLength=22, halfWidth=14
        UUID carrierMaid = UUID.randomUUID();
        UUID openInBoundsMaid = UUID.randomUUID();
        UUID oobCallingPlayer = UUID.randomUUID();
        UUID redGk = UUID.randomUUID();
        UUID blueFw = UUID.randomUUID();
        UUID blueDf = UUID.randomUUID();
        UUID blueGk = UUID.randomUUID();

        // 1. Player standing in the 4-block outer buffer (w = 15.8 > halfWidth=14) calls for pass ->
        //    MUST be ignored and maid MUST pass to open in-bounds maid teammate instead!
        AgentSnapshot carrier = new AgentSnapshot(carrierMaid, SoccerFieldSpec.TEAM_RED, Role.FW, 2.0, 4.0, 0, 0, false);
        AgentSnapshot oobPlayer = new AgentSnapshot(oobCallingPlayer, SoccerFieldSpec.TEAM_RED, Role.LMF, 6.0, 15.8, 0, 0, true);
        AgentSnapshot openMaid = new AgentSnapshot(openInBoundsMaid, SoccerFieldSpec.TEAM_RED, Role.RMF, 9.0, -4.5, 1.5, 0, false);
        AgentSnapshot opp = new AgentSnapshot(blueDf, SoccerFieldSpec.TEAM_BLUE, Role.DF, 5.0, 6.0, 0, 0, false);
        List<AgentSnapshot> agents = Arrays.asList(carrier, oobPlayer, openMaid, opp);
        BallSnapshot held = new BallSnapshot(2.3, 0.19, 4.0, 0, 0, 0, carrierMaid, SoccerFieldSpec.TEAM_RED);
        TacticalOrder order = new TacticalOrder(carrierMaid, Role.FW, TeamPhase.ATTACKING, false, 6.0, 4.0);

        ExecutionOrder res = SoccerRoleExecutor.decide(carrier, order, field, held, agents,
                oobCallingPlayer, null, 2, 0.72, 24, false, true);
        assertTrue(res.kickIntent == KickIntent.PASS || res.kickIntent == KickIntent.THROUGH_PASS,
                "Must pass to in-bounds maid when calling player is out-of-bounds, got " + res.kickIntent);
        assertEquals(openInBoundsMaid, res.passTargetId, "Must NEVER pass to an out-of-bounds player even when calling");
        assertTrue(field.isStrictlyInBounds(res.passTargetU, res.passTargetW, SoccerRoleExecutor.PASS_IN_BOUNDS_MARGIN));

        // 2. Forced clearance near sideline MUST aim cleanly downfield into interior channel (|targetW| <= halfWidth - 2.6)!
        AgentSnapshot nearSideCarrier = new AgentSnapshot(carrierMaid, SoccerFieldSpec.TEAM_RED, Role.FW, 0.0, 12.8, 0, 0, false);
        ExecutionOrder clear = SoccerRoleExecutor.decide(nearSideCarrier, order, field, held, agents,
                null, null, 2, 0.72, 24, true, true);
        assertEquals(KickIntent.CLEAR, clear.kickIntent);
        assertTrue(Math.abs(clear.moveW) <= field.halfWidth - SoccerRoleExecutor.CLEAR_CHANNEL_MARGIN + 0.05,
                "Clearance must target safe interior channel, got moveW=" + clear.moveW);

        // 3. HARD/LUNATIC/GODLIKE assigns 2nd defender to lane-cut while keeping strictly <= 1 primary presser!
        SoccerTacticalController tc = new SoccerTacticalController();
        List<AgentSnapshot> defScenario = Arrays.asList(
                new AgentSnapshot(oobCallingPlayer, SoccerFieldSpec.TEAM_RED, Role.FW, 2.0, -2.0, 0, 0, true),
                new AgentSnapshot(openInBoundsMaid, SoccerFieldSpec.TEAM_RED, Role.LMF, 7.0, 5.0, 0, 0, false),
                new AgentSnapshot(blueFw, SoccerFieldSpec.TEAM_BLUE, Role.FW, 4.0, -1.5, 0, 0, false),
                new AgentSnapshot(blueDf, SoccerFieldSpec.TEAM_BLUE, Role.DF, 8.0, 2.5, 0, 0, false),
                new AgentSnapshot(blueGk, SoccerFieldSpec.TEAM_BLUE, Role.GK, 20.5, 0.0, 0, 0, false)
        );
        BallSnapshot redPoss = new BallSnapshot(2.2, 0.19, -2.0, 0, 0, 0, oobCallingPlayer, SoccerFieldSpec.TEAM_RED);
        assertTrue(tc.updateIfDue(100L, true, field, redPoss, defScenario, 3));
        assertTrue(tc.orderFor(blueFw).primaryPresser);
        assertFalse(tc.orderFor(blueDf).primaryPresser, "Must keep strictly <= 1 primary presser");
        assertTrue(tc.orderFor(blueDf).secondDefenderLaneCut, "LUNATIC 2nd defender must actively lane-cut");

        // 4. GK_HOLD forces all outfield maids to vacate the box (anti-clump!) and GK throws cleanly in-bounds!
        List<AgentSnapshot> gkHoldAgents = Arrays.asList(
                new AgentSnapshot(redGk, SoccerFieldSpec.TEAM_RED, Role.GK, -20.5, 0.0, 0, 0, false),
                new AgentSnapshot(carrierMaid, SoccerFieldSpec.TEAM_RED, Role.DF, -19.0, 2.0, 0, 0, false),
                new AgentSnapshot(openInBoundsMaid, SoccerFieldSpec.TEAM_RED, Role.FW, -10.0, -6.0, 0, 0, false),
                new AgentSnapshot(blueFw, SoccerFieldSpec.TEAM_BLUE, Role.FW, -18.5, -1.0, 0, 0, false)
        );
        BallSnapshot gkHeldBall = new BallSnapshot(-20.2, 1.0, 0.0, 0, 0, 0, redGk, SoccerFieldSpec.TEAM_RED,
                true, SoccerFieldSpec.TEAM_RED);
        assertTrue(tc.updateIfDue(120L, true, field, gkHeldBall, gkHoldAgents, 3));
        TacticalOrder allyDfOrder = tc.orderFor(carrierMaid);
        TacticalOrder oppFwOrder = tc.orderFor(blueFw);
        assertTrue(allyDfOrder.vacateBoxForGk && oppFwOrder.vacateBoxForGk, "Outfield maids must vacate box on GK_HOLD");
        assertFalse(field.isInsideOwnPenaltyBox(allyDfOrder.anchorU, allyDfOrder.anchorW, SoccerFieldSpec.TEAM_RED),
                "Allied outfield maid must clear out of own box to receive GK outlet");
        assertFalse(field.isInsideOwnPenaltyBox(oppFwOrder.anchorU, oppFwOrder.anchorW, SoccerFieldSpec.TEAM_RED),
                "Opposing attacker must back out of penalty area during GK_HOLD");

        ExecutionOrder gkThrow = SoccerRoleExecutor.decide(gkHoldAgents.get(0), tc.orderFor(redGk), field, gkHeldBall,
                gkHoldAgents, null, null, 3, 0.82, 30, false, true);
        assertTrue(gkThrow.kickIntent == KickIntent.GK_THROW || gkThrow.kickIntent == KickIntent.GK_PUNT,
                "GK after hold observation must release via GK_THROW or GK_PUNT, got " + gkThrow.kickIntent);
        assertTrue(field.isStrictlyInBounds(gkThrow.passTargetU, gkThrow.passTargetW, SoccerRoleExecutor.PASS_IN_BOUNDS_MARGIN));

        // 5. Configured lineup role key mapping strictly honors GK/DF/FW/LDF/RDF/LMF/RMF/PEN_KICKER!
        assertEquals(Role.GK, Role.fromLineupKey("GK"));
        assertEquals(Role.DF, Role.fromLineupKey("DF"));
        assertEquals(Role.FW, Role.fromLineupKey("FW"));
        assertEquals(Role.LDF, Role.fromLineupKey("LDF"));
        assertEquals(Role.RDF, Role.fromLineupKey("RDF"));
        assertEquals(Role.LMF, Role.fromLineupKey("LMF"));
        assertEquals(Role.RMF, Role.fromLineupKey("RMF"));
        assertEquals(Role.FW, Role.fromLineupKey("PEN_KICKER"));
    }

    @Test
    void pendingPassDrivesReceiverInterceptionWhileOtherTeammatesYield() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault(); // 44x28
        SoccerTacticalController tc = new SoccerTacticalController();

        UUID passer = UUID.randomUUID();
        UUID receiver = UUID.randomUUID();
        UUID bystander = UUID.randomUUID();
        UUID redGk = UUID.randomUUID();
        UUID oppDf = UUID.randomUUID();

        List<AgentSnapshot> agents = Arrays.asList(
                new AgentSnapshot(passer, SoccerFieldSpec.TEAM_RED, Role.LMF, -2.0, -5.0, 0, 0, false),
                new AgentSnapshot(receiver, SoccerFieldSpec.TEAM_RED, Role.RMF, 6.0, 5.0, 0, 0, false),
                new AgentSnapshot(bystander, SoccerFieldSpec.TEAM_RED, Role.DF, 5.5, 4.5, 0, 0, false),
                new AgentSnapshot(redGk, SoccerFieldSpec.TEAM_RED, Role.GK, -20.5, 0.0, 0, 0, false),
                new AgentSnapshot(oppDf, SoccerFieldSpec.TEAM_BLUE, Role.DF, 12.0, 0.0, 0, 0, false)
        );
        BallSnapshot loosePassBall = new BallSnapshot(3.0, 0.19, 1.0, 11.0, 0.0, 6.0, null, 0);

        tc.registerPendingPass(passer, receiver, SoccerFieldSpec.TEAM_RED, 8.5, 5.5, 100L, 40);
        assertTrue(tc.updateIfDue(101L, false, field, loosePassBall, agents));

        TacticalOrder recvOrder = tc.orderFor(receiver);
        TacticalOrder byOrder = tc.orderFor(bystander);
        assertNotNull(recvOrder);
        assertNotNull(byOrder);
        assertTrue(recvOrder.isPendingPassReceiver, "Designated receiver must be marked as PendingPass receiver");
        assertFalse(recvOrder.yieldToPendingPass);
        assertFalse(byOrder.isPendingPassReceiver);
        assertTrue(byOrder.yieldToPendingPass, "Non-designated teammate must yield to PendingPass");
        assertTrue(tc.shouldYieldBallAcquisition(bystander, SoccerFieldSpec.TEAM_RED, 102L),
                "Non-designated teammate must not intercept/steal teammate pass");
        assertFalse(tc.shouldYieldBallAcquisition(receiver, SoccerFieldSpec.TEAM_RED, 102L));

        ExecutionOrder recvEx = SoccerRoleExecutor.decide(agents.get(1), recvOrder, field, loosePassBall, agents,
                null, null, 1, 0.6, 0, false, true);
        assertTrue(Math.hypot(recvEx.moveU - 8.5, recvEx.moveW - 5.5) < 0.5,
                "Receiver maid must sprint to intercept predicted pass target");
        assertTrue(recvEx.maxSpeedMs <= SoccerRoleExecutor.maxSprintSpeedMs(1) + 1.0e-6);

        ExecutionOrder byEx = SoccerRoleExecutor.decide(agents.get(2), byOrder, field, loosePassBall, agents,
                null, null, 1, 0.6, 0, false, true);
        assertFalse(byEx.attemptSteal);
        assertTrue(Math.hypot(byEx.moveU - 8.5, byEx.moveW - 5.5) >= SoccerTacticalController.MIN_TEAMMATE_SPACING - 0.5,
                "Yielding teammate must stay cleanly clear of pass target");

        // Reception completes and clears PendingPass cleanly.
        tc.onPossessionChanged(receiver, SoccerFieldSpec.TEAM_RED, 112L);
        assertNull(tc.activePendingPass(SoccerFieldSpec.TEAM_RED, 113L));
    }

    @Test
    void groundPassOrdersReachTheReceiverUnderMatchPhysics() {
        SoccerFieldSpec field = SoccerFieldSpec.standard5v5(0, 64, 0, true);
        for (double[] offset : new double[][] {{15, 0}, {20, 0}, {20.9, 0}, {24, 0}, {0, 14}, {12, -10}}) {
            AgentSnapshot fw = new AgentSnapshot(UUID.randomUUID(), SoccerFieldSpec.TEAM_RED, Role.FW,
                    -16.0, 0.0, 0, 0, false);
            AgentSnapshot mate = new AgentSnapshot(UUID.randomUUID(), fw.team, Role.LMF,
                    fw.u + offset[0], fw.w + offset[1], 0, 0, true);
            BallSnapshot held = new BallSnapshot(fw.u, field.ballRadius, fw.w, 0, 0, 0, fw.id, fw.team);
            ExecutionOrder order = SoccerRoleExecutor.decide(fw, null, field, held, Arrays.asList(fw, mate),
                    mate.id, null, 4, 0.9, 60, false, true);
            assertEquals(mate.id, order.passTargetId);
            SoccerTrajectoryGuard.Scratch kick = new SoccerTrajectoryGuard.Scratch();
            assertTrue(SoccerRoleExecutor.computeValidatedMaidKick(field, fw, order, held.u, held.y, held.w,
                    4, 0.0, kick));
            SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
            ball.setPosition(held.u, held.y, held.w);
            ball.setVelocity(kick.outVu, kick.outVy, kick.outVw);
            ball.setSpin(kick.outWu, kick.outWy, kick.outWw);
            SoccerPhysics.Scratch physics = new SoccerPhysics.Scratch();
            List<SoccerPhysics.Event> events = new java.util.ArrayList<SoccerPhysics.Event>();
            double closest = Double.MAX_VALUE;
            double dist = Math.hypot(order.passTargetU - fw.u, order.passTargetW - fw.w);
            double eta = SoccerRoleExecutor.estimatePassTravelTimeSec(dist, order.kickCharge,
                    order.kickIntent == KickIntent.THROUGH_PASS ? 3.8 : 2.5);
            int pendingTicks = Math.max(16, Math.min(60, (int) Math.ceil(eta * 20.0) + 14));
            for (int tick = 0; tick < pendingTicks; tick++) {
                SoccerPhysics.stepTick(ball, field, true, true, events, physics);
                assertEquals(SoccerFieldSpec.OutOfBoundsKind.NONE, field.checkOutOfBounds(ball.u, ball.y, ball.w, ball.inNet));
                if (ball.y <= SoccerPossessionState.ACQUIRE_HEIGHT) {
                    closest = Math.min(closest, Math.hypot(ball.u - mate.u, ball.w - mate.w));
                }
            }
            assertTrue(closest <= SoccerPossessionState.ACQUIRE_RADIUS,
                    "Unopposed pass to " + Arrays.toString(offset) + " missed by " + closest);
        }
    }

    @Test
    void unreachablePassRequestsAndOneTwosYieldToAnOpenTeammate() {
        SoccerFieldSpec field = SoccerFieldSpec.standard5v5(0, 64, 0, true);
        AgentSnapshot fw = new AgentSnapshot(UUID.randomUUID(), SoccerFieldSpec.TEAM_BLUE, Role.FW, 16, 0, 0, 0, false);
        AgentSnapshot far = new AgentSnapshot(UUID.randomUUID(), fw.team, Role.FW, -14, 0, 0, 0, true);
        AgentSnapshot near = new AgentSnapshot(UUID.randomUUID(), fw.team, Role.LMF, 5, 4, 0, 0, false);
        BallSnapshot held = new BallSnapshot(fw.u, field.ballRadius, fw.w, 0, 0, 0, fw.id, fw.team);
        for (int tier = 0; tier <= 4; tier++) {
            for (int mode = 0; mode < 3; mode++) {
                ExecutionOrder order = SoccerRoleExecutor.decide(fw, null, field, held, Arrays.asList(fw, far, near),
                        mode == 1 ? far.id : null, mode == 2 ? far : null, tier,
                        SoccerRoleExecutor.skillForDifficulty(tier), 60, false, true);
                assertEquals(near.id, order.passTargetId);
            }
        }
    }

    @Test
    void keeperCanPuntBeyondFootPassRangeOnlyWhileHoldingTheBall() {
        SoccerFieldSpec field = SoccerFieldSpec.standard5v5(0, 64, 0, true);
        AgentSnapshot keeper = new AgentSnapshot(UUID.randomUUID(), SoccerFieldSpec.TEAM_RED, Role.GK,
                -30, 0, 0, 0, false);
        AgentSnapshot far = new AgentSnapshot(UUID.randomUUID(), keeper.team, Role.FW, 0, 0, 0, 0, false);
        AgentSnapshot near = new AgentSnapshot(UUID.randomUUID(), keeper.team, Role.DF, -22, 4, 0, 0, false);
        for (boolean inHands : new boolean[]{false, true}) {
            BallSnapshot ball = new BallSnapshot(keeper.u, inHands ? 1.0 : field.ballRadius, keeper.w,
                    0, 0, 0, keeper.id, keeper.team, inHands, inHands ? keeper.team : SoccerFieldSpec.TEAM_NONE);
            ExecutionOrder order = SoccerRoleExecutor.decide(keeper, null, field, ball, Arrays.asList(keeper, far, near),
                    far.id, null, 3, 0.82, 60, false, true);
            assertEquals(inHands ? far.id : near.id, order.passTargetId);
            assertEquals(inHands, order.kickIntent == KickIntent.GK_PUNT);
        }
    }

    @Test
    void maidToMaidPassingAntiSoloDribbleDynamicTrianglesAndPhysicsPassChargeWork() {
        SoccerFieldSpec field = SoccerFieldSpec.standard5v5(0, 64, 0, true); // 64x40
        assertTrue(SoccerTacticalController.MIN_TEAMMATE_SPACING >= 6.0);

        // Physics-calibrated pass charge scales monotonically with distance and stays valid.
        float shortCh = SoccerRoleExecutor.computePassCharge(6.0, 2.5);
        float midCh = SoccerRoleExecutor.computePassCharge(14.0, 2.5);
        float longCh = SoccerRoleExecutor.computePassCharge(24.0, 2.5);
        assertTrue(shortCh >= 0.08F && shortCh < midCh && midCh < longCh && longCh <= 0.98F,
                "Calibrated pass charge must scale smoothly with distance: " + shortCh + ", " + midCh + ", " + longCh);

        UUID carrierMaid = UUID.randomUUID();
        UUID supportMaid = UUID.randomUUID();
        UUID backMaid = UUID.randomUUID();
        UUID oppBlocker = UUID.randomUUID();

        // 1. Maid-to-maid forward pass when another maid is open ahead with clear lane!
        AgentSnapshot carrier = new AgentSnapshot(carrierMaid, SoccerFieldSpec.TEAM_RED, Role.LMF, 0.0, -6.0, 3.0, 0.0, false);
        AgentSnapshot forwardMate = new AgentSnapshot(supportMaid, SoccerFieldSpec.TEAM_RED, Role.RMF, 10.0, 4.0, 3.5, 0.0, false);
        AgentSnapshot pivotMate = new AgentSnapshot(backMaid, SoccerFieldSpec.TEAM_RED, Role.DF, -9.0, -2.0, 0.0, 0.0, false);
        AgentSnapshot oppFar = new AgentSnapshot(oppBlocker, SoccerFieldSpec.TEAM_BLUE, Role.DF, 5.0, -8.5, 0.0, 0.0, false);
        List<AgentSnapshot> agents = Arrays.asList(carrier, forwardMate, pivotMate, oppFar);
        BallSnapshot held = new BallSnapshot(0.5, 0.19, -6.0, 0, 0, 0, carrierMaid, SoccerFieldSpec.TEAM_RED);

        SoccerTacticalController tc = new SoccerTacticalController();
        assertTrue(tc.updateIfDue(50L, true, field, held, agents));
        TacticalOrder supOrder = tc.orderFor(supportMaid);
        assertNotNull(supOrder);
        assertTrue(Math.hypot(supOrder.anchorU - carrier.u, supOrder.anchorW - carrier.w)
                >= SoccerTacticalController.MIN_TEAMMATE_SPACING - 0.1,
                "Dynamic attacking triangle support must keep >= 6.0 block spacing from carrier");

        // After settling, carrier maid links up with open maid teammate (maid <-> maid)!
        ExecutionOrder m2m = SoccerRoleExecutor.decide(carrier, tc.orderFor(carrierMaid), field, held, agents,
                null, null, 2, 0.70, SoccerRoleExecutor.MAX_SOLO_CARRY_TICKS, false, true);
        assertTrue(m2m.kickIntent == KickIntent.PASS || m2m.kickIntent == KickIntent.THROUGH_PASS,
                "Maid carrying >=2.4s must pass to open maid teammate, got " + m2m.kickIntent);
        assertEquals(supportMaid, m2m.passTargetId);
        assertTrue(m2m.maxSpeedMs <= SoccerRoleExecutor.maxSprintSpeedMs(2) + 1.0e-6);

        // 2. When forward option is tightly blocked by an opponent in front, forced carry timeout recycles safely via back-pass!
        AgentSnapshot oppInFront = new AgentSnapshot(oppBlocker, SoccerFieldSpec.TEAM_BLUE, Role.DF, 2.8, -5.8, 0.0, 0.0, false);
        AgentSnapshot blockedForward = new AgentSnapshot(supportMaid, SoccerFieldSpec.TEAM_RED, Role.RMF, 9.0, -5.5, 0.0, 0.0, false);
        List<AgentSnapshot> blockedAgents = Arrays.asList(carrier, blockedForward, pivotMate, oppInFront);
        ExecutionOrder recycle = SoccerRoleExecutor.decide(carrier, tc.orderFor(carrierMaid), field, held, blockedAgents,
                null, null, 2, 0.70, SoccerRoleExecutor.MAX_SOLO_CARRY_TICKS, false, true);
        assertEquals(KickIntent.PASS, recycle.kickIntent, "Blocked carrier must recycle safely to open back-pass teammate");
        assertEquals(backMaid, recycle.passTargetId);

        // 3. Give-and-go runner registration drives forward sprint anchor.
        tc.registerGiveAndGo(carrierMaid, SoccerFieldSpec.TEAM_RED, 60L);
        assertTrue(tc.isGiveAndGoRunner(carrierMaid, SoccerFieldSpec.TEAM_RED, 75L));
        assertFalse(tc.isGiveAndGoRunner(carrierMaid, SoccerFieldSpec.TEAM_RED,
                60L + SoccerTacticalController.GIVE_AND_GO_DURATION_TICKS + 2L));
    }

    @Test
    void manualLineupRolesStrictlyEnforcedForPlayersAndMaidsWithoutDuplicateGkOrKickoffOverride() {
        UUID human = UUID.randomUUID();
        UUID maid1 = UUID.randomUUID();
        UUID maid2 = UUID.randomUUID();
        UUID maid3 = UUID.randomUUID();
        UUID maid4 = UUID.randomUUID();
        UUID offlineGhost = UUID.randomUUID();
        java.util.Set<UUID> players = new java.util.HashSet<UUID>(Arrays.asList(human));

        // 1. 3v3: Human manually assigned GK -> human gets GK, ZERO maids steal GK, FW maid takes kickoff!
        java.util.Map<String, UUID> cfgRedGk = new java.util.LinkedHashMap<String, UUID>();
        cfgRedGk.put("GK", human);
        cfgRedGk.put("DF", maid1);
        cfgRedGk.put("FW", maid2);
        java.util.Map<UUID, Role> roles3 = SoccerTacticalController.resolveTeamRoles(
                Arrays.asList(human, maid1, maid2), players, cfgRedGk, false, false);
        assertEquals(Role.GK, roles3.get(human), "Human manually configured as GK must receive Role.GK");
        assertEquals(Role.DF, roles3.get(maid1));
        assertEquals(Role.FW, roles3.get(maid2));
        assertFalse(roles3.get(maid1).isGoalkeeper(), "No maid may duplicate human GK");
        assertFalse(roles3.get(maid2).isGoalkeeper(), "No maid may duplicate human GK");
        // Kickoff taker priority: FW maid beats GK human so GK human teleports strictly to goal line!
        assertTrue(SoccerTacticalController.kickoffTakerPriority(Role.FW, false)
                < SoccerTacticalController.kickoffTakerPriority(Role.GK, true));
        assertTrue(SoccerTacticalController.kickoffTakerPriority(Role.FW, false)
                < SoccerTacticalController.kickoffTakerPriority(Role.DF, true));

        // 2. 3v3 partial manual config (only human=GK configured, maids=Auto) -> maids auto-fill FW & DF, NEVER GK!
        java.util.Map<String, UUID> cfgOnlyHumanGk = new java.util.LinkedHashMap<String, UUID>();
        cfgOnlyHumanGk.put("GK", human);
        java.util.Map<UUID, Role> rolesPartial = SoccerTacticalController.resolveTeamRoles(
                Arrays.asList(human, maid1, maid2), players, cfgOnlyHumanGk, false, false);
        assertEquals(Role.GK, rolesPartial.get(human));
        assertFalse(rolesPartial.get(maid1).isGoalkeeper());
        assertFalse(rolesPartial.get(maid2).isGoalkeeper());

        // 3. 5v5 partial roster (3 live members) with human=LDF + ghost offline GK -> ghost ignored, 1 live maid gets GK!
        java.util.Map<String, UUID> cfg5Partial = new java.util.LinkedHashMap<String, UUID>();
        cfg5Partial.put("LDF", human);
        cfg5Partial.put("GK", offlineGhost);
        java.util.Map<UUID, Role> roles5p = SoccerTacticalController.resolveTeamRoles(
                Arrays.asList(human, maid1, maid2), players, cfg5Partial, true, false);
        assertEquals(Role.LDF, roles5p.get(human));
        assertTrue(roles5p.get(maid1).isGoalkeeper() || roles5p.get(maid2).isGoalkeeper(),
                "Offline ghost GK must not prevent a live maid from filling GK");
        assertNotEquals(Role.LDF, roles5p.get(maid1));
        assertNotEquals(Role.LDF, roles5p.get(maid2));

        // 4. Full 5v5 custom assignment: all 5 slots honored 100% verbatim across tactical ticks!
        java.util.Map<String, UUID> cfg5Full = new java.util.LinkedHashMap<String, UUID>();
        cfg5Full.put("GK", human);
        cfg5Full.put("LDF", maid1);
        cfg5Full.put("RDF", maid2);
        cfg5Full.put("LMF", maid3);
        cfg5Full.put("RMF", maid4);
        java.util.Map<UUID, Role> roles5 = SoccerTacticalController.resolveTeamRoles(
                Arrays.asList(human, maid1, maid2, maid3, maid4), players, cfg5Full, true, false);
        assertEquals(Role.GK, roles5.get(human));
        assertEquals(Role.LDF, roles5.get(maid1));
        assertEquals(Role.RDF, roles5.get(maid2));
        assertEquals(Role.LMF, roles5.get(maid3));
        assertEquals(Role.RMF, roles5.get(maid4));

        // Tactical ticks MUST NEVER overwrite any configured role!
        SoccerFieldSpec field5 = SoccerFieldSpec.standard5v5(0, 64, 0, true);
        SoccerTacticalController tc = new SoccerTacticalController();
        List<AgentSnapshot> snaps = Arrays.asList(
                new AgentSnapshot(human, SoccerFieldSpec.TEAM_RED, roles5.get(human), -30.5, 0.0, 0, 0, true),
                new AgentSnapshot(maid1, SoccerFieldSpec.TEAM_RED, roles5.get(maid1), -15.0, -7.0, 0, 0, false),
                new AgentSnapshot(maid2, SoccerFieldSpec.TEAM_RED, roles5.get(maid2), -15.0, 7.0, 0, 0, false),
                new AgentSnapshot(maid3, SoccerFieldSpec.TEAM_RED, roles5.get(maid3), 2.0, -8.0, 0, 0, false),
                new AgentSnapshot(maid4, SoccerFieldSpec.TEAM_RED, roles5.get(maid4), 2.0, 8.0, 0, 0, false)
        );
        BallSnapshot ball = new BallSnapshot(0.0, 0.19, 0.0, 0, 0, 0, maid3, SoccerFieldSpec.TEAM_RED);
        for (int t = 0; t < 50; t += 5) {
            tc.updateIfDue(t, true, field5, ball, snaps, 4);
            assertEquals(Role.GK, tc.orderFor(human).role);
            assertEquals(Role.LDF, tc.orderFor(maid1).role);
            assertEquals(Role.RDF, tc.orderFor(maid2).role);
            assertEquals(Role.LMF, tc.orderFor(maid3).role);
            assertEquals(Role.RMF, tc.orderFor(maid4).role);
        }
    }

    @Test
    void allMaidKicksAndSidelineTouchesPassRealPhysicsZeroOobStressTest() {
        SoccerFieldSpec[] fields = new SoccerFieldSpec[] {
                SoccerFieldSpec.standard(0.0, 64.0, 0.0, true),    // 3v3 44x28
                SoccerFieldSpec.standard5v5(0.0, 64.0, 0.0, true)  // 5v5 64x40
        };
        io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard.Scratch gScratch =
                new io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard.Scratch();
        io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics.Scratch pScratch =
                new io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics.Scratch();
        java.util.List<io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics.Event> evs =
                new java.util.ArrayList<io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics.Event>(4);

        int nonShotCases = 0;
        int nonShotOob = 0;

        // 1. Stress test PASS, THROUGH_PASS, CLEAR, GK_THROW, GK_PUNT across sidelines (0.8..2.5m), corners, midfield & box!
        for (SoccerFieldSpec field : fields) {
            double[] edgeMargins = new double[] { 0.9, 1.5, 2.3 };
            for (int diff = 0; diff <= 4; diff++) {
                // a) Sideline & corner passes / clears / crosses
                for (double em : edgeMargins) {
                    double[][] spots = new double[][] {
                            { 0.0, field.halfWidth - em },
                            { 0.0, -(field.halfWidth - em) },
                            { field.halfLength - em, field.halfWidth - em },
                            { -(field.halfLength - em), -(field.halfWidth - em) },
                            { field.halfLength * 0.45, field.halfWidth - em },
                            { -field.halfLength * 0.45, -(field.halfWidth - em) }
                    };
                    for (double[] sp : spots) {
                        UUID selfId = UUID.randomUUID();
                        AgentSnapshot self = new AgentSnapshot(selfId, SoccerFieldSpec.TEAM_RED, Role.FW,
                                sp[0], sp[1], 0, 0, false);
                        // Deliberately adversarial outward-aimed PASS, CLEAR, and high-power cross!
                        ExecutionOrder[] orders = new ExecutionOrder[] {
                                new ExecutionOrder(sp[0], sp[1], 1.2, false, false,
                                        KickIntent.PASS, 5.0, sp[1] >= 0 ? 12.0 : -12.0, 0.92F, -4.0, false, false),
                                new ExecutionOrder(sp[0], sp[1], 1.2, false, false,
                                        KickIntent.THROUGH_PASS, 18.0, sp[1] >= 0 ? 10.0 : -10.0, 0.96F, -2.0, false, false),
                                new ExecutionOrder(sp[0], sp[1], 1.2, false, false,
                                        KickIntent.CLEAR, 22.0, sp[1] >= 0 ? 14.0 : -14.0, 0.85F, -8.0, false, false)
                        };
                        for (ExecutionOrder ord : orders) {
                            assertTrue(SoccerRoleExecutor.computeValidatedMaidKick(
                                    field, self, ord, sp[0], field.ballRadius, sp[1], diff, 0.0, gScratch));
                            nonShotCases++;
                            if (simulateRealPhysicsOob(field, sp[0], field.ballRadius, sp[1],
                                    gScratch.outVu, gScratch.outVy, gScratch.outVw,
                                    gScratch.outWu, gScratch.outWy, gScratch.outWw, pScratch, evs)) {
                                nonShotOob++;
                            }
                        }
                    }
                }

                // b) GK_THROW & GK_PUNT from own box (including aggressive wide/long punts!)
                UUID gkId = UUID.randomUUID();
                double gkU = -field.halfLength + 1.8;
                AgentSnapshot gk = new AgentSnapshot(gkId, SoccerFieldSpec.TEAM_RED, Role.GK, gkU, 0.0, 0, 0, false);
                ExecutionOrder[] gkOrders = new ExecutionOrder[] {
                        new ExecutionOrder(gkU, 0.0, 1.0, false, false,
                                KickIntent.GK_THROW, 18.0, field.halfWidth + 4.0, 0.95F, -6.0, false, false),
                        new ExecutionOrder(gkU, 0.0, 1.0, false, false,
                                KickIntent.GK_PUNT, field.length + 10.0, field.halfWidth * 0.9, 1.00F, -14.0, false, false),
                        new ExecutionOrder(gkU, 0.0, 1.0, false, false,
                                KickIntent.GK_PUNT, field.length + 12.0, -field.halfWidth * 0.9, 0.92F, -12.0, false, false)
                };
                for (ExecutionOrder gkOrd : gkOrders) {
                    assertTrue(SoccerRoleExecutor.computeValidatedMaidKick(
                            field, gk, gkOrd, gkU + 0.45, 1.0, 0.0, diff, 0.0, gScratch));
                    nonShotCases++;
                    if (simulateRealPhysicsOob(field, gkU + 0.92, 1.0, 0.0,
                            gScratch.outVu, gScratch.outVy, gScratch.outVw,
                            gScratch.outWu, gScratch.outWy, gScratch.outWw, pScratch, evs)) {
                        nonShotOob++;
                    }
                }

                // c) Near-boundary dribble pushes (NORMAL / SPRINT_KNOCK), receptions & tackles (< 3.2m from line!)
                double[][] touchCases = new double[][] {
                        { 2.0, field.halfWidth - 0.9, 4.0, 12.5 },
                        { -4.0, -(field.halfWidth - 1.1), 3.0, -14.0 },
                        { field.halfLength - 1.2, field.halfGoalWidth + 3.0, 13.0, 5.0 },
                        { -(field.halfLength - 1.0), 4.0, -11.0, 6.0 },
                        { 6.0, field.halfWidth - 2.2, 6.0, 10.0 }
                };
                for (double[] tcCase : touchCases) {
                    io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard.guardBoundaryTouchVelocity(
                            field, SoccerFieldSpec.TEAM_RED,
                            tcCase[0], field.ballRadius, tcCase[1],
                            tcCase[2], 0.35, tcCase[3], 0.0, 0.0, 0.0, gScratch);
                    // Must strictly remove outward normal component!
                    if (tcCase[1] > field.halfWidth - 3.2) {
                        assertTrue(gScratch.outVw <= 0.0, "Near +W sideline must NEVER impart outward +vw");
                    }
                    if (tcCase[1] < -(field.halfWidth - 3.2)) {
                        assertTrue(gScratch.outVw >= 0.0, "Near -W sideline must NEVER impart outward -vw");
                    }
                    nonShotCases++;
                    if (simulateRealPhysicsOob(field, tcCase[0], field.ballRadius, tcCase[1],
                            gScratch.outVu, gScratch.outVy, gScratch.outVw,
                            gScratch.outWu, gScratch.outWy, gScratch.outWw, pScratch, evs)) {
                        nonShotOob++;
                    }
                }
            }
        }
        assertTrue(nonShotCases >= 200, "Must execute broad stress matrix, ran " + nonShotCases);
        assertEquals(0, nonShotOob, "Non-shot maid kicks & boundary touches MUST have 0% unintended OOB rate");

        // 2. Shot accuracy comparison: GODLIKE hits goal frame dramatically more than EASY with zero wild multi-meter misses!
        SoccerFieldSpec f5 = fields[1];
        int easyOnFrame = 0;
        int godlikeOnFrame = 0;
        int godlikeWildMisses = 0;
        int shotTrials = 40;
        double[] noises = new double[] { -1.0, -0.85, -0.65, -0.45, -0.25, 0.25, 0.45, 0.65, 0.85, 1.0 };
        double[][] shotPos = new double[][] {
                { f5.halfLength - 14.0, 0.0 },
                { f5.halfLength - 12.0, 4.5 },
                { f5.halfLength - 16.0, -5.0 },
                { f5.halfLength - 9.0, 2.5 }
        };
        for (double[] sp : shotPos) {
            for (double noise : noises) {
                UUID fwId = UUID.randomUUID();
                AgentSnapshot fw = new AgentSnapshot(fwId, SoccerFieldSpec.TEAM_RED, Role.FW, sp[0], sp[1], 0, 0, false);
                double cornerW = sp[1] >= 0.0 ? -f5.halfGoalWidth * 0.80 : f5.halfGoalWidth * 0.80;
                ExecutionOrder shotOrd = new ExecutionOrder(f5.halfLength, cornerW, 1.2, false, false,
                        KickIntent.SHOOT, f5.halfLength - sp[0], cornerW - sp[1], 0.88F, -6.5, false, false);

                // EASY
                SoccerRoleExecutor.computeValidatedMaidKick(f5, fw, shotOrd, sp[0], f5.ballRadius, sp[1], 0, noise, gScratch);
                io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard.simulateForward(
                        f5, sp[0], f5.ballRadius, sp[1],
                        gScratch.outVu, gScratch.outVy, gScratch.outVw,
                        gScratch.outWu, gScratch.outWy, gScratch.outWw,
                        SoccerFieldSpec.TEAM_RED, 0.2, 64, gScratch);
                if (gScratch.reachedGoalLine && Math.abs(gScratch.goalLineW) <= f5.halfGoalWidth
                        && gScratch.goalLineY <= f5.goalHeight) {
                    easyOnFrame++;
                }

                // GODLIKE
                SoccerRoleExecutor.computeValidatedMaidKick(f5, fw, shotOrd, sp[0], f5.ballRadius, sp[1], 4, noise, gScratch);
                io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard.simulateForward(
                        f5, sp[0], f5.ballRadius, sp[1],
                        gScratch.outVu, gScratch.outVy, gScratch.outVw,
                        gScratch.outWu, gScratch.outWy, gScratch.outWw,
                        SoccerFieldSpec.TEAM_RED, 0.2, 64, gScratch);
                if (gScratch.reachedGoalLine && Math.abs(gScratch.goalLineW) <= f5.halfGoalWidth
                        && gScratch.goalLineY <= f5.goalHeight) {
                    godlikeOnFrame++;
                }
                if (!gScratch.reachedGoalLine || Math.abs(gScratch.goalLineW) > f5.halfGoalWidth + 0.5
                        || gScratch.goalLineY > f5.goalHeight + 0.3) {
                    godlikeWildMisses++;
                }
            }
        }
        assertEquals(shotTrials, godlikeOnFrame, "GODLIKE validated shots must stay cleanly on goal frame");
        assertEquals(0, godlikeWildMisses, "GODLIKE must NEVER blast absurd multi-meter wild misses");
        assertTrue(godlikeOnFrame > easyOnFrame,
                "GODLIKE on-frame ratio (" + godlikeOnFrame + ") must significantly exceed EASY (" + easyOnFrame + ")");
    }

    private static boolean simulateRealPhysicsOob(SoccerFieldSpec field,
                                                  double u0, double y0, double w0,
                                                  double vu, double vy, double vw,
                                                  double wu, double wy, double ww,
                                                  io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics.Scratch pScratch,
                                                  java.util.List<io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics.Event> evs) {
        io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics.BallState ball =
                new io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics.BallState();
        ball.setPosition(u0, y0, w0);
        ball.setVelocity(vu, vy, vw);
        ball.setSpin(wu, wy, ww);
        ball.onGround = (y0 <= field.ballRadius + 1.0e-3 && vy <= 0.05);
        for (int t = 0; t < 75; t++) {
            io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics.stepTick(ball, field, true, true, evs, pScratch);
            if (ball.scoringTeam != SoccerFieldSpec.TEAM_NONE) {
                return false;
            }
            if (field.checkOutOfBounds(ball.u, ball.y, ball.w, ball.inNet) != SoccerFieldSpec.OutOfBoundsKind.NONE) {
                return true;
            }
            if (ball.onGround && ball.horizontalSpeed() < 0.08) {
                break;
            }
        }
        return field.checkOutOfBounds(ball.u, ball.y, ball.w, ball.inNet) != SoccerFieldSpec.OutOfBoundsKind.NONE;
    }

    @Test
    void bothTeamsPreferForwardMaidOrPlayerOverOpenPivotAndRejectOpponentCalls() {
        SoccerFieldSpec field = SoccerFieldSpec.standard5v5(0, 64, 0, false);
        for (int sign : new int[]{1, -1}) {
            int team = sign > 0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
            for (boolean player : new boolean[]{false, true}) {
                for (double u : new double[]{-13, 0, 16}) {
                    AgentSnapshot self = new AgentSnapshot(UUID.randomUUID(), team, Role.DF, u * sign, 3, 0, 0, false);
                    AgentSnapshot mate = new AgentSnapshot(UUID.randomUUID(), team, Role.LMF, (u + 3) * sign, 6, 0, 0, player);
                    AgentSnapshot pivot = new AgentSnapshot(UUID.randomUUID(), team, Role.RDF, (u - 8) * sign, -5, 0, 0, !player);
                    AgentSnapshot opp = new AgentSnapshot(UUID.randomUUID(), -team, Role.FW, (u + 5) * sign, 6, 0, 0, true);
                    BallSnapshot ball = new BallSnapshot(self.u, field.ballRadius, self.w, 0, 0, 0, self.id, team);
                    ExecutionOrder ex = SoccerRoleExecutor.decide(self, null, field, ball,
                            Arrays.asList(self, mate, pivot, opp), opp.id, opp, 2, 0.72, 60, false, true);
                    assertEquals(mate.id, ex.passTargetId, "Forward receiver at " + u + ", player " + player);
                    assertTrue(ex.aimU * sign > 0);
                    ExecutionOrder solo = SoccerRoleExecutor.decide(self, null, field, ball,
                            Arrays.asList(self, pivot), null, null, 2, 0.72, 60, false, true);
                    assertNull(solo.passTargetId, "No unpressured recycling after a timer expires");
                    assertTrue(solo.aimU * sign >= 0);
                }
            }
        }
    }

    @Test
    void directRequestsAndVelocityLeadCannotAimAtOwnGoal() {
        SoccerFieldSpec f = SoccerFieldSpec.localDefault();
        for (int sign : new int[]{1, -1}) {
            int team = sign > 0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
            AgentSnapshot self = new AgentSnapshot(UUID.randomUUID(), team, Role.FW, -6 * sign, 0, 0, 0, false);
            AgentSnapshot pivot = new AgentSnapshot(UUID.randomUUID(), team, Role.DF, -13 * sign, 0, 0, 0, true);
            AgentSnapshot retreating = new AgentSnapshot(UUID.randomUUID(), team, Role.RMF, -5 * sign, 5, -7 * sign, 0, true);
            AgentSnapshot press = new AgentSnapshot(UUID.randomUUID(), -team, Role.DF, -3 * sign, 0, 0, 0, false);
            BallSnapshot ball = new BallSnapshot(self.u, f.ballRadius, 0, 0, 0, 0, self.id, team);
            for (AgentSnapshot target : Arrays.asList(pivot, retreating)) {
                for (boolean oneTwo : new boolean[]{false, true}) {
                    ExecutionOrder ex = SoccerRoleExecutor.decide(self, null, f, ball, Arrays.asList(self, target, press),
                            oneTwo ? null : target.id, oneTwo ? target : null, 3, 0.82, 52, false, true);
                    assertTrue(sign * ex.aimU >= 0, "Unsafe direct pass or backwards lead");
                }
            }
        }
    }

    @Test
    void bothTeamsKeepForwardKicksAndTouchesMovingUpfieldAtTheBoundary() {
        SoccerTrajectoryGuard.Scratch sc = new SoccerTrajectoryGuard.Scratch();
        for (SoccerFieldSpec.Preset preset : SoccerFieldSpec.Preset.values()) {
            SoccerFieldSpec f = SoccerFieldSpec.forPreset(preset, 0, 64, 0, true);
            for (int sign : new int[]{1, -1}) {
                int team = sign > 0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
                for (double depth : new double[]{0, f.halfLength * 0.6, f.halfLength - 2, f.halfLength - 0.6}) {
                    for (int wing : new int[]{-1, 1}) {
                        double u = sign * depth;
                        double w = wing * (f.halfWidth - 0.6);
                        for (boolean touch : new boolean[]{false, true}) {
                            if (touch) {
                                SoccerTrajectoryGuard.guardBoundaryTouchVelocity(f, team, u, f.ballRadius, w,
                                        sign * 7, 0, wing * 4, 0, 0, 0, sc);
                            } else {
                                SoccerTrajectoryGuard.validateInBoundsKick(f, u, f.ballRadius, w,
                                        sign * 20, 2, wing * 12, 0, 0, 0, 1.4, sc);
                            }
                            assertTrue(sc.outVu * sign >= 0, "Reversed near " + u + ", " + w);
                            assertTrue(sc.outVw * wing < 0);
                            assertFalse(simulateRealPhysicsOob(f, u, f.ballRadius, w, sc.outVu, sc.outVy,
                                    sc.outVw, sc.outWu, sc.outWy, sc.outWw, new SoccerPhysics.Scratch(),
                                    new java.util.ArrayList<SoccerPhysics.Event>()));
                        }
                    }
                }
            }
        }
    }

    @Test
    void frontalPressureForcesAShieldedSideTurnOrSafeEarlyPass() {
        SoccerFieldSpec f = SoccerFieldSpec.localDefault();
        for (int sign : new int[]{-1, 1}) {
            int team = sign > 0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
            for (Role role : new Role[]{Role.DF, Role.FW}) {
                AgentSnapshot self = new AgentSnapshot(UUID.randomUUID(), team, role, -9 * sign, 0, 6 * sign, 0, false);
                AgentSnapshot marker = new AgentSnapshot(UUID.randomUUID(), -team, Role.DF, -5.1 * sign, 0, 0, 0, false);
                AgentSnapshot mate = new AgentSnapshot(UUID.randomUUID(), team, Role.FW, -4 * sign, 7, 0, 0, true);
                BallSnapshot held = new BallSnapshot(self.u, f.ballRadius, 0, 6 * sign, 0, 0, self.id, team);
                for (int age : new int[]{1, 30}) {
                    ExecutionOrder cut = SoccerRoleExecutor.decide(self, null, f, held, Arrays.asList(self, marker),
                            null, null, 1, 0.6, age, false, true);
                    assertEquals(KickIntent.NONE, cut.kickIntent);
                    assertTrue(cut.shield && !cut.sprint && Math.abs(cut.aimW) > Math.abs(cut.aimU));
                    assertTrue(sign * (cut.moveU - self.u) >= 0);
                }
                ExecutionOrder pass = SoccerRoleExecutor.decide(self, null, f, held, Arrays.asList(self, marker, mate),
                        null, null, 1, 0.6, 3, false, true);
                assertEquals(mate.id, pass.passTargetId);
            }
        }
    }

    @Test
    void tackleWindupRequiresActualCloseContactAndKeeperCannotCollectPowerShots() {
        SoccerFieldSpec f = SoccerFieldSpec.localDefault();
        AgentSnapshot df = new AgentSnapshot(UUID.randomUUID(), SoccerFieldSpec.TEAM_BLUE, Role.DF, 1.46, 0, 0, 0, false);
        TacticalOrder press = new TacticalOrder(df.id, Role.DF, TeamPhase.DEFENDING, true, 0, 0);
        BallSnapshot held = new BallSnapshot(0, f.ballRadius, 0, 0, 0, 0, UUID.randomUUID(), SoccerFieldSpec.TEAM_RED);
        assertTrue(SoccerRoleExecutor.facingTackle(1.45, 0, 1, 0));
        assertFalse(SoccerRoleExecutor.facingTackle(1.46, 0, 1, 0));
        assertFalse(SoccerRoleExecutor.facingTackle(1, 0, -1, 0));
        assertFalse(SoccerRoleExecutor.facingTackle(1, 0, 0, 1));
        assertFalse(SoccerRoleExecutor.decide(df, press, f, held, Arrays.asList(df), null, null, 0.9).attemptSteal);

        AgentSnapshot gk = new AgentSnapshot(UUID.randomUUID(), df.team, Role.GK, 21, 0, 0, 0, false);
        for (double[] incoming : new double[][]{{1.35, 13.5, 0}, {1.36, 10, 0}, {1, 14, 0}, {1, 13, 5}, {1, 17, 0}, {1, 17.01, 0}, {1, 16, 6}}) {
            BallSnapshot free = new BallSnapshot(gk.u - incoming[0], 0.6, 0, incoming[1], incoming[2], 0, null, 0);
            ExecutionOrder save = SoccerRoleExecutor.decide(gk, null, f, free, Arrays.asList(gk), null, null, 0.9);
            assertEquals(incoming[0] <= 1.35 && Math.hypot(incoming[1], incoming[2]) <= 17.0, save.attemptGkHold);
        }
    }

    @Test
    void longOutletCannotIgnoreAnOpponentOneMeterAheadAndSprintNeedsOpenSpace() {
        SoccerFieldSpec f = SoccerFieldSpec.standard5v5(0, 64, 0, true);
        for (int sign : new int[]{-1, 1}) {
            int team = sign > 0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
            AgentSnapshot fw = new AgentSnapshot(UUID.randomUUID(), team, Role.FW, -9 * sign, 0, 6 * sign, 0, false);
            AgentSnapshot blocker = new AgentSnapshot(UUID.randomUUID(), -team, Role.DF, -8 * sign, 0, 0, 0, false);
            assertFalse(SoccerRoleExecutor.hasClearPassLane(team, fw.u, 0, 12 * sign, 0, 1.35,
                    Arrays.asList(fw, blocker)));
            BallSnapshot held = new BallSnapshot(fw.u, f.ballRadius, 0, 6 * sign, 0, 0, fw.id, team);
            ExecutionOrder open = SoccerRoleExecutor.decide(fw, null, f, held, Arrays.asList(fw),
                    null, null, 3, 0.82, 30, false, true);
            assertTrue(open.sprint && !open.shield);
        }
    }

    @Test
    void shieldingAtTouchlineCannotAccelerateASlowTouch() {
        SoccerFieldSpec f = SoccerFieldSpec.localDefault();
        SoccerTrajectoryGuard.Scratch sc = new SoccerTrajectoryGuard.Scratch();
        for (int sign : new int[]{-1, 1}) {
            int team = sign > 0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
            for (double pace : new double[]{0.2, 0.8, 1.5, 3.5}) {
                SoccerTrajectoryGuard.guardBoundaryTouchVelocity(f, team, 0, f.ballRadius, f.halfWidth - 0.8,
                        0, 0, pace, 0, 0, 0, sc);
                assertTrue(sc.outVw <= 0 && sign * sc.outVu >= 0);
                assertTrue(Math.hypot(sc.outVu, sc.outVw) <= pace + 1.0e-6);
            }
        }
    }

    @Test
    void shotsClearancesAndBothKeeperReleasesStayForwardThroughTheFinalGuard() {
        SoccerTrajectoryGuard.Scratch sc = new SoccerTrajectoryGuard.Scratch();
        for (SoccerFieldSpec.Preset preset : SoccerFieldSpec.Preset.values()) {
            SoccerFieldSpec f = SoccerFieldSpec.forPreset(preset, 0, 64, 0, true);
            for (int sign : new int[]{-1, 1}) {
                int team = sign > 0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
                for (KickIntent intent : Arrays.asList(KickIntent.SHOOT, KickIntent.CLEAR,
                        KickIntent.GK_THROW, KickIntent.GK_PUNT)) {
                    Role role = intent == KickIntent.SHOOT ? Role.FW : intent == KickIntent.CLEAR ? Role.DF : Role.GK;
                    double u = sign * (role == Role.FW ? f.halfLength - 8 : -f.halfLength + 2);
                    AgentSnapshot self = new AgentSnapshot(UUID.randomUUID(), team, role, u, 0, 0, 0, false);
                    AgentSnapshot mate = new AgentSnapshot(UUID.randomUUID(), team, Role.FW, u + 10 * sign, 4, 0, 0, true);
                    BallSnapshot held = new BallSnapshot(u, role == Role.GK ? 1.0 : f.ballRadius, 0,
                            0, 0, 0, self.id, team, role == Role.GK, role == Role.GK ? team : 0);
                    ExecutionOrder ex = SoccerRoleExecutor.decide(self, null, f, held,
                            intent == KickIntent.GK_THROW ? Arrays.asList(self, mate) : Arrays.asList(self),
                            null, null, 3, 0.82, 40, role == Role.DF, true);
                    assertEquals(intent, ex.kickIntent);
                    assertTrue(ex.aimU * sign > 0);
                    assertTrue(SoccerRoleExecutor.computeValidatedMaidKick(
                            f, self, ex, u, held.y, 0, 3, -0.5, sc));
                    assertTrue(sc.outVu * sign > 0, intent + " failed for team " + team);
                }
            }
        }
    }
}
