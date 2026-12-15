package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardRules;

final class CardFaces {
    static final String[] COLORS={"red","yellow","green","blue"};
    static final int[] TINT={0xe75d54,0xfccb52,0x59cb8f,0x5eacff};
    private static final String[] SUITS={"hearts","diamonds","spades","clubs"};
    private static final String[] RANKS="2 3 4 5 6 7 8 9 10 j q k a".split(" ");
    private static final String[] UNO="0 1 2 3 4 5 6 7 8 9 skip reverse plus_2".split(" ");

    static String path(CardRules.Game game,int card) {
        if (game==CardRules.Game.UNO) {
            if (card<0 || card>53) return "uno/back";
            if (card>=52) return card==52?"uno/wild":"uno/plus_4";
            return "uno/"+COLORS[card/13]+"_"+UNO[card%13];
        }
        if (card<0 || card>53) return "poker/back_blue";
        if (card>=52) return card==52?"poker/joker_black":"poker/joker_red";
        return "poker/"+SUITS[card/13]+"_"+RANKS[card%13];
    }
}
