package io.github.hiroaaaa.ballsports.core.client;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScoreboardScanTest {
    @Test
    void firstFrameIsFreeAndRefreshesAreStaggered() {
        boolean[] scanned = new boolean[9];
        for (int x = 0; x < 8; x++) {
            BlockPos pos = new BlockPos(x, 64, 0);
            ScoreboardBlockEntityRenderer.AxisSample sample = new ScoreboardBlockEntityRenderer.AxisSample();
            assertFalse(sample.due(0, false, pos));
            assertFalse(sample.due(0, false, pos));
            int tick = 1;
            while (tick <= 8 && !sample.due(tick, false, pos)) tick++;
            assertTrue(tick <= 8);
            assertFalse(scanned[tick]);
            scanned[tick] = true;
            assertFalse(sample.due(tick + 19, false, pos));
            assertTrue(sample.due(tick + 20, false, pos));
            assertTrue(sample.due(tick + 20, true, pos));
            assertTrue(sample.due(0, true, pos));
        }
    }
}
