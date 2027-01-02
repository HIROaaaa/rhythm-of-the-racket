package io.github.hiroaaaa.ballsports.folios.ai;

public enum AiDifficulty {
    EASY("Use straightforward plays and basic defense. Avoid elaborate combinations."),
    NORMAL("Protect allies, finish vulnerable enemies, use equipment and craft efficiently."),
    HARD("Coordinate lethal bursts, redirects, vibration management and top-deck control.");

    public final String instruction;
    AiDifficulty(String instruction) { this.instruction = instruction; }
}
