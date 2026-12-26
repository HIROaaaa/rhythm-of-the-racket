package io.github.hiroaaaa.ballsports.core.match;

import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unified maid voice frequency policy (pure Java 8 core + server per-player preference registry).
 *
 * <p>Provides five intuitive levels (0% / 25% / 50% / 75% / 100%, default 50%) that govern
 * maid voice audio, subtitles, and TLM overhead bubbles together in lockstep per player:</p>
 * <ul>
 *   <li>0%: completely mutes maid voice audio, subtitles, and bubbles for that player;</li>
 *   <li>25% / 50% / 75%: scales both trigger probability and cooldown spacing (relaxing cooldowns
 *       for routine low/medium-priority lines while keeping milestone events high-priority);</li>
 *   <li>100%: delivers every eligible event at its base cooldown.</li>
 * </ul>
 */
public final class MaidVoiceFrequency {

    public static final int LEVEL_OFF = 0;
    public static final int LEVEL_VERY_LOW = 25;
    public static final int LEVEL_MODERATE = 50;
    public static final int LEVEL_HIGH = 75;
    public static final int LEVEL_ALL = 100;

    public static final int DEFAULT_PERCENT = LEVEL_MODERATE;

    public static final int PRIORITY_LOW = 1;
    public static final int PRIORITY_MEDIUM = 2;
    public static final int PRIORITY_HIGH = 3;

    public static final int[] LEVELS = new int[] {
            LEVEL_OFF, LEVEL_VERY_LOW, LEVEL_MODERATE, LEVEL_HIGH, LEVEL_ALL
    };

    private static final int MAX_COOLDOWN_ENTRIES = 512;

    /** Server-side synced preference per player UUID (defaults to DEFAULT_PERCENT when absent). */
    private static final Map<UUID, Integer> PLAYER_PREFS = new ConcurrentHashMap<UUID, Integer>();
    /** Per-(player, maid) last delivered tick for cooldown relaxation across games. */
    private static final Map<String, Long> LAST_DELIVERED = new ConcurrentHashMap<String, Long>();

    private MaidVoiceFrequency() {
    }

    /** Snaps any raw persisted/network integer cleanly to one of the five canonical tiers. */
    public static int normalize(int rawPercent) {
        if (rawPercent <= 0) {
            return LEVEL_OFF;
        }
        if (rawPercent < 38) {
            return LEVEL_VERY_LOW;
        }
        if (rawPercent < 63) {
            return LEVEL_MODERATE;
        }
        if (rawPercent < 88) {
            return LEVEL_HIGH;
        }
        return LEVEL_ALL;
    }

    /** Cycles through 0 -> 25 -> 50 -> 75 -> 100 -> 0. */
    public static int next(int currentPercent) {
        int norm = normalize(currentPercent);
        for (int i = 0; i < LEVELS.length; i++) {
            if (LEVELS[i] == norm) {
                return LEVELS[(i + 1) % LEVELS.length];
            }
        }
        return DEFAULT_PERCENT;
    }

    public static String translationKey(int percent) {
        switch (normalize(percent)) {
            case LEVEL_OFF:
                return "gui.ballsports.settings.maid_voice_frequency.off";
            case LEVEL_VERY_LOW:
                return "gui.ballsports.settings.maid_voice_frequency.very_low";
            case LEVEL_HIGH:
                return "gui.ballsports.settings.maid_voice_frequency.high";
            case LEVEL_ALL:
                return "gui.ballsports.settings.maid_voice_frequency.all";
            case LEVEL_MODERATE:
            default:
                return "gui.ballsports.settings.maid_voice_frequency.moderate";
        }
    }

    /**
     * Effective pass-through probability in [0.0, 1.0] for a given frequency tier and event priority.
     * Milestone events (goals, wins, finishers, checkmates, hu) retain noticeably higher priority
     * at non-zero tiers while routine events (passes, receives, defends, card plays) are throttled cleanly.
     */
    public static double effectiveProbability(int frequencyPercent, int priority) {
        int tier = normalize(frequencyPercent);
        if (tier == LEVEL_OFF) {
            return 0.0;
        }
        if (tier == LEVEL_ALL) {
            return 1.0;
        }
        boolean high = priority >= PRIORITY_HIGH;
        boolean med = priority == PRIORITY_MEDIUM;
        if (tier == LEVEL_VERY_LOW) {
            return high ? 0.65 : (med ? 0.28 : 0.14);
        }
        if (tier == LEVEL_MODERATE) {
            return high ? 0.90 : (med ? 0.55 : 0.32);
        }
        // LEVEL_HIGH (75%)
        return high ? 0.96 : (med ? 0.80 : 0.65);
    }

    /**
     * Effective minimum spacing (ticks) for a given frequency tier and priority.
     * Lower frequency tiers stretch cooldowns for frequent low/medium events so maids feel calm and natural.
     */
    public static int effectiveCooldownTicks(int frequencyPercent, int priority, int baseCooldownTicks) {
        int base = Math.max(0, baseCooldownTicks);
        int tier = normalize(frequencyPercent);
        if (tier == LEVEL_OFF) {
            return Integer.MAX_VALUE;
        }
        if (tier == LEVEL_ALL || base == 0) {
            return base;
        }
        boolean high = priority >= PRIORITY_HIGH;
        boolean med = priority == PRIORITY_MEDIUM;
        double mult;
        if (tier == LEVEL_VERY_LOW) {
            mult = high ? 1.15 : (med ? 1.80 : 2.80);
        } else if (tier == LEVEL_MODERATE) {
            mult = high ? 1.00 : (med ? 1.35 : 1.85);
        } else {
            // LEVEL_HIGH (75%)
            mult = high ? 1.00 : (med ? 1.15 : 1.35);
        }
        return (int) Math.round(base * mult);
    }

    /** Pure deterministic evaluation used by both server dispatch and unit tests. */
    public static boolean shouldDeliver(int frequencyPercent, int priority,
                                        long elapsedTicks, int baseCooldownTicks, double roll01) {
        int tier = normalize(frequencyPercent);
        if (tier == LEVEL_OFF) {
            return false;
        }
        int cd = effectiveCooldownTicks(tier, priority, baseCooldownTicks);
        if (elapsedTicks >= 0L && elapsedTicks < cd) {
            return false;
        }
        double prob = effectiveProbability(tier, priority);
        return prob >= 1.0 || roll01 < prob;
    }

    public static void setPlayerFrequency(UUID playerUuid, int percent) {
        if (playerUuid == null) {
            return;
        }
        PLAYER_PREFS.put(playerUuid, Integer.valueOf(normalize(percent)));
    }

    public static int getPlayerFrequency(UUID playerUuid) {
        if (playerUuid == null) {
            return DEFAULT_PERCENT;
        }
        Integer stored = PLAYER_PREFS.get(playerUuid);
        return stored != null ? stored.intValue() : DEFAULT_PERCENT;
    }

    public static void onPlayerDisconnect(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        PLAYER_PREFS.remove(playerUuid);
        String prefix = playerUuid.toString() + ":";
        Iterator<String> it = LAST_DELIVERED.keySet().iterator();
        while (it.hasNext()) {
            if (it.next().startsWith(prefix)) {
                it.remove();
            }
        }
    }

    public static void clearServerState() {
        PLAYER_PREFS.clear();
        LAST_DELIVERED.clear();
    }

    /**
     * Evaluates once per recipient player whether a maid voice event (audio + subtitle + bubble)
     * should be delivered to that player, recording their per-maid cooldown on acceptance.
     */
    public static boolean acceptForPlayer(UUID playerUuid, int maidEntityId, int priority,
                                          long nowTick, int baseCooldownTicks, double roll01) {
        if (playerUuid == null) {
            return false;
        }
        int freq = getPlayerFrequency(playerUuid);
        if (freq <= LEVEL_OFF) {
            return false;
        }
        String key = playerUuid.toString() + ":" + maidEntityId;
        Long prev = LAST_DELIVERED.get(key);
        long elapsed = prev == null ? Long.MAX_VALUE : (nowTick - prev.longValue());
        if (elapsed < 0L) {
            elapsed = Long.MAX_VALUE;
        }
        if (!shouldDeliver(freq, priority, elapsed, baseCooldownTicks, roll01)) {
            return false;
        }
        if (LAST_DELIVERED.size() > MAX_COOLDOWN_ENTRIES) {
            pruneCooldowns(nowTick);
        }
        LAST_DELIVERED.put(key, Long.valueOf(nowTick));
        return true;
    }

    /**
     * Computes the exact set of nearby/participant players who should receive this voice event
     * (audio, subtitle, and bubble in strict lockstep).
     */
    public static Set<UUID> selectRecipients(ServerWorld world, Entity maid,
                                             Collection<UUID> participants, double radius,
                                             int priority, int baseCooldownTicks) {
        if (world == null || maid == null) {
            return Collections.emptySet();
        }
        Set<UUID> participantSet = MaidVoiceSubtitleRouter.toParticipantSet(participants);
        double radiusSq = radius > 0.0 ? radius * radius : -1.0;
        long now = world.getTime();
        int maidId = maid.getId();
        Set<UUID> accepted = new HashSet<UUID>();
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p == null || p.isDisconnected()) {
                continue;
            }
            boolean isPart = participantSet.contains(p.getUuid());
            boolean inRange = radiusSq > 0.0 && p.squaredDistanceTo(maid) <= radiusSq;
            if (!isPart && !inRange) {
                continue;
            }
            if (acceptForPlayer(p.getUuid(), maidId, priority, now, baseCooldownTicks, world.random.nextDouble())) {
                accepted.add(p.getUuid());
            }
        }
        return accepted;
    }

    private static void pruneCooldowns(long nowTick) {
        Iterator<Map.Entry<String, Long>> it = LAST_DELIVERED.entrySet().iterator();
        while (it.hasNext()) {
            long ts = it.next().getValue().longValue();
            if (nowTick < ts || nowTick - ts > 2400L) {
                it.remove();
            }
        }
    }
}
