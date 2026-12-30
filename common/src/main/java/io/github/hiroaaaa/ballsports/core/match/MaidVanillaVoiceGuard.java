package io.github.hiroaaaa.ballsports.core.match;

/**
 * Pure Java 8 policy governing suppression of vanilla Touhou Little Maid (TLM) ambient/idle/chat
 * voices while a maid is actively participating in any BallSports match or table game.
 * Only vanilla {@code touhou_little_maid} voices are muted during active matches; BallSports's own
 * {@code ballsports} match voices remain active (governed by {@link MaidVoiceFrequency}).
 */
public final class MaidVanillaVoiceGuard {
    public static final String TLM_NAMESPACE = "touhou_little_maid";

    private MaidVanillaVoiceGuard() {
    }

    public static boolean isVanillaTlmNamespace(String namespace) {
        return TLM_NAMESPACE.equals(namespace);
    }

    /**
     * Server-side {@code MaidPlaySoundEvent} guard: cancels vanilla TLM voice triggers whenever the maid
     * is in an active mod match, while letting BallSports's own internal voice checks pass through.
     */
    public static boolean shouldSuppressServerVoiceEvent(boolean inActiveModMatch,
                                                         boolean dispatchingBallSportsVoice) {
        return inActiveModMatch && !dispatchingBallSportsVoice;
    }

    /**
     * Sound-ID guard shared by server {@code PlayLevelSoundEvent} and client {@code PlaySoundEvent}:
     * suppresses any {@code touhou_little_maid:*} audio during active matches (except explicit mod-driven
     * special effects like Mole Roulette bonk cries), while always permitting {@code ballsports:*} voices.
     */
    public static boolean shouldSuppressSoundId(String soundNamespace,
                                                boolean inActiveModMatch,
                                                boolean isExplicitModSpecialEffect) {
        if (!inActiveModMatch || isExplicitModSpecialEffect) {
            return false;
        }
        return isVanillaTlmNamespace(soundNamespace);
    }
}
