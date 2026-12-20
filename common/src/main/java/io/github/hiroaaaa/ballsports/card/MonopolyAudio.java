package io.github.hiroaaaa.ballsports.card;

/**
 * Pure layered sound sequence catalog for Monopoly tabletop events.
 * Every step uses a soft, restrained volume (<= 0.65F) and valid Minecraft pitch [0.5F, 2.0F].
 */
public final class MonopolyAudio {
    public static final int BIG_RENT_THRESHOLD = 100;

    public static final class Step {
        public final int delay;
        public final BoardCue.Tone tone;
        public final float volume;
        public final float pitch;

        public Step(int delay, BoardCue.Tone tone, float volume, float pitch) {
            this.delay = delay;
            this.tone = tone;
            this.volume = volume;
            this.pitch = pitch;
        }
    }

    public enum Event {
        DICE_ROLL(
                new Step(0, BoardCue.Tone.CLICK, 0.40F, 1.55F),
                new Step(3, BoardCue.Tone.CLICK, 0.36F, 1.72F),
                new Step(6, BoardCue.Tone.WHOOSH, 0.38F, 1.25F),
                new Step(13, BoardCue.Tone.WOOD, 0.44F, 1.18F),
                new Step(19, BoardCue.Tone.WOOD, 0.38F, 1.48F)
        ),
        DICE_DOUBLES(
                new Step(0, BoardCue.Tone.BELL, 0.56F, 1.50F),
                new Step(2, BoardCue.Tone.CHIME, 0.58F, 1.88F)
        ),
        SALARY(
                new Step(0, BoardCue.Tone.COIN, 0.50F, 1.20F),
                new Step(2, BoardCue.Tone.COIN, 0.54F, 1.48F),
                new Step(4, BoardCue.Tone.COIN, 0.58F, 1.78F),
                new Step(5, BoardCue.Tone.CHIME, 0.48F, 1.88F)
        ),
        CLAIM(
                new Step(0, BoardCue.Tone.WOOD, 0.48F, 1.10F),
                new Step(2, BoardCue.Tone.COIN, 0.50F, 1.55F)
        ),
        MONOPOLY(
                new Step(0, BoardCue.Tone.HARP, 0.52F, 1.19F),
                new Step(2, BoardCue.Tone.CHIME, 0.56F, 1.50F),
                new Step(4, BoardCue.Tone.BELL, 0.62F, 1.88F)
        ),
        BUILD_HOUSE(
                new Step(0, BoardCue.Tone.WOOD, 0.48F, 1.35F),
                new Step(2, BoardCue.Tone.CLANG, 0.28F, 1.82F)
        ),
        BUILD_HOTEL(
                new Step(0, BoardCue.Tone.BASS, 0.56F, 0.68F),
                new Step(3, BoardCue.Tone.CLANG, 0.34F, 1.35F),
                new Step(5, BoardCue.Tone.CHIME, 0.62F, 1.50F),
                new Step(7, BoardCue.Tone.BELL, 0.64F, 1.88F)
        ),
        SELL_HOUSE(
                new Step(0, BoardCue.Tone.WOOD, 0.38F, 0.92F),
                new Step(2, BoardCue.Tone.COIN, 0.46F, 1.32F)
        ),
        RENT_SMALL(
                new Step(0, BoardCue.Tone.COIN, 0.44F, 1.45F)
        ),
        RENT_BIG(
                new Step(0, BoardCue.Tone.COIN, 0.56F, 1.72F),
                new Step(2, BoardCue.Tone.COIN, 0.54F, 1.40F),
                new Step(4, BoardCue.Tone.COIN, 0.52F, 1.12F),
                new Step(5, BoardCue.Tone.BASS, 0.52F, 0.65F)
        ),
        DRAW_CARD(
                new Step(0, BoardCue.Tone.PAPER, 0.42F, 1.25F),
                new Step(3, BoardCue.Tone.PAPER, 0.36F, 1.55F)
        ),
        CARD_GOOD(
                new Step(0, BoardCue.Tone.CHIME, 0.54F, 1.45F),
                new Step(2, BoardCue.Tone.PLINK, 0.56F, 1.82F)
        ),
        CARD_BAD(
                new Step(0, BoardCue.Tone.BASS, 0.50F, 0.72F),
                new Step(3, BoardCue.Tone.HORN, 0.46F, 0.60F)
        ),
        LOAN(
                new Step(0, BoardCue.Tone.DOOR, 0.42F, 1.45F),
                new Step(2, BoardCue.Tone.CLICK, 0.38F, 0.85F)
        ),
        REDEEM(
                new Step(0, BoardCue.Tone.CLICK, 0.40F, 1.65F),
                new Step(2, BoardCue.Tone.CHIME, 0.52F, 1.55F)
        ),
        JAIL(
                new Step(0, BoardCue.Tone.DOOR, 0.62F, 0.78F),
                new Step(3, BoardCue.Tone.CLANG, 0.36F, 0.72F)
        ),
        UNJAIL(
                new Step(0, BoardCue.Tone.CLICK, 0.42F, 1.55F),
                new Step(2, BoardCue.Tone.PLINK, 0.48F, 1.62F)
        ),
        BANKRUPT(
                new Step(0, BoardCue.Tone.BASS, 0.58F, 1.05F),
                new Step(4, BoardCue.Tone.BASS, 0.56F, 0.80F),
                new Step(8, BoardCue.Tone.BASS, 0.54F, 0.56F)
        ),
        CHAMPION(
                new Step(0, BoardCue.Tone.HARP, 0.58F, 1.00F),
                new Step(3, BoardCue.Tone.CHIME, 0.60F, 1.26F),
                new Step(4, BoardCue.Tone.FIRE, 0.36F, 1.45F),
                new Step(6, BoardCue.Tone.BELL, 0.62F, 1.50F),
                new Step(9, BoardCue.Tone.CHIME, 0.64F, 2.00F),
                new Step(10, BoardCue.Tone.FIRE, 0.36F, 1.70F)
        );

        public final Step[] steps;

        Event(Step... steps) {
            this.steps = steps;
        }
    }

    private MonopolyAudio() {}

    public static Event rentEvent(int amountAbs) {
        return amountAbs >= BIG_RENT_THRESHOLD ? Event.RENT_BIG : Event.RENT_SMALL;
    }

    public static boolean isPositiveCard(int cardId) {
        // Cards 0/6 are cash gains (charged as negative), 2/8 are jail pass, 3/9 advance to GO.
        return cardId == 0 || cardId == 6 || cardId == 2 || cardId == 8 || cardId == 3 || cardId == 9;
    }

    public static Event cardRevealEvent(int cardId) {
        return isPositiveCard(cardId) ? Event.CARD_GOOD : Event.CARD_BAD;
    }

    public static float stepPitch(int stepIndex) {
        return Math.min(1.85F, 0.96F + Math.max(0, stepIndex) * 0.055F);
    }

    public static float stepVolume() {
        return 0.36F;
    }
}
