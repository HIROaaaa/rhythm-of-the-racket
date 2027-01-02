package io.github.hiroaaaa.ballsports.compat.maid.folios;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.response.ResponseChat;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.site.AvailableSites;
import com.github.tartaricacid.touhoulittlemaid.ai.service.SupportModelSelect;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMClient;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMMessage;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMSite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.Role;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.LLMOpenAISite;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.response.Message;
import com.github.tartaricacid.touhoulittlemaid.config.subconfig.AIConfig;
import com.github.tartaricacid.touhoulittlemaid.config.subconfig.MaidConfig;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.IChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.card.FolioHostBridge;
import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;

/**
 * Touhou Little Maid 1.5.4 LLM & chat-bubble bridge for Spirit Folios.
 *
 * <p>Reuses TLM's configured {@link LLMSite}, {@link LLMClient}, and proxy-configured
 * {@link LLMSite#LLM_HTTP_CLIENT} while executing strictly stateless single-turn decision
 * requests: daily chat history is never read or written, and daily Function Call tools are
 * completely disabled ({@code needAddTools = false}).</p>
 */
public final class MaidFolioLlmBridge implements FolioHostBridge.TlmBridge {
    private static final String SYSTEM_PROMPT =
            "You are playing Spirit Folios 2v2. Protect and assist [自己/SELF] and [队友/ALLY]; "
            + "focus fire and disrupt [对手/ENEMY]; never attack/debuff [队友/ALLY] or heal/buff [对手/ENEMY]. "
            + "Return ONLY a raw JSON object {\"actionIndex\":int} with no markdown fences, tools, or extra keys.";

    private MaidFolioLlmBridge() {
    }

    public static void register() {
        FolioHostBridge.registerTlmBridge(new MaidFolioLlmBridge());
    }

    @Override
    public DecisionClient createDecisionClient(Entity maidEntity, final int timeoutMs) {
        try {
            if (AIConfig.LLM_ENABLED == null || !Boolean.TRUE.equals(AIConfig.LLM_ENABLED.get())) {
                return null;
            }
        } catch (Throwable ignored) {
            return null;
        }
        final int safeTimeout = Math.max(1000, Math.min(60000, timeoutMs));
        if (maidEntity instanceof EntityMaid) {
            final EntityMaid maid = (EntityMaid) maidEntity;
            final MaidAIChatManager chatManager = maid.getAiChatManager();
            if (chatManager != null) {
                LLMSite ownSite = safeGetOwnSite(chatManager);
                if (isSiteUsable(ownSite)) {
                    return new MaidSiteDecisionClient(maid, chatManager, ownSite, safeTimeout);
                }
            }
        }
        LLMOpenAISite fallbackSite = findFirstUsableOpenAiSite();
        if (fallbackSite != null) {
            return new TlmProxyOpenAiDecisionClient(fallbackSite, safeTimeout);
        }
        return null;
    }

    @Override
    public boolean showDialogueBubble(Entity maidEntity, String literalLine) {
        if (!(maidEntity instanceof EntityMaid) || !maidEntity.isAlive()
                || literalLine == null || literalLine.trim().isEmpty()) {
            return false;
        }
        EntityMaid maid = (EntityMaid) maidEntity;
        try {
            Boolean globalShow = MaidConfig.GLOBAL_MAID_SHOW_CHAT_BUBBLE != null
                    ? MaidConfig.GLOBAL_MAID_SHOW_CHAT_BUBBLE.get()
                    : Boolean.TRUE;
            if (!Boolean.TRUE.equals(globalShow)) {
                return false;
            }
            if (maid.getConfigManager() != null && !maid.getConfigManager().isChatBubbleShow()) {
                return false;
            }
            if (maid.getChatBubbleManager() == null) {
                return false;
            }
            maid.getChatBubbleManager().addChatBubble(
                    TextChatBubbleData.create(80, Text.literal(literalLine), IChatBubbleData.TYPE_2, 10));
            return true;
        } catch (Throwable err) {
            BallSportsMod.LOGGER.warn("[ballsports] Failed to show Spirit Folios TLM chat bubble ({})",
                    err.getClass().getSimpleName());
            return false;
        }
    }

    private static LLMSite safeGetOwnSite(MaidAIChatManager chatManager) {
        try {
            return chatManager.getLLMSite();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static LLMOpenAISite findFirstUsableOpenAiSite() {
        try {
            if (AvailableSites.LLM_SITES == null) return null;
            for (LLMSite site : AvailableSites.LLM_SITES.values()) {
                if (site instanceof LLMOpenAISite && isSiteUsable(site)) {
                    return (LLMOpenAISite) site;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static boolean isSiteUsable(LLMSite site) {
        if (site == null || !site.enabled()) return false;
        String url = site.url();
        if (url == null || url.trim().isEmpty()) return false;
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            return false;
        }
        if (site instanceof LLMOpenAISite) {
            LLMOpenAISite openAi = (LLMOpenAISite) site;
            String key = openAi.secretKey();
            boolean hasKey = key != null && !key.trim().isEmpty();
            if (!hasKey && !isLoopbackHost(uri.getHost())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isLoopbackHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return "localhost".equals(h) || "127.0.0.1".equals(h) || "::1".equals(h) || "[::1]".equals(h);
    }

    static String stripCodeFence(String raw) {
        if (raw == null) return "";
        String content = raw.trim();
        if (content.startsWith("```")) {
            int firstNewline = content.indexOf('\n');
            int closingFence = content.lastIndexOf("```");
            if (firstNewline > 0 && closingFence > firstNewline) {
                content = content.substring(firstNewline + 1, closingFence).trim();
            }
        }
        return content;
    }

    /**
     * Stateless single-turn {@link DecisionClient} invoking TLM's own {@link LLMClient#chat(LLMCallback)}
     * with daily history untouched and Function Call tools disabled.
     */
    private static final class MaidSiteDecisionClient implements DecisionClient {
        private final EntityMaid maid;
        private final MaidAIChatManager chatManager;
        private final LLMSite site;
        private final int timeoutMs;

        MaidSiteDecisionClient(EntityMaid maid, MaidAIChatManager chatManager, LLMSite site, int timeoutMs) {
            this.maid = maid;
            this.chatManager = chatManager;
            this.site = site;
            this.timeoutMs = timeoutMs;
        }

        @Override
        public CompletionStage<String> request(String prompt) {
            final CompletableFuture<String> future = new CompletableFuture<String>();
            try {
                long time = maid.getWorld() != null ? maid.getWorld().getTime() : 0L;
                List<LLMMessage> messages = Arrays.asList(
                        new LLMMessage(Role.SYSTEM, SYSTEM_PROMPT, time),
                        new LLMMessage(Role.USER, prompt == null ? "" : prompt, time)
                );
                StatelessFolioCallback callback = new StatelessFolioCallback(chatManager, messages, future, site.id());
                LLMClient client = site.client();
                if (client == null) {
                    future.completeExceptionally(new IllegalStateException("TLM site returned null client"));
                    return future;
                }
                client.chat(callback);
            } catch (Throwable err) {
                BallSportsMod.LOGGER.warn("[ballsports] TLM LLM dispatch failed for site {}: {}",
                        site.id(), err.getClass().getSimpleName());
                future.completeExceptionally(err);
            }
            return future.orTimeout(timeoutMs, TimeUnit.MILLISECONDS);
        }
    }

    /**
     * Silent, stateless {@link LLMCallback} subclass:
     * - {@code isSilent = true} suppresses waiting bubbles;
     * - {@code needAddTools = false} omits all Function Call schemas;
     * - {@code shouldCacheTokenUsage() = false} avoids mutating maid history/compression state;
     * - overrides {@code onSuccess}/{@code onFailure}/{@code onFunctionCall} so daily chat memory is never touched.
     */
    private static final class StatelessFolioCallback extends LLMCallback {
        private final CompletableFuture<String> future;
        private final String siteId;

        StatelessFolioCallback(MaidAIChatManager chatManager, List<LLMMessage> messages,
                               CompletableFuture<String> future, String siteId) {
            super(chatManager, messages, true);
            this.needAddTools = false;
            this.future = future;
            this.siteId = siteId == null ? "unknown" : siteId;
        }

        @Override
        public boolean shouldCacheTokenUsage() {
            return false;
        }

        @Override
        public void onSuccess(ResponseChat response) {
            String text = response == null ? "" : response.getChatText();
            future.complete(stripCodeFence(text));
        }

        @Override
        public void onFailure(HttpRequest request, Throwable e, int errorCode) {
            String kind = e == null ? "unknown" : e.getClass().getSimpleName();
            BallSportsMod.LOGGER.warn("[ballsports] TLM LLM site '{}' returned error {} ({}), falling back to BasicAi",
                    siteId, Integer.valueOf(errorCode), kind);
            future.completeExceptionally(new IllegalStateException("TLM LLM error " + errorCode));
        }

        @Override
        public void onFunctionCall(Message message, LLMClient client) {
            future.completeExceptionally(new IllegalStateException("Unexpected function call during Spirit Folios"));
        }
    }

    /**
     * Reuses TLM's {@link LLMSite#LLM_HTTP_CLIENT} (including {@code ConfigProxySelector}) and an
     * enabled {@link LLMOpenAISite} when an AI seat has no maid entity (or its own site is disabled).
     */
    private static final class TlmProxyOpenAiDecisionClient implements DecisionClient {
        private final LLMOpenAISite site;
        private final int timeoutMs;

        TlmProxyOpenAiDecisionClient(LLMOpenAISite site, int timeoutMs) {
            this.site = site;
            this.timeoutMs = timeoutMs;
        }

        @Override
        public CompletionStage<String> request(String prompt) {
            try {
                URI uri = URI.create(site.url().trim());
                String model = resolveModel(site);
                if (model == null || model.isEmpty()) {
                    return CompletableFuture.failedFuture(new IllegalStateException("TLM site has no model"));
                }
                JsonObject root = new JsonObject();
                root.addProperty("model", model);
                root.addProperty("temperature", 0.2);
                root.addProperty("max_tokens", 32);
                if (site.hasThinkingField()) {
                    JsonObject thinking = new JsonObject();
                    thinking.addProperty("type", "disabled");
                    root.add("thinking", thinking);
                }
                JsonArray messages = new JsonArray();
                JsonObject sys = new JsonObject();
                sys.addProperty("role", site.isReasoningModel(model) ? "developer" : "system");
                sys.addProperty("content", SYSTEM_PROMPT);
                messages.add(sys);
                JsonObject usr = new JsonObject();
                usr.addProperty("role", "user");
                usr.addProperty("content", prompt == null ? "" : prompt);
                messages.add(usr);
                root.add("messages", messages);

                HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofMillis(timeoutMs))
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(root.toString(), StandardCharsets.UTF_8));
                String key = site.secretKey();
                if (key != null && !key.trim().isEmpty()) {
                    builder.header("Authorization", "Bearer " + key.trim());
                }
                Map<String, String> headers = site.headers();
                if (headers != null) {
                    for (Map.Entry<String, String> entry : headers.entrySet()) {
                        if (entry.getKey() != null && entry.getValue() != null) {
                            builder.header(entry.getKey(), entry.getValue());
                        }
                    }
                }
                return LLMSite.LLM_HTTP_CLIENT
                        .sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                        .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                        .thenApply(response -> {
                            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                                throw new IllegalStateException("TLM site HTTP " + response.statusCode());
                            }
                            return extractContent(response.body());
                        })
                        .whenComplete((ok, err) -> {
                            if (err != null) {
                                BallSportsMod.LOGGER.warn("[ballsports] TLM proxy LLM site '{}' failed ({}), falling back to BasicAi",
                                        site.id(), err.getClass().getSimpleName());
                            }
                        });
            } catch (Throwable err) {
                return CompletableFuture.failedFuture(err);
            }
        }

        private static String resolveModel(LLMOpenAISite site) {
            if (site instanceof SupportModelSelect) {
                String def = ((SupportModelSelect) site).getDefaultModel();
                if (def != null && !def.trim().isEmpty()) return def.trim();
            }
            Map<String, String> models = site.models();
            if (models != null && !models.isEmpty()) {
                return models.keySet().iterator().next();
            }
            return "";
        }

        private static String extractContent(String body) {
            JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) throw new IllegalArgumentException("Non-object response");
            JsonArray choices = parsed.getAsJsonObject().getAsJsonArray("choices");
            if (choices == null || choices.size() == 0) throw new IllegalArgumentException("Missing choices");
            JsonObject msg = choices.get(0).getAsJsonObject().getAsJsonObject("message");
            if (msg == null || !msg.has("content")) throw new IllegalArgumentException("Missing content");
            return stripCodeFence(msg.get("content").getAsString());
        }
    }
}
