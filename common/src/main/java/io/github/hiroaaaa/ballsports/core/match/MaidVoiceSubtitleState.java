package io.github.hiroaaaa.ballsports.core.match;

/**
 * Timed fade-in / hold / fade-out state machine for the unified in-game maid voice subtitle bar.
 * Duration: 6 + 58 + 10 = 74 ticks (~3.7 seconds), with immediate replacement on new voice lines.
 */
public final class MaidVoiceSubtitleState {
    public static final int FADE_IN_TICKS = 6;
    public static final int HOLD_TICKS = 58;
    public static final int FADE_OUT_TICKS = 10;
    public static final int TOTAL_TICKS = FADE_IN_TICKS + HOLD_TICKS + FADE_OUT_TICKS;

    private int seq;
    private String speaker = "";
    private int speakerEntityId = -1;
    private String translationKey = "";
    private long startTick = -1000L;

    public boolean push(int nextSeq, String speakerName, String lineKey, long nowTick) {
        return push(nextSeq, speakerName, -1, lineKey, nowTick);
    }

    public boolean push(int nextSeq, String speakerName, int entityId, String lineKey, long nowTick) {
        if (lineKey == null || lineKey.isEmpty() || nextSeq <= seq) {
            return false;
        }
        seq = nextSeq;
        speaker = speakerName == null ? "" : speakerName;
        speakerEntityId = entityId;
        translationKey = lineKey;
        startTick = nowTick;
        return true;
    }

    public void clear() {
        speaker = "";
        speakerEntityId = -1;
        translationKey = "";
        startTick = -1000L;
    }

    public boolean active(long nowTick) {
        return !translationKey.isEmpty() && nowTick >= startTick && nowTick - startTick < TOTAL_TICKS;
    }

    public float alpha(long nowTick, float partial) {
        if (translationKey.isEmpty()) {
            return 0f;
        }
        float clamped = Math.max(0f, Math.min(1f, partial));
        float elapsed = (nowTick - startTick) + clamped;
        if (elapsed < 0f || elapsed >= TOTAL_TICKS) {
            return 0f;
        }
        if (elapsed < FADE_IN_TICKS) {
            return elapsed / (float) FADE_IN_TICKS;
        }
        if (elapsed < FADE_IN_TICKS + HOLD_TICKS) {
            return 1f;
        }
        return Math.max(0f, (TOTAL_TICKS - elapsed) / (float) FADE_OUT_TICKS);
    }

    public int seq() {
        return seq;
    }

    public String speaker() {
        return speaker;
    }

    public int speakerEntityId() {
        return speakerEntityId;
    }

    public String translationKey() {
        return translationKey;
    }
}
