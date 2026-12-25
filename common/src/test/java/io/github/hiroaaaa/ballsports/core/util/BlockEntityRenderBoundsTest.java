package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BlockEntityRenderBoundsTest {

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(rel);
    }

    private static void assertCovers(Box box, double minX, double minY, double minZ,
                                     double maxX, double maxY, double maxZ, String label) {
        assertTrue(box.minX <= minX, label + " minX " + box.minX + " > " + minX);
        assertTrue(box.minY <= minY, label + " minY " + box.minY + " > " + minY);
        assertTrue(box.minZ <= minZ, label + " minZ " + box.minZ + " > " + minZ);
        assertTrue(box.maxX >= maxX, label + " maxX " + box.maxX + " < " + maxX);
        assertTrue(box.maxY >= maxY, label + " maxY " + box.maxY + " < " + maxY);
        assertTrue(box.maxZ >= maxZ, label + " maxZ " + box.maxZ + " < " + maxZ);
    }

    @Test
    void multiblockBoundsEncloseFootprintsAndAnimationSweeps() {
        BlockPos p = new BlockPos(12, 64, -30);

        // Mole Roulette: 3x3x3 cabinet [-1..+2, 0..3.6], basement, podium, and 6-block resolve sweep.
        assertCovers(BlockEntityRenderBounds.moleRoulette(p),
                p.getX() - 6.0D, p.getY() - 4.0D, p.getZ() - 6.0D,
                p.getX() + 7.0D, p.getY() + 8.0D, p.getZ() + 7.0D, "moleRoulette");

        // Billiards: 5x3 pool and 7x5 snooker table plus cue stick clearance.
        assertCovers(BlockEntityRenderBounds.billiardsTable(p),
                p.getX() - 4.0D, p.getY(), p.getZ() - 4.0D,
                p.getX() + 5.0D, p.getY() + 2.5D, p.getZ() + 5.0D, "billiardsTable");

        // Mahjong: 3x3 table, four chairs, and floating discard showcase.
        assertCovers(BlockEntityRenderBounds.mahjongTable(p),
                p.getX() - 2.6D, p.getY(), p.getZ() - 2.6D,
                p.getX() + 3.6D, p.getY() + 2.6D, p.getZ() + 3.6D, "mahjongTable");

        // Card & Xiangqi: 3x3 table and surrounding seating.
        assertCovers(BlockEntityRenderBounds.cardTable(p),
                p.getX() - 2.0D, p.getY(), p.getZ() - 2.0D,
                p.getX() + 3.0D, p.getY() + 2.4D, p.getZ() + 3.0D, "cardTable");
        assertCovers(BlockEntityRenderBounds.xiangqiTable(p),
                p.getX() - 2.0D, p.getY(), p.getZ() - 2.0D,
                p.getX() + 3.0D, p.getY() + 2.4D, p.getZ() + 3.0D, "xiangqiTable");

        // Whac-A-Mole: 1.0875 side hammer rack, 1.4375 marquee backboard, and popped moles/FX.
        assertCovers(BlockEntityRenderBounds.whacAMoleMachine(p),
                p.getX() - 0.5D, p.getY(), p.getZ() - 0.5D,
                p.getX() + 1.5D, p.getY() + 2.4D, p.getZ() + 1.5D, "whacAMoleMachine");

        // Scoreboard: model plus front/back offset 3D text faces.
        assertCovers(BlockEntityRenderBounds.scoreboard(p),
                p.getX() - 0.5D, p.getY(), p.getZ() - 0.5D,
                p.getX() + 1.5D, p.getY() + 1.8D, p.getZ() + 1.5D, "scoreboard");
    }

    @Test
    void forgeBlockEntitiesOverrideRenderBoundsAndWrappersDropDeadMethod() throws Exception {
        String[] blockEntities = {
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/MoleRouletteBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/billiards/block/BilliardsTableBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/mahjong/world/MahjongTableBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/card/CardTableBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/xiangqi/world/XiangqiTableBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/whacamole/WhacAMoleMachineBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/match/ScoreboardBlockEntity.java"
        };
        for (String rel : blockEntities) {
            String src = new String(Files.readAllBytes(resolveRepoFile(rel)), StandardCharsets.UTF_8);
            assertTrue(src.contains("public Box getRenderBoundingBox()"),
                    rel + " must override IForgeBlockEntity#getRenderBoundingBox()");
            assertTrue(src.contains("BlockEntityRenderBounds."),
                    rel + " must delegate to BlockEntityRenderBounds");
        }

        String[] forgeRenderers = {
                "forge/src/main/java/io/github/hiroaaaa/ballsports/forge/client/ForgeMoleRouletteRenderer.java",
                "forge/src/main/java/io/github/hiroaaaa/ballsports/forge/client/ForgeBilliardsTableRenderer.java",
                "forge/src/main/java/io/github/hiroaaaa/ballsports/forge/client/ForgeMahjongTableRenderer.java",
                "forge/src/main/java/io/github/hiroaaaa/ballsports/forge/client/ForgeCardTableRenderer.java",
                "forge/src/main/java/io/github/hiroaaaa/ballsports/forge/client/ForgeXiangqiTableRenderer.java"
        };
        for (String rel : forgeRenderers) {
            String src = new String(Files.readAllBytes(resolveRepoFile(rel)), StandardCharsets.UTF_8);
            assertFalse(src.contains("public Box getRenderBoundingBox("),
                    rel + " must not declare dead Forge 1.20.1 BER getRenderBoundingBox method");
            assertTrue(src.contains("public boolean rendersOutsideBoundingBox(") && src.contains("return true;"),
                    rel + " must opt into global BlockEntities via rendersOutsideBoundingBox");
        }
    }
}
