package io.github.hiroaaaa.ballsports.core.client;

import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Headless unit tests for GameHotkeyIsolator and KeyboardHandlerMixin safety/compatibility contracts.
 */
class GameHotkeyIsolatorTest {

    private static Path resolveRepoPath(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    private static String readUtf8(String rel) throws Exception {
        return new String(Files.readAllBytes(resolveRepoPath(rel)), StandardCharsets.UTF_8);
    }

    private static final class FakeCtx {
        boolean inCardGame;
        int topDownKey = GLFW.GLFW_KEY_U;
        boolean holdingPaddle;
        int switchHandKey = GLFW.GLFW_KEY_C;
    }

    @Test
    void activeCardGameIsolatesUKeyAndClearsConflictsOnly() {
        GameHotkeyIsolator.Engine<FakeCtx> engine = new GameHotkeyIsolator.Engine<FakeCtx>();
        AtomicInteger modActionCount = new AtomicInteger();
        AtomicInteger conflictClearCount = new AtomicInteger();

        engine.register(new GameHotkeyIsolator.Rule<FakeCtx>(
                "topdown", false, true,
                (ctx, key, scan, mods) -> ctx.inCardGame && key == ctx.topDownKey,
                (ctx, key, scan, action, mods) -> {
                    modActionCount.incrementAndGet();
                    return true;
                }));

        FakeCtx ctx = new FakeCtx();
        // Outside game: U passes straight through.
        assertFalse(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_U, 0,
                GameHotkeyIsolator.ACTION_PRESS, 0, false, false, conflictClearCount::incrementAndGet));
        assertEquals(0, modActionCount.get());
        assertEquals(0, conflictClearCount.get());

        // Inside active card game: U executes mod action exclusively & clears third-party conflicts.
        ctx.inCardGame = true;
        assertTrue(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_U, 0,
                GameHotkeyIsolator.ACTION_PRESS, 0, false, false, conflictClearCount::incrementAndGet));
        assertEquals(1, modActionCount.get());
        assertEquals(1, conflictClearCount.get());
        assertTrue(engine.isKeyIsolated(GLFW.GLFW_KEY_U));

        // Repeat swallowed symmetrically without double-firing non-repeat toggle.
        assertTrue(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_U, 0,
                GameHotkeyIsolator.ACTION_REPEAT, 0, false, false, conflictClearCount::incrementAndGet));
        assertEquals(1, modActionCount.get());

        // Release swallowed symmetrically and frees tracked state.
        assertTrue(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_U, 0,
                GameHotkeyIsolator.ACTION_RELEASE, 0, false, false, conflictClearCount::incrementAndGet));
        assertFalse(engine.isKeyIsolated(GLFW.GLFW_KEY_U));

        // Unbound / unrelated key passes straight through even inside card game.
        assertFalse(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_X, 0,
                GameHotkeyIsolator.ACTION_PRESS, 0, false, false, conflictClearCount::incrementAndGet));
        assertEquals(1, modActionCount.get());
    }

    @Test
    void safetyWhitelistAlwaysPassesEscF1ToF12BypassScreensAndFocusedTextInputs() {
        GameHotkeyIsolator.Engine<FakeCtx> engine = new GameHotkeyIsolator.Engine<FakeCtx>();
        AtomicInteger hits = new AtomicInteger();
        engine.register(new GameHotkeyIsolator.Rule<FakeCtx>(
                "catchall", false, true,
                (ctx, key, scan, mods) -> true,
                (ctx, key, scan, action, mods) -> {
                    hits.incrementAndGet();
                    return true;
                }));
        FakeCtx ctx = new FakeCtx();
        ctx.inCardGame = true;

        assertFalse(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_ESCAPE, 0,
                GameHotkeyIsolator.ACTION_PRESS, 0, false, false, null));
        for (int fk = GLFW.GLFW_KEY_F1; fk <= GLFW.GLFW_KEY_F12; fk++) {
            assertFalse(engine.handleKeyEvent(ctx, fk, 0,
                    GameHotkeyIsolator.ACTION_PRESS, 0, false, false, null), "F-key must bypass: " + fk);
            assertFalse(engine.handleScreenKeyPressed(ctx, fk, 0, 0, false, false, null));
        }
        assertFalse(engine.handleScreenKeyPressed(ctx, GLFW.GLFW_KEY_U, 0, 0, true, false, null),
                "Bypass screens (Chat/Pause/Options/Keybinds) must never be intercepted");
        assertFalse(engine.handleScreenKeyPressed(ctx, GLFW.GLFW_KEY_U, 0, 0, false, true, null),
                "Focused TextFieldWidget must never be intercepted");
        assertEquals(0, hits.get());
    }

    @Test
    void dynamicRemapFollowsNewKeyAndResetClearsStuckKeys() {
        GameHotkeyIsolator.Engine<FakeCtx> engine = new GameHotkeyIsolator.Engine<FakeCtx>();
        AtomicReference<Integer> lastKey = new AtomicReference<Integer>();
        engine.register(new GameHotkeyIsolator.Rule<FakeCtx>(
                "topdown", false, true,
                (ctx, key, scan, mods) -> ctx.inCardGame && key == ctx.topDownKey,
                (ctx, key, scan, action, mods) -> {
                    lastKey.set(Integer.valueOf(key));
                    return true;
                }));
        FakeCtx ctx = new FakeCtx();
        ctx.inCardGame = true;
        // Player remaps U -> J.
        ctx.topDownKey = GLFW.GLFW_KEY_J;
        assertFalse(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_U, 0,
                GameHotkeyIsolator.ACTION_PRESS, 0, false, false, null));
        assertTrue(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_J, 0,
                GameHotkeyIsolator.ACTION_PRESS, 0, false, false, null));
        assertEquals(Integer.valueOf(GLFW.GLFW_KEY_J), lastKey.get());
        assertTrue(engine.isKeyIsolated(GLFW.GLFW_KEY_J));

        // Disconnect / world switch reset clears isolatedKeys cleanly so zero keys get stuck.
        engine.reset();
        assertEquals(0, engine.isolatedCount());
        assertFalse(engine.isKeyIsolated(GLFW.GLFW_KEY_J));

        // Screen press followed by screen release symmetry (no double-fire on duplicate event).
        assertTrue(engine.handleScreenKeyPressed(ctx, GLFW.GLFW_KEY_J, 0, 0, false, false, null));
        assertTrue(engine.isKeyIsolated(GLFW.GLFW_KEY_J));
        assertTrue(engine.handleScreenKeyReleased(GLFW.GLFW_KEY_J, null));
        assertFalse(engine.isKeyIsolated(GLFW.GLFW_KEY_J));
    }

    @Test
    void mixinAndArchitectureContractsStayClean() throws Exception {
        String mixinJson = readUtf8("common/src/main/resources/ballsports.mixins.json");
        assertTrue(mixinJson.contains("\"KeyboardHandlerMixin\""),
                "KeyboardHandlerMixin must be registered in client array of ballsports.mixins.json");
        assertTrue(mixinJson.contains("\"defaultRequire\": 1"));

        String mixinSrc = readUtf8("common/src/main/java/io/github/hiroaaaa/ballsports/mixin/KeyboardHandlerMixin.java");
        assertFalse(mixinSrc.contains("@Redirect"));
        assertFalse(mixinSrc.contains("@Overwrite"));
        assertTrue(mixinSrc.contains("onKey(JIIII)V"), "Must declare full method descriptor onKey(JIIII)V");
        assertTrue(mixinSrc.contains("mc == null || mc.getWindow() == null"), "Must guard against null client/window");

        String isoSrc = readUtf8("common/src/main/java/io/github/hiroaaaa/ballsports/core/client/GameHotkeyIsolator.java");
        assertFalse(isoSrc.contains("io.github.hiroaaaa.ballsports.sport."),
                "GameHotkeyIsolator must hold zero core -> sport imports");
    }

    @Test
    void brokenTableReleasesHeldKeysBeforeNextTickAndLogoutDropsPendingPresses() {
        GameHotkeyIsolator.Engine<FakeCtx> engine = new GameHotkeyIsolator.Engine<FakeCtx>();
        FakeCtx ctx = new FakeCtx();
        engine.register(new GameHotkeyIsolator.Rule<FakeCtx>("board", true, true,
                (state, key, scan, mods) -> state.inCardGame && key == GLFW.GLFW_KEY_E,
                (state, key, scan, action, mods) -> true));
        ctx.inCardGame = true;
        assertTrue(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_E, 0, GLFW.GLFW_PRESS, 0, false, false, null));
        ctx.inCardGame = false;
        assertFalse(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_E, 0, GLFW.GLFW_REPEAT, 0, false, false, null));
        assertFalse(engine.handleKeyEvent(ctx, GLFW.GLFW_KEY_E, 0, GLFW.GLFW_RELEASE, 0, false, false, null));
        assertEquals(0, engine.isolatedCount());
        ctx.inCardGame = true;
        assertTrue(engine.handleScreenKeyPressed(ctx, GLFW.GLFW_KEY_E, 0, 0, false, false, null));
        ctx.inCardGame = false;
        assertFalse(engine.handleScreenKeyPressed(ctx, GLFW.GLFW_KEY_E, 0, 0, false, false, null));
        ctx.inCardGame = true;
        assertTrue(engine.handleScreenKeyPressed(ctx, GLFW.GLFW_KEY_E, 0, 0, false, false, null));
        engine.reset();
        assertEquals(0, engine.isolatedCount());
        for (int key : new int[]{GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_E, GLFW.GLFW_KEY_T,
                GLFW.GLFW_KEY_SLASH, GLFW.GLFW_KEY_Q}) {
            assertFalse(engine.handleKeyEvent(new FakeCtx(), key, 0, GLFW.GLFW_PRESS, 0, false, false, null));
        }
    }
}
