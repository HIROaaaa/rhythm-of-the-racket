package io.github.hiroaaaa.ballsports.card;

public enum BoardCue {
    JUMP(Tone.WOOD,.34f,1.6f),
    ROLL(Tone.XYLO,.22f,1f),
    LAND(Tone.CHIME,.45f,1.7f),
    STEP(Tone.HARP,.25f,1.54f),
    FORK(Tone.CLICK,.32f,1.7f),
    CHOOSE(Tone.PLINK,.32f,1.3f),
    BLUE(Tone.COIN,.31f,1.2f,1.65f),
    RED(Tone.BASS,.42f,.95f,.65f),
    LUCK(Tone.RING,.27f,1.7f),
    OPEN(Tone.WOOD,.31f,1.18f),
    SALE(Tone.COIN,.32f,1.7f),
    CHAOS(Tone.BASS,.39f,.65f,1.1f,.55f),
    DUEL(Tone.HORN,.42f,1.25f,1.65f),
    DOUBLE(Tone.XYLO,.36f,.9f,1.8f),
    PRECISE(Tone.CLICK,.31f,1.9f),
    FLUTE(Tone.HARP,.36f,1.8f,1.45f,1.6f),
    GATE(Tone.WHOOSH,.36f,.7f),
    SHIELD(Tone.CHIME,.31f,.9f,1.4f),
    BLOCK(Tone.SHIELD,.31f,1.45f),
    STAR(Tone.CHIME,.45f,1f,1.26f,1.5f,2f),
    BURST(Tone.FIRE,.19f,1.6f),
    RELOCATE(Tone.WHOOSH,.27f,1.86f),
    SPRINT(Tone.BELL,.33f,1.2f,1.6f),
    BONUS(Tone.PLINK,.37f,1.25f,1.5f),
    CHAMPION(Tone.HARP,.52f,1f,1.26f,1.5f,2f),
    THREE(Tone.XYLO,.38f,.8f),
    TWO(Tone.XYLO,.38f,1f),
    ONE(Tone.XYLO,.38f,1.25f),
    GO(Tone.BELL,.43f,1.65f),
    TICK(Tone.HAT,.31f,.8f),
    WHISTLE(Tone.PLINK,.46f,2f,1.65f),
    PAYOUT(Tone.COIN,.28f,1.1f,1.4f,1.7f),
    COIN(Tone.COIN,.27f,1.38f),
    BIG(Tone.COIN,.36f,1.9f),
    WARNING(Tone.BASS,.32f,1.45f),
    IMPACT(Tone.WOOD,.43f,.55f),
    ICE(Tone.GLASS,.29f,1.25f),
    FALL(Tone.WHOOSH,.32f,.6f),
    HURDLE(Tone.HARP,.22f,1.55f),
    STUMBLE(Tone.WOOD,.34f,.87f),
    FINISH(Tone.BELL,.34f,1.8f),
    BRUSH(Tone.HAT,.16f,1.4f),
    PAINT(Tone.WOOD,.36f,1.9f),
    KICK(Tone.BASS,.29f,1.64f),
    GOAL(Tone.CHIME,.43f,1.2f,1.5f,1.8f),
    CHARGE(Tone.BASS,.31f,1.2f),
    FIRE(Tone.BLOW,.32f,.83f),
    HIT(Tone.SNAP,.33f,1.33f),
    DASH(Tone.WHOOSH,.23f,1.76f),
    DICE(Tone.CLICK,.37f,1.42f),
    CLAIM(Tone.WOOD,.34f,1.52f),
    RENT(Tone.COIN,.31f,1.1f,1.28f,1.5f),
    BUILD(Tone.CLANG,.18f,1.85f),
    HOTEL(Tone.CLANG,.21f,1.4f,1.8f),
    LOAN(Tone.PAPER,.34f,.78f),
    JAIL(Tone.DOOR,.32f,1.3f),
    DRAW(Tone.PAPER,.32f,1.5f),
    OUT(Tone.BASS,.39f,1f,.75f,.55f),
    TAKEOFF(Tone.WHOOSH,.31f,1.14f),
    HOP(Tone.XYLO,.28f,1.63f),
    FLY(Tone.WHOOSH,.37f,1.65f),
    CRASH(Tone.SNAP,.38f,1.45f),
    HOME(Tone.CHIME,.41f,1.3f,1.6f);

    enum Tone { HARP,BELL,BASS,CHIME,HAT,PLINK,XYLO,WOOD,COIN,WHOOSH,FIRE,GLASS,CLANG,DOOR,PAPER,SNAP,CLICK,RING,SHIELD,BLOW,HORN }
    final Tone tone;
    final float volume;
    final float[] pitches;
    BoardCue(Tone tone,float volume,float... pitches) {
        this.tone=tone;
        this.volume=volume;
        this.pitches=pitches;
    }
}
