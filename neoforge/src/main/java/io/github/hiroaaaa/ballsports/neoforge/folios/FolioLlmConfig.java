package io.github.hiroaaaa.ballsports.neoforge.folios;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Local-only configuration for Spirit Folios LLM decisions.
 *
 * <p>Stored at {@code config/ballsports-folios-llm.json}. Supports prioritizing Touhou Little Maid's
 * built-in LLM configuration ({@link LlmSource#AUTO_TLM_FIRST} / {@link LlmSource#TLM_ONLY}) as well
 * as an optional standalone OpenAI-compatible override ({@link LlmSource#CUSTOM}). The {@code apiKey}
 * field is strictly host-local and is never synced over the network or written to logs.</p>
 */
public final class FolioLlmConfig {
    public enum LlmSource {
        AUTO_TLM_FIRST,
        TLM_ONLY,
        CUSTOM,
        OFF;

        public static LlmSource parseOrDefault(String raw, LlmSource fallback) {
            if (raw == null || raw.trim().isEmpty()) return fallback;
            String norm = raw.trim().toUpperCase(Locale.ROOT);
            for (LlmSource s : values()) {
                if (s.name().equals(norm)) return s;
            }
            return fallback;
        }
    }

    public static final String FILE_NAME = "ballsports-folios-llm.json";
    public static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";
    public static final String DEFAULT_MODEL = "gpt-4o-mini";
    public static final int DEFAULT_TIMEOUT_MS = 10000;
    public static final int MIN_TIMEOUT_MS = 1000;
    public static final int MAX_TIMEOUT_MS = 60000;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public final LlmSource llmSource;
    public final String baseUrl;
    public final String apiKey;
    public final String model;
    public final int timeoutMs;
    public final boolean enableDialogue;

    public FolioLlmConfig(LlmSource llmSource, String baseUrl, String apiKey, String model,
                          int timeoutMs, boolean enableDialogue) {
        this.llmSource = llmSource == null ? LlmSource.AUTO_TLM_FIRST : llmSource;
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null || model.trim().isEmpty() ? DEFAULT_MODEL : model.trim();
        this.timeoutMs = clampTimeout(timeoutMs);
        this.enableDialogue = enableDialogue;
    }

    public static FolioLlmConfig defaults() {
        return new FolioLlmConfig(LlmSource.AUTO_TLM_FIRST, DEFAULT_BASE_URL, "",
                DEFAULT_MODEL, DEFAULT_TIMEOUT_MS, true);
    }

    public static int clampTimeout(int ms) {
        if (ms < MIN_TIMEOUT_MS) return MIN_TIMEOUT_MS;
        if (ms > MAX_TIMEOUT_MS) return MAX_TIMEOUT_MS;
        return ms;
    }

    /** Resolves the chat completions endpoint URI, or {@code null} when baseUrl is invalid. */
    public URI resolveChatCompletionsUri() {
        if (baseUrl.isEmpty()) return null;
        String trimmed = baseUrl;
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return null;
        }
        String full;
        if (lower.endsWith("/chat/completions")) {
            full = trimmed;
        } else if (lower.endsWith("/v1")) {
            full = trimmed + "/chat/completions";
        } else {
            full = trimmed + "/v1/chat/completions";
        }
        try {
            return URI.create(full);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    /** Safe endpoint descriptor for logs (host + path only, never query/credentials). */
    public String safeEndpointSummary() {
        URI uri = resolveChatCompletionsUri();
        if (uri == null) return "<invalid-url>";
        String host = uri.getHost() == null ? "<unknown-host>" : uri.getHost();
        String port = uri.getPort() > 0 ? (":" + uri.getPort()) : "";
        String path = uri.getPath() == null ? "" : uri.getPath();
        return uri.getScheme() + "://" + host + port + path;
    }

    public boolean isAnyLlmAllowed() {
        return llmSource != LlmSource.OFF;
    }

    /**
     * Returns true when the standalone OpenAI-compatible client is allowed by {@link #llmSource}
     * and configured with a valid endpoint (requiring a non-empty apiKey for non-loopback hosts).
     */
    public boolean isCustomUsable() {
        if (llmSource != LlmSource.CUSTOM && llmSource != LlmSource.AUTO_TLM_FIRST) {
            return false;
        }
        URI uri = resolveChatCompletionsUri();
        if (uri == null) return false;
        return !apiKey.isEmpty() || isLoopbackHost(uri.getHost());
    }

    private static boolean isLoopbackHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return "localhost".equals(h) || "127.0.0.1".equals(h) || "::1".equals(h) || "[::1]".equals(h);
    }

    public static FolioLlmConfig loadOrCreate(Path path) {
        if (path == null) return defaults();
        if (!Files.exists(path)) {
            FolioLlmConfig def = defaults();
            save(path, def);
            return def;
        }
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (parsed == null || !parsed.isJsonObject()) {
                return defaults();
            }
            JsonObject obj = parsed.getAsJsonObject();
            LlmSource source;
            if (obj.has("llmSource")) {
                source = LlmSource.parseOrDefault(readString(obj, "llmSource", LlmSource.AUTO_TLM_FIRST.name()),
                        LlmSource.AUTO_TLM_FIRST);
            } else if (obj.has("enabled")) {
                source = readBool(obj, "enabled", false) ? LlmSource.CUSTOM : LlmSource.OFF;
            } else {
                source = LlmSource.AUTO_TLM_FIRST;
            }
            String baseUrl = readString(obj, "baseUrl", DEFAULT_BASE_URL);
            String apiKey = readString(obj, "apiKey", "");
            String model = readString(obj, "model", DEFAULT_MODEL);
            int timeoutMs = readInt(obj, "timeoutMs", DEFAULT_TIMEOUT_MS);
            boolean enableDialogue = readBool(obj, "enableDialogue", true);
            return new FolioLlmConfig(source, baseUrl, apiKey, model, timeoutMs, enableDialogue);
        } catch (Exception e) {
            BallSportsMod.LOGGER.warn("[ballsports] Failed to read {}, using safe defaults ({})",
                    FILE_NAME, e.getClass().getSimpleName());
            return defaults();
        }
    }

    public static void save(Path path, FolioLlmConfig cfg) {
        if (path == null || cfg == null) return;
        JsonObject root = new JsonObject();
        root.addProperty("llmSource", cfg.llmSource.name());
        root.addProperty("baseUrl", cfg.baseUrl);
        root.addProperty("apiKey", cfg.apiKey);
        root.addProperty("model", cfg.model);
        root.addProperty("timeoutMs", cfg.timeoutMs);
        root.addProperty("enableDialogue", cfg.enableDialogue);
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
        } catch (Exception e) {
            BallSportsMod.LOGGER.warn("[ballsports] Failed to write {} ({})",
                    FILE_NAME, e.getClass().getSimpleName());
        }
    }

    private static boolean readBool(JsonObject obj, String key, boolean fallback) {
        try {
            return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsBoolean() : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int readInt(JsonObject obj, String key, int fallback) {
        try {
            return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsInt() : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String readString(JsonObject obj, String key, String fallback) {
        try {
            return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsString() : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /** Redacts apiKey unconditionally so secrets can never leak into logs or crash reports. */
    @Override
    public String toString() {
        return "FolioLlmConfig{llmSource=" + llmSource
                + ", endpoint=" + safeEndpointSummary()
                + ", apiKey=" + (apiKey.isEmpty() ? "<empty>" : "<redacted>")
                + ", model=" + model
                + ", timeoutMs=" + timeoutMs
                + ", enableDialogue=" + enableDialogue + "}";
    }
}
