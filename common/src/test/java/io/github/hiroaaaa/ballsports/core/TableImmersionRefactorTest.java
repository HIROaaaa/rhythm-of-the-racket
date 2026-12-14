package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.card.CardSeats;
import io.github.hiroaaaa.ballsports.core.util.TableMaidLook;
import io.github.hiroaaaa.ballsports.core.util.TableSeatPicker;
import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoard;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoardPicking;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSelectionHelper;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeats;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class TableImmersionRefactorTest {

    @Test
    void xiangqiSeatSwapRotatesYaw180AndPreservesTopDownView() {
        for (Direction facing : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            float yaw0 = TableTopDownMath.xiangqiSeatFacingYaw(facing.getOffsetX(), facing.getOffsetZ(), 0);
            float yaw1 = TableTopDownMath.xiangqiSeatFacingYaw(facing.getOffsetX(), facing.getOffsetZ(), 1);
            assertEquals(180.0F, Math.abs(TableTopDownMath.normalizeYaw(yaw1 - yaw0)), 1.0E-3F);
        }

        TableTopDownMath.State camState = new TableTopDownMath.State();
        camState.updateSession(true, 3, 12, 64, -8, 0);
        assertTrue(camState.toggle());
        camState.applyFocusDelta(0.25D, -0.15D);

        camState.onSameTableSeatChanged(3, 12, 64, -8, 1);
        assertTrue(camState.isSeated());
        assertTrue(camState.isEnabled(), "Seat swap while in top-down keeps top-down active");
        assertEquals(1, camState.seatIndex());
        assertEquals(0.0D, camState.focusX(), 1.0E-6D);
        assertEquals(0.0D, camState.focusZ(), 1.0E-6D);

        // Next session tick on swapped seat keeps top-down enabled instead of resetting
        camState.updateSession(true, 3, 12, 64, -8, 1);
        assertTrue(camState.isEnabled());
    }

    @Test
    void xiangqiCompactTableDimensionsAndRayPickingAndLegroomAreValid() {
        assertTrue(XiangqiVfx.BOARD_WIDTH < 1.05D && XiangqiVfx.BOARD_DEPTH < 1.15D);
        assertTrue(XiangqiVfx.TABLE_WIDTH <= 1.40D && XiangqiVfx.TABLE_DEPTH <= 1.45D);
        assertTrue(XiangqiVfx.TABLE_HEIGHT >= 0.50D && XiangqiVfx.TABLE_HEIGHT <= 0.54D);
        assertTrue(XiangqiVfx.BOARD_SURFACE_Y >= XiangqiVfx.TABLE_HEIGHT + 0.007D);
        assertTrue(XiangqiVfx.BOARD_GRID_Y > XiangqiVfx.BOARD_SURFACE_Y);
        assertTrue(XiangqiVfx.BOARD_TOP_Y > XiangqiVfx.BOARD_GRID_Y);
        assertTrue(XiangqiSeatEntity.INITIAL_LOOK_PITCH >= 38.0F && XiangqiSeatEntity.INITIAL_LOOK_PITCH <= 45.0F);

        double legroom = XiangqiSeatEntity.SEAT_RADIUS - (XiangqiVfx.TABLE_DEPTH * 0.5D);
        assertTrue(legroom >= 0.42D, "Chair must stay comfortably spaced from tabletop rim: " + legroom);

        int tx = 20;
        int ty = 64;
        int tz = 30;
        for (Direction facing : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            float topDownYaw = TableTopDownMath.xiangqiSeatFacingYaw(facing.getOffsetX(), facing.getOffsetZ(), 0);
            TableTopDownMath.Pose overhead = TableTopDownMath.computeTopDownPose(
                    tx + 0.5D, ty + XiangqiVfx.BOARD_TOP_Y, tz + 0.5D, topDownYaw,
                    TableTopDownMath.XIANGQI_DESIRED_HEIGHT, Double.POSITIVE_INFINITY,
                    TableTopDownMath.DEFAULT_CEILING_MARGIN,
                    TableTopDownMath.XIANGQI_BASE_PITCH, 0.06D, 0.0D, 0.0D, true);

            for (int row = 0; row < XiangqiBoard.ROWS; row++) {
                for (int col = 0; col < XiangqiBoard.COLS; col++) {
                    double[] wp = XiangqiVfx.boardCellWorldPos(tx, ty, tz, facing, col, row);
                    double ox = Math.abs(wp[0] - (tx + 0.5D));
                    double oz = Math.abs(wp[2] - (tz + 0.5D));
                    assertTrue(ox < XiangqiVfx.TABLE_WIDTH * 0.52D && oz < XiangqiVfx.TABLE_DEPTH * 0.52D);

                    // 1. Seated first-person eye ray directly toward intersection center
                    double eyeX = (tx + 0.5D) - facing.getOffsetX() * XiangqiSeatEntity.SEAT_RADIUS;
                    double eyeY = ty + XiangqiSeatEntity.SEAT_Y_OFFSET + 1.12D;
                    double eyeZ = (tz + 0.5D) - facing.getOffsetZ() * XiangqiSeatEntity.SEAT_RADIUS;
                    int[] pickedFp = XiangqiBoardPicking.pickCellFromRay(
                            eyeX, eyeY, eyeZ,
                            wp[0] - eyeX, (ty + XiangqiBoardPicking.PICK_PLANE_Y_OFFSET) - eyeY, wp[2] - eyeZ,
                            tx, ty, tz, facing);
                    assertNotNull(pickedFp);
                    assertEquals(col, pickedFp[0]);
                    assertEquals(row, pickedFp[1]);

                    // 2. Overhead U-key camera ray toward exact intersection
                    int[] pickedTop = XiangqiBoardPicking.pickCellFromRay(
                            overhead.x, overhead.y, overhead.z,
                            wp[0] - overhead.x, (ty + XiangqiBoardPicking.PICK_PLANE_Y_OFFSET) - overhead.y, wp[2] - overhead.z,
                            tx, ty, tz, facing);
                    assertNotNull(pickedTop);
                    assertEquals(col, pickedTop[0]);
                    assertEquals(row, pickedTop[1]);
                }
            }
        }
    }

    @Test
    void xiangqiRightClickEdgeLatchAndServerDebouncePreventDoubleToggle() {
        // Client rising-edge latch: held right button never fires twice until released
        XiangqiSelectionHelper.ClickEdgeLatch latch = new XiangqiSelectionHelper.ClickEdgeLatch();
        assertTrue(latch.tryConsumePress(), "First press edge must consume cleanly");
        assertTrue(latch.isLatched());
        assertFalse(latch.tryConsumePress(), "Same-tick / held repeat must not re-fire");
        latch.updateKeyState(true);
        assertFalse(latch.tryConsumePress(), "Still held -> must stay latched");
        latch.updateKeyState(false);
        assertFalse(latch.isLatched());
        assertTrue(latch.tryConsumePress(), "After release, next press edge works again");

        // Server debounce: duplicate ACT_SELECT within <= 4 ticks on newly lifted piece stays lifted
        assertTrue(XiangqiSelectionHelper.shouldIgnoreDuplicateDeselect(0, 1, 2, 0, 1, 2, 100L, 100L));
        assertTrue(XiangqiSelectionHelper.shouldIgnoreDuplicateDeselect(0, 1, 2, 0, 1, 2, 100L, 104L));
        assertFalse(XiangqiSelectionHelper.shouldIgnoreDuplicateDeselect(0, 1, 2, 0, 1, 2, 100L, 105L));
        assertFalse(XiangqiSelectionHelper.shouldIgnoreDuplicateDeselect(0, 1, 2, 0, 4, 3, 100L, 101L));
    }

    @Test
    void xiangqiBoardTextureHasHighContrastGridLinesAndPiecesExist() throws IOException {
        Path root = locateRepoRoot();
        Path xqTexDir = root.resolve("common/src/main/resources/assets/ballsports/textures/xiangqi");
        Path boardPath = xqTexDir.resolve("board.png");
        assertTrue(Files.exists(boardPath));
        BufferedImage boardImg = ImageIO.read(boardPath.toFile());
        assertNotNull(boardImg);
        assertEquals(512, boardImg.getWidth());
        assertEquals(512, boardImg.getHeight());

        int darkGridPixels = 0;
        int warmWoodPixels = 0;
        for (int r = 0; r < XiangqiBoard.ROWS; r++) {
            int y = (int) Math.round((r + 0.5D) * (512.0D / 10.0D));
            for (int x = 35; x <= 475; x += 2) {
                int argb = boardImg.getRGB(x, y);
                int red = (argb >> 16) & 255;
                int green = (argb >> 8) & 255;
                int blue = argb & 255;
                int lum = (red * 299 + green * 587 + blue * 114) / 1000;
                if (lum < 80) {
                    darkGridPixels++;
                }
            }
        }
        // Sample open board interior wood outside grid lines
        for (int y = 218; y <= 232; y += 2) {
            for (int x = 160; x <= 340; x += 5) {
                int argb = boardImg.getRGB(x, y);
                int lum = (((argb >> 16) & 255) * 299 + ((argb >> 8) & 255) * 587 + (argb & 255) * 114) / 1000;
                if (lum > 140) {
                    warmWoodPixels++;
                }
            }
        }
        assertTrue(darkGridPixels >= 500, "Board texture lacks high-contrast grid lines: " + darkGridPixels);
        assertTrue(warmWoodPixels >= 100, "Board texture lacks warm beech wood background: " + warmWoodPixels);

        for (int p : XiangqiPiece.allFourteenPieces()) {
            String rel = XiangqiPiece.texturePath(p);
            assertNotNull(rel);
            Path pf = root.resolve("common/src/main/resources/assets/ballsports").resolve(rel);
            assertTrue(Files.exists(pf) && Files.size(pf) > 1000L, "Missing or corrupt piece texture: " + pf);
        }
    }

    @Test
    void xiangqiRightClickSelectionHelperHandlesSelectDeselectSwitchMoveAndTurn() {
        XiangqiBoard board = new XiangqiBoard();
        board.resetStandard();

        // Wrong turn rejected
        XiangqiSelectionHelper.Decision wrongTurn =
                XiangqiSelectionHelper.decideRightClick(board, 1, -1, -1, 1, 7);
        assertEquals(XiangqiSelectionHelper.ClickKind.NONE, wrongTurn.kind);

        // Right-click Red Cannon (1, 2) selects it
        XiangqiSelectionHelper.Decision sel =
                XiangqiSelectionHelper.decideRightClick(board, 0, -1, -1, 1, 2);
        assertEquals(XiangqiSelectionHelper.ClickKind.SELECT, sel.kind);
        assertEquals(1, sel.fromCol);
        assertEquals(2, sel.fromRow);

        // Clicking same piece again deselects it
        XiangqiSelectionHelper.Decision toggleOff =
                XiangqiSelectionHelper.decideRightClick(board, 0, 1, 2, 1, 2);
        assertEquals(XiangqiSelectionHelper.ClickKind.DESELECT, toggleOff.kind);

        // Clicking another own piece switches selection smoothly
        XiangqiSelectionHelper.Decision sw =
                XiangqiSelectionHelper.decideRightClick(board, 0, 1, 2, 4, 3);
        assertEquals(XiangqiSelectionHelper.ClickKind.SELECT, sw.kind);
        assertEquals(4, sw.fromCol);
        assertEquals(3, sw.fromRow);

        // Clicking a legal target moves the lifted piece
        XiangqiSelectionHelper.Decision mv =
                XiangqiSelectionHelper.decideRightClick(board, 0, 1, 2, 4, 2);
        assertEquals(XiangqiSelectionHelper.ClickKind.MOVE, mv.kind);
        assertEquals(1, mv.fromCol);
        assertEquals(2, mv.fromRow);
        assertEquals(4, mv.toCol);
        assertEquals(2, mv.toRow);

        // Clicking illegal empty cell clears selection
        XiangqiSelectionHelper.Decision bad =
                XiangqiSelectionHelper.decideRightClick(board, 0, 1, 2, 0, 4);
        assertEquals(XiangqiSelectionHelper.ClickKind.DESELECT, bad.kind);
    }

    @Test
    void challengeCompleteSoundIsGloballyAbsentFromAllSourceAndResourceFiles() throws IOException {
        Path root = locateRepoRoot();
        String bannedField = "UI_TOAST_CHALLENGE" + "_COMPLETE";
        String bannedId = "ui.toast.challenge" + "_complete";
        List<String> hits = new ArrayList<>();
        String[] modules = {"common", "compat-maid", "neoforge"};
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
        // 1. Explicit clicked seat (e.g. Mahjong / Xiangqi side block)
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

        // 3. Xiangqi 2-seat side picking
        double[] xqX = {0.5D, 0.5D};
        double[] xqZ = {0.5D - XiangqiSeatEntity.SEAT_RADIUS, 0.5D + XiangqiSeatEntity.SEAT_RADIUS};
        boolean[] xqOcc = {true, false};
        TableSeatPicker.Result xqSeat1 = TableSeatPicker.pickByHitPosition(
                0.5D, 0.5D + 1.2D, 0.5D, 0.5D, 0.5D, 2.0D, xqX, xqZ, xqOcc, 0.28D);
        assertEquals(TableSeatPicker.Status.SIT, xqSeat1.status);
        assertEquals(1, xqSeat1.seatIndex);
        TableSeatPicker.Result xqOccupied0 = TableSeatPicker.pickByHitPosition(
                0.5D, 0.5D - 1.2D, 0.5D, 0.5D, 0.5D, 2.0D, xqX, xqZ, xqOcc, 0.28D);
        assertEquals(TableSeatPicker.Status.OCCUPIED, xqOccupied0.status);

        // 4. First human sitting directly in non-0 seat becomes host on both CardSeats and XiangqiSeats
        UUID p3 = UUID.randomUUID();
        CardSeats cardSeats = new CardSeats();
        UUID[] cardOwners = new UUID[]{null, null, null, p3};
        cardSeats.recordJoin(p3);
        CardSeats.Transfer ct = cardSeats.reconcile(cardOwners, 4, 0);
        assertEquals(p3, ct.current);
        assertTrue(cardSeats.isHost(p3));

        UUID p1 = UUID.randomUUID();
        XiangqiSeats xiangqiSeats = new XiangqiSeats();
        UUID[] xqOwners = new UUID[]{null, p1};
        xiangqiSeats.recordJoin(1, p1);
        XiangqiSeats.Transfer xt = xiangqiSeats.reconcile(xqOwners, 0);
        assertEquals(p1, xt.current);
        assertTrue(xiangqiSeats.isHost(p1));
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
