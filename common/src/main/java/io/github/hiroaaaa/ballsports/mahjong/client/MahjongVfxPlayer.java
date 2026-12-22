package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.vfx.MahjongVfxCatalog;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import io.github.hiroaaaa.ballsports.mahjong.world.TableAnimState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 麻将四规则通用客户端 3D 粒子编排器与层次感音效播放器（兼容 Sodium + Iris 光影）：
 * - 按增量序号 seq 严格去重回放所有公开事件，绝不泄露暗牌或他家秘密听牌；
 * - 全程以低颗粒度、低遮挡与分帧时间轴呈现立直、鸣牌、放铳雷击、分档和牌与四规则专属特效；
 * - 音效通过环境/方块声道于牌桌位置空间发声，独立于女仆语音静音开关；
 * - 粒子渲染受 {@link BallSportsClientSettings#isMahjongParticleEffectsEnabled()} 控制（默认开启）。
 */
public final class MahjongVfxPlayer {

    private static final double MAX_EFFECT_DISTANCE_SQ = 56.0D * 56.0D;

    private static final DustParticleEffect DUST_GOLD = new DustParticleEffect(new Vector3f(1.00F, 0.84F, 0.22F), 0.78F);
    private static final DustParticleEffect DUST_NATURAL_GOLD = new DustParticleEffect(new Vector3f(1.00F, 0.835F, 0.310F), 0.72F);
    private static final DustParticleEffect DUST_NATURAL_AQUA = new DustParticleEffect(new Vector3f(0.149F, 0.776F, 0.855F), 0.72F);
    private static final DustParticleEffect DUST_CRIMSON = new DustParticleEffect(new Vector3f(0.96F, 0.16F, 0.18F), 0.85F);
    private static final DustParticleEffect DUST_EMERALD = new DustParticleEffect(new Vector3f(0.18F, 0.92F, 0.62F), 0.72F);
    private static final DustParticleEffect DUST_CYAN = new DustParticleEffect(new Vector3f(0.24F, 0.86F, 1.00F), 0.72F);
    private static final DustParticleEffect DUST_AMBER = new DustParticleEffect(new Vector3f(1.00F, 0.62F, 0.14F), 0.80F);
    private static final DustParticleEffect DUST_VIOLET = new DustParticleEffect(new Vector3f(0.68F, 0.34F, 0.98F), 0.82F);
    private static final DustParticleEffect DUST_PLATINUM = new DustParticleEffect(new Vector3f(0.96F, 0.98F, 1.00F), 0.85F);
    private static final DustParticleEffect DUST_RAIN = new DustParticleEffect(new Vector3f(0.30F, 0.56F, 0.98F), 0.75F);
    private static final DustParticleEffect DUST_SILVER = new DustParticleEffect(new Vector3f(0.76F, 0.82F, 0.90F), 0.76F);
    private static final DustParticleEffect DUST_SAKURA = new DustParticleEffect(new Vector3f(1.00F, 0.68F, 0.82F), 0.68F);

    private static final Map<BlockPos, TableTracker> TABLES = new HashMap<BlockPos, TableTracker>();
    private static final Random RANDOM = new Random();

    private static final class ActiveTimeline {
        final MahjongVfxCatalog.VfxEvent event;
        int elapsed = 0;
        final int duration;

        ActiveTimeline(MahjongVfxCatalog.VfxEvent event, int duration) {
            this.event = event;
            this.duration = duration;
        }
    }

    private static final class QueuedVoice {
        final String slot;
        final int seat;
        final long playAtTick;
        final boolean lowPriority;

        QueuedVoice(String slot, int seat, long playAtTick, boolean lowPriority) {
            this.slot = slot;
            this.seat = seat;
            this.playAtTick = playAtTick;
            this.lowPriority = lowPriority;
        }
    }

    private static final class TableTracker {
        long lastProcessedSeq = 0L;
        boolean hasInitializedSeq = false;
        boolean wasAnimatingStart = false;
        MahjongVfxCatalog.VfxEvent deferredRoundStart = null;
        MahjongClientView latestView = null;
        long clientTicks = 0L;
        long voiceBusyUntilTick = 0L;
        long lastLowPriorityTick = -100L;
        final List<ActiveTimeline> timelines = new ArrayList<ActiveTimeline>();
        final List<QueuedVoice> voiceQueue = new ArrayList<QueuedVoice>();
        final MahjongVfxCatalog.LocalTenpaiEdgeTracker localTenpaiTracker = new MahjongVfxCatalog.LocalTenpaiEdgeTracker();
        final int[] naturalTenpaiAuraTicks = new int[4];
    }

    private MahjongVfxPlayer() {
    }

    public static void reset() {
        TABLES.clear();
    }

    public static void onSyncReceived(MahjongClientView view) {
        if (view == null || view.getTablePos() == null) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) {
            return;
        }
        BlockPos pos = view.getTablePos();
        if (mc.player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > MAX_EFFECT_DISTANCE_SQ) {
            TABLES.remove(pos);
            return;
        }

        TableTracker tracker = TABLES.get(pos);
        if (tracker == null) {
            tracker = new TableTracker();
            TABLES.put(pos, tracker);
        }
        tracker.latestView = view;

        List<MahjongVfxCatalog.VfxEvent> events = view.getRecentVfxEvents();
        if (events.isEmpty()) {
            tracker.hasInitializedSeq = true;
            tracker.wasAnimatingStart = view.getAnimState().isAnimatingStart();
            return;
        }

        long maxSeq = events.get(events.size() - 1).getSeq();
        if (!tracker.hasInitializedSeq) {
            // 首次走进房间/重连时直接对齐历史序号，不重播旧特效；仅当刚刚点击开局中才允许接管当前局的 ROUND_START
            tracker.hasInitializedSeq = true;
            if (view.getAnimState().isAnimatingStart()) {
                tracker.lastProcessedSeq = Math.max(0L, maxSeq - 1L);
            } else {
                tracker.lastProcessedSeq = maxSeq;
                tracker.wasAnimatingStart = false;
                return;
            }
        } else if (maxSeq < tracker.lastProcessedSeq) {
            // 兼容服务端重载世界等罕见序号回退场景
            tracker.lastProcessedSeq = 0L;
        }

        boolean animatingStart = view.getAnimState().isAnimatingStart();
        int suppressedTenpaiMask = 0;
        for (MahjongVfxCatalog.VfxEvent ev : events) {
            if (ev.getSeq() <= tracker.lastProcessedSeq) {
                continue;
            }
            tracker.lastProcessedSeq = ev.getSeq();
            if (ev.getType() == MahjongVfxCatalog.VfxType.ROUND_START && animatingStart) {
                tracker.deferredRoundStart = ev;
            } else {
                enqueueEvent(tracker, ev);
            }
            if (ev.getType() == MahjongVfxCatalog.VfxType.RIICHI
                || ev.getType() == MahjongVfxCatalog.VfxType.DOUBLE_RIICHI
                || ev.getType() == MahjongVfxCatalog.VfxType.TENPAI_LOCK) {
                int aSeat = ev.getActorSeat();
                if (aSeat >= 0 && aSeat < 4) {
                    suppressedTenpaiMask |= (1 << aSeat);
                }
            }
        }
        tracker.wasAnimatingStart = animatingStart;
        GamePhase phase = view.getPhase();
        if (phase == GamePhase.INIT) {
            tracker.timelines.clear();
            tracker.voiceQueue.clear();
            tracker.deferredRoundStart = null;
        }
        evaluateLocalNaturalTenpai(mc.world, pos, tracker, view, suppressedTenpaiMask);
    }

    private static void evaluateLocalNaturalTenpai(ClientWorld world,
                                                   BlockPos pos,
                                                   TableTracker tracker,
                                                   MahjongClientView view,
                                                   int suppressedTenpaiMask) {
        GamePhase phase = view.getPhase();
        if (phase == GamePhase.INIT || phase == GamePhase.EXCHANGE || phase == GamePhase.LACK_SELECTION
            || phase == GamePhase.AGARI || phase == GamePhase.RYUKYOKU || view.getAnimState().isAnimatingStart()) {
            tracker.localTenpaiTracker.onInactivePhase();
            for (int s = 0; s < 4; s++) {
                tracker.naturalTenpaiAuraTicks[s] = 0;
            }
            return;
        }
        int viewerSeat = view.getViewerSeat();
        boolean spectatorVisible = (viewerSeat < 0) && !view.isHideHandsFromSpectators();
        for (int s = 0; s < 4; s++) {
            boolean allowed = (s == viewerSeat) || spectatorVisible;
            if (!allowed || view.isWon(s)) {
                tracker.localTenpaiTracker.stepSeat(s, false, false);
                continue;
            }
            boolean lockedOrRiichi = ((suppressedTenpaiMask & (1 << s)) != 0)
                || view.isRiichi(s) || view.isTenpaiLocked(s);
            boolean nowTenpai = lockedOrRiichi
                || MahjongCrosshairController.computeCurrentTenpai(view, s) != null;
            boolean triggered = tracker.localTenpaiTracker.stepSeat(s, nowTenpai, lockedOrRiichi);
            if (triggered) {
                tracker.naturalTenpaiAuraTicks[s] = 14;
                if (world != null && BallSportsClientSettings.isMahjongVoiceEnabled()) {
                    Set<String> available = ModSounds.getRegisteredVoiceSlots().keySet();
                    String slot = available.contains("tenpai") ? "tenpai" : null;
                    if (slot != null && tracker.clientTicks >= tracker.voiceBusyUntilTick) {
                        SoundEvent sound = ModSounds.forMahjongVoiceSlot(slot);
                        if (sound != null) {
                            playSeatVoice(world, pos, s, sound);
                            tracker.voiceBusyUntilTick = tracker.clientTicks + 12L;
                        }
                    }
                }
            }
        }
        tracker.localTenpaiTracker.finishBaselineSync();
    }

    public static void onClientTick(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null || mc.isPaused()) {
            return;
        }
        if (TABLES.isEmpty()) {
            return;
        }

        ClientWorld world = mc.world;
        boolean particlesEnabled = BallSportsClientSettings.isMahjongParticleEffectsEnabled();
        boolean voicesEnabled = BallSportsClientSettings.isMahjongVoiceEnabled();

        Iterator<Map.Entry<BlockPos, TableTracker>> it = TABLES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, TableTracker> entry = it.next();
            BlockPos pos = entry.getKey();
            TableTracker tracker = entry.getValue();
            if (mc.player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > MAX_EFFECT_DISTANCE_SQ
                || !world.isChunkLoaded(pos)
                || !(LoadedBlocks.stateOrAir(world, pos).getBlock() instanceof MahjongTableBlock)) {
                tracker.voiceQueue.clear();
                tracker.timelines.clear();
                it.remove();
                continue;
            }

            tracker.clientTicks++;
            MahjongClientView view = tracker.latestView;
            if (view != null) {
                boolean animatingStart = view.getAnimState().isAnimatingStart();
                if (tracker.deferredRoundStart != null && !animatingStart) {
                    enqueueEvent(tracker, tracker.deferredRoundStart);
                    tracker.deferredRoundStart = null;
                }
                tracker.wasAnimatingStart = animatingStart;

                if (particlesEnabled && view.getPhase() != GamePhase.INIT && !animatingStart) {
                    tickPersistentSeatMarkers(world, pos, tracker, view, tracker.clientTicks);
                }
                for (int s = 0; s < 4; s++) {
                    if (tracker.naturalTenpaiAuraTicks[s] > 0) {
                        int elapsed = 14 - tracker.naturalTenpaiAuraTicks[s];
                        tracker.naturalTenpaiAuraTicks[s]--;
                        if (particlesEnabled) {
                            emitNaturalTenpaiAwakenParticles(world, pos, s, elapsed);
                        }
                    }
                }
            }

            if (!voicesEnabled) {
                tracker.voiceQueue.clear();
            } else if (!tracker.voiceQueue.isEmpty()) {
                tickQueuedVoices(world, pos, tracker);
            }

            if (!tracker.timelines.isEmpty()) {
                Iterator<ActiveTimeline> tlIt = tracker.timelines.iterator();
                while (tlIt.hasNext()) {
                    ActiveTimeline tl = tlIt.next();
                    tickTimeline(world, pos, tl, particlesEnabled);
                    tl.elapsed++;
                    if (tl.elapsed >= tl.duration) {
                        tlIt.remove();
                    }
                }
            }
        }
    }

    private static void enqueueEvent(TableTracker tracker, MahjongVfxCatalog.VfxEvent ev) {
        int dur = durationFor(ev);
        if (tracker.timelines.size() >= 12) {
            tracker.timelines.remove(0);
        }
        tracker.timelines.add(new ActiveTimeline(ev, dur));
        if (BallSportsClientSettings.isMahjongVoiceEnabled()) {
            scheduleVoicesForEvent(tracker, ev);
        }
    }

    private static void scheduleVoicesForEvent(TableTracker tracker, MahjongVfxCatalog.VfxEvent ev) {
        Set<String> available = ModSounds.getRegisteredVoiceSlots().keySet();
        if (available.isEmpty()) {
            return;
        }
        long now = tracker.clientTicks;
        MahjongVfxCatalog.VfxType type = ev.getType();
        if (type == MahjongVfxCatalog.VfxType.TSUMO || type == MahjongVfxCatalog.VfxType.RON) {
            // 清理低优先级插队语音，保证和牌分段播报干脆不叠音
            dropLowPriorityVoices(tracker);

            List<Integer> winSeats = collectWinSeatsOrdered(ev);
            String baseSlot = MahjongVfxCatalog.resolveEventVoiceSlot(type, available);
            int count = winSeats.size();
            long lastCallStart = now;
            if (baseSlot != null) {
                for (int i = 0; i < count; i++) {
                    long startAt = now + i * 5L;
                    tracker.voiceQueue.add(new QueuedVoice(baseSlot, winSeats.get(i), startAt, false));
                    lastCallStart = startAt;
                }
            }

            String specialSlot = MahjongVfxCatalog.resolveSpecialWinVoiceSlot(ev.getSpecialWinCallout(), available);
            if (specialSlot != null) {
                tracker.voiceQueue.add(new QueuedVoice(specialSlot, ev.getActorSeat(), lastCallStart + 13L, false));
            }

            String tierSlot = MahjongVfxCatalog.resolveTierVoiceSlot(ev.getWinVoiceTier(), available);
            if (tierSlot != null) {
                long offset;
                if (specialSlot == null) {
                    offset = 14L;
                } else if (ev.getSpecialWinCallout() == MahjongVfxCatalog.SpecialWinCallout.RINSHAN) {
                    offset = 44L;
                } else {
                    offset = 30L;
                }
                long tierAt = lastCallStart + offset;
                tracker.voiceQueue.add(new QueuedVoice(tierSlot, ev.getActorSeat(), tierAt, false));
                tracker.voiceBusyUntilTick = Math.max(tracker.voiceBusyUntilTick, tierAt + 20L);
            } else {
                tracker.voiceBusyUntilTick = Math.max(tracker.voiceBusyUntilTick, lastCallStart + (specialSlot != null ? 30L : 14L));
            }
            return;
        }

        String slot = MahjongVfxCatalog.resolveEventVoiceSlot(type, available);
        if (slot == null) {
            return;
        }
        boolean lowPriority = ("flower".equals(slot) || "dora".equals(slot));
        if (lowPriority) {
            // 短时间同类低优先级语音自动节流让位，避免连补多张花牌或大牌播报期间重叠吵杂
            if (now - tracker.lastLowPriorityTick < 10L
                || now < tracker.voiceBusyUntilTick
                || hasPendingVoices(tracker)) {
                return;
            }
            tracker.lastLowPriorityTick = now;
            tracker.voiceQueue.add(new QueuedVoice(slot, ev.getActorSeat(), now, true));
            tracker.voiceBusyUntilTick = now + 12L;
        } else {
            dropLowPriorityVoices(tracker);
            long playAt = (now < tracker.voiceBusyUntilTick && (tracker.voiceBusyUntilTick - now) <= 8L)
                ? tracker.voiceBusyUntilTick
                : now;
            if (tracker.voiceQueue.size() >= 8) {
                tracker.voiceQueue.remove(0);
            }
            tracker.voiceQueue.add(new QueuedVoice(slot, ev.getActorSeat(), playAt, false));
            tracker.voiceBusyUntilTick = playAt + ("round_start".equals(slot) || "draw".equals(slot) ? 20L : 10L);
        }
    }

    private static List<Integer> collectWinSeatsOrdered(MahjongVfxCatalog.VfxEvent ev) {
        List<Integer> seats = new ArrayList<Integer>(3);
        if (ev.getType() == MahjongVfxCatalog.VfxType.RON && Integer.bitCount(ev.getActorMask()) > 1) {
            int start = (ev.getSourceSeat() >= 0 && ev.getSourceSeat() < 4) ? (ev.getSourceSeat() + 1) & 3 : 0;
            for (int off = 0; off < 4; off++) {
                int s = (start + off) & 3;
                if (ev.hasActorSeatInMask(s)) {
                    seats.add(s);
                }
            }
        }
        if (seats.isEmpty()) {
            seats.add(ev.getActorSeat());
        }
        return seats;
    }

    private static void dropLowPriorityVoices(TableTracker tracker) {
        Iterator<QueuedVoice> it = tracker.voiceQueue.iterator();
        while (it.hasNext()) {
            if (it.next().lowPriority) {
                it.remove();
            }
        }
    }

    private static boolean hasPendingVoices(TableTracker tracker) {
        return !tracker.voiceQueue.isEmpty();
    }

    private static void tickQueuedVoices(ClientWorld world, BlockPos pos, TableTracker tracker) {
        Iterator<QueuedVoice> it = tracker.voiceQueue.iterator();
        while (it.hasNext()) {
            QueuedVoice qv = it.next();
            if (qv.playAtTick <= tracker.clientTicks) {
                it.remove();
                SoundEvent sound = ModSounds.forMahjongVoiceSlot(qv.slot);
                if (sound != null) {
                    playSeatVoice(world, pos, qv.seat, sound);
                }
            }
        }
    }

    private static void playSeatVoice(ClientWorld world, BlockPos pos, int seat, SoundEvent sound) {
        double wx = pos.getX() + 0.5D;
        double wy = pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.25D;
        double wz = pos.getZ() + 0.5D;
        if (seat >= 0 && seat < 4) {
            float[] xz = new float[2];
            MahjongTableLayout.seatLocalToWorldXZ(seat, 0.0F, 0.58F, xz);
            wx += xz[0];
            wz += xz[1];
        }
        world.playSound(wx, wy, wz, sound, SoundCategory.VOICE, 0.95F, 1.0F, false);
    }

    private static int durationFor(MahjongVfxCatalog.VfxEvent ev) {
        MahjongVfxCatalog.WinTier tier = ev.getWinTier();
        switch (ev.getType()) {
            case ROUND_START:
                return 14;
            case CHI:
            case PON:
                return 10;
            case KAN_OPEN:
            case KAN_CONCEALED:
                return 16;
            case TENPAI_LOCK:
                return 14;
            case RIICHI:
                return 20;
            case DOUBLE_RIICHI:
                return 28;
            case DORA_REVEAL:
                return 14;
            case SICHUAN_SWAP_THREE:
                return 18;
            case SICHUAN_VOID_LOCKED:
                return 12;
            case SICHUAN_RAIN:
                return 22;
            case SICHUAN_BLOOD_WIN:
                return 18;
            case SICHUAN_END_SETTLE:
                return 16;
            case FLOWER_REPLACE:
                return 16;
            case EXHAUSTIVE_DRAW:
                return 24;
            case TSUMO:
                if (tier == MahjongVfxCatalog.WinTier.YAKUMAN) return 44;
                if (tier == MahjongVfxCatalog.WinTier.MANGAN) return 30;
                return 20;
            case RON:
                if (tier == MahjongVfxCatalog.WinTier.YAKUMAN) return 46;
                if (tier == MahjongVfxCatalog.WinTier.MANGAN) return 32;
                return 22;
            default:
                return 12;
        }
    }

    private static void tickPersistentSeatMarkers(ClientWorld world,
                                                  BlockPos pos,
                                                  TableTracker tracker,
                                                  MahjongClientView view,
                                                  long ticks) {
        boolean showdown = (view.getPhase() == GamePhase.AGARI || view.getPhase() == GamePhase.RYUKYOKU);
        if (showdown) {
            return;
        }
        boolean isSichuan = "sichuan".equals(view.getRuleId());
        int viewerSeat = view.getViewerSeat();
        float[] xz = new float[2];
        for (int s = 0; s < 4; s++) {
            // 日麻立直点棒内敛余韵：每 9 tick 轻燃 1 枚细火苗，绝不干扰看牌
            if (view.isRiichi(s) && ((ticks + s * 2L) % 9L == 0L)) {
                MahjongTableLayout.seatLocalToWorldXZ(s, 0.0F, 0.200F, xz);
                world.addParticle(
                    ParticleTypes.FLAME,
                    pos.getX() + 0.5D + xz[0] + (RANDOM.nextDouble() - 0.5D) * 0.04D,
                    pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.032D,
                    pos.getZ() + 0.5D + xz[1] + (RANDOM.nextDouble() - 0.5D) * 0.015D,
                    0.0D, 0.008D, 0.0D
                );
            }
            // 本家自然听牌（非立直暗听/国标/港麻/川麻）持续微弱光粒提醒，每隔 15 tick 飘 1 颗于手牌两侧
            if (s == viewerSeat
                && !view.isWon(s)
                && !view.isRiichi(s)
                && !view.isTenpaiLocked(s)
                && (view.getPhase() == GamePhase.DRAW || view.getPhase() == GamePhase.DISCARD || view.getPhase() == GamePhase.WAIT_ACTION)
                && tracker.localTenpaiTracker.isInTenpai(s)
                && (ticks % 15L == 0L)) {
                float sideSign = ((ticks / 15L) % 2L == 0L) ? -1.0F : 1.0F;
                MahjongTableLayout.seatLocalToWorldXZ(s, sideSign * 0.46F, 0.72F, xz);
                world.addParticle(
                    DUST_NATURAL_GOLD,
                    pos.getX() + 0.5D + xz[0],
                    pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.11D,
                    pos.getZ() + 0.5D + xz[1],
                    0.0D, 0.012D, 0.0D
                );
            }
            // 血战到底先和退场玩家常驻淡金荣耀标记
            if (isSichuan && view.isWon(s) && ((ticks + s * 3L) % 10L == 0L)) {
                MahjongTableLayout.seatLocalToWorldXZ(s, 0.0F, 0.480F, xz);
                double wx = pos.getX() + 0.5D + xz[0];
                double wy = pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.08D;
                double wz = pos.getZ() + 0.5D + xz[1];
                world.addParticle(DUST_GOLD, wx + (RANDOM.nextDouble() - 0.5D) * 0.16D, wy, wz + (RANDOM.nextDouble() - 0.5D) * 0.16D,
                    0.0D, 0.01D, 0.0D);
                if (((ticks + s) % 20L) == 0L) {
                    world.addParticle(ParticleTypes.END_ROD, wx, wy + 0.04D, wz, 0.0D, 0.014D, 0.0D);
                }
            }
        }
    }

    private static void tickTimeline(ClientWorld world, BlockPos pos, ActiveTimeline tl, boolean particles) {
        MahjongVfxCatalog.VfxEvent ev = tl.event;
        int t = tl.elapsed;
        switch (ev.getType()) {
            case ROUND_START:
                playRoundStartSounds(world, pos, t);
                if (particles) emitRoundStartParticles(world, pos, t);
                break;
            case CHI:
                playCallSound(world, pos, ev.getActorSeat(), SoundEvents.BLOCK_AMETHYST_BLOCK_STEP, 1.38F, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.25F, t);
                if (particles) emitChiParticles(world, pos, ev, t);
                break;
            case PON:
                playCallSound(world, pos, ev.getActorSeat(), SoundEvents.BLOCK_AMETHYST_BLOCK_BREAK, 1.12F, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.38F, t);
                if (particles) emitPonParticles(world, pos, ev, t);
                break;
            case KAN_OPEN:
                playKanSound(world, pos, ev.getActorSeat(), false, t);
                if (particles) emitKanParticles(world, pos, ev, false, t);
                break;
            case KAN_CONCEALED:
                playKanSound(world, pos, ev.getActorSeat(), true, t);
                if (particles) emitKanParticles(world, pos, ev, true, t);
                break;
            case TENPAI_LOCK:
                if (t == 0) {
                    playSeatSound(world, pos, ev.getActorSeat(), SoundEvents.BLOCK_BEACON_ACTIVATE, 0.36F, 1.65F);
                }
                if (particles) emitTenpaiLockParticles(world, pos, ev, t);
                break;
            case RIICHI:
            case DOUBLE_RIICHI:
                boolean dbl = (ev.getType() == MahjongVfxCatalog.VfxType.DOUBLE_RIICHI);
                playRiichiSounds(world, pos, ev.getActorSeat(), dbl, t);
                if (particles) emitRiichiParticles(world, pos, ev.getActorSeat(), dbl, t, tl.duration);
                break;
            case DORA_REVEAL:
                if (t == 0) {
                    playTableSound(world, pos, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.55F, 1.55F);
                }
                if (particles) emitDoraRevealParticles(world, pos, t);
                break;
            case SICHUAN_SWAP_THREE:
                if (t == 0) {
                    playTableSound(world, pos, SoundEvents.ENTITY_ALLAY_AMBIENT_WITH_ITEM, 0.45F, 1.28F);
                    playTableSound(world, pos, SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE, 0.48F, 1.25F);
                }
                if (particles) emitSwapThreeParticles(world, pos, t);
                break;
            case SICHUAN_VOID_LOCKED:
                if (t == 0) {
                    playTableSound(world, pos, SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE, 0.55F, 1.15F);
                }
                if (particles) emitVoidLockedParticles(world, pos, t);
                break;
            case SICHUAN_RAIN:
                if (t == 0) {
                    playTableSound(world, pos, SoundEvents.WEATHER_RAIN_ABOVE, 0.42F, 1.35F);
                } else if (t == 2) {
                    playSeatSound(world, pos, ev.getActorSeat(), SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.42F, 1.12F);
                }
                if (particles) emitSichuanRainParticles(world, pos, ev, t);
                break;
            case SICHUAN_BLOOD_WIN:
                if (t == 0) {
                    playTableSound(world, pos, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.45F, 1.48F);
                }
                if (particles) emitBloodWinParticles(world, pos, ev, t);
                break;
            case SICHUAN_END_SETTLE:
                if (t == 0) {
                    playTableSound(world, pos, SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.55F, 0.85F);
                }
                if (particles) emitSichuanEndSettleParticles(world, pos, ev, t);
                break;
            case FLOWER_REPLACE:
                if (t == 0) {
                    playSeatSound(world, pos, ev.getActorSeat(), SoundEvents.BLOCK_CHERRY_LEAVES_STEP, 0.60F, 1.25F);
                    playSeatSound(world, pos, ev.getActorSeat(), SoundEvents.BLOCK_AMETHYST_CLUSTER_HIT, 0.35F, 1.50F);
                }
                if (particles) emitFlowerReplaceParticles(world, pos, ev, t);
                break;
            case EXHAUSTIVE_DRAW:
                if (t == 0) {
                    playTableSound(world, pos, SoundEvents.BLOCK_BEACON_DEACTIVATE, 0.48F, 0.84F);
                }
                if (particles) emitExhaustiveDrawParticles(world, pos, t);
                break;
            case TSUMO:
                playTsumoSounds(world, pos, ev, t);
                if (particles) emitTsumoParticles(world, pos, ev, t, tl.duration);
                break;
            case RON:
                playRonSounds(world, pos, ev, t);
                if (particles) emitRonParticles(world, pos, ev, t, tl.duration);
                break;
            default:
                break;
        }
    }

    // ---------- 音效编排（不依赖女仆语音开关，纯 BLOCKS 声道空间发音） ----------

    private static void playTableSound(ClientWorld world, BlockPos pos, SoundEvent sound, float vol, float pitch) {
        if (sound == null) return;
        world.playSound(pos.getX() + 0.5D, pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.1D, pos.getZ() + 0.5D,
            sound, SoundCategory.BLOCKS, vol, pitch, false);
    }

    private static void playSeatSound(ClientWorld world, BlockPos pos, int seat, SoundEvent sound, float vol, float pitch) {
        if (sound == null) return;
        if (seat < 0 || seat > 3) {
            playTableSound(world, pos, sound, vol, pitch);
            return;
        }
        float[] xz = new float[2];
        MahjongTableLayout.seatLocalToWorldXZ(seat, 0.0F, 0.55F, xz);
        world.playSound(pos.getX() + 0.5D + xz[0], pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.12D, pos.getZ() + 0.5D + xz[1],
            sound, SoundCategory.BLOCKS, vol, pitch, false);
    }

    private static void playRoundStartSounds(ClientWorld world, BlockPos pos, int t) {
        if (t == 0) {
            playTableSound(world, pos, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.55F, 1.15F);
            playTableSound(world, pos, SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE, 0.30F, 1.45F);
        }
    }

    private static void playCallSound(ClientWorld world, BlockPos pos, int seat,
                                      SoundEvent s1, float p1, SoundEvent s2, float p2, int t) {
        if (t == 0) {
            playSeatSound(world, pos, seat, s1, 0.50F, p1);
            playSeatSound(world, pos, seat, s2, 0.32F, p2);
        }
    }

    private static void playKanSound(ClientWorld world, BlockPos pos, int seat, boolean concealed, int t) {
        if (t == 0) {
            playSeatSound(world, pos, seat, SoundEvents.ENTITY_EVOKER_CAST_SPELL, 0.45F, concealed ? 0.90F : 1.15F);
            playSeatSound(world, pos, seat, SoundEvents.BLOCK_BELL_USE, 0.48F, concealed ? 1.10F : 1.32F);
        }
    }

    private static void playRiichiSounds(ClientWorld world, BlockPos pos, int seat, boolean dbl, int t) {
        if (t == 0) {
            playSeatSound(world, pos, seat, SoundEvents.BLOCK_BELL_RESONATE, 0.55F, dbl ? 1.45F : 1.30F);
            playSeatSound(world, pos, seat, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.24F, 1.80F);
        } else if (dbl && t == 2) {
            playSeatSound(world, pos, seat, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.50F, 1.42F);
        }
    }

    private static void playTsumoSounds(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t) {
        MahjongVfxCatalog.WinTier tier = ev.getWinTier();
        int seat = ev.getActorSeat();
        if (t == 0) {
            playSeatSound(world, pos, seat, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.55F, 1.25F);
            playSeatSound(world, pos, seat, SoundEvents.ENTITY_PLAYER_LEVELUP, 0.50F, tier == MahjongVfxCatalog.WinTier.NORMAL ? 1.20F : 1.05F);
            if (tier != MahjongVfxCatalog.WinTier.NORMAL) {
                playSeatSound(world, pos, seat, SoundEvents.BLOCK_BELL_RESONATE, 0.55F, 1.22F);
            }
            if (tier == MahjongVfxCatalog.WinTier.YAKUMAN) {
                playTableSound(world, pos, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.56F, 1.19F);
                playTableSound(world, pos, SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
                playTableSound(world, pos, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 0.26F, 1.20F);
            }
        } else if (t == 6 && ev.isSpecialBonus()) {
            playSeatSound(world, pos, seat, SoundEvents.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.48F, 1.35F);
        }
    }

    private static void playRonSounds(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t) {
        MahjongVfxCatalog.WinTier tier = ev.getWinTier();
        if (t == 0) {
            playSeatSound(world, pos, ev.getSourceSeat(), SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.42F, 1.45F);
        } else if (t == 7) {
            playSeatSound(world, pos, ev.getActorSeat(), SoundEvents.ENTITY_PLAYER_LEVELUP, 0.52F, 1.15F);
            playSeatSound(world, pos, ev.getActorSeat(), SoundEvents.BLOCK_BELL_USE, 0.55F, 1.30F);
            if (tier == MahjongVfxCatalog.WinTier.MANGAN) {
                playSeatSound(world, pos, ev.getActorSeat(), SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, 0.52F, 1.15F);
            } else if (tier == MahjongVfxCatalog.WinTier.YAKUMAN) {
                playTableSound(world, pos, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.56F, 1.19F);
                playTableSound(world, pos, SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 0.48F, 1.50F);
                playTableSound(world, pos, SoundEvents.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 0.55F, 1.05F);
                playTableSound(world, pos, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 0.30F, 1.25F);
            }
        } else if (t == 10 && ev.isSpecialBonus()) {
            playSeatSound(world, pos, ev.getActorSeat(), SoundEvents.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.48F, 1.38F);
        }
    }

    // ---------- 粒子编排（兼容 Sodium + Iris，低遮挡清晰定位） ----------

    private static void seatWorldPos(BlockPos tablePos, int seat, float lx, float dy, float lz, double[] outXYZ) {
        float[] xz = new float[2];
        MahjongTableLayout.seatLocalToWorldXZ(seat, lx, lz, xz);
        outXYZ[0] = tablePos.getX() + 0.5D + xz[0];
        outXYZ[1] = tablePos.getY() + MahjongTableLayout.TABLE_FELT_Y + dy;
        outXYZ[2] = tablePos.getZ() + 0.5D + xz[1];
    }

    private static void emitRing(ClientWorld world, double cx, double cy, double cz, double radius, int points,
                                 ParticleEffect effect, double vy) {
        for (int i = 0; i < points; i++) {
            double ang = (2.0D * Math.PI * i) / points;
            world.addParticle(effect,
                cx + Math.cos(ang) * radius,
                cy,
                cz + Math.sin(ang) * radius,
                0.0D, vy, 0.0D);
        }
    }

    private static void emitRoundStartParticles(ClientWorld world, BlockPos pos, int t) {
        if (t % 2 != 0) return;
        float prog = t / 12.0F;
        double[] xyz = new double[3];
        float sweepX = -0.45F + 0.90F * prog;
        for (int s = 0; s < 4; s++) {
            seatWorldPos(pos, s, sweepX, 0.09F, 0.58F, xyz);
            world.addParticle(DUST_GOLD, xyz[0], xyz[1], xyz[2], 0.0D, 0.01D, 0.0D);
            world.addParticle(DUST_EMERALD, xyz[0], xyz[1] + 0.03D, xyz[2], 0.0D, 0.01D, 0.0D);
        }
        if (t == 4) {
            emitRing(world, pos.getX() + 0.5D, pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.14D,
                pos.getZ() + 0.5D, 0.18D, 8, ParticleTypes.END_ROD, 0.018D);
        }
    }

    private static void emitChiParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t) {
        if (t % 2 != 0) return;
        int actor = ev.getActorSeat();
        if (actor < 0 || actor > 3) return;
        double[] dst = new double[3];
        seatWorldPos(pos, actor, 0.52F, 0.08F, 0.80F, dst);
        if (ev.getSourceSeat() >= 0 && ev.getSourceSeat() < 4) {
            double[] src = new double[3];
            seatWorldPos(pos, ev.getSourceSeat(), 0.0F, 0.08F, 0.30F, src);
            double frac = Math.min(1.0D, t / 8.0D);
            double x = src[0] + (dst[0] - src[0]) * frac;
            double z = src[2] + (dst[2] - src[2]) * frac;
            double y = src[1] + Math.sin(frac * Math.PI) * 0.20D;
            world.addParticle(DUST_EMERALD, x, y, z, 0.0D, 0.01D, 0.0D);
            world.addParticle(DUST_CYAN, x, y + 0.02D, z, 0.0D, 0.01D, 0.0D);
        }
        if (t >= 6) {
            emitRing(world, dst[0], dst[1], dst[2], 0.14D, 6, DUST_EMERALD, 0.012D);
            if (t == 8) {
                world.addParticle(ParticleTypes.HAPPY_VILLAGER, dst[0], dst[1] + 0.05D, dst[2], 0.0D, 0.02D, 0.0D);
            }
        }
    }

    private static void emitPonParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t) {
        if (t > 8) return;
        int actor = ev.getActorSeat();
        if (actor < 0 || actor > 3) return;
        double[] dst = new double[3];
        seatWorldPos(pos, actor, 0.50F, 0.08F, 0.80F, dst);
        if (t == 0 || t == 3) {
            double r = 0.12D + t * 0.04D;
            emitRing(world, dst[0], dst[1], dst[2], r, 8, DUST_AMBER, 0.015D);
            world.addParticle(ParticleTypes.CRIT, dst[0], dst[1] + 0.06D, dst[2], 0.02D, 0.04D, -0.02D);
            world.addParticle(ParticleTypes.CRIT, dst[0], dst[1] + 0.06D, dst[2], -0.02D, 0.04D, 0.02D);
        }
    }

    private static void emitKanParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, boolean concealed, int t) {
        if (t > 12 || t % 2 != 0) return;
        int actor = ev.getActorSeat();
        if (actor < 0 || actor > 3) return;
        double[] dst = new double[3];
        seatWorldPos(pos, actor, 0.50F, 0.09F, 0.78F, dst);
        double r = 0.10D + (t / 12.0D) * 0.36D;
        emitRing(world, dst[0], dst[1], dst[2], r, 10, concealed ? DUST_VIOLET : DUST_CYAN, 0.012D);
        if (t <= 6) {
            world.addParticle(concealed ? ParticleTypes.ENCHANT : ParticleTypes.ELECTRIC_SPARK,
                dst[0], dst[1] + 0.08D + t * 0.03D, dst[2], 0.0D, 0.04D, 0.0D);
        }
    }

    private static void emitTenpaiLockParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t) {
        if (t > 12 || t % 2 != 0) return;
        int actor = ev.getActorSeat();
        if (actor < 0 || actor > 3) return;
        double[] xyz = new double[3];
        seatWorldPos(pos, actor, 0.0F, 0.09F, 0.62F, xyz);
        emitRing(world, xyz[0], xyz[1], xyz[2], 0.16D + t * 0.012D, 8, DUST_NATURAL_AQUA, 0.012D);
        float sweepX = -0.36F + (t / 12.0F) * 0.72F;
        seatWorldPos(pos, actor, sweepX, 0.11F, 0.69F, xyz);
        world.addParticle(DUST_NATURAL_GOLD, xyz[0], xyz[1], xyz[2], 0.0D, 0.015D, 0.0D);
        if (t == 0 || t == 6 || t == 12) {
            world.addParticle(ParticleTypes.END_ROD, xyz[0], xyz[1] + 0.05D, xyz[2], 0.0D, 0.024D, 0.0D);
        }
    }

    /**
     * 自然听牌（国标/港麻/川麻/暗听）觉醒特效：
     * 在自己手牌前缘与桌沿掠过约 32 颗金色 #FFD54F + 翡翠 #26C6DA 星尘与 END_ROD，绝不遮挡牌面。
     */
    private static void emitNaturalTenpaiAwakenParticles(ClientWorld world, BlockPos pos, int seat, int t) {
        if (seat < 0 || seat > 3 || t < 0 || t >= 14) {
            return;
        }
        double[] xyz = new double[3];
        float prog = t / 13.0F;
        // 每帧沿手牌前缘 (lx ∈ [-0.46, +0.46]) 对称交错扫过金翠流光星环，14 ticks 共计 ~32 颗粒子
        float lxLeft = -0.46F + prog * 0.92F;
        float lxRight = 0.46F - prog * 0.92F;
        seatWorldPos(pos, seat, lxLeft, 0.095F, 0.70F, xyz);
        world.addParticle(DUST_NATURAL_GOLD, xyz[0], xyz[1], xyz[2], 0.0D, 0.014D, 0.0D);
        seatWorldPos(pos, seat, lxRight, 0.095F, 0.76F, xyz);
        world.addParticle(DUST_NATURAL_AQUA, xyz[0], xyz[1], xyz[2], 0.0D, 0.014D, 0.0D);

        if (t % 4 == 0) {
            seatWorldPos(pos, seat, lxLeft * 0.65F, 0.12F, 0.72F, xyz);
            world.addParticle(ParticleTypes.END_ROD, xyz[0], xyz[1], xyz[2], 0.0D, 0.020D, 0.0D);
        }
        if (t == 3 || t == 9) {
            seatWorldPos(pos, seat, (t == 3 ? -0.26F : 0.26F), 0.16F, 0.73F, xyz);
            world.addParticle(ParticleTypes.CHERRY_LEAVES, xyz[0], xyz[1], xyz[2], 0.0D, 0.008D, 0.0D);
        }
    }

    private static void emitRiichiParticles(ClientWorld world, BlockPos pos, int seat, boolean dbl, int t, int dur) {
        if (seat < 0 || seat > 3) return;
        double[] xyz = new double[3];
        seatWorldPos(pos, seat, 0.0F, 0.03F, 0.200F, xyz);
        if (t < 8) {
            double beamY = xyz[1] + (1.0D - t / 7.0D) * 1.15D;
            world.addParticle(dbl ? DUST_PLATINUM : DUST_CRIMSON, xyz[0], beamY, xyz[2], 0.0D, -0.04D, 0.0D);
            world.addParticle(ParticleTypes.END_ROD, xyz[0], beamY + 0.05D, xyz[2], 0.0D, -0.02D, 0.0D);
        }
        if (t == 7) {
            emitRing(world, xyz[0], xyz[1] + 0.04D, xyz[2], dbl ? 0.28D : 0.20D, 10, DUST_GOLD, 0.02D);
            emitRing(world, xyz[0], xyz[1] + 0.04D, xyz[2], 0.14D, 6, ParticleTypes.FLAME, 0.015D);
        } else if (dbl && t > 7 && t < dur && t % 3 == 0) {
            double ang = t * 0.65D;
            world.addParticle(ParticleTypes.ELECTRIC_SPARK,
                xyz[0] + Math.cos(ang) * 0.18D,
                xyz[1] + 0.06D + (t - 7) * 0.035D,
                xyz[2] + Math.sin(ang) * 0.18D,
                0.0D, 0.02D, 0.0D);
        }
    }

    private static void emitDoraRevealParticles(ClientWorld world, BlockPos pos, int t) {
        if (t % 2 != 0 || t > 12) return;
        double[] xyz = new double[3];
        seatWorldPos(pos, 2, 0.0F, 0.12F, MahjongTableLayout.WALL_Z, xyz);
        world.addParticle(DUST_GOLD, xyz[0] + (RANDOM.nextDouble() - 0.5D) * 0.18D, xyz[1], xyz[2] + (RANDOM.nextDouble() - 0.5D) * 0.08D,
            0.0D, 0.015D, 0.0D);
        if (t == 2 || t == 8) {
            world.addParticle(ParticleTypes.END_ROD, xyz[0], xyz[1] + 0.05D, xyz[2], 0.0D, 0.024D, 0.0D);
        }
    }

    private static void emitSwapThreeParticles(ClientWorld world, BlockPos pos, int t) {
        if (t > 14) return;
        double frac = t / 14.0D;
        double[] p0 = new double[3];
        double[] p1 = new double[3];
        for (int s = 0; s < 4; s++) {
            seatWorldPos(pos, s, 0.0F, 0.14F, 0.52F, p0);
            seatWorldPos(pos, (s + 1) & 3, 0.0F, 0.14F, 0.52F, p1);
            double x = p0[0] + (p1[0] - p0[0]) * frac;
            double z = p0[2] + (p1[2] - p0[2]) * frac;
            double y = p0[1] + Math.sin(frac * Math.PI) * 0.22D;
            world.addParticle(DUST_CYAN, x, y, z, 0.0D, 0.0D, 0.0D);
            if (t % 3 == 0) {
                world.addParticle(ParticleTypes.END_ROD, x, y + 0.03D, z, 0.0D, 0.01D, 0.0D);
            }
        }
    }

    private static void emitVoidLockedParticles(ClientWorld world, BlockPos pos, int t) {
        if (t != 0 && t != 5 && t != 9) return;
        double[] xyz = new double[3];
        for (int s = 0; s < 4; s++) {
            seatWorldPos(pos, s, 0.0F, 0.10F, 0.45F, xyz);
            emitRing(world, xyz[0], xyz[1], xyz[2], 0.14D + t * 0.015D, 6, DUST_VIOLET, 0.01D);
            if (t == 0) {
                world.addParticle(ParticleTypes.ENCHANT, xyz[0], xyz[1] + 0.16D, xyz[2], 0.0D, -0.05D, 0.0D);
            }
        }
    }

    private static void emitSichuanRainParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t) {
        if (t % 2 != 0) return;
        double[] xyz = new double[3];
        if (ev.getActorSeat() >= 0 && ev.getActorSeat() < 4 && t <= 12) {
            seatWorldPos(pos, ev.getActorSeat(), 0.0F, 0.14F, 0.52F, xyz);
            world.addParticle(DUST_GOLD, xyz[0] + (RANDOM.nextDouble() - 0.5D) * 0.24D, xyz[1] + 0.08D,
                xyz[2] + (RANDOM.nextDouble() - 0.5D) * 0.24D, 0.0D, 0.03D, 0.0D);
        }
        for (int s = 0; s < 4; s++) {
            if (!ev.hasActorSeatInMask(s)) continue;
            seatWorldPos(pos, s, 0.0F, 0.48F, 0.36F, xyz);
            for (int k = 0; k < 2; k++) {
                double rx = xyz[0] + (RANDOM.nextDouble() - 0.5D) * 0.34D;
                double rz = xyz[2] + (RANDOM.nextDouble() - 0.5D) * 0.22D;
                world.addParticle(DUST_RAIN, rx, xyz[1], rz, 0.0D, -0.08D, 0.0D);
                world.addParticle(ParticleTypes.FALLING_WATER, rx, xyz[1] + 0.05D, rz, 0.0D, -0.06D, 0.0D);
            }
        }
    }

    private static void emitBloodWinParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t) {
        if (t % 3 != 0) return;
        double[] xyz = new double[3];
        for (int s = 0; s < 4; s++) {
            if (!ev.hasActorSeatInMask(s)) continue;
            seatWorldPos(pos, s, 0.0F, 0.12F, 0.48F, xyz);
            emitRing(world, xyz[0], xyz[1] + t * 0.018D, xyz[2], 0.20D, 6, DUST_GOLD, 0.02D);
        }
    }

    private static void emitSichuanEndSettleParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t) {
        if (t % 3 != 0) return;
        double[] xyz = new double[3];
        for (int s = 0; s < 4; s++) {
            if (!ev.hasActorSeatInMask(s)) continue;
            seatWorldPos(pos, s, 0.0F, 0.10F, 0.45F, xyz);
            emitRing(world, xyz[0], xyz[1], xyz[2], 0.18D + t * 0.01D, 6, DUST_VIOLET, 0.01D);
        }
    }

    private static void emitFlowerReplaceParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t) {
        if (t % 2 != 0 || ev.getActorSeat() < 0 || ev.getActorSeat() > 3) return;
        double[] xyz = new double[3];
        seatWorldPos(pos, ev.getActorSeat(), 0.20F, 0.36F, 0.58F, xyz);
        world.addParticle(ParticleTypes.CHERRY_LEAVES,
            xyz[0] + (RANDOM.nextDouble() - 0.5D) * 0.22D,
            xyz[1],
            xyz[2] + (RANDOM.nextDouble() - 0.5D) * 0.22D,
            (RANDOM.nextDouble() - 0.5D) * 0.02D, -0.015D, (RANDOM.nextDouble() - 0.5D) * 0.02D);
        if (t <= 8) {
            world.addParticle(DUST_SAKURA, xyz[0], xyz[1] - 0.08D, xyz[2], 0.0D, 0.01D, 0.0D);
        }
    }

    private static void emitExhaustiveDrawParticles(ClientWorld world, BlockPos pos, int t) {
        if (t % 3 != 0) return;
        double r = 0.18D + (t / 24.0D) * 0.58D;
        emitRing(world, pos.getX() + 0.5D, pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.10D,
            pos.getZ() + 0.5D, r, 10, DUST_SILVER, 0.008D);
        if (t == 6) {
            world.addParticle(ParticleTypes.CLOUD,
                pos.getX() + 0.5D, pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.12D, pos.getZ() + 0.5D,
                0.0D, 0.012D, 0.0D);
        }
    }

    private static void emitTsumoParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t, int dur) {
        int seat = ev.getActorSeat();
        if (seat < 0 || seat > 3) return;
        emitWinCelebrationAtSeat(world, pos, seat, ev.getWinTier(), ev.isSpecialBonus(), t, dur, true);
    }

    private static void emitRonParticles(ClientWorld world, BlockPos pos, MahjongVfxCatalog.VfxEvent ev, int t, int dur) {
        if (t <= 6) {
            int srcSeat = ev.getSourceSeat();
            double[] src = new double[3];
            if (srcSeat >= 0 && srcSeat < 4) {
                seatWorldPos(pos, srcSeat, 0.0F, 0.14F, 0.30F, src);
            } else {
                src[0] = pos.getX() + 0.5D;
                src[1] = pos.getY() + MahjongTableLayout.TABLE_FELT_Y + 0.14D;
                src[2] = pos.getZ() + 0.5D;
            }
            double frac = t / 6.0D;
            double[] dst = new double[3];
            for (int w = 0; w < 4; w++) {
                if (!ev.hasActorSeatInMask(w) && w != ev.getActorSeat()) continue;
                seatWorldPos(pos, w, 0.0F, 0.15F, 0.46F, dst);
                double jitter = (t > 0 && t < 6) ? (RANDOM.nextDouble() - 0.5D) * 0.05D : 0.0D;
                double x = src[0] + (dst[0] - src[0]) * frac + jitter;
                double y = src[1] + (dst[1] - src[1]) * frac + Math.sin(frac * Math.PI) * 0.16D;
                double z = src[2] + (dst[2] - src[2]) * frac + jitter;
                world.addParticle(DUST_CRIMSON, x, y, z, 0.0D, 0.01D, 0.0D);
                world.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y + 0.02D, z, 0.0D, 0.02D, 0.0D);
            }
            return;
        }
        int burstT = t - 7;
        int burstDur = Math.max(10, dur - 7);
        for (int w = 0; w < 4; w++) {
            if (!ev.hasActorSeatInMask(w) && w != ev.getActorSeat()) continue;
            emitWinCelebrationAtSeat(world, pos, w, ev.getWinTier(), ev.isSpecialBonus(), burstT, burstDur, false);
        }
    }

    private static void emitWinCelebrationAtSeat(ClientWorld world,
                                                 BlockPos pos,
                                                 int seat,
                                                 MahjongVfxCatalog.WinTier tier,
                                                 boolean specialBonus,
                                                 int t,
                                                 int dur,
                                                 boolean tsumo) {
        if (t < 0 || t >= dur) return;
        double[] xyz = new double[3];
        seatWorldPos(pos, seat, 0.0F, 0.12F, 0.46F, xyz);

        double maxH = tier == MahjongVfxCatalog.WinTier.YAKUMAN ? 1.85D : (tier == MahjongVfxCatalog.WinTier.MANGAN ? 1.30D : 0.85D);
        double h = (t / (double) Math.max(1, dur)) * maxH;

        if (t == 0) {
            int pts = tier == MahjongVfxCatalog.WinTier.YAKUMAN ? 16 : (tier == MahjongVfxCatalog.WinTier.MANGAN ? 12 : 8);
            emitRing(world, xyz[0], xyz[1], xyz[2], 0.24D, pts, tsumo ? DUST_EMERALD : DUST_CRIMSON, 0.02D);
            emitRing(world, xyz[0], xyz[1] + 0.04D, xyz[2], 0.16D, pts / 2, DUST_GOLD, 0.025D);
        }

        if (t % 2 == 0) {
            double ang = t * 0.60D;
            double r = tier == MahjongVfxCatalog.WinTier.YAKUMAN ? 0.30D : 0.20D;
            world.addParticle(ParticleTypes.END_ROD,
                xyz[0] + Math.cos(ang) * r,
                xyz[1] + h,
                xyz[2] + Math.sin(ang) * r,
                0.0D, 0.025D, 0.0D);

            if (tier != MahjongVfxCatalog.WinTier.NORMAL) {
                world.addParticle(DUST_GOLD,
                    xyz[0] - Math.cos(ang) * r,
                    xyz[1] + h * 0.9D,
                    xyz[2] - Math.sin(ang) * r,
                    0.0D, 0.02D, 0.0D);
            }
        }

        if (tier == MahjongVfxCatalog.WinTier.YAKUMAN && t % 3 == 0) {
            double ang2 = -t * 0.55D;
            world.addParticle(ParticleTypes.SOUL_FIRE_FLAME,
                xyz[0] + Math.cos(ang2) * 0.34D,
                xyz[1] + h * 0.75D,
                xyz[2] + Math.sin(ang2) * 0.34D,
                0.0D, 0.025D, 0.0D);
            if (t == 6 || t == 18 || t == 30) {
                world.addParticle(ParticleTypes.TOTEM_OF_UNDYING, xyz[0], xyz[1] + 0.40D + h * 0.35D, xyz[2],
                    0.0D, 0.06D, 0.0D);
            }
        }

        if (specialBonus && (t == 3 || t == 9)) {
            emitRing(world, xyz[0], xyz[1] + 0.18D, xyz[2], 0.38D, 10, ParticleTypes.ELECTRIC_SPARK, 0.03D);
            emitRing(world, xyz[0], xyz[1] + 0.22D, xyz[2], 0.28D, 8, DUST_GOLD, 0.02D);
        }
    }
}
