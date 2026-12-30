package io.github.hiroaaaa.ballsports.neoforge.folios;

import io.github.hiroaaaa.ballsports.card.FolioHostBridge;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.folios.api.ai.DecisionClient;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import net.minecraft.entity.Entity;

/**
 * Registers the NeoForge local LLM config + source router ({@code AUTO_TLM_FIRST} /
 * {@code TLM_ONLY} / {@code CUSTOM} / {@code OFF}) into {@link FolioHostBridge}.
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

    private synchronized DecisionClient getOrCreateCustomClient(FolioLlmConfig current) {
        if (!current.isCustomUsable()) {
            return null;
        }
        if (sharedPool == null || sharedPool.isShutdown()) {
            sharedPool = OpenAiDecisionClient.createDaemonPool();
        }
        if (cachedCustomClient == null) {
            cachedCustomClient = new OpenAiDecisionClient(current, sharedPool);
        }
        return cachedCustomClient;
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
