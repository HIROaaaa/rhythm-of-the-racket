package io.github.hiroaaaa.ballsports.moleroulette.core;

import java.util.Random;

/**
 * Pure emotion states mapped onto TLM 1.5.4 native chat bubbles (kaomoji) by {@code compat-maid}.
 * Keeping this enum in {@code common/core/} ensures unit tests run cleanly without TLM on classpath.
 */
public enum MoleMaidEmotion {
    MATCH_START(60, 1, new String[]{
            "( •̀ ω •́ )✧", "(ง •_•)ง", "(๑•̀ㅂ•́)و✧"
    }),
    HIT_TAKEN(80, 3, new String[]{
            "(╥﹏╥)", "(>_<)", "(つ﹏<)･ﾟ｡", "(｡>﹏<｡)"
    }),
    TAIL_PULLED(MoleAnimationTimeline.PULL_END, 4, new String[]{
            "(つ﹏<)･ﾟ｡", "(｡>﹏<｡)", "(ノдヽ)", "(╥﹏╥)"
    }),
    MISS_FLUSTERED(75, 2, new String[]{
            "(☉_☉)", "(•́ _ •̀)", "( ≧Д≦)", "(눈_눈)"
    }),
    COUNTER_SMUG(85, 3, new String[]{
            "(￣▽￣)ノ", "(๑•̀ㅁ•́๑)✧", "(๑˃̵ᴗ˂̵)ﻭ✧"
    }),
    TAIL_WHIP_FIERCE(90, 4, new String[]{
            "(๑˃̵ᴗ˂̵)ﻭ✧", "( •̀ ω •́ )✧", "(≧∇≦)/"
    }),
    HIT_LANDED(75, 2, new String[]{
            "(๑>◡<๑)", "(≧▽≦)", "(⁎⁍̴̛ᴗ⁍̴̛⁎)"
    }),
    TRICKED_PLAYER(85, 3, new String[]{
            "(๑¯∀¯๑)", "(｡•̀ᴗ-)✧", "(･ω<)☆"
    }),
    VICTORY(115, 5, new String[]{
            "٩(｡•́‿•̀｡)۶", "(☆ω☆)", "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧"
    }),
    DEFEAT(MoleAnimationTimeline.FINALE, 5, new String[]{
            "(╥﹏╥)", "T_T", "(ノдヽ)"
    });

    public final int durationTicks;
    public final int priority;
    private final String[] kaomoji;

    MoleMaidEmotion(int durationTicks, int priority, String[] kaomoji) {
        this.durationTicks = durationTicks;
        this.priority = priority;
        this.kaomoji = kaomoji;
    }

    public boolean visibleWhileHidden() {
        return this == HIT_TAKEN || this == TAIL_PULLED || this == DEFEAT;
    }

    public String pickKaomoji(Random rng) {
        if (rng == null || kaomoji.length == 1) {
            return kaomoji[0];
        }
        return kaomoji[rng.nextInt(kaomoji.length)];
    }

    public String[] kaomojiPool() {
        return kaomoji.clone();
    }

    /**
     * Resolves the maid's emotion at the impact beat of a round (or match end).
     */
    public static MoleMaidEmotion forResolve(boolean hit, AnimationVariant variant,
                                             boolean maidIsAttacker, boolean substituteTriggered,
                                             boolean trickedByBell, boolean matchEnd, boolean maidWon) {
        if (matchEnd) {
            return maidWon ? VICTORY : DEFEAT;
        }
        AnimationVariant v = variant == null ? AnimationVariant.STANDARD : variant;
        if (hit) {
            if (maidIsAttacker) {
                return substituteTriggered ? MISS_FLUSTERED : HIT_LANDED;
            }
            if (substituteTriggered) {
                return TRICKED_PLAYER;
            }
            return v.isWineFoxSpecial() ? TAIL_PULLED : HIT_TAKEN;
        }
        if (maidIsAttacker) {
            return MISS_FLUSTERED;
        }
        if (v.isWineFoxSpecial()) {
            return TAIL_WHIP_FIERCE;
        }
        return trickedByBell ? TRICKED_PLAYER : COUNTER_SMUG;
    }
}
