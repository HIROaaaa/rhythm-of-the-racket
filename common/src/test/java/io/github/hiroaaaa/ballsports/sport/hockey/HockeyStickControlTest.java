package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyStickState;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HockeyStickControlTest {

    @Test
    void normalizedForwardConeBlocksBehindBackMagnetismAndCooldownPreventsOscillation() {
        UUID player = UUID.randomUUID();
        HockeyStickState st = new HockeyStickState();
        HockeyPhysics.PuckState puck = new HockeyPhysics.PuckState();

        // Behind player (-1, 0) while facing (+1, 0) -> MUST NOT snap!
        assertFalse(st.tryAcquire(player, -1.0, 0.0, 0.05, 1.0, 0.0, 10L));
        // Perpendicular (0, 1.0) at 90° > 75° -> MUST NOT snap!
        assertFalse(st.tryAcquire(player, 0.0, 1.0, 0.05, 1.0, 0.0, 10L));
        // In front inside cone -> acquires cleanly!
        assertTrue(st.tryAcquire(player, 0.9, 0.2, 0.05, 1.0, 0.0, 10L));
        assertEquals(player, st.carrierId());

        // Player whips around 180° -> puck is now behind body, MUST detach with cooldown!
        puck.setPosition(0.9, 0.045, 0.2);
        assertFalse(st.updateBladeFollow(puck, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 0.05, 12L));
        assertNull(st.carrierId());

        // Immediate re-acquire attempt during cooldown must stay blocked
        assertFalse(st.tryAcquire(player, -0.9, 0.0, 0.05, -1.0, 0.0, 15L));
        // After cooldown expires -> can acquire cleanly again
        assertTrue(st.tryAcquire(player, -0.9, 0.0, 0.05, -1.0, 0.0, 22L));
    }

    @Test
    void wristSlapshotPassSaucerDekeAndPokeCheckBehaveWithinSpec() {
        UUID attacker = UUID.randomUUID();
        UUID defender = UUID.randomUUID();
        HockeyStickState st = new HockeyStickState();
        HockeyPhysics.PuckState puck = new HockeyPhysics.PuckState();
        puck.setPosition(0.95, 0.045, 0.0);

        // Wrist shot (flat, 22..32 m/s)
        assertTrue(st.tryAcquire(attacker, 0.95, 0.0, 0.05, 1.0, 0.0, 100L));
        assertTrue(st.executeShot(attacker, false, 0.5F, 1.0, 0.0, 0.0, puck, 100L));
        double wristSpd = puck.speed();
        assertTrue(wristSpd >= HockeyStickState.WRIST_MIN_SPEED && wristSpd <= HockeyStickState.WRIST_MAX_SPEED,
                "wrist speed out of range: " + wristSpd);
        assertTrue(puck.vy < 0.8, "wrist shot should hug ice when looking level");

        // Full charge slapshot (34..51 m/s, strictly below 55 m/s CCD limit, lifted on upward pitch)
        assertTrue(st.tryAcquire(attacker, 0.95, 0.0, 0.05, 1.0, 0.0, 120L));
        assertTrue(st.executeShot(attacker, true, 1.0F, 1.0, 0.0, -20.0, puck, 120L));
        double slapSpd = puck.speed();
        assertTrue(slapSpd >= 49.0 && slapSpd < HockeyPhysics.MAX_SPEED, "slap speed out of range: " + slapSpd);
        assertTrue(puck.vy > 8.0, "raised slapshot looking up should lift off the ice");

        // Flat bank pass
        assertTrue(st.tryAcquire(attacker, 0.95, 0.0, 0.05, 1.0, 0.0, 140L));
        assertTrue(st.executePass(attacker, false, 0.6F, 1.0, 0.0, 0.0, puck, 140L));
        assertTrue(puck.speed() >= HockeyStickState.PASS_MIN_SPEED && puck.speed() <= HockeyStickState.PASS_MAX_SPEED);
        assertEquals(0.0, puck.vy, 1.0e-6);

        // Saucer pass (triggered by upward pitch <= -18° even without long hold)
        assertTrue(st.tryAcquire(attacker, 0.95, 0.0, 0.05, 1.0, 0.0, 160L));
        assertTrue(st.executePass(attacker, false, 0.5F, 1.0, 0.0, -22.0, puck, 160L));
        assertTrue(puck.vy > 4.0, "saucer pass should arc over sticks");
        assertFalse(puck.onIce);

        // Deke / Toe-Drag with cooldown
        puck.setPosition(0.95, 0.045, 0.0);
        puck.setVelocity(0.0, 0.0, 0.0);
        assertTrue(st.tryAcquire(attacker, 0.95, 0.0, 0.05, 1.0, 0.0, 180L));
        int side1 = st.executeDeke(attacker, 1, 1.0, 0.0, puck, 180L);
        assertEquals(1, side1);
        assertTrue(puck.w > 0.5, "right deke should shift puck laterally along +w");
        assertEquals(0, st.executeDeke(attacker, -1, 1.0, 0.0, puck, 185L), "deke must respect 16-tick cooldown");
        int side2 = st.executeDeke(attacker, 0, 1.0, 0.0, puck, 200L);
        assertEquals(-1, side2, "alternating deke should drag opposite side after cooldown");

        // Poke Check strips opponent carrier inside 1.8m cone and respects 22-tick cooldown
        assertEquals(attacker, st.carrierId());
        assertTrue(st.executePokeCheck(defender, 1.2, 0.0, 0.05, 1.0, 0.0, puck, 210L));
        assertNull(st.carrierId(), "poke check must dislodge opponent carrier");
        assertEquals(HockeyStickState.POKE_IMPULSE_SPEED, puck.vu, 1.0e-5);
        // Attacker temporarily locked out after being stripped
        assertFalse(st.tryAcquire(attacker, 0.9, 0.0, 0.05, 1.0, 0.0, 215L));
        // Defender cannot spam poke during 22-tick cooldown
        assertFalse(st.executePokeCheck(defender, 1.0, 0.0, 0.05, 1.0, 0.0, puck, 220L));
    }

    @Test
    void hockeyStopDampingAppliesSmoothlyOnlyWhenSneakingOnHockeyIce() {
        double[] out = new double[2];
        // Sneaking on HockeyIceBlock slows horizontally cleanly
        HockeyPhysics.applyHockeyStopDamping(0.40, 0.30, true, true, out);
        double before = Math.hypot(0.40, 0.30);
        double after = Math.hypot(out[0], out[1]);
        assertTrue(after < before && after > 0.0, "hockey stop should smoothly brake player");
        assertEquals(before * HockeyPhysics.HOCKEY_STOP_BRAKE_FACTOR, after, 1.0e-6);

        // Non-sneaking or off HockeyIceBlock leaves velocity untouched
        HockeyPhysics.applyHockeyStopDamping(0.40, 0.30, false, true, out);
        assertEquals(0.40, out[0], 1.0e-9);
        assertEquals(0.30, out[1], 1.0e-9);
        HockeyPhysics.applyHockeyStopDamping(0.40, 0.30, true, false, out);
        assertEquals(0.40, out[0], 1.0e-9);
        assertEquals(0.30, out[1], 1.0e-9);
    }
}
