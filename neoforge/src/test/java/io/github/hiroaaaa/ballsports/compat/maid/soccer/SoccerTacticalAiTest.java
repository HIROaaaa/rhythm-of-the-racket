package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.ExecutionOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.KickIntent;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.Role;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TeamPhase;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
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
                "Shots well outside max GK dive reach (3.10m) must not be saved");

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
        assertEquals(65, SoccerRoleExecutor.tackleCooldownForDifficulty(0));
        assertEquals(52, SoccerRoleExecutor.tackleCooldownForDifficulty(1));
        assertEquals(40, SoccerRoleExecutor.tackleCooldownForDifficulty(2));
        assertEquals(32, SoccerRoleExecutor.tackleCooldownForDifficulty(3));
        assertEquals(26, SoccerRoleExecutor.tackleCooldownForDifficulty(4));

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
        double[] expectedGk = new double[] { 4.40, 5.00, 5.60, 6.20, 6.70 };
        double[] expectedDiveReach = new double[] { 2.00, 2.25, 2.55, 2.85, 3.10 };
        int[] expectedGkReact = new int[] { 11, 8, 5, 3, 2 };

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
}
