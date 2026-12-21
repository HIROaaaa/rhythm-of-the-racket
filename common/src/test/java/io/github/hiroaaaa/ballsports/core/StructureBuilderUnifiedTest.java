package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.util.BuilderPreviewState;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

class StructureBuilderUnifiedTest {

    @Test
    void validationFlagsEnforceBoundsBorderPermissionAntiDupeAndUnbreakable() {
        assertEquals(StructureBuilderHelper.Status.OK,
                StructureBuilderHelper.checkBlockFlags(true, true, true, false, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.OUT_OF_BOUNDS,
                StructureBuilderHelper.checkBlockFlags(false, true, true, false, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.OUT_OF_BOUNDS,
                StructureBuilderHelper.checkBlockFlags(true, false, true, false, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.NO_PERMISSION,
                StructureBuilderHelper.checkBlockFlags(true, true, false, false, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.BLOCKED,
                StructureBuilderHelper.checkBlockFlags(true, true, true, true, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.BLOCKED,
                StructureBuilderHelper.checkBlockFlags(true, true, true, false, -1.0F, true));
        assertEquals(StructureBuilderHelper.Status.BLOCKED,
                StructureBuilderHelper.checkBlockFlags(true, true, true, false, 1.5F, false));
    }

    @Test
    void offsetAndPreviewStepAndConsumptionRulesAreConsistent() {
        assertEquals(1, StructureBuilderHelper.previewStep(15));
        assertEquals(2, StructureBuilderHelper.previewStep(35));
        assertEquals(4, StructureBuilderHelper.previewStep(87));

        assertTrue(StructureBuilderHelper.shouldConsumeItem(false));
        assertFalse(StructureBuilderHelper.shouldConsumeItem(true));

        BlockPos base = new BlockPos(10, 64, 20);
        for (Direction f : Direction.Type.HORIZONTAL) {
            Direction r = f.rotateYClockwise();
            BlockPos p = StructureBuilderHelper.offset(base, f, r, 5, 3, 2);
            assertEquals(base.offset(f, 5).offset(r, 3).up(2), p);
        }
    }

    @Test
    void allOneClickBuildersDelegateToUnifiedHelper() throws Exception {
        String[] builders = {
                "src/main/java/io/github/hiroaaaa/ballsports/card/CardParlorBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/mahjong/world/MahjongParlorBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/pingpong/item/PingPongHallBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/pingpong/item/GiantPingPongHallBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/badminton/item/BadmintonHallBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/badminton/item/BadmintonCourtItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/billiards/item/BilliardsHallBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/volleyball/VolleyBuilder.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/baseball/item/BaseballCageBuilderItem.java"
        };
        for (String rel : builders) {
            String src = new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
            assertTrue(src.contains("StructureBuilderHelper.handleUse("), rel + " must use StructureBuilderHelper.handleUse");
            assertFalse(src.contains("challenge_complete"), rel + " must not use forbidden toast sound");
        }
        String xiangqiParlor = new String(Files.readAllBytes(Paths.get(
                "src/main/java/io/github/hiroaaaa/ballsports/xiangqi/world/XiangqiParlorBuilderItem.java")), StandardCharsets.UTF_8);
        assertTrue(xiangqiParlor.contains("extends MahjongParlorBuilderItem"));
    }

    @Test
    void twoStepSelectionAndOverwriteFlagsBehaveCorrectly() {
        assertEquals(BuilderPreviewState.InteractionAction.SELECT_PREVIEW,
                BuilderPreviewState.decideAction(false, false, false, false));
        assertEquals(BuilderPreviewState.InteractionAction.SELECT_PREVIEW,
                BuilderPreviewState.decideAction(false, true, true, false));
        assertEquals(BuilderPreviewState.InteractionAction.REQUIRE_SELECT,
                BuilderPreviewState.decideAction(true, false, false, false));
        assertEquals(BuilderPreviewState.InteractionAction.REQUIRE_SELECT,
                BuilderPreviewState.decideAction(true, true, false, false));
        assertEquals(BuilderPreviewState.InteractionAction.REQUIRE_SELECT,
                BuilderPreviewState.decideAction(true, true, true, true));
        assertEquals(BuilderPreviewState.InteractionAction.BUILD_SELECTED,
                BuilderPreviewState.decideAction(true, true, true, false));

        assertEquals(StructureBuilderHelper.Status.OK,
                StructureBuilderHelper.checkOverwriteFlags(true, true, true, 1.5F));
        assertEquals(StructureBuilderHelper.Status.SKIP,
                StructureBuilderHelper.checkOverwriteFlags(true, true, true, -1.0F));
        assertEquals(StructureBuilderHelper.Status.OUT_OF_BOUNDS,
                StructureBuilderHelper.checkOverwriteFlags(false, true, true, 1.5F));
        assertEquals(StructureBuilderHelper.Status.NO_PERMISSION,
                StructureBuilderHelper.checkOverwriteFlags(true, true, false, 1.5F));
        assertTrue(BuilderPreviewState.PREVIEW_DURATION_TICKS >= 400);
    }

    @Test
    void threeDimensionalBoundsCoverExactVolumeForAllHorizontalDirections() {
        BlockPos base = new BlockPos(10, 64, 20);
        StructureBuilderHelper.Spec spec = new StructureBuilderHelper.Spec(
                1, 15, 7, -1, 7, 8, 2, 1, 20, 1.0, 1.0, 1.0, 0.7F, 1.0F, 0.7F, 1.0F);
        for (Direction f : Direction.Type.HORIZONTAL) {
            BuilderPreviewState.Bounds b = BuilderPreviewState.computeBounds(base, f, f.rotateYClockwise(), spec);
            assertEquals(9, b.sizeY());
            assertEquals(63, b.minY);
            assertEquals(71, b.maxY);
            assertEquals(15, b.sizeX());
            assertEquals(15, b.sizeZ());
        }
    }
}
