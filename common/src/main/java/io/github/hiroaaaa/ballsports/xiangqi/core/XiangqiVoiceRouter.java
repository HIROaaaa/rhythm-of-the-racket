package io.github.hiroaaaa.ballsports.xiangqi.core;

/**
 * Maps XiangqiMoveEvent transitions and maid seat assignments to prioritized XiangqiVoice
 * emissions: CHECKMATE/STALEMATE > CHECK/CHECKED > CANNON > CAPTURE_MAJOR > GOOD_MOVE > CAPTURE.
 * Never speaks when neither seat is a maid.
 */
public final class XiangqiVoiceRouter {

    public static final class Selection {
        public final int seat;
        public final XiangqiVoice voice;

        public Selection(int seat, XiangqiVoice voice) {
            this.seat = seat;
            this.voice = voice;
        }
    }

    private XiangqiVoiceRouter() {
    }

    public static Selection route(XiangqiMoveEvent ev, boolean redIsMaid, boolean blackIsMaid) {
        if (ev == null || (!redIsMaid && !blackIsMaid)) {
            return null;
        }
        int actorSeat = ev.actor == null ? -1 : ev.actor.id;
        int oppSeat = actorSeat >= 0 ? (actorSeat ^ 1) : -1;

        if (ev.primaryType == XiangqiMoveEvent.Type.START) {
            return new Selection(redIsMaid ? 0 : 1, XiangqiVoice.XQ_START);
        }
        if (ev.primaryType == XiangqiMoveEvent.Type.UNDO) {
            int speaker = pickPreferredMaid(oppSeat, actorSeat, redIsMaid, blackIsMaid);
            return speaker >= 0 ? new Selection(speaker, XiangqiVoice.XQ_UNDO) : null;
        }
        if (ev.primaryType == XiangqiMoveEvent.Type.DRAW) {
            int speaker = pickPreferredMaid(oppSeat, actorSeat, redIsMaid, blackIsMaid);
            return speaker >= 0 ? new Selection(speaker, XiangqiVoice.XQ_DRAW) : null;
        }
        if (ev.primaryType == XiangqiMoveEvent.Type.RESIGN) {
            if (isMaid(actorSeat, redIsMaid, blackIsMaid)) {
                return new Selection(actorSeat, XiangqiVoice.XQ_RESIGN);
            }
            if (isMaid(oppSeat, redIsMaid, blackIsMaid)) {
                return new Selection(oppSeat, XiangqiVoice.XQ_WIN);
            }
            return null;
        }

        // Terminal outcomes (checkmate, stalemate, perpetual-check loss, timeout)
        if (ev.winner != null) {
            int winSeat = ev.winner.id;
            int loseSeat = winSeat ^ 1;
            if (ev.hasTag(XiangqiMoveEvent.Type.CHECKMATE)) {
                if (isMaid(winSeat, redIsMaid, blackIsMaid)) {
                    return new Selection(winSeat, XiangqiVoice.XQ_CHECKMATE);
                }
                if (isMaid(loseSeat, redIsMaid, blackIsMaid)) {
                    return new Selection(loseSeat, XiangqiVoice.XQ_LOSE);
                }
                return null;
            }
            if (ev.hasTag(XiangqiMoveEvent.Type.STALEMATE)) {
                if (isMaid(winSeat, redIsMaid, blackIsMaid)) {
                    return new Selection(winSeat, XiangqiVoice.XQ_STALEMATE);
                }
                if (isMaid(loseSeat, redIsMaid, blackIsMaid)) {
                    return new Selection(loseSeat, XiangqiVoice.XQ_LOSE);
                }
                return null;
            }
            if (isMaid(winSeat, redIsMaid, blackIsMaid)) {
                return new Selection(winSeat, XiangqiVoice.XQ_WIN);
            }
            if (isMaid(loseSeat, redIsMaid, blackIsMaid)) {
                return new Selection(loseSeat, XiangqiVoice.XQ_LOSE);
            }
            return null;
        }

        // Ongoing move events: CHECK/CHECKED > CANNON > CAPTURE_MAJOR > GOOD_MOVE > CAPTURE
        if (ev.hasTag(XiangqiMoveEvent.Type.CHECK)) {
            if (isMaid(actorSeat, redIsMaid, blackIsMaid)) {
                return new Selection(actorSeat, XiangqiVoice.XQ_CHECK);
            }
            if (isMaid(oppSeat, redIsMaid, blackIsMaid)) {
                return new Selection(oppSeat, XiangqiVoice.XQ_CHECKED);
            }
            return null;
        }

        if (!isMaid(actorSeat, redIsMaid, blackIsMaid)) {
            return null;
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CANNON_CAPTURE)) {
            return new Selection(actorSeat, XiangqiVoice.XQ_CANNON);
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CAPTURE_MAJOR)) {
            return new Selection(actorSeat, XiangqiVoice.XQ_CAPTURE_MAJOR);
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.GOOD_MOVE)) {
            return new Selection(actorSeat, XiangqiVoice.XQ_GOOD_MOVE);
        }
        if (ev.hasTag(XiangqiMoveEvent.Type.CAPTURE)) {
            return new Selection(actorSeat, XiangqiVoice.XQ_CAPTURE);
        }
        return null;
    }

    private static boolean isMaid(int seat, boolean redIsMaid, boolean blackIsMaid) {
        return seat == 0 ? redIsMaid : (seat == 1 && blackIsMaid);
    }

    private static int pickPreferredMaid(int preferredSeat, int fallbackSeat, boolean redIsMaid, boolean blackIsMaid) {
        if (isMaid(preferredSeat, redIsMaid, blackIsMaid)) {
            return preferredSeat;
        }
        if (isMaid(fallbackSeat, redIsMaid, blackIsMaid)) {
            return fallbackSeat;
        }
        return -1;
    }
}
