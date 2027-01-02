package io.github.hiroaaaa.ballsports.neoforge.folios;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Asynchronous OpenAI-compatible {@link DecisionClient} executing HTTP I/O on a dedicated
 * daemon worker pool so the Minecraft server tick thread is never blocked.
 */
public final class OpenAiDecisionClient implements DecisionClient, AutoCloseable {
    private static final String SYSTEM_PROMPT =
            "You are playing Spirit Folios 2v2. Protect and assist [自己/SELF] and [队友/ALLY]; "
            + "focus fire and disrupt [对手/ENEMY]; never attack/debuff [队友/ALLY] or heal/buff [对手/ENEMY]. "
            + "Return ONLY a raw JSON object {\"actionIndex\":int} with no markdown or extra keys.";

    private final FolioLlmConfig config;
    private final ExecutorService executor;
    private final boolean ownsExecutor;
    private final HttpClient httpClient;

    public OpenAiDecisionClient(FolioLlmConfig config) {
        this(config, createDaemonPool(), true);
    }

    public OpenAiDecisionClient(FolioLlmConfig config, ExecutorService sharedExecutor) {
        this(config, Objects.requireNonNull(sharedExecutor), false);
    }

    private OpenAiDecisionClient(FolioLlmConfig config, ExecutorService executor, boolean ownsExecutor) {
        this.config = Objects.requireNonNull(config);
        this.executor = executor;
        this.ownsExecutor = ownsExecutor;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(config.timeoutMs))
                .executor(executor)
                .build();
    }

    public static ExecutorService createDaemonPool() {
        AtomicInteger counter = new AtomicInteger(1);
        ThreadFactory factory = runnable -> {
            Thread t = new Thread(runnable, "ballsports-folios-llm-" + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
        return Executors.newFixedThreadPool(2, factory);
    }

    @Override
    public CompletionStage<String> request(String prompt) {
        URI endpoint = config.resolveChatCompletionsUri();
        if (!config.isCustomUsable() || endpoint == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("Custom LLM client disabled or unconfigured"));
        }
        String body = buildRequestBody(prompt);
        HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofMillis(config.timeoutMs))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (!config.apiKey.isEmpty()) {
            builder.header("Authorization", "Bearer " + config.apiKey);
        }
        HttpRequest request = builder.build();
        try {
            return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .orTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
                    .thenApply(response -> {
                        int status = response.statusCode();
                        if (status < 200 || status >= 300) {
                            throw new IllegalStateException("HTTP " + status + " from " + config.safeEndpointSummary());
                        }
                        return extractAssistantContent(response.body());
                    })
                    .whenComplete((result, err) -> {
                        if (err != null) {
                            BallSportsMod.LOGGER.warn("[ballsports] Spirit Folios LLM request fallback ({}): {}",
                                    config.safeEndpointSummary(), sanitizeError(err));
                        }
                    });
        } catch (RuntimeException failure) {
            BallSportsMod.LOGGER.warn("[ballsports] Spirit Folios LLM dispatch failed ({}): {}",
                    config.safeEndpointSummary(), sanitizeError(failure));
            return CompletableFuture.failedFuture(failure);
        }
    }

    String buildRequestBody(String userPrompt) {
        JsonObject root = new JsonObject();
        root.addProperty("model", config.model);
        root.addProperty("temperature", 0.2);
        root.addProperty("max_tokens", 32);
        JsonObject format = new JsonObject();
        format.addProperty("type", "json_object");
        root.add("response_format", format);

        JsonArray messages = new JsonArray();
        JsonObject sys = new JsonObject();
        sys.addProperty("role", "system");
        sys.addProperty("content", SYSTEM_PROMPT);
        messages.add(sys);

        JsonObject usr = new JsonObject();
        usr.addProperty("role", "user");
        usr.addProperty("content", userPrompt == null ? "" : userPrompt);
        messages.add(usr);

        root.add("messages", messages);
        return root.toString();
    }

    /**
     * Extracts {@code choices[0].message.content} from an OpenAI-compatible response body.
     * Strips optional outer markdown code fences while letting {@code LlmDecisionParser}
     * strictly validate the JSON payload itself.
     */
    static String extractAssistantContent(String responseBody) {
        if (responseBody == null || responseBody.isEmpty()) {
            throw new IllegalArgumentException("Empty response body");
        }
        JsonElement parsed = JsonParser.parseString(responseBody);
        if (!parsed.isJsonObject()) {
            throw new IllegalArgumentException("Non-object response");
        }
        JsonObject root = parsed.getAsJsonObject();
        JsonArray choices = root.has("choices") && root.get("choices").isJsonArray()
                ? root.getAsJsonArray("choices") : null;
        if (choices == null || choices.isEmpty()) {
            throw new IllegalArgumentException("Missing choices");
        }
        JsonObject first = choices.get(0).getAsJsonObject();
        JsonObject message = first.has("message") && first.get("message").isJsonObject()
                ? first.getAsJsonObject("message") : null;
        if (message == null || !message.has("content") || !message.get("content").isJsonPrimitive()) {
            throw new IllegalArgumentException("Missing message.content");
        }
        String content = message.get("content").getAsString().trim();
        if (content.startsWith("```")) {
            int firstNewline = content.indexOf('\n');
            int closingFence = content.lastIndexOf("```");
            if (firstNewline > 0 && closingFence > firstNewline) {
                content = content.substring(firstNewline + 1, closingFence).trim();
            }
        }
        return content;
    }

    /** Never leaks apiKey or Authorization tokens into log lines. */
    String sanitizeError(Throwable err) {
        Throwable root = err;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String msg = root.getMessage();
        if (msg == null || msg.isEmpty()) {
            return root.getClass().getSimpleName();
        }
        String safe = msg;
        if (!config.apiKey.isEmpty()) {
            safe = safe.replace(config.apiKey, "<redacted>");
        }
        safe = safe.replaceAll("(?i)Bearer\\s+[A-Za-z0-9._\\-]+", "Bearer <redacted>");
        if (safe.length() > 160) {
            safe = safe.substring(0, 160);
        }
        return root.getClass().getSimpleName() + ": " + safe;
    }

    /**
     * Lightweight asynchronous connectivity probe for the in-game LLM settings screen.
     * Never blocks the caller thread and always redacts {@code apiKey} from returned text.
     */
    public CompletionStage<String> testConnection() {
        URI endpoint = config.resolveChatCompletionsUri();
        if (endpoint == null) {
            return CompletableFuture.completedFuture("ERR:Invalid Base URL");
        }
        if (!config.isCustomUsable()) {
            return CompletableFuture.completedFuture("ERR:API Key required for remote endpoint");
        }
        JsonObject root = new JsonObject();
        root.addProperty("model", config.model);
        root.addProperty("max_tokens", 8);
        root.addProperty("temperature", 0);
        JsonArray messages = new JsonArray();
        JsonObject usr = new JsonObject();
        usr.addProperty("role", "user");
        usr.addProperty("content", "ping");
        messages.add(usr);
        root.add("messages", messages);

        HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofMillis(Math.min(config.timeoutMs, 12000)))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(root.toString(), StandardCharsets.UTF_8));
        if (!config.apiKey.isEmpty()) {
            builder.header("Authorization", "Bearer " + config.apiKey);
        }
        final long startNs = System.nanoTime();
        try {
            return httpClient.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    .orTimeout(Math.min(config.timeoutMs, 12000), TimeUnit.MILLISECONDS)
                    .handle((resp, err) -> {
                        long ms = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
                        if (err != null) {
                            return "ERR:" + sanitizeError(err);
                        }
                        int code = resp.statusCode();
                        if (code >= 200 && code < 300) {
                            return "OK:" + ms + "ms";
                        }
                        return "ERR:HTTP " + code;
                    });
        } catch (RuntimeException failure) {
            return CompletableFuture.completedFuture("ERR:" + sanitizeError(failure));
        }
    }

    @Override
    public void close() {
        if (ownsExecutor) {
            executor.shutdownNow();
        }
    }
}
