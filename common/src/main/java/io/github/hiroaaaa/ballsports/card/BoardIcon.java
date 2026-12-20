package io.github.hiroaaaa.ballsports.card;

public enum BoardIcon {
    DOUBLE_DIE,
    PRECISION,
    FLUTE,
    SCROLL,
    SHIELD,
    STAR,
    COIN,
    CHAMPION,
    GAMEPAD,
    HAT,
    CAR,
    SAIL,
    CROWN,
    HOUSE,
    HOTEL,
    LOCK,
    JAIL,
    PASS,
    STATION,
    POWER,
    CHANCE,
    FATE,
    BANKRUPT,
    RED,
    BLUE,
    GREEN,
    YELLOW,
    FINISH,
    FLAME,
    AI,
    HOURGLASS;

    public String path() { return "textures/board/"+name().toLowerCase(java.util.Locale.ROOT)+".png"; }
    public static BoardIcon item(int id) { return values()[id-1]; }
    public static BoardIcon token(int seat) { return values()[HAT.ordinal()+seat]; }
    public static BoardIcon plane(int color) { return new BoardIcon[]{RED,YELLOW,BLUE,GREEN}[color]; }
    public static BoardIcon estate(int tile) {
        switch (Monopoly.GROUP[tile]) {
            case 8: return STATION;
            case 9: return POWER;
            case -2: return CHANCE;
            case -3: return FATE;
            case -4: return COIN;
            default: return tile==8 || tile==24?JAIL:HOUSE;
        }
    }
}
