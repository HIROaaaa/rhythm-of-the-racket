package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.List;

import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static org.junit.jupiter.api.Assertions.*;

class CardSettingsMenuTest {

    @Test
    void gameSubmenuListsAllNineModesInCanonicalOrder() {
        List<CardRules.Game> games = CardSettingsMenu.gameOptions();
        assertEquals(
                Arrays.asList(DOU_DIZHU, ELEVEN_POINTS, BLACKJACK, UNO, TEXAS_HOLDEM, ZHA_JIN_HUA, AEROPLANE, MONOPOLY, STARLIGHT, SPIRIT_FOLIOS),
                games
        );
        assertTrue(STARLIGHT.board());
        assertArrayEquals(new int[]{2,3,4},CardSettingsMenu.seatOptions(STARLIGHT));
        for (int n=2;n<=4;n++) assertEquals(CardLayout.SQUARE,STARLIGHT.layout(n));
        assertTrue(SPIRIT_FOLIOS.board());
        assertArrayEquals(new int[]{4}, CardSettingsMenu.seatOptions(SPIRIT_FOLIOS));
        assertEquals(CardLayout.SQUARE, SPIRIT_FOLIOS.layout(4));
        assertEquals("4", CardSettingsMenu.seatRangeLabel(SPIRIT_FOLIOS));
        assertEquals("3/4/6", CardSettingsMenu.seatRangeLabel(DOU_DIZHU));
        assertEquals("3–7", CardSettingsMenu.seatRangeLabel(ELEVEN_POINTS));
        assertEquals("3–7", CardSettingsMenu.seatRangeLabel(BLACKJACK));
        assertEquals("2–8", CardSettingsMenu.seatRangeLabel(UNO));
        assertEquals("2–8", CardSettingsMenu.seatRangeLabel(TEXAS_HOLDEM));
        assertEquals("2–8", CardSettingsMenu.seatRangeLabel(ZHA_JIN_HUA));
    }

    @Test
    void seatSubmenuGeneratesExactLegalOptionsPerGame() {
        assertArrayEquals(new int[]{3, 4, 6}, CardSettingsMenu.seatOptions(DOU_DIZHU));
        assertArrayEquals(new int[]{3, 4, 5, 6, 7}, CardSettingsMenu.seatOptions(ELEVEN_POINTS));
        assertArrayEquals(new int[]{3, 4, 5, 6, 7}, CardSettingsMenu.seatOptions(BLACKJACK));
        assertArrayEquals(new int[]{2, 3, 4, 5, 6, 7, 8}, CardSettingsMenu.seatOptions(UNO));
        assertArrayEquals(new int[]{2, 3, 4, 5, 6, 7, 8}, CardSettingsMenu.seatOptions(TEXAS_HOLDEM));
        assertArrayEquals(new int[]{2, 3, 4, 5, 6, 7, 8}, CardSettingsMenu.seatOptions(ZHA_JIN_HUA));
    }

    @ParameterizedTest
    @CsvSource({
            "UNO, 2, DOU_DIZHU, 3",
            "UNO, 5, DOU_DIZHU, 4",
            "UNO, 8, DOU_DIZHU, 6",
            "UNO, 8, BLACKJACK, 7",
            "UNO, 8, ELEVEN_POINTS, 7",
            "UNO, 2, ELEVEN_POINTS, 3",
            "UNO, 4, DOU_DIZHU, 4",
            "BLACKJACK, 5, TEXAS_HOLDEM, 5"
    })
    void modeSwitchClampsIllegalSeatsAndSyncsRules(CardRules.Game initialGame, int initialSeats,
                                                   CardRules.Game targetGame, int expectedSeats) {
        CardRules rules = new CardRules();
        if (initialGame != rules.game()) {
            assertTrue(rules.selectGame(initialGame));
        } else {
            assertFalse(rules.selectGame(initialGame));
        }
        rules.resize(initialSeats);

        CardSettingsMenu menu = new CardSettingsMenu();
        int dx = 100;
        int dy = 50;
        assertTrue(menu.toggle(CardSettingsMenu.Kind.GAME, true));
        assertEquals("UNO ▴", CardSettingsMenu.triggerLabel("UNO", menu.active() == CardSettingsMenu.Kind.GAME));

        int targetIndex = CardSettingsMenu.gameOptions().indexOf(targetGame);
        CardSettingsMenu.Rect row = menu.rowRect(dx, dy, initialGame, targetIndex);
        CardSettingsMenu.Selection sel = menu.handleClick(
                row.x + 10, row.y + 5, 0, dx, dy, initialGame, initialSeats, true);

        assertEquals(CardSettingsMenu.Outcome.SELECT_GAME, sel.outcome);
        assertEquals(targetGame, sel.game);
        assertEquals(expectedSeats, sel.seats);
        assertFalse(menu.isOpen());
        assertEquals("Target ▾", CardSettingsMenu.triggerLabel("Target", menu.isOpen()));

        rules.selectGame(sel.game);
        assertEquals(targetGame, rules.game());
        assertEquals(expectedSeats, rules.seats());
    }

    @Test
    void seatSelectionUpdatesRulesWithoutLeavingBounds() {
        CardSettingsMenu menu = new CardSettingsMenu();
        int dx = 80;
        int dy = 40;
        assertTrue(menu.toggle(CardSettingsMenu.Kind.SEATS, true));
        assertTrue(menu.blocksUnderlyingInput());

        // Select 6 seats in DOU_DIZHU (options: 3, 4, 6 -> index 2)
        CardSettingsMenu.Rect row = menu.rowRect(dx, dy, DOU_DIZHU, 2);
        CardSettingsMenu.Selection sel = menu.handleClick(
                row.x + 8, row.y + 4, 0, dx, dy, DOU_DIZHU, 4, true);

        assertEquals(CardSettingsMenu.Outcome.SELECT_SEATS, sel.outcome);
        assertEquals(6, sel.seats);
        assertFalse(menu.isOpen());
    }

    @Test
    void clickInterceptionAndLayeredEscapeBehaveStrictly() {
        CardSettingsMenu menu = new CardSettingsMenu();
        int dx = 100;
        int dy = 60;

        // Closed menu passes clicks through and does not consume ESC.
        assertFalse(menu.blocksUnderlyingInput());
        assertFalse(menu.onEscape());
        assertEquals(CardSettingsMenu.Outcome.PASS_THROUGH,
                menu.handleClick(dx + 50, dy + 120, 0, dx, dy, UNO, 4, true).outcome);

        // Locked state refuses opening.
        assertFalse(menu.toggle(CardSettingsMenu.Kind.GAME, false));
        assertFalse(menu.isOpen());

        // Open GAME menu and verify clicking outside (over underlying bets/rule area) is intercepted & closes only menu.
        assertTrue(menu.toggle(CardSettingsMenu.Kind.GAME, true));
        assertTrue(menu.blocksUnderlyingInput());
        CardSettingsMenu.Selection outside = menu.handleClick(dx + 50, dy + 219, 0, dx, dy, UNO, 4, true);
        assertEquals(CardSettingsMenu.Outcome.CONSUMED_CLOSE, outside.outcome);
        assertFalse(menu.isOpen());

        // Re-open, click sibling SEATS button -> switches directly to SEATS submenu.
        assertTrue(menu.toggle(CardSettingsMenu.Kind.GAME, true));
        CardSettingsMenu.Rect seatTrigger = CardSettingsMenu.seatButtonRect(dx, dy);
        CardSettingsMenu.Selection switched = menu.handleClick(
                seatTrigger.x + 10, seatTrigger.y + 5, 0, dx, dy, UNO, 4, true);
        assertEquals(CardSettingsMenu.Outcome.CONSUMED_SWITCH, switched.outcome);
        assertEquals(CardSettingsMenu.Kind.SEATS, menu.active());

        // Right-click inside panel is consumed without closing; right-click outside closes without passing through.
        CardSettingsMenu.Rect seatPanel = menu.panelRect(dx, dy, UNO);
        assertEquals(CardSettingsMenu.Outcome.CONSUMED_INSIDE,
                menu.handleClick(seatPanel.x + 4, seatPanel.y + 4, 1, dx, dy, UNO, 4, true).outcome);
        assertTrue(menu.isOpen());

        // ESC closes submenu first, leaving parent screen open; second ESC is not consumed.
        assertTrue(menu.onEscape());
        assertFalse(menu.isOpen());
        assertFalse(menu.onEscape());

        // Close button inside header closes submenu cleanly.
        assertTrue(menu.toggle(CardSettingsMenu.Kind.GAME, true));
        CardSettingsMenu.Rect closeBtn = menu.closeButtonRect(dx, dy, UNO);
        assertEquals(CardSettingsMenu.Outcome.CONSUMED_CLOSE,
                menu.handleClick(closeBtn.x + 2, closeBtn.y + 2, 0, dx, dy, UNO, 4, true).outcome);
        assertFalse(menu.isOpen());
    }

    @Test
    void firstPersonArmLayoutRespectsVanillaProportionsAndAntiOcclusion() {
        int[] widths = {427, 640, 854};
        int[] heights = {240, 360, 480};
        for (int idx = 0; idx < widths.length; idx++) {
            int w = widths[idx];
            int h = heights[idx];
            double aspect = 16.0 / 9.0;

            CardArmLayout.Pose steveLeft = CardArmLayout.leftArm(w, h, aspect, w / 3, h - 30, false);
            CardArmLayout.Pose alexLeft = CardArmLayout.leftArm(w, h, aspect, w / 3, h - 30, true);
            assertEquals(0.375f, steveLeft.armCenterX, 1e-5f);
            assertEquals(0.34375f, alexLeft.armCenterX, 1e-5f);
            assertTrue(steveLeft.tz < -0.95f && steveLeft.tz > -1.15f);
            assertTrue(steveLeft.screenX <= w * 0.42 && steveLeft.screenY >= h * 0.72);

            CardArmLayout.Pose restRight = CardArmLayout.rightArm(w, h, aspect, w / 2, h / 2, 0, 0, 42, false, 0f, 0f, false);
            assertTrue(restRight.screenX >= w * 0.74, "Resting right arm should sit on right side");

            int cardX = w / 3;
            int cardY = h - 90;
            int cardW = 42;
            CardArmLayout.Pose hoverRight = CardArmLayout.rightArm(w, h, aspect, cardX + 20, cardY + 20, cardX, cardY, cardW, true, 0.5f, 0f, true);
            assertEquals(0.34375f, hoverRight.armCenterX, 1e-5f);
            assertTrue(hoverRight.screenX >= cardX + cardW + 24, "Hovering arm must clear card rank/suit corner");

            CardArmLayout.Pose flickRight = CardArmLayout.rightArm(w, h, aspect, cardX + 20, cardY + 20, cardX, cardY, cardW, true, 0f, 1f, false);
            assertTrue(flickRight.tz > hoverRight.tz, "Flick animation should reach forward toward table");
        }
    }
}
