package io.github.hiroaaaa.ballsports.moleroulette.core;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceSubtitleRouter;
import io.github.hiroaaaa.ballsports.core.registry.ModSounds;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Seventy-five Japanese maid voice lines for Mole Roulette registered under
 * {@code ballsports:custom.voice.mole_*}, with measured durations (20 TPS ticks),
 * priority preemption levels, and zero-orphan event pools.
 */
public enum MoleVoice {
    // Match start & state cues (11)
    MOLE_START_1("mole_start_1", Pool.START, MoleVoice.MEDIUM, 90),
    MOLE_START_2("mole_start_2", Pool.START, MoleVoice.MEDIUM, 76),
    MOLE_START_3("mole_start_3", Pool.START, MoleVoice.MEDIUM, 71),
    MOLE_HIDE_1("mole_hide_1", Pool.HIDE, MoleVoice.LOW, 88),
    MOLE_HIDE_2("mole_hide_2", Pool.HIDE, MoleVoice.LOW, 51),
    MOLE_ATTACK_1("mole_attack_1", Pool.ATTACK, MoleVoice.LOW, 80),
    MOLE_ATTACK_2("mole_attack_2", Pool.ATTACK, MoleVoice.LOW, 51),
    MOLE_LOW_HP_1("mole_low_hp_1", Pool.LOW_HP, MoleVoice.HIGH, 92),
    MOLE_LOW_HP_2("mole_low_hp_2", Pool.LOW_HP, MoleVoice.HIGH, 76),
    MOLE_FORCE_END_1("mole_force_end_1", Pool.FORCE_END, MoleVoice.CRITICAL, 94),
    MOLE_FORCE_END_2("mole_force_end_2", Pool.FORCE_END, MoleVoice.CRITICAL, 75),

    // Combat hits, misses & counters (17)
    MOLE_HIT_LANDED_1("mole_hit_landed_1", Pool.HIT_LANDED, MoleVoice.HIGH, 60),
    MOLE_HIT_LANDED_2("mole_hit_landed_2", Pool.HIT_LANDED, MoleVoice.HIGH, 70),
    MOLE_HIT_LANDED_3("mole_hit_landed_3", Pool.HIT_LANDED, MoleVoice.HIGH, 70),
    MOLE_HIT_HEAVY_1("mole_hit_heavy_1", Pool.HIT_HEAVY, MoleVoice.HIGH, 69),
    MOLE_HIT_HEAVY_2("mole_hit_heavy_2", Pool.HIT_HEAVY, MoleVoice.HIGH, 86),
    MOLE_HIT_TAKEN_1("mole_hit_taken_1", Pool.HIT_TAKEN, MoleVoice.HIGH, 88),
    MOLE_HIT_TAKEN_2("mole_hit_taken_2", Pool.HIT_TAKEN, MoleVoice.HIGH, 102),
    MOLE_HIT_TAKEN_3("mole_hit_taken_3", Pool.HIT_TAKEN, MoleVoice.HIGH, 116),
    MOLE_HIT_TAKEN_HEAVY_1("mole_hit_taken_heavy_1", Pool.HIT_TAKEN_HEAVY, MoleVoice.HIGH, 76),
    MOLE_HIT_TAKEN_HEAVY_2("mole_hit_taken_heavy_2", Pool.HIT_TAKEN_HEAVY, MoleVoice.HIGH, 112),
    MOLE_MISS_1("mole_miss_1", Pool.MISS, MoleVoice.HIGH, 48),
    MOLE_MISS_2("mole_miss_2", Pool.MISS, MoleVoice.HIGH, 71),
    MOLE_MISS_3("mole_miss_3", Pool.MISS, MoleVoice.HIGH, 84),
    MOLE_COUNTER_KICK_1("mole_counter_kick_1", Pool.COUNTER_KICK, MoleVoice.HIGH, 62),
    MOLE_COUNTER_KICK_2("mole_counter_kick_2", Pool.COUNTER_KICK, MoleVoice.HIGH, 60),
    MOLE_COUNTER_BONK_1("mole_counter_bonk_1", Pool.COUNTER_BONK, MoleVoice.HIGH, 84),
    MOLE_COUNTER_BONK_2("mole_counter_bonk_2", Pool.COUNTER_BONK, MoleVoice.HIGH, 72),

    // Wine Fox segmented special animations (15) — HIGH so only terminal lines (VICTORY/DEFEAT/FORCE_END) hold CRITICAL.
    MOLE_FOX_TUG_1("mole_fox_tug_1", Pool.FOX_TUG, MoleVoice.HIGH, 68),
    MOLE_FOX_TUG_2("mole_fox_tug_2", Pool.FOX_TUG, MoleVoice.HIGH, 77),
    MOLE_FOX_SPIN_1("mole_fox_spin_1", Pool.FOX_SPIN, MoleVoice.HIGH, 80),
    MOLE_FOX_SPIN_2("mole_fox_spin_2", Pool.FOX_SPIN, MoleVoice.HIGH, 96),
    MOLE_FOX_WALL_1("mole_fox_wall_1", Pool.FOX_WALL, MoleVoice.HIGH, 100),
    MOLE_FOX_WALL_2("mole_fox_wall_2", Pool.FOX_WALL, MoleVoice.HIGH, 120),
    MOLE_FOX_GROUND_1("mole_fox_ground_1", Pool.FOX_GROUND, MoleVoice.HIGH, 86),
    MOLE_FOX_GROUND_2("mole_fox_ground_2", Pool.FOX_GROUND, MoleVoice.HIGH, 106),
    MOLE_FOX_SLAM_1("mole_fox_slam_1", Pool.FOX_SLAM, MoleVoice.HIGH, 84),
    MOLE_FOX_SLAM_2("mole_fox_slam_2", Pool.FOX_SLAM, MoleVoice.HIGH, 94),
    MOLE_FOX_SLAM_3("mole_fox_slam_3", Pool.FOX_SLAM, MoleVoice.HIGH, 76),
    MOLE_FOX_WHIP_SMUG_1("mole_fox_whip_smug_1", Pool.FOX_WHIP_SMUG, MoleVoice.HIGH, 61),
    MOLE_FOX_WHIP_SMUG_2("mole_fox_whip_smug_2", Pool.FOX_WHIP_SMUG, MoleVoice.HIGH, 59),
    MOLE_FOX_WHIP_STRIKE_1("mole_fox_whip_strike_1", Pool.FOX_WHIP_STRIKE, MoleVoice.HIGH, 58),
    MOLE_FOX_WHIP_STRIKE_2("mole_fox_whip_strike_2", Pool.FOX_WHIP_STRIKE, MoleVoice.HIGH, 59),

    // Eleven Mole Roulette props (26)
    MOLE_ITEM_MAGNIFIER_1("mole_item_magnifier_1", Pool.ITEM_MAGNIFIER, MoleVoice.MEDIUM, 106),
    MOLE_ITEM_MAGNIFIER_2("mole_item_magnifier_2", Pool.ITEM_MAGNIFIER, MoleVoice.MEDIUM, 73),
    MOLE_ITEM_BELL_USE_1("mole_item_bell_use_1", Pool.ITEM_BELL_USE, MoleVoice.MEDIUM, 75),
    MOLE_ITEM_BELL_TRICK_1("mole_item_bell_trick_1", Pool.ITEM_BELL_TRICK, MoleVoice.HIGH, 76),
    MOLE_ITEM_BELL_TRICK_2("mole_item_bell_trick_2", Pool.ITEM_BELL_TRICK, MoleVoice.HIGH, 90),
    MOLE_ITEM_BOARD_1("mole_item_board_1", Pool.ITEM_BOARD, MoleVoice.MEDIUM, 84),
    MOLE_ITEM_BOARD_2("mole_item_board_2", Pool.ITEM_BOARD, MoleVoice.MEDIUM, 76),
    MOLE_ITEM_HEAVY_1("mole_item_heavy_1", Pool.ITEM_HEAVY, MoleVoice.MEDIUM, 78),
    MOLE_ITEM_HEAVY_2("mole_item_heavy_2", Pool.ITEM_HEAVY, MoleVoice.MEDIUM, 88),
    MOLE_ITEM_SHIELD_1("mole_item_shield_1", Pool.ITEM_SHIELD, MoleVoice.HIGH, 71),
    MOLE_ITEM_SHIELD_2("mole_item_shield_2", Pool.ITEM_SHIELD, MoleVoice.HIGH, 73),
    MOLE_ITEM_CARROT_1("mole_item_carrot_1", Pool.ITEM_CARROT, MoleVoice.MEDIUM, 96),
    MOLE_ITEM_CARROT_2("mole_item_carrot_2", Pool.ITEM_CARROT, MoleVoice.MEDIUM, 90),
    MOLE_ITEM_DECOY_1("mole_item_decoy_1", Pool.ITEM_DECOY, MoleVoice.HIGH, 68),
    MOLE_ITEM_DECOY_2("mole_item_decoy_2", Pool.ITEM_DECOY, MoleVoice.HIGH, 76),
    MOLE_ITEM_STEAL_1("mole_item_steal_1", Pool.ITEM_STEAL, MoleVoice.MEDIUM, 77),
    MOLE_ITEM_STEAL_2("mole_item_steal_2", Pool.ITEM_STEAL, MoleVoice.MEDIUM, 76),
    MOLE_ITEM_DRUM_1("mole_item_drum_1", Pool.ITEM_DRUM, MoleVoice.MEDIUM, 77),
    MOLE_ITEM_DRUM_2("mole_item_drum_2", Pool.ITEM_DRUM, MoleVoice.MEDIUM, 90),
    MOLE_ITEM_THORN_USE_1("mole_item_thorn_use_1", Pool.ITEM_THORN_USE, MoleVoice.MEDIUM, 96),
    MOLE_ITEM_THORN_HIT_1("mole_item_thorn_hit_1", Pool.ITEM_THORN_HIT, MoleVoice.HIGH, 94),
    MOLE_ITEM_THORN_HIT_2("mole_item_thorn_hit_2", Pool.ITEM_THORN_HIT, MoleVoice.HIGH, 88),
    MOLE_ITEM_DICE_GOOD_1("mole_item_dice_good_1", Pool.ITEM_DICE_GOOD, MoleVoice.MEDIUM, 92),
    MOLE_ITEM_DICE_GOOD_2("mole_item_dice_good_2", Pool.ITEM_DICE_GOOD, MoleVoice.MEDIUM, 77),
    MOLE_ITEM_DICE_BAD_1("mole_item_dice_bad_1", Pool.ITEM_DICE_BAD, MoleVoice.MEDIUM, 80),
    MOLE_ITEM_DICE_BAD_2("mole_item_dice_bad_2", Pool.ITEM_DICE_BAD, MoleVoice.MEDIUM, 98),

    // Match outcomes (6)
    MOLE_VICTORY_1("mole_victory_1", Pool.VICTORY, MoleVoice.CRITICAL, 69),
    MOLE_VICTORY_2("mole_victory_2", Pool.VICTORY, MoleVoice.CRITICAL, 94),
    MOLE_VICTORY_3("mole_victory_3", Pool.VICTORY, MoleVoice.CRITICAL, 72),
    MOLE_DEFEAT_1("mole_defeat_1", Pool.DEFEAT, MoleVoice.CRITICAL, 118),
    MOLE_DEFEAT_2("mole_defeat_2", Pool.DEFEAT, MoleVoice.CRITICAL, 88),
    MOLE_DEFEAT_3("mole_defeat_3", Pool.DEFEAT, MoleVoice.CRITICAL, 96);

    public static final int LOW = 1;
    public static final int MEDIUM = 2;
    public static final int HIGH = 3;
    public static final int CRITICAL = 4;
    public static final int HEARING_RADIUS = 20;
    public static final String SOUND_PREFIX = "custom.voice.";
    public static final String LANG_PREFIX = "custom.ballsports.voice_line.";

    public enum Pool {
        START,
        HIDE,
        ATTACK,
        LOW_HP,
        FORCE_END,
        HIT_LANDED,
        HIT_HEAVY,
        HIT_TAKEN,
        HIT_TAKEN_HEAVY,
        MISS,
        COUNTER_KICK,
        COUNTER_BONK,
        FOX_TUG,
        FOX_SPIN,
        FOX_WALL,
        FOX_GROUND,
        FOX_SLAM,
        FOX_WHIP_SMUG,
        FOX_WHIP_STRIKE,
        ITEM_MAGNIFIER,
        ITEM_BELL_USE,
        ITEM_BELL_TRICK,
        ITEM_BOARD,
        ITEM_HEAVY,
        ITEM_SHIELD,
        ITEM_CARROT,
        ITEM_DECOY,
        ITEM_STEAL,
        ITEM_DRUM,
        ITEM_THORN_USE,
        ITEM_THORN_HIT,
        ITEM_DICE_GOOD,
        ITEM_DICE_BAD,
        VICTORY,
        DEFEAT;

        public MoleVoice pick(Random rng) {
            MoleVoice[] arr = BY_POOL.get(this);
            if (arr == null || arr.length == 0) {
                return null;
            }
            if (arr.length == 1 || rng == null) {
                return arr[0];
            }
            return arr[rng.nextInt(arr.length)];
        }

        public MoleVoice[] entries() {
            MoleVoice[] arr = BY_POOL.get(this);
            return arr == null ? new MoleVoice[0] : arr.clone();
        }
    }

    public interface NativeVoiceBridge {
        boolean play(ServerWorld world, Entity maid, SoundEvent sound, String bubbleKey,
                     int durationTicks, int priority, int radius, boolean allowConcealedSilent);

        default boolean playForRecipients(ServerWorld world, Entity maid, SoundEvent sound, String bubbleKey,
                                          int durationTicks, int priority, int radius,
                                          boolean allowConcealedSilent, java.util.Set<UUID> allowedRecipients) {
            return play(world, maid, sound, bubbleKey, durationTicks, priority, radius, allowConcealedSilent);
        }
    }

    private static volatile NativeVoiceBridge bridge = (world, maid, sound, bubbleKey,
                                                        durationTicks, priority, radius, allowConcealedSilent) -> false;

    private static final Map<String, MoleVoice> BY_ID = new HashMap<String, MoleVoice>();
    private static final Map<String, MoleVoice> BY_SOUND_PATH = new HashMap<String, MoleVoice>();
    private static final Map<Pool, MoleVoice[]> BY_POOL;

    static {
        Map<Pool, java.util.List<MoleVoice>> grouped = new EnumMap<Pool, java.util.List<MoleVoice>>(Pool.class);
        for (Pool p : Pool.values()) {
            grouped.put(p, new java.util.ArrayList<MoleVoice>());
        }
        for (MoleVoice v : values()) {
            BY_ID.put(v.id, v);
            BY_SOUND_PATH.put(v.soundPath(), v);
            grouped.get(v.pool).add(v);
        }
        Map<Pool, MoleVoice[]> frozen = new EnumMap<Pool, MoleVoice[]>(Pool.class);
        for (Map.Entry<Pool, java.util.List<MoleVoice>> e : grouped.entrySet()) {
            frozen.put(e.getKey(), e.getValue().toArray(new MoleVoice[0]));
        }
        BY_POOL = Collections.unmodifiableMap(frozen);
    }

    private final String id;
    private final Pool pool;
    private final int priority;
    private final int durationTicks;

    MoleVoice(String id, Pool pool, int priority, int durationTicks) {
        this.id = id;
        this.pool = pool;
        this.priority = priority;
        this.durationTicks = durationTicks;
    }

    public String id() {
        return id;
    }

    public Pool pool() {
        return pool;
    }

    public int priority() {
        return priority;
    }

    public int durationTicks() {
        return durationTicks;
    }

    public String soundPath() {
        return SOUND_PREFIX + id;
    }

    public String translationKey() {
        return LANG_PREFIX + id;
    }

    public String oggRelativePath() {
        return "assets/ballsports/sounds/custom/voice/" + id + ".ogg";
    }

    public static MoleVoice byId(String id) {
        return id == null ? null : BY_ID.get(id);
    }

    public static MoleVoice bySoundPath(String path) {
        return path == null ? null : BY_SOUND_PATH.get(path);
    }

    public static boolean isWhitelistedSound(Identifier id) {
        return id != null && "ballsports".equals(id.getNamespace()) && bySoundPath(id.getPath()) != null;
    }

    public static int priorityOfSound(Identifier id) {
        MoleVoice v = (id != null && "ballsports".equals(id.getNamespace())) ? bySoundPath(id.getPath()) : null;
        return v == null ? 0 : v.priority;
    }

    /** Measured clip length (20 TPS -> ms) plus a short decode/render guard so stale handles self-expire. */
    public static long maxDurationMsOfSound(Identifier id) {
        MoleVoice v = (id != null && "ballsports".equals(id.getNamespace())) ? bySoundPath(id.getPath()) : null;
        return v == null ? 5000L : (v.durationTicks * 50L + 300L);
    }

    public static int maxDurationTicks(Pool pool) {
        MoleVoice[] arr = BY_POOL.get(pool);
        int max = 0;
        if (arr != null) {
            for (MoleVoice v : arr) {
                if (v.durationTicks > max) {
                    max = v.durationTicks;
                }
            }
        }
        return max;
    }

    public static void registerBridge(NativeVoiceBridge impl) {
        if (impl != null) {
            bridge = impl;
        }
    }

    public static boolean emitPool(ServerWorld world, Entity maid, Pool pool, Random rng,
                                   Collection<UUID> participants, boolean allowConcealedSilent) {
        if (pool == null) {
            return false;
        }
        return emit(world, maid, pool.pick(rng), participants, allowConcealedSilent);
    }

    public static boolean emit(ServerWorld world, Entity maid, MoleVoice voice,
                               Collection<UUID> participants, boolean allowConcealedSilent) {
        if (world == null || maid == null || voice == null || !maid.isAlive()) {
            return false;
        }
        if (maid.isSilent() && !allowConcealedSilent) {
            return false;
        }
        int freqPriority = voice.priority >= HIGH
                ? io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.PRIORITY_HIGH
                : (voice.priority >= MEDIUM
                ? io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.PRIORITY_MEDIUM
                : io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency.PRIORITY_LOW);
        int baseCd = voice.priority >= CRITICAL ? 0 : (voice.priority >= HIGH ? 20 : 44);
        java.util.Set<UUID> allowed = io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency
                .selectRecipients(world, maid, participants, HEARING_RADIUS, freqPriority, baseCd);
        if (allowed.isEmpty()) {
            return false;
        }
        SoundEvent sound = ModSounds.moleVoice(voice);
        boolean played = false;
        if (sound != null) {
            try {
                played = bridge.playForRecipients(world, maid, sound, voice.translationKey(),
                        voice.durationTicks, voice.priority, HEARING_RADIUS, allowConcealedSilent, allowed);
            } catch (Throwable err) {
                BallSportsMod.LOGGER.warn("[MoleVoice] 语音触发异常 {}: {}", voice.id, err.toString());
            }
        }
        MaidVoiceSubtitleRouter.dispatchSubtitleAndChatToRecipients(
                world, maid, voice.translationKey(), participants, HEARING_RADIUS, false, true, allowed);
        return played;
    }

    public enum ResolveBeat {
        START,
        IMPACT,
        WHIP_EMERGE,
        WHIP_COIL,
        WHIP_CONTACT,
        COUNTER,
        PULL_GRAB,
        PULL_SPIN,
        FLIGHT_IMPACT
    }

    public static final class ResolveCue {
        public final boolean targetAttacker;
        public final Pool pool;

        public ResolveCue(boolean targetAttacker, Pool pool) {
            this.targetAttacker = targetAttacker;
            this.pool = pool;
        }
    }

    /**
     * Pure-Java truth table mapping each resolve beat and outcome to at most one voice per actor.
     * Shared verbatim by {@code MoleRouletteBlockEntity} and unit tests so event-line parity cannot drift.
     */
    public static java.util.List<ResolveCue> planResolveVoices(
            ResolveBeat beat, boolean atkMaid, boolean hideMaid,
            boolean hit, AnimationVariant variant, boolean subTrig,
            boolean trickedByBell, boolean heavy, boolean helmetBlocked,
            boolean isKo, boolean thornTrig, boolean slam, boolean wallImpact) {
        java.util.List<ResolveCue> out = new java.util.ArrayList<ResolveCue>(2);
        if (beat == null || (!atkMaid && !hideMaid)) {
            return out;
        }
        AnimationVariant v = variant == null ? AnimationVariant.STANDARD : variant;
        boolean pull = hit && v.isTailPull();
        boolean whip = !hit && v.isTailWhip();
        switch (beat) {
            case START:
                if (slam && atkMaid) {
                    out.add(new ResolveCue(true, Pool.FOX_SLAM));
                }
                break;
            case IMPACT:
                if (hit) {
                    if (pull) {
                        break;
                    }
                    if (subTrig) {
                        if (hideMaid) {
                            out.add(new ResolveCue(false, Pool.ITEM_DECOY));
                        } else if (atkMaid && !slam) {
                            out.add(new ResolveCue(true, Pool.MISS));
                        }
                        break;
                    }
                    if (thornTrig) {
                        if (hideMaid) {
                            out.add(new ResolveCue(false, Pool.ITEM_THORN_HIT));
                        }
                        if (atkMaid && !slam) {
                            out.add(new ResolveCue(true, Pool.HIT_TAKEN));
                        }
                        break;
                    }
                    if (helmetBlocked) {
                        if (hideMaid) {
                            out.add(new ResolveCue(false, Pool.ITEM_SHIELD));
                        }
                        break;
                    }
                    if (atkMaid && !slam) {
                        out.add(new ResolveCue(true, heavy ? Pool.HIT_HEAVY : Pool.HIT_LANDED));
                    }
                    if (hideMaid) {
                        out.add(new ResolveCue(false, (heavy || isKo) ? Pool.HIT_TAKEN_HEAVY : Pool.HIT_TAKEN));
                    }
                } else {
                    if (trickedByBell && hideMaid) {
                        out.add(new ResolveCue(false, Pool.ITEM_BELL_TRICK));
                    } else if (atkMaid) {
                        out.add(new ResolveCue(true, Pool.MISS));
                    }
                }
                break;
            case WHIP_EMERGE:
                if (whip && !trickedByBell && hideMaid) {
                    out.add(new ResolveCue(false, Pool.FOX_WHIP_SMUG));
                }
                break;
            case WHIP_COIL:
                if (whip && hideMaid) {
                    out.add(new ResolveCue(false, Pool.FOX_WHIP_STRIKE));
                }
                break;
            case WHIP_CONTACT:
                if (whip && helmetBlocked && atkMaid) {
                    out.add(new ResolveCue(true, Pool.ITEM_SHIELD));
                }
                break;
            case COUNTER:
                if (!hit && !whip) {
                    if (!trickedByBell && hideMaid) {
                        out.add(new ResolveCue(false, v == AnimationVariant.DODGE_TAUNT
                                ? Pool.COUNTER_KICK : Pool.COUNTER_BONK));
                    }
                    if (helmetBlocked && atkMaid) {
                        out.add(new ResolveCue(true, Pool.ITEM_SHIELD));
                    }
                }
                break;
            case PULL_GRAB:
                if (pull && hideMaid) {
                    out.add(new ResolveCue(false, Pool.FOX_TUG));
                }
                break;
            case PULL_SPIN:
                if (pull && hideMaid) {
                    out.add(new ResolveCue(false, Pool.FOX_SPIN));
                }
                break;
            case FLIGHT_IMPACT:
                if (pull) {
                    if (hideMaid) {
                        out.add(new ResolveCue(false, wallImpact ? Pool.FOX_WALL : Pool.FOX_GROUND));
                    }
                    if (thornTrig && atkMaid) {
                        out.add(new ResolveCue(true, Pool.HIT_TAKEN));
                    }
                }
                break;
            default:
                break;
        }
        return out;
    }

    /**
     * Maps a Mole Roulette item type to its use-time voice pool, or {@code null} when the item
     * intentionally stays silent (Substitute Doll anti-leak; Safety Helmet speaks on successful block).
     */
    public static Pool useVoiceForItem(MoleItemType item) {
        if (item == null) {
            return null;
        }
        switch (item) {
            case MAGNIFYING_GLASS: return Pool.ITEM_MAGNIFIER;
            case DECOY_BELL: return Pool.ITEM_BELL_USE;
            case HOLE_BOARD: return Pool.ITEM_BOARD;
            case HEAVY_MALLET: return Pool.ITEM_HEAVY;
            case HEALING_CARROT: return Pool.ITEM_CARROT;
            case STEAL_GLOVE: return Pool.ITEM_STEAL;
            case TREMOR_DRUM: return Pool.ITEM_DRUM;
            case THORN_VEST: return Pool.ITEM_THORN_USE;
            default: return null;
        }
    }
}
