package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeySpeedPolicy;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyStaminaState;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyStickState;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HockeyStickControlTest {
    @Test void skatingWeavesAcrossTheBladeAndSettlesAtRest() {
        HockeyStickState stick = new HockeyStickState();
        HockeyPhysics.PuckState puck = new HockeyPhysics.PuckState();
        UUID id = UUID.randomUUID();
        puck.u = HockeyStickState.BLADE_LEAD_DIST;
        assertTrue(stick.tryAcquire(id, puck.u, 0, 0, 1, 0, 0));
        double min = 0, max = 0;
        for (int i = 0; i < 65; i++) {
            double u = Math.min(i, 40) * .3;
            assertTrue(stick.updateBladeFollow(puck, u, 0, 0, 0, 1, 0, 0, i));
            puck.u += puck.vu * .05;
            puck.w += puck.vw * .05;
            min = Math.min(min, puck.w);
            max = Math.max(max, puck.w);
            assertTrue(Math.abs(puck.w) <= .18);
        }
        assertTrue(min < -.1 && max > .1);
        assertEquals(0, puck.w, .001);
        assertEquals(12 + HockeyStickState.BLADE_LEAD_DIST, puck.u, .001);
    }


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
    void wristTapIsGentleAndFullChargeRetainsTopSpeed() {
        UUID id = UUID.randomUUID();
        double previous = 0;
        for (int ticks = 0; ticks <= HockeyStickState.WRIST_HOLD_MAX_TICKS; ticks++) {
            HockeyStickState stick = new HockeyStickState();
            HockeyPhysics.PuckState puck = new HockeyPhysics.PuckState();
            assertTrue(stick.tryAcquire(id, .95, 0, .05, 1, 0, 100L));
            float charge = ticks / (float) HockeyStickState.WRIST_HOLD_MAX_TICKS;
            assertTrue(stick.executeShot(id, false, charge, 1, 0, 0, puck, 100L));
            assertTrue(puck.speed() > previous);
            if (ticks <= 1) assertTrue(puck.speed() < 7);
            previous = puck.speed();
        }
        assertEquals(32, previous, 1e-5);
    }

    @Test
    void slapshotAndWristShotReleaseStraightAlongLookVectorWithoutSweepBias() {
        UUID id = UUID.randomUUID();
        double[] angles = new double[]{0.0, 0.35, -0.7, 2.1};
        for (int i = 0; i < angles.length; i++) {
            double fu = Math.cos(angles[i]);
            double fw = Math.sin(angles[i]);
            for (boolean slap : new boolean[]{false, true}) {
                HockeyStickState stick = new HockeyStickState();
                HockeyPhysics.PuckState puck = new HockeyPhysics.PuckState();
                assertTrue(stick.tryAcquire(id, fu * 0.95, fw * 0.95, 0.05, fu, fw, 50L));
                assertTrue(stick.executeShot(id, slap, 0.85F, fu, fw, 0.0, puck, 50L));
                double horiz = Math.hypot(puck.vu, puck.vw);
                assertTrue(horiz > 10.0);
                assertEquals(fu, puck.vu / horiz, 1.0e-5, "Shot must launch strictly along look u");
                assertEquals(fw, puck.vw / horiz, 1.0e-5, "Shot must launch strictly along look w");
            }
        }
    }

    @Test
    void wristSlapshotPassSaucerDekeAndPokeCheckBehaveWithinSpec() {
        UUID attacker = UUID.randomUUID();
        UUID defender = UUID.randomUUID();
        HockeyStickState st = new HockeyStickState();
        HockeyPhysics.PuckState puck = new HockeyPhysics.PuckState();
        puck.setPosition(0.95, 0.045, 0.0);

        // Wrist shot (flat, 5..32 m/s)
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

    @Test
    void speedPolicyProtectsPotionsAndDifferentiatesWStrafeAndBurst() {
        // Speed I apply / protect / clear rules
        assertTrue(HockeySpeedPolicy.shouldApplySpeed(true, false, -1, 0, false));
        assertFalse(HockeySpeedPolicy.shouldApplySpeed(true, true, 1, 20, false)); // preserve Speed II+
        assertFalse(HockeySpeedPolicy.shouldApplySpeed(true, true, 0, 120, false)); // preserve longer potion
        assertFalse(HockeySpeedPolicy.shouldApplySpeed(true, true, 0, 20, true)); // preserve particle potion
        assertTrue(HockeySpeedPolicy.shouldApplySpeed(true, true, 0, 18, false)); // refresh our own short Speed I
        assertTrue(HockeySpeedPolicy.shouldClearManagedSpeed(false, true, true, 0, 25, false));
        assertFalse(HockeySpeedPolicy.shouldClearManagedSpeed(false, true, true, 1, 25, false));
        assertFalse(HockeySpeedPolicy.shouldClearManagedSpeed(false, true, true, 0, 25, true));

        // Facing +Z (fx=0, fz=1) -> right (D) is (-1, 0)
        double[] out = new double[2];
        double vx = 0.0, vz = 0.0;
        for (int i = 0; i < 30; i++) {
            HockeySpeedPolicy.computeDirectionalSkateVelocity(vx, vz, 0.0, 1.0, 1.0F, 0.0F, false, out);
            vx = out[0]; vz = out[1];
        }
        double normalW = vz * 20.0;
        assertTrue(normalW >= 6.6 && normalW <= 6.9, "normal W speed out of range: " + normalW);

        // Sprint + W burst
        for (int i = 0; i < 30; i++) {
            HockeySpeedPolicy.computeDirectionalSkateVelocity(vx, vz, 0.0, 1.0, 1.0F, 0.0F, true, out);
            vx = out[0]; vz = out[1];
        }
        double burstW = vz * 20.0;
        assertTrue(burstW >= 8.3 && burstW <= 8.8, "burst W speed out of range: " + burstW);

        // Lateral A/D speed capped well below W forward speed (simulate vanilla Speed I pulling sideways to 5.2 m/s)
        HockeySpeedPolicy.computeDirectionalSkateVelocity(-0.26, 0.0, 0.0, 1.0, 0.0F, 1.0F, false, out);
        double strafeAfter = Math.abs(out[0]) * 20.0;
        assertTrue(strafeAfter < 5.2 && strafeAfter >= 4.2, "strafe should be damped toward 4.5 m/s, got " + strafeAfter);
        for (int i = 0; i < 20; i++) {
            HockeySpeedPolicy.computeDirectionalSkateVelocity(out[0], out[1], 0.0, 1.0, 0.0F, 1.0F, false, out);
        }
        assertTrue(Math.abs(out[0]) * 20.0 <= 4.55, "steady strafe must stay capped at ~4.5 m/s");

        // Diagonal W+D: forward accelerates fast while lateral component stays controlled
        vx = -0.35; vz = 0.0;
        for (int i = 0; i < 25; i++) {
            HockeySpeedPolicy.computeDirectionalSkateVelocity(vx, vz, 0.0, 1.0, 1.0F, 1.0F, false, out);
            vx = out[0]; vz = out[1];
        }
        assertTrue(vz * 20.0 >= 6.6, "diagonal W+D forward should accelerate normally");
        assertTrue(Math.abs(vx) * 20.0 <= 4.55, "diagonal W+D lateral must stay capped");
    }

    @Test
    void staminaDrainsDelaysRefillsLocksUntil20PercentAndSupportsUnlimitedMode() {
        HockeyStaminaState s = new HockeyStaminaState();
        int burstTicks = 0;
        while (s.tick(true, true)) {
            burstTicks++;
            if (burstTicks > 200) fail("stamina failed to drain");
        }
        // ~4.0s continuous burst (80 ticks total drain -> 79 allowed ticks + 1 exhausting tick)
        assertTrue(burstTicks >= 70 && burstTicks <= 85, "expected ~4s continuous burst, got ticks=" + burstTicks);
        assertTrue(s.isExhaustedLocked());
        assertEquals(0.0, s.stamina(), 1.0e-6);
        assertEquals(1.0F, s.hudAlpha(), 1.0e-6);

        // Micro-tap while exhausted stays locked and stays at 0 during recovery delay
        assertFalse(s.tick(true, true));
        for (int i = 0; i < HockeyStaminaState.RECOVER_DELAY_TICKS - 1; i++) {
            assertFalse(s.tick(false, true));
        }
        assertEquals(0.0, s.stamina(), 1.0e-6);

        // After delay, recovers smoothly but stays locked until >= 20%
        int unlockTicks = 0;
        while (s.isExhaustedLocked()) {
            assertFalse(s.tick(true, true));
            unlockTicks++;
            if (unlockTicks > 100) fail("stamina stayed locked forever");
        }
        assertTrue(s.stamina() >= HockeyStaminaState.EXHAUSTED_UNLOCK_THRESHOLD);
        assertTrue(s.tick(true, true), "burst should unlock once stamina >= 20%");

        // Full idle refill triggers smooth HUD fade-out
        for (int i = 0; i < 160; i++) {
            s.tick(false, true);
        }
        assertEquals(100.0, s.stamina(), 1.0e-6);
        assertEquals(0.0F, s.hudAlpha(), 1.0e-6);

        // Unlimited mode (/hockey stamina off) always allows burst at 100%
        for (int i = 0; i < 120; i++) {
            assertTrue(s.tick(true, false));
        }
        assertEquals(100.0, s.stamina(), 1.0e-6);
        assertFalse(s.isExhaustedLocked());
    }
}
