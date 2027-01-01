package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.folios.Action;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.client.FolioWorldProjector.*;

class FolioGeometryTest {
    @Test
    void clickAndJitterDoNotArmAndZoneDropPreservesExactSelection() {
        assertFalse(FolioDrop.moved(0, 0));
        assertFalse(FolioDrop.moved(6, 0));
        assertTrue(FolioDrop.moved(5, 5));
        Action hand = new Action(Action.Kind.PLAY, 0, 4, 1);
        Action gear = new Action(Action.Kind.PLAY, 0, 4, 1, 20, 0);
        List<Action> actions = java.util.Arrays.asList(gear, hand);
        assertSame(hand, FolioDrop.resolve(actions, -1));
        assertSame(gear, FolioDrop.resolve(actions, 20));
        assertNull(FolioDrop.resolve(java.util.Collections.<Action>emptyList(), 20));
    }

    @Test
    void supplyDragOnlySelectsHealing() {
        assertTrue(FolioDrop.supplyHeal(new Action(Action.Kind.SUPPLY, 0, -1, 2, -1, 2)));
        assertTrue(FolioDrop.supplyHeal(new Action(Action.Kind.SUPPLY, 0, -1, 0, -1, 2)));
        assertFalse(FolioDrop.supplyHeal(new Action(Action.Kind.SUPPLY, 0, -1, 0, 1, 2)));
        assertFalse(FolioDrop.supplyHeal(new Action(Action.Kind.SUPPLY, 0, -1, 0, -1, 3)));
    }

    @Test
    void rayHitsPlayerAndShorterRiderButSkipsCameraAndMisses() {
        Vec3d camera = new Vec3d(0, 1, 0);
        Vec3d end = new Vec3d(0, 1, 10);
        Box near = new Box(-0.3, 0, 2, 0.3, 1.3, 2.6);
        Box far = new Box(-0.3, 0, 4, 0.3, 1.8, 4.6);
        assertEquals(4, bodyDistance(near, camera, end), 1e-6);
        assertEquals(16, bodyDistance(far, camera, end), 1e-6);
        assertTrue(Double.isInfinite(bodyDistance(near, camera, new Vec3d(5, 1, 10))));
        assertTrue(Double.isInfinite(bodyDistance(near, near.getCenter(), end)));
    }

    @Test
    void shallowRayHitsRenderedCardInsteadOfOvershootingIntoNextRow() {
        double eye = 1.6D;
        double depth = 2.6D;
        double renderedY = io.github.hiroaaaa.ballsports.card.BoardMotion.SURFACE + 0.007D;
        double hit = depth * (eye - CARD_WORLD_Y) / (eye - renderedY);
        assertEquals(depth, hit, 1e-6);
        assertTrue(Math.abs(depth - hit) < CARD_D / 2);
    }

    @Test
    void fourSeatsHaveSeparatePortraitCardsAndOutwardBottomEdges() {
        List<Box> cards = new ArrayList<Box>();
        for (int seat = 0; seat < 4; seat++) {
            for (int i = -1; i < 7; i++) {
                double w = i < 0 ? HERO_W : CARD_W;
                double d = i < 0 ? HERO_D : CARD_D;
                assertEquals(1.5, d / w, 1e-6);
                double x = i < 0 ? HERO_X : slotX(i < 4, i % 4);
                double z = i < 0 ? HERO_Z : slotZ(i % 4);
                double cx = seatToTableX(seat, x, z);
                double cz = seatToTableZ(seat, x, z);
                double bx = seatToTableX(seat, x, z - d / 2);
                double bz = seatToTableZ(seat, x, z - d / 2);
                double angle = seat * Math.PI / 2;
                assertEquals(d / 2, (bx - cx) * Math.sin(angle) - (bz - cz) * Math.cos(angle), 1e-6);
                double hx = (seat % 2 == 0 ? w : d) / 2;
                double hz = (seat % 2 == 0 ? d : w) / 2;
                Box card = new Box(cx - hx, 0, cz - hz, cx + hx, 1, cz + hz);
                for (Box other : cards) assertFalse(card.intersects(other));
                cards.add(card);
            }
        }
        assertEquals(32, cards.size());
    }
}
