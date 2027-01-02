package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.aeroplane.AirGame;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShapes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import java.net.URL;
import java.net.URLClassLoader;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardColdStartTest {
    @Test void firstShapeUseDoesNotBuildEveryTable() throws Exception {
        // Isolate the cache even when other tests have already queried table shapes.
        String name = CardShapes.class.getName();
        URL classes = CardShapes.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader loader = new URLClassLoader(new URL[]{classes}, getClass().getClassLoader()) {
            @Override protected Class<?> loadClass(String type, boolean resolve) throws ClassNotFoundException {
                return type.equals(name) ? findClass(type) : super.loadClass(type, resolve);
            }
        }) {
            // Vanilla shape classes are already initialized during block registration in game.
            VoxelShapes.empty();
            Direction front = Direction.NORTH;
            long start = System.nanoTime();
            Class<?> shapes = Class.forName(name, true, loader);
            checkBudget("CardShapes", start);
            java.lang.reflect.Field field = shapes.getDeclaredField("CACHE");
            field.setAccessible(true);
            AtomicReferenceArray<?> cache = (AtomicReferenceArray<?>) field.get(null);
            assertEquals(0, populated(cache));
            java.lang.reflect.Method slice = shapes.getDeclaredMethod("slice", CardLayout.class,
                    int.class, Direction.class, int.class, int.class);
            slice.setAccessible(true);
            start = System.nanoTime();
            Object first = slice.invoke(null, CardLayout.SQUARE, 4, front, 0, 0);
            checkBudget("First slice", start);
            assertSame(first, slice.invoke(null, CardLayout.SQUARE, 4, front, 0, 0));
            assertEquals(1, populated(cache));
        }
    }

    private static int populated(AtomicReferenceArray<?> cache) {
        int count = 0;
        for (int i = 0; i < cache.length(); i++) if (cache.get(i) != null) count++;
        return count;
    }

    @Test void firstRoundForEveryGame() {
        for (CardRules.Game game : CardRules.Game.values()) {
            long start = System.nanoTime();
            CardRules rules = new CardRules();
            rules.selectGame(game);
            new CardSeats().clear();
            Random random = new Random(42);
            if (game == CardRules.Game.AEROPLANE) new AirGame().start(15, 0L);
            else if (game == CardRules.Game.MONOPOLY) new Monopoly().start(15, 0L);
            else if (game == CardRules.Game.STARLIGHT) new StarlightParty().start(15, random);
            else if (game == CardRules.Game.SPIRIT_FOLIOS) new FolioTableSession().start(42L, 0L, true);
            else {
                CardRound round = CardRoundTest.round(rules, 1);
                int actor = round.actor();
                new CardAi(rules, round.view(actor), 1, random).decide();
            }
            checkBudget(game.name(), start);
        }
    }

    private static void checkBudget(String name, long start) {
        double ms = (System.nanoTime() - start) / 1_000_000.0;
        System.out.println(name + " cold ms = " + ms);
        // Leave headroom for JVM scheduling and class verification on shared CI runners.
        assertTrue(ms < 500, name + " took " + ms + " ms");
    }
}
