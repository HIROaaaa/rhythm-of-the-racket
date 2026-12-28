package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HockeyPhysicsTest {

    private static HockeyRinkSpec rink() {
        return HockeyRinkSpec.standard(0.0, 64.0, 0.0, true);
    }

    @Test
    void highSpeed55MsNeverTunnelsThroughBoardsCornersPostsOrNets() {
        HockeyRinkSpec r = rink();
        List<HockeyPhysics.Event> events = new ArrayList<HockeyPhysics.Event>(4);
        HockeyPhysics.Scratch sc = new HockeyPhysics.Scratch();
        double maxU = r.halfLength + r.goalDepth - r.puckRadius + 1.0e-3;
        double maxW = r.halfWidth - r.puckRadius + 1.0e-3;
        double maxY = r.wallHeight - r.puckCenterY + 1.0e-3;

        // Sweep fan of extreme 55 m/s shots targeting boards, all 4 corners, posts, crossbar, and deep net
        double[][] shots = new double[][]{
                {0, 0, 55, 0, 0},
                {0, 0, -55, 0, 0},
                {0, 0, 0, 0, 55},
                {0, 0, 0, 0, -55},
                {10, 0, 46, 0, 30},      // upper-right corner
                {10, 0, 46, 0, -30},     // lower-right corner
                {-10, 0, -46, 0, 30},    // upper-left corner
                {-10, 0, -46, 0, -30},   // lower-left corner
                {10, 0.2, 54, 1.5, 0},   // crossbar blast
                {10, 0.2, 54, 0, 1.9},   // right post blast
                {10, 0.2, 54, 0, -1.9},  // left post blast
                {10, 0.2, 48, 22.0, 0},  // high sky blast toward overhead rail
                {12, 0.3, 55, 0, 0.4},   // straight rocket into net
        };

        for (int s = 0; s < shots.length; s++) {
            double[] cfg = shots[s];
            HockeyPhysics.PuckState p = new HockeyPhysics.PuckState();
            p.setPosition(cfg[0], Math.max(r.puckCenterY, cfg[1]), cfg[4] == 1.9 || cfg[4] == -1.9 ? cfg[4] : 0.0);
            if (cfg[4] == 1.9 || cfg[4] == -1.9) {
                p.setPosition(cfg[0], 0.2, 0.0);
                double dx = r.halfLength - cfg[0];
                double dz = cfg[4];
                double len = Math.hypot(dx, dz);
                p.setVelocity(55.0 * dx / len, 0.0, 55.0 * dz / len);
            } else {
                p.setVelocity(cfg[2], cfg[3], cfg[4]);
            }
            p.onIce = Math.abs(cfg[3]) < 0.01;
            for (int tick = 0; tick < 60; tick++) {
                HockeyPhysics.stepTick(p, r, true, events, sc);
                assertTrue(Math.abs(p.u) <= maxU, "u escaped rink at shot " + s + " tick " + tick + ": " + p.u);
                assertTrue(Math.abs(p.w) <= maxW, "w escaped rink at shot " + s + " tick " + tick + ": " + p.w);
                assertTrue(p.y >= r.puckCenterY - 1.0e-3 && p.y <= maxY,
                        "y escaped rink at shot " + s + " tick " + tick + ": " + p.y);
                if (Math.abs(p.u) > r.halfLength + 0.01) {
                    assertTrue(Math.abs(p.w) <= r.halfGoalWidth - r.puckRadius + 1.0e-3,
                            "puck escaped pocket side at shot " + s + ": w=" + p.w);
                    assertTrue(p.y <= r.goalHeight - r.puckRadius + 1.0e-3,
                            "puck escaped pocket roof at shot " + s + ": y=" + p.y);
                }
            }
        }
    }

    @Test
    void boardBankPassPreservesHighElasticityAndMirrorAngle() {
        HockeyRinkSpec r = rink();
        HockeyPhysics.PuckState p = new HockeyPhysics.PuckState();
        p.setPosition(0.0, r.puckCenterY, 8.6);
        p.setVelocity(18.0, 0.0, 14.0);
        p.onIce = true;

        boolean sawBoard = false;
        for (int i = 0; i < 6; i++) {
            List<HockeyPhysics.Event> evs = HockeyPhysics.stepTick(p, r, false);
            for (HockeyPhysics.Event ev : evs) {
                if (ev.kind == HockeyPhysics.EventKind.BOARD_HIT) {
                    sawBoard = true;
                }
            }
            if (sawBoard) break;
        }
        assertTrue(sawBoard, "Expected oblique bank pass to trigger BOARD_HIT");
        assertTrue(p.vw < -10.5, "Expected crisp high-elasticity rebound off side board, got vw=" + p.vw);
        assertTrue(p.vu > 15.5, "Expected tangential speed preservation along boards, got vu=" + p.vu);
    }

    @Test
    void lowIceFrictionGlidesFarAndLoftedPuckSettlesWithoutHopping() {
        HockeyRinkSpec r = rink();
        HockeyPhysics.PuckState flat = new HockeyPhysics.PuckState();
        flat.setPosition(-12.0, r.puckCenterY, 0.0);
        flat.setVelocity(20.0, 0.0, 0.0);
        flat.onIce = true;
        for (int i = 0; i < 20; i++) { // 1 second glide
            HockeyPhysics.stepTick(flat, r, false);
        }
        assertTrue(flat.u > 5.5, "Flat puck should glide smoothly across ice in 1s, got u=" + flat.u);
        assertTrue(flat.vu > 17.5, "Low ice friction should keep most speed after 1s, got vu=" + flat.vu);

        // Elevated saucer pass drops to ice and damps vertically (no rubber-ball hopping!)
        HockeyPhysics.PuckState saucer = new HockeyPhysics.PuckState();
        saucer.setPosition(-8.0, 0.9, 0.0);
        saucer.setVelocity(14.0, -4.0, 0.0);
        saucer.onIce = false;
        for (int i = 0; i < 15; i++) {
            HockeyPhysics.stepTick(saucer, r, false);
        }
        assertTrue(saucer.onIce, "Puck should settle flat onto the ice quickly after landing");
        assertEquals(r.puckCenterY, saucer.y, 1.0e-3);
    }

    @Test
    void goalScoringRequiresFullCrossingAndRejectsPostCrossbarAndLineTouch() {
        HockeyRinkSpec r = rink();
        // 1. Clean full crossing into blue end (+u) scores ONCE
        HockeyPhysics.PuckState clean = new HockeyPhysics.PuckState();
        clean.setPosition(14.5, 0.4, 0.0);
        clean.setVelocity(28.0, 0.0, 0.0);
        clean.onIce = false;
        int goals = 0;
        int scoredSide = 0;
        for (int i = 0; i < 15; i++) {
            for (HockeyPhysics.Event ev : HockeyPhysics.stepTick(clean, r, true)) {
                if (ev.kind == HockeyPhysics.EventKind.GOAL_SCORED) {
                    goals++;
                    scoredSide = ev.goalSide;
                }
            }
        }
        assertEquals(1, goals, "Clean shot should score exactly once");
        assertEquals(HockeyRinkSpec.GOAL_BLUE_END, scoredSide);

        // 2. Halfway on goal line (center at halfLength, puck not fully crossed) must NOT score
        HockeyPhysics.PuckState onLine = new HockeyPhysics.PuckState();
        onLine.setPosition(r.halfLength - 0.02, r.puckCenterY, 0.0);
        onLine.setVelocity(0.0, 0.0, 0.0);
        onLine.onIce = true;
        List<HockeyPhysics.Event> lineEvs = HockeyPhysics.stepTick(onLine, r, true);
        assertTrue(lineEvs.stream().noneMatch(e -> e.kind == HockeyPhysics.EventKind.GOAL_SCORED),
                "Puck straddling goal line must never score");

        // 3. Direct shot at right vertical post clangs and must NOT score
        HockeyPhysics.PuckState post = new HockeyPhysics.PuckState();
        post.setPosition(12.0, 0.6, r.halfGoalWidth);
        post.setVelocity(36.0, 0.0, 0.0);
        post.onIce = false;
        boolean hitPost = false;
        boolean postGoal = false;
        for (int i = 0; i < 15; i++) {
            for (HockeyPhysics.Event ev : HockeyPhysics.stepTick(post, r, true)) {
                if (ev.kind == HockeyPhysics.EventKind.POST_HIT) hitPost = true;
                if (ev.kind == HockeyPhysics.EventKind.GOAL_SCORED) postGoal = true;
            }
        }
        assertTrue(hitPost, "Direct post shot must trigger POST_HIT");
        assertFalse(postGoal, "Post hit must never trigger GOAL_SCORED");
        assertTrue(post.vu < 0.0, "Post hit should rebound puck back onto ice");

        // 4. Direct shot at top crossbar clangs and must NOT score
        HockeyPhysics.PuckState bar = new HockeyPhysics.PuckState();
        bar.setPosition(12.0, r.goalHeight, 0.0);
        bar.setVelocity(36.0, 0.0, 0.0);
        bar.onIce = false;
        boolean hitBar = false;
        boolean barGoal = false;
        for (int i = 0; i < 15; i++) {
            for (HockeyPhysics.Event ev : HockeyPhysics.stepTick(bar, r, true)) {
                if (ev.kind == HockeyPhysics.EventKind.POST_HIT) hitBar = true;
                if (ev.kind == HockeyPhysics.EventKind.GOAL_SCORED) barGoal = true;
            }
        }
        assertTrue(hitBar, "Crossbar shot must trigger POST_HIT");
        assertFalse(barGoal, "Crossbar shot must never trigger GOAL_SCORED");
    }

    @Test
    void tenThousandPhysicsStepsStayFast() {
        HockeyRinkSpec r = rink();
        HockeyPhysics.PuckState p = new HockeyPhysics.PuckState();
        p.setPosition(0.0, r.puckCenterY, 0.0);
        p.setVelocity(38.0, 1.5, 29.0);
        List<HockeyPhysics.Event> events = new ArrayList<HockeyPhysics.Event>(4);
        HockeyPhysics.Scratch sc = new HockeyPhysics.Scratch();
        long startNs = System.nanoTime();
        for (int i = 0; i < 10000; i++) {
            HockeyPhysics.stepTick(p, r, false, events, sc);
            if (p.speed() < 5.0) {
                p.setVelocity(34.0, 1.2, -26.0);
            }
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        assertTrue(elapsedMs < 2000L, "10,000 CCD ticks should finish comfortably under 2s, took " + elapsedMs + "ms");
    }
}
