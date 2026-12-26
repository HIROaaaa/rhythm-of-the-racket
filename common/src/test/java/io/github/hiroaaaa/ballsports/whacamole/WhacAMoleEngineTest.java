package io.github.hiroaaaa.ballsports.whacamole;

import io.github.hiroaaaa.ballsports.whacamole.core.MaidActionState;
import io.github.hiroaaaa.ballsports.whacamole.core.MoleType;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleEngine;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacGameMode;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacHoleState;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacMaidAiPlanner;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacPhase;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class WhacAMoleEngineTest {

    @Test
    void waitingLaneCannotScoreOrUseUpTheOpponentsPlayTime() {
        WhacAMoleEngine first = new WhacAMoleEngine(new Random(3));
        WhacAMoleEngine second = new WhacAMoleEngine(new Random(4));
        first.waitForOpponent();
        for (int i = 0; i < 500; i++) assertFalse(first.tick(i));
        assertEquals(0, first.activeHoleCount());
        assertEquals(1200, first.getRemainingTicks());
        assertEquals(WhacAMoleEngine.HitOutcome.IGNORED_NOT_RUNNING,
                first.whack(new UUID(0, 1), 0, false, 499).outcome);
        first.start(WhacGameMode.PK_PVP);
        second.start(WhacGameMode.PK_PVP);
        for (int i = 500; i < 1700; i++) {
            assertEquals(i == 1699, second.tick(i));
            assertEquals(i == 1699, first.tick(i));
        }
        first.waitForOpponent();
        for (int i = 0; i < 1200; i++) first.tick(i);
        assertFalse(first.isRunning());
        assertFalse(first.isWaitingForOpponent());
    }

    @Test
    void crackingHelmetDuringRetractAllowsTheSecondSwing() {
        WhacAMoleEngine engine = new WhacAMoleEngine(new Random(5));
        engine.start(WhacGameMode.SOLO);
        UUID player = new UUID(0, 5);
        engine.forceSpawn(0, MoleType.HELMET, 10, 0);
        for (int i = 1; i <= 16; i++) engine.tick(i);
        assertEquals(WhacAMoleEngine.HitOutcome.HIT_HELMET_CRACK, engine.whack(player, 0, false, 16).outcome);
        for (int i = 17; i <= 20; i++) engine.tick(i);
        assertEquals(WhacAMoleEngine.HitOutcome.HIT_HELMET_KO, engine.whack(player, 0, false, 20).outcome);
    }

    @Test
    void skilledMaidKeepsReachableTargetWhenGoldIsAlreadyDisappearing() {
        WhacAMoleEngine engine = new WhacAMoleEngine(new Random(9));
        engine.start(WhacGameMode.PK_PVM);
        engine.forceSpawn(0, MoleType.NORMAL, 30, 0);
        WhacMaidAiPlanner ai = new WhacMaidAiPlanner();
        Random random = new Random(8);
        assertEquals(-1, ai.tickDecision(engine, 4, 0, random));
        engine.forceSpawn(1, MoleType.GOLDEN, 10, 1);
        engine.getHole(1).stage = WhacHoleState.Stage.RETRACTING;
        engine.getHole(1).stateTicks = 2;
        assertEquals(-1, ai.tickDecision(engine, 4, 1, random));
        engine.tick(2);
        assertEquals(0, ai.tickDecision(engine, 4, 2, random));
    }

    @Test
    public void testPhaseCurveAndNoWarmupBombs() {
        assertEquals(WhacPhase.WARMUP, WhacPhase.fromRemainingTicks(1200));
        assertEquals(WhacPhase.WARMUP, WhacPhase.fromRemainingTicks(801));
        assertEquals(WhacPhase.ADVANCED, WhacPhase.fromRemainingTicks(800));
        assertEquals(WhacPhase.ADVANCED, WhacPhase.fromRemainingTicks(301));
        assertEquals(WhacPhase.FEVER, WhacPhase.fromRemainingTicks(300));
        assertEquals(WhacPhase.FEVER, WhacPhase.fromRemainingTicks(1));

        WhacAMoleEngine eng = new WhacAMoleEngine(new Random(42L));
        eng.start(WhacGameMode.SOLO);
        for (int i = 0; i < 400; i++) {
            assertTrue(eng.rollMoleType(WhacPhase.WARMUP) != MoleType.BOMB, "No bombs allowed in warmup");
        }
        // Fever doubles golden probability compared to advanced
        int advGold = 0, fevGold = 0;
        Random r = new Random(7L);
        WhacAMoleEngine e2 = new WhacAMoleEngine(r);
        e2.start(WhacGameMode.PK_PVP);
        for (int i = 0; i < 4000; i++) {
            MoleType ma = e2.rollMoleType(WhacPhase.ADVANCED);
            MoleType mf = e2.rollMoleType(WhacPhase.FEVER);
            assertTrue(ma != MoleType.CLOCK && mf != MoleType.CLOCK, "Clock mole must not spawn in PK");
            if (ma == MoleType.GOLDEN) advGold++;
            if (mf == MoleType.GOLDEN) fevGold++;
        }
        assertTrue(fevGold > advGold * 1.6, "Expected fever golden rate much higher than advanced: " + fevGold + " vs " + advGold);
    }

    @Test
    public void testFiveMoleTypesScoringAndClockRestriction() {
        WhacAMoleEngine eng = new WhacAMoleEngine(new Random(1L));
        UUID p = UUID.randomUUID();
        eng.start(WhacGameMode.SOLO);

        eng.forceSpawn(0, MoleType.NORMAL, 30, 0);
        WhacAMoleEngine.HitResult r1 = eng.whack(p, 0, false, 10);
        assertEquals(WhacAMoleEngine.HitOutcome.HIT_NORMAL, r1.outcome);
        assertEquals(10, r1.scoreDelta);
        assertEquals(1, r1.comboAfter);

        eng.forceSpawn(1, MoleType.GOLDEN, 20, 15);
        WhacAMoleEngine.HitResult r2 = eng.whack(p, 1, false, 15);
        assertEquals(WhacAMoleEngine.HitOutcome.HIT_GOLDEN, r2.outcome);
        assertEquals(30, r2.scoreDelta);
        assertEquals(3, r2.comboAfter);

        eng.forceSpawn(2, MoleType.HELMET, 30, 20);
        WhacAMoleEngine.HitResult h1 = eng.whack(p, 2, false, 20);
        assertEquals(WhacAMoleEngine.HitOutcome.HIT_HELMET_CRACK, h1.outcome);
        assertEquals(5, h1.scoreDelta);
        assertFalse(eng.getHole(2).helmetOn);
        WhacAMoleEngine.HitResult h2 = eng.whack(p, 2, false, 25);
        assertEquals(WhacAMoleEngine.HitOutcome.HIT_HELMET_KO, h2.outcome);
        assertEquals(20, h2.scoreDelta);
        assertEquals(5, h2.comboAfter);

        // Golden hammer adds +2 bonus when combo >= 5
        eng.forceSpawn(3, MoleType.CLOCK, 30, 30);
        int beforeRem = eng.getRemainingTicks();
        WhacAMoleEngine.HitResult c = eng.whack(p, 3, true, 30);
        assertEquals(WhacAMoleEngine.HitOutcome.HIT_CLOCK, c.outcome);
        assertEquals(12, c.scoreDelta);
        assertTrue(c.goldBonusApplied);
        assertEquals(beforeRem + MoleType.CLOCK_BONUS_TICKS, eng.getRemainingTicks());

        // Bomb resets combo, subtracts 20, and stuns attacker for 0.6s (12 ticks)
        eng.forceSpawn(4, MoleType.BOMB, 30, 40);
        WhacAMoleEngine.HitResult b = eng.whack(p, 4, true, 40);
        assertEquals(WhacAMoleEngine.HitOutcome.HIT_BOMB, b.outcome);
        assertEquals(-20, b.scoreDelta);
        assertEquals(0, eng.getCombo());
        assertTrue(eng.isStunned(p));
        WhacAMoleEngine.HitResult blocked = eng.whack(p, 4, false, 50);
        assertEquals(WhacAMoleEngine.HitOutcome.IGNORED_STUNNED, blocked.outcome);
    }

    @Test
    public void testFeverMultiplierCooldownCycleLockAndRetractGrace() {
        WhacAMoleEngine eng = new WhacAMoleEngine(new Random(2L));
        UUID p = UUID.randomUUID();
        eng.start(WhacGameMode.SOLO);
        // Advance into FEVER (remainingTicks <= 300)
        for (int i = 0; i < 905; i++) {
            eng.tick(i);
        }
        assertTrue(eng.isFever());

        eng.forceSpawn(5, MoleType.NORMAL, 20, 1000);
        WhacAMoleEngine.HitResult first = eng.whack(p, 5, false, 1000);
        assertEquals(15, first.scoreDelta); // 10 * 1.5
        // Immediate duplicate packet within 4 ticks blocked by cooldown
        assertEquals(WhacAMoleEngine.HitOutcome.IGNORED_COOLDOWN, eng.whack(p, 5, false, 1001).outcome);
        // After cooldown, same cycle is already consumed (cannot double-score)
        assertEquals(WhacAMoleEngine.HitOutcome.MISS, eng.whack(p, 5, false, 1005).outcome);

        // Forgiving retract grace window (first 3 ticks of retracting still hittable)
        WhacHoleState h = eng.getHole(6);
        h.spawn(MoleType.NORMAL, 99, 10, 1010);
        h.stage = WhacHoleState.Stage.RETRACTING;
        h.stateTicks = 2;
        assertTrue(h.isHittable());
        h.stateTicks = 3;
        assertFalse(h.isHittable());
    }

    @Test
    public void testSquashCurveAwayTimeoutAndGeometry() {
        WhacHoleState h = new WhacHoleState();
        h.spawn(MoleType.NORMAL, 1, 20, 0);
        h.stage = WhacHoleState.Stage.BONKED;
        h.stateTicks = 1;
        assertTrue(h.squashScaleY(0.2F) <= 0.26F, "Expected squash down to ~0.25");

        WhacAMoleEngine eng = new WhacAMoleEngine(new Random(3L));
        eng.start(WhacGameMode.SOLO);
        boolean timedOut = false;
        for (int i = 0; i < WhacAMoleEngine.AWAY_TIMEOUT_TICKS; i++) {
            timedOut = eng.updateAwayStatus(false);
        }
        assertTrue(timedOut);

        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 9; hole++) {
                double[] w = WhacAMoleGeometry.localToWorldOffset(
                        WhacAMoleGeometry.holeLocalX(hole),
                        WhacAMoleGeometry.holeLocalZ(hole), yaw);
                double[] back = WhacAMoleGeometry.worldOffsetToLocal(w[0], w[1], yaw);
                assertEquals(hole, WhacAMoleGeometry.pickHoleFromLocal(back[0], back[1]));
            }
        }
    }

    @Test
    public void testMaidAiTierScalingSixPosesAndStuckTeleport() {
        assertTrue(WhacMaidAiPlanner.reactionDelayTicks(0) >= 9);
        assertTrue(WhacMaidAiPlanner.reactionDelayTicks(4) <= 3);
        assertEquals(0.75, WhacMaidAiPlanner.bombAvoidRate(0), 1e-6);
        assertEquals(0.98, WhacMaidAiPlanner.bombAvoidRate(4), 1e-6);
        assertTrue(WhacMaidAiPlanner.goldenPriorityWeight(4) > WhacMaidAiPlanner.goldenPriorityWeight(0));

        WhacMaidAiPlanner ai = new WhacMaidAiPlanner();
        ai.triggerSmash(0, false);
        assertEquals(MaidActionState.SMASH, ai.getActionState());
        ai.triggerSmash(1, true);
        assertEquals(MaidActionState.FEVER_RUSH, ai.getActionState());
        ai.triggerCheer(24);
        assertEquals(MaidActionState.CHEER, ai.getActionState());
        ai.triggerBombedDizzy();
        assertEquals(MaidActionState.BOMBED_DIZZY, ai.getActionState());
        ai.triggerMissPout();
        assertEquals(MaidActionState.MISS_POUT, ai.getActionState());

        boolean triggered = false;
        for (int i = 0; i < WhacMaidAiPlanner.STUCK_TELEPORT_TICKS; i++) {
            triggered = ai.updateStuck(false);
        }
        assertTrue(triggered, "Stuck for 40 ticks (2s) must trigger teleport recovery");
    }
}
