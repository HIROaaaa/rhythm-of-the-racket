package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * 麻将桌车万女仆软依赖抽象桥接接口：
 * - 位于 common 模块，零硬性依赖 Touhou Little Maid；
 * - 具体实现由加载器在 FMLCommonSetupEvent (enqueueWork) 延迟加载并注册；
 * - 未安装车万女仆模组时所有方法自动安全降级，零异常、零卡顿。
 */
public interface MahjongMaidBridge {

    enum MahjongMaidEvent {
        SIT,
        DRAW,
        PRE_DISCARD,
        DISCARD,
        CHI,
        PENG,
        GANG,
        RIICHI,
        TENPAI,
        HU,
        DEAL_IN,
        LEAVE
    }

    boolean isAvailable();

    boolean isMaidEntity(Entity entity);

    boolean canInviteMaid(Entity entity, PlayerEntity requester);

    default boolean hasNearbyWrongTaskMaid(net.minecraft.server.world.ServerWorld world, BlockPos tablePos, PlayerEntity requester) {
        return false;
    }

    String getMaidDisplayName(Entity entity);

    double getMaidSeatYOffset(Entity entity);

    void onMaidSeated(Entity entity, BlockPos tablePos, int seat);

    boolean isMaidBoundAtTable(Entity entity, BlockPos tablePos);

    void onMaidDismounted(Entity entity);

    void onMaidTableBrokenLeave(Entity entity, BlockPos safePos);

    int MAHJONG_VOICE_RADIUS = 16;

    void setMaidVoiceMuted(Entity entity, boolean muted);

    default boolean playMaidVoice(Entity entity, SoundEvent sound, int radius) {
        return false;
    }

    void triggerMaidReaction(Entity entity, MahjongMaidEvent event, String detailKey);

    final class Registry {
        private static volatile MahjongMaidBridge bridge;

        private Registry() {
        }
    }

    static void register(MahjongMaidBridge bridge) {
        Registry.bridge = bridge;
    }

    static boolean isMaidSupportAvailable() {
        MahjongMaidBridge b = Registry.bridge;
        return b != null && b.isAvailable();
    }

    static boolean tryIsMaid(Entity entity) {
        MahjongMaidBridge b = Registry.bridge;
        return b != null && entity != null && b.isAvailable() && b.isMaidEntity(entity);
    }

    static boolean tryCanInvite(Entity entity, PlayerEntity requester) {
        MahjongMaidBridge b = Registry.bridge;
        return b != null && entity != null && b.isAvailable() && b.canInviteMaid(entity, requester);
    }

    static boolean tryHasNearbyWrongTaskMaid(net.minecraft.server.world.ServerWorld world, BlockPos tablePos, PlayerEntity requester) {
        MahjongMaidBridge b = Registry.bridge;
        return b != null && world != null && tablePos != null && b.isAvailable() && b.hasNearbyWrongTaskMaid(world, tablePos, requester);
    }

    static String tryGetDisplayName(Entity entity) {
        if (entity == null) {
            return "";
        }
        MahjongMaidBridge b = Registry.bridge;
        if (b != null && b.isAvailable() && b.isMaidEntity(entity)) {
            String name = b.getMaidDisplayName(entity);
            if (name != null && !name.isEmpty()) {
                return name;
            }
        }
        return entity.getName().getString();
    }

    static void notifySeated(Entity entity, BlockPos tablePos, int seat) {
        MahjongMaidBridge b = Registry.bridge;
        if (b != null && entity != null && b.isAvailable() && b.isMaidEntity(entity)) {
            b.onMaidSeated(entity, tablePos, seat);
        }
    }

    static boolean tryIsBoundAtTable(Entity entity, BlockPos tablePos) {
        MahjongMaidBridge b = Registry.bridge;
        return b != null && entity != null && tablePos != null && b.isAvailable()
            && b.isMaidEntity(entity) && b.isMaidBoundAtTable(entity, tablePos);
    }

    static void notifyDismounted(Entity entity) {
        MahjongMaidBridge b = Registry.bridge;
        if (b != null && entity != null && b.isAvailable() && b.isMaidEntity(entity)) {
            b.onMaidDismounted(entity);
        }
    }

    static void notifyTableBrokenLeave(Entity entity, BlockPos safePos) {
        MahjongMaidBridge b = Registry.bridge;
        if (b != null && entity != null && b.isAvailable() && b.isMaidEntity(entity)) {
            b.onMaidTableBrokenLeave(entity, safePos);
        }
    }

    static double tryGetMaidSeatYOffset(Entity entity) {
        MahjongMaidBridge b = Registry.bridge;
        if (b != null && entity != null && b.isAvailable() && b.isMaidEntity(entity)) {
            return b.getMaidSeatYOffset(entity);
        }
        return 0.0D;
    }

    static void trySetMaidVoiceMuted(Entity entity, boolean muted) {
        MahjongMaidBridge b = Registry.bridge;
        if (b != null && entity != null && b.isAvailable() && b.isMaidEntity(entity)) {
            b.setMaidVoiceMuted(entity, muted);
        }
    }

    static boolean shouldEmitSeatVoice(boolean isRealMaid, boolean isHuman, boolean isVirtualAi, int entityId) {
        return isRealMaid && !isHuman && !isVirtualAi && entityId >= 0;
    }

    /**
     * Resolves entity-bound mahjong voice slots for a VFX event.
     * Table-wide unowned events (ROUND_START / EXHAUSTIVE_DRAW / DORA_REVEAL / SWAP_THREE / VOID_LOCKED)
     * return empty so no non-maid global voice ever plays.
     */
    static List<String> resolveMaidVfxVoiceSlots(MahjongVfxCatalog.VfxEvent ev, Set<String> availableSlots) {
        if (ev == null || availableSlots == null || availableSlots.isEmpty()) {
            return Collections.emptyList();
        }
        int seat = ev.getActorSeat();
        if (seat < 0 || seat >= 4) {
            return Collections.emptyList();
        }
        MahjongVfxCatalog.VfxType type = ev.getType();
        if (type == MahjongVfxCatalog.VfxType.ROUND_START
            || type == MahjongVfxCatalog.VfxType.EXHAUSTIVE_DRAW
            || type == MahjongVfxCatalog.VfxType.DORA_REVEAL
            || type == MahjongVfxCatalog.VfxType.SICHUAN_SWAP_THREE
            || type == MahjongVfxCatalog.VfxType.SICHUAN_VOID_LOCKED
            || type == MahjongVfxCatalog.VfxType.SICHUAN_BLOOD_WIN
            || type == MahjongVfxCatalog.VfxType.SICHUAN_END_SETTLE) {
            return Collections.emptyList();
        }
        List<String> out = new ArrayList<String>(3);
        String base = MahjongVfxCatalog.resolveEventVoiceSlot(type, availableSlots);
        if (base != null) {
            out.add(base);
        }
        if (type == MahjongVfxCatalog.VfxType.TSUMO || type == MahjongVfxCatalog.VfxType.RON) {
            String special = MahjongVfxCatalog.resolveSpecialWinVoiceSlot(ev.getSpecialWinCallout(), availableSlots);
            if (special != null) {
                out.add(special);
            }
            String tier = MahjongVfxCatalog.resolveTierVoiceSlot(ev.getWinVoiceTier(), availableSlots);
            if (tier != null) {
                out.add(tier);
            }
        }
        return out;
    }

    static boolean tryPlayMaidVoice(Entity entity, SoundEvent sound, int radius) {
        MahjongMaidBridge b = Registry.bridge;
        if (b == null || entity == null || sound == null || !b.isAvailable() || !b.isMaidEntity(entity)) {
            return false;
        }
        int clamped = Math.min(MAHJONG_VOICE_RADIUS, Math.max(1, radius));
        return b.playMaidVoice(entity, sound, clamped);
    }

    static void notifyReaction(Entity entity, MahjongMaidEvent event, String detailKey) {
        MahjongMaidBridge b = Registry.bridge;
        if (b != null && entity != null && event != null && b.isAvailable() && b.isMaidEntity(entity)) {
            b.triggerMaidReaction(entity, event, detailKey == null ? "" : detailKey);
        }
    }
}
