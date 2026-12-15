package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.card.CardSeats;
import io.github.hiroaaaa.ballsports.core.util.TableMaidLook;
import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class TableImmersionRefactorTest {

    @Test
    void cardSeatSwapPreservesTopDownView() {
        TableTopDownMath.State camState = new TableTopDownMath.State();
        camState.updateSession(true, 2, 12, 64, -8, 0);
        assertTrue(camState.toggle());
        camState.applyFocusDelta(0.25D, -0.15D);

        camState.onSameTableSeatChanged(2, 12, 64, -8, 1);
        assertTrue(camState.isSeated());
        assertTrue(camState.isEnabled(), "Seat swap while in top-down keeps top-down active");
        assertEquals(1, camState.seatIndex());
        assertEquals(0.0D, camState.focusX(), 1.0E-6D);
        assertEquals(0.0D, camState.focusZ(), 1.0E-6D);

        // Next session tick on swapped seat keeps top-down enabled instead of resetting
        camState.updateSession(true, 2, 12, 64, -8, 1);
        assertTrue(camState.isEnabled());
    }

    @Test
    void challengeCompleteSoundIsGloballyAbsentFromAllSourceAndResourceFiles() throws IOException {
        Path root = locateRepoRoot();
        String bannedField = "UI_TOAST_CHALLENGE" + "_COMPLETE";
        String bannedId = "ui.toast.challenge" + "_complete";
        List<String> hits = new ArrayList<>();
        String[] modules = {"common", "compat-maid", "forge"};
        for (int i = 0; i < modules.length; i++) {
            Path srcMain = root.resolve(modules[i]).resolve("src").resolve("main");
            if (!Files.exists(srcMain)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(srcMain)) {
                walk.filter(Files::isRegularFile).forEach(p -> {
                    String name = p.getFileName().toString();
                    if (!name.endsWith(".java") && !name.endsWith(".json")) {
                        return;
                    }
                    try {
                        String text = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                        if (text.contains(bannedField) || text.contains(bannedId)) {
                            hits.add(root.relativize(p).toString());
                        }
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
            }
        }
        assertTrue(hits.isEmpty(), "Found banned victory sound in: " + hits);
    }

    @Test
    void seatedMaidLookConvergesMonotonicallyWithoutNoddingOscillation() {
        float[] starts = {0.0F, -15.0F, 40.0F};
        for (int s = 0; s < starts.length; s++) {
            float pitch = starts[s];
            float target = TableMaidLook.DEFAULT_TABLE_PITCH_DEG;
            float prevDist = Math.abs(pitch - target);
            List<Float> tail = new ArrayList<>();
            for (int tick = 0; tick < 60; tick++) {
                pitch = TableMaidLook.stepPitch(pitch, target);
                float dist = Math.abs(pitch - target);
                assertTrue(dist <= prevDist + 1.0E-5F, "Pitch oscillated away from target on tick " + tick);
                prevDist = dist;
                if (tick >= 20) {
                    tail.add(Float.valueOf(pitch));
                }
            }
            assertTrue(pitch >= TableMaidLook.MIN_TABLE_PITCH_DEG && pitch <= TableMaidLook.MAX_TABLE_PITCH_DEG);
            float min = Float.MAX_VALUE;
            float max = -Float.MAX_VALUE;
            for (Float v : tail) {
                min = Math.min(min, v.floatValue());
                max = Math.max(max, v.floatValue());
            }
            assertTrue((max - min) <= 0.01F, "Residual nodding detected in last 40 ticks: " + (max - min));
        }

        // Yaw convergence across wrap boundary (-175 -> 175)
        float yaw = -175.0F;
        for (int tick = 0; tick < 10; tick++) {
            yaw = TableMaidLook.stepYaw(yaw, 175.0F);
        }
        assertEquals(175.0F, yaw, 0.01F);
    }

    @Test
    void preciseSeatPickingRespectsClickedSeatAndAssignsNonZeroHost() {
        // 1. Explicit clicked seat (e.g. Mahjong side block)
        boolean[] occ = {false, true, false, false};
        TableSeatPicker.Result sit3 = TableSeatPicker.pickExplicitSeat(3, occ);
        assertEquals(TableSeatPicker.Status.SIT, sit3.status);
        assertEquals(3, sit3.seatIndex);

        TableSeatPicker.Result hitOccupied1 = TableSeatPicker.pickExplicitSeat(1, occ);
        assertEquals(TableSeatPicker.Status.OCCUPIED, hitOccupied1.status);
        assertEquals(1, hitOccupied1.seatIndex);

        // 2. Hit-position picking across 4-seat Mahjong layout (must never jump to seat 0 when clicking seat 1..3 side)
        double[] mx = {0.5, 2.2, 0.5, -1.2};
        double[] mz = {2.2, 0.5, -1.2, 0.5};
        TableSeatPicker.Result nearSeat3 = TableSeatPicker.pickByHitPosition(
                -1.1D, 0.5D, 0.5D, 0.5D, 0.5D, 2.0D, mx, mz, occ, 0.30D);
        assertEquals(TableSeatPicker.Status.SIT, nearSeat3.status);
        assertEquals(3, nearSeat3.seatIndex);

        TableSeatPicker.Result nearOccupiedSeat1 = TableSeatPicker.pickByHitPosition(
                2.0D, 0.5D, 0.5D, 0.5D, 0.5D, 2.0D, mx, mz, occ, 0.30D);
        assertEquals(TableSeatPicker.Status.OCCUPIED, nearOccupiedSeat1.status);
        assertEquals(1, nearOccupiedSeat1.seatIndex);

        // Full table reports FULL
        boolean[] allOcc = {true, true, true, true};
        assertEquals(TableSeatPicker.Status.FULL, TableSeatPicker.pickExplicitSeat(2, allOcc).status);
        assertEquals(TableSeatPicker.Status.FULL,
                TableSeatPicker.pickByHitPosition(0.5D, 2.0D, 0.5D, 0.5D, 0.5D, 2.0D, mx, mz, allOcc, 0.30D).status);

        // 3. First human sitting directly in non-0 seat becomes host on CardSeats
        UUID p3 = UUID.randomUUID();
        CardSeats cardSeats = new CardSeats();
        UUID[] cardOwners = new UUID[]{null, null, null, p3};
        cardSeats.recordJoin(p3);
        CardSeats.Transfer ct = cardSeats.reconcile(cardOwners, 4, 0);
        assertEquals(p3, ct.current);
        assertTrue(cardSeats.isHost(p3));
    }

    private static Path locateRepoRoot() {
        Path cur = Paths.get("").toAbsolutePath();
        while (cur != null) {
            if (Files.exists(cur.resolve("settings.gradle")) || Files.exists(cur.resolve("AGENTS.md"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        return Paths.get("").toAbsolutePath();
    }
}
