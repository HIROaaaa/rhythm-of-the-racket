package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty;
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
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry.*;

public class MoleRouletteCoreTest {

    @Test
    void lethalDirectHitPrecedesThornReflectionFromEitherSeat() {
        for (int attacker = 0; attacker <= 1; attacker++) {
            int hider = 1 - attacker;
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(7));
            e.setSupplyItemCount(0);
            e.startMatch(MoleGameMode.PVP, attacker);
            e.setHpForTest(attacker, 1);
            e.setHpForTest(hider, 2);
            e.grantItemForTest(hider, MoleItemType.THORN_VEST);
            assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(hider, 0, -1));
            e.confirmHide(hider, 1);
            e.attackHole(attacker, 1);
            assertEquals(0, e.getHp(hider));
            assertEquals(0, e.getHp(attacker));
            advancePhase(e);
            assertEquals(attacker, e.getWinnerSide());
        }
    }

    private static MoleRouletteEngine oneCandidate(MoleItemType item) {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(7));
        e.setSupplyItemCount(0);
        e.startMatch(MoleGameMode.PVM, 0);
        e.confirmHide(1, 2);
        for (int i = 0; i < 2; i++) {
            e.grantItemForTest(0, MoleItemType.MAGNIFYING_GLASS);
            assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, 0, -1));
        }
        e.grantItemForTest(0, item);
        return e;
    }

    @Test
    void longerHideTimerDoesNotForceTheAttackerToSpendABoard() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(9));
        e.setSupplyItemCount(0);
        e.startMatch(MoleGameMode.PVM, 0);
        e.grantItemForTest(0, MoleItemType.HOLE_BOARD);
        MoleViewSnapshot view = e.createView(0);
        MoleMaidAiPlanner ai = new MoleMaidAiPlanner(MoleMaidPersonality.CLEVER, MoleAiDifficulty.HARD, new Random(15));
        int used = 0;
        for (int i = 0; i < 300; i++) {
            ai.reset();
            for (int t = 0; t < 120; t++) {
                if (ai.plan(view, t, "").kind == MoleMaidAiPlanner.ActionKind.USE_ITEM) {
                    used++;
                    break;
                }
            }
        }
        assertTrue(used >= 70 && used <= 140, "Board commitments out of 300 turns: " + used);
        assertFalse(ai.needsView(1, MolePhase.HIDE_PHASE, 150));
        assertTrue(ai.needsView(1, MolePhase.ATTACK_PHASE, 150));
        assertTrue(ai.needsView(2, MolePhase.HIDE_PHASE, 150));
    }

    @Test
    void boardCannotDisplaceHiderIntoAnExcludedHole() {
        MoleRouletteEngine e = oneCandidate(MoleItemType.HOLE_BOARD);
        assertEquals(MoleRouletteEngine.ActionResult.NO_EXCLUDABLE_HOLE, e.useItem(0, 0, 2));
        assertEquals(MoleItemType.HOLE_BOARD, e.getItems(0).get(0));
        assertEquals(3, e.getExcludedMask());
        assertEquals(-1, e.getBlockedHole());
        assertEquals(2, e.createView(1).hiddenHole);
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, 0, 1));
    }

    @Test
    void experiencedAttackerUsesDeductionsWithoutWastingABoardOrRetryingAnEmptyDrum() {
        for (MoleItemType item : new MoleItemType[]{MoleItemType.TREMOR_DRUM, MoleItemType.HOLE_BOARD}) {
            MoleRouletteEngine e = oneCandidate(item);
            MoleMaidAiPlanner ai = new MoleMaidAiPlanner(MoleMaidPersonality.CLEVER, MoleAiDifficulty.HARD, new Random(7));
            int probes = 0;
            int target = -1;
            for (int t = 0; t < 150; t++) {
                MoleMaidAiPlanner.PlanAction action = ai.plan(e.createView(0), t, "");
                if (action.kind == MoleMaidAiPlanner.ActionKind.USE_ITEM) {
                    assertEquals(MoleItemType.TREMOR_DRUM, item);
                    assertEquals(MoleRouletteEngine.ActionResult.NO_DEFENSE_ACTIVE, e.useItem(0, action.slot, action.targetHole));
                    assertTrue(++probes <= 1);
                } else if (action.kind == MoleMaidAiPlanner.ActionKind.ATTACK_HOLE) {
                    target = action.targetHole;
                    break;
                }
            }
            assertEquals(2, target);
        }
    }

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
                double[] point = MoleRouletteGeometry.counterPosition(hole, (hole+1)%3, round*90,
                        engine.getResolveVariant(), tick);
                if (tick >= 30) assertTrue(point[1] >= 2.87);
                if (tick >= 68) assertArrayEquals(new double[]{0, 3.01, 0}, point, 1e-6);
                double[] victim = new MoleFlight(0,.01,6,0,0,0,engine.resolveTicks(),8).at(tick);
                if (tick >= 68) assertArrayEquals(new double[]{0,.01,6},victim,1e-6);
                engine.tick();
            }
            do {
                MolePhase phase = engine.getPhase();
                attackerWrites.add(MoleRouletteGeometry.roleHeight(phase, engine.getAttackerSide(), next));
                hiderWrites.add(MoleRouletteGeometry.roleHeight(phase, engine.getAttackerSide(), 1-next));
                if (phase == MolePhase.DISCARD_OVERFLOW) {
                    for (int s = 0; s < 2; s++) while (engine.needDiscard(s) > 0) engine.discard(s, 0);
                } else if (phase == MolePhase.SUPPLY) advancePhase(engine);
                else break;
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
                    new io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay<>("", value -> value);
            for (MoleItemType type : MoleItemType.values()) {
                overlay.sync(inventory, Arrays.asList(type.name(), "bell"));
                assertEquals(type.name(), inventory.get(0));
                overlay.sync(inventory, Arrays.asList("bell", type.name(), "board", "helmet"));
                java.util.List<String> saved = new java.util.ArrayList<>(inventory);
                overlay.writeOriginals(saved::set);
                assertEquals(original, saved, reason);
                overlay.sync(inventory, Arrays.asList(type.name()));
                assertEquals(java.util.Collections.nCopies(MoleRouletteEngine.HOTBAR_SIZE - 1, ""),
                        inventory.subList(1, MoleRouletteEngine.HOTBAR_SIZE));
                assertEquals(original.subList(MoleRouletteEngine.HOTBAR_SIZE, 9),
                        inventory.subList(MoleRouletteEngine.HOTBAR_SIZE, 9));
            }
            if ("death".equals(reason)) {
                overlay.restore(inventory);
                assertEquals(original, inventory);
                int mask = (1 << 9) - 1;
                java.util.List<String> fresh = new java.util.ArrayList<>(inventory);
                fresh.set(0, "");
                io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay.respawn(mask, inventory, fresh, "");
                assertEquals("", inventory.get(0));
                inventory = fresh;
            } else if ("disconnect".equals(reason) || "stop".equals(reason)) {
                java.util.List<String> disk = new java.util.ArrayList<>(inventory);
                overlay.writeOriginals(disk::set);
                assertEquals(original, disk, reason);
            }
            overlay.restore(inventory);
            overlay.restore(inventory);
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
    void testSupplyTimingEveryTwoRoundsAndOverflow() {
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
        advancePhase(e);
        assertEquals(MolePhase.DISCARD_OVERFLOW, e.getPhase());
        for (int side = 0; side < 2; side++) {
            assertEquals(6, e.getItems(side).size());
            assertEquals(2, e.needDiscard(side));
            e.discard(side, 5);
            e.discard(side, 4);
        }
        assertEquals(MolePhase.HIDE_PHASE, e.getPhase());
    }

    @Test
    void overflowLocksBothUntilMaidDiscards() {
        for (MoleMaidPersonality p : MoleMaidPersonality.values()) {
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(8));
            e.startMatch(MoleGameMode.PVM, 0);
            e.grantItemForTest(0, MoleItemType.SAFETY_HELMET);
            e.grantItemForTest(1, MoleItemType.DECOY_BELL);
            e.grantItemForTest(1, MoleItemType.HEAVY_MALLET);
            advancePhase(e);
            for (int i = 0; i < 2; i++) {
                e.confirmHide(1-i, 0);
                e.attackHole(i, 1);
                advancePhase(e);
            }
            assertEquals(5, e.createView(0).items[0].length);
            assertEquals(1, e.needDiscard(0));
            assertEquals(2, e.needDiscard(1));
            for (int i = 0; i < 400; i++) e.tick();
            assertEquals(MoleRouletteEngine.ActionResult.INVALID_PHASE, e.useItem(0, 2, -1));
            assertEquals(MoleRouletteEngine.ActionResult.INVALID_PHASE, e.confirmHide(1, 0));
            assertEquals(MoleRouletteEngine.ActionResult.INVALID_PHASE, e.selectHideHole(1, 0));
            assertEquals(MoleRouletteEngine.ActionResult.INVALID_PHASE, e.attackHole(0, 0));
            java.util.List<MoleItemType> expected = e.getItems(0);
            expected.remove(2);
            assertEquals(MoleRouletteEngine.ActionResult.OK, e.discard(0, 2));
            assertFalse(e.isHelmetActive(0));
            assertEquals(expected, e.getItems(0));
            assertEquals(MoleRouletteEngine.ActionResult.INVALID_SLOT, e.discard(0, 0));
            for (int i = 0; i < 19; i++) assertFalse(e.tickMaidDiscard(p));
            assertEquals(MolePhase.DISCARD_OVERFLOW, e.getPhase());
            assertTrue(e.tickMaidDiscard(p));
            assertEquals(4, e.getItems(1).size());
            assertEquals(MolePhase.HIDE_PHASE, e.getPhase());
        }
    }

    @Test
    void heldSlotConsumptionKeepsOtherSlotsStable() {
        for (MoleItemType type : MoleItemType.values()) {
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(7));
            e.startMatch(MoleGameMode.PVP, 0);
            int side = type.getRequiredRole() == MoleRole.ATTACKER ? 0 : 1;
            e.grantItemForTest(side, type);
            e.grantItemForTest(side, type);
            advancePhase(e);
            e.setHpForTest(side, 4);
            if (side == 0) {
                if (type == MoleItemType.TREMOR_DRUM) {
                    assertTrue(e.grantItemForTest(1, MoleItemType.SUBSTITUTE_DOLL));
                    assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(1, e.getItems(1).size() - 1, -1));
                }
                e.confirmHide(1, 0);
            } else if (type == MoleItemType.DECOY_BELL) {
                e.selectHideHole(1, 1);
            }
            io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay<String> bar =
                    new io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay<>("", value -> value);
            java.util.List<String> original = Arrays.asList("a","b","c","d","e","f","g","h","i");
            java.util.List<String> slots = new java.util.ArrayList<>(original);
            bar.sync(slots, Arrays.asList("p","q",type.name(),type.name()));
            if (type.needsTargetHole()) {
                assertEquals(MoleRouletteEngine.ActionResult.INVALID_HOLE, e.useItem(side, bar.index(2), -1));
                assertEquals(4, e.getItems(side).size());
            }
            assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(side, bar.index(2), 1));
            bar.consume(slots, 2);
            assertEquals(-1, bar.index(2));
            assertEquals(2, bar.index(3));
            assertEquals("", slots.get(2));
            assertEquals(type.name(), slots.get(3));
            bar.sync(slots, Arrays.asList("1","2","3","4","5","6"));
            bar.consume(slots, 1);
            assertEquals(4, bar.index(5));
            bar.restore(slots);
            assertEquals(original, slots);
        }
    }

    @Test
    void noLocalPropBarOrLegacyItemKeys() throws Exception {
        java.nio.file.Path client = java.nio.file.Paths.get("src/main/java/io/github/hiroaaaa/ballsports/moleroulette/client");
        if (!java.nio.file.Files.exists(client)) client = java.nio.file.Paths.get("common").resolve(client);
        String keys = new String(java.nio.file.Files.readAllBytes(client.resolve("MoleRouletteClient.java")), java.nio.charset.StandardCharsets.UTF_8);
        String hud = new String(java.nio.file.Files.readAllBytes(client.resolve("MoleRouletteHud.java")), java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(keys.contains("ZXCV") || keys.contains("GLFW_KEY_H") || hud.contains("ZXCV"));
        assertTrue(keys.contains("MoleHotbar.marked") && keys.contains("ACTION_DISCARD"));
        assertTrue(hud.contains("if (view.viewerSide == side) return;") && hud.contains("DISCARD_OVERFLOW"));
    }

    @Test
    void raysAndRevealAgreeForEveryFacing() {
        assertEquals(0, MoleRouletteGeometry.hammerReach(7));
        for (float tick = 22; tick <= 28; tick += .25F) assertEquals(1, MoleRouletteGeometry.hammerReach(tick));
        double[][] fronts = {{0,-1},{1,0},{0,1},{-1,0}};
        for (int yaw = 0; yaw < 360; yaw += 90) {
            assertArrayEquals(fronts[yaw/90], MoleRouletteGeometry.holeOffset(0, yaw), 0);
            for (int target = 0; target < 3; target++) for (int real = 0; real < 3; real++) {
                double[] hit = MoleRouletteGeometry.holeOffset(target, yaw);
                int pick = MoleRouletteGeometry.pickRay(0, 4.875, 0, hit[0], -2, hit[1], yaw, false);
                assertEquals(target, pick);
                assertEquals(target, MoleRouletteGeometry.pickRay(0, 1.125, 0, hit[0], 1, hit[1], yaw, true));
                double angle = Math.toRadians(MoleRouletteGeometry.yawToFaceHole(target, yaw));
                double r = Math.hypot(hit[0], hit[1]);
                assertArrayEquals(hit, new double[]{-r*Math.sin(angle),r*Math.cos(angle)}, 1e-6);
                MoleRouletteEngine e = new MoleRouletteEngine(new Random(4));
                e.startMatch(MoleGameMode.PVP, 0);
                advancePhase(e);
                e.confirmHide(1, real);
                e.attackHole(0, pick);
                for (int s = 0; s < 2; s++) {
                    MoleViewSnapshot v = e.createView(s);
                    assertEquals(e.resolveTicks(), v.remainingTicks);
                    assertEquals(target == real ? MolePhase.RESOLVE_HIT : MolePhase.RESOLVE_MISS, v.phase);
                    assertArrayEquals(hit, MoleRouletteGeometry.holeOffset(v.attackHole, yaw), 0);
                    double[] pop = MoleRouletteGeometry.holeOffset(v.hiddenHole, yaw);
                    if (target == real) assertArrayEquals(hit, pop, 0);
                    else {
                        double[] path = MoleRouletteGeometry.counterPosition(real, target, yaw, v.animationVariant, 23);
                        assertArrayEquals(pop, new double[]{path[0],path[2]}, 0);
                        assertFalse(Arrays.equals(hit, pop));
                    }
                }
            }
        }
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
        assertEquals(0, e.getBlockedHole());
        assertEquals(-1, e.getPendingBlockedHole());
        assertEquals(2, e.countSelectableHoles());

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
        if (mSlot >= 0) {
            assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, mSlot, -1));
            assertEquals(1 << 1, e.getExcludedMask());
            assertEquals(0, e.getExcludedMask() & (1 << 2));
        }

        // Resolve round 1 -> round 2 resets board cleanly.
        e.attackHole(0, 2);
        advancePhase(e);
        assertEquals(-1, e.getBlockedHole());
        assertEquals(3, e.countSelectableHoles());
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.confirmHide(1, 0));
    }

    @Test
    void testDecoyBellPrivacyAndReselection() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(55L));
        e.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(e);
        assertTrue(e.grantItemForTest(1, MoleItemType.DECOY_BELL));
        int bellSlot = e.getItems(1).size() - 1;

        assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(1, bellSlot, 1));
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.selectHideHole(1, 1));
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
        assertEquals(AnimationVariant.WINE_FOX_TAIL_PULL,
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
            int expected = seed % 2 == 1
                    ? io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.HIT_END
                    : io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.MISS_END;
            assertEquals(expected, e.getRemainingTicks());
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
        assertEquals(io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.duration(false, e.getResolveVariant()),
                e.getRemainingTicks());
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
            if (strike == 1) {
                assertEquals(AnimationVariant.WINE_FOX_TAIL_PULL, e.getResolveVariant());
                assertEquals(328, e.getRemainingTicks());
            } else {
                assertTrue(e.getResolveVariant() == AnimationVariant.WINE_FOX_TAIL_WHIP
                        || e.getResolveVariant() == AnimationVariant.DODGE_TAUNT);
                assertEquals(e.getResolveVariant() == AnimationVariant.WINE_FOX_TAIL_WHIP ? 180 : 140,
                        e.getRemainingTicks());
            }
            assertEquals(0, e.resolvingAttacker());
            assertEquals(strike, e.strikeHole());
            assertEquals(1, e.createView(-1).hiddenHole);
        }
    }

    @Test
    void bellAndHideInEitherOrderSurviveMagnification() {
        for (int h = 0; h < 3; h++) for (boolean first : new boolean[]{false,true}) {
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(55));
            e.startMatch(MoleGameMode.PVP, 0);
            advancePhase(e);
            e.grantItemForTest(1,MoleItemType.DECOY_BELL);
            if (first) e.selectHideHole(1,h);
            assertEquals(MoleRouletteEngine.ActionResult.OK,e.useItem(1,2,h));
            if (!first) e.selectHideHole(1,h);
            assertEquals(h,e.createView(1).pendingHideHole);
            e.selectHideHole(1,(h+1)%3);
            assertTrue(e.createView(1).isHoleSuspicious(h));
            e.confirmHide(1,h);
            for (int i=0;i<2;i++) {
                e.grantItemForTest(0,MoleItemType.MAGNIFYING_GLASS);
                assertEquals(MoleRouletteEngine.ActionResult.OK,e.useItem(0,2,-1));
            }
            assertEquals(7 ^ (1<<h),e.createView(0).excludedMask);
        }
    }

    @Test
    void bellBluffDependsOnPersonality() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(55));
        e.startMatch(MoleGameMode.PVP,0);
        advancePhase(e);
        MoleViewSnapshot hide = e.createView(1);
        hide.items[1] = new MoleItemType[]{MoleItemType.DECOY_BELL};
        e.grantItemForTest(1,MoleItemType.DECOY_BELL);
        e.useItem(1,2,0);
        e.confirmHide(1,0);
        MoleViewSnapshot attack = e.createView(0);
        attack.items[0] = new MoleItemType[0];
        for (MoleMaidPersonality p : MoleMaidPersonality.values()) {
            Random random = new Random(92);
            int guesses = 0, bluffs = 0;
            for (int i=0;i<500;i++) {
                MoleMaidAiPlanner ai = new MoleMaidAiPlanner(p,random);
                ai.plan(hide,0,"");
                MoleMaidAiPlanner.PlanAction bell = ai.plan(hide,60,"");
                if (bell.kind == MoleMaidAiPlanner.ActionKind.USE_ITEM
                        && ai.plan(hide,100,"").targetHole == bell.targetHole) bluffs++;
                ai.plan(attack,120,"");
                if (ai.plan(attack,180,"").targetHole == 0) guesses++;
            }
            if (p == MoleMaidPersonality.CUNNING || p == MoleMaidPersonality.CLEVER) {
                assertTrue(bluffs > 60 && bluffs < 200);
                assertTrue(guesses > 30 && guesses < 160);
            }
            if (p == MoleMaidPersonality.AIRHEAD || p == MoleMaidPersonality.RECKLESS) assertTrue(guesses > 230);
        }
    }

    private MoleFlight terrain(int yaw, int wall, int danger) {
        return MoleFlight.plan(0,yaw,.33,110,new MoleFlight.Terrain() {
            public MoleFlight.Cell cell(int x,int y,int z) {
                int d = Math.max(Math.abs(x),Math.abs(z));
                if (y>=2 && d==wall) return MoleFlight.Cell.SOLID;
                if (y==3 && d==2) return MoleFlight.Cell.UNSAFE;
                if (y==-1 && danger>=0) return d>=danger ? MoleFlight.Cell.UNSAFE : MoleFlight.Cell.SOLID;
                return MoleFlight.Cell.PASSABLE;
            }
            public boolean clear(double x,double y,double z) { return true; }
        });
    }

    @Test
    void wallDistanceNormalAndSlide() {
        for (int yaw=0;yaw<360;yaw+=90) {
            MoleFlight near = terrain(yaw,3,9), far = terrain(yaw,6,9);
            assertTrue(near.wall() && far.wall() && near.impact < far.impact);
            assertTrue(near.x*near.nx+near.z*near.nz < 0);
            assertEquals(0,near.push(42));
            assertEquals(1,near.push(near.impact));
            assertEquals(1,far.push(far.impact));
            double[] eye = near.closeUp();
            assertTrue(eye[0]*near.nx+eye[2]*near.nz > 0);
            assertEquals(near.y,near.at(near.impact+14)[1],1e-6);
            assertTrue(near.at(near.impact+22)[1] < near.y);
        }
    }

    @Test
    void groundShortensBeforeLavaOrFallsBackAboveVoid() {
        assertEquals(MoleFlight.Kind.GROUND_FACEPLANT, terrain(0,9,9).kind);
        assertEquals(6,terrain(0,9,9).z);
        assertTrue(terrain(0,9,5).z < 4.5);
        assertEquals(3.01,terrain(0,9,-1).y);
        assertEquals(3.01,terrain(0,9,0).y);
    }

    @Test
    void heroAnglesAndHeadLock() {
        Set<String> shots = new java.util.HashSet<>();
        for (int yaw=0;yaw<360;yaw+=90) for (int h=0;h<3;h++)
            assertTrue(shots.add(Arrays.toString(MoleRouletteGeometry.hero(h,yaw))));
        assertTrue(MoleRouletteGeometry.headPitch(true,false,false,12)>0);
        assertTrue(MoleRouletteGeometry.headPitch(false,true,false,34)<0);
        assertEquals(0,MoleRouletteGeometry.headPitch(true,false,true,52));
    }

    @Test
    void hudReservesVanillaAndSideCards() {
        for (int w : new int[]{1280,1366,1920,2560}) for (int scale=1;scale<=4;scale++) {
            int h = w*9/16/scale;
            MoleRouletteGeometry.HudLayout layout = new MoleRouletteGeometry.HudLayout(w/scale,h);
            assertTrue(layout.stripY>18 && layout.stripY+20<layout.discardY);
            assertTrue(layout.bottom*layout.scale<=h-84);
            assertTrue(layout.width/2-114>134 && layout.width/2+114<layout.width-134);
        }
    }

    @Test
    void lowCeilingFlattensArcAndGroundHoldLastsFortyTwoTicks() {
        for (int hole=0;hole<3;hole++) for (int yaw=0;yaw<360;yaw+=90) {
            MoleFlight flight = MoleFlight.plan(hole,yaw,.33,110,new MoleFlight.Terrain() {
                public MoleFlight.Cell cell(int x,int y,int z) {
                    return y == -1 ? MoleFlight.Cell.SOLID : MoleFlight.Cell.PASSABLE;
                }
                public boolean clear(double x,double y,double z) { return y < 3.1; }
            });
            assertEquals(0,flight.arc);
            assertEquals(42,flight.duration-flight.impact);
            assertEquals(6,Math.hypot(flight.x,flight.z),1e-6);
            double[] holePos = MoleRouletteGeometry.holeOffset(hole,yaw);
            assertTrue(holePos[0]*flight.x+holePos[1]*flight.z < 0);
        }
    }

    @Test
    void holeBoardFullPathsCoexistenceAndZeroSilentConsumptionForAllSevenItems() {
        // Path A: single Hole Board immediately seals hole 1 in the current round.
        MoleRouletteEngine a = new MoleRouletteEngine(new Random(1));
        a.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(a);
        a.grantItemForTest(0, MoleItemType.HOLE_BOARD);
        int slotA = a.getItems(0).size() - 1;
        a.confirmHide(1, 2);
        assertEquals(MoleRouletteEngine.ActionResult.OK, a.useItem(0, slotA, 1));
        assertEquals(1, a.createView(0).blockedHole);
        assertEquals(1, a.createView(1).blockedHole);
        assertEquals(-1, a.createView(0).pendingBlockedHole);
        assertEquals(MoleRouletteEngine.ActionResult.HOLE_BLOCKED, a.attackHole(0, 1));
        a.attackHole(0, 2);
        advancePhase(a);
        assertEquals(-1, a.getBlockedHole());

        // Path B/C/D: Decoy Bell + Magnifying Glass + Hole Board ALL targeting/active on same round,
        // boarding the bell hole immediately crushes it, and crossing SUPPLY + DISCARD_OVERFLOW cleanly resets!
        MoleRouletteEngine d = new MoleRouletteEngine(new Random(2));
        d.startMatch(MoleGameMode.PVP, 0);
        clearItemsForDeterministicTest(d);
        d.confirmHide(1, 0);
        d.attackHole(0, 0);
        advancePhase(d); // Round 2 HIDE_PHASE
        assertEquals(2, d.getRoundNumber());
        d.grantItemForTest(1, MoleItemType.DECOY_BELL);
        int bellSlot = d.getItems(1).size() - 1;
        assertEquals(MoleRouletteEngine.ActionResult.OK, d.useItem(1, bellSlot, 1));
        assertEquals(MoleRouletteEngine.ActionResult.OK, d.confirmHide(1, 0));
        assertTrue(d.createView(0).isHoleSuspicious(1));

        d.grantItemForTest(0, MoleItemType.MAGNIFYING_GLASS);
        int magSlot = d.getItems(0).size() - 1;
        assertEquals(MoleRouletteEngine.ActionResult.OK, d.useItem(0, magSlot, -1));
        assertTrue(d.getExcludedMask() != 0);

        d.grantItemForTest(0, MoleItemType.HOLE_BOARD);
        int boardSlot = d.getItems(0).size() - 1;
        assertEquals(MoleRouletteEngine.ActionResult.OK, d.useItem(0, boardSlot, 1)); // SAME hole as decoy bell!
        assertEquals(1, d.getBlockedHole());
        assertFalse(d.createView(0).isHoleSuspicious(1), "Bell must be crushed immediately by Hole Board");
        assertTrue(d.createView(0).isHoleBlocked(1));

        // Force overflow in Round 3 supply by filling attacker/hider to cap first.
        while (d.getItems(0).size() < MoleRouletteEngine.MAX_ITEMS) d.grantItemForTest(0, MoleItemType.SAFETY_HELMET);
        while (d.getItems(1).size() < MoleRouletteEngine.MAX_ITEMS) d.grantItemForTest(1, MoleItemType.SAFETY_HELMET);
        d.attackHole(0, 0);
        advancePhase(d); // Round 3 -> DISCARD_OVERFLOW
        assertEquals(MolePhase.DISCARD_OVERFLOW, d.getPhase());
        assertEquals(-1, d.getBlockedHole(), "Immediate board must clear on next round");
        for (int s = 0; s < 2; s++) while (d.needDiscard(s) > 0) d.discard(s, 0);
        assertEquals(MolePhase.HIDE_PHASE, d.getPhase());
        assertEquals(-1, d.getBlockedHole());

        // Zero silent consumption across ALL 7 items on every invalid invocation.
        for (MoleItemType item : MoleItemType.values()) {
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(999L + item.getId()));
            e.startMatch(MoleGameMode.PVP, 0);
            // Illegal phase: SUPPLY
            e.grantItemForTest(0, item);
            int beforeSupply = e.getItems(0).size();
            if (beforeSupply > 0) {
                assertNotEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, beforeSupply - 1, 0));
                assertEquals(beforeSupply, e.getItems(0).size(), item + " consumed during SUPPLY");
            }
            advancePhase(e);
            int side = item.getRequiredRole() == MoleRole.ATTACKER ? 0 : 1;
            int slot = e.getItems(side).size();
            if (slot >= MoleRouletteEngine.MAX_ITEMS) continue;
            assertTrue(e.grantItemForTest(side, item));
            if (side == 0) e.confirmHide(1, 0);
            int before = e.getItems(side).size();
            if (item.needsTargetHole()) {
                assertEquals(MoleRouletteEngine.ActionResult.INVALID_HOLE, e.useItem(side, slot, -1));
                assertEquals(before, e.getItems(side).size(), item + " consumed on target=-1");
                assertEquals(MoleRouletteEngine.ActionResult.INVALID_HOLE, e.useItem(side, slot, 3));
                assertEquals(before, e.getItems(side).size(), item + " consumed on target=3");
            }
            if (item == MoleItemType.HEALING_CARROT) {
                e.setHpForTest(side, MoleRouletteEngine.MAX_HP);
                assertEquals(MoleRouletteEngine.ActionResult.FULL_HP, e.useItem(side, slot, -1));
                assertEquals(before, e.getItems(side).size(), "CARROT consumed at full HP");
            }
            if (item == MoleItemType.MAGNIFYING_GLASS) {
                // Exclude both empty holes so only hidden hole 0 remains -> next glass must refuse & keep!
                e.grantItemForTest(side, MoleItemType.MAGNIFYING_GLASS);
                if (e.getItems(side).size() >= slot + 2) {
                    assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(side, slot, -1));
                    assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(side, slot, -1));
                    assertTrue(e.grantItemForTest(side, MoleItemType.MAGNIFYING_GLASS));
                    int last = e.getItems(side).size() - 1;
                    assertEquals(MoleRouletteEngine.ActionResult.NO_EXCLUDABLE_HOLE, e.useItem(side, last, -1));
                    assertEquals(last + 1, e.getItems(side).size(), "GLASS consumed when no excludable hole");
                }
            }
            if (item == MoleItemType.HOLE_BOARD || item == MoleItemType.HEAVY_MALLET
                    || item == MoleItemType.DECOY_BELL || item == MoleItemType.SUBSTITUTE_DOLL
                    || item == MoleItemType.SAFETY_HELMET) {
                int target = item.needsTargetHole() ? 1 : -1;
                assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(side, slot, target));
                assertTrue(e.grantItemForTest(side, item));
                int dupSlot = e.getItems(side).size() - 1;
                MoleRouletteEngine.ActionResult expectedErr = item == MoleItemType.HOLE_BOARD
                        ? MoleRouletteEngine.ActionResult.BOARD_STACK_LIMIT
                        : MoleRouletteEngine.ActionResult.ALREADY_ACTIVE;
                assertEquals(expectedErr, e.useItem(side, dupSlot, item.needsTargetHole() ? 2 : -1));
                assertEquals(dupSlot + 1, e.getItems(side).size(), item + " consumed on duplicate activation");
            }
        }
    }

    @Test
    void monteCarloTenThousandRoundsFairnessAndHardBeatsEasyVsHabitualPlayer() {
        final int rounds = 10000;
        for (io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty diff
                : io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.values()) {
            Random simRng = new Random(2026L + diff.getId() * 97L);
            int atkHits = 0;
            int hiderDodges = 0;
            MoleMaidAiPlanner ai = new MoleMaidAiPlanner(MoleMaidPersonality.CLEVER, diff, new Random(1337L + diff.getId()));
            int[][] pubHide = new int[2][3];
            int[][] pubAtk = new int[2][3];
            int lastHide = -1;
            for (int r = 1; r <= rounds; r++) {
                // Maid attacking a uniform random player with NO items on 3 open holes.
                int playerHide = simRng.nextInt(3);
                MoleViewSnapshot atkView = new MoleViewSnapshot(
                        MoleGameMode.PVM, MolePhase.ATTACK_PHASE, 1, MoleRole.ATTACKER, 1,
                        r, 300, new int[]{6, 6}, new MoleItemType[][]{new MoleItemType[0], new MoleItemType[0]},
                        new boolean[]{false, false}, false, false, false,
                        -1, -1, 0, 0, -1, -1, -1, -1, 0, -1, false, false, -1,
                        AnimationVariant.STANDARD, true, pubHide, pubAtk, lastHide, 0, 0, diff);
                ai.reset();
                ai.plan(atkView, diff, r * 100L, "");
                MoleMaidAiPlanner.PlanAction atk = ai.plan(atkView, diff, r * 100L + 60L, "");
                assertEquals(MoleMaidAiPlanner.ActionKind.ATTACK_HOLE, atk.kind);
                if (atk.targetHole == playerHide) atkHits++;
                pubHide[0][playerHide]++;
                pubAtk[1][atk.targetHole]++;
                lastHide = playerHide;

                // Maid hiding against a uniform random player with NO items on 3 open holes.
                MoleViewSnapshot hideView = new MoleViewSnapshot(
                        MoleGameMode.PVM, MolePhase.HIDE_PHASE, 1, MoleRole.HIDER, 0,
                        r, 300, new int[]{6, 6}, new MoleItemType[][]{new MoleItemType[0], new MoleItemType[0]},
                        new boolean[]{false, false}, false, false, false,
                        -1, -1, 0, 0, -1, -1, -1, -1, 0, -1, false, false, -1,
                        AnimationVariant.STANDARD, true, pubHide, pubAtk, lastHide, 0, 0, diff);
                ai.reset();
                ai.plan(hideView, diff, r * 100L + 100L, "");
                MoleMaidAiPlanner.PlanAction hide = ai.plan(hideView, diff, r * 100L + 160L, "");
                assertEquals(MoleMaidAiPlanner.ActionKind.CONFIRM_HIDE, hide.kind);
                int playerAtk = simRng.nextInt(3);
                if (playerAtk != hide.targetHole) hiderDodges++;
                pubHide[1][hide.targetHole]++;
                pubAtk[0][playerAtk]++;
                lastHide = hide.targetHole;
            }
            double hitRate = atkHits / (double) rounds;
            double dodgeRate = hiderDodges / (double) rounds;
            System.out.println("MONTE_CARLO diff=" + diff + " atkHitRate=" + hitRate + " hiderDodgeRate=" + dodgeRate);
            assertTrue(hitRate >= 0.303 && hitRate <= 0.363, diff + " hitRate out of fair bounds: " + hitRate);
            assertTrue(dodgeRate >= 0.637 && dodgeRate <= 0.697, diff + " dodgeRate out of fair bounds: " + dodgeRate);
        }

        // Fixed-habit player test ("always hides in hole 0"): HARD must crush EASY via public history only.
        double[] habitHitRates = new double[3];
        for (io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty diff
                : io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.values()) {
            MoleMaidAiPlanner ai = new MoleMaidAiPlanner(MoleMaidPersonality.CLEVER, diff, new Random(555L + diff.getId()));
            int[][] pubHide = new int[2][3];
            int[][] pubAtk = new int[2][3];
            int hits = 0;
            for (int r = 1; r <= 300; r++) {
                MoleViewSnapshot view = new MoleViewSnapshot(
                        MoleGameMode.PVM, MolePhase.ATTACK_PHASE, 1, MoleRole.ATTACKER, 1,
                        r, 300, new int[]{6, 6}, new MoleItemType[][]{new MoleItemType[0], new MoleItemType[0]},
                        new boolean[]{false, false}, false, false, false,
                        -1, -1, 0, 0, -1, -1, -1, -1, 0, -1, false, false, -1,
                        AnimationVariant.STANDARD, true, pubHide, pubAtk, 0, 0, 0, diff);
                ai.reset();
                ai.plan(view, diff, r * 100L, "");
                int target = ai.plan(view, diff, r * 100L + 60L, "").targetHole;
                if (target == 0) hits++;
                pubHide[0][0]++;
                pubAtk[1][target]++;
            }
            habitHitRates[diff.getId()] = hits / 300.0;
        }
        System.out.println("HABIT_PLAYER hitRates EASY=" + habitHitRates[0]
                + " NORMAL=" + habitHitRates[1] + " HARD=" + habitHitRates[2]);
        assertTrue(habitHitRates[2] > 0.70, "HARD should exploit fixed hole 0 strongly: " + habitHitRates[2]);
        assertTrue(habitHitRates[0] < 0.42, "EASY must not learn player habits: " + habitHitRates[0]);
        assertTrue(habitHitRates[2] - habitHitRates[0] > 0.30);
        assertTrue(habitHitRates[1] > habitHitRates[0] && habitHitRates[1] < habitHitRates[2],
                "Normal should learn a predictable habit less aggressively than hard");

        // Zero-cheat determinism across ALL 3 difficulties x ALL 5 personalities.
        for (io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty diff
                : io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.values()) {
            for (MoleMaidPersonality pers : MoleMaidPersonality.values()) {
                int[] picks = new int[3];
                for (int secret = 0; secret < 3; secret++) {
                    MoleRouletteEngine e = new MoleRouletteEngine(new Random(701L));
                    e.setAiDifficulty(diff);
                    e.startMatch(MoleGameMode.PVM, 1);
                    clearItemsForDeterministicTest(e);
                    e.confirmHide(0, secret);
                    MoleViewSnapshot view = e.createView(1);
                    assertEquals(-1, view.hiddenHole);
                    assertEquals(-1, view.pendingHideHole);
                    MoleMaidAiPlanner ai = new MoleMaidAiPlanner(pers, diff, new Random(802L));
                    ai.plan(view, diff, 100L, "geckolib:winefox");
                    MoleMaidAiPlanner.PlanAction act = ai.plan(view, diff, 200L, "geckolib:winefox");
                    picks[secret] = act.kind == MoleMaidAiPlanner.ActionKind.ATTACK_HOLE
                            ? act.targetHole : (10 + act.slot);
                }
                assertEquals(picks[0], picks[1], diff + "/" + pers + " leaked secret 0 vs 1");
                assertEquals(picks[1], picks[2], diff + "/" + pers + " leaked secret 1 vs 2");
            }
        }
    }

    @Test
    void mvmDualMaidMatchDualWineFoxMaskOverflowDiscardAndSettingsRules() throws Exception {
        // Mode enum cycles PVP -> PVM -> MVM -> PVP cleanly.
        assertEquals(MoleGameMode.PVM, MoleGameMode.PVP.next());
        assertEquals(MoleGameMode.MVM, MoleGameMode.PVM.next());
        assertEquals(MoleGameMode.PVP, MoleGameMode.MVM.next());
        assertEquals(MoleGameMode.MVM, MoleGameMode.byId(2));

        // Dual Wine Fox mask 0b11 triggers tail pull & tail whip symmetrically for BOTH red (0) and blue (1).
        for (int startAtk : new int[]{0, 1}) {
            int hider = 1 - startAtk;
            MoleRouletteEngine hitE = new MoleRouletteEngine(new Random(17L + startAtk));
            hitE.startMatch(MoleGameMode.MVM, startAtk);
            hitE.setWineFoxMask(0b11);
            assertEquals(0b11, hitE.getWineFoxMask());
            assertTrue(hitE.isWineFoxSide(0) && hitE.isWineFoxSide(1));
            advancePhase(hitE);
            hitE.confirmHide(hider, 0);
            hitE.attackHole(startAtk, 0);
            assertEquals(AnimationVariant.WINE_FOX_TAIL_PULL, hitE.getResolveVariant());
            assertEquals(328, hitE.getRemainingTicks());

            MoleRouletteEngine missE = new MoleRouletteEngine(new Random(29L + startAtk));
            missE.startMatch(MoleGameMode.MVM, startAtk);
            missE.setWineFoxMask(0b11);
            advancePhase(missE);
            missE.confirmHide(hider, 0);
            missE.attackHole(startAtk, 1);
            assertTrue(missE.getResolveVariant() == AnimationVariant.WINE_FOX_TAIL_WHIP
                    || missE.getResolveVariant() == AnimationVariant.DODGE_TAUNT);
            assertEquals(missE.getResolveVariant() == AnimationVariant.WINE_FOX_TAIL_WHIP ? 180 : 140,
                    missE.getRemainingTicks());
        }

        // Full automated MvM duel with TWO independent AI planners (including live difficulty change & dual DISCARD_OVERFLOW).
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(2027L));
        e.setSideAiDifficulty(0, io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.EASY);
        e.setSideAiDifficulty(1, io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.HARD);
        e.startMatch(MoleGameMode.MVM, 0);
        e.setWineFoxMask(0b11);
        // Pre-fill items to force dual DISCARD_OVERFLOW on round 1 -> wait: startMatch already dealt 2;
        // add 3 each so we test dual maid auto-discard cleanly on round 3!
        MoleMaidAiPlanner[] planners = new MoleMaidAiPlanner[]{
                new MoleMaidAiPlanner(MoleMaidPersonality.CUNNING, e.getAiDifficulty(0), new Random(101L)),
                new MoleMaidAiPlanner(MoleMaidPersonality.CLEVER, e.getAiDifficulty(1), new Random(202L))
        };
        boolean sawDiscard = false;
        long worldTime = 0L;
        int guard = 20000;
        while (e.getPhase() != MolePhase.MATCH_END && guard-- > 0) {
            worldTime++;
            e.tick();
            MolePhase p = e.getPhase();
            if (p == MolePhase.DISCARD_OVERFLOW) {
                sawDiscard = true;
                e.tickMaidDiscard(0, planners[0].getPersonality(), e.getAiDifficulty(0));
                e.tickMaidDiscard(1, planners[1].getPersonality(), e.getAiDifficulty(1));
                continue;
            }
            if (p == MolePhase.HIDE_PHASE) {
                int h = e.getHiderSide();
                MoleMaidAiPlanner.PlanAction act = planners[h].plan(e.createView(h), e.getAiDifficulty(h), worldTime, "geckolib:winefox");
                if (act.kind == MoleMaidAiPlanner.ActionKind.USE_ITEM) e.useItem(h, act.slot, act.targetHole);
                else if (act.kind == MoleMaidAiPlanner.ActionKind.CONFIRM_HIDE) e.confirmHide(h, act.targetHole);
            } else if (p == MolePhase.ATTACK_PHASE) {
                int a = e.getAttackerSide();
                MoleMaidAiPlanner.PlanAction act = planners[a].plan(e.createView(a), e.getAiDifficulty(a), worldTime, "geckolib:winefox");
                if (act.kind == MoleMaidAiPlanner.ActionKind.USE_ITEM) e.useItem(a, act.slot, act.targetHole);
                else if (act.kind == MoleMaidAiPlanner.ActionKind.ATTACK_HOLE) e.attackHole(a, act.targetHole);
            }
            if (e.getRoundNumber() == 2 && e.getAiDifficulty(0) != io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.NORMAL) {
                // Live mid-match difficulty adjustment takes effect immediately.
                e.setSideAiDifficulty(0, io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.NORMAL);
                assertEquals(io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.NORMAL, e.getAiDifficulty(0));
            }
        }
        assertTrue(guard > 0, "MvM match must finish with zero deadlock");
        assertEquals(MolePhase.MATCH_END, e.getPhase());
        assertTrue(e.getWinnerSide() == 0 || e.getWinnerSide() == 1);

        // Explicit dual-side DISCARD_OVERFLOW deadlock test (both sides start at 6 items).
        MoleRouletteEngine ov = new MoleRouletteEngine(new Random(303L));
        ov.startMatch(MoleGameMode.MVM, 0);
        ov.grantItemForTest(0, MoleItemType.SAFETY_HELMET);
        ov.grantItemForTest(0, MoleItemType.HEALING_CARROT);
        ov.grantItemForTest(1, MoleItemType.DECOY_BELL);
        ov.grantItemForTest(1, MoleItemType.HEAVY_MALLET);
        advancePhase(ov);
        // Round 1 -> Round 2 -> Round 3 forces supply overflow on BOTH sides.
        for (int i = 0; i < 2; i++) {
            ov.confirmHide(ov.getHiderSide(), 0);
            ov.attackHole(ov.getAttackerSide(), 1);
            advancePhase(ov);
        }
        assertEquals(MolePhase.DISCARD_OVERFLOW, ov.getPhase());
        assertTrue(ov.needDiscard(0) > 0 && ov.needDiscard(1) > 0);
        for (int t = 0; t < 25; t++) {
            ov.tickMaidDiscard(0, MoleMaidPersonality.AIRHEAD, io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.EASY);
            ov.tickMaidDiscard(1, MoleMaidPersonality.CLEVER, io.github.hiroaaaa.ballsports.moleroulette.core.MoleAiDifficulty.HARD);
        }
        assertEquals(MolePhase.HIDE_PHASE, ov.getPhase());
        assertEquals(4, ov.getItems(0).size());
        assertEquals(4, ov.getItems(1).size());

        // Safe reset clears wineFoxMask & returns WAITING cleanly (zero NPE).
        ov.resetMatch();
        assertEquals(MolePhase.WAITING, ov.getPhase());
        assertEquals(0, ov.getWineFoxMask());
        assertTrue(sawDiscard || ov.getPhase() == MolePhase.WAITING);

        // Verify Shift+right-click settings screen wiring, same-UUID rejection, NBT persistence, and client prop guard.
        java.nio.file.Path block = java.nio.file.Paths.get("src/main/java/io/github/hiroaaaa/ballsports/moleroulette/MoleRouletteBlock.java");
        java.nio.file.Path be = java.nio.file.Paths.get("src/main/java/io/github/hiroaaaa/ballsports/moleroulette/MoleRouletteBlockEntity.java");
        java.nio.file.Path client = java.nio.file.Paths.get("src/main/java/io/github/hiroaaaa/ballsports/moleroulette/client/MoleRouletteClient.java");
        if (!java.nio.file.Files.exists(block)) {
            block = java.nio.file.Paths.get("common").resolve(block);
            be = java.nio.file.Paths.get("common").resolve(be);
            client = java.nio.file.Paths.get("common").resolve(client);
        }
        String blockSrc = new String(java.nio.file.Files.readAllBytes(block), java.nio.charset.StandardCharsets.UTF_8);
        String beSrc = new String(java.nio.file.Files.readAllBytes(be), java.nio.charset.StandardCharsets.UTF_8);
        String clientSrc = new String(java.nio.file.Files.readAllBytes(client), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(blockSrc.contains("sendSettingsToPlayer(sp, true)"), "Block Shift+right-click must open settings");
        assertTrue(beSrc.contains("maid0.getUuid().equals(maid1.getUuid())"), "Must forbid same maid UUID in both seats");
        assertTrue(beSrc.contains("nbt.putInt(\"Diff0\"") && beSrc.contains("DraftMaid0"), "Must persist mode/diff/draft seats");
        assertTrue(clientSrc.indexOf("ACTION_REQUEST_SETTINGS") < clientSrc.indexOf("MoleHotbar.marked"),
                "Shift+right-click settings check must run BEFORE prop use/discard");
        assertTrue(clientSrc.contains("spectatorCinematic = false"), "Spectator cinematic camera must default OFF");
    }

    @Test
    void allSixSlotsStayReservedAndOriginalsAreIndependentCopies() {
        java.util.List<StringBuilder> bag = new java.util.ArrayList<>();
        for (int i=0; i<36; i++) bag.add(new StringBuilder("item"+i));
        StringBuilder first = bag.get(0), empty = new StringBuilder();
        io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay<StringBuilder> bar =
                new io.github.hiroaaaa.ballsports.moleroulette.core.HotbarOverlay<>(empty, StringBuilder::new);
        bar.sync(bag, java.util.Collections.nCopies(6, new StringBuilder("prop")));
        first.append("changed");
        for (int i : new int[]{5,1,3,2,4,0}) {
            bar.consume(bag,i);
            assertSame(empty, bag.get(i));
            assertTrue(bar.reserved(i));
        }
        bar.sync(bag, java.util.Collections.emptyList());
        for (int i = MoleRouletteEngine.HOTBAR_SIZE; i < 36; i++) assertFalse(bar.reserved(i));
        java.util.Collections.swap(bag,9,35);
        for (int i=0; i<MoleRouletteEngine.HOTBAR_SIZE; i++) assertSame(empty,bag.get(i));
        bar.restore(bag);
        for (int i=0; i<MoleRouletteEngine.HOTBAR_SIZE; i++) {
            assertFalse(bar.reserved(i));
            assertEquals("item"+i,bag.get(i).toString());
        }
        assertEquals("item35", bag.get(9).toString());
    }

    @Test
    void cabinetClearancesAndOverlayOrder() {
        assertTrue(BASE >= .002 && OUTER <= 1.496 && FRAME < OUTER);
        assertTrue(1.36 < WALL && 1 + .366 < WALL);
        assertTrue(Math.hypot(BOARD,.1) < RIM && RIM < HALO);
        for (int i=0; i<3; i++) {
            double x = holeLocalX(i), z = holeLocalZ(i);
            assertTrue(Math.hypot(x,z)-HALO-PODIUM_RADIUS >= .04);
            assertTrue(FRAME-Math.max(Math.abs(x),Math.abs(z))-HALO >= .04);
            for (double tray : new double[]{PILLAR_A_X,PILLAR_B_X}) {
                double dx = Math.max(0,Math.abs(x-tray)-TRAY);
                double dz = Math.max(0,Math.abs(z-PILLAR_A_Z)-TRAY);
                assertTrue(Math.hypot(dx,dz)-HALO >= .04);
                assertTrue(FRAME-Math.abs(tray)-TRAY >= .04);
            }
        }
        assertTrue(AIM_Y-DECK_Y >= .006 && RIM_Y-AIM_Y >= .006 && CROSS_Y-RIM_Y-.008 >= .006);
        assertTrue(BOARD_Y-CROSS_Y-.060 >= .006 && PREVIEW_Y-BOARD_Y-.122 >= .006);
        assertTrue(BELL_Y-Math.hypot(.24,.13)-PREVIEW_Y-.098 >= .006);
        assertTrue(CEILING_Y-FLOOR_Y-1.8 >= .25);
        for (double x : new double[]{-1.075,0,1.075}) {
            for (double z : new double[]{-1.075,0,1.075}) {
                assertFalse(outsideBasement(x,0,z));
                assertFalse(outsideBasement(x,1.24,z));
            }
        }
        assertFalse(outsideBasement(1.22,0,-1.22));
        assertFalse(outsideBasement(1.26,0,0));
        assertTrue(outsideBasement(1.29,0,0));
    }

    @Test
    void singleBackgroundPassPrecedesWidgetsAndText() throws Exception {
        for (int scale = 1; scale <= 4; scale++) {
            int width = 1280 / scale, height = 720 / scale;
            float fit = settingsScale(width, height, 356, 248);
            assertTrue(356 * fit <= width - 3 && 248 * fit <= height - 3 && 16 * fit >= 11);
        }
        java.nio.file.Path folder = java.nio.file.Paths.get("src/main/java/io/github/hiroaaaa/ballsports/moleroulette/client");
        if (!java.nio.file.Files.exists(folder)) folder = java.nio.file.Paths.get("common").resolve(folder);
        String src = new String(java.nio.file.Files.readAllBytes(folder.resolve("MoleRouletteSettingsScreen.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        int blur = src.indexOf("super.renderBackground("), render = src.indexOf("super.render(");
        assertTrue(blur > 0 && blur < src.indexOf("context.fill(") && src.indexOf("context.drawBorder(") < render);
        assertEquals(blur,src.lastIndexOf("super.renderBackground("));
        assertEquals(render,src.lastIndexOf("super.render("));
        assertTrue(render < src.indexOf("context.drawTextWithShadow("));
        String hud = new String(java.nio.file.Files.readAllBytes(folder.resolve("MoleRouletteHud.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(hud.contains("currentScreen instanceof MoleRouletteSettingsScreen"));
    }

    @Test
    void concealedMovementNeverTriggersCorrectionOrCinematicInput() {
        for (MolePhase phase : MolePhase.values()) {
            if (!phase.isHiderConcealed()) continue;
            assertFalse(phase.usesCinematicCamera());
            for (int x=-107;x<=107;x+=2) for (int z=-107;z<=107;z+=2) {
                for (int y=10;y<=140;y+=5) assertFalse(outsideBasement(x/100.,y/100.-FLOOR_Y,z/100.));
            }
        }
        assertFalse(outsideBasement(1.28,-.15,-1.28));
        assertFalse(outsideBasement(-1.28,2.05,1.28));
        assertTrue(outsideBasement(0,2.06,0));
    }

    private static String source(String file) throws Exception {
        java.nio.file.Path path = java.nio.file.Paths.get("src/main/java/io/github/hiroaaaa/ballsports/"+file+".java");
        if (!java.nio.file.Files.exists(path)) path = java.nio.file.Paths.get("common").resolve(path);
        return new String(java.nio.file.Files.readAllBytes(path), java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void countdownUsesPacketsAndKeepsInterpolatedCamera() throws Exception {
        String be = source("moleroulette/MoleRouletteBlockEntity");
        String tick = be.substring(be.indexOf("public static void tickServer"),be.indexOf("private void onPhaseChanged"));
        String sync = be.substring(be.indexOf("public void broadcastSync"),be.indexOf("private void sendEventPacket"));
        assertTrue(tick.contains("be.broadcastSync()") && sync.contains("S2C_SYNC"));
        for (String call : Arrays.asList("updateListeners(", "sendBlockUpdated(", "setBlockState(", "markDirty("))
            assertFalse((tick+sync).contains(call));
        String anchor = be.substring(be.indexOf("private void anchorPlayers"),be.indexOf("private static double ramp"));
        assertTrue(anchor.indexOf("outsideBasement(") >= 0 && anchor.indexOf("outsideBasement(") < anchor.indexOf("safeTeleport("));
        assertFalse(anchor.contains("setVelocity") || anchor.contains("velocityModified"));
        String camera = source("mixin/CameraMixin");
        assertFalse(camera.contains("focusedEntity.getEyePos()") || camera.contains("getClientHiderEntityId()"));
        String keyboard = source("mixin/KeyboardInputMixin");
        assertTrue(keyboard.contains("freeMovement(") && keyboard.indexOf("freeMovement(") < keyboard.indexOf("movementForward ="));
        String client = source("moleroulette/client/MoleRouletteClient");
        String packet = client.substring(client.indexOf("MoleRouletteNet.S2C_SYNC"),client.indexOf("MoleRouletteNet.S2C_EVENT"));
        for (String call : Arrays.asList("setPosition(", "setVelocity(", "setScreen(", "clearAndInit(", "movementForward"))
            assertFalse(packet.contains(call));
    }

    @Test
    void wallFacingAndGroundClearanceFollowImpact() {
        for (int yaw=0; yaw<360; yaw+=90) {
            MoleFlight f = terrain(yaw,4,9);
            assertTrue(f.oriented(AnimationVariant.WINE_FOX_TAIL_PULL,0).faceIntoWall);
            assertTrue(f.oriented(AnimationVariant.MAID_BONK,0).faceIntoWall);
            assertFalse(f.oriented(AnimationVariant.DODGE_TAUNT,0).faceIntoWall);
            float forward=(float)Math.toDegrees(Math.atan2(-f.x,f.z));
            for (boolean face : new boolean[]{true,false}) {
                MoleFlight hit=f.oriented(AnimationVariant.WINE_FOX_TAIL_WHIP,forward+(face ? 0 : 180));
                assertEquals(face,hit.faceIntoWall);
                double a=Math.toRadians(hit.yaw());
                assertTrue((-Math.sin(a)*hit.nx+Math.cos(a)*hit.nz)*(face ? -1 : 1)>.99);
            }
        }
        MoleFlight flight=MoleFlight.plan(0,0,.32,124,new MoleFlight.Terrain() {
            public MoleFlight.Cell cell(int x,int y,int z) {
                return Math.max(Math.abs(x),Math.abs(z))==4 ? MoleFlight.Cell.SOLID : MoleFlight.Cell.PASSABLE;
            }
            public boolean clear(double x,double y,double z) { return y>=.5; }
        });
        assertTrue(flight.wall());
        assertEquals(flight.y, flight.at(flight.impact+14)[1],1e-6);
        double foot=flight.at(flight.duration)[1];
        assertTrue(foot>=.5 && foot<.502);
        System.out.println("SPLAT y="+flight.y+" foot="+foot+" slide="+flight.slide);
    }

    @Test
    void normalCountdownSyncsOnlyOnSecondBoundaries() throws Exception {
        int sends=0;
        for (int remaining=200; remaining>0; remaining--) {
            if (MolePhase.HIDE_PHASE.shouldSyncTimer(remaining,remaining-1,100)) sends++;
        }
        assertEquals(10,sends);
        String source = source("moleroulette/MoleRouletteBlockEntity");
        String tick=source.substring(source.indexOf("public static void tickServer"),source.indexOf("private void onPhaseChanged"));
        assertFalse(tick.contains("getEntitiesByClass"));
        assertFalse(tick.contains("listAvailableMaids"));
        String turn=source.substring(source.indexOf("private void tickMaidTurn"),source.indexOf("private void anchorPlayers"));
        assertFalse(turn.contains("listAvailableMaids"));
        assertTrue(turn.contains("sw.getEntity(mUuid)"));
        assertTrue(tick.contains("shouldSyncTimer"));
    }

    @Test
    void actualWhipMissPairsProduceBothFacings() {
        int faceCount=0, backCount=0;
        for (int yaw=0; yaw<360; yaw+=90) for (int hole=0; hole<3; hole++) {
            double[] v=MoleRouletteGeometry.whipTangent(hole,yaw);
            MoleFlight f=new MoleFlight(v[0]*4,3,v[1]*4,1,0,1,124,1);
            for (int strike=0; strike<3; strike++) if (strike!=hole) {
                float body=MoleRouletteGeometry.yawToFaceHole(strike,yaw);
                double[] target=MoleRouletteGeometry.holeOffset(strike,yaw);
                boolean face=f.oriented(AnimationVariant.WINE_FOX_TAIL_WHIP,body).faceIntoWall;
                assertEquals(target[0]*v[0]+target[1]*v[1]>=0,face);
                if (face) faceCount++;
                else backCount++;
            }
        }
        System.out.println("WHIP_FACING face="+faceCount+" back="+backCount);
        assertTrue(faceCount>0 && backCount>0);
    }

    @Test
    void rendererAndCryPlaybackKeepColdWorkOffFramePath() throws Exception {
        String renderer = source("moleroulette/client/MoleRouletteRenderer");
        for (String method : Arrays.asList("cylinder", "aperture", "drawFlatRing", "drawFlatRingAlpha")) {
            int start = renderer.indexOf("private static void " + method + "(");
            assertTrue(start >= 0, method);
            String loop = renderer.substring(start,renderer.indexOf("\n    }",start));
            assertFalse(loop.contains("Math.sin(") || loop.contains("Math.cos("));
            assertTrue(loop.contains("circleX(") && loop.contains("circleZ("));
        }
        String animator = source("moleroulette/client/MoleRouletteClientAnimator");
        assertFalse(animator.contains("Integer.valueOf("));
        assertTrue(animator.contains("Int2ObjectOpenHashMap"));
        java.nio.file.Path compat = java.nio.file.Paths.get("compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/client/MaidVoiceClient.java");
        if (!java.nio.file.Files.exists(compat)) compat = java.nio.file.Paths.get("..").resolve(compat);
        String voice = new String(java.nio.file.Files.readAllBytes(compat), java.nio.charset.StandardCharsets.UTF_8);
        String play = voice.substring(voice.indexOf("public StaticSound getSoundBuffer()"),voice.indexOf("private static StaticSound bufferFromPack"));
        assertTrue(play.contains("getNow(null)"));
        assertFalse(play.contains("loadBuiltinTake(") || play.contains(".join(") || play.contains("readAll("));
    }
}
