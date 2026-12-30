package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.core.client.BallSportsSettingsScreen;
import io.github.hiroaaaa.ballsports.core.client.SportSettingsEntry;
import io.github.hiroaaaa.ballsports.core.client.SportSettingsRegistry;
import io.github.hiroaaaa.ballsports.core.match.MaidVanillaVoiceGuard;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerClient;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerUpgradesRound2Test {

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    @Test
    void turfBufferOutOfBoundsThrowInCornerAndGoalKickLifecycle() {
        SoccerFieldSpec f3 = SoccerFieldSpec.forPreset(SoccerFieldSpec.Preset.SMALL_3V3, 0.5, 64.0, 0.5, true);
        SoccerFieldSpec f5 = SoccerFieldSpec.forPreset(SoccerFieldSpec.Preset.STANDARD_5V5, 0.5, 64.0, 0.5, true);

        // 4-block grass buffer expands total half build extents beyond white lines on both 3v3 & 5v5.
        assertEquals(4, SoccerFieldSpec.PITCH_BUFFER_BLOCKS);
        assertEquals(f3.preset().halfLengthBlocks() + 5, f3.preset().totalHalfDepthBlocks());
        assertEquals(f3.preset().halfWidthBlocks() + 5, f3.preset().totalHalfWidthBlocks());
        assertEquals(f5.preset().halfLengthBlocks() + 5, f5.preset().totalHalfDepthBlocks());
        assertEquals(f5.preset().halfWidthBlocks() + 5, f5.preset().totalHalfWidthBlocks());
        assertTrue(f3.isInsidePitchOrGoals(0.5, 64.0, 0.5 + f3.halfWidth + 3.5, 0.0),
                "4-block turf buffer must count as inside pitch area");

        // Ball crossing white sideline triggers SIDELINE out-of-bounds; inside line stays NONE.
        assertEquals(SoccerFieldSpec.OutOfBoundsKind.NONE, f3.checkOutOfBounds(0.0, 0.19, f3.halfWidth, false));
        assertEquals(SoccerFieldSpec.OutOfBoundsKind.SIDELINE,
                f3.checkOutOfBounds(5.0, 0.19, f3.halfWidth + f3.ballRadius + 0.05, false));
        // Ball crossing endline outside goal posts triggers ENDLINE; inside goal net stays NONE!
        assertEquals(SoccerFieldSpec.OutOfBoundsKind.ENDLINE_BLUE_GOAL,
                f3.checkOutOfBounds(f3.halfLength + f3.ballRadius + 0.1, 0.5, f3.halfGoalWidth + 2.0, false));
        assertEquals(SoccerFieldSpec.OutOfBoundsKind.NONE,
                f3.checkOutOfBounds(f3.halfLength + f3.ballRadius + 0.1, 1.0, 0.0, false),
                "Valid goal inside goal opening must NEVER be misclassified as out-of-bounds");
        assertEquals(SoccerFieldSpec.OutOfBoundsKind.NONE,
                f3.checkOutOfBounds(f3.halfLength + 1.0, 0.5, 0.0, true));

        // Physics with allowOutOfBounds=true lets ball cross white line into buffer before outer curb stops it.
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(0.0, 0.4, f3.halfWidth - 0.5);
        ball.setVelocity(0.0, 0.0, 18.0);
        List<SoccerPhysics.Event> evs = new java.util.ArrayList<SoccerPhysics.Event>();
        SoccerPhysics.Scratch sc = new SoccerPhysics.Scratch();
        boolean crossedLine = false;
        for (int t = 0; t < 10; t++) {
            SoccerPhysics.stepTick(ball, f3, true, true, evs, sc);
            if (ball.w > f3.halfWidth + f3.ballRadius) crossedLine = true;
            assertTrue(ball.w <= f3.outerWallHalfWidth() + 0.05, "Outer curb must keep ball inside buffer");
        }
        assertTrue(crossedLine, "Match ball must roll past white touchline into 4-block buffer");

        // Match state machine: OUT_WHISTLE -> SET_PIECE_RESET -> SET_PIECE_HOLD -> releaseSetPieceHold -> PLAYING.
        SoccerMatchMode m = new SoccerMatchMode();
        m.startMatch3v3(120);
        for (int t = 0; t < SoccerMatchMode.INTRO_TOSS_TICKS + SoccerMatchMode.INTRO_COUNTDOWN_TICKS; t++) {
            m.tick();
        }
        assertTrue(m.releaseKickoffHold());
        double[] spot = new double[2];
        f3.computeCornerSpot(SoccerFieldSpec.TEAM_BLUE, 5.0, spot);
        assertTrue(m.triggerOutOfBounds(SoccerMatchMode.RestartType.CORNER_KICK, SoccerFieldSpec.TEAM_RED,
                spot[0], spot[1], SoccerFieldSpec.TEAM_BLUE));
        assertEquals(SoccerMatchMode.Phase.OUT_WHISTLE, m.phase());
        int meta = m.packHudMeta();
        assertEquals(SoccerMatchMode.Phase.OUT_WHISTLE, SoccerMatchMode.unpackPhase(meta));
        assertEquals(SoccerMatchMode.RestartType.CORNER_KICK, SoccerMatchMode.unpackRestartType(meta));
        assertFalse(SoccerMatchMode.unpackBlueTurn(meta));

        SoccerMatchMode.TickEvent lastEv = SoccerMatchMode.TickEvent.NONE;
        for (int t = 0; t < SoccerMatchMode.OUT_WHISTLE_TICKS; t++) {
            lastEv = m.tick();
        }
        assertEquals(SoccerMatchMode.TickEvent.SET_PIECE_RESET, lastEv);
        assertEquals(SoccerMatchMode.Phase.SET_PIECE_HOLD, m.phase());
        assertEquals(SoccerMatchMode.Phase.SET_PIECE_HOLD, SoccerMatchMode.unpackPhase(m.packHudMeta()));

        // Opponent encroaching inside throw-in / corner / goal-kick clearance is clamped cleanly outside.
        double[] throwSpot = new double[2];
        f3.computeThrowInSpot(4.0, 15.0, throwSpot);
        assertTrue(f3.isEncroachingSetPiece(4.0, throwSpot[1] - 1.0, SoccerFieldSpec.TEAM_BLUE, SoccerFieldSpec.TEAM_RED,
                SoccerMatchMode.RestartType.THROW_IN.id, throwSpot[0], throwSpot[1], 0));
        double[] clamped = new double[2];
        f3.clampOutsideSetPiece(4.0, throwSpot[1] - 1.0, SoccerMatchMode.RestartType.THROW_IN.id,
                throwSpot[0], throwSpot[1], 0, clamped);
        assertFalse(f3.isEncroachingSetPiece(clamped[0], clamped[1], SoccerFieldSpec.TEAM_BLUE, SoccerFieldSpec.TEAM_RED,
                SoccerMatchMode.RestartType.THROW_IN.id, throwSpot[0], throwSpot[1], 0));

        assertTrue(m.releaseSetPieceHold());
        assertEquals(SoccerMatchMode.Phase.PLAYING, m.phase());
        assertEquals(SoccerMatchMode.RestartType.NONE, m.restartType());
    }

    @Test
    void shotGuardMatchesPostAndCrossbarRebounds() {
        SoccerFieldSpec field = SoccerFieldSpec.standard(0.5, 64.0, 0.5, true);
        assertAll(
                () -> assertShotOutcome(field, 1.0, 1.0, field.halfGoalWidth - 0.12, 20.0, true, false, false),
                () -> assertShotOutcome(field, -1.0, field.goalHeight - 0.12, 0.0, 20.0, true, false, false),
                // A glancing deflection off the inside of the post can still score.
                () -> assertShotOutcome(field, 1.0, 1.0, field.halfGoalWidth - 0.25, 20.0, true, true, true));
    }

    @Test
    void shotGuardSeparatesCentreCrossingFromWholeBallScoring() {
        SoccerFieldSpec field = SoccerFieldSpec.standard(0.5, 64.0, 0.5, true);
        assertShotOutcome(field, 0.015, field.ballRadius, 0.0, 1.2, false, true, false);
        assertShotOutcome(field, -0.015, field.ballRadius, 0.0, 4.0, false, true, true);
    }

    private static void assertShotOutcome(SoccerFieldSpec field, double signedDistance, double y, double w,
                                          double speed, boolean hitsFrame, boolean reachesLine, boolean scores) {
        double dir = Math.signum(signedDistance);
        int team = dir > 0 ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
        double u = dir * field.halfLength - signedDistance;
        SoccerPhysics.BallState ball = new SoccerPhysics.BallState();
        ball.setPosition(u, y, w);
        ball.setVelocity(dir * speed, 0.0, 0.0);
        ball.onGround = y == field.ballRadius;
        SoccerPhysics.Scratch physics = new SoccerPhysics.Scratch();
        List<SoccerPhysics.Event> events = new java.util.ArrayList<SoccerPhysics.Event>();
        boolean hit = false;
        boolean reached = false;
        for (int tick = 0; tick < SoccerTrajectoryGuard.DEFAULT_SIM_TICKS; tick++) {
            SoccerPhysics.stepTick(ball, field, true, true, events, physics);
            for (SoccerPhysics.Event event : events) {
                if (event.kind == SoccerPhysics.EventKind.POST_HIT) hit = true;
            }
            reached |= dir * ball.u >= field.halfLength;
            if (ball.scoringTeam != SoccerFieldSpec.TEAM_NONE) break;
        }
        assertEquals(hitsFrame, hit);
        assertEquals(reachesLine, reached);
        assertEquals(scores ? team : SoccerFieldSpec.TEAM_NONE, ball.scoringTeam);

        SoccerTrajectoryGuard.Scratch guard = new SoccerTrajectoryGuard.Scratch();
        SoccerTrajectoryGuard.simulateForward(field, u, y, w, dir * speed, 0.0, 0.0, 0.0, 0.0, 0.0,
                team, 0.30, SoccerTrajectoryGuard.DEFAULT_SIM_TICKS, guard);
        assertEquals(ball.scoringTeam == team, guard.scoredGoal);
        assertEquals(reached, guard.reachedGoalLine);
    }

    @Test
    void zeroGapGoalGeometryAndSolidCollisionExcludeBallWhileBlockingEntities() throws Exception {
        for (SoccerFieldSpec spec : new SoccerFieldSpec[] {
                SoccerFieldSpec.forPreset(SoccerFieldSpec.Preset.SMALL_3V3, 0.5, 64.0, 0.5, true),
                SoccerFieldSpec.forPreset(SoccerFieldSpec.Preset.STANDARD_5V5, 0.5, 64.0, 0.5, true)
        }) {
            double[][] boxes = spec.goalSolidBoxesWorld(SoccerFieldSpec.TEAM_BLUE);
            assertEquals(7, boxes.length, "Goal must define 7 solid boxes (2 posts, crossbar, back, 2 sides, top)");
            // Front left & right posts center EXACTLY on the white goal line (originX + halfLength, zero gap!).
            double expectedFrontX = spec.originX + spec.halfLength;
            double leftPostCenterX = 0.5 * (boxes[0][0] + boxes[0][3]);
            double rightPostCenterX = 0.5 * (boxes[1][0] + boxes[1][3]);
            assertEquals(expectedFrontX, leftPostCenterX, 1.0e-6, "Left goalpost must sit flush on white goal line");
            assertEquals(expectedFrontX, rightPostCenterX, 1.0e-6, "Right goalpost must sit flush on white goal line");

            // Center front mouth cell (x = halfLength, y = 64, z = 0) must stay OPEN (empty) so players/GK walk through!
            int frontBlockX = (int) Math.floor(expectedFrontX);
            List<double[]> mouthBoxes = spec.clipGoalSolidBoxesToBlock(SoccerFieldSpec.TEAM_BLUE, frontBlockX, 64, 0);
            assertTrue(mouthBoxes.isEmpty(), "Center goal mouth must stay walkable open air");

            // Interior cavity cell right behind mouth (x = halfLength + 1, y = 64, z = 0) must stay OPEN!
            List<double[]> interiorBoxes = spec.clipGoalSolidBoxesToBlock(SoccerFieldSpec.TEAM_BLUE, frontBlockX + 1, 64, 0);
            assertTrue(interiorBoxes.isEmpty(), "Goal interior cavity must stay walkable open air");

            // Back net center cell MUST have non-empty solid collision!
            int backBlockX = (int) Math.floor(spec.originX + spec.halfLength + spec.goalDepth);
            List<double[]> backNetBoxes = spec.clipGoalSolidBoxesToBlock(SoccerFieldSpec.TEAM_BLUE, backBlockX, 64, 0);
            assertFalse(backNetBoxes.isEmpty(), "Back net must be solid to players and maids");

            // Roof cell MUST have non-empty solid collision!
            int roofBlockY = (int) Math.floor(spec.originY + spec.goalHeight);
            List<double[]> roofBoxes = spec.clipGoalSolidBoxesToBlock(SoccerFieldSpec.TEAM_BLUE, frontBlockX + 1, roofBlockY, 0);
            assertFalse(roofBoxes.isEmpty(), "Top roof net must be solid to players and maids");

            // Side net cell MUST have non-empty solid collision!
            int sideBlockZ = (int) Math.floor(spec.originZ + spec.halfGoalWidth);
            List<double[]> sideBoxes = spec.clipGoalSolidBoxesToBlock(SoccerFieldSpec.TEAM_BLUE, frontBlockX + 1, 64, sideBlockZ);
            assertFalse(sideBoxes.isEmpty(), "Side net must be solid to players and maids");
        }

        // Source contract: both SoccerGoalPartBlock & SoccerGoalNetBlock return empty shape for SoccerBallEntity only.
        String partSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/block/SoccerGoalPartBlock.java")),
                StandardCharsets.UTF_8);
        assertTrue(partSrc.contains("entity instanceof SoccerBallEntity"));
        assertTrue(partSrc.contains("VoxelShapes.empty()"));
        String netSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/block/SoccerGoalNetBlock.java")),
                StandardCharsets.UTF_8);
        assertTrue(netSrc.contains("SoccerGoalPartBlock.isSoccerBallContext(context)"));
        assertTrue(netSrc.contains("clearHelperParts("));
    }

    @Test
    void teammateGlowPolicyAndSoccerSettingsGroupingAreStrict() throws Exception {
        // Same-team ally (player or maid) glows; self, opponents, non-participants, and disabled toggle never glow.
        assertTrue(SoccerClient.shouldGlowTeammate(true, true, 1, 2, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_RED));
        assertFalse(SoccerClient.shouldGlowTeammate(true, true, 1, 1, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_RED));
        assertFalse(SoccerClient.shouldGlowTeammate(true, true, 1, 3, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_BLUE));
        assertFalse(SoccerClient.shouldGlowTeammate(false, true, 1, 2, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_RED));
        assertFalse(SoccerClient.shouldGlowTeammate(true, false, 1, 2, SoccerFieldSpec.TEAM_RED, SoccerFieldSpec.TEAM_RED));
        assertFalse(SoccerClient.shouldGlowTeammate(true, true, 1, 2, SoccerFieldSpec.TEAM_NONE, SoccerFieldSpec.TEAM_RED));
        assertEquals(0xFFFFFF, SoccerClient.TEAMMATE_GLOW_RED_RGB);
        assertEquals(0xFFFFFF, SoccerClient.TEAMMATE_GLOW_BLUE_RGB);

        // Soccer settings page owns closeup, closeup slow-mo, and teammate glow; Global Settings owns none of them.
        SportSettingsEntry soccer = SportSettingsRegistry.bySport(SportType.SOCCER);
        assertNotNull(soccer);
        boolean hasCloseup = false, hasSlowMo = false, hasGlow = false;
        for (SportSettingsEntry.ControlDescriptor c : soccer.controls()) {
            if ("gui.ballsports.settings.label.soccer_goal_closeup".equals(c.labelKey)) hasCloseup = true;
            if ("gui.ballsports.settings.label.soccer_goal_closeup_slowmo".equals(c.labelKey)) hasSlowMo = true;
            if ("gui.ballsports.settings.label.soccer_teammate_glow".equals(c.labelKey)) hasGlow = true;
        }
        assertTrue(hasCloseup && hasSlowMo && hasGlow, "Soccer settings tab must expose closeup, slow-mo, and teammate glow");
        for (String globalKey : BallSportsSettingsScreen.GENERAL_LABEL_KEYS) {
            assertFalse(globalKey.contains("soccer"), "Global settings must not contain soccer option: " + globalKey);
        }

        // EntityOutlineColorMixin uses pure @Inject with zero @Redirect/@Overwrite.
        String outlineMixin = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin/EntityOutlineColorMixin.java")),
                StandardCharsets.UTF_8);
        assertTrue(outlineMixin.contains("getTeamColorValue"));
        assertFalse(outlineMixin.contains("@Redirect"));
        assertFalse(outlineMixin.contains("@Overwrite"));
    }

    @Test
    void distinctSoccerAnimationsAndSlowMoClockDilationWorkCleanly() {
        SoccerAnimationState.Pose dribble = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose cutback = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose pass = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose shoot = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose lob = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose volley = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose header = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose tackle = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose gkDive = new SoccerAnimationState.Pose();

        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.DRIBBLE_TAP, 0.62F, 0.8F, true, dribble);
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.CUTBACK, 0.50F, 0.9F, true, cutback);
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.KICK_PASS, 0.58F, 0.8F, true, pass);
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.KICK_SHOOT, 0.58F, 1.0F, true, shoot);
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.KICK_LOB, 0.58F, 1.0F, true, lob);
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.CLOSEUP_VOLLEY, 0.55F, 1.0F, true, volley);
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.HEADER, 0.58F, 1.0F, true, header);
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.TACKLE_LUNGE, 0.48F, 1.0F, true, tackle);
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.GK_DIVE, 0.50F, 1.0F, true, gkDive);

        // Clearly distinct signatures across actions:
        assertTrue(dribble.bodyPitch > 0.15F && Math.abs(dribble.rightLegPitch) < 0.65F, "Dribble is compact crouch tap");
        assertTrue(Math.abs(cutback.rightLegRoll) > 0.50F && cutback.bodyRoll > 0.30F, "Cutback has lateral hook & counter-lean");
        assertTrue(pass.rightLegYaw > 0.65F && Math.abs(pass.rightLegPitch) < Math.abs(shoot.rightLegPitch) - 0.5F,
                "Pass opens hip outward with controlled swing vs full power shoot");
        assertTrue(shoot.rightLegPitch < -1.45F && shoot.bodyPitch < -0.25F, "Power shoot drives high with torso lean-back");
        assertTrue(lob.hasHeadOverride && lob.headPitch < -0.40F && lob.bodyPitch < -0.35F, "Lob leans back looking up at chip");
        assertTrue(Math.abs(volley.bodyRoll) > 0.75F, "Volley tilts torso sharply sideways");
        assertTrue(header.hasHeadOverride && header.headPitch > 0.80F && header.rightArmPitch > 0.80F,
                "Header snaps head forward with arms swept back");
        assertTrue(tackle.bodyPitch > 0.50F && tackle.rightLegPitch < -1.25F && tackle.leftLegPitch > 0.80F,
                "Tackle drops low with full split lunge");
        assertTrue(Math.abs(gkDive.bodyRoll) > 1.0F && gkDive.rightArmPitch < -1.9F && gkDive.leftArmPitch < -1.9F,
                "GK dive launches horizontally with both arms stretched");

        // Slow-motion clock dilation stretches action duration smoothly during closeup window!
        SoccerAnimationState.Tracker tracker = new SoccerAnimationState.Tracker();
        tracker.setSlowMoWindow(100.0, 120.0, 126.0, 0.34F);
        tracker.trigger(99, SoccerAnimationState.Action.CLOSEUP_SHOOT, 1.0F, 1, 100.0);
        // At 18 raw ticks into slow-mo (118.0), effective elapsed is ~6.1 ticks (< 14 duration) -> still active!
        assertEquals(SoccerAnimationState.Action.CLOSEUP_SHOOT, tracker.currentAction(99, 118.0));
        // Without slow-mo, 18 raw ticks would have already expired (> 14 duration).
        tracker.clearSlowMoWindow();
        assertEquals(SoccerAnimationState.Action.NONE, tracker.currentAction(99, 118.0));
    }

    @Test
    void vanillaTlmVoicesAreSuppressedDuringActiveMatchesWhileModVoicesRemainActive() throws Exception {
        // Pure guard logic:
        assertTrue(MaidVanillaVoiceGuard.shouldSuppressServerVoiceEvent(true, false));
        assertFalse(MaidVanillaVoiceGuard.shouldSuppressServerVoiceEvent(true, true));
        assertFalse(MaidVanillaVoiceGuard.shouldSuppressServerVoiceEvent(false, false));

        assertTrue(MaidVanillaVoiceGuard.shouldSuppressSoundId("touhou_little_maid", true, false));
        assertFalse(MaidVanillaVoiceGuard.shouldSuppressSoundId("touhou_little_maid", false, false));
        assertFalse(MaidVanillaVoiceGuard.shouldSuppressSoundId("ballsports", true, false));
        assertFalse(MaidVanillaVoiceGuard.shouldSuppressSoundId("touhou_little_maid", true, true));

        // Server & client compat wiring checks:
        String compatSrc = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidPingPongCompat.java")),
                StandardCharsets.UTF_8);
        assertTrue(compatSrc.contains("MaidVanillaVoiceGuard.shouldSuppressServerVoiceEvent("));
        assertTrue(compatSrc.contains("PlayLevelSoundEvent.AtEntity.class"));
        assertTrue(compatSrc.contains("INTERNAL_MOD_VOICE_DISPATCH"));

        String clientSrc = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/client/MaidVoiceClient.java")),
                StandardCharsets.UTF_8);
        assertTrue(clientSrc.contains("MaidVanillaVoiceGuard.shouldSuppressSoundId("));
        assertTrue(clientSrc.contains("SoccerClient.isMatchParticipantEntity("));
    }
}
