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
        assertFalse(SoccerRoleExecutor.evaluateGkSaveSuccess(2.5, 0.5, 10.0, 0.84, 0.0),
                "Shots well outside GK reach must not be saved");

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
        assertTrue(SoccerRoleExecutor.tackleCooldownForDifficulty(0) >= 40
                && SoccerRoleExecutor.tackleCooldownForDifficulty(0) <= 60);
        assertTrue(SoccerRoleExecutor.tackleCooldownForDifficulty(4) >= 40
                && SoccerRoleExecutor.tackleCooldownForDifficulty(4) <= 60);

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
}
