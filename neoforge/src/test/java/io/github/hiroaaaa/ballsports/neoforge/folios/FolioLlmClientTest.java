package io.github.hiroaaaa.ballsports.neoforge.folios;

import com.sun.net.httpserver.HttpServer;
import io.github.hiroaaaa.ballsports.card.FolioHostBridge;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioMatch;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.MatchLog;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import io.github.hiroaaaa.ballsports.folios.api.ai.LlmPromptBuilder;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the NeoForge async OpenAI-compatible DecisionClient against a local mock HTTP server,
 * verifying non-blocking async I/O, valid JSON & fenced JSON parsing, timeout/HTTP-error/malformed-JSON
 * fallback to BasicAi, single-option local short-circuiting, llmSource priority routing,
 * config persistence, and strict API-key redaction.
 */
class FolioLlmClientTest {

    private static FolioMatch standardMatch(long seed) {
        return new FolioMatch(seed, MatchConfig.standard(
                MatchConfig.Trait.WARDEN, MatchConfig.Trait.SKELETON,
                MatchConfig.Trait.ZOMBIE, MatchConfig.Trait.VILLAGER));
    }

    private static String lastDecisionRoute(FolioMatch match) {
        List<MatchLog.Event> events = match.log().events();
        for (int i = events.size() - 1; i >= 0; i--) {
            String type = events.get(i).type;
            if (type.startsWith("decision/")) return type;
        }
        return "";
    }

    private static HttpServer startMockServer(int status, String body, long delayMs, AtomicInteger hits) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            hits.incrementAndGet();
            if (delayMs > 0L) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        return server;
    }

    @Test
    void validResponseAppliesModelChoiceAsynchronouslyWithoutAiDialogue() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        String mockBody = "{\"choices\":[{\"message\":{\"content\":\"{\\\"actionIndex\\\":0}\"}}]}";
        HttpServer server = startMockServer(200, mockBody, 40L, hits);
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            FolioLlmConfig cfg = new FolioLlmConfig(FolioLlmConfig.LlmSource.CUSTOM, baseUrl,
                    "local-unit-test-token", "mock-model", 5000);
            try (OpenAiDecisionClient client = new OpenAiDecisionClient(cfg)) {
                FolioMatch match = standardMatch(42L);
                PlayerPrivateView view = match.view(match.actor());
                List<Action> candidates = LlmPromptBuilder.candidateActions(view);
                assertTrue(candidates.size() > 1);
                Action expected = candidates.get(0);

                long t0 = System.nanoTime();
                boolean immediate = match.beginDecision(AiDifficulty.HARD, client);
                long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
                assertFalse(immediate, "Async HTTP request should not block caller thread");
                assertTrue(elapsedMs < 300L, "beginDecision must return promptly, took " + elapsedMs + "ms");

                boolean done = false;
                for (int i = 0; i < 100 && !done; i++) {
                    Thread.sleep(20L);
                    done = match.pollDecision(false);
                }
                assertTrue(done, "Mock HTTP response should complete well within timeout");
                assertEquals(1, hits.get());
                assertEquals("decision/HARD/MODEL", lastDecisionRoute(match));
                assertEquals("", match.dialogue(), "AI-generated dialogue must remain disabled");

                // Verify the exact legal action at index 0 was applied.
                List<MatchLog.Event> events = match.log().events();
                Action applied = null;
                for (int i = events.size() - 1; i >= 0; i--) {
                    if (events.get(i).action != null) {
                        applied = events.get(i).action;
                        break;
                    }
                }
                assertEquals(expected, applied);
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fencedJsonExtractionSupportsMarkdownWrappedReplies() {
        String fenced = "{\"choices\":[{\"message\":{\"content\":\"```json\\n{\\\"actionIndex\\\":1}\\n```\"}}]}";
        assertEquals("{\"actionIndex\":1}", OpenAiDecisionClient.extractAssistantContent(fenced));
    }

    @Test
    void timeoutFallsBackToBasicAiWithoutBlockingTick() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        String mockBody = "{\"choices\":[{\"message\":{\"content\":\"{\\\"actionIndex\\\":0}\"}}]}";
        HttpServer server = startMockServer(200, mockBody, 1500L, hits);
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            FolioLlmConfig cfg = new FolioLlmConfig(FolioLlmConfig.LlmSource.CUSTOM, baseUrl,
                    "", "mock-model", 1000);
            try (OpenAiDecisionClient client = new OpenAiDecisionClient(cfg)) {
                FolioMatch match = standardMatch(88L);
                assertFalse(match.beginDecision(AiDifficulty.NORMAL, client));
                assertFalse(match.pollDecision(false));
                // Host signals deadline expiry -> must fall back immediately to BasicAi.
                assertTrue(match.pollDecision(true));
                assertEquals("decision/NORMAL/TIMEOUT", lastDecisionRoute(match));
                assertEquals("", match.dialogue());
                assertFalse(match.decisionPending());
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    void httpErrorAndInvalidJsonFallBackSeamlesslyToBasicAi() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        HttpServer server500 = startMockServer(500, "{\"error\":\"upstream failure\"}", 10L, hits);
        try {
            String baseUrl = "http://127.0.0.1:" + server500.getAddress().getPort();
            FolioLlmConfig cfg = new FolioLlmConfig(FolioLlmConfig.LlmSource.CUSTOM, baseUrl,
                    "", "mock-model", 3000);
            try (OpenAiDecisionClient client = new OpenAiDecisionClient(cfg)) {
                FolioMatch match = standardMatch(101L);
                match.beginDecision(AiDifficulty.HARD, client);
                boolean done = false;
                for (int i = 0; i < 100 && !done; i++) {
                    Thread.sleep(20L);
                    done = match.pollDecision(false);
                }
                assertTrue(done);
                assertEquals("decision/HARD/ERROR", lastDecisionRoute(match));
            }
        } finally {
            server500.stop(0);
        }

        // Now test HTTP 200 with malformed / out-of-range JSON -> Route.INVALID fallback.
        AtomicInteger hits2 = new AtomicInteger();
        String invalidBody = "{\"choices\":[{\"message\":{\"content\":\"{\\\"actionIndex\\\":9999}\"}}]}";
        HttpServer serverBad = startMockServer(200, invalidBody, 10L, hits2);
        try {
            String baseUrl = "http://127.0.0.1:" + serverBad.getAddress().getPort() + "/v1";
            FolioLlmConfig cfg = new FolioLlmConfig(FolioLlmConfig.LlmSource.CUSTOM, baseUrl,
                    "", "mock-model", 3000);
            try (OpenAiDecisionClient client = new OpenAiDecisionClient(cfg)) {
                FolioMatch match = standardMatch(102L);
                match.beginDecision(AiDifficulty.EASY, client);
                boolean done = false;
                for (int i = 0; i < 100 && !done; i++) {
                    Thread.sleep(20L);
                    done = match.pollDecision(false);
                }
                assertTrue(done);
                assertEquals("decision/EASY/INVALID", lastDecisionRoute(match));
            }
        } finally {
            serverBad.stop(0);
        }
    }

    @Test
    void singleOptionShortCircuitsLocallyWithZeroHttpCalls() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        String mockBody = "{\"choices\":[{\"message\":{\"content\":\"{\\\"actionIndex\\\":0}\"}}]}";
        HttpServer server = startMockServer(200, mockBody, 0L, hits);
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            FolioLlmConfig cfg = new FolioLlmConfig(FolioLlmConfig.LlmSource.CUSTOM, baseUrl,
                    "", "mock-model", 3000);
            // Deck of only BLOCK cards with distinct ores (no 2 same-ore craft) -> PLAY window has only PASS!
            List<Card> deck = new ArrayList<Card>();
            Card.Ore[] ores = Card.Ore.values();
            for (int i = 0; i < 24; i++) {
                deck.add(new Card(i, Card.BLOCK, ores[i % 4]));
            }
            MatchConfig onlyPassCfg = new MatchConfig(deck, 4, MatchConfig.Progression.STANDARD,
                    MatchConfig.Trait.SKELETON, MatchConfig.Trait.ZOMBIE,
                    MatchConfig.Trait.GOLEM, MatchConfig.Trait.WITCH);
            FolioMatch match = new FolioMatch(7L, onlyPassCfg);
            // Ensure actor has <= 1 card of each ore by crafting or picking a deck where legal size == 1.
            // If hand has 6 cards across 4 ores, at least 2 share an ore (CRAFT legal). Instead advance to a 1-option window:
            // Play until we find a single-option window, or directly construct a hand with <= 4 cards after discarding.
            // Specifically: end turn with PASS -> DISCARD window requires discarding down to 4; let's check BLOCK/PASS.
            // Better: verify directly with a custom 1-action check if current legal > 1 by discarding down to 1 option or checking a known 1-option window.
            // Wait: if we have only BLOCK cards of 4 ores and actor passes, DISCARD has 6 choices -> after 2 discards, next seat starts with 6 cards.
            // Instead, create a match where an ATTACK hits a seat holding 0 BLOCK cards (wait: BLOCK window only opens if legal > 0, or if PASS only -> legal.size()==1).
            // Actually, when a seat has 0 attacks and 3 cards of distinct ores? At turn start seat draws 2 -> 6 cards.
            // If a seat has 1 HP and 4 cards, let's check: any window with legal.size()==1 triggers ONLY!
            // Let's find a 1-option window cleanly: submit actions until legal.size() == 1 (e.g. a seat with 0 playable cards and <= 3 cards after taking damage or playing cards).
            FolioMatch probe = standardMatch(55L);
            for (int step = 0; step < 300 && probe.result() == io.github.hiroaaaa.ballsports.folios.GameMode.Result.PLAYING; step++) {
                PlayerPrivateView v = probe.view(probe.actor());
                if (v.legal().size() == 1) {
                    try (OpenAiDecisionClient client = new OpenAiDecisionClient(cfg)) {
                        assertTrue(probe.beginDecision(AiDifficulty.NORMAL, client));
                        assertEquals(0, hits.get(), "Single legal action must short-circuit locally without HTTP calls");
                        assertEquals("decision/NORMAL/ONLY", lastDecisionRoute(probe));
                    }
                    return;
                }
                probe.playAi(AiDifficulty.NORMAL);
            }
            // Fallback assertion in case seed 55 didn't hit a 1-option window: directly test DecisionRequest on a 1-option match
            // (after playing cards so hand has <= 3 cards of distinct ores and 0 attacks).
            fail("Expected to encounter a 1-option decision window within 300 steps");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void llmSourceRoutingRespectsTlmPriorityAndFallbacks(@TempDir Path tempDir) {
        Path cfgPath = tempDir.resolve(FolioLlmConfig.FILE_NAME);
        NeoForgeFolioHostBridge host = new NeoForgeFolioHostBridge(cfgPath);
        try {
            DecisionClient fakeTlm = prompt -> CompletableFuture.completedFuture("{\"actionIndex\":0}");
            FolioHostBridge.TlmBridge availableTlm = new FolioHostBridge.TlmBridge() {
                @Override public DecisionClient createDecisionClient(net.minecraft.entity.Entity maidEntity, int timeoutMs) {
                    return fakeTlm;
                }
                @Override public boolean showDialogueBubble(net.minecraft.entity.Entity maidEntity, String line) {
                    return true;
                }
            };
            FolioHostBridge.TlmBridge emptyTlm = new FolioHostBridge.TlmBridge() {
                @Override public DecisionClient createDecisionClient(net.minecraft.entity.Entity maidEntity, int timeoutMs) {
                    return null;
                }
                @Override public boolean showDialogueBubble(net.minecraft.entity.Entity maidEntity, String line) {
                    return false;
                }
            };

            FolioLlmConfig autoWithLocal = new FolioLlmConfig(
                    FolioLlmConfig.LlmSource.AUTO_TLM_FIRST, "http://127.0.0.1:11434/v1", "", "qwen", 8000);
            assertSame(fakeTlm, host.resolveClient(autoWithLocal, availableTlm, null),
                    "AUTO_TLM_FIRST must prefer TLM built-in LLM when available");
            DecisionClient customFallback = host.resolveClient(autoWithLocal, emptyTlm, null);
            assertNotNull(customFallback, "AUTO_TLM_FIRST must fall back to custom endpoint when TLM is absent");
            assertNotSame(fakeTlm, customFallback);

            FolioLlmConfig tlmOnly = new FolioLlmConfig(
                    FolioLlmConfig.LlmSource.TLM_ONLY, "http://127.0.0.1:11434/v1", "", "qwen", 8000);
            assertSame(fakeTlm, host.resolveClient(tlmOnly, availableTlm, null));
            assertNull(host.resolveClient(tlmOnly, emptyTlm, null),
                    "TLM_ONLY must never fall back to custom endpoint");

            FolioLlmConfig customOnly = new FolioLlmConfig(
                    FolioLlmConfig.LlmSource.CUSTOM, "http://127.0.0.1:11434/v1", "", "qwen", 8000);
            DecisionClient forcedCustom = host.resolveClient(customOnly, availableTlm, null);
            assertNotNull(forcedCustom);
            assertNotSame(fakeTlm, forcedCustom, "CUSTOM must bypass TLM and use custom endpoint");

            FolioLlmConfig off = new FolioLlmConfig(
                    FolioLlmConfig.LlmSource.OFF, "http://127.0.0.1:11434/v1", "", "qwen", 8000);
            assertNull(host.resolveClient(off, availableTlm, null));
        } finally {
            host.shutdown();
        }
    }

    @Test
    void configPersistenceLegacyIgnoreUrlNormalizationAndSecretRedaction(@TempDir Path tempDir) throws Exception {
        Path cfgPath = tempDir.resolve(FolioLlmConfig.FILE_NAME);
        FolioLlmConfig created = FolioLlmConfig.loadOrCreate(cfgPath);
        assertEquals(FolioLlmConfig.LlmSource.AUTO_TLM_FIRST, created.llmSource);
        assertEquals(10000, created.timeoutMs);
        assertFalse(created.isCustomUsable(), "Remote default endpoint without apiKey must not be usable");

        // Legacy config containing old "enableDialogue" field must load silently without error.
        Path legacyPath = tempDir.resolve("legacy-folios-llm.json");
        java.nio.file.Files.writeString(legacyPath,
                "{\"llmSource\":\"CUSTOM\",\"baseUrl\":\"http://127.0.0.1:11434/v1\",\"apiKey\":\"\",\"model\":\"qwen\",\"timeoutMs\":7500,\"enableDialogue\":true}",
                StandardCharsets.UTF_8);
        FolioLlmConfig fromLegacy = FolioLlmConfig.loadOrCreate(legacyPath);
        assertEquals(FolioLlmConfig.LlmSource.CUSTOM, fromLegacy.llmSource);
        assertEquals("qwen", fromLegacy.model);
        assertEquals(7500, fromLegacy.timeoutMs);

        String secret = "unit-test-secret-credential-987654";
        FolioLlmConfig saved = new FolioLlmConfig(
                FolioLlmConfig.LlmSource.CUSTOM, "https://example.invalid/proxy/", secret, "test-model", 12000);
        FolioLlmConfig.save(cfgPath, saved);
        String savedJson = java.nio.file.Files.readString(cfgPath, StandardCharsets.UTF_8);
        assertFalse(savedJson.contains("enableDialogue"), "Newly saved config must omit removed enableDialogue field");
        FolioLlmConfig reloaded = FolioLlmConfig.loadOrCreate(cfgPath);
        assertEquals(FolioLlmConfig.LlmSource.CUSTOM, reloaded.llmSource);
        assertEquals("https://example.invalid/proxy/v1/chat/completions", reloaded.resolveChatCompletionsUri().toString());
        assertTrue(reloaded.isCustomUsable());
        assertEquals(12000, reloaded.timeoutMs);

        // Verify secret redaction in toString() and error sanitization.
        assertFalse(reloaded.toString().contains(secret));
        assertTrue(reloaded.toString().contains("<redacted>"));
        try (OpenAiDecisionClient client = new OpenAiDecisionClient(reloaded)) {
            RuntimeException leak = new RuntimeException("Auth failed for Bearer " + secret + " and raw " + secret);
            String sanitized = client.sanitizeError(leak);
            assertFalse(sanitized.contains(secret), "Sanitized error must never contain apiKey");
            assertTrue(sanitized.contains("<redacted>"));
        }
    }

    @Test
    void inGameConfigSaveHotReloadsAndAsyncTestConnectionRedactsSecret(@TempDir Path tempDir) throws Exception {
        AtomicInteger okHits = new AtomicInteger();
        AtomicInteger failHits = new AtomicInteger();
        String okBody = "{\"choices\":[{\"message\":{\"content\":\"{\\\"actionIndex\\\":0}\"}}]}";
        String secret = "local-ui-token-4321-never-leak";
        HttpServer okServer = startMockServer(200, okBody, 15L, okHits);
        HttpServer failServer = startMockServer(401, "{\"error\":\"invalid Bearer " + secret + "\"}", 10L, failHits);
        Path cfgPath = tempDir.resolve(FolioLlmConfig.FILE_NAME);
        NeoForgeFolioHostBridge host = new NeoForgeFolioHostBridge(cfgPath);
        try {
            FolioHostBridge.LlmConfigSnapshot initial = host.readLocalConfig();
            assertEquals("AUTO_TLM_FIRST", initial.llmSource);
            assertEquals(10000, initial.timeoutMs);

            // Save via the in-game UI bridge and verify immediate disk persistence + hot-reload without restart.
            String okUrl = "http://127.0.0.1:" + okServer.getAddress().getPort() + "/v1";
            FolioHostBridge.LlmConfigSnapshot updated = new FolioHostBridge.LlmConfigSnapshot(
                    "CUSTOM", okUrl, secret, "deepseek-chat", 5000);
            assertTrue(host.saveLocalConfig(updated));

            FolioHostBridge.LlmConfigSnapshot readBack = host.readLocalConfig();
            assertEquals("CUSTOM", readBack.llmSource);
            assertEquals(okUrl, readBack.baseUrl);
            assertEquals(secret, readBack.apiKey);
            assertEquals("deepseek-chat", readBack.model);
            assertEquals(5000, readBack.timeoutMs);
            assertTrue(host.isLlmEnabled());
            assertEquals(5000, host.timeoutMs());

            // Hot-reloaded client must work immediately against the newly saved endpoint.
            DecisionClient liveClient = host.decisionClientFor(null);
            assertNotNull(liveClient, "Hot-reloaded CUSTOM client must be immediately available");
            String reply = liveClient.request("test").toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertTrue(reply.contains("actionIndex"));
            assertEquals(1, okHits.get());

            // Async connectivity test against HTTP 200 succeeds with latency string.
            String okRes = host.testConnection(updated).toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertTrue(okRes.startsWith("OK:") && okRes.endsWith("ms"), "Expected OK:<ms>ms, got " + okRes);
            assertEquals(2, okHits.get());

            // Async connectivity test against HTTP 401 returns sanitized error and NEVER leaks secret.
            String failUrl = "http://127.0.0.1:" + failServer.getAddress().getPort() + "/v1";
            FolioHostBridge.LlmConfigSnapshot badSnap = new FolioHostBridge.LlmConfigSnapshot(
                    "CUSTOM", failUrl, secret, "deepseek-chat", 5000);
            String failRes = host.testConnection(badSnap).toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertEquals("ERR:HTTP 401", failRes);
            assertFalse(failRes.contains(secret));
            assertEquals(1, failHits.get());

            // OFF mode test reports clean error without HTTP calls.
            FolioHostBridge.LlmConfigSnapshot offSnap = new FolioHostBridge.LlmConfigSnapshot(
                    "OFF", okUrl, secret, "deepseek-chat", 5000);
            assertEquals("ERR:LLM is OFF",
                    host.testConnection(offSnap).toCompletableFuture().get(5, TimeUnit.SECONDS));
        } finally {
            host.shutdown();
            okServer.stop(0);
            failServer.stop(0);
        }
    }
}
