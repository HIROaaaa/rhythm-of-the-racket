package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.entity.Entity;

/**
 * Platform-neutral bridge allowing {@code common} to access Spirit Folios LLM providers
 * (TLM-first bridge registered by {@code compat-maid} plus standalone NeoForge async client),
 * local config read/save/test hooks, and TLM chat bubbles without importing any platform,
 * HTTP, or TLM classes into {@code common}.
 */
public final class FolioHostBridge {

    /**
     * Local-only snapshot of LLM settings used strictly between the in-game settings screen
     * and the local config file. Never serialized to network packets or written to logs.
     */
    public static final class LlmConfigSnapshot {
        public final String llmSource;
        public final String baseUrl;
        public final String apiKey;
        public final String model;
        public final int timeoutMs;
        public final boolean enableDialogue;

        public LlmConfigSnapshot(String llmSource, String baseUrl, String apiKey, String model,
                                 int timeoutMs, boolean enableDialogue) {
            this.llmSource = llmSource == null ? "AUTO_TLM_FIRST" : llmSource;
            this.baseUrl = baseUrl == null ? "" : baseUrl;
            this.apiKey = apiKey == null ? "" : apiKey;
            this.model = model == null ? "" : model;
            this.timeoutMs = timeoutMs;
            this.enableDialogue = enableDialogue;
        }

        public static LlmConfigSnapshot defaults() {
            return new LlmConfigSnapshot("AUTO_TLM_FIRST", "https://api.openai.com/v1", "",
                    "gpt-4o-mini", 10000, true);
        }
    }

    public interface TlmBridge {
        /**
         * Creates a stateless single-turn {@link DecisionClient} backed by TLM's configured
         * LLM site/client/proxy for {@code maidEntity} (or an enabled site from TLM's registry),
         * or returns {@code null} if TLM LLM is disabled or unconfigured.
         */
        DecisionClient createDecisionClient(Entity maidEntity, int timeoutMs);

        /**
         * Displays a sanitized short dialogue line via TLM's overhead chat bubble on {@code maidEntity}.
         * Returns {@code true} if the bubble was dispatched.
         */
        boolean showDialogueBubble(Entity maidEntity, String literalLine);
    }

    public interface Provider {
        boolean isLlmEnabled();

        int timeoutMs();

        boolean isDialogueEnabled();

        DecisionClient decisionClientFor(Entity maidEntity);

        void reloadConfig();

        void shutdown();

        default LlmConfigSnapshot readLocalConfig() {
            return LlmConfigSnapshot.defaults();
        }

        default boolean saveLocalConfig(LlmConfigSnapshot snapshot) {
            return false;
        }

        default CompletionStage<String> testConnection(LlmConfigSnapshot snapshot) {
            return CompletableFuture.completedFuture("ERR:LLM provider unavailable");
        }
    }

    private static final TlmBridge NOOP_TLM = new TlmBridge() {
        @Override
        public DecisionClient createDecisionClient(Entity maidEntity, int timeoutMs) {
            return null;
        }

        @Override
        public boolean showDialogueBubble(Entity maidEntity, String literalLine) {
            return false;
        }
    };

    private static final Provider NOOP = new Provider() {
        @Override
        public boolean isLlmEnabled() {
            return false;
        }

        @Override
        public int timeoutMs() {
            return 10000;
        }

        @Override
        public boolean isDialogueEnabled() {
            return false;
        }

        @Override
        public DecisionClient decisionClientFor(Entity maidEntity) {
            return null;
        }

        @Override
        public void reloadConfig() {
        }

        @Override
        public void shutdown() {
        }
    };

    private static volatile TlmBridge tlmBridge = NOOP_TLM;
    private static volatile Provider provider = NOOP;

    private FolioHostBridge() {
    }

    public static void registerTlmBridge(TlmBridge bridge) {
        tlmBridge = bridge == null ? NOOP_TLM : bridge;
    }

    public static TlmBridge tlmBridge() {
        return tlmBridge;
    }

    public static void register(Provider next) {
        provider = next == null ? NOOP : next;
    }

    public static Provider provider() {
        return provider;
    }

    public static void shutdown() {
        provider.shutdown();
    }
}
