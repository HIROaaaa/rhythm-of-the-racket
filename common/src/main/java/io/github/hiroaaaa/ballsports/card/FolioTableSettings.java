package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Pre-match Spirit Folios settings stored on a card table and synced to clients.
 * Contains only rule and non-secret AI preferences (never API keys or URLs).
 */
public final class FolioTableSettings {
    public enum AiPace {
        RELAXED(1.35D),
        STANDARD(1.00D),
        BRISK(0.60D);

        public final double multiplier;

        AiPace(double multiplier) {
            this.multiplier = multiplier;
        }

        public int scaleTicks(int baseTicks) {
            return Math.max(1, (int) Math.round(baseTicks * multiplier));
        }

        public AiPace next() {
            AiPace[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    public static final int[] TIMEOUT_PRESETS = {15, 20, 30, 45, 60};
    public static final int DEFAULT_TIMEOUT_SEC = 30;
    public static final int[] DRAFT_CHOICES_PRESETS = {2, 3, 4};
    public static final int DEFAULT_DRAFT_CHOICES = 2;
    public static final int ENCODED_LENGTH = 11;

    public static final MatchConfig.Trait[] STANDARD_TRAITS = {
        MatchConfig.Trait.WARDEN,
        MatchConfig.Trait.SKELETON,
        MatchConfig.Trait.ZOMBIE,
        MatchConfig.Trait.CREEPER,
        MatchConfig.Trait.GOLEM,
        MatchConfig.Trait.ENDERMAN,
        MatchConfig.Trait.WITCH,
        MatchConfig.Trait.VILLAGER
    };

    private AiDifficulty aiDifficulty = AiDifficulty.NORMAL;
    private boolean llmEnabled = false;
    private int responseTimeoutSec = DEFAULT_TIMEOUT_SEC;
    private int draftChoices = DEFAULT_DRAFT_CHOICES;
    private AiPace aiPace = AiPace.STANDARD;
    /** Optional deterministic day/night/thunder weather rule switch (default OFF). */
    private boolean weatherRules = false;
    /** Optional deterministic XP enchantment rule switch (default OFF). */
    private boolean xpEnchantRules = false;
    /** Per-seat preferred creature ({@code Trait.NONE} = random distinct creature at match start). */
    private final MatchConfig.Trait[] seatTraits = {
        MatchConfig.Trait.NONE,
        MatchConfig.Trait.NONE,
        MatchConfig.Trait.NONE,
        MatchConfig.Trait.NONE
    };

    public AiDifficulty aiDifficulty() {
        return aiDifficulty;
    }

    public boolean llmEnabled() {
        return llmEnabled;
    }

    public int responseTimeoutSec() {
        return responseTimeoutSec;
    }

    public int responseTimeoutTicks() {
        return responseTimeoutSec * 20;
    }

    public int draftChoices() {
        return draftChoices;
    }

    public AiPace aiPace() {
        return aiPace;
    }

    public boolean weatherRules() {
        return weatherRules;
    }

    public boolean xpEnchantRules() {
        return xpEnchantRules;
    }

    public MatchConfig.Trait seatTrait(int seat) {
        if (seat < 0 || seat >= 4) return MatchConfig.Trait.NONE;
        return seatTraits[seat];
    }

    public void setAiDifficulty(AiDifficulty difficulty) {
        if (difficulty != null) this.aiDifficulty = difficulty;
    }

    public void setLlmEnabled(boolean enabled) {
        this.llmEnabled = enabled;
    }

    public void setResponseTimeoutSec(int sec) {
        this.responseTimeoutSec = clampTimeout(sec);
    }

    public void setDraftChoices(int choices) {
        this.draftChoices = clampDraftChoices(choices);
    }

    public void setAiPace(AiPace pace) {
        if (pace != null) this.aiPace = pace;
    }

    public void setWeatherRules(boolean enabled) {
        this.weatherRules = enabled;
    }

    public void setXpEnchantRules(boolean enabled) {
        this.xpEnchantRules = enabled;
    }

    public void setSeatTrait(int seat, MatchConfig.Trait trait) {
        if (seat >= 0 && seat < 4 && trait != null) {
            seatTraits[seat] = trait;
        }
    }

    public void cycleDifficulty() {
        AiDifficulty[] all = AiDifficulty.values();
        aiDifficulty = all[(aiDifficulty.ordinal() + 1) % all.length];
    }

    public void toggleLlm() {
        llmEnabled = !llmEnabled;
    }

    public void cycleTimeout() {
        int idx = 0;
        for (int i = 0; i < TIMEOUT_PRESETS.length; i++) {
            if (TIMEOUT_PRESETS[i] == responseTimeoutSec) {
                idx = i;
                break;
            }
        }
        responseTimeoutSec = TIMEOUT_PRESETS[(idx + 1) % TIMEOUT_PRESETS.length];
    }

    public void cycleDraftChoices() {
        int idx = 0;
        for (int i = 0; i < DRAFT_CHOICES_PRESETS.length; i++) {
            if (DRAFT_CHOICES_PRESETS[i] == draftChoices) {
                idx = i;
                break;
            }
        }
        draftChoices = DRAFT_CHOICES_PRESETS[(idx + 1) % DRAFT_CHOICES_PRESETS.length];
    }

    public void cycleAiPace() {
        aiPace = aiPace.next();
    }

    public void toggleWeather() {
        weatherRules = !weatherRules;
    }

    public void toggleXpEnchant() {
        xpEnchantRules = !xpEnchantRules;
    }

    public void cycleSeatTrait(int seat) {
        if (seat < 0 || seat >= 4) return;
        MatchConfig.Trait[] all = MatchConfig.Trait.values();
        seatTraits[seat] = all[(seatTraits[seat].ordinal() + 1) % all.length];
    }

    public void swapSeatTraits(int a, int b) {
        if (a < 0 || a >= 4 || b < 0 || b >= 4 || a == b) return;
        MatchConfig.Trait tmp = seatTraits[a];
        seatTraits[a] = seatTraits[b];
        seatTraits[b] = tmp;
    }

    /**
     * Resolves 4 concrete non-NONE creatures for match start, keeping any explicitly
     * pinned seat creatures and filling remaining seats with distinct random creatures.
     */
    public MatchConfig.Trait[] resolveTraits(Random rng) {
        MatchConfig.Trait[] out = new MatchConfig.Trait[4];
        List<MatchConfig.Trait> pool = new ArrayList<MatchConfig.Trait>(Arrays.asList(STANDARD_TRAITS));
        for (int i = 0; i < 4; i++) {
            if (seatTraits[i] != MatchConfig.Trait.NONE) {
                out[i] = seatTraits[i];
                pool.remove(seatTraits[i]);
            }
        }
        Collections.shuffle(pool, rng);
        int next = 0;
        for (int i = 0; i < 4; i++) {
            if (out[i] == null) {
                out[i] = pool.get(next++);
            }
        }
        return out;
    }

    public FolioTableSettings copy() {
        FolioTableSettings c = new FolioTableSettings();
        c.aiDifficulty = aiDifficulty;
        c.llmEnabled = llmEnabled;
        c.responseTimeoutSec = responseTimeoutSec;
        c.draftChoices = draftChoices;
        c.aiPace = aiPace;
        c.weatherRules = weatherRules;
        c.xpEnchantRules = xpEnchantRules;
        System.arraycopy(seatTraits, 0, c.seatTraits, 0, 4);
        return c;
    }

    public int[] encode() {
        return new int[] {
            aiDifficulty.ordinal(),
            llmEnabled ? 1 : 0,
            responseTimeoutSec,
            weatherRules ? 1 : 0,
            xpEnchantRules ? 1 : 0,
            seatTraits[0].ordinal(),
            seatTraits[1].ordinal(),
            seatTraits[2].ordinal(),
            seatTraits[3].ordinal(),
            draftChoices,
            aiPace.ordinal()
        };
    }

    public void restore(int[] data) {
        if (data == null || data.length < 5) return;
        AiDifficulty[] diffs = AiDifficulty.values();
        if (data[0] >= 0 && data[0] < diffs.length) {
            aiDifficulty = diffs[data[0]];
        }
        llmEnabled = data[1] != 0;
        responseTimeoutSec = clampTimeout(data[2]);
        weatherRules = data[3] != 0;
        xpEnchantRules = data[4] != 0;
        MatchConfig.Trait[] traits = MatchConfig.Trait.values();
        for (int i = 0; i < 4; i++) {
            int idx = 5 + i;
            if (idx < data.length && data[idx] >= 0 && data[idx] < traits.length) {
                seatTraits[i] = traits[data[idx]];
            } else {
                seatTraits[i] = MatchConfig.Trait.NONE;
            }
        }
        draftChoices = data.length >= 10 ? clampDraftChoices(data[9]) : DEFAULT_DRAFT_CHOICES;
        AiPace[] paces = AiPace.values();
        aiPace = (data.length >= 11 && data[10] >= 0 && data[10] < paces.length)
                ? paces[data[10]] : AiPace.STANDARD;
    }

    private static int clampTimeout(int sec) {
        if (sec < 10) return 10;
        if (sec > 120) return 120;
        return sec;
    }

    private static int clampDraftChoices(int choices) {
        if (choices < 2) return 2;
        if (choices > 4) return 4;
        return choices;
    }
}
