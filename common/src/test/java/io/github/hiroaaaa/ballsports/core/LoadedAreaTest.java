package io.github.hiroaaaa.ballsports.core;

import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import java.util.*;
import net.minecraft.util.math.Box;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LoadedAreaTest {
    @Test void incompleteFootprintsWaitAndRetry() {
        Box table = new Box(13, 64, -2, 18, 65, 3);
        assertFalse(LoadedArea.complete(table, (x,z) -> x == 0));
        assertTrue(LoadedArea.complete(table, (x,z) -> true));
        assertTrue(LoadedArea.complete(new Box(-16,0,-16,0,1,0), (x,z) -> x == -1 && z == -1));
        assertFalse(LoadedArea.complete(new Box(15.9,0,15.9,16.1,1,16.1), (x,z) -> x == 0 && z == 0));
    }

    @Test void partialSearchVisitsOnlyLoadedSlicesAndDeduplicates() {
        Box search = new Box(-1, 64, -1, 17, 67, 17);
        List<Box> calls = new ArrayList<>();
        Object rider = new Object();
        List<Object> found = LoadedArea.collect(search, (x,z) -> x == 0 && z <= 0, part -> {
            assertTrue(part.minX >= 0 && part.maxX <= 16 && part.maxZ <= 16);
            calls.add(part);
            return Collections.singletonList(rider);
        });
        assertEquals(2, calls.size());
        assertEquals(Collections.singletonList(rider), found);
        assertTrue(LoadedArea.collect(search, (x,z) -> false, part -> {
            throw new AssertionError("unloaded AABB");
        }).isEmpty());
    }

    @Test void fullyLoadedSearchPreservesSingleQuery() {
        Box search = new Box(-30, 0, -30, 30, 5, 30);
        List<Box> calls = LoadedArea.collect(search, (x,z) -> true, Collections::singletonList);
        assertEquals(Collections.singletonList(search), calls);
    }

    @Test void seatAndBallFootprintsRejectMissingCorner() {
        for (double width : new double[]{.15, .20, .24, .26, .60}) {
            Box body = new Box(16, 64, -16, 16, 65, -16).expand(width / 2);
            assertFalse(LoadedArea.complete(body, (x,z) -> x != 1 || z != -2));
            assertTrue(LoadedArea.complete(body, (x,z) -> true));
        }
    }

    @Test void lifecycleEntryPointsKeepTheirGuards() throws Exception {
        java.nio.file.Path root = java.nio.file.Paths.get("src/main/java/io/github/hiroaaaa/ballsports");
        try (java.util.stream.Stream<java.nio.file.Path> paths = java.nio.file.Files.walk(root)) {
            for (java.nio.file.Path path : (Iterable<java.nio.file.Path>)paths::iterator) {
                String name = path.getFileName().toString();
                if (!name.endsWith(".java") || name.equals("LoadedArea.java")) continue;
                String code = new String(java.nio.file.Files.readAllBytes(path), java.nio.charset.StandardCharsets.UTF_8);
                assertFalse(code.contains(".getEntitiesByClass("), name);
                if (name.equals("CardSeats.java")) assertFalse(code.contains("net.minecraft.world"), name);
                if (name.equals("CardTableBlockEntity.java")) {
                    assertTrue(code.contains("table.pendingParts"), name);
                    assertTrue(code.contains("LoadedArea.seat("), name);
                }
                if (code.contains(" extends Entity {")) {
                    int tick = code.indexOf("public void tick()");
                    assertTrue(tick >= 0, name);
                    int guard = code.indexOf("isChunkLoaded(getBlockPos())", tick);
                    assertTrue(guard >= tick && guard < code.indexOf("super.tick()", tick), name);
                }
            }
        }
    }
}
