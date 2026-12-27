package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerNetDeform;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFreeBallCollision;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerPerformanceTest {

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    @Test
    void zeroAllocSubstepCcdMatchesReferenceAndStaysFastWithinSubstepCap() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        assertTrue(SoccerPhysics.computeSubsteps(50.0, field.ballRadius) <= SoccerPhysics.MAX_SUBSTEPS);
        assertTrue(SoccerPhysics.MAX_SUBSTEPS <= 24);
        assertTrue(2.5 / SoccerPhysics.computeSubsteps(50.0, field.ballRadius) <= field.ballRadius * 0.9);
        SoccerPhysics.BallState launch = new SoccerPhysics.BallState();
        launch.setVelocity(50, 0, 0);
        launch.clampSpeedAndSpin();
        assertEquals(50.0, launch.speed(), 1.0e-9, "CCD must actually simulate the test speed");
        launch.clampKickSpeedAndSpin();
        assertEquals(46.0, launch.speed(), 1.0e-9, "Gameplay cap must leave headroom for CCD");
        assertTrue(SoccerPhysics.computeSubsteps(0.0, field.ballRadius) == SoccerPhysics.DEFAULT_SUBSTEPS);

        SoccerPhysics.BallState ref = new SoccerPhysics.BallState();
        ref.setPosition(field.halfLength - 1.2, 1.2, field.halfGoalWidth);
        ref.setVelocity(50.0, 0.0, 0.0);

        SoccerPhysics.BallState fast = ref.copy();
        List<SoccerPhysics.Event> out = new ArrayList<SoccerPhysics.Event>(4);
        SoccerPhysics.Scratch scratch = new SoccerPhysics.Scratch();
        boolean hitPost = false;
        for (int t = 0; t < 4; t++) {
            List<SoccerPhysics.Event> refEvs = SoccerPhysics.stepTick(ref, field, true);
            SoccerPhysics.stepTick(fast, field, true, out, scratch);
            assertEquals(refEvs.size(), out.size());
            for (SoccerPhysics.Event e : out) {
                if (e.kind == SoccerPhysics.EventKind.POST_HIT) hitPost = true;
            }
            assertEquals(ref.u, fast.u, 1.0e-12);
            assertEquals(ref.y, fast.y, 1.0e-12);
            assertEquals(ref.w, fast.w, 1.0e-12);
            assertEquals(ref.vu, fast.vu, 1.0e-12);
        }
        assertTrue(hitPost, "50 m/s shot must still collide cleanly with goalpost");
        assertTrue(fast.u < field.halfLength, "50 m/s shot must never tunnel past goal line");

        // Mid-pitch high-speed rollout benchmark (broadphase skips all 6 capsule sweeps + both nets).
        SoccerPhysics.BallState mid = new SoccerPhysics.BallState();
        mid.setPosition(0.0, 0.6, 0.0);
        mid.setVelocity(50.0, 0.0, 0.0);
        long startNs = System.nanoTime();
        for (int t = 0; t < 10000; t++) {
            mid.setPosition(0.0, 0.6, 0.0);
            mid.setVelocity(50.0, 0.0, 0.0);
            SoccerPhysics.stepTick(mid, field, true, out, scratch);
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        assertTrue(elapsedMs < 1500L, "10,000 mid-pitch physics ticks took too long: " + elapsedMs + "ms");
    }

    @Test
    void netDeformRippleFrameMatchesScalarFormulaAndExpiresCleanly() {
        SoccerNetDeform deform = new SoccerNetDeform();
        SoccerNetDeform.RippleFrame frame = new SoccerNetDeform.RippleFrame();
        assertFalse(deform.prepareFrame(100.0, frame));
        assertFalse(frame.isActive());

        deform.trigger(18.0, 1.4, 0.2, 32.0, 100.0);
        deform.trigger(18.0, 1.8, -0.5, 24.0, 104.0);
        assertTrue(deform.prepareFrame(108.0, frame));
        assertTrue(frame.isActive());

        for (double w = -2.5; w <= 2.5; w += 0.5) {
            double expected = deform.displacement(18.0, 1.4, w, 0.85, 108.0);
            double actual = SoccerNetDeform.displacementFromFrame(18.0, 1.4, w, 0.85, frame);
            assertEquals(expected, actual, 1.0e-12);
        }

        // After DURATION_TICKS, all ripples expire and renderer takes static 4-quad fast path.
        assertFalse(deform.prepareFrame(100.0 + SoccerNetDeform.DURATION_TICKS + 10.0, frame));
        assertFalse(frame.isActive());
    }

    @Test
    void renderersEnforceStaticFastPathSingleGoalAnchorAndZeroPerFrameEntityScans() throws Exception {
        String netSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/client/SoccerNetRenderer.java")),
                StandardCharsets.UTF_8);
        assertTrue(netSrc.contains("isMasterAnchor("), "Goal net renderer must guard against duplicate anchors");
        assertTrue(netSrc.contains("if (!hasRipple)"), "Goal net renderer must keep static 4-panel fast path when idle");
        assertTrue(netSrc.contains("deform.prepareFrame("), "Active ripple must hoist exp/sin via RippleFrame");

        String ballRendererSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/client/SoccerBallRenderer.java")),
                StandardCharsets.UTF_8);
        assertTrue(ballRendererSrc.contains("LAT_RINGS = 10") && ballRendererSrc.contains("LON_SEGMENTS = 16"));
        assertTrue(ballRendererSrc.contains("private static final float[] SPHERE_PX"));
        int renderStart = ballRendererSrc.indexOf("public void render(");
        assertTrue(renderStart > 0);
        String renderBody = ballRendererSrc.substring(renderStart);
        assertFalse(renderBody.contains("new Quaternionf()"), "Ball renderer must reuse scratch Quaternionf in render()");
        assertFalse(renderBody.contains("Math.sin(") || renderBody.contains("Math.cos("),
                "Ball renderer must not call Math.sin/cos per frame inside render()");

        String clientSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/client/SoccerClient.java")),
                StandardCharsets.UTF_8);
        int activeStart = clientSrc.indexOf("public static boolean active(");
        int activeEnd = clientSrc.indexOf("private static SoccerBallEntity kickTarget(");
        assertTrue(activeStart > 0 && activeEnd > activeStart);
        assertFalse(clientSrc.substring(activeStart, activeEnd).contains("findNearbyBall("),
                "SoccerClient.active(mc) must be O(1) cached without entity scans");

        String hudSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/client/SoccerHud.java")),
                StandardCharsets.UTF_8);
        assertFalse(hudSrc.contains("findNearbyBall("), "SoccerHud must use tick-cached ball lookup");
        assertFalse(hudSrc.contains("String.format("), "SoccerHud must avoid per-frame Formatter allocations");

        String entitySrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/entity/SoccerBallEntity.java")),
                StandardCharsets.UTF_8);
        assertTrue(entitySrc.contains("Soccer.trackedGoals(world)"),
                "findNearestField must query tracked goal registry instead of scanning 16,245 blocks");
        assertFalse(entitySrc.contains("for (int dx = -r; dx <= r; dx++)"),
                "Legacy 16,245-block brute force scan must stay removed");

        String builderSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/item/SoccerPitchBuilderItem.java")),
                StandardCharsets.UTF_8);
        assertTrue(builderSrc.contains("for (int side = -1; side <= 1; side += 2)"),
                "Pitch builder must place exactly one anchor BlockEntity per goal");

        assertTrue(hudSrc.contains("ball.isFieldBound()"),
                "SoccerHud must hide sandbox score pill for unbound off-field balls");
        assertTrue(entitySrc.contains("SoccerFreeBallCollision.stepTick("),
                "Free balls must use tiny local AABB collision engine");
    }

    @Test
    void fiftyMetersPerSecondCannotEnterEitherGoalFromOutsideTheNet() {
        for (SoccerFieldSpec.Preset preset : SoccerFieldSpec.Preset.values()) {
            SoccerFieldSpec f = SoccerFieldSpec.forPreset(preset, 0, 0, 0, true);
            for (int sign : new int[]{-1, 1}) {
                double mid = sign * (f.halfLength + f.goalDepth * 0.5);
                double back = f.halfLength + f.goalDepth;
                SoccerPhysics.BallState side = fire(f, mid, 1, sign * (f.halfGoalWidth + 0.7),
                        0, 0, -sign * 50, SoccerPhysics.EventKind.NET_HIT);
                assertTrue(side.w * sign > f.halfGoalWidth);
                SoccerPhysics.BallState rear = fire(f, sign * (back + 0.7), 1, 0,
                        -sign * 50, 0, 0, SoccerPhysics.EventKind.NET_HIT);
                assertTrue(rear.u * sign > back);
                SoccerPhysics.BallState roof = fire(f, mid, f.goalHeight + 0.7, 0,
                        0, -50, 0, SoccerPhysics.EventKind.NET_HIT);
                assertTrue(roof.y > f.goalHeight);
            }
        }
    }

    @Test
    void fiftyMetersPerSecondHitsBothFramesNetAndOuterWallsInMatchMode() {
        for (SoccerFieldSpec.Preset preset : SoccerFieldSpec.Preset.values()) {
            SoccerFieldSpec f = SoccerFieldSpec.forPreset(preset, 0, 0, 0, true);
            for (int sign : new int[]{-1, 1}) {
                double start = sign * (f.halfLength - 1.2);
                for (int side : new int[]{-1, 1}) {
                    assertTrue(sign * fire(f, start, 1, side * f.halfGoalWidth,
                            sign * 50, 0, 0, SoccerPhysics.EventKind.POST_HIT).u < f.halfLength);
                }
                assertTrue(sign * fire(f, start, f.goalHeight, 0,
                        sign * 50, 0, 0, SoccerPhysics.EventKind.POST_HIT).u < f.halfLength);
                assertTrue(sign * fire(f, 0, 1, sign * (f.outerWallHalfWidth() - 1),
                        0, 0, sign * 50, SoccerPhysics.EventKind.WALL_HIT).w < f.outerWallHalfWidth());
                assertTrue(sign * fire(f, sign * (f.outerWallHalfLength() - 1), 1, f.halfGoalWidth + 2,
                        sign * 50, 0, 0, SoccerPhysics.EventKind.WALL_HIT).u < f.outerWallHalfLength());
                double mid = sign * (f.halfLength + f.goalDepth * 0.5);
                assertTrue(sign * fire(f, mid, 1, 0, sign * 50, 0, 0, SoccerPhysics.EventKind.NET_HIT).u
                        < f.halfLength + f.goalDepth);
                assertTrue(sign * fire(f, mid, 1, sign * (f.halfGoalWidth - 1),
                        0, 0, sign * 50, SoccerPhysics.EventKind.NET_HIT).w < f.halfGoalWidth);
                assertTrue(fire(f, mid, f.goalHeight - 1, 0, 0, 50, 0, SoccerPhysics.EventKind.NET_HIT).y
                        < f.goalHeight);
            }
        }
    }

    private static SoccerPhysics.BallState fire(SoccerFieldSpec f, double u, double y, double w,
                                                double vu, double vy, double vw, SoccerPhysics.EventKind hit) {
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(u, y, w);
        ball.setVelocity(vu, vy, vw);
        List<SoccerPhysics.Event> events = new ArrayList<>();
        SoccerPhysics.stepTick(ball, f, true, true, events, new SoccerPhysics.Scratch());
        assertTrue(events.stream().anyMatch(ev -> ev.kind == hit), hit + " from " + u + ", " + y + ", " + w);
        assertEquals(f.checkGoalScored(u, y, w), ball.scoringTeam);
        return ball;
    }

    @Test
    void freeAndFieldBoundPowerShotsUseTheSameDragAndSpin() {
        SoccerFieldSpec f = SoccerFieldSpec.localDefault();
        SoccerPhysics.BallState shot = new SoccerPhysics.BallState();
        shot.setPosition(0, 1, 0);
        shot.setVelocity(44, 4, 2);
        shot.setSpin(1, -8, 3);
        SoccerPhysics.BallState free = shot.copy();
        SoccerPhysics.stepTick(shot, f, false);
        SoccerFreeBallCollision.stepTick(free, f.ballRadius, null, new ArrayList<>(), new ArrayList<>());
        assertEquals(shot.vu, free.vu, 1.0e-9);
        assertEquals(shot.vy, free.vy, 1.0e-9);
        assertEquals(shot.vw, free.vw, 1.0e-9);
    }
}
