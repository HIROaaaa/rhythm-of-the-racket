package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyAnimationState;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyCloseupCamera;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyPlayerAnimator;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyStickState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HockeyAnimationTest {
    @Test void keeperSaveSocketsStayAttachedAndExpire() {
        HockeyAnimationState state = new HockeyAnimationState();
        HockeyAnimationState.Pose pose = new HockeyAnimationState.Pose();
        for (HockeyAnimationState.Action action : new HockeyAnimationState.Action[]{
                HockeyAnimationState.Action.BUTTERFLY_SAVE, HockeyAnimationState.Action.GLOVE_SAVE}) {
            state.trigger(2, action, 1, 0);
            for (int tick = 0; tick < action.durationTicks; tick++) {
                assertTrue(state.sample(2, tick, pose));
                assertAllFinite(pose);
                assertEquals(action, pose.action);
                float[] pivots = new float[18];
                HockeyAnimationState.computeJointPivots(pose.bodyPitch, pose.bodyYaw, pose.bodyRoll,
                        pose.bodyDropY, 12, 0, new HockeyAnimationState.Joints(), pivots);
                for (int axis = 0; axis < 3; axis++) assertEquals(pivots[axis], pivots[3 + axis]);
                double width = 0;
                for (int axis = 0; axis < 3; axis++) width += Math.pow(pivots[6 + axis] - pivots[9 + axis], 2);
                assertEquals(100, width, .001);
                if (tick == 4) assertEquals(1, pose.weight, .001);
            }
            assertFalse(state.sample(2, action.durationTicks, pose));
        }
    }

    @Test void slapshotWindupStaysLowAndStrikeCrossesPuckStraight() {
        HockeyAnimationState state = new HockeyAnimationState();
        HockeyAnimationState.Pose pose = new HockeyAnimationState.Pose();
        state.setContinuous(1, HockeyAnimationState.Action.SLAPSHOT_WINDUP, 1, 0);
        assertTrue(state.sample(1, 1, pose));
        assertTrue(pose.rightArmPitch > -1 && pose.bladeTravel < -.7);
        state.trigger(1, HockeyAnimationState.Action.SLAPSHOT_STRIKE, 1, 2);
        state.setContinuous(1, HockeyAnimationState.Action.NONE, 0, 2);
        assertTrue(state.sample(1, 3, pose));
        assertTrue(pose.bladeTravel < 0);
        assertTrue(state.sample(1, 2 + HockeyStickState.CONTACT_TICKS, pose));
        assertEquals(0, pose.bladeTravel, .001);
        assertTrue(state.sample(1, 6, pose));
        assertTrue(pose.bladeTravel > 0);
    }

    @Test void nonFaceoffAnimationPacketsNeverTriggerFaceoffCue() {
        HockeyClient.resetFaceoffCue();
        HockeyAnimationState st = new HockeyAnimationState();
        byte[] nonFaceoffIds = new byte[]{
                Hockey.ANIM_NONE, Hockey.ANIM_WRIST_SHOT, Hockey.ANIM_SLAP_WINDUP, Hockey.ANIM_SLAP_STRIKE,
                Hockey.ANIM_PASS, Hockey.ANIM_SAUCER_PASS, Hockey.ANIM_DEKE_LEFT, Hockey.ANIM_DEKE_RIGHT,
                Hockey.ANIM_POKE_CHECK, Hockey.ANIM_HOCKEY_STOP, Hockey.ANIM_SLAP_DEMO,
                HockeyAnimationState.Action.BUTTERFLY_SAVE.id, HockeyAnimationState.Action.GLOVE_SAVE.id,
                Hockey.ANIM_CELEB_HOT_STICK, Hockey.ANIM_CELEB_KNEE_SLIDE,
                Hockey.ANIM_CELEB_SALUTE, Hockey.ANIM_CELEB_WINDMILL_PUMP
        };
        for (int i = 0; i < nonFaceoffIds.length; i++) {
            HockeyClient.handleAnimPacketState(st, 7, nonFaceoffIds[i], 1.0F, false, 100L + i);
            assertEquals(0, HockeyClient.faceoffCueTicks(),
                    "Anim packet id=" + nonFaceoffIds[i] + " must never trigger faceoffCueTicks");
            assertEquals(-1, HockeyClient.faceoffCueValue());
        }
        // Only explicit MATCH_HUD faceoff cue activates the countdown banner
        HockeyClient.applyFaceoffCue(3);
        assertTrue(HockeyClient.faceoffCueTicks() > 0);
        assertEquals(3, HockeyClient.faceoffCueValue());
        HockeyClient.applyFaceoffCue(0);
        assertEquals(0, HockeyClient.faceoffCueValue());
        HockeyClient.resetFaceoffCue();
        assertEquals(0, HockeyClient.faceoffCueTicks());
    }

    @Test void fourHockeyCelebrationsRotateStayBoundedAndWeldSockets() {
        assertEquals(Hockey.ANIM_CELEB_HOT_STICK, Hockey.celebrationAnimAt(0));
        assertEquals(Hockey.ANIM_CELEB_KNEE_SLIDE, Hockey.celebrationAnimAt(1));
        assertEquals(Hockey.ANIM_CELEB_SALUTE, Hockey.celebrationAnimAt(2));
        assertEquals(Hockey.ANIM_CELEB_WINDMILL_PUMP, Hockey.celebrationAnimAt(3));
        assertEquals(Hockey.ANIM_CELEB_HOT_STICK, Hockey.celebrationAnimAt(4));

        HockeyAnimationState st = new HockeyAnimationState();
        HockeyAnimationState.Pose pose = new HockeyAnimationState.Pose();
        HockeyAnimationState.Joints joints = new HockeyAnimationState.Joints();
        float[] pivots = new float[18];
        for (int c = 0; c < 4; c++) {
            HockeyAnimationState.Action action = HockeyAnimationState.Action.byId(Hockey.celebrationAnimAt(c));
            assertTrue(action.isCelebration());
            assertTrue(action.durationTicks >= 45 && action.durationTicks <= 55);
            st.trigger(55, action, 1.0F, 200.0);
            for (int tick = 0; tick < action.durationTicks; tick++) {
                assertTrue(st.sample(55, 200.0 + tick, pose));
                assertPoseBounded(pose);
                assertEquals(action, pose.action);
                HockeyAnimationState.computeJointPivots(pose.bodyPitch, pose.bodyYaw, pose.bodyRoll,
                        pose.bodyDropY, 12.0F, 0.0F, joints, pivots);
                for (int axis = 0; axis < 3; axis++) assertEquals(pivots[axis], pivots[3 + axis], 1.0e-4F);
                double shoulderDistSq = 0.0;
                for (int axis = 0; axis < 3; axis++) {
                    shoulderDistSq += Math.pow(pivots[6 + axis] - pivots[9 + axis], 2);
                }
                assertEquals(100.0, shoulderDistSq, 1.0e-2);
            }
            assertFalse(st.sample(55, 200.0 + action.durationTicks, pose));
        }
    }

    @Test void hockeyCloseupCameraClampsInsideRinkAndSupportsSlowMo() {
        HockeyRinkSpec spec = HockeyRinkSpec.standard(0.0, 65.0, 0.0, true);
        double[] outEarly = new double[6];
        double[] outLate = new double[6];
        // Extreme corner scorer near boards and goal line
        HockeyCloseupCamera.solveLocalSidePush(spec, 16.4, 0.0, 9.5, 17.4, 1.2, 0.0, 1, 5.0, 56.0, outEarly);
        HockeyCloseupCamera.solveLocalSidePush(spec, 16.4, 0.0, 9.5, 17.4, 1.2, 0.0, 1, 44.0, 56.0, outLate);
        for (double[] out : new double[][]{outEarly, outLate}) {
            assertTrue(Math.abs(out[0]) <= spec.halfLength - HockeyCloseupCamera.BOARD_MARGIN + 1.0e-6);
            assertTrue(Math.abs(out[2]) <= spec.halfWidth - HockeyCloseupCamera.BOARD_MARGIN + 1.0e-6);
            assertTrue(out[1] >= HockeyCloseupCamera.MIN_LOCAL_Y - 1.0e-6
                    && out[1] <= HockeyCloseupCamera.MAX_LOCAL_Y + 1.0e-6);
        }
        // Push-in brings camera closer to the celebrating scorer in late phase
        double distEarly = Math.hypot(outEarly[0] - outEarly[3], outEarly[2] - outEarly[5]);
        double distLate = Math.hypot(outLate[0] - outLate[3], outLate[2] - outLate[5]);
        assertTrue(distLate < distEarly, "Closeup should push closer to scorer: early=" + distEarly + " late=" + distLate);

        HockeyCloseupCamera.State cam = new HockeyCloseupCamera.State();
        cam.trigger(10, 20, spec, 1, 17.4, 66.2, 0.0, 14.0, 65.0, 2.0, 100.0, true);
        assertTrue(cam.isActive());
        assertTrue(cam.sampleBlend(110.0) > 0.9);
        assertEquals(HockeyCloseupCamera.SLOWMO_TIME_SCALE, cam.sampleTimeScale(105.0), 1.0e-6);
        cam.disableSlowMo();
        assertEquals(1.0, cam.sampleTimeScale(105.0), 1.0e-6);
        assertEquals(0.0, cam.sampleBlend(100.0 + HockeyCloseupCamera.DEFAULT_DURATION_TICKS + 1.0), 1.0e-6);
        assertFalse(cam.isActive());
    }

    @Test void firstPersonWorldStickDisabledDuringCloseupExternalCameraAndCelebrations() {
        // Only enabled in genuine first-person non-closeup, non-external, non-celebration state
        assertTrue(HockeyPlayerAnimator.shouldRenderFirstPersonWorldStick(true, false, false, false, false));
        // Disabled whenever perspective is not first-person
        assertFalse(HockeyPlayerAnimator.shouldRenderFirstPersonWorldStick(false, false, false, false, false));
        // Disabled whenever camera is in third-person / detached closeup (e.g. SoccerCloseupCamera or HockeyCloseupCamera)
        assertFalse(HockeyPlayerAnimator.shouldRenderFirstPersonWorldStick(true, true, false, false, false));
        // Disabled whenever HockeyCloseupCamera is active
        assertFalse(HockeyPlayerAnimator.shouldRenderFirstPersonWorldStick(true, false, true, false, false));
        // Disabled whenever any external camera (top-down / soccer closeup / cinematic) is active
        assertFalse(HockeyPlayerAnimator.shouldRenderFirstPersonWorldStick(true, false, false, true, false));
        // Disabled during any goal celebration
        assertFalse(HockeyPlayerAnimator.shouldRenderFirstPersonWorldStick(true, false, false, false, true));

        // Third-person stick ice-anchor alignment must skip during all 4 celebrations so stick never stretches
        assertTrue(HockeyPlayerAnimator.shouldAlignThirdPersonStick(HockeyAnimationState.Action.NONE));
        assertTrue(HockeyPlayerAnimator.shouldAlignThirdPersonStick(HockeyAnimationState.Action.SLAPSHOT_WINDUP));
        assertTrue(HockeyPlayerAnimator.shouldAlignThirdPersonStick(HockeyAnimationState.Action.SLAPSHOT_STRIKE));
        assertTrue(HockeyPlayerAnimator.shouldAlignThirdPersonStick(HockeyAnimationState.Action.BUTTERFLY_SAVE));
        for (int c = 0; c < 4; c++) {
            HockeyAnimationState.Action celeb = HockeyAnimationState.Action.byId(Hockey.celebrationAnimAt(c));
            assertFalse(HockeyPlayerAnimator.shouldAlignThirdPersonStick(celeb),
                    "Celebration " + celeb + " must use natural unstretched third-person stick");
        }
    }


    private static void assertAllFinite(HockeyAnimationState.Pose p) {
        assertTrue(Float.isFinite(p.weight));
        assertTrue(Float.isFinite(p.carryYield));
        assertTrue(Float.isFinite(p.bodyPitch) && Float.isFinite(p.bodyYaw) && Float.isFinite(p.bodyRoll));
        assertTrue(Float.isFinite(p.bodyDropY));
        assertTrue(Float.isFinite(p.headPitch) && Float.isFinite(p.headYaw));
        assertTrue(Float.isFinite(p.rightArmPitch) && Float.isFinite(p.rightArmYaw) && Float.isFinite(p.rightArmRoll));
        assertTrue(Float.isFinite(p.leftArmPitch) && Float.isFinite(p.leftArmYaw) && Float.isFinite(p.leftArmRoll));
        assertTrue(Float.isFinite(p.rightLegPitch) && Float.isFinite(p.rightLegYaw) && Float.isFinite(p.rightLegRoll));
        assertTrue(Float.isFinite(p.leftLegPitch) && Float.isFinite(p.leftLegYaw) && Float.isFinite(p.leftLegRoll));
        assertTrue(Float.isFinite(p.fpTx) && Float.isFinite(p.fpTy) && Float.isFinite(p.fpTz));
        assertTrue(Float.isFinite(p.fpRxDeg) && Float.isFinite(p.fpRyDeg) && Float.isFinite(p.fpRzDeg));
        assertTrue(Float.isFinite(p.tpTz) && Float.isFinite(p.tpRxDeg) && Float.isFinite(p.tpRzDeg));
    }

    private static void assertPoseBounded(HockeyAnimationState.Pose p) {
        assertAllFinite(p);
        assertTrue(Math.abs(p.bodyPitch) <= 0.85F, "bodyPitch=" + p.bodyPitch);
        assertTrue(Math.abs(p.bodyYaw) <= 1.05F, "bodyYaw=" + p.bodyYaw);
        assertTrue(Math.abs(p.bodyRoll) <= 0.65F, "bodyRoll=" + p.bodyRoll);
        assertTrue(Math.abs(p.rightArmPitch) <= 2.45F, "rightArmPitch=" + p.rightArmPitch);
        assertTrue(Math.abs(p.leftArmPitch) <= 2.25F, "leftArmPitch=" + p.leftArmPitch);
        assertTrue(Math.abs(p.rightArmYaw) <= 1.35F, "rightArmYaw=" + p.rightArmYaw);
        assertTrue(Math.abs(p.leftArmYaw) <= 1.35F, "leftArmYaw=" + p.leftArmYaw);
    }

    @Test
    void allDiscreteActionsAdvanceRemainBoundedAndAutoReset() {
        HockeyAnimationState.Action[] discretes = new HockeyAnimationState.Action[]{
                HockeyAnimationState.Action.WRIST_SHOT,
                HockeyAnimationState.Action.SLAPSHOT_STRIKE,
                HockeyAnimationState.Action.PASS,
                HockeyAnimationState.Action.SAUCER_PASS,
                HockeyAnimationState.Action.DEKE_LEFT,
                HockeyAnimationState.Action.DEKE_RIGHT,
                HockeyAnimationState.Action.POKE_CHECK
        };
        HockeyAnimationState st = new HockeyAnimationState();
        HockeyAnimationState.Pose pose = new HockeyAnimationState.Pose();
        int entityId = 42;

        for (HockeyAnimationState.Action action : discretes) {
            st.trigger(entityId, action, 1.0F, 100.0);
            assertTrue(st.sample(entityId, 100.0, pose), action + " should be active at start");
            assertEquals(action, pose.action);
            float maxWeight = 0.0F;
            for (int step = 0; step < action.durationTicks * 2; step++) {
                double t = 100.0 + step * 0.5;
                assertTrue(st.sample(entityId, t, pose), action + " active at t=" + t);
                assertPoseBounded(pose);
                maxWeight = Math.max(maxWeight, pose.weight);
            }
            assertTrue(maxWeight >= 0.90F, action + " should reach full intensity");
            assertFalse(st.sample(entityId, 100.0 + action.durationTicks, pose), action + " must expire cleanly");
            assertEquals(HockeyAnimationState.Action.NONE, pose.action);
            assertEquals(0.0F, pose.weight, 1.0e-5F);
        }

        // Verify left/right deke mirror horizontally
        st.trigger(entityId, HockeyAnimationState.Action.DEKE_LEFT, 1.0F, 200.0);
        st.sample(entityId, 205.0, pose);
        float leftYaw = pose.bodyYaw;
        float leftFpTx = pose.fpTx;
        st.trigger(entityId, HockeyAnimationState.Action.DEKE_RIGHT, 1.0F, 220.0);
        st.sample(entityId, 225.0, pose);
        assertEquals(-leftYaw, pose.bodyYaw, 1.0e-4F);
        assertEquals(-leftFpTx, pose.fpTx, 1.0e-4F);
    }

    @Test
    void continuousWindupStopAndSlapDemoChainWorkSmoothly() {
        HockeyAnimationState st = new HockeyAnimationState();
        HockeyAnimationState.Pose pose = new HockeyAnimationState.Pose();
        int id = 7;

        // Windup ramps monotonically with charge
        st.setContinuous(id, HockeyAnimationState.Action.SLAPSHOT_WINDUP, 0.25F, 10.0);
        assertTrue(st.sample(id, 10.0, pose));
        assertEquals(HockeyAnimationState.Action.SLAPSHOT_WINDUP, pose.action);
        float lowArmPitch = pose.rightArmPitch;
        float lowFpTy = pose.fpTy;
        st.setContinuous(id, HockeyAnimationState.Action.SLAPSHOT_WINDUP, 1.0F, 11.0);
        for (int i = 0; i < 12; i++) {
            assertTrue(st.sample(id, 12.0 + i, pose));
            assertPoseBounded(pose);
        }
        assertTrue(pose.rightArmPitch < lowArmPitch, "full charge raises right arm higher");
        assertTrue(pose.fpTy > lowFpTy, "full charge lifts first-person stick higher");

        // Hockey stop clears cleanly at intensity 0
        st.setContinuous(id, HockeyAnimationState.Action.HOCKEY_STOP, 0.9F, 30.0);
        assertTrue(st.sample(id, 30.0, pose));
        assertEquals(HockeyAnimationState.Action.HOCKEY_STOP, pose.action);
        assertPoseBounded(pose);
        assertTrue(Math.abs(pose.bodyRoll) > 0.1F);
        st.setContinuous(id, HockeyAnimationState.Action.HOCKEY_STOP, 0.0F, 31.0);
        assertFalse(st.sample(id, 31.0, pose));

        // Slap demo auto-chains windup -> strike -> idle
        st.triggerSlapDemo(id, 50.0);
        assertTrue(st.sample(id, 54.0, pose));
        assertEquals(HockeyAnimationState.Action.SLAPSHOT_WINDUP, pose.action);
        assertTrue(st.sample(id, 50.0 + HockeyAnimationState.SLAP_DEMO_WINDUP_TICKS + 2.0, pose));
        assertEquals(HockeyAnimationState.Action.SLAPSHOT_STRIKE, pose.action);
        assertPoseBounded(pose);
        assertFalse(st.sample(id, 50.0 + HockeyAnimationState.SLAP_DEMO_WINDUP_TICKS
                + HockeyAnimationState.Action.SLAPSHOT_STRIKE.durationTicks + 0.1, pose));
    }

    @Test
    void dynamicPuckTrackerRespectsSignsClampsBehindDecayAndBlendExclusion() {
        HockeyAnimationState.PuckTrackState track = new HockeyAnimationState.PuckTrackState();

        // Front-right puck (+lat) -> +aimYaw (ModelPart right), -fpRyDeg (1st-person turn right), +fpTx
        for (int i = 0; i < 40; i++) {
            HockeyAnimationState.solvePuckTracking(true, 1.0, 0.55, 0.04, 0.0, false, 0.05, track);
        }
        assertTrue(track.aimYaw > 0.25F && track.aimYaw <= HockeyAnimationState.MAX_AIM_YAW_RAD);
        assertTrue(track.bladeTilt > 0.05F && track.bladeTilt <= HockeyAnimationState.MAX_BLADE_TILT_RAD);
        assertTrue(track.trackWeight > 0.90F);
        HockeyAnimationState.Pose carryRight = new HockeyAnimationState.Pose();
        HockeyAnimationState.evaluateCarryPose(track, false, carryRight);
        assertTrue(carryRight.bodyYaw > 0.0F);
        assertTrue(carryRight.fpTx > 0.0F);
        assertTrue(carryRight.fpRyDeg < 0.0F);

        // Front-left puck (-lat) -> opposite sign
        track.reset();
        for (int i = 0; i < 40; i++) {
            HockeyAnimationState.solvePuckTracking(true, 1.0, -0.55, 0.04, 0.0, false, 0.05, track);
        }
        assertTrue(track.aimYaw < -0.25F && track.aimYaw >= -HockeyAnimationState.MAX_AIM_YAW_RAD);
        assertTrue(track.bladeTilt < -0.05F && track.bladeTilt >= -HockeyAnimationState.MAX_BLADE_TILT_RAD);

        // Extreme far-right puck stays clamped inside physiological bounds
        track.reset();
        for (int i = 0; i < 40; i++) {
            HockeyAnimationState.solvePuckTracking(true, 0.2, 2.0, 0.04, 0.0, false, 0.05, track);
        }
        assertTrue(Math.abs(track.aimYaw) <= HockeyAnimationState.MAX_AIM_YAW_RAD + 1.0e-5F);
        assertTrue(Math.abs(track.reachPitch) <= Math.max(Math.abs(HockeyAnimationState.MIN_REACH_PITCH_RAD),
                HockeyAnimationState.MAX_REACH_PITCH_RAD) + 1.0e-5F);
        assertTrue(Math.abs(track.bladeTilt) <= HockeyAnimationState.MAX_BLADE_TILT_RAD + 1.0e-5F);

        // Far front vs close front: reachPitch increases when reaching forward
        HockeyAnimationState.PuckTrackState nearTrack = new HockeyAnimationState.PuckTrackState();
        HockeyAnimationState.PuckTrackState farTrack = new HockeyAnimationState.PuckTrackState();
        for (int i = 0; i < 40; i++) {
            HockeyAnimationState.solvePuckTracking(true, 0.5, 0.0, 0.04, 0.0, false, 0.05, nearTrack);
            HockeyAnimationState.solvePuckTracking(true, 1.8, 0.0, 0.04, 0.0, false, 0.05, farTrack);
        }
        assertTrue(farTrack.reachPitch > nearTrack.reachPitch, "reaching further increases reachPitch");

        // Behind body decays smoothly back to 0 without snapping arms backwards
        for (int i = 0; i < 40; i++) {
            HockeyAnimationState.solvePuckTracking(true, -1.0, 0.2, 0.04, 0.0, false, 0.05, track);
        }
        assertEquals(0.0F, track.aimYaw, 0.01F);
        assertEquals(0.0F, track.reachPitch, 0.01F);
        assertEquals(0.0F, track.bladeTilt, 0.01F);
        assertEquals(0.0F, track.trackWeight, 0.01F);

        // Stickhandle sway activates while moving and decays while braking
        for (int i = 0; i < 20; i++) {
            HockeyAnimationState.solvePuckTracking(true, 1.0, 0.0, 0.04, 4.5, false, 0.05, nearTrack);
        }
        float maxSway = 0.0F;
        for (int i = 0; i < 20; i++) {
            HockeyAnimationState.solvePuckTracking(true, 1.0, 0.0, 0.04, 4.5, false, 0.05, nearTrack);
            maxSway = Math.max(maxSway, Math.abs(nearTrack.stickhandleSway));
        }
        assertTrue(maxSway > 0.01F, "moving carry should oscillate stickhandle sway");
        for (int i = 0; i < 30; i++) {
            HockeyAnimationState.solvePuckTracking(true, 1.0, 0.0, 0.04, 4.5, true, 0.05, nearTrack);
        }
        assertTrue(Math.abs(nearTrack.stickhandleSway) < 0.005F, "braking suppresses sway");

        // Carry yields cleanly during peak strike and recovers afterward
        HockeyAnimationState st = new HockeyAnimationState();
        st.trigger(99, HockeyAnimationState.Action.SLAPSHOT_STRIKE, 1.0F, 0.0);
        HockeyAnimationState.Pose strike = new HockeyAnimationState.Pose();
        HockeyAnimationState.Pose blended = new HockeyAnimationState.Pose();
        assertTrue(st.sample(99, 2.0, strike));
        assertEquals(0.0F, HockeyAnimationState.carryBlendWeight(strike), 1.0e-4F);
        HockeyAnimationState.blendCarryAndStrike(carryRight, strike, blended);
        assertEquals(strike.bodyYaw, blended.bodyYaw, 1.0e-4F);
        assertEquals(1.0F, HockeyAnimationState.carryBlendWeight(null), 1.0e-4F);
        assertTrue(st.sample(99, 13.0, strike));
        assertTrue(HockeyAnimationState.carryBlendWeight(strike) > 0.80F, "carry recovers during follow-through end");
    }

    @Test
    void jointWeldPreservesSocketDistancesUnderExtremeTorsoAnglesAndRestoresNeutral() {
        float[] neutral = new float[18];
        float[] posed = new float[18];
        HockeyAnimationState.Joints joints = new HockeyAnimationState.Joints();

        // Neutral standing pivots must match vanilla PlayerEntityModel sockets exactly
        HockeyAnimationState.computeJointPivots(0.0F, 0.0F, 0.0F, 0.0F, 12.0F, 0.0F, joints, neutral);
        assertArrayEquals(new float[]{
                0.0F, 0.0F, 0.0F,      // body
                0.0F, 0.0F, 0.0F,      // head
                -5.0F, 2.0F, 0.0F,     // rightArm
                5.0F, 2.0F, 0.0F,      // leftArm
                -1.9F, 12.0F, 0.0F,    // rightLeg
                1.9F, 12.0F, 0.0F      // leftLeg
        }, neutral, 1.0e-4F);

        // Extreme combined slapshot torso lean, twist, roll and crouch drop
        float pitch = 0.45F, yaw = -0.68F, roll = 0.28F, dropY = 1.15F;
        HockeyAnimationState.computeJointPivots(pitch, yaw, roll, dropY, 12.0F, 0.0F, joints, posed);
        float hipX = 0.0F, hipY = 12.0F + dropY, hipZ = 0.0F;

        double bodyDist = dist(posed[0], posed[1], posed[2], hipX, hipY, hipZ);
        double headDist = dist(posed[3], posed[4], posed[5], hipX, hipY, hipZ);
        double rArmDist = dist(posed[6], posed[7], posed[8], hipX, hipY, hipZ);
        double lArmDist = dist(posed[9], posed[10], posed[11], hipX, hipY, hipZ);
        double shoulderSpan = dist(posed[6], posed[7], posed[8], posed[9], posed[10], posed[11]);

        assertEquals(12.0, bodyDist, 1.0e-3);
        assertEquals(12.0, headDist, 1.0e-3);
        assertEquals(Math.hypot(5.0, 10.0), rArmDist, 1.0e-3);
        assertEquals(Math.hypot(5.0, 10.0), lArmDist, 1.0e-3);
        assertEquals(10.0, shoulderSpan, 1.0e-3);

        // Maid-scaled carry stays strictly bounded and gentler than player carry
        HockeyAnimationState.PuckTrackState track = new HockeyAnimationState.PuckTrackState();
        for (int i = 0; i < 40; i++) {
            HockeyAnimationState.solvePuckTracking(true, 1.2, 0.4, 0.04, 2.0, false, 0.05, track);
        }
        HockeyAnimationState.Pose playerCarry = new HockeyAnimationState.Pose();
        HockeyAnimationState.Pose maidCarry = new HockeyAnimationState.Pose();
        HockeyAnimationState.evaluateCarryPose(track, false, playerCarry);
        HockeyAnimationState.evaluateCarryPose(track, true, maidCarry);
        assertPoseBounded(playerCarry);
        assertPoseBounded(maidCarry);
        assertTrue(Math.abs(maidCarry.bodyPitch) < Math.abs(playerCarry.bodyPitch));
        assertTrue(Math.abs(maidCarry.bodyYaw) < Math.abs(playerCarry.bodyYaw));
    }

    private static double dist(float ax, float ay, float az, float bx, float by, float bz) {
        double dx = ax - bx, dy = ay - by, dz = az - bz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
