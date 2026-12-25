package io.github.hiroaaaa.ballsports.core.client;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HudPriorityTest {
    private static final class RecordingOps implements HudPriority.RenderStateOps {
        final List<String> events = new ArrayList<String>();
        boolean depthTest;
        boolean depthMask;
        int depth;
        float z;

        RecordingOps(boolean initialDepthTest, boolean initialDepthMask) {
            this.depthTest = initialDepthTest;
            this.depthMask = initialDepthMask;
        }

        @Override public void flush() {
            events.add("flush@z=" + z + ",depth=" + depth);
            // Match MC DrawContext.draw() which enables depth test after vertexConsumers.draw().
            this.depthTest = true;
        }

        @Override public void pushPose() {
            depth++;
            events.add("push@depth=" + depth);
        }

        @Override public void translateZ(float dz) {
            z += dz;
            events.add("translateZ=" + dz);
        }

        @Override public boolean isDepthTestEnabled() { return depthTest; }
        @Override public boolean isDepthMaskEnabled() { return depthMask; }

        @Override public void setDepthTest(boolean enabled) {
            this.depthTest = enabled;
            events.add("depthTest=" + enabled);
        }

        @Override public void setDepthMask(boolean write) {
            this.depthMask = write;
            events.add("depthMask=" + write);
        }

        @Override public void popPose() {
            depth--;
            z = 0.0F;
            events.add("pop@depth=" + depth);
        }
    }

    @Test
    void topmostZStaysInsideForge1201GuiProjectionClipVolume() {
        // Forge 1.20.1 default: guiFarPlane = 1000 + 10000 * (1 + 0) = 11000, modelViewZ = -10000, near plane poseZ = 9000.
        float defaultFar = 11000.0F;
        float zDefault = HudPriority.resolveTopmostZ(defaultFar);
        assertEquals(8400.0F, zDefault, 1e-4F);
        float nearPoseZ = defaultFar - 2000.0F;
        assertTrue(zDefault >= HudPriority.TOPMOST_HUD_Z);
        assertTrue(zDefault + 400.0F < nearPoseZ, "Tooltip headroom (+400) must remain inside near plane");
        assertTrue(zDefault + 150.0F < nearPoseZ, "Item draw headroom (+150) must remain inside near plane");

        // Stacked screen layer: guiFarPlane = 1000 + 10000 * 2 = 21000, near plane poseZ = 19000.
        float stackedFar = 21000.0F;
        float zStacked = HudPriority.resolveTopmostZ(stackedFar);
        assertEquals(18400.0F, zStacked, 1e-4F);
        assertTrue(zStacked + 400.0F < stackedFar - 2000.0F);

        assertEquals(HudPriority.TOPMOST_HUD_Z, HudPriority.resolveTopmostZ(Float.NaN), 1e-4F);
        assertEquals(HudPriority.TOPMOST_HUD_Z, HudPriority.resolveTopmostZ(Float.POSITIVE_INFINITY), 1e-4F);
    }

    @Test
    void rendersWithPairedFlushPushTranslatePopAndRestoresDepthState() {
        RecordingOps ops = new RecordingOps(true, true);
        float targetZ = 8400.0F;
        HudPriority.renderTopmost(targetZ, ops, () -> {
            assertFalse(ops.depthTest, "Depth test must be disabled while drawing topmost 2D HUD");
            assertEquals(1, ops.depth);
            assertEquals(targetZ, ops.z, 1e-4F);
            ops.events.add("body");
        });
        assertEquals(Arrays.asList(
                "flush@z=0.0,depth=0",
                "push@depth=1",
                "translateZ=8400.0",
                "depthTest=false",
                "body",
                "flush@z=8400.0,depth=1",
                "pop@depth=0",
                "depthMask=true",
                "depthTest=true"
        ), ops.events);
        assertEquals(0, ops.depth);
        assertEquals(0.0F, ops.z, 1e-4F);
        assertTrue(ops.depthTest);
        assertTrue(ops.depthMask);
    }

    @Test
    void restoresMatrixAndDepthStateWhenCallbackThrows() {
        RecordingOps ops = new RecordingOps(false, false);
        assertThrows(IllegalStateException.class, () -> HudPriority.renderTopmost(8000.0F, ops, () -> {
            throw new IllegalStateException("boom");
        }));
        assertEquals(0, ops.depth);
        assertEquals(0.0F, ops.z, 1e-4F);
        assertFalse(ops.depthTest, "Original disabled depthTest must be restored");
        assertFalse(ops.depthMask, "Original disabled depthMask must be restored");
        assertTrue(ops.events.contains("flush@z=8000.0,depth=1"), "Must flush before popping even on throw");
    }

    @Test
    void forgeRegistersSingleLowestPostGuiEventWithoutDuplicateGuiOverlay() throws Exception {
        Path helper = Paths.get("forge/src/main/java/io/github/hiroaaaa/ballsports/forge/ForgeClientPlatformHelper.java");
        if (!Files.exists(helper)) {
            helper = Paths.get("..").resolve(helper);
        }
        String src = new String(Files.readAllBytes(helper), StandardCharsets.UTF_8);
        assertTrue(src.contains("EventPriority.LOWEST"), "HUD must register at EventPriority.LOWEST");
        assertTrue(src.contains("RenderGuiEvent.Post"), "HUD must render during RenderGuiEvent.Post");
        assertTrue(src.contains("HudPriority.renderTopmost"), "HUD must run inside HudPriority.renderTopmost");
        assertFalse(src.contains("RegisterGuiOverlaysEvent"), "Legacy RegisterGuiOverlaysEvent registration must be removed");
        assertFalse(src.contains("registerAboveAll"), "Must not keep duplicate registerAboveAll HUD registration");

        Path commonRoot = Paths.get("common/src/main");
        if (!Files.exists(commonRoot)) {
            commonRoot = Paths.get("..").resolve(commonRoot);
        }
        List<String> registerHudCallers = new ArrayList<String>();
        Files.walk(commonRoot).filter(p -> p.toString().endsWith(".java")).forEach(p -> {
            try {
                String content = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                if (content.contains("registerHudRender(")) {
                    registerHudCallers.add(p.getFileName().toString());
                }
            } catch (Exception ignored) {
            }
        });
        assertEquals(3, registerHudCallers.size(),
                "Expected only ClientPlatformHelper interface, BallSportsHud, and BattingClient: " + registerHudCallers);
    }
}
