package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.client.TableRenderCulling.TableKind;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

public class TableRenderCullingTest {

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        if (Files.exists(p)) {
            return p;
        }
        return Paths.get("..").resolve(rel);
    }

    @Test
    void gradedDistancesAndExactBoundariesMatchSpec() {
        assertEquals(20.0, TableKind.BILLIARDS.overlayDistance);
        assertEquals(28.0, TableKind.BILLIARDS.detailDistance);
        assertEquals(18.0, TableKind.XIANGQI.overlayDistance);
        assertEquals(24.0, TableKind.XIANGQI.detailDistance);
        assertEquals(20.0, TableKind.MAHJONG.overlayDistance);
        assertEquals(26.0, TableKind.MAHJONG.detailDistance);
        assertEquals(18.0, TableKind.CARD.overlayDistance);
        assertEquals(24.0, TableKind.CARD.detailDistance);
        assertEquals(20.0, TableKind.BOARD_GAME.overlayDistance);
        assertEquals(26.0, TableKind.BOARD_GAME.detailDistance);

        for (TableKind kind : TableKind.values()) {
            double ov = kind.overlayDistance;
            double dt = kind.detailDistance;

            assertTrue(TableRenderCulling.shouldRenderOverlay(ov - 0.01, 0, 0, 0, 0, 0, kind, true, 1.0, false));
            assertTrue(TableRenderCulling.shouldRenderOverlay(ov, 0, 0, 0, 0, 0, kind, true, 1.0, false));
            assertFalse(TableRenderCulling.shouldRenderOverlay(ov + 0.01, 0, 0, 0, 0, 0, kind, true, 1.0, false));

            assertTrue(TableRenderCulling.shouldRenderDetail(dt - 0.01, 0, 0, 0, 0, 0, kind, true, 1.0, false));
            assertTrue(TableRenderCulling.shouldRenderDetail(dt, 0, 0, 0, 0, 0, kind, true, 1.0, false));
            assertFalse(TableRenderCulling.shouldRenderDetail(dt + 0.01, 0, 0, 0, 0, 0, kind, true, 1.0, false));

            // 3D Euclidean diagonal boundary check (no Manhattan approximation)
            double d = dt / Math.sqrt(3.0);
            assertTrue(TableRenderCulling.shouldRenderDetail(d - 0.01, d - 0.01, d - 0.01, 0, 0, 0, kind, true, 1.0, false));
            assertFalse(TableRenderCulling.shouldRenderDetail(d + 0.01, d + 0.01, d + 0.01, 0, 0, 0, kind, true, 1.0, false));

            // Active participant exemption even at extreme distance
            assertTrue(TableRenderCulling.shouldRenderOverlay(10000, 200, -10000, 0, 0, 0, kind, true, 0.5, true));
            assertTrue(TableRenderCulling.shouldRenderDetail(10000, 200, -10000, 0, 0, 0, kind, true, 0.5, true));

            // Disabled toggle renders everything
            assertTrue(TableRenderCulling.shouldRenderOverlay(10000, 0, 0, 0, 0, 0, kind, false, 0.5, false));
            assertTrue(TableRenderCulling.shouldRenderDetail(10000, 0, 0, 0, 0, 0, kind, false, 0.5, false));
        }
    }

    @Test
    void multiplierScalingAndEdgeSafety() {
        assertEquals(0.5, TableRenderCulling.sanitizeMultiplier(0.1));
        assertEquals(4.0, TableRenderCulling.sanitizeMultiplier(99.0));
        assertEquals(1.0, TableRenderCulling.sanitizeMultiplier(Double.NaN));
        assertEquals(1.0, TableRenderCulling.sanitizeMultiplier(Double.POSITIVE_INFINITY));
        assertEquals(1.0, TableRenderCulling.sanitizeMultiplier(-3.0));
        assertEquals(1.5, TableRenderCulling.sanitizeMultiplier(1.5));

        // 1.5x extends Xiangqi pieces from 24 -> 36 blocks
        assertTrue(TableRenderCulling.shouldRenderDetail(36.0, 0, 0, 0, 0, 0, TableKind.XIANGQI, true, 1.5, false));
        assertFalse(TableRenderCulling.shouldRenderDetail(36.01, 0, 0, 0, 0, 0, TableKind.XIANGQI, true, 1.5, false));
        // 0.75x shrinks Billiards balls from 28 -> 21 blocks
        assertTrue(TableRenderCulling.shouldRenderDetail(21.0, 0, 0, 0, 0, 0, TableKind.BILLIARDS, true, 0.75, false));
        assertFalse(TableRenderCulling.shouldRenderDetail(21.01, 0, 0, 0, 0, 0, TableKind.BILLIARDS, true, 0.75, false));

        // Invalid distance / null safety never throw
        assertFalse(TableRenderCulling.shouldRender(0, 0, 0, 0, 0, 0, 0.0, true, 1.0, false));
        assertFalse(TableRenderCulling.shouldRender(0, 0, 0, 0, 0, 0, Double.NaN, true, 1.0, false));
        assertTrue(TableRenderCulling.shouldRenderOverlay(0, 0, 0, 0, 0, 0, null, true, 1.0, false));
        assertTrue(TableRenderCulling.shouldRenderDetail(0, 0, 0, 0, 0, 0, null, true, 1.0, false));
        assertTrue(TableRenderCulling.shouldRenderOverlay(null, TableKind.CARD, false));
        assertTrue(TableRenderCulling.shouldRenderDetail(null, TableKind.CARD, false));
    }

    @Test
    void allFiveTabletopCategoriesWireCullingAndKeepLargeBodyViewDistance() throws Exception {
        String cullingSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/client/TableRenderCulling.java")),
                StandardCharsets.UTF_8);
        String cullingCode = cullingSrc.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");
        assertFalse(cullingCode.contains("Math.sqrt"), "TableRenderCulling must never use Math.sqrt");
        assertFalse(cullingCode.contains("new Vec3d"), "TableRenderCulling must stay zero-allocation");

        String billiards = read("common/src/main/java/io/github/hiroaaaa/ballsports/sport/billiards/client/BilliardsTableRenderer.java");
        assertTrue(billiards.contains("TableKind.BILLIARDS"));
        assertTrue(billiards.contains("getRenderDistance() {\n\t\treturn 112;") || billiards.contains("return 112;"));

        String xiangqi = read("common/src/main/java/io/github/hiroaaaa/ballsports/xiangqi/client/XiangqiTableRenderer.java");
        assertTrue(xiangqi.contains("TableKind.XIANGQI"));
        assertTrue(xiangqi.contains("getRenderDistance()"));
        assertTrue(xiangqi.contains("return 96;"));

        String mahjong = read("common/src/main/java/io/github/hiroaaaa/ballsports/mahjong/client/MahjongTableRenderer.java");
        assertTrue(mahjong.contains("TableKind.MAHJONG"));
        assertTrue(mahjong.contains("return 96;"));

        String card = read("common/src/main/java/io/github/hiroaaaa/ballsports/card/client/CardTableRenderer.java");
        assertTrue(card.contains("TableKind.CARD"));
        assertTrue(card.contains("TableKind.BOARD_GAME"));
        assertTrue(card.contains("getRenderDistance() { return 96; }"));

        assertTrue(read("common/src/main/java/io/github/hiroaaaa/ballsports/card/client/AirRenderer.java").contains("boolean showDetail,boolean showOverlay"));
        assertTrue(read("common/src/main/java/io/github/hiroaaaa/ballsports/card/client/EstateRenderer.java").contains("boolean showDetail,boolean showOverlay"));
        assertTrue(read("common/src/main/java/io/github/hiroaaaa/ballsports/card/client/PartyRenderer.java").contains("boolean showDetail,boolean showOverlay"));
    }

    private static String read(String rel) throws Exception {
        return new String(Files.readAllBytes(resolveRepoFile(rel)), StandardCharsets.UTF_8);
    }
}
