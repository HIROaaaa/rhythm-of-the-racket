package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.card.CardRound.Action;
import io.github.hiroaaaa.ballsports.card.CardRound.Phase;
import java.util.List;

/**
 * Pure-logic mapper from card game transitions across all 6 modes to the 40 CardVoice events,
 * enforcing single-event priority selection and maid-only speaker resolution.
 */
public final class CardVoiceRouter {
    private CardVoiceRouter() {
    }

    public static final class Event {
        public final int seat;
        public final CardVoice voice;

        public Event(int seat, CardVoice voice) {
            this.seat = seat;
            this.voice = voice;
        }
    }

    public static final class Context {
        final Phase beforePhase;
        final int beforeActorFlags;

        private Context(Phase beforePhase, int beforeActorFlags) {
            this.beforePhase = beforePhase;
            this.beforeActorFlags = beforeActorFlags;
        }

        public static Context capture(CardRound round, int actorSeat) {
            if (round == null) {
                return new Context(null, 0);
            }
            int flags = actorSeat >= 0 && actorSeat < round.flags.length ? round.flags[actorSeat] : 0;
            return new Context(round.phase, flags);
        }
    }

    private static final class Candidate {
        final int seat;
        final CardVoice voice;
        final int rank;

        Candidate(int seat, CardVoice voice, int rank) {
            this.seat = seat;
            this.voice = voice;
            this.rank = rank;
        }
    }

    public static Event onStart(CardRound round, boolean[] maidSeats) {
        if (round == null || maidSeats == null) {
            return null;
        }
        int preferred = round instanceof DealerRound ? 0 : round.button;
        int speaker = pickMaid(maidSeats, preferred);
        return speaker >= 0 ? new Event(speaker, CardVoice.CARD_START) : null;
    }

    public static Event onStep(CardRound round, Context before, boolean[] maidSeats) {
        if (round == null || maidSeats == null) {
            return null;
        }
        Candidate best = null;
        CardRound.View view = round.view(-1);
        int lastSeat = view.lastSeat;
        Action lastAction = view.lastAction;

        // 1. Action-level candidate when a maid performed the move.
        if (lastAction != null && isMaid(maidSeats, lastSeat)) {
            best = pickBetter(best, actionCandidate(round, before, lastSeat, lastAction));
        }

        // 2. Blackjack natural 21 check right after dealing from WAGER phase (even if a human bet last).
        if (round instanceof DealerRound && ((DealerRound) round).blackjack
                && before != null && before.beforePhase == Phase.WAGER && round.phase != Phase.WAGER) {
            for (int i = 0; i < round.n; i++) {
                if (isMaid(maidSeats, i) && DealerRound.natural(round.hands.get(i))) {
                    best = pickBetter(best, new Candidate(i, CardVoice.BJ_BLACKJACK, 92));
                    break;
                }
            }
        }

        // 3. Round-finished special / settlement candidates.
        if (round.done()) {
            best = pickBetter(best, settlementCandidate(round, maidSeats, lastSeat));
        }

        return best == null ? null : new Event(best.seat, best.voice);
    }

    private static Candidate actionCandidate(CardRound round, Context before, int seat, Action action) {
        Phase beforePhase = before == null ? null : before.beforePhase;
        int beforeFlags = before == null ? 0 : before.beforeActorFlags;

        if (round instanceof LandlordRound) {
            if (action == Action.BID) {
                return new Candidate(seat, CardVoice.DDZ_BID, 50);
            }
            if (action == Action.PASS) {
                return new Candidate(seat,
                        beforePhase == Phase.AUCTION ? CardVoice.DDZ_PASS_BID : CardVoice.CARD_PASS,
                        20);
            }
            if (action == Action.PLAY) {
                LandlordPlay play = LandlordPlay.read(round.board);
                Candidate pattern = null;
                if (play != null) {
                    switch (play.kind) {
                        case ROCKET:
                            pattern = new Candidate(seat, CardVoice.DDZ_ROCKET, 95);
                            break;
                        case BOMB:
                            pattern = new Candidate(seat, CardVoice.DDZ_BOMB, 90);
                            break;
                        case PLANE:
                        case SINGLES:
                        case DOUBLES:
                            pattern = new Candidate(seat, CardVoice.DDZ_PLANE, 60);
                            break;
                        case RUN:
                        case PAIRS:
                            pattern = new Candidate(seat, CardVoice.DDZ_STRAIGHT, 58);
                            break;
                        default:
                            break;
                    }
                }
                int left = round.hands.get(seat).size();
                if (!round.done() && (left == 1 || left == 2)) {
                    Candidate lastCards = new Candidate(seat, CardVoice.DDZ_LAST_CARDS, 55);
                    pattern = pickBetter(pattern, lastCards);
                }
                return pattern;
            }
            return null;
        }

        if (round instanceof DealerRound) {
            DealerRound dr = (DealerRound) round;
            if (!dr.blackjack) {
                if (action == Action.STAND) {
                    return new Candidate(seat, CardVoice.EP_STAND, 20);
                }
                if (action == Action.HIT || action == Action.DOUBLE_DOWN) {
                    List<Integer> hand = dr.hands.get(seat);
                    int score = DealerRound.eleven(hand);
                    if (score > 22) {
                        return new Candidate(seat, CardVoice.EP_BUST, 60);
                    }
                    if (hand.size() == 5 && dr.on(CardRules.Rule.FIVE)) {
                        return new Candidate(seat, CardVoice.EP_FIVE_DRAGON, 90);
                    }
                    return new Candidate(seat, CardVoice.EP_HIT, 20);
                }
                return null;
            }

            // Blackjack
            if (action == Action.SPLIT) {
                return new Candidate(seat, CardVoice.BJ_SPLIT, 55);
            }
            if (action == Action.STAND) {
                return new Candidate(seat, CardVoice.BJ_STAND, 20);
            }
            if (action == Action.DECLINE) {
                return new Candidate(seat, CardVoice.CARD_PASS, 20);
            }
            if (action == Action.HIT || action == Action.DOUBLE_DOWN) {
                List<Integer> actedHand = (beforeFlags == 1 && dr.flags[seat] == 2)
                        ? dr.first.get(seat)
                        : dr.hands.get(seat);
                if (DealerRound.total(actedHand) > 21) {
                    return new Candidate(seat, CardVoice.BJ_BUST, 60);
                }
                return new Candidate(seat,
                        action == Action.DOUBLE_DOWN ? CardVoice.BJ_DOUBLE : CardVoice.BJ_HIT,
                        action == Action.DOUBLE_DOWN ? 55 : 20);
            }
            return null;
        }

        if (round instanceof UnoRound) {
            if (action == Action.SHOUT) {
                return new Candidate(seat, CardVoice.UNO_CALL, 88);
            }
            if (action == Action.CATCH) {
                return new Candidate(seat, CardVoice.UNO_CATCH, 88);
            }
            if (action == Action.DRAW) {
                return new Candidate(seat, CardVoice.CARD_PASS, 20);
            }
            if ((action == Action.PLAY || action == Action.JUMP) && !round.board.isEmpty()) {
                int card = round.board.get(0);
                if (card == 53) {
                    return new Candidate(seat, CardVoice.UNO_DRAW4, 65);
                }
                if (card == 52) {
                    return new Candidate(seat, CardVoice.UNO_WILD, 55);
                }
                int face = card % 13;
                if (face == 12) {
                    return new Candidate(seat, CardVoice.UNO_DRAW2, 58);
                }
                if (face == 11) {
                    return new Candidate(seat, CardVoice.UNO_REVERSE, 55);
                }
                if (face == 10) {
                    return new Candidate(seat, CardVoice.UNO_SKIP, 55);
                }
            }
            return null;
        }

        if (round instanceof PokerRound) {
            switch (action) {
                case CHECK:
                    return new Candidate(seat, CardVoice.TX_CHECK, 20);
                case CALL:
                    return new Candidate(seat, CardVoice.TX_CALL, 20);
                case BET:
                case RAISE:
                    return new Candidate(seat, CardVoice.TX_RAISE, 55);
                case FOLD:
                    return new Candidate(seat, CardVoice.TX_FOLD, 20);
                case ALL_IN:
                    return new Candidate(seat, CardVoice.TX_ALLIN, 90);
                default:
                    return null;
            }
        }

        if (round instanceof ThreeRound) {
            boolean blind = beforeFlags == 0;
            switch (action) {
                case LOOK:
                    return new Candidate(seat, CardVoice.ZJH_LOOK, 52);
                case FOLD:
                    return new Candidate(seat, CardVoice.TX_FOLD, 20);
                case CALL:
                    return new Candidate(seat, blind ? CardVoice.ZJH_BLIND : CardVoice.TX_CALL, 22);
                case RAISE:
                    return new Candidate(seat, blind ? CardVoice.ZJH_BLIND : CardVoice.TX_RAISE, blind ? 40 : 55);
                case COMPARE:
                    if (round.exposed[seat] && (PokerHands.rank(round.hands.get(seat)) >> 20) == 5) {
                        return new Candidate(seat, CardVoice.ZJH_LEOPARD, 96);
                    }
                    return new Candidate(seat, CardVoice.ZJH_COMPARE, 60);
                default:
                    return null;
            }
        }

        return null;
    }

    private static Candidate settlementCandidate(CardRound round, boolean[] maidSeats, int lastSeat) {
        if (round instanceof LandlordRound && ((LandlordRound) round).springWin) {
            int winner = pickWinningMaid(round, maidSeats, lastSeat);
            if (winner >= 0) {
                return new Candidate(winner, CardVoice.DDZ_SPRING, 98);
            }
        }

        if (round instanceof ThreeRound) {
            for (int i = 0; i < round.n; i++) {
                if (isMaid(maidSeats, i) && !round.out[i] && (round.exposed[i] || round.net[i] > 0)
                        && (PokerHands.rank(round.hands.get(i)) >> 20) == 5) {
                    return new Candidate(i, CardVoice.ZJH_LEOPARD, 98);
                }
            }
        }

        if (round instanceof DealerRound) {
            DealerRound dr = (DealerRound) round;
            if (dr.blackjack) {
                for (int i = 0; i < round.n; i++) {
                    if (isMaid(maidSeats, i) && round.net[i] >= 0 && dr.flags[i] == 0
                            && DealerRound.natural(dr.hands.get(i))) {
                        return new Candidate(i, CardVoice.BJ_BLACKJACK, 97);
                    }
                }
            } else if (dr.on(CardRules.Rule.FIVE)) {
                for (int i = 0; i < round.n; i++) {
                    List<Integer> h = dr.hands.get(i);
                    if (isMaid(maidSeats, i) && h.size() == 5 && DealerRound.eleven(h) <= 22) {
                        return new Candidate(i, CardVoice.EP_FIVE_DRAGON, 97);
                    }
                }
            }
        }

        if (round instanceof PokerRound) {
            int alive = 0;
            for (int i = 0; i < round.n; i++) {
                if (!round.out[i]) {
                    alive++;
                }
            }
            if (alive > 1) {
                int speaker = -1;
                if (isMaid(maidSeats, lastSeat) && !round.out[lastSeat]) {
                    speaker = lastSeat;
                } else {
                    for (int i = 0; i < round.n; i++) {
                        if (isMaid(maidSeats, i) && !round.out[i]) {
                            speaker = i;
                            break;
                        }
                    }
                    if (speaker < 0) {
                        speaker = pickMaid(maidSeats, round.button);
                    }
                }
                if (speaker >= 0) {
                    return new Candidate(speaker, CardVoice.TX_SHOWDOWN, 72);
                }
            }
        }

        int winner = pickWinningMaid(round, maidSeats, lastSeat);
        if (winner >= 0) {
            return new Candidate(winner, CardVoice.CARD_WIN, 85);
        }
        int loser = pickLosingMaid(round, maidSeats, lastSeat);
        if (loser >= 0) {
            return new Candidate(loser, CardVoice.CARD_LOSE, 85);
        }
        int drawSpeaker = pickMaid(maidSeats, round instanceof DealerRound ? 0 : round.button);
        return drawSpeaker >= 0 ? new Candidate(drawSpeaker, CardVoice.CARD_DRAW, 65) : null;
    }

    private static Candidate pickBetter(Candidate a, Candidate b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        if (b.voice.priority() != a.voice.priority()) {
            return b.voice.priority() > a.voice.priority() ? b : a;
        }
        return b.rank > a.rank ? b : a;
    }

    private static boolean isMaid(boolean[] maidSeats, int seat) {
        return seat >= 0 && seat < maidSeats.length && maidSeats[seat];
    }

    private static int pickMaid(boolean[] maidSeats, int preferred) {
        if (isMaid(maidSeats, preferred)) {
            return preferred;
        }
        for (int i = 0; i < maidSeats.length; i++) {
            if (maidSeats[i]) {
                return i;
            }
        }
        return -1;
    }

    private static int pickWinningMaid(CardRound round, boolean[] maidSeats, int preferred) {
        if (isMaid(maidSeats, preferred) && round.net[preferred] > 0) {
            return preferred;
        }
        for (int i = 0; i < round.n; i++) {
            if (isMaid(maidSeats, i) && round.net[i] > 0) {
                return i;
            }
        }
        return -1;
    }

    private static int pickLosingMaid(CardRound round, boolean[] maidSeats, int preferred) {
        if (isMaid(maidSeats, preferred) && round.net[preferred] < 0) {
            return preferred;
        }
        for (int i = 0; i < round.n; i++) {
            if (isMaid(maidSeats, i) && round.net[i] < 0) {
                return i;
            }
        }
        return -1;
    }
}
