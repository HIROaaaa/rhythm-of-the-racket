package io.github.hiroaaaa.ballsports.core.client;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ThirdPartyHudSuppressorTest {

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    @Test
    void namespaceFilterPreservesVanillaSelfAndAllowlistOnly() {
        Set<String> allow = ThirdPartyHudSuppressor.normalizeAllowNamespaces(
                Arrays.asList("  AppleSkin ", "", null, "my_hud", "APPLESKIN"));
        assertEquals(new HashSet<String>(Arrays.asList("appleskin", "my_hud")), allow);

        assertFalse(ThirdPartyHudSuppressor.shouldCancelLayer("minecraft", true, allow));
        assertFalse(ThirdPartyHudSuppressor.shouldCancelLayer("MINECRAFT", true, allow));
        assertFalse(ThirdPartyHudSuppressor.shouldCancelLayer("ballsports", true, allow));
        assertFalse(ThirdPartyHudSuppressor.shouldCancelLayer("appleskin", true, allow));
        assertFalse(ThirdPartyHudSuppressor.shouldCancelLayer("my_hud", true, allow));
        assertFalse(ThirdPartyHudSuppressor.shouldCancelLayer("", true, allow));
        assertFalse(ThirdPartyHudSuppressor.shouldCancelLayer(null, true, allow));

        assertTrue(ThirdPartyHudSuppressor.shouldCancelLayer("xaerohud", true, allow));
        assertTrue(ThirdPartyHudSuppressor.shouldCancelLayer("xaerominimap", true, allow));
        assertTrue(ThirdPartyHudSuppressor.shouldCancelLayer("jade", true, allow));
        assertTrue(ThirdPartyHudSuppressor.shouldCancelLayer("journeymap", true, allow));
        assertTrue(ThirdPartyHudSuppressor.shouldCancelLayer("ftbchunks", true, allow));

        // Setting off / screen open / game inactive always pass through.
        assertFalse(ThirdPartyHudSuppressor.shouldSuppress(false, false, true));
        assertFalse(ThirdPartyHudSuppressor.shouldSuppress(true, true, true));
        assertFalse(ThirdPartyHudSuppressor.shouldSuppress(true, false, false));
        assertTrue(ThirdPartyHudSuppressor.shouldSuppress(true, false, true));
        assertFalse(ThirdPartyHudSuppressor.shouldCancelLayer("xaerohud", false, Collections.<String>emptySet()));
    }

    @Test
    void hideGuiBracketSavesAndRestoresOriginalF1StateSafely() {
        ThirdPartyHudSuppressor.HideGuiBracket bracket = new ThirdPartyHudSuppressor.HideGuiBracket();

        // Normal frame with F1 off (false -> true -> false).
        assertFalse(bracket.isActive());
        assertTrue(bracket.begin(true, false));
        assertTrue(bracket.isActive());
        assertFalse(bracket.restore(true));
        assertFalse(bracket.isActive());

        // Normal frame with F1 already on (true -> true -> true).
        assertTrue(bracket.begin(true, true));
        assertTrue(bracket.isActive());
        assertTrue(bracket.restore(true));
        assertFalse(bracket.isActive());

        // Double begin while active must not overwrite original saved false with true.
        assertTrue(bracket.begin(true, false));
        assertTrue(bracket.begin(true, true));
        assertFalse(bracket.restore(true));

        // Inactive restore must not alter player's manual F1 state.
        assertTrue(bracket.restore(true));
        assertFalse(bracket.restore(false));

        // Exception path simulation: tick/disconnect calls restore after mid-frame throw.
        assertTrue(bracket.begin(true, false));
        try {
            throw new IllegalStateException("simulated third-party render error");
        } catch (IllegalStateException expected) {
            assertFalse(bracket.restore(true));
        }
        assertFalse(bracket.isActive());

        // Entering with shouldSuppress=false while previously active immediately releases.
        assertTrue(bracket.begin(true, false));
        assertFalse(bracket.begin(false, true));
        assertFalse(bracket.isActive());
    }

    @Test
    void defaultClientSettingsEnableSuppressionWithEmptyAllowlist() {
        BallSportsClientSettings.Data defaults = new BallSportsClientSettings.Data();
        assertTrue(defaults.hideThirdPartyHudInGame);
        assertNotNull(defaults.thirdPartyHudAllowNamespaces);
        assertTrue(defaults.thirdPartyHudAllowNamespaces.isEmpty());
    }

    @Test
    void allFourteenGameDetectorsAreRegisteredWithoutCoreToSportCoupling() throws Exception {
        assertEquals(14, ThirdPartyHudSuppressor.ALL_GAME_IDS.size());
        assertEquals(14, new HashSet<String>(ThirdPartyHudSuppressor.ALL_GAME_IDS).size());

        String suppressorSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/client/ThirdPartyHudSuppressor.java")),
                StandardCharsets.UTF_8);
        assertFalse(suppressorSrc.contains("io.github.hiroaaaa.ballsports.sport."),
                "ThirdPartyHudSuppressor must stay decoupled from concrete sport packages");

        String clientSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/client/BallSportsClient.java")),
                StandardCharsets.UTF_8);
        for (String id : ThirdPartyHudSuppressor.ALL_GAME_IDS) {
            String constName = "GAME_" + id.toUpperCase(java.util.Locale.ROOT);
            assertTrue(clientSrc.contains("registerDetector(ThirdPartyHudSuppressor." + constName),
                    "Missing detector registration in BallSportsClient for " + id);
        }

        // Verify Forge wiring orders restore strictly BEFORE HudPriority.renderTopmost.
        String forgeSrc = new String(Files.readAllBytes(resolveRepoFile(
                "forge/src/main/java/io/github/hiroaaaa/ballsports/forge/ForgeClientPlatformHelper.java")),
                StandardCharsets.UTF_8);
        assertTrue(forgeSrc.contains("RenderGuiOverlayEvent.Pre.class"));
        assertTrue(forgeSrc.contains("RenderGuiEvent.Pre.class"));
        assertTrue(forgeSrc.contains("EventPriority.LOWEST, true, RenderGuiEvent.Pre.class"));
        assertTrue(forgeSrc.contains("EventPriority.HIGHEST, false, RenderGuiEvent.Post.class"));
        assertTrue(forgeSrc.contains("TickEvent.RenderTickEvent.class"));
        assertTrue(forgeSrc.contains("TickEvent.ClientTickEvent"));
        assertTrue(forgeSrc.contains("ClientPlayerNetworkEvent.LoggingOut"));
        int postRestoreIdx = forgeSrc.indexOf("ThirdPartyHudSuppressor.endHideGuiBracket(mc);");
        int topmostIdx = forgeSrc.indexOf("HudPriority.renderTopmost(");
        assertTrue(postRestoreIdx > 0 && topmostIdx > postRestoreIdx,
                "hideGui must be restored BEFORE HudPriority.renderTopmost renders mod HUDs");
        assertTrue(forgeSrc.contains("ThirdPartyHudSuppressor.beginFrame(mc);"),
                "RenderGuiEvent.Pre(HIGHEST) must populate per-frame suppression cache once");
        assertTrue(forgeSrc.contains("BallSportsClient.hasVisibleModHud(mc)"),
                "RenderGuiEvent.Post must skip topmost flush when no mod HUD can draw");
    }

    @Test
    void frameCacheEvaluatesDetectorsExactlyOncePerFrameAcrossThirtyLayerQueries() {
        ThirdPartyHudSuppressor.FrameCache cache = new ThirdPartyHudSuppressor.FrameCache();
        final int[] calls = new int[1];

        assertTrue(cache.begin(true, false, () -> {
            calls[0]++;
            return true;
        }));
        assertEquals(1, calls[0]);
        assertTrue(cache.isValid());
        assertTrue(cache.isAnyGameActive());

        // Simulate 30 RenderGuiOverlayEvent.Pre + Pre/Post queries in the same frame.
        for (int i = 0; i < 32; i++) {
            assertTrue(cache.isSuppressed(true, false));
            assertFalse(cache.isSuppressed(false, false));
            assertFalse(cache.isSuppressed(true, true));
        }
        assertEquals(1, calls[0], "Detectors must be evaluated only once per frame");

        // Clearing cache at frame end resets state cleanly.
        cache.clear();
        assertFalse(cache.isValid());
        assertFalse(cache.isAnyGameActive());
        assertFalse(cache.isSuppressed(true, false));

        // Disabled setting or open screen skips detector evaluation completely.
        assertFalse(cache.begin(false, false, () -> {
            calls[0]++;
            return true;
        }));
        assertFalse(cache.begin(true, true, () -> {
            calls[0]++;
            return true;
        }));
        assertEquals(1, calls[0], "Disabled or screen-open frames must not evaluate detectors");
    }
}
