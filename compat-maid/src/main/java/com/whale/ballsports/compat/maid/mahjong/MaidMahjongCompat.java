package com.whale.ballsports.compat.maid.mahjong;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidPlaySoundEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.whale.ballsports.BallSportsMod;
import com.whale.ballsports.mahjong.world.MahjongMaidBridge;
import com.whale.ballsports.mahjong.world.MahjongSeatEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;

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

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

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
        try {
            Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid");
            Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData");
            Class.forName("com.github.tartaricacid.touhoulittlemaid.api.event.MaidPlaySoundEvent");
            TlmHandler handler = new TlmHandler();
            handler.registerAudioHooks();
            available = true;
            initialized = true;
            MahjongMaidBridge.register(new MaidMahjongCompat(handler));
            BallSportsMod.LOGGER.info("[ballsports] 车万女仆麻将联动桥接已于 CommonSetup 延迟就绪。");
        } catch (Throwable err) {
            available = false;
            initialized = true;
            BallSportsMod.LOGGER.warn("[ballsports] 未检测到兼容的车万女仆版本，麻将桌将自动降级为纯内置 AI 补位: {}", err.toString());
        }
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

    @Override
    public double getMaidSeatYOffset(Entity entity) {
        return isAvailable() && handler.isMaid(entity) ? -0.460D : 0.0D;
    }

    @Override
    public void onMaidSeated(Entity entity, BlockPos tablePos, int seat) {
        if (isAvailable()) {
            handler.onSeated(entity, tablePos, seat);
        }
    }

    @Override
    public void onMaidDismounted(Entity entity) {
        if (isAvailable()) {
            handler.onDismounted(entity);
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
        private volatile boolean audioHookRegistered = false;

        void registerAudioHooks() {
            if (audioHookRegistered) {
                return;
            }
            audioHookRegistered = true;
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, MaidPlaySoundEvent.class, event -> {
                EntityMaid maid = event.getMaid();
                if (maid != null
                    && Boolean.TRUE.equals(mutedMaids.get(maid.getUuid()))
                    && maid.getVehicle() instanceof MahjongSeatEntity) {
                    event.setCanceled(true);
                }
            });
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

        void onSeated(Entity entity, BlockPos tablePos, int seat) {
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            savedStates.putIfAbsent(maid.getUuid(),
                new SavedMaidState(maid.isMaidInSittingPose(), maid.isHomeModeEnable(), maid.isSilent(), seat));
            maid.getNavigation().stop();
            // 关闭待机蹲坐改由椅子实体坐乘，开启 HomeMode 防止主人走开时被强行传送中断牌局
            maid.setInSittingPose(false);
            maid.setHomeModeEnable(true);
            float yaw = MahjongSeatEntity.seatFacingYaw(seat);
            maid.setYaw(yaw);
            maid.setHeadYaw(yaw);
            maid.bodyYaw = yaw;
            triggerReaction(maid, MahjongMaidEvent.SIT, "chatbubble.ballsports.mahjong.maid.sit");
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
                maid.swingHand(Hand.MAIN_HAND);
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
