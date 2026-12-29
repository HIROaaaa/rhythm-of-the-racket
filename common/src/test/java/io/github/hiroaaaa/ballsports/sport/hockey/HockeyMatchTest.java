package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient;
import io.github.hiroaaaa.ballsports.sport.hockey.core.*;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.*;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import org.junit.jupiter.api.Test;

import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HockeyMatchTest {
    private static HockeyMatchState game() {
        Skater[] players = new Skater[6];
        for (int i = 0; i < 6; i++) players[i] = new Skater(new UUID(0, i), i < 3 ? -1 : 1,
                Role.values()[i % 3], true, 1);
        HockeyMatchState game = new HockeyMatchState(players, 2, 123, new HockeyStickState(), new HockeyPhysics.PuckState());
        game.faceoff();
        return game;
    }

    @Test void faceoffAndScoring() {
        HockeyMatchState game = game();
        assertTrue(game.players[0].u < -HockeyStickState.ACQUIRE_DIST);
        assertEquals(-game.players[0].u, game.players[3].u);
        assertTrue(game.players[1].u < -6);
        assertTrue(HockeyGoalkeeperController.crease(game.players[5]));
        for (int goal = 1; goal <= 2; goal++) {
            for (int i = 60; i > 0; i--) {
                assertEquals(i, game.remaining);
                assertFalse(game.allows(game.players[0].id));
                assertEquals(i == 1, game.advance());
            }
            assertEquals(1.4, game.puck.y);
            assertFalse(game.puck.onIce);
            assertTrue(game.allows(game.players[0].id));
            assertFalse(game.allows(new UUID(99,99)));
            game.goal(1);
            game.goal(-1);
            assertEquals(goal, game.red);
            assertEquals(0, game.blue);
            for (int i = 0; i < HockeyMatchState.PAUSE; i++) {
                assertEquals(Phase.GOAL, game.phase);
                assertFalse(game.advance());
            }
        }
        assertEquals(Phase.FINISHED, game.phase);
    }

    @Test void manualSlotsAndUnavailableMembers() {
        UUID player = new UUID(1,1), a = new UUID(2,2), b = new UUID(3,3);
        List<UUID> ids = Arrays.asList(a, b, player);
        Set<UUID> humans = Collections.singleton(player);
        Set<UUID> online = new HashSet<>(ids);
        Map<String, UUID> manual = Collections.singletonMap("GK", player);
        assertNull(HockeyMatchState.lineup(ids, manual, humans, Collections.emptySet()));
        assertNull(HockeyMatchState.lineup(Arrays.asList(a,b,player,a), manual, humans, online));
        assertArrayEquals(new UUID[]{a,b,player}, HockeyMatchState.lineup(ids, manual, humans, online));
        assertArrayEquals(new UUID[]{player,b,a}, HockeyMatchState.lineup(ids, Collections.singletonMap("GK", a), humans, online));
    }

    @Test void consecutiveReleasesHaveIndependentCooldowns() {
        HockeyStickState stick = new HockeyStickState();
        UUID g = new UUID(0, 3), f = new UUID(0, 1);
        assertTrue(stick.catchGlove(g, 1));
        assertTrue(stick.executePass(g, false, 1, 1, 0, 0, new HockeyPhysics.PuckState(), 3));
        assertTrue(stick.tryAcquire(f, 1, 0, .045, 1, 0, 5));
        assertTrue(stick.executeShot(f, true, 1, 1, 0, 0, new HockeyPhysics.PuckState(), 5));
        assertFalse(stick.canAcquire(g, 6));
        assertFalse(stick.canAcquire(f, 6));
    }

    @Test void matchStaminaIsMandatoryAndOnlyLiveParticipantsCanSprint() {
        HockeyMatchState game = game();
        UUID id = game.players[0].id;
        assertFalse(game.burst(id, true));
        while (!game.advance()) assertEquals(Phase.FACEOFF, game.phase);
        assertFalse(game.burst(new UUID(88,88), true));
        assertTrue(game.burst(id, true));
        for (int i = 0; i < 90; i++) game.burst(id, true);
        assertFalse(game.burst(id, true));
        assertTrue(game.players[0].stamina.isExhaustedLocked());
    }

    @Test void playerGloveAndOutlet() {
        for (boolean shot : new boolean[]{false,true}) {
            HockeyMatchState game = game();
            Skater p = game.players[5];
            HockeyGoalkeeperController gk = new HockeyGoalkeeperController(game);
            game.puck.setPosition(15.97,.8,.10);
            game.puck.setVelocity(25,0,0);
            assertTrue(gk.intercept(game.puck,.005));
            assertEquals(p.id, game.stick.carrierId());
            assertEquals(12, game.protectedTicks);
            if (shot) assertTrue(game.stick.executeShot(p.id,false,.8F,-1,0,0,game.puck,1));
            else assertTrue(game.stick.executePass(p.id,false,.5F,-1,0,0,game.puck,1));
            assertFalse(game.stick.canAcquire(p.id,8));
            assertTrue(game.stick.canAcquire(p.id,9));
        }
    }

    @Test void lowDeflectionAndCreaseBoundary() {
        HockeyMatchState game = game();
        Skater g = game.players[2];
        g.crouch = true;
        game.puck.setPosition(-15.95,.045,-.42);
        game.puck.setVelocity(-55,0,0);
        HockeyGoalkeeperController keeper = new HockeyGoalkeeperController(game);
        assertTrue(keeper.intercept(game.puck,.002));
        assertTrue(game.puck.vu > 0 && game.puck.vw < -game.puck.vu);
        assertNull(game.stick.carrierId());
        g.u = -17;
        assertFalse(HockeyGoalkeeperController.crease(g));
    }

    @Test void puckRecycleBoundaryAndMatchHudLifecycle() {
        // Free / builder pucks can be recycled when sneaking without a stick, never during active 3v3 match
        assertTrue(HockeyPuckEntity.canRecycle(false, true, false));
        assertFalse(HockeyPuckEntity.canRecycle(true, true, false));
        assertFalse(HockeyPuckEntity.canRecycle(false, false, false));
        assertFalse(HockeyPuckEntity.canRecycle(false, true, true));

        // Match HUD state transitions cleanly and auto-expires after leaving range or finished linger
        HockeyClient.MatchHudState hud = new HockeyClient.MatchHudState();
        assertFalse(hud.active);
        hud.apply(true, 2, 1, 5, (byte) Phase.LIVE.ordinal());
        assertTrue(hud.active);
        assertEquals(2, hud.red);
        assertEquals(1, hud.blue);
        assertEquals(5, hud.target);
        assertEquals(Phase.LIVE.ordinal(), hud.phaseOrd);
        for (int i = 0; i < 40; i++) hud.tick();
        assertFalse(hud.active, "HUD must hide after heartbeat stops (leaving rink)");

        hud.apply(true, 5, 3, 5, (byte) Phase.FINISHED.ordinal());
        assertTrue(hud.active);
        hud.apply(false, 5, 3, 5, (byte) Phase.FINISHED.ordinal());
        assertTrue(hud.active, "Final score lingers briefly after finish");
        for (int i = 0; i < 65; i++) hud.tick();
        assertFalse(hud.active);
    }
}
