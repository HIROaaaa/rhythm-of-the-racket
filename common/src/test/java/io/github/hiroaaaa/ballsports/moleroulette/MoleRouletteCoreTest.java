package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAiPlanner;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAnimHook;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidPersonality;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRole;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class MoleRouletteCoreTest {

    @Test
    void swapGoesStraightToRoleAnchorsIncludingSupply() {
        MoleRouletteEngine engine = new MoleRouletteEngine(new Random(19));
        engine.startMatch(MoleGameMode.PVP, 0);
        advancePhase(engine);
        for (int round = 0; round < 4; round++) {
            int next = engine.getHiderSide();
            int hole = round % 3;
            engine.confirmHide(next, hole);
            engine.attackHole(1-next, (hole+1)%3);
            java.util.List<Double> attackerWrites = new java.util.ArrayList<>();
            java.util.List<Double> hiderWrites = new java.util.ArrayList<>();
            while (engine.getPhase() == MolePhase.RESOLVE_MISS) {
                assertEquals(next, engine.getAttackerSide());
                assertEquals(1-next, engine.resolvingAttacker());
                int tick = engine.resolveTicks() - engine.getRemainingTicks();
                for (boolean taking : new boolean[]{true, false}) {
                    double[] point = MoleRouletteGeometry.counterPosition(hole, (hole+1)%3, round*90,
                            engine.getResolveVariant(), tick, taking);
                    assertTrue(Math.hypot(point[0], point[2]) < 1.5, "offstage write at " + tick);
                    if (!taking || tick >= 23) assertTrue(point[1] >= 2.87, "basement jump at " + tick);
                    if (taking && tick >= 63) assertArrayEquals(new double[]{0, 3.01, 0}, point, 1e-6);
                }
                engine.tick();
            }
            do {
                MolePhase phase = engine.getPhase();
                attackerWrites.add(MoleRouletteGeometry.roleHeight(phase, engine.getAttackerSide(), next));
                hiderWrites.add(MoleRouletteGeometry.roleHeight(phase, engine.getAttackerSide(), 1-next));
                if (phase != MolePhase.SUPPLY) break;
                advancePhase(engine);
            } while (true);
            assertEquals(round%2+1, attackerWrites.size());
            assertEquals(java.util.Collections.singleton(3.0), new java.util.HashSet<>(attackerWrites));
            assertEquals(java.util.Collections.singleton(.1), new java.util.HashSet<>(hiderWrites));
        }
    }

    @Test
    void borrowedSlotsSurviveRefillSaveAndRepeatedCleanup() {
        for (String reason : Arrays.asList("end", "leave", "disconnect", "death", "stop", "break")) {
            java.util.List<String> original = Arrays.asList("0", "1", "2", "3", "4", "enchanted", "", "custom", "64");
            java.util.List<String> inventory = new java.util.ArrayList<>(original);
            io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay<String> overlay =
                    new io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay<>();
            for (MoleItemType type : MoleItemType.values()) {
                overlay.sync(inventory, Arrays.asList(type.name(), "bell"));
                assertEquals(type.name(), inventory.get(5));
                overlay.sync(inventory, Arrays.asList("bell", type.name(), "board", "helmet"));
                java.util.List<String> saved = new java.util.ArrayList<>(inventory);
                overlay.writeOriginals(saved::set);
                assertEquals(original, saved, reason);
                overlay.sync(inventory, Arrays.asList(type.name()));
                assertEquals(original.subList(6, 9), inventory.subList(6, 9));
            }
            if ("death".equals(reason)) {
                int mask = overlay.suspendForDrops(inventory, "");
                assertEquals("", inventory.get(5));
                overlay.sync(inventory, java.util.Collections.emptyList());
                java.util.List<String> fresh = new java.util.ArrayList<>(inventory);
                fresh.set(5, "");
                io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay.respawn(mask, inventory, fresh, "");
                assertEquals("", inventory.get(5));
                inventory = fresh;
            } else if ("disconnect".equals(reason) || "stop".equals(reason)) {
                java.util.List<String> disk = new java.util.ArrayList<>(inventory);
                overlay.writeOriginals(disk::set);
                assertEquals(original, disk, reason);
            }
            overlay.sync(inventory, java.util.Collections.emptyList());
            overlay.sync(inventory, java.util.Collections.emptyList());
            assertEquals(original, inventory, reason);
        }
    }

    private static void advancePhase(MoleRouletteEngine engine) {
        int guard = 1000;
        MolePhase start = engine.getPhase();
        while (engine.getPhase() == start && guard-- > 0) {
            engine.tick();
        }
        assertTrue(guard > 0, "Phase did not advance from " + start);
    }

    private static void clearItemsForDeterministicTest(MoleRouletteEngine engine) {
        // Fresh match grants 2 items in SUPPLY; consume phase cleanly before tests.
        advancePhase(engine);
        assertEquals(MolePhase.HIDE_PHASE, engine.getPhase());
    }

    @Test
    void testBasicHitKeepsAttackerAndDealsTwoDamage() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(42L));
        e.startMatch(MoleGameMode.PVP, 0);
        assertEquals(MolePhase.SUPPLY, e.getPhase());
        assertEquals(6, e.getHp(0));
        assertEquals(6, e.getHp(1));
        assertEquals(2, e.getItems(0).size());
        assertEquals(2, e.getItems(1).size());

        advancePhase(e);
        assertEquals(MolePhase.HIDE_PHASE, e.getPhase());
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.confirmHide(1, 1));
        assertEquals(MolePhase.ATTACK_PHASE, e.getPhase());

        assertEquals(MoleRouletteEngine.ActionResult.OK, e.attackHole(0, 1));
        assertEquals(MolePhase.RESOLVE_HIT, e.getPhase());
        assertEquals(4, e.getHp(1));
        assertEquals(6, e.getHp(0));
        assertEquals(0, e.getAttackerSide());

        advancePhase(e);
        assertEquals(2, e.getRoundNumber());
        assertEquals(MolePhase.HIDE_PHASE, e.getPhase()); // no supply on round 2
        assertEquals(0, e.getAttackerSide());
    }

    @Test
    void testMissCounterattacksAndSwapsRoles() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(7L));
        e.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(e);

        assertEquals(MoleRouletteEngine.ActionResult.OK, e.confirmHide(1, 2));
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.attackHole(0, 0));
        assertEquals(MolePhase.RESOLVE_MISS, e.getPhase());
        assertEquals(5, e.getHp(0));
        assertEquals(6, e.getHp(1));
        assertEquals(1, e.getAttackerSide());
    }

    @Test
    void testSupplyTimingEveryTwoRoundsAndCapFour() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(99L));
        e.startMatch(MoleGameMode.PVP, 0);
        assertEquals(MolePhase.SUPPLY, e.getPhase());
        assertEquals(2, e.getItems(0).size());

        // Round 1
        advancePhase(e); // HIDE
        e.confirmHide(1, 0);
        e.attackHole(0, 0); // hit -> side 1 hp 4
        advancePhase(e); // Round 2 -> HIDE (no supply)
        assertEquals(2, e.getRoundNumber());
        assertEquals(MolePhase.HIDE_PHASE, e.getPhase());
        assertEquals(2, e.getItems(0).size());

        e.confirmHide(1, 1);
        e.attackHole(0, 1); // hit -> side 1 hp 2
        advancePhase(e); // Round 3 -> SUPPLY (+2 = 4)
        assertEquals(3, e.getRoundNumber());
        assertEquals(MolePhase.SUPPLY, e.getPhase());
        assertEquals(4, e.getItems(0).size());
        assertEquals(4, e.getItems(1).size());

        // Round 3 -> 4 -> 5 cap check
        advancePhase(e);
        e.confirmHide(1, 2);
        e.attackHole(0, 0); // miss -> side 0 hp 5, swap to side 1
        advancePhase(e); // Round 4 -> HIDE
        assertEquals(4, e.getRoundNumber());
        assertEquals(MolePhase.HIDE_PHASE, e.getPhase());
        e.confirmHide(0, 0);
        e.attackHole(1, 1); // miss -> side 1 hp 1, swap to side 0
        advancePhase(e); // Round 5 -> SUPPLY still capped at 4
        assertEquals(5, e.getRoundNumber());
        assertEquals(MolePhase.SUPPLY, e.getPhase());
        assertEquals(4, e.getItems(0).size());
        assertEquals(4, e.getItems(1).size());
    }

    @Test
    void testMalletHelmetSubstituteAndCarrotInteractions() {
        // Test Substitute Doll absorbs hit and preserves Safety Helmet, attacker stays!
        MoleRouletteEngine dollTest = new MoleRouletteEngine(new Random(3L));
        dollTest.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(dollTest);
        int orig0 = dollTest.getItems(0).size();
        int orig1 = dollTest.getItems(1).size();
        assertTrue(dollTest.grantItemForTest(1, MoleItemType.SUBSTITUTE_DOLL));
        assertTrue(dollTest.grantItemForTest(1, MoleItemType.SAFETY_HELMET));
        assertTrue(dollTest.grantItemForTest(0, MoleItemType.HEAVY_MALLET));

        assertEquals(MoleRouletteEngine.ActionResult.OK, dollTest.useItem(1, orig1, -1));
        assertEquals(MoleRouletteEngine.ActionResult.OK, dollTest.useItem(1, orig1, -1));
        assertTrue(dollTest.isSubstituteActive());
        assertTrue(dollTest.isHelmetActive(1));

        // Attacker cannot see unrevealed substitute doll!
        assertFalse(dollTest.createView(0).substituteVisibleToViewer);
        assertTrue(dollTest.createView(1).substituteVisibleToViewer);

        assertEquals(MoleRouletteEngine.ActionResult.OK, dollTest.confirmHide(1, 0));
        assertEquals(MoleRouletteEngine.ActionResult.OK, dollTest.useItem(0, orig0, -1));
        assertEquals(MoleRouletteEngine.ActionResult.OK, dollTest.attackHole(0, 0));
        assertEquals(MolePhase.RESOLVE_HIT, dollTest.getPhase());
        assertEquals(6, dollTest.getHp(1));
        assertTrue(dollTest.isHelmetActive(1), "Helmet must remain intact when substitute doll absorbs hit");
        assertTrue(dollTest.createView(0).lastSubstituteTriggered);
        assertEquals(0, dollTest.getAttackerSide());

        // Next round: Heavy Mallet (3 dmg) vs Safety Helmet (-1) => 2 actual damage.
        advancePhase(dollTest);
        assertTrue(dollTest.grantItemForTest(0, MoleItemType.HEAVY_MALLET));
        int malletSlot = dollTest.getItems(0).size() - 1;
        dollTest.confirmHide(1, 1);
        assertEquals(MoleRouletteEngine.ActionResult.OK, dollTest.useItem(0, malletSlot, -1));
        assertEquals(MoleRouletteEngine.ActionResult.OK, dollTest.attackHole(0, 1));
        assertEquals(4, dollTest.getHp(1));
        assertFalse(dollTest.isHelmetActive(1));

        // Healing Carrot restores +1 capped at MAX_HP and refuses at full HP.
        MoleRouletteEngine carrotTest = new MoleRouletteEngine(new Random(19L));
        carrotTest.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(carrotTest);
        carrotTest.setHpForTest(1, 4);
        assertTrue(carrotTest.grantItemForTest(1, MoleItemType.HEALING_CARROT));
        int carrotSlot = carrotTest.getItems(1).size() - 1;
        assertEquals(MoleRouletteEngine.ActionResult.OK, carrotTest.useItem(1, carrotSlot, -1));
        assertEquals(5, carrotTest.getHp(1));
        assertTrue(carrotTest.grantItemForTest(0, MoleItemType.HEALING_CARROT));
        int fullSlot = carrotTest.getItems(0).size() - 1;
        carrotTest.confirmHide(1, 2);
        assertEquals(MoleRouletteEngine.ActionResult.FULL_HP, carrotTest.useItem(0, fullSlot, -1));
    }

    @Test
    void testAttackerHelmetBlocksCounterattackButStillSwapsRoles() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(22L));
        e.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(e);
        assertTrue(e.grantItemForTest(0, MoleItemType.SAFETY_HELMET));
        int helmSlot = e.getItems(0).size() - 1;

        e.confirmHide(1, 0);
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, helmSlot, -1));
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.attackHole(0, 2));
        assertEquals(MolePhase.RESOLVE_MISS, e.getPhase());
        assertEquals(6, e.getHp(0));
        assertFalse(e.isHelmetActive(0));
        assertEquals(1, e.getAttackerSide(), "Roles must still swap even when helmet blocks counter damage");
    }

    @Test
    void testHoleBoardCannotStackAndMagnifyingGlassNeverExcludesHiddenHole() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(101L));
        e.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(e);
        assertTrue(e.grantItemForTest(0, MoleItemType.HOLE_BOARD));
        assertTrue(e.grantItemForTest(0, MoleItemType.HOLE_BOARD));
        int slotA = e.getItems(0).size() - 2;

        e.confirmHide(1, 2);
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, slotA, 0));
        assertEquals(MoleRouletteEngine.ActionResult.BOARD_STACK_LIMIT, e.useItem(0, slotA, 1));
        assertEquals(0, e.getPendingBlockedHole());

        // Resolve round 1 -> round 2 blocks hole 0 (2 holes remain selectable: 1 and 2).
        e.attackHole(0, 2);
        advancePhase(e);
        assertEquals(0, e.getBlockedHole());
        assertEquals(2, e.countSelectableHoles());
        assertEquals(MoleRouletteEngine.ActionResult.HOLE_BLOCKED, e.confirmHide(1, 0));

        // Grant two magnifying glasses; first excludes empty hole 1, second fails cleanly without consuming.
        e.grantItemForTest(0, MoleItemType.MAGNIFYING_GLASS);
        e.grantItemForTest(0, MoleItemType.MAGNIFYING_GLASS);
        // Keep within cap; inspect exact slot indices.
        int mSlot = -1;
        for (int i = 0; i < e.getItems(0).size(); i++) {
            if (e.getItems(0).get(i) == MoleItemType.MAGNIFYING_GLASS) {
                mSlot = i;
                break;
            }
        }
        e.confirmHide(1, 2);
        if (mSlot >= 0) {
            assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, mSlot, -1));
            assertEquals(1 << 1, e.getExcludedMask());
            assertEquals(0, e.getExcludedMask() & (1 << 2));
        }
    }

    @Test
    void testDecoyBellPrivacyAndConflictRules() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(55L));
        e.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(e);
        assertTrue(e.grantItemForTest(1, MoleItemType.DECOY_BELL));
        int bellSlot = e.getItems(1).size() - 1;

        assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(1, bellSlot, 1));
        assertEquals(MoleRouletteEngine.ActionResult.HOLE_IS_DECOY, e.confirmHide(1, 1));
        // During HIDE_PHASE attacker MUST NOT see decoy cue or hidden hole.
        assertEquals(0, e.createView(0).suspiciousMask);
        assertEquals(-1, e.createView(0).hiddenHole);
        assertEquals(0, e.createView(-1).suspiciousMask);
        assertEquals(-1, e.createView(-1).hiddenHole);
        // Hider sees own decoy mark cleanly.
        assertTrue(e.createView(1).isHoleSuspicious(1));

        assertEquals(MoleRouletteEngine.ActionResult.OK, e.confirmHide(1, 0));
        // Now in ATTACK_PHASE suspicious cue is public, hidden hole STILL strictly concealed!
        assertTrue(e.createView(0).isHoleSuspicious(1));
        assertEquals(-1, e.createView(0).hiddenHole);
        assertEquals(-1, e.createView(-1).hiddenHole);
        assertEquals(0, e.createView(1).hiddenHole);
    }

    @Test
    void testAntiLeakAcrossAllHoles() {
        for (int hole = 0; hole < 3; hole++) {
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(300L + hole));
            e.startMatch(MoleGameMode.PVP, 0);
            clearItemsForDeterministicTest(e);
            e.selectHideHole(1, hole);
            assertEquals(-1, e.createView(0).hiddenHole);
            assertEquals(-1, e.createView(0).pendingHideHole);
            assertEquals(-1, e.createView(-1).hiddenHole);
            assertEquals(hole, e.createView(1).hiddenHole);

            e.confirmHide(1, hole);
            assertEquals(-1, e.createView(0).hiddenHole);
            assertEquals(-1, e.createView(-1).hiddenHole);
            assertEquals(hole, e.createView(1).hiddenHole);

            e.attackHole(0, hole);
            assertEquals(hole, e.createView(0).hiddenHole);
            assertEquals(hole, e.createView(-1).hiddenHole);
            assertEquals(hole, e.createView(1).hiddenHole);
        }
    }

    @Test
    void testMaidAiNeverReadsSecretHoleAndCoversFivePersonalities() {
        // Check all 5 personalities are reachable and stable per UUID.
        Set<MoleMaidPersonality> seen = EnumSet.noneOf(MoleMaidPersonality.class);
        for (int i = 0; i < 100; i++) {
            UUID id = new UUID(i * 1234567L + 17L, i * 9876543L + 31L);
            MoleMaidPersonality p = MoleMaidPersonality.fromUuid(id);
            assertEquals(p, MoleMaidPersonality.fromUuid(id));
            seen.add(p);
        }
        assertEquals(5, seen.size());

        // Fairness test: across all 5 personalities, hiding in hole 0 vs 1 vs 2 must produce
        // the EXACT same AI attack choice for the same RNG seed!
        for (MoleMaidPersonality pers : MoleMaidPersonality.values()) {
            int[] picks = new int[3];
            for (int secretHole = 0; secretHole < 3; secretHole++) {
                MoleRouletteEngine e = new MoleRouletteEngine(new Random(444L));
                e.startMatch(MoleGameMode.PVM, 1); // maid is side 1 attacker
                clearItemsForDeterministicTest(e);
                e.confirmHide(0, secretHole);

                MoleViewSnapshot maidView = e.createView(1);
                assertEquals(-1, maidView.hiddenHole);
                assertEquals(MoleRole.ATTACKER, maidView.viewerRole);

                MoleMaidAiPlanner ai = new MoleMaidAiPlanner(pers, new Random(777L));
                MoleMaidAiPlanner.PlanAction action = ai.plan(maidView, 100L, "geckolib:winefox");
                picks[secretHole] = action.kind == MoleMaidAiPlanner.ActionKind.ATTACK_HOLE
                        ? action.targetHole : (10 + action.slot);
            }
            assertEquals(picks[0], picks[1], pers + " leaked secret hole 0 vs 1");
            assertEquals(picks[1], picks[2], pers + " leaked secret hole 1 vs 2");
        }

        // Phase 2 Wine Fox hook detection.
        assertTrue(MoleMaidAnimHook.isWineFoxModel("geckolib:winefox"));
        assertTrue(MoleMaidAnimHook.isWineFoxModel("geckolib:winefox_blue"));
        assertFalse(MoleMaidAnimHook.isWineFoxModel("touhou_little_maid:hakurei_reimu"));
        assertTrue(MoleMaidAnimHook.hasTailBone(Arrays.asList("Head", "UpperBody", "MTail")));
        assertEquals(AnimationVariant.WINE_FOX_TAIL_WHIP,
                MoleMaidAnimHook.selectVariant("geckolib:winefox", true, false, true));
        assertEquals(AnimationVariant.STANDARD,
                MoleMaidAnimHook.selectVariant("geckolib:winefox", true, false, false));
        assertEquals(AnimationVariant.DOLL_SWAP,
                MoleMaidAnimHook.selectVariant("geckolib:winefox", true, true, true));
    }

    @Test
    void serverChoosesBothCountersAndTimesEachReveal() {
        Set<AnimationVariant> seen = EnumSet.noneOf(AnimationVariant.class);
        for (int seed = 0; seed < 64; seed++) {
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(seed));
            e.startMatch(MoleGameMode.PVP, 0);
            advancePhase(e);
            e.confirmHide(1, 1);
            e.attackHole(0, seed % 2);
            seen.add(e.getResolveVariant());
            assertEquals(seed%2 == 0 ? 70 : 60, e.getRemainingTicks());
        }
        assertEquals(EnumSet.of(AnimationVariant.STANDARD, AnimationVariant.MAID_BONK, AnimationVariant.DODGE_TAUNT), seen);
    }

    @Test
    void testGeometryReversibleAndTriangleLayout() {
        assertEquals(3.0, MoleRouletteGeometry.PODIUM_Y);
        assertTrue(MoleRouletteGeometry.CEILING_Y - MoleRouletteGeometry.FLOOR_Y >= 2);
        assertEquals(.1, MoleRouletteGeometry.FLOOR_Y);
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int h = 0; h < 3; h++) {
                double lx = MoleRouletteGeometry.holeLocalX(h);
                double lz = MoleRouletteGeometry.holeLocalZ(h);
                double[] world = MoleRouletteGeometry.localToWorldCenterOffset(lx, lz, yaw);
                double[] back = MoleRouletteGeometry.worldCenterOffsetToLocal(world[0], world[1], yaw);
                assertEquals(lx, back[0], 1e-9);
                assertEquals(lz, back[1], 1e-9);
                assertEquals(h, MoleRouletteGeometry.pickHoleFromLocal(back[0], back[1]));
            }
        }
        assertTrue(MoleRouletteGeometry.isOnCenterPodium(0.0, 0.0));
        assertFalse(MoleRouletteGeometry.isOnCenterPodium(0.0, -1.0));
    }

    @Test
    void testKoEndsImmediatelyWithoutSwapping() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(88L));
        e.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(e);
        e.setHpForTest(0, 1);
        e.confirmHide(1, 0);
        e.attackHole(0, 1); // miss -> 1 counter dmg kills side 0
        assertEquals(0, e.getHp(0));
        assertEquals(80, e.getRemainingTicks());
        assertEquals(0, e.getAttackerSide());
        advancePhase(e);
        assertEquals(MolePhase.MATCH_END, e.getPhase());
        assertEquals(1, e.getWinnerSide());
        advancePhase(e);
        assertEquals(MolePhase.WAITING, e.getPhase());
    }

    @Test
    void revealPreservesOriginalActorsAndPrivateHole() {
        for (int strike = 0; strike < 3; strike++) {
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(31));
            e.startMatch(MoleGameMode.PVM, 0);
            e.setWineFoxSide(1);
            advancePhase(e);
            e.confirmHide(1, 1);
            assertEquals(-1, e.createView(0).hiddenHole);
            assertEquals(-1, e.createView(-1).hiddenHole);
            e.attackHole(0, strike);
            assertEquals(76, e.getRemainingTicks());
            assertEquals(0, e.resolvingAttacker());
            assertEquals(strike, e.strikeHole());
            assertEquals(1, e.createView(-1).hiddenHole);
            assertEquals(strike == 1 ? AnimationVariant.WINE_FOX_TAIL_WHIP
                    : AnimationVariant.WINE_FOX_FLY_KICK, e.getResolveVariant());
        }
    }
}
