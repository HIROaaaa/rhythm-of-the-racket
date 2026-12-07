package io.github.hiroaaaa.ballsports.mahjong.world;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;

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

    String getMaidDisplayName(Entity entity);

    double getMaidSeatYOffset(Entity entity);

    void onMaidSeated(Entity entity, BlockPos tablePos, int seat);

    boolean isMaidBoundAtTable(Entity entity, BlockPos tablePos);

    void onMaidDismounted(Entity entity);

    void onMaidTableBrokenLeave(Entity entity, BlockPos safePos);

    void setMaidVoiceMuted(Entity entity, boolean muted);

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

    static void notifyReaction(Entity entity, MahjongMaidEvent event, String detailKey) {
        MahjongMaidBridge b = Registry.bridge;
        if (b != null && entity != null && event != null && b.isAvailable() && b.isMaidEntity(entity)) {
            b.triggerMaidReaction(entity, event, detailKey == null ? "" : detailKey);
        }
    }
}
