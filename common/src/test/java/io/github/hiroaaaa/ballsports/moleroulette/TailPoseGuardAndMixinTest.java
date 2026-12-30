package io.github.hiroaaaa.ballsports.moleroulette;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.moleroulette.client.TailPoseGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TailPoseGuardAndMixinTest {

    private static Path resolveRepoFile(String relative) {
        Path p = Paths.get(relative);
        if (Files.exists(p)) {
            return p;
        }
        return Paths.get("..").resolve(relative);
    }

    @BeforeEach
    void resetGuard() {
        TailPoseGuard.clearForTest();
    }

    @Test
    void trackedNormalPushPopAndUntrackedNoOp() {
        Object stack = new Object();
        AtomicInteger depth = new AtomicInteger();
        AtomicInteger finishes = new AtomicInteger();

        // Untracked entity: zero push, zero pop, finish still called once.
        TailPoseGuard.enter(1, stack, false, depth::incrementAndGet, depth::decrementAndGet,
                () -> fail("transform must not run when untracked"), finishes::incrementAndGet);
        assertEquals(0, depth.get());
        assertEquals(1, TailPoseGuard.openFrameCount());
        assertEquals(0, TailPoseGuard.openPushCount());
        TailPoseGuard.exit(1, stack, finishes::incrementAndGet);
        assertEquals(0, depth.get());
        assertEquals(1, finishes.get());
        assertEquals(0, TailPoseGuard.openFrameCount());

        // Tracked entity: pushes once, pops once.
        TailPoseGuard.enter(2, stack, true, depth::incrementAndGet, depth::decrementAndGet,
                () -> assertEquals(1, depth.get()), finishes::incrementAndGet);
        assertEquals(1, depth.get());
        assertEquals(1, TailPoseGuard.openPushCount());
        TailPoseGuard.exit(2, stack, finishes::incrementAndGet);
        assertEquals(0, depth.get());
        assertEquals(2, finishes.get());
        assertEquals(0, TailPoseGuard.openFrameCount());
        assertEquals(0, TailPoseGuard.openPushCount());
    }

    @Test
    void trackingStateFlipNeverLeaksOrUnderflows() {
        Object stack = new Object();
        AtomicInteger depth = new AtomicInteger();
        AtomicBoolean tracked = new AtomicBoolean(true);

        // Simulated flip true -> false during EntityRenderer.render(): must still pop once.
        TailPoseGuard.enter(10, stack, tracked.get(), depth::incrementAndGet, depth::decrementAndGet,
                () -> tracked.set(false), () -> {});
        assertFalse(tracked.get());
        assertEquals(1, depth.get());
        TailPoseGuard.exit(10, stack, () -> {});
        assertEquals(0, depth.get());

        // Simulated flip false -> true during EntityRenderer.render(): must NOT pop.
        TailPoseGuard.enter(11, stack, tracked.get(), depth::incrementAndGet, depth::decrementAndGet,
                () -> fail("untracked transform"), () -> {});
        tracked.set(true);
        assertEquals(0, depth.get());
        TailPoseGuard.exit(11, stack, () -> {});
        assertEquals(0, depth.get());
    }

    @Test
    void transformExceptionAndEarlyReturnUnwindCleanly() {
        Object stack = new Object();
        AtomicInteger depth = new AtomicInteger();
        AtomicInteger finishes = new AtomicInteger();

        // Exception inside transform after push: must immediately pop and finish before rethrowing.
        RuntimeException thrown = assertThrows(RuntimeException.class, () ->
                TailPoseGuard.enter(20, stack, true, depth::incrementAndGet, depth::decrementAndGet,
                        () -> {
                            throw new RuntimeException("boom");
                        }, finishes::incrementAndGet));
        assertEquals("boom", thrown.getMessage());
        assertEquals(0, depth.get());
        assertEquals(1, finishes.get());
        assertEquals(0, TailPoseGuard.openFrameCount());
        assertEquals(0, TailPoseGuard.openPushCount());

        // Simulated third-party branch skipping AFTER INVOKE straight to RETURN.
        TailPoseGuard.enter(21, stack, true, depth::incrementAndGet, depth::decrementAndGet,
                () -> {}, finishes::incrementAndGet);
        assertEquals(1, depth.get());
        TailPoseGuard.unwindIfOpen(21, stack);
        assertEquals(0, depth.get());
        assertEquals(2, finishes.get());
        assertEquals(0, TailPoseGuard.openFrameCount());

        // Idempotent repeat unwind/exit is safe (no underflow).
        TailPoseGuard.unwindIfOpen(21, stack);
        assertEquals(0, depth.get());
    }

    @Test
    void nestedMultiPassYsmOculusEmbeddiumFramesStayBalanced() {
        Object mainStack = new Object();
        Object shadowStack = new Object();
        AtomicInteger mainDepth = new AtomicInteger();
        AtomicInteger shadowDepth = new AtomicInteger();
        AtomicInteger finishes = new AtomicInteger();

        // Outer tracked entity on mainStack -> nested untracked passenger on mainStack
        // -> nested tracked entity on shadowStack -> inner tracked skipped exit!
        TailPoseGuard.enter(1, mainStack, true, mainDepth::incrementAndGet, mainDepth::decrementAndGet,
                () -> {}, finishes::incrementAndGet);
        TailPoseGuard.enter(2, mainStack, false, mainDepth::incrementAndGet, mainDepth::decrementAndGet,
                () -> {}, finishes::incrementAndGet);
        TailPoseGuard.enter(3, shadowStack, true, shadowDepth::incrementAndGet, shadowDepth::decrementAndGet,
                () -> {}, finishes::incrementAndGet);
        // Simulate skipped exit on entity 4 (tracked, pushed on mainStack).
        TailPoseGuard.enter(4, mainStack, true, mainDepth::incrementAndGet, mainDepth::decrementAndGet,
                () -> {}, finishes::incrementAndGet);

        // Exiting outer entity 1 on mainStack unwinds inner orphaned frames 4 & 2 on mainStack,
        // without touching shadowStack (entity 3).
        TailPoseGuard.exit(1, mainStack, finishes::incrementAndGet);
        assertEquals(0, mainDepth.get());
        assertEquals(1, shadowDepth.get());
        assertEquals(1, TailPoseGuard.openFrameCount());
        assertEquals(1, TailPoseGuard.openPushCount());

        // Exiting entity 3 cleanly clears shadowStack.
        TailPoseGuard.exit(3, shadowStack, finishes::incrementAndGet);
        assertEquals(0, shadowDepth.get());
        assertEquals(0, TailPoseGuard.openFrameCount());
        assertEquals(0, TailPoseGuard.openPushCount());
        assertEquals(4, finishes.get());
    }

    @Test
    void pushFailureDoesNotLeakOpenFrame() {
        Object stack = new Object();
        AtomicInteger depth = new AtomicInteger();
        AtomicInteger finishes = new AtomicInteger();

        assertThrows(IllegalStateException.class, () ->
                TailPoseGuard.enter(30, stack, true,
                        () -> {
                            throw new IllegalStateException("push failed");
                        },
                        depth::decrementAndGet,
                        () -> {},
                        finishes::incrementAndGet));
        assertEquals(0, depth.get());
        assertEquals(1, finishes.get());
        assertEquals(0, TailPoseGuard.openFrameCount());
    }

    @Test
    void mixinConfigKeepsStrictDefaultRequireAndRemovesSwingRedirect() throws Exception {
        String configRaw = new String(Files.readAllBytes(
                resolveRepoFile("common/src/main/resources/ballsports.mixins.json")), StandardCharsets.UTF_8);
        JsonObject config = JsonParser.parseString(configRaw).getAsJsonObject();
        assertEquals(1, config.getAsJsonObject("injectors").get("defaultRequire").getAsInt(),
                "ballsports.mixins.json must keep strict defaultRequire: 1");
        assertFalse(configRaw.contains("HeldItemRendererInvoker"),
                "Unused HeldItemRendererInvoker must be removed from ballsports.mixins.json");

        String heldSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin/HeldItemRendererMixin.java")), StandardCharsets.UTF_8);
        assertFalse(heldSrc.contains("@Redirect"),
                "HeldItemRendererMixin must not use exclusive @Redirect on applySwingOffset");
        assertTrue(heldSrc.contains("method = \"applySwingOffset("),
                "HeldItemRendererMixin should inject non-exclusively at applySwingOffset HEAD");
        assertTrue(heldSrc.contains("ballsports$firstPersonPaddleStack"));
        assertTrue(heldSrc.contains("ballsports$renderItemPushStack"));

        String erdSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin/EntityRenderDispatcherMixin.java")), StandardCharsets.UTF_8);
        assertTrue(erdSrc.contains("TailPoseGuard.enter("));
        assertTrue(erdSrc.contains("TailPoseGuard.exit("));
        assertTrue(erdSrc.contains("TailPoseGuard.unwindIfOpen("));
        assertFalse(erdSrc.contains("if (MoleRouletteClientAnimator.tracked(entity.getId())) matrices.pop()"),
                "restoreTail must never re-query tracked() to decide whether to pop");
    }
}
