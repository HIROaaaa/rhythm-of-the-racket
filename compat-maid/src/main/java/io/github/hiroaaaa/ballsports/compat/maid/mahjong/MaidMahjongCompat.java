package io.github.hiroaaaa.ballsports.compat.maid.mahjong;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.MaidSchedule;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongMaidBridge;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 车万女仆（Touhou Little Maid）麻将桌软依赖桥接实现：
 * - 严格延迟至 FMLCommonSetupEvent (enqueueWork) 中通过 initDeferred() 探测并加载；
 * - 模组构造期间绝不触发任何 Class.forName；
 * - 全程使用 volatile 状态守卫，未安装车万女仆时零影响。
 */
public final class MaidMahjongCompat implements MahjongMaidBridge {

    private static final Object INIT_LOCK = new Object();

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private static volatile MaidMahjongCompat instance;

    private final TlmHandler handler;

    private MaidMahjongCompat(TlmHandler handler) {
        this.handler = handler;
    }

    /**
     * 仅允许在 FMLCommonSetupEvent.enqueueWork 内调用：完成女仆类的延迟探测与桥接注册。
     */
    public static void initDeferred() {
        if (initialized) {
            return;
        }
        synchronized (INIT_LOCK) {
            if (initialized) {
                return;
            }
            try {
                Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid");
                Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData");
                TlmHandler handler = new TlmHandler();
                MaidMahjongCompat created = new MaidMahjongCompat(handler);
                instance = created;
                available = true;
                initialized = true;
                MahjongMaidBridge.register(created);
                BallSportsMod.LOGGER.info("[ballsports] 车万女仆麻将联动桥接已于 CommonSetup 延迟就绪。");
            } catch (Throwable err) {
                instance = null;
                available = false;
                initialized = true;
                BallSportsMod.LOGGER.warn("[ballsports] 未检测到兼容的车万女仆版本，麻将桌将自动降级为纯内置 AI 补位: {}", err.toString());
            }
        }
    }

    /** 供加载器侧 MaidPlaySoundEvent 监听调用，检查入座静音女仆是否应屏蔽原始语音。 */
    public static boolean shouldMuteMaidSound(Entity entity) {
        if (!initialized || !available) {
            return false;
        }
        MaidMahjongCompat cur = instance;
        return cur != null && cur.isAvailable() && cur.handler.shouldMuteAudio(entity);
    }

    @Override
    public boolean isAvailable() {
        return initialized && available && handler != null;
    }

    @Override
    public boolean isMaidEntity(Entity entity) {
        return isAvailable() && handler.isMaid(entity);
    }

    @Override
    public boolean canInviteMaid(Entity entity, PlayerEntity requester) {
        return isAvailable() && handler.canInvite(entity, requester);
    }

    @Override
    public String getMaidDisplayName(Entity entity) {
        return isAvailable() ? handler.displayName(entity) : "";
    }

    /**
     * TLM 1.5.3（MC 1.20.1）官方椅子/坐具骑乘点精确公式（javap 实测字节码）：
     * - ChairModelInfo#decorate(): mountedYOffset = (mountedHeight - 3.0F) * 0.0625F
     * - EntityChair#getMountedHeightOffset() (m_6048_): 返回 mountedYOffset = Y_cushion - 0.250D（如 class_chair Y=0.4375→0.1875、long_stool Y=0.5000→0.2500）
     * - EntityMaid 继承 TamableAnimal -> AnimalEntity#getHeightOffset() = +0.140D（玩家为 -0.350D），且 MaidBaseAnimation#ridingPosture 自带 +0.30D 模型下沉
     * - 因此在 TLM 1.5.3 官方椅上，女仆世界 Y 恒等于 Y_cushion - 0.250D + 0.140D = Y_cushion - 0.110D
     * - 我方沙发坐垫视觉顶面 CHAIR_SEAT_Y=0.665F -> 目标女仆世界 Y = 0.665 - 0.110 = 0.555D
     * - 扣减 1.20.1 MahjongSeatEntity 基础骑乘高度 (SEAT_ENTITY_OFFSET_Y=0.645 + SEAT_BASE_MOUNTED_OFFSET_Y=-0.250 + AnimalEntity.getHeightOffset=0.140 = 0.535D)，
     *   精确附加骑乘偏移 MAID_SEAT_Y_OFFSET = 0.555D - 0.535D = +0.020D。
     */
    public static final double MAID_1201_HEIGHT_OFFSET = 0.140D;
    public static final double TLM_OFFICIAL_RIDE_DELTA = -0.110D;
    public static final double MAID_SEAT_Y_OFFSET =
        ((double) MahjongTableLayout.CHAIR_SEAT_Y + TLM_OFFICIAL_RIDE_DELTA)
            - ((double) MahjongTableLayout.SEAT_ENTITY_OFFSET_Y
                + MahjongSeatEntity.SEAT_BASE_MOUNTED_OFFSET_Y
                + MAID_1201_HEIGHT_OFFSET);

    @Override
    public double getMaidSeatYOffset(Entity entity) {
        return isAvailable() && handler.isMaid(entity) ? MAID_SEAT_Y_OFFSET : 0.0D;
    }

    @Override
    public void onMaidSeated(Entity entity, BlockPos tablePos, int seat) {
        if (isAvailable()) {
            handler.onSeated(entity, tablePos, seat);
        }
    }

    @Override
    public boolean isMaidBoundAtTable(Entity entity, BlockPos tablePos) {
        return isAvailable() && handler.isBoundAtTable(entity, tablePos);
    }

    @Override
    public void onMaidDismounted(Entity entity) {
        if (isAvailable()) {
            handler.onDismounted(entity);
        }
    }

    @Override
    public void onMaidTableBrokenLeave(Entity entity, BlockPos safePos) {
        if (isAvailable()) {
            handler.onTableBrokenLeave(entity, safePos);
        }
    }

    @Override
    public void setMaidVoiceMuted(Entity entity, boolean muted) {
        if (isAvailable()) {
            handler.setVoiceMuted(entity, muted);
        }
    }

    @Override
    public void triggerMaidReaction(Entity entity, MahjongMaidEvent event, String detailKey) {
        if (isAvailable()) {
            handler.triggerReaction(entity, event, detailKey);
        }
    }

    private static final class SavedMaidState {
        final boolean wasSitting;
        final boolean wasHomeMode;
        final boolean wasSilent;
        final int seat;

        SavedMaidState(boolean wasSitting, boolean wasHomeMode, boolean wasSilent, int seat) {
            this.wasSitting = wasSitting;
            this.wasHomeMode = wasHomeMode;
            this.wasSilent = wasSilent;
            this.seat = seat;
        }
    }

    /**
     * 将 EntityMaid、TextChatBubbleData 与 MaidPlaySoundEvent 硬引用全部隔离于内部类，确保外层加载零验证风险。
     */
    private static final class TlmHandler {
        private final Map<UUID, SavedMaidState> savedStates = new ConcurrentHashMap<UUID, SavedMaidState>();
        private final Map<UUID, Long> lastBubbleTimeMs = new ConcurrentHashMap<UUID, Long>();
        private final Map<UUID, Boolean> mutedMaids = new ConcurrentHashMap<UUID, Boolean>();

        boolean shouldMuteAudio(Entity entity) {
            if (!(entity instanceof EntityMaid)) {
                return false;
            }
            EntityMaid maid = (EntityMaid) entity;
            return Boolean.TRUE.equals(mutedMaids.get(maid.getUuid()))
                && maid.getVehicle() instanceof MahjongSeatEntity;
        }

        boolean isMaid(Entity entity) {
            return entity instanceof EntityMaid;
        }

        boolean canInvite(Entity entity, PlayerEntity requester) {
            if (!(entity instanceof EntityMaid)) {
                return false;
            }
            EntityMaid maid = (EntityMaid) entity;
            if (!maid.isAlive() || !maid.isTamed() || maid.hasVehicle()) {
                return false;
            }
            if (requester == null) {
                return true;
            }
            return maid.getOwnerUuid() != null && maid.getOwnerUuid().equals(requester.getUuid());
        }

        String displayName(Entity entity) {
            if (entity == null) {
                return "";
            }
            return entity.getDisplayName().getString();
        }

        boolean isBoundAtTable(Entity entity, BlockPos tablePos) {
            if (!(entity instanceof EntityMaid) || tablePos == null) {
                return false;
            }
            EntityMaid maid = (EntityMaid) entity;
            if (!savedStates.containsKey(maid.getUuid())) {
                return false;
            }
            if (!(maid.getVehicle() instanceof MahjongSeatEntity)) {
                return false;
            }
            return tablePos.equals(((MahjongSeatEntity) maid.getVehicle()).getTablePos());
        }

        void onSeated(Entity entity, BlockPos tablePos, int seat) {
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            boolean alreadySaved = savedStates.containsKey(maid.getUuid());
            savedStates.putIfAbsent(maid.getUuid(),
                new SavedMaidState(maid.isMaidInSittingPose(), maid.isHomeModeEnable(), maid.isSilent(), seat));
            maid.getNavigation().stop();
            // 关闭待机蹲坐改由椅子实体坐乘，开启 HomeMode 并锚定牌桌坐标，防止重进存档后被 TLM 传送回老家或取消坐姿
            maid.setInSittingPose(false);
            maid.setHomeModeEnable(true);
            if (tablePos != null) {
                maid.setSchedule(MaidSchedule.ALL);
                maid.getSchedulePos().setWorkPos(tablePos);
                maid.getSchedulePos().setIdlePos(tablePos);
                maid.getSchedulePos().setSleepPos(tablePos);
                if (maid.getWorld() != null) {
                    maid.getSchedulePos().setDimension(maid.getWorld().getRegistryKey().getValue());
                }
                maid.getSchedulePos().setConfigured(true);
                maid.getSchedulePos().setHomeModeEnable(maid, tablePos);
                maid.setPositionTarget(tablePos, 16);
            }
            float yaw = MahjongSeatEntity.seatFacingYaw(seat);
            maid.setYaw(yaw);
            maid.setHeadYaw(yaw);
            maid.bodyYaw = yaw;
            if (!alreadySaved) {
                triggerReaction(maid, MahjongMaidEvent.SIT, "chatbubble.ballsports.mahjong.maid.sit");
            }
        }

        void setVoiceMuted(Entity entity, boolean muted) {
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            UUID id = maid.getUuid();
            if (muted) {
                savedStates.putIfAbsent(id,
                    new SavedMaidState(maid.isMaidInSittingPose(), maid.isHomeModeEnable(), maid.isSilent(), 0));
                mutedMaids.put(id, Boolean.TRUE);
                maid.setSilent(true);
            } else {
                mutedMaids.remove(id);
                SavedMaidState prev = savedStates.get(id);
                maid.setSilent(prev != null && prev.wasSilent);
            }
        }

        void onDismounted(Entity entity) {
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            UUID id = maid.getUuid();
            SavedMaidState prev = savedStates.remove(id);
            mutedMaids.remove(id);
            lastBubbleTimeMs.remove(id);
            maid.getNavigation().stop();
            if (prev != null) {
                maid.setHomeModeEnable(prev.wasHomeMode);
                maid.setInSittingPose(prev.wasSitting);
                maid.setSilent(prev.wasSilent);
            }
            if (maid.isAlive()) {
                pushBubble(maid, "chatbubble.ballsports.mahjong.maid.leave", false, true);
            }
        }

        void onTableBrokenLeave(Entity entity, BlockPos safePos) {
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            UUID id = maid.getUuid();
            SavedMaidState prev = savedStates.remove(id);
            mutedMaids.remove(id);
            lastBubbleTimeMs.remove(id);
            maid.getNavigation().stop();
            maid.setVelocity(net.minecraft.util.math.Vec3d.ZERO);
            maid.fallDistance = 0.0F;
            maid.setInSittingPose(false);
            maid.setSilent(prev != null && prev.wasSilent);

            // 拆桌时严禁恢复 FollowOwner 或指向远方旧家的 SchedulePos，必须锚定在原麻将桌旁安全地面
            BlockPos anchor = safePos != null ? safePos : maid.getBlockPos();
            maid.setSchedule(MaidSchedule.ALL);
            maid.setHomeModeEnable(true);
            maid.getSchedulePos().setWorkPos(anchor);
            maid.getSchedulePos().setIdlePos(anchor);
            maid.getSchedulePos().setSleepPos(anchor);
            if (maid.getWorld() != null) {
                maid.getSchedulePos().setDimension(maid.getWorld().getRegistryKey().getValue());
            }
            maid.getSchedulePos().setConfigured(true);
            maid.getSchedulePos().setHomeModeEnable(maid, anchor);
            maid.setPositionTarget(anchor, 16);

            if (maid.isAlive()) {
                pushBubble(maid, "chatbubble.ballsports.mahjong.maid.leave", false, true);
            }
        }

        void triggerReaction(Entity entity, MahjongMaidEvent event, String detailKey) {
            if (!(entity instanceof EntityMaid) || !entity.isAlive() || event == null) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            if (maid.getVehicle() instanceof MahjongSeatEntity) {
                float yaw = MahjongSeatEntity.seatFacingYaw(((MahjongSeatEntity) maid.getVehicle()).getSeatIndex());
                maid.setYaw(yaw);
                maid.setHeadYaw(yaw);
                maid.bodyYaw = yaw;
            }

            if (event == MahjongMaidEvent.DRAW || event == MahjongMaidEvent.DISCARD
                || event == MahjongMaidEvent.CHI || event == MahjongMaidEvent.PENG
                || event == MahjongMaidEvent.GANG || event == MahjongMaidEvent.RIICHI
                || event == MahjongMaidEvent.HU) {
                // 清空上一帧极短未过半的挥手冷却（例如高 AI 倍速下摸牌与出牌仅间隔 2~3 ticks），确保动作包稳定下发全追踪客户端
                if (event != MahjongMaidEvent.DRAW) {
                    maid.handSwinging = false;
                    maid.handSwingTicks = 0;
                }
                maid.swingHand(Hand.MAIN_HAND, true);
            }

            if (maid.getWorld() instanceof ServerWorld) {
                ServerWorld sw = (ServerWorld) maid.getWorld();
                if (event == MahjongMaidEvent.HU) {
                    spawnMaidParticles(sw, maid, ParticleTypes.HEART, 10, 0.35);
                    spawnMaidParticles(sw, maid, ParticleTypes.HAPPY_VILLAGER, 8, 0.40);
                } else if (event == MahjongMaidEvent.RIICHI || event == MahjongMaidEvent.TENPAI) {
                    spawnMaidParticles(sw, maid, ParticleTypes.END_ROD, 7, 0.28);
                } else if (event == MahjongMaidEvent.CHI || event == MahjongMaidEvent.PENG || event == MahjongMaidEvent.GANG) {
                    spawnMaidParticles(sw, maid, ParticleTypes.NOTE, 5, 0.30);
                } else if (event == MahjongMaidEvent.DEAL_IN) {
                    spawnMaidParticles(sw, maid, ParticleTypes.ANGRY_VILLAGER, 5, 0.30);
                } else if (event == MahjongMaidEvent.SIT) {
                    spawnMaidParticles(sw, maid, ParticleTypes.HEART, 4, 0.25);
                }
            }

            String bubbleKey = resolveBubbleKey(event, detailKey);
            if (!bubbleKey.isEmpty()) {
                boolean urgent = (event == MahjongMaidEvent.HU
                    || event == MahjongMaidEvent.RIICHI
                    || event == MahjongMaidEvent.DEAL_IN
                    || event == MahjongMaidEvent.TENPAI);
                boolean type2 = (event == MahjongMaidEvent.HU
                    || event == MahjongMaidEvent.RIICHI
                    || event == MahjongMaidEvent.DEAL_IN);
                pushBubble(maid, bubbleKey, type2, urgent);
            }
        }

        private static void spawnMaidParticles(ServerWorld sw, EntityMaid maid, ParticleEffect type, int count, double spread) {
            sw.spawnParticles(type, maid.getX(), maid.getEyeY() + 0.22, maid.getZ(), count, spread, 0.20, spread, 0.02);
        }

        private void pushBubble(EntityMaid maid, String translationKey, boolean type2, boolean bypassCooldown) {
            long now = System.currentTimeMillis();
            Long prev = lastBubbleTimeMs.get(maid.getUuid());
            if (!bypassCooldown && prev != null && (now - prev.longValue()) < 1600L) {
                return;
            }
            lastBubbleTimeMs.put(maid.getUuid(), Long.valueOf(now));
            Text msg = Text.translatable(translationKey);
            TextChatBubbleData data = type2 ? TextChatBubbleData.type2(msg) : TextChatBubbleData.type1(msg);
            maid.getChatBubbleManager().addChatBubble(data);
        }

        private static String resolveBubbleKey(MahjongMaidEvent event, String detailKey) {
            if (detailKey != null && !detailKey.isEmpty()) {
                return detailKey;
            }
            switch (event) {
                case SIT:
                    return "chatbubble.ballsports.mahjong.maid.sit";
                case CHI:
                    return "chatbubble.ballsports.mahjong.maid.chi";
                case PENG:
                    return "chatbubble.ballsports.mahjong.maid.peng";
                case GANG:
                    return "chatbubble.ballsports.mahjong.maid.gang";
                case RIICHI:
                    return "chatbubble.ballsports.mahjong.maid.riichi";
                case TENPAI:
                    return "chatbubble.ballsports.mahjong.maid.tenpai";
                case HU:
                    return "chatbubble.ballsports.mahjong.maid.hu";
                case DEAL_IN:
                    return "chatbubble.ballsports.mahjong.maid.deal_in";
                default:
                    return "";
            }
        }
    }
}
