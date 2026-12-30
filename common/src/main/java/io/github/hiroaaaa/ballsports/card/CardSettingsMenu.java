package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Pure-logic state, option generation, layout geometry, and click/ESC interception
 * for CardScreen's Game Mode, Seat Count, and Maid Difficulty two-level dropdown menus.
 */
public final class CardSettingsMenu {
    public enum Kind {
        NONE, GAME, SEATS, DIFFICULTY
    }

    public enum Outcome {
        PASS_THROUGH, CONSUMED_CLOSE, CONSUMED_SWITCH, CONSUMED_INSIDE,
        SELECT_GAME, SELECT_SEATS, SELECT_DIFFICULTY
    }

    public static final class Rect {
        public final int x, y, w, h;

        public Rect(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public static final class Selection {
        public final Outcome outcome;
        public final CardRules.Game game;
        public final int seats;
        public final MaidPingPongDifficulty difficulty;

        private Selection(Outcome outcome, CardRules.Game game, int seats, MaidPingPongDifficulty difficulty) {
            this.outcome = outcome;
            this.game = game;
            this.seats = seats;
            this.difficulty = difficulty;
        }

        public static Selection passThrough() {
            return new Selection(Outcome.PASS_THROUGH, null, 0, null);
        }

        public static Selection consumedClose() {
            return new Selection(Outcome.CONSUMED_CLOSE, null, 0, null);
        }

        public static Selection consumedSwitch() {
            return new Selection(Outcome.CONSUMED_SWITCH, null, 0, null);
        }

        public static Selection consumedInside() {
            return new Selection(Outcome.CONSUMED_INSIDE, null, 0, null);
        }

        public static Selection selectGame(CardRules.Game game, int seats) {
            return new Selection(Outcome.SELECT_GAME, game, seats, null);
        }

        public static Selection selectSeats(int seats) {
            return new Selection(Outcome.SELECT_SEATS, null, seats, null);
        }

        public static Selection selectDifficulty(MaidPingPongDifficulty difficulty) {
            return new Selection(Outcome.SELECT_DIFFICULTY, null, 0, difficulty);
        }
    }

    public static final int HEADER_HEIGHT = 16;
    public static final int GAME_ROW_HEIGHT = 15;
    public static final int SEAT_ROW_HEIGHT = 18;

    private Kind active = Kind.NONE;

    public Kind active() {
        return active;
    }

    public boolean isOpen() {
        return active != Kind.NONE;
    }

    public boolean blocksUnderlyingInput() {
        return isOpen();
    }

    public void close() {
        active = Kind.NONE;
    }

    public boolean toggle(Kind target, boolean editable) {
        if (!editable || target == null || target == Kind.NONE) {
            close();
            return false;
        }
        if (active == target) {
            close();
            return false;
        }
        active = target;
        return true;
    }

    public boolean onEscape() {
        if (!isOpen()) {
            return false;
        }
        close();
        return true;
    }

    public static List<CardRules.Game> gameOptions() {
        return Collections.unmodifiableList(Arrays.asList(CardRules.Game.values()));
    }

    public static List<MaidPingPongDifficulty> difficultyOptions() {
        return Collections.unmodifiableList(Arrays.asList(MaidPingPongDifficulty.values()));
    }

    public static int[] seatOptions(CardRules.Game game) {
        int count = 0;
        for (int n = game.min; n <= game.max; n++) {
            if (game.accepts(n)) {
                count++;
            }
        }
        int[] options = new int[count];
        int index = 0;
        for (int n = game.min; n <= game.max; n++) {
            if (game.accepts(n)) {
                options[index++] = n;
            }
        }
        return options;
    }

    public static int clampSeats(CardRules.Game game, int seats) {
        return CardRules.clampSeats(game, seats);
    }

    public static String seatRangeLabel(CardRules.Game game) {
        if (game == CardRules.Game.DOU_DIZHU) {
            return "3/4/6";
        }
        if (game.min == game.max) {
            return Integer.toString(game.min);
        }
        return game.min + "–" + game.max;
    }

    public static String triggerLabel(String base, boolean open) {
        return base + (open ? " ▴" : " ▾");
    }

    public static Rect gameButtonRect(int dx, int dy) {
        return new Rect(dx + 9, dy + 26, 170, 18);
    }

    public static Rect seatButtonRect(int dx, int dy) {
        return new Rect(dx + 187, dy + 26, 55, 18);
    }

    public static Rect switchSeatButtonRect(int dx, int dy) {
        return new Rect(dx + 245, dy + 26, 56, 18);
    }

    public static Rect difficultyButtonRect(int dx, int dy) {
        return new Rect(dx + 187, dy + 46, 114, 18);
    }

    public Rect panelRect(int dx, int dy, CardRules.Game currentGame) {
        if (active == Kind.GAME) {
            int h = HEADER_HEIGHT + 3 + gameOptions().size() * GAME_ROW_HEIGHT + 3;
            return new Rect(dx + 9, dy + 46, 178, h);
        }
        if (active == Kind.SEATS) {
            int h = HEADER_HEIGHT + 4 + seatOptions(currentGame).length * SEAT_ROW_HEIGHT + 4;
            return new Rect(dx + 187, dy + 46, 114, h);
        }
        if (active == Kind.DIFFICULTY) {
            int h = HEADER_HEIGHT + 4 + difficultyOptions().size() * SEAT_ROW_HEIGHT + 4;
            return new Rect(dx + 187, dy + 66, 114, h);
        }
        return new Rect(0, 0, 0, 0);
    }

    public Rect closeButtonRect(int dx, int dy, CardRules.Game currentGame) {
        if (!isOpen()) {
            return new Rect(0, 0, 0, 0);
        }
        Rect panel = panelRect(dx, dy, currentGame);
        return new Rect(panel.x + panel.w - 15, panel.y + 1, 14, 14);
    }

    public int rowHeight() {
        return active == Kind.GAME ? GAME_ROW_HEIGHT : SEAT_ROW_HEIGHT;
    }

    private int optionCount(CardRules.Game currentGame) {
        if (active == Kind.GAME) return gameOptions().size();
        if (active == Kind.SEATS) return seatOptions(currentGame).length;
        if (active == Kind.DIFFICULTY) return difficultyOptions().size();
        return 0;
    }

    public Rect rowRect(int dx, int dy, CardRules.Game currentGame, int index) {
        if (!isOpen() || index < 0) {
            return new Rect(0, 0, 0, 0);
        }
        int total = optionCount(currentGame);
        if (index >= total) {
            return new Rect(0, 0, 0, 0);
        }
        Rect panel = panelRect(dx, dy, currentGame);
        int rh = rowHeight();
        return new Rect(panel.x + 3, panel.y + HEADER_HEIGHT + 3 + index * rh, panel.w - 6, rh - 2);
    }

    public int hoveredRow(double mx, double my, int dx, int dy, CardRules.Game currentGame) {
        if (!isOpen()) {
            return -1;
        }
        int total = optionCount(currentGame);
        for (int i = 0; i < total; i++) {
            if (rowRect(dx, dy, currentGame, i).contains(mx, my)) {
                return i;
            }
        }
        return -1;
    }

    public Selection handleClick(double mx, double my, int button, int dx, int dy,
                                 CardRules.Game currentGame, int currentSeats, boolean editable) {
        return handleClick(mx, my, button, dx, dy, currentGame, currentSeats, editable, editable);
    }

    public Selection handleClick(double mx, double my, int button, int dx, int dy,
                                 CardRules.Game currentGame, int currentSeats,
                                 boolean structureEditable, boolean difficultyEditable) {
        if (!isOpen()) {
            return Selection.passThrough();
        }
        boolean currentEditable = active == Kind.DIFFICULTY ? difficultyEditable : structureEditable;
        if (!currentEditable) {
            close();
            return Selection.consumedClose();
        }
        Rect panel = panelRect(dx, dy, currentGame);
        if (button != 0) {
            if (panel.contains(mx, my)) {
                return Selection.consumedInside();
            }
            close();
            return Selection.consumedClose();
        }
        if (closeButtonRect(dx, dy, currentGame).contains(mx, my)) {
            close();
            return Selection.consumedClose();
        }
        int row = hoveredRow(mx, my, dx, dy, currentGame);
        if (row >= 0) {
            if (active == Kind.GAME) {
                CardRules.Game chosen = gameOptions().get(row);
                int clamped = clampSeats(chosen, currentSeats);
                close();
                return Selection.selectGame(chosen, clamped);
            }
            if (active == Kind.DIFFICULTY) {
                MaidPingPongDifficulty chosen = difficultyOptions().get(row);
                close();
                return Selection.selectDifficulty(chosen);
            }
            int chosenSeats = seatOptions(currentGame)[row];
            close();
            return Selection.selectSeats(chosenSeats);
        }
        Rect gameBtn = gameButtonRect(dx, dy);
        Rect seatBtn = seatButtonRect(dx, dy);
        Rect diffBtn = difficultyButtonRect(dx, dy);
        if ((active == Kind.GAME && gameBtn.contains(mx, my))
                || (active == Kind.SEATS && seatBtn.contains(mx, my))
                || (active == Kind.DIFFICULTY && diffBtn.contains(mx, my))) {
            close();
            return Selection.consumedClose();
        }
        if (structureEditable && gameBtn.contains(mx, my)) {
            active = Kind.GAME;
            return Selection.consumedSwitch();
        }
        if (structureEditable && seatBtn.contains(mx, my)) {
            active = Kind.SEATS;
            return Selection.consumedSwitch();
        }
        if (difficultyEditable && diffBtn.contains(mx, my)) {
            active = Kind.DIFFICULTY;
            return Selection.consumedSwitch();
        }
        if (panel.contains(mx, my)) {
            return Selection.consumedInside();
        }
        close();
        return Selection.consumedClose();
    }
}
