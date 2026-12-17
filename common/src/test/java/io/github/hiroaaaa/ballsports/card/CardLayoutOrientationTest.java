package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-geometry contract tests guaranteeing that viewer-oriented tabletop card groups across
 * 2..6 seats, all observer angles, and 1..12 cards never intersect the center deck exclusion box,
 * stay inside the table felt boundary (clear of seat fans), and face the local observer.
 */
class CardLayoutOrientationTest {

    private static final int[] SEAT_COUNTS = {2, 3, 4, 5, 6};
    private static final int[] CARD_COUNTS = {1, 3, 5, 8, 12};

    @Test
    void allSeatGroupsStayDisjointFromCenterDeckInsideFeltAndAlignedToViewer() {
        for (CardRules.Game game : CardRules.Game.values()) {
            for (int seatCount : SEAT_COUNTS) {
                if (!game.accepts(seatCount)) continue;
                CardLayout layout = game.layout(seatCount);
                boolean dealerMode = layout == CardLayout.DEALER;
                int centerBoardCount = game == CardRules.Game.TEXAS_HOLDEM ? 5
                        : game == CardRules.Game.UNO ? 1 : 0;
                int bottomCount = game == CardRules.Game.DOU_DIZHU ? 3 : 0;

                // Test every seated observer perspective plus diagonal spectator angles
                double[] viewerAngles = new double[seatCount + 4];
                for (int v = 0; v < seatCount; v++) {
                    viewerAngles[v] = layout.angle(v, seatCount);
                }
                viewerAngles[seatCount] = Math.PI * 0.25D;
                viewerAngles[seatCount + 1] = Math.PI * 0.75D;
                viewerAngles[seatCount + 2] = Math.PI * 1.25D;
                viewerAngles[seatCount + 3] = Math.PI * 1.75D;

                for (double viewerAngle : viewerAngles) {
                    CardLayout.CenterTableLayout center = CardLayout.layoutCenter(
                            game, layout, viewerAngle, true, centerBoardCount, bottomCount);
                    assertCenterZoneNonOverlappingAndInsideFelt(layout, center, game + " seats=" + seatCount);

                    double expectedYaw = CardLayout.cardYawForViewer(viewerAngle);
                    for (int seat = 0; seat < seatCount; seat++) {
                        for (int cards : CARD_COUNTS) {
                            CardLayout.SeatCardGroup group = CardLayout.layoutSeatCards(
                                    layout, seat, seatCount, viewerAngle, center, cards, dealerMode);
                            assertEquals(cards, group.cards.size(),
                                    game + " seats=" + seatCount + " seat=" + seat + " cards=" + cards);
                            assertFalse(group.bounds.intersects(center.exclusionBounds),
                                    String.format("%s seats=%d seat=%d cards=%d viewer=%.2f overlapped center exclusion %s vs %s",
                                            game, seatCount, seat, cards, viewerAngle,
                                            fmt(group.bounds), fmt(center.exclusionBounds)));
                            assertFalse(group.bounds.intersects(center.rawBounds),
                                    "Seat group overlapped raw center bounds");

                            for (int c = 0; c < group.cards.size(); c++) {
                                CardLayout.CardSlot slot = group.cards.get(c);
                                assertEquals(expectedYaw, slot.yawRad, 1.0e-6D,
                                        "Card yaw must align with local observer");
                                assertSlotInsideFeltAndClearOfFan(layout, slot,
                                        game + " seats=" + seatCount + " seat=" + seat + " card=" + c);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void landlordOpeningAndCentralPlays() {
        CardRules.Game game = CardRules.Game.DOU_DIZHU;
        for (int seats : SEAT_COUNTS) {
            if (!game.accepts(seats)) continue;
            CardLayout layout = game.layout(seats);
            for (int v = 0; v < seats + 72; v++) {
                double a = v < seats ? layout.angle(v, seats) : v * Math.PI / 36;
                CardLayout.CenterTableLayout opening = CardLayout.layoutCenter(game, layout, a, false, 0, 3);
                assertEquals(3, opening.bottomSlots.size());
                assertTrue(opening.boardSlots.isEmpty());
                for (int count : CARD_COUNTS) {
                    CardLayout.CenterTableLayout play = CardLayout.layoutCenter(game, layout, a, false, count, 0);
                    assertFalse(play.hasDeck);
                    assertTrue(play.bottomSlots.isEmpty());
                    assertEquals(count, play.boardSlots.size());
                    double x = 0, z = 0;
                    for (CardLayout.CardSlot slot : play.boardSlots) {
                        assertEquals(CardLayout.cardYawForViewer(a), slot.yawRad, 1e-6);
                        assertSlotInsideFeltAndClearOfFan(layout, slot, "landlord");
                        x += slot.x;
                        z += slot.z;
                    }
                    assertEquals(0, x, 1e-6);
                    assertEquals(0, z, 1e-6);
                    for (int i = 0; i < seats; i++) {
                        CardLayout.SeatCardGroup hand = CardLayout.layoutSeatCards(layout, i, seats, a, play, 17, false);
                        assertFalse(hand.bounds.intersects(play.rawBounds), "seat " + i + " count " + count + " angle " + a);
                    }
                }
            }
        }
    }

    @Test
    void texasBoardUsesLargerFacesAndClearsChipStacks() {
        for (int seats = 2; seats <= 8; seats++) {
            CardLayout layout = CardRules.Game.TEXAS_HOLDEM.layout(seats);
            for (int viewer = 0; viewer < seats; viewer++) {
                CardLayout.CenterTableLayout center = CardLayout.layoutCenter(CardRules.Game.TEXAS_HOLDEM,
                        layout, layout.angle(viewer, seats), true, 5, 0);
                assertEquals(5, center.boardSlots.size());
                for (CardLayout.CardSlot slot : center.boardSlots) {
                    assertEquals(.225 * 1.60 * .64, slot.width, 1e-6);
                    for (int i = 0; i < seats; i++) {
                        double angle = layout.angle(i, seats);
                        double x = CardDisplay.chipX(layout, i), z = CardDisplay.chipZ(layout, i, layout.radius(angle));
                        double cx = x * Math.cos(angle) - z * Math.sin(angle);
                        double cz = x * Math.sin(angle) + z * Math.cos(angle);
                        assertFalse(obbIntersects(slot.x, slot.z, slot.width * 1.04, slot.depth * 1.04,
                                slot.yawRad, cx, cz, .09, .09, 0));
                    }
                }
            }
        }
    }

    @Test
    void settlementColumnsSeparateNamesCardsAndBalances() {
        for (int seats : SEAT_COUNTS) for (int width : new int[]{320, 426, 640, 960}) {
            for (int height : new int[]{240, 300, 540}) {
                CardDisplay.ResultLayout layout = new CardDisplay.ResultLayout(width, height, seats);
                assertEquals(2 * layout.cardHeight, 3 * layout.cardWidth);
                assertTrue(layout.cardHeight >= 27 && layout.cardHeight <= 33);
                if (height >= 300) assertEquals(33, layout.cardHeight);
                assertTrue(layout.rowHeight >= layout.cardHeight + 6);
                for (int i = 0; i < seats; i++) {
                    int bottom = layout.cardY(i) + layout.cardHeight;
                    assertTrue(bottom + 6 <= layout.cardY(i + 2));
                    assertTrue(bottom + 6 <= layout.tipY);
                    for (int count = 1; count <= 6; count++) for (int score : new int[]{12, 24, 56}) {
                        int start = layout.cardsX(count, score);
                        assertTrue(start >= 32);
                        assertTrue(layout.step(count, score) >= 7);
                        assertTrue(start + (count - 1) * layout.step(count, score) + layout.cardWidth < layout.scoreX(score));
                        assertTrue(layout.scoreX(score) + score <= layout.columnWidth);
                        assertTrue(5 + (i % 2) * (width / 2) + layout.columnWidth < width);
                    }
                }
                assertTrue(layout.tipY + 10 <= layout.balanceY);
                assertTrue(layout.balanceY + 17 < height - 40);
                if (layout.compact) assertEquals(layout.tipY, layout.recentY);
                else assertTrue(layout.balanceY + 17 < layout.recentY && layout.recentY < height - 40);
            }
        }
    }

    @Test
    void spectatorCameraAngleConversionFacesObserverUpright() {
        // Observer at South (+Z) -> angle PI -> cardYaw 0 (card top -Z away from observer)
        double southAngle = CardLayout.viewerAngleFromCameraOffset(0.0D, 3.0D, 0.0D);
        assertEquals(Math.PI, southAngle, 1.0e-6D);
        assertEquals(0.0D, CardLayout.cardYawForViewer(southAngle), 1.0e-6D);

        // Observer at North (-Z) -> angle 0 -> cardYaw PI
        double northAngle = CardLayout.viewerAngleFromCameraOffset(0.0D, -3.0D, Math.PI);
        assertEquals(0.0D, northAngle, 1.0e-6D);
        assertEquals(Math.PI, CardLayout.cardYawForViewer(northAngle), 1.0e-6D);

        // Observer at East (+X) -> angle PI/2 -> cardYaw PI/2
        double eastAngle = CardLayout.viewerAngleFromCameraOffset(3.0D, 0.0D, 0.0D);
        assertEquals(Math.PI * 0.5D, eastAngle, 1.0e-6D);
        assertEquals(Math.PI * 0.5D, CardLayout.cardYawForViewer(eastAngle), 1.0e-6D);
    }

    private static void assertCenterZoneNonOverlappingAndInsideFelt(CardLayout layout,
                                                                    CardLayout.CenterTableLayout center,
                                                                    String label) {
        if (layout == CardLayout.DEALER) {
            return;
        }
        assertSlotsNonOverlapping(center.boardSlots, center.hasDeck, center.deckX, center.deckZ,
                center.deckYawRad, label + " board");
        assertSlotsNonOverlapping(center.bottomSlots, center.hasDeck, center.deckX, center.deckZ,
                center.deckYawRad, label + " bottom");
        for (CardLayout.CardSlot slot : center.boardSlots) {
            assertSlotInsideFeltAndClearOfFan(layout, slot, label + " centerBoard");
        }
        for (CardLayout.CardSlot slot : center.bottomSlots) {
            assertSlotInsideFeltAndClearOfFan(layout, slot, label + " centerBottom");
        }
    }

    private static void assertSlotsNonOverlapping(List<CardLayout.CardSlot> slots,
                                                  boolean hasDeck, double deckX, double deckZ,
                                                  double deckYawRad, String label) {
        for (int i = 0; i < slots.size(); i++) {
            CardLayout.CardSlot a = slots.get(i);
            if (hasDeck) {
                assertFalse(obbIntersects(a.x, a.z, a.width, a.depth, a.yawRad,
                                deckX, deckZ, CardDisplay.STACK_W, CardDisplay.STACK_D, deckYawRad),
                        label + " slot " + i + " overlapped center deck");
            }
            for (int j = i + 1; j < slots.size(); j++) {
                CardLayout.CardSlot b = slots.get(j);
                assertFalse(obbIntersects(a.x, a.z, a.width, a.depth, a.yawRad,
                                b.x, b.z, b.width, b.depth, b.yawRad),
                        label + " slots " + i + " & " + j + " overlapped");
            }
        }
    }

    private static boolean obbIntersects(double ax, double az, double aw, double ad, double ayaw,
                                         double bx, double bz, double bw, double bd, double byaw) {
        double[] uxA = {Math.cos(ayaw), -Math.sin(ayaw)};
        double[] uzA = {Math.sin(ayaw), Math.cos(ayaw)};
        double[] uxB = {Math.cos(byaw), -Math.sin(byaw)};
        double[] uzB = {Math.sin(byaw), Math.cos(byaw)};
        double[] axesX = {uxA[0], uzA[0], uxB[0], uzB[0]};
        double[] axesZ = {uxA[1], uzA[1], uxB[1], uzB[1]};
        double dx = bx - ax;
        double dz = bz - az;
        for (int k = 0; k < 4; k++) {
            double axisX = axesX[k];
            double axisZ = axesZ[k];
            double dist = Math.abs(dx * axisX + dz * axisZ);
            double rA = (aw * 0.5D) * Math.abs(uxA[0] * axisX + uxA[1] * axisZ)
                    + (ad * 0.5D) * Math.abs(uzA[0] * axisX + uzA[1] * axisZ);
            double rB = (bw * 0.5D) * Math.abs(uxB[0] * axisX + uxB[1] * axisZ)
                    + (bd * 0.5D) * Math.abs(uzB[0] * axisX + uzB[1] * axisZ);
            if (dist >= rA + rB - 1.0e-6D) {
                return false;
            }
        }
        return true;
    }

    private static void assertSlotInsideFeltAndClearOfFan(CardLayout layout, CardLayout.CardSlot slot, String label) {
        double hw = slot.width * 0.5D;
        double hd = slot.depth * 0.5D;
        double cos = Math.cos(slot.yawRad);
        double sin = Math.sin(slot.yawRad);
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                double lx = sx * hw;
                double lz = sz * hd;
                double px = slot.x + lx * cos + lz * sin;
                double pz = slot.z - lx * sin + lz * cos;
                double r = Math.hypot(px, pz);
                if (r > 1.0e-6D) {
                    double rim = layout.radius(Math.atan2(px, -pz));
                    assertTrue(r <= 0.94D * rim,
                            String.format("%s corner (%.3f, %.3f) r=%.3f exceeded safe felt %.3f",
                                    label, px, pz, r, 0.94D * rim));
                }
            }
        }
    }

    private static String fmt(CardLayout.Rect2D r) {
        return String.format("[%.3f..%.3f, %.3f..%.3f]", r.minX, r.maxX, r.minZ, r.maxZ);
    }
}
