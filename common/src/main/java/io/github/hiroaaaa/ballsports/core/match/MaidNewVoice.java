package io.github.hiroaaaa.ballsports.core.match;

import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Shared maid voice and native chat-bubble events for sports and tabletop games.
 */
public enum MaidNewVoice {
    // Volleyball & Beach Volleyball (13)
    VOLLEY_SERVE_1("volley_serve_1", "volley", MaidNewVoice.MEDIUM, 54, false, 28),
    VOLLEY_SERVE_2("volley_serve_2", "volley", MaidNewVoice.MEDIUM, 56, false, 28),
    VOLLEY_BEACH_SERVE("volley_beach_serve", "volley", MaidNewVoice.MEDIUM, 64, false, 28),
    VOLLEY_RECEIVE("volley_receive", "volley", MaidNewVoice.LOW, 52, false, 28),
    VOLLEY_SET("volley_set", "volley", MaidNewVoice.LOW, 52, false, 28),
    VOLLEY_SPIKE_1("volley_spike_1", "volley", MaidNewVoice.MEDIUM, 54, true, 28),
    VOLLEY_SPIKE_2("volley_spike_2", "volley", MaidNewVoice.MEDIUM, 54, true, 28),
    VOLLEY_BLOCK("volley_block", "volley", MaidNewVoice.HIGH, 58, true, 28),
    VOLLEY_DIVE("volley_dive", "volley", MaidNewVoice.MEDIUM, 54, true, 28),
    VOLLEY_POINT("volley_point", "volley", MaidNewVoice.HIGH, 58, false, 28),
    VOLLEY_MISS("volley_miss", "volley", MaidNewVoice.MEDIUM, 60, false, 28),
    VOLLEY_WIN("volley_win", "volley", MaidNewVoice.HIGH, 70, true, 28),
    VOLLEY_LOSE("volley_lose", "volley", MaidNewVoice.HIGH, 70, false, 28),

    // Airplane Chess (8)
    AIR_TAKEOFF("air_takeoff", "air", MaidNewVoice.MEDIUM, 58, false, 20),
    AIR_JUMP("air_jump", "air", MaidNewVoice.LOW, 56, false, 20),
    AIR_SHORTCUT("air_shortcut", "air", MaidNewVoice.HIGH, 60, true, 20),
    AIR_KNOCK("air_knock", "air", MaidNewVoice.HIGH, 60, true, 20),
    AIR_KNOCKED("air_knocked", "air", MaidNewVoice.HIGH, 62, true, 20),
    AIR_TRIPLE_SIX("air_triple_six", "air", MaidNewVoice.HIGH, 64, true, 20),
    AIR_GOAL("air_goal", "air", MaidNewVoice.HIGH, 60, false, 20),
    AIR_WIN("air_win", "air", MaidNewVoice.HIGH, 70, true, 20),

    // Monopoly (14)
    MONO_DOUBLES("mono_doubles", "mono", MaidNewVoice.MEDIUM, 58, false, 20),
    MONO_BUY("mono_buy", "mono", MaidNewVoice.LOW, 56, false, 20),
    MONO_MONOPOLY("mono_monopoly", "mono", MaidNewVoice.HIGH, 64, true, 20),
    MONO_HOUSE("mono_house", "mono", MaidNewVoice.LOW, 56, false, 20),
    MONO_HOTEL("mono_hotel", "mono", MaidNewVoice.HIGH, 62, true, 20),
    MONO_RENT_IN_SMALL("mono_rent_in_small", "mono", MaidNewVoice.LOW, 56, false, 20),
    MONO_RENT_IN_BIG("mono_rent_in_big", "mono", MaidNewVoice.HIGH, 64, true, 20),
    MONO_RENT_OUT_BIG("mono_rent_out_big", "mono", MaidNewVoice.HIGH, 66, true, 20),
    MONO_CARD_GOOD("mono_card_good", "mono", MaidNewVoice.MEDIUM, 56, false, 20),
    MONO_CARD_BAD("mono_card_bad", "mono", MaidNewVoice.MEDIUM, 56, true, 20),
    MONO_JAIL("mono_jail", "mono", MaidNewVoice.HIGH, 64, true, 20),
    MONO_UNJAIL("mono_unjail", "mono", MaidNewVoice.MEDIUM, 58, false, 20),
    MONO_BANKRUPT("mono_bankrupt", "mono", MaidNewVoice.HIGH, 68, true, 20),
    MONO_WIN("mono_win", "mono", MaidNewVoice.HIGH, 70, true, 20),

    // Starlight Party (10)
    PARTY_DICE("party_dice", "party", MaidNewVoice.LOW, 50, false, 20),
    PARTY_ITEM("party_item", "party", MaidNewVoice.MEDIUM, 58, false, 20),
    PARTY_STAR("party_star", "party", MaidNewVoice.HIGH, 66, true, 20),
    PARTY_BAD("party_bad", "party", MaidNewVoice.HIGH, 62, true, 20),
    PARTY_MINIGAME_START("party_minigame_start", "party", MaidNewVoice.MEDIUM, 58, false, 20),
    PARTY_MINIGAME_WIN("party_minigame_win", "party", MaidNewVoice.HIGH, 64, true, 20),
    PARTY_MINIGAME_LOSE("party_minigame_lose", "party", MaidNewVoice.MEDIUM, 62, false, 20),
    PARTY_RUSH("party_rush", "party", MaidNewVoice.HIGH, 62, true, 20),
    PARTY_BONUS("party_bonus", "party", MaidNewVoice.HIGH, 66, true, 20),
    PARTY_WIN("party_win", "party", MaidNewVoice.HIGH, 70, true, 20),

    // Mahjong Spirit Riichi (6)
    SPIRIT_READY("spirit_ready", "spirit", MaidNewVoice.MEDIUM, 60, false, 20),
    SPIRIT_CAST("spirit_cast", "spirit", MaidNewVoice.MEDIUM, 58, false, 20),
    SPIRIT_WARN("spirit_warn", "spirit", MaidNewVoice.HIGH, 62, false, 20),
    SPIRIT_SAFEGUARD("spirit_safeguard", "spirit", MaidNewVoice.HIGH, 66, true, 20),
    SPIRIT_GLIMPSE("spirit_glimpse", "spirit", MaidNewVoice.MEDIUM, 62, false, 20),
    SPIRIT_WIN("spirit_win", "spirit", MaidNewVoice.HIGH, 68, true, 20),

    // Ice hockey (25). Final argument is the recording length rounded up to ticks.
    HOCKEY_FACEOFF_1("hockey_faceoff_1", "custom", MaidNewVoice.MEDIUM, 70, false, 48, 78),
    HOCKEY_FACEOFF_2("hockey_faceoff_2", "custom", MaidNewVoice.MEDIUM, 70, false, 48, 99),
    HOCKEY_FACEOFF_3("hockey_faceoff_3", "custom", MaidNewVoice.MEDIUM, 70, false, 48, 72),
    HOCKEY_PASS_1("hockey_pass_1", "custom", MaidNewVoice.LOW, 50, false, 48, 46),
    HOCKEY_PASS_2("hockey_pass_2", "custom", MaidNewVoice.LOW, 56, false, 48, 52),
    HOCKEY_PASS_3("hockey_pass_3", "custom", MaidNewVoice.LOW, 50, false, 48, 44),
    HOCKEY_SHOOT_1("hockey_shoot_1", "custom", MaidNewVoice.MEDIUM, 61, true, 48, 57),
    HOCKEY_SHOOT_2("hockey_shoot_2", "custom", MaidNewVoice.MEDIUM, 57, true, 48, 53),
    HOCKEY_SHOOT_3("hockey_shoot_3", "custom", MaidNewVoice.MEDIUM, 53, true, 48, 49),
    HOCKEY_GOAL_1("hockey_goal_1", "custom", MaidNewVoice.HIGH, 54, true, 48, 50),
    HOCKEY_GOAL_2("hockey_goal_2", "custom", MaidNewVoice.HIGH, 70, true, 48, 75),
    HOCKEY_GOAL_3("hockey_goal_3", "custom", MaidNewVoice.HIGH, 70, true, 48, 77),
    HOCKEY_SAVE_1("hockey_save_1", "custom", MaidNewVoice.HIGH, 56, true, 48, 52),
    HOCKEY_SAVE_2("hockey_save_2", "custom", MaidNewVoice.HIGH, 54, true, 48, 50),
    HOCKEY_SAVE_3("hockey_save_3", "custom", MaidNewVoice.HIGH, 70, true, 48, 82),
    HOCKEY_STEAL_1("hockey_steal_1", "custom", MaidNewVoice.MEDIUM, 50, false, 48, 38),
    HOCKEY_STEAL_2("hockey_steal_2", "custom", MaidNewVoice.MEDIUM, 70, false, 48, 82),
    HOCKEY_STEAL_3("hockey_steal_3", "custom", MaidNewVoice.MEDIUM, 70, false, 48, 68),
    HOCKEY_CONCEDE_1("hockey_concede_1", "custom", MaidNewVoice.HIGH, 70, false, 48, 82),
    HOCKEY_CONCEDE_2("hockey_concede_2", "custom", MaidNewVoice.HIGH, 70, false, 48, 84),
    HOCKEY_CONCEDE_3("hockey_concede_3", "custom", MaidNewVoice.HIGH, 70, false, 48, 96),
    HOCKEY_WIN_1("hockey_win_1", "custom", MaidNewVoice.HIGH, 64, true, 48, 60),
    HOCKEY_WIN_2("hockey_win_2", "custom", MaidNewVoice.HIGH, 70, true, 48, 106),
    HOCKEY_LOSE_1("hockey_lose_1", "custom", MaidNewVoice.HIGH, 70, false, 48, 92),
    HOCKEY_LOSE_2("hockey_lose_2", "custom", MaidNewVoice.HIGH, 70, false, 48, 96),

    // Soccer (22)
    SOCCER_KICKOFF_1("soccer_kickoff_1", "custom", MaidNewVoice.MEDIUM, 56, false, 48),
    SOCCER_KICKOFF_2("soccer_kickoff_2", "custom", MaidNewVoice.MEDIUM, 58, false, 48),
    SOCCER_PASS_1("soccer_pass_1", "custom", MaidNewVoice.LOW, 52, false, 48),
    SOCCER_PASS_2("soccer_pass_2", "custom", MaidNewVoice.LOW, 54, false, 48),
    SOCCER_PASS_3("soccer_pass_3", "custom", MaidNewVoice.LOW, 54, false, 48),
    SOCCER_CALL_1("soccer_call_1", "custom", MaidNewVoice.LOW, 52, false, 48),
    SOCCER_ONETWO_1("soccer_onetwo_1", "custom", MaidNewVoice.MEDIUM, 56, false, 48),
    SOCCER_TACKLE_1("soccer_tackle_1", "custom", MaidNewVoice.MEDIUM, 56, true, 48),
    SOCCER_DEFEND_1("soccer_defend_1", "custom", MaidNewVoice.LOW, 54, false, 48),
    SOCCER_SHOOT_1("soccer_shoot_1", "custom", MaidNewVoice.MEDIUM, 54, true, 48),
    SOCCER_CLOSEUP_1("soccer_closeup_1", "custom", MaidNewVoice.HIGH, 62, true, 48),
    SOCCER_CLOSEUP_2("soccer_closeup_2", "custom", MaidNewVoice.HIGH, 64, true, 48),
    SOCCER_SAVE_1("soccer_save_1", "custom", MaidNewVoice.HIGH, 60, true, 48),
    SOCCER_SAVE_2("soccer_save_2", "custom", MaidNewVoice.MEDIUM, 60, false, 48),
    SOCCER_GOAL_1("soccer_goal_1", "custom", MaidNewVoice.HIGH, 66, true, 48),
    SOCCER_GOAL_2("soccer_goal_2", "custom", MaidNewVoice.HIGH, 66, true, 48),
    SOCCER_CONCEDE_1("soccer_concede_1", "custom", MaidNewVoice.HIGH, 62, false, 48),
    SOCCER_CONCEDE_2("soccer_concede_2", "custom", MaidNewVoice.MEDIUM, 62, false, 48),
    SOCCER_PENALTY_KICK("soccer_penalty_kick", "custom", MaidNewVoice.HIGH, 62, true, 48),
    SOCCER_PENALTY_SAVE("soccer_penalty_save", "custom", MaidNewVoice.HIGH, 64, true, 48),
    SOCCER_WIN_1("soccer_win_1", "custom", MaidNewVoice.HIGH, 70, true, 48),
    SOCCER_LOSE_1("soccer_lose_1", "custom", MaidNewVoice.HIGH, 70, false, 48),

    // Spirit Folios (26). Final argument is the recording length rounded up to ticks.
    FOLIO_START("folio_start", "custom", MaidNewVoice.MEDIUM, 66, false, 20, 93),
    FOLIO_TURN("folio_turn", "custom", MaidNewVoice.LOW, 58, false, 20, 75),
    FOLIO_ATTACK("folio_attack", "custom", MaidNewVoice.LOW, 60, false, 20, 76),
    FOLIO_BLOCK("folio_block", "custom", MaidNewVoice.MEDIUM, 58, false, 20, 57),
    FOLIO_HEAL("folio_heal", "custom", MaidNewVoice.MEDIUM, 54, false, 20, 48),
    FOLIO_CRAFT("folio_craft", "custom", MaidNewVoice.MEDIUM, 68, true, 20, 108),
    FOLIO_TNT("folio_tnt", "custom", MaidNewVoice.HIGH, 64, true, 20, 74),
    FOLIO_STORM("folio_storm", "custom", MaidNewVoice.HIGH, 68, true, 20, 96),
    FOLIO_CONTROL("folio_control", "custom", MaidNewVoice.MEDIUM, 58, false, 20, 63),
    FOLIO_MILK("folio_milk", "custom", MaidNewVoice.MEDIUM, 66, false, 20, 94),
    FOLIO_DIMENSION("folio_dimension", "custom", MaidNewVoice.HIGH, 68, true, 20, 87),
    FOLIO_EQUIP("folio_equip", "custom", MaidNewVoice.MEDIUM, 64, false, 20, 87),
    FOLIO_TOTEM("folio_totem", "custom", MaidNewVoice.HIGH, 68, true, 20, 78),
    FOLIO_SKILL_CREEPER("folio_skill_creeper", "custom", MaidNewVoice.HIGH, 68, true, 20, 94),
    FOLIO_SKILL_SKELETON("folio_skill_skeleton", "custom", MaidNewVoice.HIGH, 66, true, 20, 89),
    FOLIO_SKILL_ENDERMAN("folio_skill_enderman", "custom", MaidNewVoice.HIGH, 64, true, 20, 80),
    FOLIO_SKILL_GOLEM("folio_skill_golem", "custom", MaidNewVoice.HIGH, 64, true, 20, 75),
    FOLIO_SKILL_VILLAGER("folio_skill_villager", "custom", MaidNewVoice.HIGH, 68, true, 20, 96),
    FOLIO_SKILL_WITCH("folio_skill_witch", "custom", MaidNewVoice.HIGH, 66, true, 20, 89),
    FOLIO_SKILL_ZOMBIE("folio_skill_zombie", "custom", MaidNewVoice.HIGH, 64, true, 20, 77),
    FOLIO_SKILL_WARDEN("folio_skill_warden", "custom", MaidNewVoice.HIGH, 66, true, 20, 82),
    FOLIO_HIT("folio_hit", "custom", MaidNewVoice.MEDIUM, 62, false, 20, 91),
    FOLIO_LOW_HP("folio_low_hp", "custom", MaidNewVoice.HIGH, 68, true, 20, 99),
    FOLIO_KO("folio_ko", "custom", MaidNewVoice.HIGH, 70, true, 20, 120),
    FOLIO_WIN("folio_win", "custom", MaidNewVoice.HIGH, 70, true, 20, 94),
    FOLIO_LOSE("folio_lose", "custom", MaidNewVoice.HIGH, 70, false, 20, 101);

    public static final int LOW = 1;
    public static final int MEDIUM = 2;
    public static final int HIGH = 3;
    public static final int NORMAL_COOLDOWN_TICKS = 44;
    public static final int HIGH_COOLDOWN_TICKS = 16;
    public static final int MIN_BUBBLE_TICKS = 50;
    public static final int MAX_BUBBLE_TICKS = 70;

    public interface NativeBubbleVoiceBridge {
        boolean play(ServerWorld world, Entity maid, SoundEvent sound, String bubbleKey,
                     int bubbleTicks, boolean type2, int priority, int radius);

        default boolean playForRecipients(ServerWorld world, Entity maid, SoundEvent sound, String bubbleKey,
                                          int bubbleTicks, boolean type2, int priority, int radius,
                                          java.util.Set<UUID> allowedRecipients) {
            return play(world, maid, sound, bubbleKey, bubbleTicks, type2, priority, radius);
        }
    }

    private static volatile NativeBubbleVoiceBridge bridge = new NativeBubbleVoiceBridge() {
        @Override
        public boolean play(ServerWorld world, Entity maid, SoundEvent sound, String bubbleKey,
                            int bubbleTicks, boolean type2, int priority, int radius) {
            return false;
        }
    };

    private static final Map<String, MaidNewVoice> BY_ID = new HashMap<String, MaidNewVoice>();
    private static final Map<String, MaidNewVoice> BY_SOUND_PATH = new HashMap<String, MaidNewVoice>();

    static {
        for (MaidNewVoice v : values()) {
            BY_ID.put(v.id, v);
            BY_SOUND_PATH.put(v.soundPath(), v);
        }
    }

    private final String id;
    private final String group;
    private final int priority;
    private final int bubbleTicks;
    private final boolean type2;
    private final int radius;
    private final int audioTicks;

    MaidNewVoice(String id, String group, int priority, int bubbleTicks, boolean type2, int radius) {
        this(id, group, priority, bubbleTicks, type2, radius, 0);
    }

    MaidNewVoice(String id, String group, int priority, int bubbleTicks, boolean type2, int radius, int audioTicks) {
        this.audioTicks = audioTicks;
        this.id = id;
        this.group = group;
        this.priority = priority;
        this.bubbleTicks = bubbleTicks;
        this.type2 = type2;
        this.radius = radius;
    }

    public int audioTicks() { return audioTicks; }

    public boolean hockey() { return id.startsWith("hockey_"); }

    public boolean folio() { return id.startsWith("folio_"); }

    public boolean hockeyResult() {
        return hockey() && priority == HIGH && !id.startsWith("hockey_save_");
    }

    public boolean folioResult() {
        return this == FOLIO_WIN || this == FOLIO_LOSE;
    }

    public int recipientCooldown() {
        // The rink or folio table arbitrates one scoring or final match-end line cleanly.
        if (hockeyResult() || folioResult()) return 0;
        return priority >= HIGH ? HIGH_COOLDOWN_TICKS : NORMAL_COOLDOWN_TICKS;
    }

    public String id() {
        return id;
    }

    public String group() {
        return group;
    }

    public int priority() {
        return priority;
    }

    public int bubbleTicks() {
        return bubbleTicks;
    }

    public boolean type2() {
        return type2;
    }

    public int radius() {
        return radius;
    }

    public String soundPath() {
        return group + ".voice." + id;
    }

    public String oggRelativePath() {
        return "assets/ballsports/sounds/" + group + "/voice/" + id + ".ogg";
    }

    public String translationKey() {
        return group + ".ballsports.voice_line." + id;
    }

    public static MaidNewVoice byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static MaidNewVoice bySoundPath(String path) {
        return path == null ? null : BY_SOUND_PATH.get(path);
    }

    public static boolean isWhitelistedSound(Identifier id) {
        return id != null && "ballsports".equals(id.getNamespace()) && bySoundPath(id.getPath()) != null;
    }

    public static void registerBridge(NativeBubbleVoiceBridge next) {
        if (next != null) {
            bridge = next;
        }
    }

    public static boolean emit(ServerWorld world, Entity maid, MaidNewVoice voice, Tracker tracker,
                               boolean virtualAi, boolean enabled) {
        return emit(world, maid, voice, tracker, virtualAi, enabled, false, null);
    }

    public static boolean emit(ServerWorld world, Entity maid, MaidNewVoice voice, Tracker tracker,
                               boolean virtualAi, boolean enabled, boolean allowSilent) {
        return emit(world, maid, voice, tracker, virtualAi, enabled, allowSilent, null);
    }

    public static boolean emit(ServerWorld world, Entity maid, MaidNewVoice voice, Tracker tracker,
                               boolean virtualAi, boolean enabled, Collection<UUID> participants) {
        return emit(world, maid, voice, tracker, virtualAi, enabled, false, participants);
    }

    public static boolean emit(ServerWorld world, Entity maid, MaidNewVoice voice, Tracker tracker,
                               boolean virtualAi, boolean enabled, boolean allowSilent,
                               Collection<UUID> participants) {
        if (world == null || voice == null || !enabled) {
            return false;
        }
        if (virtualAi || maid == null || !maid.isAlive() || (maid.isSilent() && !allowSilent)) {
            return false;
        }
        long now = world.getTime();
        if (tracker != null && !tracker.tryAcquire(now, true, false, voice)) {
            return false;
        }
        SoundEvent sound = ModSounds.newMaidVoice(voice);
        if (sound == null) {
            return false;
        }
        int baseCd = voice.recipientCooldown();
        java.util.Set<UUID> allowed = MaidVoiceFrequency.selectRecipients(
                world, maid, participants, voice.radius, voice.priority, baseCd);
        if (allowed.isEmpty()) {
            return false;
        }
        try {
            boolean played = bridge.playForRecipients(world, maid, sound, voice.translationKey(),
                    voice.bubbleTicks, voice.type2, voice.priority, voice.radius, allowed);
            if (played) {
                boolean directChatOnly = MaidVoiceSubtitleRouter.isSportVoiceGroup(voice.group)
                        || voice.id.startsWith("soccer_") || voice.hockey();
                MaidVoiceSubtitleRouter.dispatchSubtitleAndChatToRecipients(
                        world, maid, voice.translationKey(), participants, voice.radius, false, directChatOnly, allowed);
            }
            return played;
        } catch (Throwable err) {
            io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn(
                    "[MaidNewVoice] 语音/气泡触发异常，已跳过 {}: {}", voice.id, err.toString());
            return false;
        }
    }

    /**
     * Per-table / per-court anti-overlap cooldown tracker.
     * Strictly rejects empty-seat virtual AI and prevents overlapping maid voices.
     */
    public static final class Tracker {
        private long lastTick = -10000L;
        private int lastPriority = 0;
        private final Map<UUID, Long> lastByMaid = new HashMap<UUID, Long>();

        public void reset() {
            lastTick = -10000L;
            lastPriority = 0;
            lastByMaid.clear();
        }

        public boolean canTrigger(long nowTick, boolean isRealMaid, boolean isVirtualAi, MaidNewVoice voice) {
            if (!isRealMaid || isVirtualAi || voice == null) {
                return false;
            }
            long elapsed = nowTick - lastTick;
            if (elapsed < 0L) {
                return true;
            }
            if (voice.priority >= HIGH) {
                return elapsed >= HIGH_COOLDOWN_TICKS;
            }
            return elapsed >= NORMAL_COOLDOWN_TICKS;
        }

        public boolean tryAcquire(long nowTick, boolean isRealMaid, boolean isVirtualAi, MaidNewVoice voice) {
            if (!canTrigger(nowTick, isRealMaid, isVirtualAi, voice)) {
                return false;
            }
            lastTick = nowTick;
            lastPriority = voice.priority;
            return true;
        }

        public boolean tryAcquireForMaid(UUID maidId, long nowTick, boolean isRealMaid, boolean isVirtualAi,
                                         MaidNewVoice voice, int perMaidMinTicks) {
            if (!isRealMaid || isVirtualAi || voice == null) {
                return false;
            }
            if (maidId != null) {
                Long prev = lastByMaid.get(maidId);
                if (prev != null && nowTick - prev.longValue() < perMaidMinTicks && nowTick >= prev.longValue()) {
                    return false;
                }
            }
            if (!tryAcquire(nowTick, isRealMaid, isVirtualAi, voice)) {
                return false;
            }
            if (maidId != null) {
                if (lastByMaid.size() > 32) {
                    long staleThreshold = Math.max(perMaidMinTicks, 1200);
                    java.util.Iterator<Map.Entry<UUID, Long>> it = lastByMaid.entrySet().iterator();
                    while (it.hasNext()) {
                        long ts = it.next().getValue().longValue();
                        if (nowTick < ts || nowTick - ts > staleThreshold) {
                            it.remove();
                        }
                    }
                }
                lastByMaid.put(maidId, Long.valueOf(nowTick));
            }
            return true;
        }
    }
}
