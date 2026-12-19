package io.github.hiroaaaa.ballsports.sport.volleyball.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt;
import net.minecraft.util.math.BlockPos;
import io.github.hiroaaaa.ballsports.core.match.volleyball.*;
import io.github.hiroaaaa.ballsports.core.match.NetPlane.Result;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import static io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig.*;

class VolleyballRuleConfigTest {

    @Test void rotatedDeckAndMarkings() {
        net.minecraft.util.math.BlockPos origin = new net.minecraft.util.math.BlockPos(-25,70,92);
        for (boolean x : new boolean[]{false,true}) {
            java.util.Set<net.minecraft.util.math.BlockPos> tiles = new java.util.HashSet<>();
            int anchors=0;
            for (int u=-INDOOR.halfDeckLength();u<=INDOOR.halfDeckLength();u++) {
                for (int w=-INDOOR.halfDeckWidth();w<=INDOOR.halfDeckWidth();w++) {
                    net.minecraft.util.math.BlockPos p = io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt.tile(origin,x,u,w);
                    assertEquals(x ? -u : w,p.getX()-origin.getX());
                    assertEquals(x ? w : u,p.getZ()-origin.getZ());
                    assertTrue(tiles.add(p));
                    if (INDOOR.panel(u,w)==6) anchors++;
                }
            }
            assertEquals(1,anchors);
            assertEquals(27*15,tiles.size());
        }
        assertEquals(1,INDOOR.panel(3,0));
        assertEquals(1,INDOOR.panel(-3,0));
        assertEquals(7,INDOOR.panel(12,0));
        assertEquals(12,INDOOR.panel(-10,-4));
        assertEquals(15,INDOOR.panel(10,4));
    }

    @Test void onlySupportedFormats() {
        assertEquals(11,INDOOR.nextTarget(25));
        assertEquals(15,INDOOR.nextTarget(11));
        assertEquals(25,INDOOR.nextTarget(15));
        assertEquals(25,INDOOR.target(21,3,0,0));
        assertEquals(21,BEACH.target(21,3,0,0));
    }

    @Test void indoor() {
        assertEquals(18,INDOOR.length);
        assertEquals(9,INDOOR.width);
        assertEquals(3,INDOOR.attackLine);
        assertEquals(25,INDOOR.points);
        assertEquals(1.4,INDOOR.bottom);
        assertEquals(2.4,INDOOR.top);
        assertEquals(0,INDOOR.windAccel);
        assertEquals(3,INDOOR.maxTeamSize);
    }

    @Test void beachFoundationPrecedesEverySandTile() {
        for (boolean x : new boolean[]{true,false}) {
            java.util.Map<BlockPos,VolleyCourt.Layer> deck = new java.util.HashMap<>();
            VolleyCourt.deck(BlockPos.ORIGIN,x,BEACH,(pos,layer,panel) -> {
                assertNull(deck.put(pos,layer));
                if (layer != VolleyCourt.Layer.SANDSTONE)
                    assertEquals(VolleyCourt.Layer.SANDSTONE,deck.get(pos.down()));
            });
            assertEquals(25*15*2,deck.size());
            assertEquals(23*13,java.util.Collections.frequency(deck.values(),VolleyCourt.Layer.SAND));
            assertEquals(VolleyCourt.Layer.RIM,deck.get(new BlockPos(x ? 12 : 7,0,x ? 7 : 12)));
        }
        assertEquals(3,BEACH.approachDistance());
        assertEquals(2,BEACH.maxTeamSize);
    }

    @Test void beachOrientationAndDecider() {
        assertEquals(15,BEACH.target(21,3,1,1));
        assertEquals(21,BEACH.target(21,3,1,0));
        assertEquals(0,BEACH.panel(3,0));
        assertTrue(BEACH.inside(8,4));
        assertFalse(BEACH.inside(8,4.01));
        for (boolean x : new boolean[]{false,true}) {
            assertEquals(Result.OVER,BEACH.sweep(x,0,-1,2.5,-1,1,2.5,1));
            assertNotEquals(Result.OVER,BEACH.sweep(x,0,-1,2,-1,1,2,1));
            io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt c =
                    new io.github.hiroaaaa.ballsports.sport.volleyball.VolleyCourt(net.minecraft.util.math.Vec3d.ZERO,x,BEACH);
            assertEquals(8,c.u(c.at(8,0,4)));
            assertEquals(4,c.w(c.at(8,0,4)));
        }
    }

    @Test void noMineralBlocksInConstructionPalette() throws Exception {
        java.nio.file.Path root = java.nio.file.Paths.get("src/main/java");
        assertTrue(java.nio.file.Files.isDirectory(root));
        java.util.regex.Pattern mineral = java.util.regex.Pattern.compile(
                "Blocks\\.(?:RAW_)?(?:IRON|GOLD|COPPER|DIAMOND|NETHERITE|EMERALD|LAPIS|REDSTONE|COAL)_BLOCK\\b");
        try (java.util.stream.Stream<java.nio.file.Path> sources = java.nio.file.Files.walk(root)) {
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>)sources::iterator) {
                if (!p.toString().endsWith(".java")) continue;
                String code = new String(java.nio.file.Files.readAllBytes(p),java.nio.charset.StandardCharsets.UTF_8);
                assertFalse(mineral.matcher(code).find(),p.toString());
            }
        }
    }

    @Test void beachCourt() {
        assertEquals(16,BEACH.length);
        assertEquals(8,BEACH.width);
        assertEquals(0,BEACH.attackLine);
        assertEquals(21,BEACH.points);
        assertEquals(15,BEACH.decidingPoints);
        assertEquals(INDOOR.bottom,BEACH.bottom);
        assertEquals(INDOOR.top,BEACH.top);
        assertNotEquals(INDOOR.skin,BEACH.skin);
        assertNotEquals(INDOOR.floor,BEACH.floor);
        assertNotEquals(0,BEACH.windAccel);
    }
}
