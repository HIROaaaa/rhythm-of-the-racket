package io.github.hiroaaaa.ballsports.card;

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
 * Forty card-table Japanese maid voice events, sound whitelist, native TLM playback bridge,
 * anti-overlap cooldowns, and spectator chat filtering.
 */
public enum CardVoice {
    CARD_START("card_start", CardVoice.MEDIUM),
    CARD_PASS("card_pass", CardVoice.LOW),
    CARD_WIN("card_win", CardVoice.HIGH),
    CARD_LOSE("card_lose", CardVoice.HIGH),
    CARD_DRAW("card_draw", CardVoice.MEDIUM),

    DDZ_BID("ddz_bid", CardVoice.MEDIUM),
    DDZ_PASS_BID("ddz_pass_bid", CardVoice.LOW),
    DDZ_STRAIGHT("ddz_straight", CardVoice.MEDIUM),
    DDZ_PLANE("ddz_plane", CardVoice.MEDIUM),
    DDZ_BOMB("ddz_bomb", CardVoice.HIGH),
    DDZ_ROCKET("ddz_rocket", CardVoice.HIGH),
    DDZ_LAST_CARDS("ddz_last_cards", CardVoice.MEDIUM),
    DDZ_SPRING("ddz_spring", CardVoice.HIGH),

    EP_HIT("ep_hit", CardVoice.LOW),
    EP_STAND("ep_stand", CardVoice.LOW),
    EP_BUST("ep_bust", CardVoice.MEDIUM),
    EP_FIVE_DRAGON("ep_five_dragon", CardVoice.HIGH),

    BJ_HIT("bj_hit", CardVoice.LOW),
    BJ_STAND("bj_stand", CardVoice.LOW),
    BJ_DOUBLE("bj_double", CardVoice.MEDIUM),
    BJ_SPLIT("bj_split", CardVoice.MEDIUM),
    BJ_BLACKJACK("bj_blackjack", CardVoice.HIGH),
    BJ_BUST("bj_bust", CardVoice.MEDIUM),

    UNO_SKIP("uno_skip", CardVoice.MEDIUM),
    UNO_REVERSE("uno_reverse", CardVoice.MEDIUM),
    UNO_DRAW2("uno_draw2", CardVoice.MEDIUM),
    UNO_WILD("uno_wild", CardVoice.MEDIUM),
    UNO_DRAW4("uno_draw4", CardVoice.MEDIUM),
    UNO_CALL("uno_call", CardVoice.HIGH),
    UNO_CATCH("uno_catch", CardVoice.HIGH),

    TX_CHECK("tx_check", CardVoice.LOW),
    TX_CALL("tx_call", CardVoice.LOW),
    TX_RAISE("tx_raise", CardVoice.MEDIUM),
    TX_FOLD("tx_fold", CardVoice.LOW),
    TX_ALLIN("tx_allin", CardVoice.HIGH),
    TX_SHOWDOWN("tx_showdown", CardVoice.MEDIUM),

    ZJH_BLIND("zjh_blind", CardVoice.LOW),
    ZJH_LOOK("zjh_look", CardVoice.MEDIUM),
    ZJH_COMPARE("zjh_compare", CardVoice.MEDIUM),
    ZJH_LEOPARD("zjh_leopard", CardVoice.HIGH);

    public static final int LOW = 1;
    public static final int MEDIUM = 2;
    public static final int HIGH = 3;
    public static final int HEARING_RADIUS = 20;
    public static final int NORMAL_COOLDOWN_TICKS = 28;
    public static final int HIGH_COOLDOWN_TICKS = 8;
    public static final String SOUND_PREFIX = "card.voice.";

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

    private static final Map<String, CardVoice> BY_ID = new HashMap<String, CardVoice>();

    static {
        for (CardVoice v : values()) {
            BY_ID.put(v.id, v);
        }
    }

    private final String id;
    private final int priority;

    CardVoice(String id, int priority) {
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
        return "card.ballsports.voice_line." + id;
    }

    public static CardVoice byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static CardVoice bySoundPath(String path) {
        if (path == null || !path.startsWith(SOUND_PREFIX)) {
            return null;
        }
        return BY_ID.get(path.substring(SOUND_PREFIX.length()));
    }

    public static CardVoice byOrdinal(int ordinal) {
        CardVoice[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : null;
    }

    public static boolean isWhitelistedSound(Identifier id) {
        return id != null && isWhitelistedSound(id.getNamespace(), id.getPath());
    }

    public static boolean isWhitelistedSound(String namespace, String path) {
        return "ballsports".equals(namespace) && bySoundPath(path) != null;
    }

    /**
     * Strict in-round whitelist: when a maid is actively playing at a card table,
     * only the 40 registered ballsports:card.voice.* sounds are permitted.
     */
    public static boolean allowMaidSound(boolean inActiveCardRound, String namespace, String path) {
        return !inActiveCardRound || isWhitelistedSound(namespace, path);
    }

    public static void registerBridge(NativeVoiceBridge impl) {
        if (impl != null) {
            bridge = impl;
        }
    }

    public static boolean playNative(ServerWorld world, Entity maid, CardVoice voice, int radius) {
        return playNativeForRecipients(world, maid, voice, radius, null);
    }

    public static boolean playNativeForRecipients(ServerWorld world, Entity maid, CardVoice voice,
                                                  int radius, Set<UUID> allowedRecipients) {
        if (world == null || maid == null || voice == null) {
            return false;
        }
        SoundEvent sound = ModSounds.cardVoice(voice);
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

    public static List<UUID> selectSpectatorRecipients(Map<UUID, Double> playerDistSq, UUID[] seatedOwners,
                                                       int seatCount, int radius) {
        List<UUID> recipients = new ArrayList<UUID>();
        if (playerDistSq == null || playerDistSq.isEmpty() || radius <= 0) {
            return recipients;
        }
        Set<UUID> seated = new HashSet<UUID>();
        if (seatedOwners != null) {
            int limit = Math.min(seatCount, seatedOwners.length);
            for (int i = 0; i < limit; i++) {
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

    public static Text spectatorChat(String maidName, CardVoice voice) {
        Text speaker = io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter.speakerText(maidName);
        return Text.translatable("card.ballsports.voice_chat_prefix").formatted(Formatting.GOLD)
                .append(Text.translatable("voice.ballsports.subtitle_format",
                        speaker.copy().formatted(Formatting.LIGHT_PURPLE),
                        Text.translatable(voice.translationKey()).formatted(Formatting.WHITE)).formatted(Formatting.LIGHT_PURPLE));
    }

    public static final class Tracker {
        private long lastTick = -1000L;

        public boolean tryAcquire(CardVoice voice, long now) {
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
