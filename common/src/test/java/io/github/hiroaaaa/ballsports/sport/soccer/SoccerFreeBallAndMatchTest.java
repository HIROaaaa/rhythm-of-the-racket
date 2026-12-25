package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFreeBallCollision;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerFreeBallAndMatchTest {

    @Test
    void freeBallSweepBoxStaysMinimalAndSurfaceMaterialsDifferentiateBounceAndRoll() {
        double[] bounds = new double[6];
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        SoccerFreeBallCollision.computeSweepBounds(10.0, 64.2, -5.0, 10.6, 64.1, -4.8, r, bounds);
        assertTrue(bounds[3] - bounds[0] < 1.2, "X query span must stay tiny, got " + (bounds[3] - bounds[0]));
        assertTrue(bounds[4] - bounds[1] < 1.0, "Y query span must stay tiny, got " + (bounds[4] - bounds[1]));
        assertTrue(bounds[5] - bounds[2] < 1.0, "Z query span must stay tiny, got " + (bounds[5] - bounds[2]));

        double grassApex = simulateDropApex(SoccerFreeBallCollision.RESTITUTION_TURF,
                SoccerFreeBallCollision.ROLL_DECEL_TURF, SoccerFreeBallCollision.SLIDE_FRICTION_TURF);
        double stoneApex = simulateDropApex(SoccerFreeBallCollision.RESTITUTION_STONE,
                SoccerFreeBallCollision.ROLL_DECEL_STONE, SoccerFreeBallCollision.SLIDE_FRICTION_STONE);
        double sandApex = simulateDropApex(SoccerFreeBallCollision.RESTITUTION_SAND,
                SoccerFreeBallCollision.ROLL_DECEL_SAND, SoccerFreeBallCollision.SLIDE_FRICTION_SAND);
        assertTrue(stoneApex > grassApex && grassApex > sandApex,
                "Expected stone > turf > sand bounce apex, got " + stoneApex + ", " + grassApex + ", " + sandApex);

        double grassRoll = simulateRollDistance(SoccerFreeBallCollision.RESTITUTION_TURF,
                SoccerFreeBallCollision.ROLL_DECEL_TURF, SoccerFreeBallCollision.SLIDE_FRICTION_TURF);
        double stoneRoll = simulateRollDistance(SoccerFreeBallCollision.RESTITUTION_STONE,
                SoccerFreeBallCollision.ROLL_DECEL_STONE, SoccerFreeBallCollision.SLIDE_FRICTION_STONE);
        assertTrue(stoneRoll > grassRoll, "Ball must roll farther on stone than grass");
    }

    @Test
    void freeBallReboundsOffLowWallAndSlabAndRidesOverThinLip() {
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        List<SoccerFreeBallCollision.ObstacleBox> scratch = new ArrayList<SoccerFreeBallCollision.ObstacleBox>();
        List<SoccerPhysics.Event> events = new ArrayList<SoccerPhysics.Event>();

        // Ground slab at y=[63..64] + low wall / half-slab at x=[3..4], y=[64..64.5].
        SoccerFreeBallCollision.BoxQuery wallQuery = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
            if (minY <= 64.0 && maxY >= 63.0) {
                out.add(new SoccerFreeBallCollision.ObstacleBox(-10, 63, -10, 10, 64, 10,
                        SoccerFreeBallCollision.RESTITUTION_TURF,
                        SoccerFreeBallCollision.ROLL_DECEL_TURF,
                        SoccerFreeBallCollision.SLIDE_FRICTION_TURF));
            }
            if (maxX >= 3.0 && minX <= 4.0 && maxY >= 64.0 && minY <= 64.5) {
                out.add(new SoccerFreeBallCollision.ObstacleBox(3.0, 64.0, -5.0, 4.0, 64.5, 5.0,
                        SoccerFreeBallCollision.RESTITUTION_STONE,
                        SoccerFreeBallCollision.ROLL_DECEL_STONE,
                        SoccerFreeBallCollision.SLIDE_FRICTION_STONE));
            }
        };

        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(2.0, 64.0 + r, 0.0);
        ball.setVelocity(18.0, 0.0, 0.0);
        ball.onGround = true;
        boolean hitWall = false;
        for (int t = 0; t < 6; t++) {
            SoccerFreeBallCollision.stepTick(ball, r, wallQuery, scratch, events);
            for (SoccerPhysics.Event e : events) {
                if (e.kind == SoccerPhysics.EventKind.WALL_HIT) hitWall = true;
            }
        }
        assertTrue(hitWall, "Fast rolling ball must rebound off 0.5-block slab/wall face");
        assertTrue(ball.vu < 0.0, "Ball velocity must reverse X after hitting wall");
        assertTrue(ball.u < 3.0, "Ball must never tunnel through slab/wall");

        // Thin carpet lip (height 0.0625) should be stepped over smoothly without reversing.
        SoccerFreeBallCollision.BoxQuery carpetQuery = (minX, minY, minZ, maxX, maxY, maxZ, out) -> {
            out.add(new SoccerFreeBallCollision.ObstacleBox(-10, 63, -10, 10, 64, 10,
                    SoccerFreeBallCollision.RESTITUTION_TURF,
                    SoccerFreeBallCollision.ROLL_DECEL_TURF,
                    SoccerFreeBallCollision.SLIDE_FRICTION_TURF));
            if (maxX >= 1.0 && minX <= 2.0) {
                out.add(new SoccerFreeBallCollision.ObstacleBox(1.0, 64.0, -2.0, 2.0, 64.0625, 2.0,
                        SoccerFreeBallCollision.RESTITUTION_TURF,
                        SoccerFreeBallCollision.ROLL_DECEL_TURF,
                        SoccerFreeBallCollision.SLIDE_FRICTION_TURF));
            }
        };
        SoccerPhysics.BallState carpetBall = new SoccerPhysics.BallState();
        carpetBall.setPosition(0.5, 64.0 + r, 0.0);
        carpetBall.setVelocity(8.0, 0.0, 0.0);
        carpetBall.onGround = true;
        for (int t = 0; t < 5; t++) {
            SoccerFreeBallCollision.stepTick(carpetBall, r, carpetQuery, scratch, events);
        }
        assertTrue(carpetBall.u > 1.2 && carpetBall.vu > 0.0, "Ball must roll smoothly across thin carpet");
    }

    @Test
    void penaltyShootoutHandlesEarlyClinchSuddenDeathTimeoutAndHudMeta() {
        SoccerMatchMode m = new SoccerMatchMode();
        m.startPenaltyShootout(5);
        assertEquals(SoccerMatchMode.Mode.PENALTY_SHOOTOUT, m.mode());
        assertEquals(SoccerMatchMode.Phase.PENALTY_AIMING, m.phase());
        assertEquals(SoccerFieldSpec.TEAM_RED, m.currentTurnTeam());
        assertEquals(SoccerFieldSpec.TEAM_BLUE, m.currentPenaltyDefendingGoalSide());

        // Early clinch: RED scores 3, BLUE misses 3 -> RED leads 3-0 with only 2 BLUE attempts remaining!
        for (int i = 0; i < 3; i++) {
            assertTrue(m.markPenaltyKicked());
            assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.GOAL));
            advanceToNextKick(m);
            assertTrue(m.markPenaltyKicked());
            assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.SAVED));
            if (i < 2) {
                assertEquals(SoccerFieldSpec.TEAM_NONE, m.winnerTeam());
                assertEquals(SoccerMatchMode.TickEvent.NEXT_PENALTY_KICK, advanceToNextKick(m));
            }
        }
        assertEquals(SoccerFieldSpec.TEAM_RED, m.winnerTeam());
        assertEquals(SoccerMatchMode.TickEvent.MATCH_FINISHED, advanceToNextKick(m));
        assertEquals(SoccerMatchMode.Phase.FINISHED, m.phase());

        // Roundtrip HUD metadata packing.
        int meta = m.packHudMeta();
        assertEquals(SoccerMatchMode.Phase.FINISHED, SoccerMatchMode.unpackPhase(meta));
        assertEquals(SoccerFieldSpec.TEAM_RED, SoccerMatchMode.unpackWinnerTeam(meta));

        // Sudden death after 5-5 draw.
        m.startPenaltyShootout(5);
        for (int r = 0; r < 5; r++) {
            assertTrue(m.markPenaltyKicked());
            assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.GOAL));
            advanceToNextKick(m);
            assertTrue(m.markPenaltyKicked());
            assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.GOAL));
            assertEquals(SoccerFieldSpec.TEAM_NONE, m.winnerTeam());
            advanceToNextKick(m);
        }
        assertTrue(m.isSuddenDeath(), "After 5-5 tie shootout must enter sudden death");
        assertTrue(m.markPenaltyKicked());
        assertTrue(m.resolvePenaltyAttempt(SoccerMatchMode.PenaltyOutcome.GOAL));
        // Must NOT end before BLUE takes its equal sudden-death attempt!
        assertEquals(SoccerFieldSpec.TEAM_NONE, m.winnerTeam());
        advanceToNextKick(m);
        // Simulate AFK aiming timeout miss for BLUE -> RED wins!
        SoccerMatchMode.TickEvent timeoutEv = SoccerMatchMode.TickEvent.NONE;
        for (int t = 0; t < SoccerMatchMode.PENALTY_AIM_TIMEOUT_TICKS + 2; t++) {
            SoccerMatchMode.TickEvent e = m.tick();
            if (e != SoccerMatchMode.TickEvent.NONE) {
                timeoutEv = e;
                break;
            }
        }
        assertEquals(SoccerMatchMode.TickEvent.PENALTY_TIMEOUT_MISS, timeoutEv);
        assertEquals(SoccerFieldSpec.TEAM_RED, m.winnerTeam());
        assertEquals(SoccerMatchMode.TickEvent.MATCH_FINISHED, advanceToNextKick(m));

        // Cleanup back to sandbox.
        m.resetToSandbox();
        assertEquals(SoccerMatchMode.Mode.SANDBOX, m.mode());
        assertEquals(0, m.scoreRed());
        assertEquals(0, m.scoreBlue());
        assertFalse(m.isActive());
    }

    @Test
    void match3v3HandlesGoalLockKickoffResetAndTimerSettlement() {
        SoccerMatchMode m = new SoccerMatchMode();
        m.startMatch3v3(30);
        assertEquals(SoccerMatchMode.Mode.MATCH_3V3, m.mode());
        assertEquals(30, m.remainingSeconds());

        assertTrue(m.recordMatchGoal(SoccerFieldSpec.TEAM_RED));
        assertFalse(m.recordMatchGoal(SoccerFieldSpec.TEAM_BLUE)); // blocked during goal lock
        assertEquals(1, m.scoreRed());
        assertEquals(SoccerMatchMode.Phase.GOAL_LOCK, m.phase());

        SoccerMatchMode.TickEvent ev = SoccerMatchMode.TickEvent.NONE;
        for (int i = 0; i < SoccerMatchMode.GOAL_LOCK_TICKS; i++) {
            ev = m.tick();
        }
        assertEquals(SoccerMatchMode.TickEvent.KICKOFF_RESET, ev);
        assertEquals(SoccerMatchMode.Phase.PLAYING, m.phase());

        // Advance full remaining match duration -> RED wins 1:0.
        int guard = 0;
        while (ev != SoccerMatchMode.TickEvent.MATCH_FINISHED && guard++ < 1000) {
            ev = m.tick();
        }
        assertEquals(SoccerMatchMode.TickEvent.MATCH_FINISHED, ev);
        assertEquals(SoccerMatchMode.Phase.FINISHED, m.phase());
        assertEquals(SoccerFieldSpec.TEAM_RED, m.winnerTeam());
    }

    private static SoccerMatchMode.TickEvent advanceToNextKick(SoccerMatchMode m) {
        for (int i = 0; i < SoccerMatchMode.PENALTY_RESULT_PAUSE_TICKS + 2; i++) {
            SoccerMatchMode.TickEvent e = m.tick();
            if (e != SoccerMatchMode.TickEvent.NONE) {
                return e;
            }
        }
        return SoccerMatchMode.TickEvent.NONE;
    }

    private static double simulateDropApex(double rest, double rollDecel, double slide) {
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        List<SoccerFreeBallCollision.ObstacleBox> scratch = new ArrayList<SoccerFreeBallCollision.ObstacleBox>();
        SoccerFreeBallCollision.BoxQuery floor = (minX, minY, minZ, maxX, maxY, maxZ, out) ->
                out.add(new SoccerFreeBallCollision.ObstacleBox(-10, -1, -10, 10, 0, 10, rest, rollDecel, slide));
        SoccerPhysics.BallState b = new SoccerPhysics.BallState();
        b.setPosition(0, 3.0, 0);
        boolean bounced = false;
        double apex = 0.0;
        for (int t = 0; t < 60; t++) {
            double prevVy = b.vy;
            SoccerFreeBallCollision.stepTick(b, r, floor, scratch, null);
            if (!bounced && prevVy < 0.0 && b.vy > 0.0) bounced = true;
            if (bounced && b.y > apex) apex = b.y;
        }
        return apex;
    }

    private static double simulateRollDistance(double rest, double rollDecel, double slide) {
        double r = SoccerFieldSpec.DEFAULT_BALL_RADIUS;
        List<SoccerFreeBallCollision.ObstacleBox> scratch = new ArrayList<SoccerFreeBallCollision.ObstacleBox>();
        SoccerFreeBallCollision.BoxQuery floor = (minX, minY, minZ, maxX, maxY, maxZ, out) ->
                out.add(new SoccerFreeBallCollision.ObstacleBox(-100, -1, -10, 100, 0, 10, rest, rollDecel, slide));
        SoccerPhysics.BallState b = new SoccerPhysics.BallState();
        b.setPosition(0, r, 0);
        b.setVelocity(10.0, 0.0, 0.0);
        b.onGround = true;
        for (int t = 0; t < 120; t++) {
            SoccerFreeBallCollision.stepTick(b, r, floor, scratch, null);
        }
        return b.u;
    }
}
