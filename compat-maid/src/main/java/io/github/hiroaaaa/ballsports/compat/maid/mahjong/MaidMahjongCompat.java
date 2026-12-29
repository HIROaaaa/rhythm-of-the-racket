package io.github.hiroaaaa.ballsports.compat.maid.mahjong;

import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.network.NetworkHandler;
import com.github.tartaricacid.touhoulittlemaid.network.message.PlayMaidSoundMessage;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongMaidBridge;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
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
    public boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos tablePos, PlayerEntity requester) {
        return isAvailable() && handler.hasNearbyWrongTaskMaid(world, tablePos, requester);
    }

    @Override
    public String getMaidDisplayName(Entity entity) {
        return isAvailable() ? handler.displayName(entity) : "";
    }

    @Override
    public double getMaidSeatYOffset(Entity entity) {
        return isAvailable() && handler.isMaid(entity) ? io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight.offset(entity, MahjongTableLayout.CHAIR_SEAT_Y - MahjongTableLayout.SEAT_ENTITY_OFFSET_Y) : 0.0D;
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
    public boolean playMaidVoice(Entity entity, SoundEvent sound, int radius) {
        return isAvailable() && handler.playVoice(entity, sound, radius);
    }

    @Override
    public void triggerMaidReaction(Entity entity, MahjongMaidEvent event, String detailKey) {
        if (isAvailable()) {
            handler.triggerReaction(entity, event, detailKey);
        }
    }

    private static final class SavedMaidState {
        final boolean wasSitting;
        final boolean wasSilent;
        final int seat;

        SavedMaidState(boolean wasSitting, boolean wasSilent, int seat) {
            this.wasSitting = wasSitting;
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
            if (!maid.isAlive() || !maid.isTamed() || maid.hasVehicle()
                    || !MaidSportsMovement.hasSportsTask(maid)) {
                return false;
            }
            if (requester == null) {
                return true;
            }
            return maid.getOwnerUuid() != null && maid.getOwnerUuid().equals(requester.getUuid());
        }

        boolean hasNearbyWrongTaskMaid(ServerWorld world, BlockPos tablePos, PlayerEntity requester) {
            if (world == null || tablePos == null) {
                return false;
            }
            Box box = new Box(tablePos).expand(12.0D);
            return !LoadedArea.entities(world, EntityMaid.class, box, maid ->
                    maid != null && maid.isAlive() && maid.isTamed() && !maid.hasVehicle()
                            && !MaidSportsMovement.hasSportsTask(maid)
                            && (requester == null || (maid.getOwnerUuid() != null
                            && maid.getOwnerUuid().equals(requester.getUuid())))).isEmpty();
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
                new SavedMaidState(maid.isMaidInSittingPose(), maid.isSilent(), seat));
            maid.getNavigation().stop();
            maid.setInSittingPose(false);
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
                    new SavedMaidState(maid.isMaidInSittingPose(), maid.isSilent(), 0));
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
            maid.setVelocity(net.minecraft.util.math.Vec3d.ZERO);
            maid.fallDistance = 0.0F;
            onDismounted(maid);
        }

        boolean playVoice(Entity entity, SoundEvent sound, int radius) {
            if (!(entity instanceof EntityMaid) || sound == null || sound.getId() == null
                || !entity.isAlive() || entity.isRemoved()) {
                return false;
            }
            EntityMaid maid = (EntityMaid) entity;
            float soundFreq = maid.getConfigManager() != null ? maid.getConfigManager().getSoundFreq() : 1.0F;
            if (soundFreq <= 0.0F) {
                return false;
            }
            // Respect explicit silent flag on maids that were NOT muted only by our idle-chatter table toggle.
            if (maid.isSilent() && !Boolean.TRUE.equals(mutedMaids.get(maid.getUuid()))) {
                return false;
            }
            MobEntity mob = maid;
            mob.ambientSoundChance = MaidVoiceRules.postponeAmbient(mob.ambientSoundChance);
            String packId = maid.getSoundPackId();
            if (packId == null) {
                packId = "";
            }
            int clampedRadius = Math.min(MahjongMaidBridge.MAHJONG_VOICE_RADIUS, Math.max(1, radius));
            PlayMaidSoundMessage packet = new PlayMaidSoundMessage(sound.getId(), packId, maid.getId());
            if (maid.getWorld() instanceof ServerWorld) {
                ServerWorld sw = (ServerWorld) maid.getWorld();
                String path = sound.getId().getPath();
                boolean milestone = path.contains("hu") || path.contains("ron") || path.contains("tsumo")
                        || path.contains("riichi") || path.contains("yakuman")
                        || path.contains("baiman") || path.contains("haneman") || path.contains("mangan");
                int prio = milestone ? MaidVoiceFrequency.PRIORITY_HIGH : MaidVoiceFrequency.PRIORITY_MEDIUM;
                int baseCd = milestone ? 16 : 40;
                java.util.Set<UUID> allowed = MaidVoiceFrequency.selectRecipients(
                        sw, maid, null, clampedRadius, prio, baseCd);
                if (allowed.isEmpty()) {
                    return false;
                }
                double maxDistSq = (double) clampedRadius * (double) clampedRadius;
                for (ServerPlayerEntity p : sw.getPlayers()) {
                    if (p != null && !p.isDisconnected() && allowed.contains(p.getUuid())
                            && p.squaredDistanceTo(maid) <= maxDistSq) {
                        NetworkHandler.sendToClientPlayer(packet, p);
                    }
                }
                return true;
            }
            NetworkHandler.sendToNearby(maid, packet, clampedRadius);
            return true;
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
            if (maid.getWorld() instanceof ServerWorld) {
                ServerWorld sw = (ServerWorld) maid.getWorld();
                int prio = bypassCooldown ? MaidVoiceFrequency.PRIORITY_HIGH : MaidVoiceFrequency.PRIORITY_LOW;
                int baseCd = bypassCooldown ? 16 : 50;
                if (MaidVoiceFrequency.selectRecipients(sw, maid, null,
                        MahjongMaidBridge.MAHJONG_VOICE_RADIUS, prio, baseCd).isEmpty()) {
                    return;
                }
            }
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
