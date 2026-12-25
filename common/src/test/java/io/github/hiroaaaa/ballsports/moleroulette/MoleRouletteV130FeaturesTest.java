package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteSfx;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAiPlanner;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidPersonality;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

public class MoleRouletteV130FeaturesTest {

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(rel);
    }

    private static void advancePhase(MoleRouletteEngine e) {
        MolePhase start = e.getPhase();
        int guard = 1000;
        while (e.getPhase() == start && guard-- > 0) e.tick();
        assertTrue(guard > 0, "Stuck in phase " + start);
    }

    @Test
    void delayedHpRevealPreventsSpoilersAcrossHitPullAndMiss() {
        // Normal hit: preResolveHp holds until IMPACT (22t)
        MoleRouletteEngine hit = new MoleRouletteEngine(new Random(11L));
        hit.startMatch(MoleGameMode.PVP, 0);
        advancePhase(hit);
        hit.confirmHide(1, 0);
        hit.attackHole(0, 0, AnimationVariant.STANDARD);
        MoleViewSnapshot vHit = hit.createView(0);
        assertEquals(MoleAnimationTimeline.IMPACT, vHit.hpRevealTick);
        assertEquals(6, vHit.preResolveHp[1]);
        assertEquals(4, vHit.hp[1]);
        assertEquals(6, vHit.displayedHp(1, 0));
        assertEquals(6, vHit.displayedHp(1, 21.9));
        assertFalse(vHit.isResultRevealed(21.9));
        assertEquals(4, vHit.displayedHp(1, 22));
        assertTrue(vHit.isResultRevealed(22));

        // Wine fox tail pull: reveal delayed to flight.impact
        MoleRouletteEngine pull = new MoleRouletteEngine(new Random(12L));
        pull.startMatch(MoleGameMode.PVM, 0);
        pull.setWineFoxSide(1);
        advancePhase(pull);
        pull.confirmHide(1, 1);
        pull.attackHole(0, 1);
        MoleViewSnapshot vPull = pull.createView(0, false, false, 198);
        assertEquals(198, vPull.hpRevealTick);
        assertEquals(6, vPull.displayedHp(1, 197.5));
        assertEquals(4, vPull.displayedHp(1, 198));

        // Miss with counter damage: reveal aligned to counterBeat(variant)
        MoleRouletteEngine miss = new MoleRouletteEngine(new Random(13L));
        miss.startMatch(MoleGameMode.PVP, 0);
        advancePhase(miss);
        miss.confirmHide(1, 0);
        miss.attackHole(0, 2);
        MoleViewSnapshot vMiss = miss.createView(0);
        int expectedBeat = MoleAnimationTimeline.counterBeat(vMiss.animationVariant);
        assertEquals(expectedBeat, vMiss.hpRevealTick);
        assertEquals(6, vMiss.displayedHp(0, expectedBeat - 0.1));
        assertEquals(5, vMiss.displayedHp(0, expectedBeat));

        // Miss with helmet blocking counter damage: reveal at IMPACT (22t)
        MoleRouletteEngine missBlock = new MoleRouletteEngine(new Random(14L));
        missBlock.startMatch(MoleGameMode.PVP, 0);
        advancePhase(missBlock);
        missBlock.confirmHide(1, 0);
        missBlock.grantItemForTest(0, MoleItemType.SAFETY_HELMET);
        missBlock.useItem(0, missBlock.getItems(0).size() - 1, -1);
        missBlock.attackHole(0, 2);
        assertEquals(MoleAnimationTimeline.IMPACT, missBlock.createView(0).hpRevealTick);
    }

    @Test
    void playerHipLockedPivotZeroDetachmentAndBackLeanSpinPose() {
        float[] pitches = {-0.65F, -0.26F, -0.14F, 0.0F, 0.30F, 0.78F};
        float[] rolls = {-0.30F, 0.0F, 0.25F};
        float[] yaws = {-0.40F, 0.0F, 0.40F};
        double maxErr = 0.0;
        for (float rx : pitches) {
            for (float ry : yaws) {
                for (float rz : rolls) {
                    float[] bodyP = MolePose.hipLockedPivot(0, 0, 0, rx, ry, rz);
                    float[] waistBottom = MolePose.applyPartPoint(bodyP, 0, 12, 0, rx, ry, rz);
                    double waistErr = Math.hypot(waistBottom[0], Math.hypot(waistBottom[1] - 12.0, waistBottom[2]));
                    maxErr = Math.max(maxErr, waistErr);
                    assertTrue(waistErr < 0.01, "Waist detached by " + waistErr + " px");

                    float[] headP = MolePose.hipLockedPivot(0, 0, 0, rx, ry, rz);
                    float[] bodyNeck = MolePose.applyPartPoint(bodyP, 0, 0, 0, rx, ry, rz);
                    double neckErr = Math.hypot(headP[0] - bodyNeck[0], Math.hypot(headP[1] - bodyNeck[1], headP[2] - bodyNeck[2]));
                    maxErr = Math.max(maxErr, neckErr);
                    assertTrue(neckErr < 0.01, "Neck detached by " + neckErr + " px");

                    for (float sx : new float[]{-5.0F, 5.0F}) {
                        float[] armP = MolePose.hipLockedPivot(sx, 2, 0, rx, ry, rz);
                        float[] shoulder = MolePose.applyPartPoint(bodyP, sx, 2, 0, rx, ry, rz);
                        double armErr = Math.hypot(armP[0] - shoulder[0], Math.hypot(armP[1] - shoulder[1], armP[2] - shoulder[2]));
                        maxErr = Math.max(maxErr, armErr);
                        assertTrue(armErr < 0.01, "Shoulder detached by " + armErr + " px");
                    }
                }
            }
        }
        assertTrue(maxErr < 0.01, "Max hip/neck/shoulder error exceeded 0.01px: " + maxErr);

        // Tail pull GRAB..POP leans back (-0.14..-0.26) and SPIN..FLING stays upright slight lean-back (-0.10..-0.22)
        for (int t = MoleAnimationTimeline.GRAB; t < MoleAnimationTimeline.POP; t++) {
            MolePose p = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL, true, false, false, null, t);
            assertTrue(p.torso <= -0.139F && p.torso >= -0.261F, "GRAB..POP torso=" + p.torso + " at t=" + t);
        }
        for (int t = MoleAnimationTimeline.SPIN; t < MoleAnimationTimeline.FLING; t++) {
            MolePose p = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL, true, false, false, null, t);
            assertTrue(p.torso <= -0.099F && p.torso >= -0.221F, "SPIN..FLING torso=" + p.torso + " at t=" + t);
        }
    }

    @Test
    void holeBoardImmediateInHideAndAttackWithSafeRelocationAndCombo() {
        // HIDE_PHASE: attacker seals hole 1 immediately; hider cannot hide there; pending hide auto-moves
        MoleRouletteEngine hideBoard = new MoleRouletteEngine(new Random(21L));
        hideBoard.startMatch(MoleGameMode.PVP, 0);
        advancePhase(hideBoard);
        hideBoard.selectHideHole(1, 1);
        hideBoard.grantItemForTest(0, MoleItemType.HOLE_BOARD);
        assertEquals(MoleRouletteEngine.ActionResult.OK,
                hideBoard.useItem(0, hideBoard.getItems(0).size() - 1, 1));
        assertEquals(1, hideBoard.getBlockedHole());
        assertEquals(-1, hideBoard.getPendingBlockedHole());
        assertNotEquals(1, hideBoard.getPendingHideHoleServerOnly());
        assertEquals(MoleRouletteEngine.ActionResult.HOLE_BLOCKED, hideBoard.confirmHide(1, 1));

        // ATTACK_PHASE combo: Magnifying glass eliminates empty hole 0; Hole Board seals hider hole 1 ->
        // hider MUST relocate to hole 2 (only open non-excluded hole!), red X stays 100% true!
        for (int seed = 0; seed < 20; seed++) {
            MoleRouletteEngine combo = new MoleRouletteEngine(new Random(seed));
            combo.startMatch(MoleGameMode.PVP, 0);
            advancePhase(combo);
            combo.grantItemForTest(1, MoleItemType.DECOY_BELL);
            combo.useItem(1, combo.getItems(1).size() - 1, 1);
            combo.confirmHide(1, 1);
            combo.grantItemForTest(0, MoleItemType.MAGNIFYING_GLASS);
            combo.useItem(0, combo.getItems(0).size() - 1, -1);
            int excl = combo.getExcludedMask();
            assertEquals(1, Integer.bitCount(excl));
            assertEquals(0, excl & (1 << 1), "Magnifier must never exclude hidden hole 1");

            combo.grantItemForTest(0, MoleItemType.HOLE_BOARD);
            assertEquals(MoleRouletteEngine.ActionResult.OK,
                    combo.useItem(0, combo.getItems(0).size() - 1, 1));
            assertEquals(1, combo.getBlockedHole());
            assertTrue(combo.consumeLastBoardCrushedDecoy(), "Bell on boarded hole must be crushed");
            assertEquals(-1, combo.getDecoyHoleServerOnly());
            assertEquals(0, combo.getSuspiciousMask() & (1 << 1));
            assertTrue(combo.consumeLastBoardDisplacedHider(), "Hider in boarded hole must relocate");
            int newHole = combo.getHiddenHoleServerOnly();
            assertNotEquals(1, newHole);
            assertEquals(0, excl & (1 << newHole), "Relocated hider must never move into an excluded X hole");
            assertEquals(-1, combo.createView(0).hiddenHole, "Attacker view must never leak relocation");
        }
    }

    @Test
    void fourNewItemsMechanicsAndMutuallyExclusiveThornVest() {
        // 1. STEAL_GLOVE (works at max cap 4 via 1-for-1 swap)
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(33L));
        e.startMatch(MoleGameMode.PVP, 0);
        advancePhase(e);
        while (e.getItems(0).size() < 3) e.grantItemForTest(0, MoleItemType.SAFETY_HELMET);
        e.grantItemForTest(0, MoleItemType.STEAL_GLOVE);
        int gloveSlot = e.getItems(0).size() - 1;
        e.confirmHide(1, 0);
        int oppBefore = e.getItems(1).size();
        assertTrue(oppBefore > 0);
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, gloveSlot, -1));
        assertEquals(oppBefore - 1, e.getItems(1).size());
        assertEquals(4, e.getItems(0).size());
        assertNotNull(e.getLastStolenItem());

        // 2. TREMOR_DRUM priority: DOLL -> THORN_VEST -> SAFETY_HELMET -> DECOY_BELL
        MoleRouletteEngine d = new MoleRouletteEngine(new Random(34L));
        d.startMatch(MoleGameMode.PVP, 0);
        advancePhase(d);
        d.grantItemForTest(1, MoleItemType.SUBSTITUTE_DOLL);
        d.useItem(1, d.getItems(1).size() - 1, -1);
        d.grantItemForTest(1, MoleItemType.THORN_VEST);
        d.useItem(1, d.getItems(1).size() - 1, -1);
        d.grantItemForTest(1, MoleItemType.DECOY_BELL);
        d.useItem(1, d.getItems(1).size() - 1, 2);
        d.confirmHide(1, 0);
        // Grant one drum at a time so initial random supply items never push attacker past MAX_ITEMS=4.
        assertTrue(d.grantItemForTest(0, MoleItemType.TREMOR_DRUM));
        assertEquals(MoleRouletteEngine.ActionResult.OK, d.useItem(0, d.getItems(0).size() - 1, -1));
        assertEquals(MoleItemType.SUBSTITUTE_DOLL, d.getLastDrumBrokenItem());
        assertTrue(d.grantItemForTest(0, MoleItemType.TREMOR_DRUM));
        assertEquals(MoleRouletteEngine.ActionResult.OK, d.useItem(0, d.getItems(0).size() - 1, -1));
        assertEquals(MoleItemType.THORN_VEST, d.getLastDrumBrokenItem());
        assertTrue(d.grantItemForTest(0, MoleItemType.TREMOR_DRUM));
        assertEquals(MoleRouletteEngine.ActionResult.OK, d.useItem(0, d.getItems(0).size() - 1, -1));
        assertEquals(MoleItemType.DECOY_BELL, d.getLastDrumBrokenItem());
        assertTrue(d.grantItemForTest(0, MoleItemType.TREMOR_DRUM));
        assertEquals(MoleRouletteEngine.ActionResult.NO_DEFENSE_ACTIVE, d.useItem(0, d.getItems(0).size() - 1, -1));

        // 3. THORN_VEST mutually exclusive with SAFETY_HELMET, reflects 1 dmg & swaps roles
        MoleRouletteEngine t = new MoleRouletteEngine(new Random(35L));
        t.startMatch(MoleGameMode.PVP, 0);
        advancePhase(t);
        t.grantItemForTest(1, MoleItemType.THORN_VEST);
        assertEquals(MoleRouletteEngine.ActionResult.OK, t.useItem(1, t.getItems(1).size() - 1, -1));
        t.grantItemForTest(1, MoleItemType.SAFETY_HELMET);
        assertEquals(MoleRouletteEngine.ActionResult.ALREADY_ACTIVE, t.useItem(1, t.getItems(1).size() - 1, -1));
        t.confirmHide(1, 0);
        assertFalse(t.createView(0).thornVestVisibleToViewer, "Attacker must not see Thorn Vest");
        assertTrue(t.createView(1).thornVestVisibleToViewer);
        assertTrue(t.createView(-1, false, true, 0).thornVestVisibleToViewer, "Spectator sees Thorn Vest");
        t.attackHole(0, 0);
        assertEquals(4, t.getHp(1));
        assertEquals(5, t.getHp(0));
        assertTrue(t.isLastThornTriggered());
        assertEquals(1, t.getAttackerSide(), "Thorn Vest must force role swap");

        // 4. FORTUNE_DICE rolls 1-2 (no suicide at 1 HP), 3-4 (+2 items), 5-6 (+1 HP clamped + buff)
        MoleRouletteEngine f = new MoleRouletteEngine(new Random(36L));
        f.setMaxHp(6);
        f.startMatch(MoleGameMode.PVP, 0);
        advancePhase(f);
        f.confirmHide(1, 0);
        f.setHpForTest(0, 1);
        f.grantItemForTest(0, MoleItemType.FORTUNE_DICE);
        assertEquals(MoleRouletteEngine.ActionResult.OK,
                f.useItemWithDiceRollForTest(0, f.getItems(0).size() - 1, -1, 1));
        assertEquals(1, f.getHp(0), "Dice roll 1-2 at 1 HP must never suicide");

        f.setHpForTest(0, 5);
        int before = f.getItems(0).size();
        f.grantItemForTest(0, MoleItemType.FORTUNE_DICE);
        assertEquals(MoleRouletteEngine.ActionResult.OK,
                f.useItemWithDiceRollForTest(0, f.getItems(0).size() - 1, -1, 3));
        assertEquals(before + 2, f.getItems(0).size());

        f.grantItemForTest(0, MoleItemType.FORTUNE_DICE);
        assertEquals(MoleRouletteEngine.ActionResult.OK,
                f.useItemWithDiceRollForTest(0, f.getItems(0).size() - 1, -1, 6));
        assertEquals(6, f.getHp(0));
        assertTrue(f.isAttackerDiceBonus());
    }

    @Test
    void customMaxHpAndSupplyItemCountRulesClampAndZeroItemMode() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(40L));
        e.setMaxHp(1);
        assertEquals(2, e.getMaxHp());
        e.setMaxHp(99);
        assertEquals(12, e.getMaxHp());
        e.setSupplyItemCount(-5);
        assertEquals(0, e.getSupplyItemCount());
        e.setSupplyItemCount(99);
        assertEquals(6, e.getSupplyItemCount());

        // 0-item pure guessing mode skips SUPPLY completely
        e.setMaxHp(2);
        e.setSupplyItemCount(0);
        e.startMatch(MoleGameMode.PVP, 0);
        assertEquals(MolePhase.HIDE_PHASE, e.getPhase());
        assertEquals(0, e.getItems(0).size());
        assertEquals(0, e.getItems(1).size());
        assertEquals(2, e.getHp(0));
        e.confirmHide(1, 0);
        e.attackHole(0, 0);
        assertEquals(0, e.getHp(1));
        advancePhase(e);
        assertEquals(MolePhase.MATCH_END, e.getPhase());

        // 6-item supply triggers DISCARD_OVERFLOW safely without deadlock (must reset to WAITING first)
        e.resetMatch();
        e.setMaxHp(12);
        e.setSupplyItemCount(6);
        e.startMatch(MoleGameMode.PVP, 0);
        assertEquals(MolePhase.DISCARD_OVERFLOW, e.getPhase());
        assertEquals(6, e.getItems(0).size());
        assertEquals(2, e.needDiscard(0));
        for (int s = 0; s < 2; s++) {
            while (e.needDiscard(s) > 0) e.discard(s, 0);
        }
        assertEquals(MolePhase.HIDE_PHASE, e.getPhase());
        assertEquals(4, e.getItems(0).size());
    }

    @Test
    void spectatorSnapshotIsolationAndClientOnlyGlow() throws Exception {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(50L));
        e.startMatch(MoleGameMode.PVP, 0);
        advancePhase(e);
        e.confirmHide(1, 2);
        e.setAttackerAimHole(1);

        MoleViewSnapshot atk = e.createView(0);
        MoleViewSnapshot bystander = e.createView(-1);
        MoleViewSnapshot spec = e.createView(-1, false, true, 0);

        assertEquals(-1, atk.hiddenHole);
        assertEquals(-1, atk.attackerAimHole);
        assertEquals(-1, bystander.hiddenHole);
        assertEquals(-1, bystander.attackerAimHole);
        assertTrue(spec.isSpectator);
        assertEquals(2, spec.hiddenHole);
        assertTrue(spec.hiderLocked);
        assertEquals(1, spec.attackerAimHole);

        // Verify zero server-side glowing tags/potions anywhere in moleroulette server code
        String beSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/MoleRouletteBlockEntity.java")),
                StandardCharsets.UTF_8);
        assertFalse(beSrc.contains("setGlowingTag"));
        assertFalse(beSrc.contains("GLOWING"));

        // Verify client-only MinecraftClientMixin hook
        String mcMixin = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin/MinecraftClientMixin.java")),
                StandardCharsets.UTF_8);
        assertTrue(mcMixin.contains("shouldShowSpectatorGlow"));
    }

    @Test
    void wineFoxCounterPoolIncludesFlyingKickAndTailSlamIsSpoilerFreeWithLowCam() {
        // Counter pool: ~65% WINE_FOX_TAIL_WHIP, ~35% DODGE_TAUNT
        int whips = 0, kicks = 0;
        for (int seed = 0; seed < 2000; seed++) {
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(seed));
            e.startMatch(MoleGameMode.PVM, 0);
            e.setWineFoxSide(1);
            advancePhase(e);
            e.confirmHide(1, 0);
            e.attackHole(0, 1);
            if (e.getResolveVariant() == AnimationVariant.WINE_FOX_TAIL_WHIP) whips++;
            else if (e.getResolveVariant() == AnimationVariant.DODGE_TAUNT) kicks++;
            else fail("Unexpected wine fox counter: " + e.getResolveVariant());
        }
        assertTrue(whips >= 1180 && whips <= 1420, "Expected ~65% whip, got " + whips);
        assertTrue(kicks >= 580 && kicks <= 820, "Expected ~35% kick, got " + kicks);

        // Attacker tail slam: spoiler-free identical pose 0..IMPACT between HIT and MISS
        for (int t = 0; t <= MoleAnimationTimeline.IMPACT; t++) {
            MolePose pHit = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_SLAM, true, false, false, null, t, false, false, true);
            MolePose pMiss = MolePose.sample(AnimationVariant.MAID_BONK, false, true, false, null, t, false, false, true);
            assertEquals(pHit.torso, pMiss.torso, 1e-4F, "Spoiler torso diff at t=" + t);
            assertEquals(pHit.tailSlamScale, pMiss.tailSlamScale, 1e-4F, "Spoiler tail scale diff at t=" + t);
        }

        // Tail slam arc covers > 160 deg overhead chop and low 3/4 camera fits all 12 hole x facing combos
        float coil = MoleAnimationTimeline.tailSlamSegmentPitch(0, MoleAnimationTimeline.SLAM_APEX_END - 0.5);
        float smash = MoleAnimationTimeline.tailSlamSegmentPitch(0, MoleAnimationTimeline.IMPACT);
        assertTrue(Math.toDegrees(smash - coil) > 160.0, "Tail slam chop arc too small: " + Math.toDegrees(smash - coil));
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                double[][] cands = MoleRouletteGeometry.slamCameraCandidates(hole, yaw);
                assertTrue(cands.length >= 7);
                assertTrue(cands[1][1] >= MoleRouletteGeometry.DECK_Y + 1.25
                        && cands[1][1] <= MoleRouletteGeometry.DECK_Y + 1.55);
                double[] god[] = MoleRouletteGeometry.spectatorGodCameraCandidates(0, yaw);
                double horiz = Math.hypot(god[1][0] - god[0][0], god[1][2] - god[0][2]);
                double vert = god[1][1] - god[0][1];
                double dist = Math.hypot(horiz, vert);
                double pitchDeg = Math.toDegrees(Math.atan2(vert, horiz));
                assertTrue(dist >= 5.8 && dist <= 6.8, "God cam dist=" + dist);
                assertTrue(pitchDeg >= 42.0 && pitchDeg <= 52.0, "God cam pitch=" + pitchDeg);
            }
        }
        assertTrue(MoleRouletteClientAnimator.needsTailPose(7, AnimationVariant.WINE_FOX_TAIL_SLAM, true, 9, 7));
        assertTrue(new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_SLAM, true, false, false, null, true)
                .getCues().stream().allMatch(c -> c.volume <= 0.65F));
    }

    @Test
    void tenThousandRoundsWithAllElevenItemsNeverDeadlock() {
        Random simRng = new Random(20261224L);
        int completed = 0;
        for (int roundSim = 0; roundSim < 10000; roundSim++) {
            MoleRouletteEngine e = new MoleRouletteEngine(simRng);
            e.setMaxHp(2 + simRng.nextInt(11));
            e.setSupplyItemCount(simRng.nextInt(7));
            e.startMatch(MoleGameMode.MVM, simRng.nextInt(2));
            e.setWineFoxMask(simRng.nextInt(4));
            MoleMaidAiPlanner[] planners = {
                    new MoleMaidAiPlanner(MoleMaidPersonality.CLEVER, MoleAiDifficulty.HARD, simRng),
                    new MoleMaidAiPlanner(MoleMaidPersonality.CUNNING, MoleAiDifficulty.NORMAL, simRng)
            };
            int guard = 60000;
            long wt = 0;
            MolePhase lastP = e.getPhase();
            int samePhaseTicks = 0;
            while (e.getPhase() != MolePhase.MATCH_END && guard-- > 0) {
                wt++;
                e.tick();
                MolePhase p = e.getPhase();
                if (p == lastP) {
                    samePhaseTicks++;
                    assertTrue(samePhaseTicks < 1000, "Stuck in phase " + p + " at sim " + roundSim + " round " + e.getRoundNumber());
                } else {
                    lastP = p;
                    samePhaseTicks = 0;
                }
                if (p == MolePhase.DISCARD_OVERFLOW) {
                    for (int s = 0; s < 2; s++) {
                        e.tickMaidDiscard(s, MoleMaidPersonality.CLEVER, e.getAiDifficulty(s));
                    }
                    continue;
                }
                if (p == MolePhase.HIDE_PHASE) {
                    int hider = e.getHiderSide();
                    MoleMaidAiPlanner.PlanAction act = planners[hider].plan(e.createView(hider), wt, "");
                    if (act.kind == MoleMaidAiPlanner.ActionKind.USE_ITEM) e.useItem(hider, act.slot, act.targetHole);
                    else if (act.kind == MoleMaidAiPlanner.ActionKind.CONFIRM_HIDE) e.confirmHide(hider, act.targetHole);
                } else if (p == MolePhase.ATTACK_PHASE) {
                    int atk = e.getAttackerSide();
                    MoleMaidAiPlanner.PlanAction act = planners[atk].plan(e.createView(atk), wt, "");
                    if (act.kind == MoleMaidAiPlanner.ActionKind.USE_ITEM) e.useItem(atk, act.slot, act.targetHole);
                    else if (act.kind == MoleMaidAiPlanner.ActionKind.ATTACK_HOLE) e.attackHole(atk, act.targetHole);
                }
            }
            assertEquals(MolePhase.MATCH_END, e.getPhase(), "Deadlock detected at sim " + roundSim + " round=" + e.getRoundNumber());
            completed++;
        }
        assertEquals(10000, completed);
    }

    @Test
    void rendererAndHudRemoveRedundantFloatingLabelsWhileKeepingCoreVisuals() throws Exception {
        String renderer = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/client/MoleRouletteRenderer.java")),
                StandardCharsets.UTF_8);
        assertFalse(renderer.contains("drawFloatingLabel"));
        assertFalse(renderer.contains("flushLabel"));
        assertFalse(renderer.contains("hpPips"));
        assertFalse(renderer.contains("getBadgeCode"));
        assertFalse(renderer.contains("\"P1\""));
        assertFalse(renderer.contains("\"P2\""));
        assertFalse(renderer.contains("spectator.real_marker"));
        assertFalse(renderer.contains("spectator.aim_marker"));
        assertFalse(renderer.contains("pending_blocked"));
        assertFalse(renderer.contains("TextRenderer textRenderer"));
        assertFalse(renderer.contains("painMark"));
        assertFalse(renderer.contains(">_<"));
        assertFalse(renderer.contains("\"T_T\""));
        assertFalse(renderer.contains("TextRenderer"));

        assertTrue(renderer.contains("BOARD_Y"));
        assertTrue(renderer.contains("isHoleExcluded") && renderer.contains("CROSS_Y"));
        assertTrue(renderer.contains("isHoleSuspicious") && renderer.contains("BELL_Y"));
        assertTrue(renderer.contains("displayedHp"));
        assertTrue(renderer.contains("isSpectator"));
        assertTrue(renderer.contains("winnerMallet"));

        String animator = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/client/MoleRouletteClientAnimator.java")),
                StandardCharsets.UTF_8);
        assertFalse(animator.contains("painMark"));

        String beSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/MoleRouletteBlockEntity.java")),
                StandardCharsets.UTF_8);
        assertFalse(beSrc.contains("MoleMaidEmotion"));
        assertFalse(beSrc.contains("onMaidEmotion"));
        assertFalse(beSrc.contains("onMaidClearEmotion"));

        String serverSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/MoleRouletteServer.java")),
                StandardCharsets.UTF_8);
        assertFalse(serverSrc.contains("MoleMaidEmotion"));
        assertFalse(serverSrc.contains("onMaidEmotion"));
        assertFalse(serverSrc.contains("onMaidClearEmotion"));

        assertFalse(Files.exists(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/core/MoleMaidEmotion.java")));
        assertFalse(Files.exists(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/moleroulette/MaidMoleEmotionController.java")));

        String compatSrc = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/moleroulette/MaidMoleRouletteCompat.java")),
                StandardCharsets.UTF_8);
        assertFalse(compatSrc.contains("MaidMoleEmotionController"));
        assertFalse(compatSrc.contains("MoleMaidEmotion"));
        assertFalse(compatSrc.contains("onMaidEmotion"));
        assertFalse(compatSrc.contains("onMaidClearEmotion"));
        assertTrue(compatSrc.contains("playMoleVoice"));

        String hud = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/client/MoleRouletteHud.java")),
                StandardCharsets.UTF_8);
        assertFalse(hud.contains("NUMBERS"));
        assertFalse(hud.contains("clues["));
        assertFalse(hud.contains("static String label("));

        assertTrue(hud.contains("renderSpectatorHud"));
        assertTrue(hud.contains("drawSideCard"));
        assertTrue(hud.contains("drawAdaptiveHpBar"));
        assertTrue(hud.contains("DISCARD_OVERFLOW"));
        assertTrue(hud.contains("resolveBanner"));

        String client = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/client/MoleRouletteClient.java")),
                StandardCharsets.UTF_8);
        String mcMixin = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin/MinecraftClientMixin.java")),
                StandardCharsets.UTF_8);
        assertTrue(client.contains("shouldShowSpectatorGlow"));
        assertTrue(mcMixin.contains("shouldShowSpectatorGlow"));
    }
}
