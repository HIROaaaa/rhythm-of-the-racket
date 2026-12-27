package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor.DefenderSnapshot;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor.PredictionResult;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerGoalPredictorTest {

    @Test
    void straightGuaranteedShotIntoOpenGoalTriggersCloseup() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault(); // 44x28, halfLength = 22, halfGoalWidth = 2.8
        SoccerPhysics.BallState shot = new SoccerPhysics.BallState();
        shot.setPosition(8.0, 0.35, 0.0);
        shot.setVelocity(24.0, 2.2, 0.0);

        PredictionResult res = SoccerGoalPredictor.predict(shot, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList());
        assertTrue(res.willScore, "Straight fast shot into open goal must predict guaranteed goal, got: " + res.reason);
        assertEquals(SoccerFieldSpec.TEAM_RED, res.scoringTeam);
        assertTrue(res.goalTick >= SoccerGoalPredictor.MIN_GOAL_TICK && res.goalTick <= 30,
                "Expected realistic goalTick, got " + res.goalTick);
        assertEquals(field.halfLength, res.impactU, 1.0e-3);
        assertTrue(Math.abs(res.impactW) < field.halfGoalWidth);
    }

    @Test
    void magnusBananaCurveShotBendingAroundPostOrOffPostPredictsGoal() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();
        // Start right of center aiming initially slightly outside +W post, with strong inward Magnus curl (wy > 0 curves toward -W).
        // Let's verify sign: Magnus mW = MAGNUS_COEFF * (wu * vy - wy * vu). With vu > 0 and wy > 0 -> mW < 0 (curves toward -W!).
        SoccerPhysics.BallState shot = new SoccerPhysics.BallState();
        shot.setPosition(4.0, 0.45, 3.6);
        shot.setVelocity(23.5, 3.8, 0.35);
        shot.setSpin(0.0, 22.0, -8.0);

        // Verify without spin this exact shot would miss wide outside the +W post!
        SoccerPhysics.BallState noSpin = shot.copy();
        noSpin.setSpin(0.0, 0.0, -8.0);
        PredictionResult missRes = SoccerGoalPredictor.predict(noSpin, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList());
        assertFalse(missRes.willScore, "Without Magnus spin, this outside-aimed shot should miss wide");

        // With Magnus spin, real SoccerPhysics curves the banana shot inside the post and scores!
        PredictionResult curveRes = SoccerGoalPredictor.predict(shot, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList());
        assertTrue(curveRes.willScore, "Magnus banana curve shot must bend inside goal and predict willScore=true, got: " + curveRes.reason);
        assertEquals(SoccerFieldSpec.TEAM_RED, curveRes.scoringTeam);
    }

    @Test
    void crossbarBounceOutWideMissSlowRollAndOwnGoalNeverTrigger() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault();

        // 1. Wide miss outside goalpost
        SoccerPhysics.BallState wide = new SoccerPhysics.BallState();
        wide.setPosition(6.0, 0.4, 0.0);
        wide.setVelocity(22.0, 2.0, 9.0);
        assertFalse(SoccerGoalPredictor.predict(wide, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList()).willScore);

        // 2. High shot hitting crossbar/flying over bar (goalHeight = 2.9)
        SoccerPhysics.BallState overBar = new SoccerPhysics.BallState();
        overBar.setPosition(10.0, 0.5, 0.0);
        overBar.setVelocity(22.0, 9.5, 0.0);
        assertFalse(SoccerGoalPredictor.predict(overBar, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList()).willScore);

        // 3. Direct crossbar bounce-out (strikes front/upper crossbar face and rebounds away from goal)
        SoccerPhysics.BallState hitBarOut = new SoccerPhysics.BallState();
        hitBarOut.setPosition(field.halfLength - 3.0, field.goalHeight + 0.05, 0.0);
        hitBarOut.setVelocity(25.0, 0.95, 0.0);
        assertFalse(SoccerGoalPredictor.predict(hitBarOut, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList()).willScore,
                "Crossbar hit bouncing out must NOT trigger closeup");

        // 3b. Inner-post graze deflecting inward into the goal -> real physics tracks postDeflected=true & willScore=true!
        SoccerPhysics.BallState postInGoal = new SoccerPhysics.BallState();
        postInGoal.setPosition(14.0, 0.5, 2.05);
        postInGoal.setVelocity(24.0, 2.4, 1.48);
        PredictionResult postInRes = SoccerGoalPredictor.predict(postInGoal, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList());
        assertTrue(postInRes.willScore && postInRes.postDeflected,
                "Inner-post ricochet into goal must be accurately detected by real physics, got: " + postInRes.reason);

        // 4. Own-goal: TEAM_RED shoots into RED's own goal (-halfLength) -> strictly rejected!
        SoccerPhysics.BallState ownGoal = new SoccerPhysics.BallState();
        ownGoal.setPosition(-8.0, 0.35, 0.0);
        ownGoal.setVelocity(-22.0, 1.8, 0.0);
        PredictionResult ownRes = SoccerGoalPredictor.predict(ownGoal, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList());
        assertFalse(ownRes.willScore, "Own-goals must NEVER trigger closeup");
        assertEquals("OWN_GOAL", ownRes.reason);

        // 5. Creeping roll below minimum offensive shot speed (< 3.2 m/s) is ignored
        SoccerPhysics.BallState slowRoll = new SoccerPhysics.BallState();
        slowRoll.setPosition(18.0, 0.19, 0.0);
        slowRoll.setVelocity(2.4, 0.0, 0.0);
        slowRoll.onGround = true;
        assertFalse(SoccerGoalPredictor.predict(slowRoll, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList()).willScore);

        // 6. Close-range 6-yard-box finish / point-blank tap-in / maid box strike MUST trigger closeup!
        SoccerPhysics.BallState pointBlank = new SoccerPhysics.BallState();
        pointBlank.setPosition(field.halfLength - 1.2, 0.25, 0.4);
        pointBlank.setVelocity(8.5, 0.6, 0.0);
        PredictionResult pbRes = SoccerGoalPredictor.predict(pointBlank, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList());
        assertTrue(pbRes.willScore, "Close-range box tap-in/finish must trigger closeup, got: " + pbRes.reason);
        assertTrue(pbRes.goalTick >= 1 && pbRes.goalTick <= 4);

        SoccerPhysics.BallState pointBlankBlast = new SoccerPhysics.BallState();
        pointBlankBlast.setPosition(field.halfLength - 0.8, 0.5, 0.0);
        pointBlankBlast.setVelocity(22.0, 0.4, 0.0);
        PredictionResult pbBlast = SoccerGoalPredictor.predict(pointBlankBlast, field, SoccerFieldSpec.TEAM_RED, Collections.emptyList());
        assertTrue(pbBlast.willScore, "Point-blank 1-tick smash inside 6-yard box must trigger closeup, got: " + pbBlast.reason);
    }

    @Test
    void defenderOnTrajectoryAndCoveringGoalkeeperRejectCloseupWhileUnstoppableCornerTriggers() {
        SoccerFieldSpec field = SoccerFieldSpec.localDefault(); // halfLength = 22, halfGoalWidth = 2.8, goalHeight = 2.9

        // Shot from u=8 straight to w=0 at 20 m/s.
        SoccerPhysics.BallState routineShot = new SoccerPhysics.BallState();
        routineShot.setPosition(8.0, 0.4, 0.0);
        routineShot.setVelocity(20.0, 2.2, 0.0);

        // Defender standing close to trajectory at u=14, w=1.4 -> can intercept -> willScore = false!
        DefenderSnapshot closeDef = DefenderSnapshot.maidOutfield(14.0, 0.0, 1.4, 0.0, 0.0, 0.0, -1.0, 4.9, 1);
        PredictionResult blockedRes = SoccerGoalPredictor.predict(
                routineShot, field, SoccerFieldSpec.TEAM_RED, Collections.singletonList(closeDef));
        assertFalse(blockedRes.willScore, "Interceptable defender on path must suppress closeup");

        // Centered GK at u=20.8, w=0.0 easily saves routine center shot AND reachable diving shots -> BLOCKED_BY_GK!
        DefenderSnapshot centeredGk = DefenderSnapshot.maidGk(20.8, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 5.0, 1);
        PredictionResult savedRes = SoccerGoalPredictor.predict(
                routineShot, field, SoccerFieldSpec.TEAM_RED, Collections.singletonList(centeredGk));
        assertFalse(savedRes.willScore, "Centered GK covering shot must suppress closeup");
        assertEquals("BLOCKED_BY_GK", savedRes.reason);

        // 1:1 Dive-reach alignment: reachable lateral shot (within maid dive reach + lateral shift) MUST be rejected!
        SoccerPhysics.BallState diveSaveable = new SoccerPhysics.BallState();
        diveSaveable.setPosition(10.0, 0.35, 0.0);
        diveSaveable.setVelocity(20.0, 2.2, 2.8);
        PredictionResult diveBlocked = SoccerGoalPredictor.predict(
                diveSaveable, field, SoccerFieldSpec.TEAM_RED, Collections.singletonList(centeredGk));
        assertFalse(diveBlocked.willScore, "Shot inside real GK dive reach must NOT falsely play closeup");
        assertEquals("BLOCKED_BY_GK", diveBlocked.reason);

        // Out-of-position GK at w=-2.2 vs 29 m/s thunderbolt into far top-right corner (+2.35, y~2.1) -> GUARANTEED GOAL!
        SoccerPhysics.BallState cornerRocket = new SoccerPhysics.BallState();
        cornerRocket.setPosition(10.0, 0.35, 0.2);
        cornerRocket.setVelocity(29.0, 5.4, 5.2);
        DefenderSnapshot displacedGk = DefenderSnapshot.maidGk(20.8, 0.0, -2.2, 0.0, 0.0, -1.0, 0.0, 5.0, 1);
        DefenderSnapshot trailingDef = DefenderSnapshot.maidOutfield(7.0, 0.0, -5.0, 0.0, 0.0, 1.0, 0.0, 6.1, 1);
        PredictionResult screamerRes = SoccerGoalPredictor.predict(
                cornerRocket, field, SoccerFieldSpec.TEAM_RED, Arrays.asList(displacedGk, trailingDef));
        assertTrue(screamerRes.willScore,
                "Far top-corner thunderbolt beyond displaced GK envelope must trigger closeup, got: " + screamerRes.reason);
        assertEquals("GUARANTEED_GOAL", screamerRes.reason);

        // Unstoppable 33 m/s top-corner screamer from edge of box exceeding centered NORMAL GK's dive reach -> GUARANTEED GOAL!
        SoccerPhysics.BallState topBinScream = new SoccerPhysics.BallState();
        topBinScream.setPosition(14.5, 0.45, 0.2);
        topBinScream.setVelocity(32.5, 8.8, 9.8);
        PredictionResult sharpRes = SoccerGoalPredictor.predict(
                topBinScream, field, SoccerFieldSpec.TEAM_RED, Collections.singletonList(centeredGk));
        assertTrue(sharpRes.willScore,
                "Unstoppable top-corner screamer beyond GK dive envelope must trigger closeup, got: " + sharpRes.reason);
    }

    @Test
    void reusedScratchPredictionBenchmarkIsFastAndDeterministic() {
        SoccerFieldSpec field = SoccerFieldSpec.standard5v5(0, 64, 0, true); // 64x40 full 5v5 pitch
        SoccerPhysics.BallState shot = new SoccerPhysics.BallState();
        shot.setPosition(16.0, 0.4, -1.0);
        shot.setVelocity(28.5, 4.8, 5.5);
        shot.setSpin(0.0, -8.0, -10.0);

        List<DefenderSnapshot> opponents = Arrays.asList(
                DefenderSnapshot.maidGk(30.8, 0.0, -2.6, 0.0, 0.0, -1.0, 0.0, 4.35, 2),
                DefenderSnapshot.maidOutfield(12.0, 0.0, -6.0, 0.0, 0.0, 1.0, 0.0, 5.15, 2),
                DefenderSnapshot.maidOutfield(14.0, 0.0, 8.0, 0.0, 0.0, 1.0, 0.0, 5.15, 2),
                DefenderSnapshot.playerOutfield(8.0, 0.0, -9.0, 2.0, 0.0, 1.0, 0.0),
                DefenderSnapshot.maidOutfield(20.0, 0.0, -9.0, 0.0, 0.0, -1.0, 0.0, 5.15, 2)
        );

        SoccerGoalPredictor.Scratch scratch = new SoccerGoalPredictor.Scratch();
        // Warmup
        PredictionResult first = SoccerGoalPredictor.predict(shot, field, SoccerFieldSpec.TEAM_RED, opponents, scratch);

        long t0 = System.nanoTime();
        for (int i = 0; i < 500; i++) {
            PredictionResult r = SoccerGoalPredictor.predict(shot, field, SoccerFieldSpec.TEAM_RED, opponents, scratch);
            assertEquals(first.willScore, r.willScore);
            assertEquals(first.goalTick, r.goalTick);
        }
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue(elapsedMs < 600L, "500 full-variable predictions must stay fast (<=600ms), took " + elapsedMs + "ms");
    }

    @Test
    void godlikeKeeperCanParryCentralRocketsButCannotReachBothCorners() {
        for (SoccerFieldSpec.Preset preset : SoccerFieldSpec.Preset.values()) {
            SoccerFieldSpec f = SoccerFieldSpec.forPreset(preset, 0, 0, 0, true);
            for (int sign : new int[]{-1, 1}) {
                int team = sign > 0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
                DefenderSnapshot keeper = DefenderSnapshot.maidGk(sign * (f.halfLength - 1.2), 0, 0,
                        0, 0, -sign, 0, 5.2, 4);
                for (double speed : new double[]{32, 37, 42}) {
                    for (double distance : new double[]{5, f.penaltyAreaDepth + 1.0}) {
                        for (int side : new int[]{0, -1, 1}) {
                            double angle = Math.atan2(side * (f.halfGoalWidth - 0.40), distance);
                            SoccerPhysics.BallState shot = new SoccerPhysics.BallState();
                            shot.setPosition(sign * (f.halfLength - distance), 0.55, 0);
                            double horizontal = Math.sqrt(speed * speed - 9);
                            shot.setVelocity(sign * horizontal * Math.cos(angle), 3, horizontal * Math.sin(angle));
                            PredictionResult result = SoccerGoalPredictor.predict(shot, f, team,
                                    Collections.singletonList(keeper));
                            assertEquals(side == 0 ? "BLOCKED_BY_GK" : "GUARANTEED_GOAL", result.reason,
                                    preset + " speed " + speed + " distance " + distance + " side " + side);
                            for (double scale : new double[]{1.0, 0.24}) {
                                SoccerGoalPredictor.MaidKeeper live = new SoccerGoalPredictor.MaidKeeper();
                                live.start(keeper, -team, f);
                                SoccerPhysics.BallState b = shot.copy();
                                SoccerPhysics.Scratch scratch = new SoccerPhysics.Scratch();
                                List<SoccerPhysics.Event> events = new java.util.ArrayList<>();
                                for (int t = 0; t < 60 && !live.saved() && b.scoringTeam == 0; t++) {
                                    SoccerPhysics.stepTickScaled(b, f, true, true, scale, events, scratch, live);
                                }
                                assertEquals(result.willScore, b.scoringTeam == team);
                                assertEquals(!result.willScore, live.saved());
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void recoveringKeeperLeavesReboundOpenThenCanBlockButCannotDiveTwice() {
        SoccerFieldSpec f = SoccerFieldSpec.localDefault();
        SoccerPhysics.BallState shot = new SoccerPhysics.BallState();
        shot.setPosition(f.halfLength - 11.0, 0.6, 0);
        shot.setVelocity(32, 3, 0);
        DefenderSnapshot down = DefenderSnapshot.maidGk(f.halfLength - 1.2, 0, 0, 0, 0, -1, 0, 4, 18, 45);
        DefenderSnapshot up = DefenderSnapshot.maidGk(f.halfLength - 1.2, 0, 0, 0, 0, -1, 0, 4, 0, 20);
        DefenderSnapshot fresh = DefenderSnapshot.maidGk(f.halfLength - 1.2, 0, 0, 0, 0, -1, 0, 4, 0, 0);
        int red = SoccerFieldSpec.TEAM_RED;
        assertTrue(SoccerGoalPredictor.predict(shot, f, red, Collections.singletonList(down)).willScore);
        assertFalse(SoccerGoalPredictor.predict(shot, f, red, Collections.singletonList(up)).willScore);
        shot.w = 1.6;
        assertTrue(SoccerGoalPredictor.predict(shot, f, red, Collections.singletonList(up)).willScore);
        assertFalse(SoccerGoalPredictor.predict(shot, f, red, Collections.singletonList(fresh)).willScore);
    }

    @Test
    void nearMissStillCommitsTheKeeperToOneDive() {
        SoccerFieldSpec f = SoccerFieldSpec.localDefault();
        SoccerGoalPredictor.MaidKeeper live = new SoccerGoalPredictor.MaidKeeper();
        DefenderSnapshot gk = DefenderSnapshot.maidGk(20.8, 0, 0, 0, 0, -1, 0, 4, 0, 0);
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(11.5, 0.6, 2.35);
        ball.setVelocity(33, 3, 0);
        live.start(gk, SoccerFieldSpec.TEAM_BLUE, f);
        SoccerPhysics.Scratch sc = new SoccerPhysics.Scratch();
        List<SoccerPhysics.Event> events = new java.util.ArrayList<>();
        for (int t = 0; t < 10 && !live.saved() && ball.scoringTeam == 0; t++) {
            SoccerPhysics.stepTickScaled(ball, f, true, true, 1.0, events, sc, live);
        }
        assertEquals(SoccerFieldSpec.TEAM_RED, ball.scoringTeam);
        assertTrue(live.diving());
    }
}
