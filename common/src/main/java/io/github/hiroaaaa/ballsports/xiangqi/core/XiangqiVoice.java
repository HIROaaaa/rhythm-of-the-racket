package io.github.hiroaaaa.ballsports.xiangqi.core;

import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

/**
 * Fourteen Chinese Chess Japanese maid voice events, strict TLM sound whitelist,
 * native playback bridge, anti-overlap cooldowns, and spectator/seated subtitle split.
 */
public enum XiangqiVoice {
    XQ_START("xq_start", XiangqiVoice.MEDIUM),
    XQ_CAPTURE("xq_capture", XiangqiVoice.LOW),
    XQ_CAPTURE_MAJOR("xq_capture_major", XiangqiVoice.MEDIUM),
    XQ_CANNON("xq_cannon", XiangqiVoice.HIGH),
    XQ_CHECK("xq_check", XiangqiVoice.HIGH),
    XQ_CHECKED("xq_checked", XiangqiVoice.HIGH),
    XQ_CHECKMATE("xq_checkmate", XiangqiVoice.HIGH),
    XQ_STALEMATE("xq_stalemate", XiangqiVoice.HIGH),
    XQ_GOOD_MOVE("xq_good_move", XiangqiVoice.MEDIUM),
    XQ_UNDO("xq_undo", XiangqiVoice.MEDIUM),
    XQ_DRAW("xq_draw", XiangqiVoice.HIGH),
    XQ_RESIGN("xq_resign", XiangqiVoice.HIGH),
    XQ_WIN("xq_win", XiangqiVoice.HIGH),
    XQ_LOSE("xq_lose", XiangqiVoice.HIGH);

    public static final int LOW = 1;
    public static final int MEDIUM = 2;
    public static final int HIGH = 3;
    public static final int HEARING_RADIUS = 20;
    public static final int NORMAL_COOLDOWN_TICKS = 28;
    public static final int HIGH_COOLDOWN_TICKS = 8;
    public static final String SOUND_PREFIX = "xiangqi.voice.";

    public interface NativeVoiceBridge {
        boolean play(ServerWorld world, Entity maid, SoundEvent sound, int radius);

        default boolean playForRecipients(ServerWorld world, Entity maid, SoundEvent sound, int radius,
                                          Set<UUID> allowedRecipients) {
            return play(world, maid, sound, radius);
        }
    }

    private static volatile NativeVoiceBridge bridge = new NativeVoiceBridge() {
        @Override
        public boolean play(ServerWorld world, Entity maid, SoundEvent sound, int radius) {
            return false;
        }
    };

    private static final Map<String, XiangqiVoice> BY_ID = new HashMap<String, XiangqiVoice>();

    static {
        for (XiangqiVoice v : values()) {
            BY_ID.put(v.id, v);
        }
    }

    private final String id;
    private final int priority;

    XiangqiVoice(String id, int priority) {
        this.id = id;
        this.priority = priority;
    }

    public String id() {
        return id;
    }

    public int priority() {
        return priority;
    }

    public String soundPath() {
        return SOUND_PREFIX + id;
    }

    public String translationKey() {
        return "xiangqi.ballsports.voice_line." + id;
    }

    public static XiangqiVoice byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static XiangqiVoice bySoundPath(String path) {
        if (path == null || !path.startsWith(SOUND_PREFIX)) {
            return null;
        }
        return BY_ID.get(path.substring(SOUND_PREFIX.length()));
    }

    public static XiangqiVoice byOrdinal(int ordinal) {
        XiangqiVoice[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : null;
    }

    public static boolean isWhitelistedSound(Identifier id) {
        return id != null && isWhitelistedSound(id.getNamespace(), id.getPath());
    }

    public static boolean isWhitelistedSound(String namespace, String path) {
        return "ballsports".equals(namespace) && bySoundPath(path) != null;
    }

    /**
     * Strict in-round whitelist: when a maid is actively seated/playing at a Xiangqi table,
     * only the 14 registered ballsports:xiangqi.voice.* sounds are permitted.
     */
    public static boolean allowMaidSound(boolean inActiveXiangqiRound, String namespace, String path) {
        return !inActiveXiangqiRound || isWhitelistedSound(namespace, path);
    }

    public static void registerBridge(NativeVoiceBridge impl) {
        if (impl != null) {
            bridge = impl;
        }
    }

    public static boolean playNative(ServerWorld world, Entity maid, XiangqiVoice voice, int radius) {
        return playNativeForRecipients(world, maid, voice, radius, null);
    }

    public static boolean playNativeForRecipients(ServerWorld world, Entity maid, XiangqiVoice voice,
                                                  int radius, Set<UUID> allowedRecipients) {
        if (world == null || maid == null || voice == null) {
            return false;
        }
        SoundEvent sound = ModSounds.xiangqiVoice(voice);
        if (sound == null) {
            return false;
        }
        if (allowedRecipients != null) {
            if (allowedRecipients.isEmpty()) {
                return false;
            }
            return bridge.playForRecipients(world, maid, sound, radius, allowedRecipients);
        }
        return bridge.play(world, maid, sound, radius);
    }

    public static List<UUID> selectSpectatorRecipients(Map<UUID, Double> playerDistSq, UUID[] seatedOwners, int radius) {
        List<UUID> recipients = new ArrayList<UUID>();
        if (playerDistSq == null || playerDistSq.isEmpty() || radius <= 0) {
            return recipients;
        }
        Set<UUID> seated = new HashSet<UUID>();
        if (seatedOwners != null) {
            for (int i = 0; i < seatedOwners.length; i++) {
                if (seatedOwners[i] != null) {
                    seated.add(seatedOwners[i]);
                }
            }
        }
        double limitSq = (double) radius * (double) radius;
        for (Map.Entry<UUID, Double> entry : playerDistSq.entrySet()) {
            UUID id = entry.getKey();
            Double distSq = entry.getValue();
            if (id != null && distSq != null && distSq <= limitSq && !seated.contains(id)) {
                recipients.add(id);
            }
        }
        return recipients;
    }

    public static Text spectatorChat(String maidName, XiangqiVoice voice) {
        Text speaker = io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter.speakerText(maidName);
        return Text.translatable("xiangqi.ballsports.voice_chat_prefix").formatted(Formatting.GOLD)
                .append(Text.translatable("voice.ballsports.subtitle_format",
                        speaker.copy().formatted(Formatting.LIGHT_PURPLE),
                        Text.translatable(voice.translationKey()).formatted(Formatting.WHITE)).formatted(Formatting.LIGHT_PURPLE));
    }

    public static final class Tracker {
        private long lastTick = -1000L;

        public boolean tryAcquire(XiangqiVoice voice, long now) {
            if (voice == null) {
                return false;
            }
            long gap = voice.priority() >= HIGH ? HIGH_COOLDOWN_TICKS : NORMAL_COOLDOWN_TICKS;
            if (now - lastTick < gap) {
                return false;
            }
            lastTick = now;
            return true;
        }

        public void reset() {
            lastTick = -1000L;
        }
    }
}
