package io.github.hiroaaaa.ballsports.card;

/**
 * Pure-logic state, geometry, and click/ESC interception for the seat-switching
 * two-level dropdown menu shared by RoundScreen and CardScreen.
 */
public final class CardSeatMenu {
    public enum Outcome {
        PASS_THROUGH,
        CONSUMED_CLOSE,
        CONSUMED_INSIDE,
        DENIED_OCCUPIED,
        SELECT_SOURCE,
        CLEAR_SOURCE,
        MOVE_OR_SWAP,
        REMOVE_SEAT
    }

    public static final class Action {
        public final Outcome outcome;
        public final int fromSeat;
        public final int toSeat;

        private Action(Outcome outcome, int fromSeat, int toSeat) {
            this.outcome = outcome;
            this.fromSeat = fromSeat;
            this.toSeat = toSeat;
        }

        public static Action passThrough() {
            return new Action(Outcome.PASS_THROUGH, -1, -1);
        }

        public static Action consumedClose() {
            return new Action(Outcome.CONSUMED_CLOSE, -1, -1);
        }

        public static Action consumedInside() {
            return new Action(Outcome.CONSUMED_INSIDE, -1, -1);
        }

        public static Action deniedOccupied() {
            return new Action(Outcome.DENIED_OCCUPIED, -1, -1);
        }

        public static Action selectSource(int seat) {
            return new Action(Outcome.SELECT_SOURCE, seat, -1);
        }

        public static Action clearSource() {
            return new Action(Outcome.CLEAR_SOURCE, -1, -1);
        }

        public static Action moveOrSwap(int fromSeat, int toSeat) {
            return new Action(Outcome.MOVE_OR_SWAP, fromSeat, toSeat);
        }

        public static Action removeSeat(int seat) {
            return new Action(Outcome.REMOVE_SEAT, seat, -1);
        }
    }

    public static final int PANEL_WIDTH = 168;
    public static final int HEADER_HEIGHT = 16;
    public static final int HINT_HEIGHT = 14;
    public static final int ROW_HEIGHT = 18;
    public static final int FOOTER_HEIGHT = 22;

    private boolean open;
    private int selectedSeat = -1;

    public boolean isOpen() {
        return open;
    }

    public boolean blocksUnderlyingInput() {
        return open;
    }

    public int selectedSeat() {
        return selectedSeat;
    }

    public void close() {
        open = false;
        selectedSeat = -1;
    }

    public boolean toggle(boolean allowed) {
        if (!allowed || open) {
            close();
            return false;
        }
        open = true;
        selectedSeat = -1;
        return true;
    }

    public void validateSelection(int seatCount, boolean[] occupied) {
        if (selectedSeat >= seatCount || (selectedSeat >= 0 && (occupied == null || !occupied[selectedSeat]))) {
            selectedSeat = -1;
        }
    }

    public boolean onEscape() {
        if (!open) {
            return false;
        }
        if (selectedSeat >= 0) {
            selectedSeat = -1;
            return true;
        }
        open = false;
        return true;
    }

    public CardSettingsMenu.Rect panelRect(int anchorX, int anchorY, int screenW, int screenH, int seatCount) {
        return panelRect(anchorX, anchorY, screenW, screenH, seatCount, false);
    }

    public CardSettingsMenu.Rect panelRect(int anchorX, int anchorY, int screenW, int screenH,
                                           int seatCount, boolean isHost) {
        if (!open) {
            return new CardSettingsMenu.Rect(0, 0, 0, 0);
        }
        int h = HEADER_HEIGHT + HINT_HEIGHT + 4 + seatCount * ROW_HEIGHT + 4 + (isHost ? FOOTER_HEIGHT : 0);
        int x = Math.max(4, Math.min(anchorX, Math.max(4, screenW - PANEL_WIDTH - 4)));
        int y = Math.max(4, Math.min(anchorY, Math.max(4, screenH - h - 4)));
        return new CardSettingsMenu.Rect(x, y, PANEL_WIDTH, h);
    }

    public CardSettingsMenu.Rect removeButtonRect(CardSettingsMenu.Rect panel, int seatCount, boolean isHost) {
        if (!open || !isHost || panel.w <= 0) {
            return new CardSettingsMenu.Rect(0, 0, 0, 0);
        }
        int top = panel.y + HEADER_HEIGHT + HINT_HEIGHT + 3 + seatCount * ROW_HEIGHT + 3;
        return new CardSettingsMenu.Rect(panel.x + 6, top, panel.w - 12, FOOTER_HEIGHT - 6);
    }

    public boolean canRemove(int seatCount, int actorSeat, boolean isHost, boolean playing, boolean[] occupied) {
        return open && isHost && !playing && selectedSeat >= 0 && selectedSeat < seatCount
                && selectedSeat != actorSeat && occupied != null && selectedSeat < occupied.length
                && occupied[selectedSeat];
    }

    public CardSettingsMenu.Rect closeButtonRect(CardSettingsMenu.Rect panel) {
        if (!open || panel.w <= 0) {
            return new CardSettingsMenu.Rect(0, 0, 0, 0);
        }
        return new CardSettingsMenu.Rect(panel.x + panel.w - 15, panel.y + 1, 14, 14);
    }

    public CardSettingsMenu.Rect rowRect(CardSettingsMenu.Rect panel, int seatCount, int index) {
        if (!open || index < 0 || index >= seatCount) {
            return new CardSettingsMenu.Rect(0, 0, 0, 0);
        }
        return new CardSettingsMenu.Rect(
                panel.x + 3,
                panel.y + HEADER_HEIGHT + HINT_HEIGHT + 3 + index * ROW_HEIGHT,
                panel.w - 6,
                ROW_HEIGHT - 2
        );
    }

    public int hoveredRow(double mx, double my, CardSettingsMenu.Rect panel, int seatCount) {
        if (!open) {
            return -1;
        }
        for (int i = 0; i < seatCount; i++) {
            if (rowRect(panel, seatCount, i).contains(mx, my)) {
                return i;
            }
        }
        return -1;
    }

    public Action handleClick(double mx, double my, int button, CardSettingsMenu.Rect panel,
                              CardSettingsMenu.Rect triggerRect, int seatCount, int actorSeat,
                              boolean isHost, boolean playing, boolean[] occupied) {
        if (!open) {
            return Action.passThrough();
        }
        if (playing || (!isHost && (actorSeat < 0 || actorSeat >= seatCount))) {
            close();
            return Action.consumedClose();
        }
        if (button != 0) {
            if (panel.contains(mx, my)) {
                return Action.consumedInside();
            }
            close();
            return Action.consumedClose();
        }
        if (closeButtonRect(panel).contains(mx, my)
                || (triggerRect != null && triggerRect.contains(mx, my))) {
            close();
            return Action.consumedClose();
        }
        int row = hoveredRow(mx, my, panel, seatCount);
        if (row >= 0) {
            boolean targetOccupied = occupied != null && row < occupied.length && occupied[row];
            if (!isHost) {
                selectedSeat = -1;
                if (!targetOccupied) {
                    return Action.moveOrSwap(actorSeat, row);
                }
                return Action.deniedOccupied();
            }
            if (selectedSeat < 0) {
                if (!targetOccupied) {
                    return actorSeat >= 0 ? Action.moveOrSwap(actorSeat, row) : Action.consumedInside();
                }
                selectedSeat = row;
                return Action.selectSource(row);
            }
            if (row == selectedSeat) {
                selectedSeat = -1;
                return Action.clearSource();
            }
            int from = selectedSeat;
            selectedSeat = -1;
            return Action.moveOrSwap(from, row);
        }
        if (isHost && removeButtonRect(panel, seatCount, true).contains(mx, my)) {
            if (canRemove(seatCount, actorSeat, true, playing, occupied)) {
                int target = selectedSeat;
                selectedSeat = -1;
                return Action.removeSeat(target);
            }
            return Action.consumedInside();
        }
        if (panel.contains(mx, my)) {
            return Action.consumedInside();
        }
        close();
        return Action.consumedClose();
    }
}
