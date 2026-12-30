package io.github.hiroaaaa.ballsports.neoforge.folios;

import io.github.hiroaaaa.ballsports.card.FolioHostBridge;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import net.minecraft.entity.Entity;

/**
 * Registers the NeoForge local LLM config, source router ({@code AUTO_TLM_FIRST} /
 * {@code TLM_ONLY} / {@code CUSTOM} / {@code OFF}), in-game hot-reload save hook, and
 * async connectivity test into {@link FolioHostBridge}.
 */
public final class NeoForgeFolioHostBridge implements FolioHostBridge.Provider {
    private final Path configPath;
    private volatile FolioLlmConfig config;
    private ExecutorService sharedPool;
    private OpenAiDecisionClient cachedCustomClient;

    public NeoForgeFolioHostBridge(Path configPath) {
        this.configPath = configPath;
        this.config = FolioLlmConfig.loadOrCreate(configPath);
    }

    public static void register() {
        Path path = BallSportsServices.PLATFORM.configDir().resolve(FolioLlmConfig.FILE_NAME);
        NeoForgeFolioHostBridge bridge = new NeoForgeFolioHostBridge(path);
        FolioHostBridge.register(bridge);
        BallSportsServices.PLATFORM.registerServerStopping(server -> bridge.shutdown());
    }

    @Override
    public boolean isLlmEnabled() {
        FolioLlmConfig current = config;
        return current != null && current.isAnyLlmAllowed();
    }

    @Override
    public int timeoutMs() {
        FolioLlmConfig current = config;
        return current == null ? FolioLlmConfig.DEFAULT_TIMEOUT_MS : current.timeoutMs;
    }

    @Override
    public boolean isDialogueEnabled() {
        FolioLlmConfig current = config;
        return current != null && current.enableDialogue;
    }

    @Override
    public DecisionClient decisionClientFor(Entity maidEntity) {
        FolioLlmConfig current = config;
        if (current == null || current.llmSource == FolioLlmConfig.LlmSource.OFF) {
            return null;
        }
        return resolveClient(current, FolioHostBridge.tlmBridge(), maidEntity);
    }

    DecisionClient resolveClient(FolioLlmConfig current, FolioHostBridge.TlmBridge tlmBridge, Entity maidEntity) {
        switch (current.llmSource) {
            case OFF:
                return null;
            case TLM_ONLY:
                return tlmBridge == null ? null : tlmBridge.createDecisionClient(maidEntity, current.timeoutMs);
            case CUSTOM:
                return getOrCreateCustomClient(current);
            case AUTO_TLM_FIRST:
            default: {
                DecisionClient tlm = tlmBridge == null ? null
                        : tlmBridge.createDecisionClient(maidEntity, current.timeoutMs);
                if (tlm != null) {
                    return tlm;
                }
                return getOrCreateCustomClient(current);
            }
        }
    }

    private synchronized ExecutorService ensurePool() {
        if (sharedPool == null || sharedPool.isShutdown()) {
            sharedPool = OpenAiDecisionClient.createDaemonPool();
        }
        return sharedPool;
    }

    private synchronized DecisionClient getOrCreateCustomClient(FolioLlmConfig current) {
        if (!current.isCustomUsable()) {
            return null;
        }
        if (cachedCustomClient == null) {
            cachedCustomClient = new OpenAiDecisionClient(current, ensurePool());
        }
        return cachedCustomClient;
    }

    @Override
    public synchronized FolioHostBridge.LlmConfigSnapshot readLocalConfig() {
        FolioLlmConfig current = FolioLlmConfig.loadOrCreate(configPath);
        config = current;
        return new FolioHostBridge.LlmConfigSnapshot(
                current.llmSource.name(),
                current.baseUrl,
                current.apiKey,
                current.model,
                current.timeoutMs,
                current.enableDialogue);
    }

    @Override
    public synchronized boolean saveLocalConfig(FolioHostBridge.LlmConfigSnapshot snapshot) {
        if (snapshot == null) return false;
        FolioLlmConfig next = fromSnapshot(snapshot);
        FolioLlmConfig.save(configPath, next);
        config = next;
        cachedCustomClient = null;
        return true;
    }

    @Override
    public CompletionStage<String> testConnection(FolioHostBridge.LlmConfigSnapshot snapshot) {
        if (snapshot == null) {
            return CompletableFuture.completedFuture("ERR:Missing config");
        }
        FolioLlmConfig probeCfg = fromSnapshot(snapshot);
        if (probeCfg.llmSource == FolioLlmConfig.LlmSource.OFF) {
            return CompletableFuture.completedFuture("ERR:LLM is OFF");
        }
        if (probeCfg.llmSource == FolioLlmConfig.LlmSource.TLM_ONLY) {
            DecisionClient tlm = FolioHostBridge.tlmBridge().createDecisionClient(null, probeCfg.timeoutMs);
            return CompletableFuture.completedFuture(tlm != null ? "OK:TLM Ready" : "ERR:No active TLM LLM site");
        }
        // In CUSTOM or AUTO_TLM_FIRST, probe the custom OpenAI-compatible endpoint directly if URL is set.
        FolioLlmConfig directCustom = new FolioLlmConfig(
                FolioLlmConfig.LlmSource.CUSTOM,
                probeCfg.baseUrl, probeCfg.apiKey, probeCfg.model, probeCfg.timeoutMs, probeCfg.enableDialogue);
        if (!directCustom.isCustomUsable()) {
            if (probeCfg.llmSource == FolioLlmConfig.LlmSource.AUTO_TLM_FIRST) {
                DecisionClient tlm = FolioHostBridge.tlmBridge().createDecisionClient(null, probeCfg.timeoutMs);
                if (tlm != null) {
                    return CompletableFuture.completedFuture("OK:TLM Ready");
                }
            }
            return CompletableFuture.completedFuture("ERR:Invalid URL or missing API Key");
        }
        OpenAiDecisionClient tempClient = new OpenAiDecisionClient(directCustom, ensurePool());
        return tempClient.testConnection();
    }

    private static FolioLlmConfig fromSnapshot(FolioHostBridge.LlmConfigSnapshot s) {
        FolioLlmConfig.LlmSource src = FolioLlmConfig.LlmSource.parseOrDefault(
                s.llmSource, FolioLlmConfig.LlmSource.CUSTOM);
        return new FolioLlmConfig(src, s.baseUrl, s.apiKey, s.model, s.timeoutMs, s.enableDialogue);
    }

    @Override
    public synchronized void reloadConfig() {
        config = FolioLlmConfig.loadOrCreate(configPath);
        cachedCustomClient = null;
    }

    @Override
    public synchronized void shutdown() {
        cachedCustomClient = null;
        if (sharedPool != null) {
            sharedPool.shutdownNow();
            sharedPool = null;
        }
    }
}
