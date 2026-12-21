package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.card.CardRound.Action;
import io.github.hiroaaaa.ballsports.card.CardRound.Phase;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-logic card-table event particle presets, server-authoritative transition router,
 * and layout-aware spatial anchors across all 6 card games (zero MC client dependencies).
 */
public final class CardVfx {

    public static final int MAX_PARTICLES_PER_EVENT = 48;
    public static final double SYNC_RADIUS = 40.0D;

    /** UNO card color RGB values matching CardFaces.TINT (red, yellow, green, blue). */
    public static final int[] UNO_RGB = {0xE75D54, 0xFCCB52, 0x59CB8F, 0x5EACFF};

    public enum Anchor {
        CENTER,
        SEAT,
        SEAT_TO_CENTER,
        SEAT_TO_SEAT,
        WINNER_MASK
    }

    public enum Preset {
        // Dou Dizhu
        DDZ_BID(12, 16, 0xFFD966, Anchor.SEAT),
        DDZ_STRAIGHT(12, 20, 0x62E6FF, Anchor.SEAT_TO_CENTER),
        DDZ_PLANE(16, 28, 0xFFB84D, Anchor.SEAT_TO_CENTER),
        DDZ_BOMB(16, 36, 0xFF6B2B, Anchor.CENTER),
        DDZ_ROCKET(22, 44, 0xB86BFF, Anchor.CENTER),
        DDZ_SPRING(24, 44, 0xFF9EC4, Anchor.WINNER_MASK),

        // Eleven Points
        EP_FIVE_DRAGON(20, 34, 0x3CE5D0, Anchor.SEAT),
        EP_BUST(12, 18, 0xA8322D, Anchor.SEAT),
        EP_WIN(18, 28, 0xFFD86B, Anchor.WINNER_MASK),

        // Blackjack
        BJ_BLACKJACK(22, 40, 0xFFE066, Anchor.SEAT),
        BJ_DOUBLE_SPLIT(12, 20, 0x4EE8A8, Anchor.SEAT),
        BJ_BUST(12, 18, 0x9E423B, Anchor.SEAT),

        // UNO
        UNO_DRAW2(14, 24, 0xE75D54, Anchor.SEAT_TO_SEAT),
        UNO_DRAW4(18, 34, 0xFCCB52, Anchor.SEAT_TO_SEAT),
        UNO_WILD(14, 22, 0x59CB8F, Anchor.CENTER),
        UNO_SKIP_REVERSE(14, 20, 0x5EACFF, Anchor.CENTER),
        UNO_CALL(16, 26, 0xFF5A4E, Anchor.SEAT),
        UNO_CATCH(14, 24, 0xFF7A2F, Anchor.SEAT_TO_SEAT),

        // Texas Hold'em & Zha Jin Hua
        POKER_ALL_IN(18, 32, 0xFF9A2E, Anchor.SEAT),
        ZJH_COMPARE(14, 26, 0xFFD452, Anchor.SEAT_TO_SEAT),
        BIG_HAND_SHOWDOWN(22, 40, 0xC470FF, Anchor.WINNER_MASK),

        // General round settlement
        ROUND_WIN(20, 32, 0xFFD86B, Anchor.WINNER_MASK);

        public final int durationTicks;
        public final int particleBudget;
        public final int defaultRgb;
        public final Anchor anchor;

        Preset(int durationTicks, int particleBudget, int defaultRgb, Anchor anchor) {
            this.durationTicks = durationTicks;
            this.particleBudget = Math.min(MAX_PARTICLES_PER_EVENT, particleBudget);
            this.defaultRgb = defaultRgb;
            this.anchor = anchor;
        }

        public static Preset byOrdinal(int ord) {
            Preset[] vals = values();
            return ord >= 0 && ord < vals.length ? vals[ord] : null;
        }
    }

    public static final class Context {
        final Phase beforePhase;
        final int beforeActorFlags;
        final int beforeVulnerable;
        final int actionValue;

        private Context(Phase beforePhase, int beforeActorFlags, int beforeVulnerable, int actionValue) {
            this.beforePhase = beforePhase;
            this.beforeActorFlags = beforeActorFlags;
            this.beforeVulnerable = beforeVulnerable;
            this.actionValue = actionValue;
        }

        public static Context capture(CardRound round, int actorSeat, int actionValue) {
            if (round == null) {
                return new Context(null, 0, -1, actionValue);
            }
            int flags = actorSeat >= 0 && actorSeat < round.flags.length ? round.flags[actorSeat] : 0;
            int vuln = round instanceof UnoRound ? ((UnoRound) round).vulnerable : -1;
            return new Context(round.phase, flags, vuln, actionValue);
        }
    }

    public static final class Event {
        public final Preset preset;
        public final int actorSeat;
        public final int targetSeat;
        public final int seatMask;
        public final int colorIndex;
        public final int direction;

        public Event(Preset preset, int actorSeat, int targetSeat, int seatMask, int colorIndex, int direction) {
            this.preset = preset;
            this.actorSeat = actorSeat;
            this.targetSeat = targetSeat;
            this.seatMask = seatMask & 0xFF;
            this.colorIndex = colorIndex;
            this.direction = direction >= 0 ? 1 : -1;
        }

        public int resolveRgb() {
            if (colorIndex >= 0 && colorIndex < UNO_RGB.length) {
                return UNO_RGB[colorIndex];
            }
            return preset.defaultRgb;
        }
    }

    private CardVfx() {
    }

    public static int unoColorRgb(int colorIndex) {
        if (colorIndex < 0 || colorIndex >= UNO_RGB.length) {
            return Preset.UNO_WILD.defaultRgb;
        }
        return UNO_RGB[colorIndex];
    }

    /**
     * Computes horizontal XZ offset from table center for a seat anchor, scaled inside the felt rim
     * across all 4 table presets (SQUARE, OVAL, PARTY, DEALER) so particles never clip into walls.
     */
    public static double[] seatAnchorOffsetXZ(CardLayout layout,
                                              int seats,
                                              int seatIndex,
                                              double facingRad,
                                              double radialScale) {
        if (layout == null || seats <= 0 || seatIndex < 0 || seatIndex >= seats) {
            return new double[]{0.0D, 0.0D};
        }
        double angle = layout.angle(seatIndex, seats);
        double radius = layout.radius(angle) * radialScale;
        double worldAngle = facingRad + angle;
        return new double[]{Math.sin(worldAngle) * radius, -Math.cos(worldAngle) * radius};
    }

    public static List<Event> resolveStep(CardRound round, Context before) {
        if (round == null) {
            return Collections.emptyList();
        }
        CardRound.View view = round.view(-1);
        int lastSeat = view.lastSeat;
        Action lastAction = view.lastAction;
        if (lastAction == null && !round.done()) {
            return Collections.emptyList();
        }

        List<Event> out = new ArrayList<Event>(2);
        int winnerMask = computeWinnerMask(round);

        if (round instanceof LandlordRound) {
            resolveLandlord((LandlordRound) round, lastSeat, lastAction, winnerMask, out);
        } else if (round instanceof DealerRound) {
            DealerRound dr = (DealerRound) round;
            if (dr.blackjack) {
                resolveBlackjack(dr, before, lastSeat, lastAction, winnerMask, out);
            } else {
                resolveElevenPoints(dr, lastSeat, lastAction, winnerMask, out);
            }
        } else if (round instanceof UnoRound) {
            resolveUno((UnoRound) round, before, lastSeat, lastAction, winnerMask, out);
        } else if (round instanceof PokerRound) {
            resolvePoker((PokerRound) round, lastSeat, lastAction, winnerMask, out);
        } else if (round instanceof ThreeRound) {
            resolveThree((ThreeRound) round, before, lastSeat, lastAction, winnerMask, out);
        }

        if (out.size() > 2) {
            return new ArrayList<Event>(out.subList(0, 2));
        }
        return out;
    }

    private static void resolveLandlord(LandlordRound lr,
                                        int lastSeat,
                                        Action lastAction,
                                        int winnerMask,
                                        List<Event> out) {
        if (lastAction == Action.BID) {
            out.add(new Event(Preset.DDZ_BID, lastSeat, -1, seatBit(lastSeat), -1, 1));
        } else if (lastAction == Action.PLAY) {
            LandlordPlay play = LandlordPlay.read(lr.board);
            if (play != null) {
                switch (play.kind) {
                    case ROCKET:
                        out.add(new Event(Preset.DDZ_ROCKET, lastSeat, -1, seatBit(lastSeat), -1, 1));
                        break;
                    case BOMB:
                        out.add(new Event(Preset.DDZ_BOMB, lastSeat, -1, seatBit(lastSeat), -1, 1));
                        break;
                    case PLANE:
                    case SINGLES:
                    case DOUBLES:
                        out.add(new Event(Preset.DDZ_PLANE, lastSeat, -1, seatBit(lastSeat), -1, 1));
                        break;
                    case RUN:
                    case PAIRS:
                        out.add(new Event(Preset.DDZ_STRAIGHT, lastSeat, -1, seatBit(lastSeat), -1, 1));
                        break;
                    default:
                        break;
                }
            }
        }
        if (lr.done()) {
            if (lr.springWin) {
                out.add(new Event(Preset.DDZ_SPRING, lastSeat, -1, winnerMask, -1, 1));
            } else if (winnerMask != 0 && out.isEmpty()) {
                out.add(new Event(Preset.ROUND_WIN, lastSeat, -1, winnerMask, -1, 1));
            } else if (winnerMask != 0 && out.size() < 2) {
                out.add(new Event(Preset.ROUND_WIN, lastSeat, -1, winnerMask, -1, 1));
            }
        }
    }

    private static void resolveElevenPoints(DealerRound dr,
                                            int lastSeat,
                                            Action lastAction,
                                            int winnerMask,
                                            List<Event> out) {
        boolean actorDragonEmitted = false;
        if (lastAction == Action.HIT || lastAction == Action.DOUBLE_DOWN) {
            List<Integer> hand = dr.hands.get(lastSeat);
            int score = DealerRound.eleven(hand);
            if (score > 22) {
                out.add(new Event(Preset.EP_BUST, lastSeat, -1, seatBit(lastSeat), -1, 1));
            } else if ((hand.size() == 5 && dr.on(CardRules.Rule.FIVE)) || score == 22) {
                out.add(new Event(Preset.EP_FIVE_DRAGON, lastSeat, -1, seatBit(lastSeat), -1, 1));
                actorDragonEmitted = true;
            }
        }
        if (dr.done()) {
            if (!actorDragonEmitted) {
                for (int i = 0; i < dr.n; i++) {
                    List<Integer> hand = dr.hands.get(i);
                    int score = DealerRound.eleven(hand);
                    if (score <= 22 && ((hand.size() == 5 && dr.on(CardRules.Rule.FIVE)) || score == 22)) {
                        out.add(new Event(Preset.EP_FIVE_DRAGON, i, -1, seatBit(i), -1, 1));
                        break;
                    }
                }
            }
            if (winnerMask != 0 && out.size() < 2) {
                out.add(new Event(Preset.EP_WIN, lastSeat, -1, winnerMask, -1, 1));
            }
        }
    }

    private static void resolveBlackjack(DealerRound dr,
                                         Context before,
                                         int lastSeat,
                                         Action lastAction,
                                         int winnerMask,
                                         List<Event> out) {
        boolean naturalEmitted = false;
        if (before != null && before.beforePhase == Phase.WAGER && dr.phase != Phase.WAGER) {
            int natMask = 0;
            int firstNat = -1;
            for (int i = 0; i < dr.n; i++) {
                // Only expose dealer natural 21 if round settled or dealer already revealed.
                if (i == 0 && !dr.done() && !dr.exposed[0]) {
                    continue;
                }
                if (DealerRound.natural(dr.hands.get(i))) {
                    natMask |= seatBit(i);
                    if (firstNat < 0) {
                        firstNat = i;
                    }
                }
            }
            if (natMask != 0) {
                out.add(new Event(Preset.BJ_BLACKJACK, firstNat, -1, natMask, -1, 1));
                naturalEmitted = true;
            }
        }
        if (lastAction == Action.SPLIT) {
            out.add(new Event(Preset.BJ_DOUBLE_SPLIT, lastSeat, -1, seatBit(lastSeat), -1, 1));
        } else if (lastAction == Action.DOUBLE_DOWN || lastAction == Action.HIT) {
            int beforeFlags = before == null ? 0 : before.beforeActorFlags;
            List<Integer> actedHand = (beforeFlags == 1 && dr.flags[lastSeat] == 2)
                    ? dr.first.get(lastSeat)
                    : dr.hands.get(lastSeat);
            if (DealerRound.total(actedHand) > 21) {
                out.add(new Event(Preset.BJ_BUST, lastSeat, -1, seatBit(lastSeat), -1, 1));
            } else if (lastAction == Action.DOUBLE_DOWN) {
                out.add(new Event(Preset.BJ_DOUBLE_SPLIT, lastSeat, -1, seatBit(lastSeat), -1, 1));
            }
        }
        if (dr.done()) {
            if (!naturalEmitted && out.size() < 2) {
                int natMask = 0;
                int firstNat = -1;
                for (int i = 0; i < dr.n; i++) {
                    if (dr.net[i] >= 0 && dr.flags[i] == 0 && DealerRound.natural(dr.hands.get(i))) {
                        natMask |= seatBit(i);
                        if (firstNat < 0) {
                            firstNat = i;
                        }
                    }
                }
                if (natMask != 0) {
                    out.add(new Event(Preset.BJ_BLACKJACK, firstNat, -1, natMask, -1, 1));
                }
            }
            if (winnerMask != 0 && out.size() < 2) {
                out.add(new Event(Preset.ROUND_WIN, lastSeat, -1, winnerMask, -1, 1));
            }
        }
    }

    private static void resolveUno(UnoRound ur,
                                   Context before,
                                   int lastSeat,
                                   Action lastAction,
                                   int winnerMask,
                                   List<Event> out) {
        if (lastAction == Action.SHOUT) {
            out.add(new Event(Preset.UNO_CALL, lastSeat, -1, seatBit(lastSeat), ur.color, ur.direction));
        } else if (lastAction == Action.CATCH) {
            int victim = before != null ? before.beforeVulnerable : -1;
            out.add(new Event(Preset.UNO_CATCH, lastSeat, victim, seatBit(lastSeat), -1, ur.direction));
        } else if ((lastAction == Action.PLAY || lastAction == Action.JUMP) && !ur.board.isEmpty()) {
            int card = ur.board.get(0);
            if (card == 53) {
                out.add(new Event(Preset.UNO_DRAW4, lastSeat, ur.turn, seatBit(lastSeat), ur.color, ur.direction));
            } else if (card == 52) {
                out.add(new Event(Preset.UNO_WILD, lastSeat, -1, seatBit(lastSeat), ur.color, ur.direction));
            } else {
                int suit = card / 13;
                int face = card % 13;
                if (face == 12) {
                    out.add(new Event(Preset.UNO_DRAW2, lastSeat, ur.turn, seatBit(lastSeat), suit, ur.direction));
                } else if (face == 10 || face == 11) {
                    out.add(new Event(Preset.UNO_SKIP_REVERSE, lastSeat, -1, seatBit(lastSeat), suit, ur.direction));
                }
            }
        }
        if (ur.done() && winnerMask != 0 && out.size() < 2) {
            out.add(new Event(Preset.ROUND_WIN, lastSeat, -1, winnerMask, ur.color, ur.direction));
        }
    }

    private static void resolvePoker(PokerRound pr,
                                     int lastSeat,
                                     Action lastAction,
                                     int winnerMask,
                                     List<Event> out) {
        if (lastAction == Action.ALL_IN) {
            out.add(new Event(Preset.POKER_ALL_IN, lastSeat, -1, seatBit(lastSeat), -1, 1));
        }
        if (pr.done()) {
            int alive = 0;
            for (int i = 0; i < pr.n; i++) {
                if (!pr.out[i]) {
                    alive++;
                }
            }
            boolean bigShowdown = false;
            int bigSeat = -1;
            if (alive > 1 && pr.board.size() >= 3) {
                for (int i = 0; i < pr.n; i++) {
                    if (!pr.out[i] && pr.net[i] > 0 && (PokerHands.best(pr.hands.get(i), pr.board) >> 20) >= 5) {
                        bigShowdown = true;
                        bigSeat = i;
                        break;
                    }
                }
            }
            if (bigShowdown && out.size() < 2) {
                out.add(new Event(Preset.BIG_HAND_SHOWDOWN, bigSeat, -1, winnerMask, -1, 1));
            } else if (winnerMask != 0 && out.size() < 2) {
                out.add(new Event(Preset.ROUND_WIN, lastSeat, -1, winnerMask, -1, 1));
            }
        }
    }

    private static void resolveThree(ThreeRound tr,
                                     Context before,
                                     int lastSeat,
                                     Action lastAction,
                                     int winnerMask,
                                     List<Event> out) {
        if (lastAction == Action.COMPARE) {
            int target = before != null ? before.actionValue : -1;
            out.add(new Event(Preset.ZJH_COMPARE, lastSeat, target, seatBit(lastSeat), -1, 1));
        }
        if (tr.done()) {
            int leopardSeat = -1;
            for (int i = 0; i < tr.n; i++) {
                if (!tr.out[i] && (tr.exposed[i] || tr.net[i] > 0)
                        && (PokerHands.rank(tr.hands.get(i)) >> 20) == 5) {
                    leopardSeat = i;
                    break;
                }
            }
            if (leopardSeat >= 0 && out.size() < 2) {
                out.add(new Event(Preset.BIG_HAND_SHOWDOWN, leopardSeat, -1, winnerMask, -1, 1));
            } else if (winnerMask != 0 && out.size() < 2) {
                out.add(new Event(Preset.ROUND_WIN, lastSeat, -1, winnerMask, -1, 1));
            }
        }
    }

    private static int computeWinnerMask(CardRound round) {
        if (!round.done()) {
            return 0;
        }
        int mask = 0;
        for (int i = 0; i < round.n && i < 8; i++) {
            if (round.net[i] > 0) {
                mask |= (1 << i);
            }
        }
        return mask;
    }

    private static int seatBit(int seat) {
        return seat >= 0 && seat < 8 ? (1 << seat) : 0;
    }
}
