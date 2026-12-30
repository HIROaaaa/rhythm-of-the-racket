package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import net.minecraft.entity.Entity;

/**
 * Platform-neutral bridge allowing {@code common} to access Spirit Folios LLM providers
 * (TLM-first bridge registered by {@code compat-maid} plus standalone NeoForge async client)
 * and TLM chat bubbles without importing any platform, HTTP, or TLM classes into {@code common}.
 */
public final class FolioHostBridge {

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
