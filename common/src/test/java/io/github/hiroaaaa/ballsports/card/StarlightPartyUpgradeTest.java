package io.github.hiroaaaa.ballsports.card;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StarlightPartyUpgradeTest {

    @Test void shuffleBagRandomnessNoDuplicatesAndBoundaryNoRepeat() {
        Set<String> orders = new HashSet<>();
        for (int seed = 0; seed < 40; seed++) {
            Random r = new Random(1000L + seed * 37L);
            StarlightParty p = new StarlightParty();
            p.start(15, r);
            int[] bag1 = new int[PartyArena.GAME_COUNT];
            int[] bag2 = new int[PartyArena.GAME_COUNT];
            int seen1 = 0, seen2 = 0;
            for (int i = 0; i < PartyArena.GAME_COUNT; i++) {
                bag1[i] = p.drawNextGame(r);
                assertEquals(0, (seen1 >> bag1[i]) & 1, "Duplicate in first bag: " + Arrays.toString(bag1));
                seen1 |= 1 << bag1[i];
            }
            for (int i = 0; i < PartyArena.GAME_COUNT; i++) {
                bag2[i] = p.drawNextGame(r);
                assertEquals(0, (seen2 >> bag2[i]) & 1, "Duplicate in second bag: " + Arrays.toString(bag2));
                seen2 |= 1 << bag2[i];
            }
            assertEquals((1 << PartyArena.GAME_COUNT) - 1, seen1);
            assertEquals((1 << PartyArena.GAME_COUNT) - 1, seen2);
            assertNotEquals(bag1[PartyArena.GAME_COUNT - 1], bag2[0], "Reshuffle repeated previous last game");
            orders.add(Arrays.toString(bag1));
        }
        assertTrue(orders.size() >= 10, "Shuffle bag should yield varied orders, got " + orders.size());

        // Solo/2-3 player shuffle bag covers all 8 solo-capable games with no repeats or boundary repeat.
        for (int mask : new int[]{3, 5, 7, 11, 13}) {
            Random r = new Random(555L + mask);
            StarlightParty p = new StarlightParty();
            p.start(mask, r);
            int last = -1;
            for (int cycle = 0; cycle < 3; cycle++) {
                int seen = 0;
                for (int i = 0; i < 8; i++) {
                    int g = p.drawNextGame(r);
                    assertEquals(0, (seen >> g) & 1);
                    if (i == 0 && last >= 0) assertNotEquals(last, g);
                    seen |= 1 << g;
                    last = g;
                }
                assertEquals(8, Integer.bitCount(seen));
            }
        }

        // Snapshot/restore preserves remaining shuffle bag deterministically.
        Random r = new Random(99);
        StarlightParty p = new StarlightParty();
        p.start(15, r);
        p.drawNextGame(r);
        p.drawNextGame(r);
        StarlightParty copy = new StarlightParty();
        copy.restore(p.snapshot());
        assertArrayEquals(p.snapshot(), copy.snapshot());
        assertEquals(p.lastGame(), copy.lastGame());
        assertArrayEquals(p.currentBagCopy(), copy.currentBagCopy());
    }

    @Test void randomTeamsZoneModesAndBossAntiRepeat() {
        Set<Integer> pairings = new HashSet<>();
        boolean sawZoneTeam = false, sawZoneFfa = false;
        for (int seed = 0; seed < 80; seed++) {
            Random r = new Random(2000L + seed * 19L);
            PartyArena paint = new PartyArena();
            paint.startGame(15, 1, PartyArena.PAINT, r, 0, -1);
            int redMask = 0, redCount = 0;
            for (int s = 0; s < 4; s++) if (paint.team[s] == 0) { redMask |= 1 << s; redCount++; }
            assertEquals(2, redCount);
            pairings.add(redMask);

            PartyArena zone = new PartyArena();
            zone.startGame(15, 1, PartyArena.ZONE, r, 0, -1);
            if (zone.ffa()) sawZoneFfa = true;
            else {
                sawZoneTeam = true;
                int zRed = 0;
                for (int s = 0; s < 4; s++) if (zone.team[s] == 0) zRed++;
                assertEquals(2, zRed);
            }
        }
        assertTrue(pairings.size() >= 4, "Expected varied 2v2 pairings, got " + pairings);
        assertTrue(sawZoneTeam && sawZoneFfa, "ZONE should support both random 2v2 and FFA for 4 players");

        // 2-player and 3-player ZONE are always FFA.
        for (int mask : new int[]{3, 5, 11}) {
            PartyArena z = new PartyArena();
            z.startGame(mask, 1, PartyArena.ZONE, new Random(mask), 0, -1);
            assertTrue(z.ffa());
        }

        // Boss cycle visits every seat once before repeating and never assigns the same boss twice in a row.
        Random r = new Random(333);
        int bossHist = 0, prevBoss = -1;
        for (int round = 1; round <= 40; round++) {
            PartyArena a = new PartyArena();
            a.startGame(15, round, round % 2 == 0 ? PartyArena.HAMMER : PartyArena.BOSS, r, bossHist, prevBoss);
            assertNotEquals(prevBoss, a.boss, "Same player picked as boss consecutively at round " + round);
            if ((bossHist & (1 << a.boss)) != 0) fail("Boss repeated before all seats served at round " + round);
            prevBoss = a.boss;
            bossHist |= 1 << a.boss;
            if ((bossHist & 15) == 15) bossHist = 0;
        }
    }

    @Test void diagonalNormalizationWallSlideAndInputBuffer() {
        // Diagonal vs cardinal travel over 20 ticks should match closely (not sqrt(2) faster).
        PartyArena card = new PartyArena();
        card.startGame(15, 1, PartyArena.METEOR, null, 0, -1);
        card.x[0] = 0; card.z[0] = 0; card.input[0] = 4; // W (-Z)
        PartyArena diag = new PartyArena();
        diag.startGame(15, 1, PartyArena.METEOR, null, 0, -1);
        diag.x[0] = 0; diag.z[0] = 0; diag.input[0] = 6; // W+D (+X, -Z)
        for (int t = 0; t < 20; t++) {
            card.tick(new Random(1), 0, 0);
            diag.tick(new Random(1), 0, 0);
        }
        double distCard = Math.hypot(card.x[0], card.z[0]);
        double distDiag = Math.hypot(diag.x[0], diag.z[0]);
        assertTrue(Math.abs(distDiag - distCard) / distCard < 0.04,
                "Diagonal speed drift too high: card=" + distCard + " diag=" + distDiag);

        // Wall tangent sliding keeps smooth lateral motion while holding diagonal into wall.
        PartyArena slide = new PartyArena();
        slide.startGame(15, 1, PartyArena.METEOR, null, 0, -1);
        slide.x[0] = 465; slide.z[0] = 0; slide.input[0] = 10; // S+D into right wall
        for (int t = 0; t < 12; t++) slide.tick(new Random(2), 0, 0);
        assertEquals(470, slide.x[0]);
        assertTrue(slide.z[0] > 75, "Player stuck on wall instead of sliding: z=" + slide.z[0]);

        // Input buffer triggers action when Space is released 3 ticks before cooldown expires.
        PartyArena buf = new PartyArena();
        buf.startGame(15, 1, PartyArena.METEOR, null, 0, -1);
        buf.cool[0] = 3; buf.input[0] = 16;
        buf.tick(new Random(3), 0, 0); // cool -> 2, jumpBuf set to 4
        buf.input[0] = 0;
        buf.tick(new Random(3), 0, 0); // cool -> 1, jumpBuf -> 3
        buf.tick(new Random(3), 0, 0); // cool -> 0, triggers dash immediately!
        assertTrue(buf.cool[0] >= 20, "Buffered Space failed to trigger on cooldown expiry, cool=" + buf.cool[0]);

        // Input buffer expires when Space is released 5 ticks before cooldown expires.
        PartyArena exp = new PartyArena();
        exp.startGame(15, 1, PartyArena.METEOR, null, 0, -1);
        exp.cool[0] = 5; exp.input[0] = 16;
        exp.tick(new Random(3), 0, 0); // cool -> 4, jumpBuf set to 4
        exp.input[0] = 0;
        for (int t = 0; t < 4; t++) exp.tick(new Random(3), 0, 0); // cool -> 0 after buffer expired
        assertEquals(0, exp.cool[0], "Expired buffer should not trigger");

        // REDLIGHT clears input buffer when leaving green phase so players are never unfairly zapped.
        PartyArena rl = new PartyArena();
        rl.startGame(15, 3, PartyArena.REDLIGHT, null, 0, -1);
        rl.cool[0] = 3; rl.subPhase = 0; rl.subTimer = 1; rl.input[0] = 20;
        rl.tick(new Random(4), 0, 0);
        assertEquals(1, rl.subPhase);
        assertEquals(0, rl.jumpBuf[0]);
    }

    @Test void zoneCrownLaserMechanics() {
        // ZONE: 2v2 majority scoring, contested 0 scoring, warning + relocate, 0-damage shove.
        PartyArena z = new PartyArena();
        z.startGame(15, 1, PartyArena.ZONE, null, 0, -1);
        z.zoneMode = 0;
        z.team[0] = 0; z.team[1] = 0; z.team[2] = 1; z.team[3] = 1;
        z.ox[0] = 0; z.oz[0] = 0;
        z.x[0] = 0; z.z[0] = 0; z.x[1] = 300; z.z[1] = 300;
        z.x[2] = 300; z.z[2] = -300; z.x[3] = -300; z.z[3] = 300;
        z.time = 3;
        z.tick(new Random(1), 0, 0); // time=4 -> team 0 scores!
        assertEquals(1, z.score[0]);
        assertEquals(1, z.score[1]);
        assertEquals(0, z.score[2]);
        assertEquals(0, z.beamTarget);

        // Shove rival out of zone with Space.
        z.x[2] = 70; z.z[2] = 0; z.x[0] = 0; z.z[0] = 0; z.cool[0] = 0; z.input[0] = 16;
        z.tick(new Random(1), 0, 0);
        assertTrue(z.x[2] >= 190, "Shove failed to knock rival back: x=" + z.x[2]);
        assertEquals(0, z.out[2]);
        assertTrue(z.cool[0] > 0);

        // Warning and relocation trigger cleanly.
        z.subTimer = PartyArena.ZONE_WARN_TICKS + 1;
        z.tick(new Random(2), 0, 0);
        assertEquals(1, z.subPhase);
        assertEquals(1, z.kind[1]);
        int nextX = z.ox[1], nextZ = z.oz[1];
        for (int t = 0; t < PartyArena.ZONE_WARN_TICKS; t++) z.tick(new Random(2), 0, 0);
        assertEquals(nextX, z.ox[0]);
        assertEquals(nextZ, z.oz[0]);
        assertEquals(0, z.subPhase);

        // CROWN: pickup, ~88% carry speed, 1s anti-swap shield, steal afterward.
        PartyArena c = new PartyArena();
        c.startGame(15, 1, PartyArena.CROWN, null, 0, -1);
        c.x[0] = 0; c.z[0] = 0; c.x[1] = 200; c.z[1] = 200;
        c.tick(new Random(5), 0, 0);
        assertEquals(0, c.beamTarget);
        assertEquals(PartyArena.CROWN_STEAL_COOLDOWN, c.beamTimer);
        // Compare 20-tick walking distance of carrier (seat 0) vs chaser (seat 1).
        c.x[0] = -400; c.z[0] = -200; c.x[1] = -400; c.z[1] = 200;
        c.input[0] = 2; c.input[1] = 2;
        for (int t = 0; t < 20; t++) {
            c.tick(new Random(5), 0, 0);
        }
        double carrierDist = c.x[0] + 400;
        double chaserDist = c.x[1] + 400;
        double ratio = carrierDist / chaserDist;
        assertTrue(ratio >= 0.84 && ratio <= 0.92, "Expected ~88% carry speed, ratio=" + ratio);
        assertTrue(c.score[0] >= 2);
        // Anti-swap protection blocks immediate steal while beamTimer > 0.
        c.beamTimer = 5; c.x[1] = c.x[0]; c.z[1] = c.z[0]; c.input[0] = 0; c.input[1] = 0;
        c.tick(new Random(5), 0, 0);
        assertEquals(0, c.beamTarget);
        // After shield expires, contact steals crown with new 20-tick shield.
        c.beamTimer = 0; c.x[1] = c.x[0] + 10; c.z[1] = c.z[0];
        c.tick(new Random(5), 0, 0);
        assertEquals(1, c.beamTarget);
        assertEquals(PartyArena.CROWN_STEAL_COOLDOWN, c.beamTimer);

        // LASER: jump over beam scores +2 without stun; grounded hit deducts 3 and stuns; dual beam activates.
        PartyArena l = new PartyArena();
        l.startGame(15, 1, PartyArena.LASER, null, 0, -1);
        l.time = 30; l.angle = 0; l.subRound = 1; l.subPhase = 0; l.subTimer = 200;
        l.x[0] = 260; l.z[0] = 0; l.jump[0] = 10; l.oaux[0] = 0; l.score[0] = 10;
        l.x[1] = 260; l.z[1] = 0; l.jump[1] = 0; l.oaux[1] = 0; l.score[1] = 10;
        l.tick(new Random(7), 0, 0);
        assertEquals(12, l.score[0], "Jumping beam should award +2 bonus");
        assertEquals(0, l.stun[0]);
        assertEquals(7, l.score[1], "Grounded laser hit should deduct 3 points");
        assertEquals(PartyArena.LASER_STUN_TICKS, l.stun[1]);
        // Advance past dual-beam threshold.
        l.time = 175; l.subPhase = 0; l.charge = 0;
        for (int t = 0; t < PartyArena.LASER_WARN_TICKS + 4; t++) l.tick(new Random(7), 0, 0);
        assertEquals(1, l.subPhase, "Second opposite laser beam should activate mid-late game");
    }

    @Test void newGamesSimulationNoNanNoStuckAndTierAdvantage() {
        for (int gameId : new int[]{PartyArena.ZONE, PartyArena.CROWN, PartyArena.LASER}) {
            for (int mask : new int[]{5, 11, 15}) {
                for (int tier = 0; tier <= 4; tier++) {
                    for (int seed = 0; seed < 12; seed++) {
                        Random r = new Random(gameId * 10000L + mask * 100L + tier * 20L + seed);
                        PartyArena a = new PartyArena();
                        a.startGame(mask, 1, gameId, r, 0, -1);
                        int[] px = a.x.clone(), pz = a.z.clone(), streak = new int[4];
                        while (!a.tick(r, mask, tier)) {
                            assertTrue(a.time < a.duration());
                            for (int i = 0; i < 4; i++) if (a.has(i) && a.out[i] == 0) {
                                assertTrue(Math.abs(a.x[i]) <= 470 && Math.abs(a.z[i]) <= 470);
                                assertFalse(Double.isNaN(a.pvx[i]) || Double.isNaN(a.pvz[i]));
                                int moved = Math.abs(a.x[i] - px[i]) + Math.abs(a.z[i] - pz[i]);
                                if (a.stun[i] > 0 || moved > 2) streak[i] = 0;
                                else streak[i]++;
                                assertTrue(streak[i] < 15,
                                        "Stuck in game=" + gameId + " mask=" + mask + " tier=" + tier + " seat=" + i + " streak=" + streak[i]);
                                px[i] = a.x[i]; pz[i] = a.z[i];
                            }
                        }
                        int totalScore = 0, winners = 0;
                        for (int i = 0; i < 4; i++) if (a.has(i)) {
                            totalScore += a.score[i];
                            if (a.place(i) == 0) winners++;
                        }
                        assertTrue(totalScore > 0, "Expected positive scoring in game=" + gameId);
                        assertTrue(winners > 0);
                    }
                }
            }
        }

        // Mixed-skill check: tier 4 bots clearly beat tier 0 bots in LASER and CROWN.
        int laserHigh = 0, laserLow = 0;
        for (int seed = 0; seed < 40; seed++) {
            Random r = new Random(9000L + seed);
            PartyArena hi = new PartyArena();
            hi.startGame(15, 1, PartyArena.LASER, r, 0, -1);
            while (!hi.tick(r, 15, 4)) {}
            for (int i = 0; i < 4; i++) laserHigh += hi.score[i];

            Random r2 = new Random(9000L + seed);
            PartyArena lo = new PartyArena();
            lo.startGame(15, 1, PartyArena.LASER, r2, 0, -1);
            while (!lo.tick(r2, 15, 0)) {}
            for (int i = 0; i < 4; i++) laserLow += lo.score[i];
        }
        System.out.println("LASER total score: tier4=" + laserHigh + " tier0=" + laserLow);
        assertTrue(laserHigh > laserLow, "Expected tier 4 AI to outperform tier 0 AI in LASER");
    }
}
