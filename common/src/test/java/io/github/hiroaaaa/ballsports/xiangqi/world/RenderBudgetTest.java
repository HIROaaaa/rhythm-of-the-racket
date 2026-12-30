package io.github.hiroaaaa.ballsports.xiangqi.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.sport.billiards.core.model.*;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RenderBudgetTest {
    @Test void emptyTableWakesForEitherSeatOrGame() {
        UUID[] empty = new UUID[2];
        assertTrue(XiangqiIdle.canSleep(false, empty, empty));
        assertFalse(XiangqiIdle.canSleep(true, empty, empty));
        for (int seat = 0; seat < 2; seat++) {
            UUID[] occupied = new UUID[2];
            occupied[seat] = UUID.randomUUID();
            assertFalse(XiangqiIdle.canSleep(false, occupied, empty));
            assertFalse(XiangqiIdle.canSleep(false, empty, occupied));
        }
    }

    @Test void aimTracksMutablePositionsAndYaw() {
        BilliardsStanceLogic.AimCache cache = new BilliardsStanceLogic.AimCache();
        TableDimensions dims = TableDimensions.STANDARD_CHINESE_EIGHT_BALL;
        BallState target = new BallState(BallId.BALL_3, 0.1, 0);
        List<BallState> balls = Arrays.asList(new BallState(BallId.CUE_BALL, -0.5, 0), target);
        BilliardsStanceLogic.AimGuidePreview first = cache.update(dims, balls, 0);
        assertTrue(first.hitBall());
        assertSame(first, cache.update(dims, balls, 0));
        target.setPosition(0.1, 0.3);
        assertFalse(cache.update(dims, balls, 0).hitBall());
        assertTrue(cache.update(dims, balls, Math.atan2(0.3, 0.6)).hitBall());
    }

    @Test void netGeometry() throws Exception {
        String[] low = {"west", "down", "north"};
        String[] high = {"east", "up", "south"};
        for (int id : new int[]{0, 1, 3, 4, 5, 6}) {
            String path = "/assets/ballsports/models/block/volleyball_net" + id + ".json";
            try (InputStreamReader reader = new InputStreamReader(getClass().getResourceAsStream(path), StandardCharsets.UTF_8)) {
                JsonObject model = JsonParser.parseReader(reader).getAsJsonObject();
                assertEquals("minecraft:cutout", model.get("render_type").getAsString());
                JsonArray parts = model.getAsJsonArray("elements");
                assertTrue(parts.size() <= (id < 2 ? 2 : id % 2 == 0 ? 11 : 3));
                assertEquals(2, parts.get(parts.size()-1).getAsJsonObject().getAsJsonObject("faces").size());
                for (int i = 0; i < parts.size(); i++) {
                    JsonObject a = parts.get(i).getAsJsonObject();
                    for (int j = 0; j < i; j++) {
                        JsonObject b = parts.get(j).getAsJsonObject();
                        boolean separated = false;
                        for (int axis = 0; axis < 3; axis++) {
                            if (clear(a, b, axis, high[axis], low[axis]) || clear(b, a, axis, high[axis], low[axis])) separated = true;
                        }
                        assertTrue(separated, path + " " + i + "/" + j);
                    }
                }
            }
        }
    }

    private boolean clear(JsonObject a, JsonObject b, int axis, String high, String low) {
        double gap = b.getAsJsonArray("from").get(axis).getAsDouble() - a.getAsJsonArray("to").get(axis).getAsDouble();
        return gap > 0.00001 || (gap >= -0.00001 && !(a.getAsJsonObject("faces").has(high) && b.getAsJsonObject("faces").has(low)));
    }
}
