package io.github.hiroaaaa.ballsports.sport.soccer;

import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerAnimationStateTest {

    @Test void celebrationsHaveDistinctPosesAndReturnToRest() {
        SoccerAnimationState.Pose p = new SoccerAnimationState.Pose();
        int count = 0;
        for (SoccerAnimationState.Action a : SoccerAnimationState.Action.values()) {
            if (!a.celebration()) continue;
            count++;
            assertSame(a,SoccerAnimationState.Action.byId(a.id));
            SoccerAnimationState.evaluatePose(a,.32F,1,true,p);
            assertTrue(p.weight > .9);
            if (a == SoccerAnimationState.Action.CELEBRATE_TURN) assertTrue(p.lift > .85 && p.turn > 3);
            if (a == SoccerAnimationState.Action.CELEBRATE_WINGS) assertTrue(p.leftArmRoll < -1);
            if (a == SoccerAnimationState.Action.CELEBRATE_ARCHER) assertTrue(p.leftArmPitch < -2);
            SoccerAnimationState.evaluatePose(a,1,1,true,p);
            assertEquals(0,p.weight,1e-5);
            assertEquals(0,p.lift,1e-5);
        }
        assertEquals(4,count);
    }

    @Test void shoulderAndHipSocketsRemainAttachedThroughoutEveryAction() {
        SoccerAnimationState.Joints j = new SoccerAnimationState.Joints();
        SoccerAnimationState.Pose p = new SoccerAnimationState.Pose();
        for (SoccerAnimationState.Action a : SoccerAnimationState.Action.values()) {
            for (int i = 0; i <= 40; i++) for (boolean right : new boolean[]{true, false}) {
                SoccerAnimationState.evaluatePose(a, i / 40F, 1, right, p);
                j.set(p.bodyPitch,p.bodyYaw,p.bodyRoll,12,0);
                for (float side : new float[]{-5,5,-1.9F,1.9F}) {
                    float h = Math.abs(side) == 5 ? 10 : 0;
                    double dx = j.x(side,h)-j.x(0,12), dy = j.y(side,h)-j.y(0,12), dz = j.z(side,h)-j.z(0,12);
                    assertEquals(Math.hypot(side,12-h),Math.sqrt(dx*dx+dy*dy+dz*dz),1e-5);
                }
            }
        }
    }

    @Test void routineTapCannotEraseStrikeOrDive() {
        for (SoccerAnimationState.Action action : new SoccerAnimationState.Action[] {
                SoccerAnimationState.Action.KICK_SHOOT, SoccerAnimationState.Action.GK_DIVE}) {
            SoccerAnimationState.Tracker tracker = new SoccerAnimationState.Tracker();
            SoccerAnimationState.Pose pose = new SoccerAnimationState.Pose();
            tracker.trigger(1,action,1,1,0);
            tracker.trigger(1,SoccerAnimationState.Action.DRIBBLE_TAP,1,1,2);
            assertTrue(tracker.sample(1,3,pose));
            assertEquals(action,pose.action);
        }
    }

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    @Test
    void allDiscreteActionsAdvanceProgressAutoResetAndProduceExpectedKinematics() {
        SoccerAnimationState.Tracker tracker = new SoccerAnimationState.Tracker();
        SoccerAnimationState.Pose pose = new SoccerAnimationState.Pose();
        int entityId = 42;

        SoccerAnimationState.Action[] discrete = new SoccerAnimationState.Action[]{
                SoccerAnimationState.Action.DRIBBLE_TAP,
                SoccerAnimationState.Action.CUTBACK,
                SoccerAnimationState.Action.KICK_SHOOT,
                SoccerAnimationState.Action.KICK_LOB,
                SoccerAnimationState.Action.KICK_PASS,
                SoccerAnimationState.Action.TACKLE_LUNGE,
                SoccerAnimationState.Action.HEADER,
                SoccerAnimationState.Action.GK_DIVE,
                SoccerAnimationState.Action.CLOSEUP_SHOOT,
                SoccerAnimationState.Action.CLOSEUP_VOLLEY,
                SoccerAnimationState.Action.CLOSEUP_HEADER
        };

        double t = 100.0;
        for (SoccerAnimationState.Action act : discrete) {
            tracker.trigger(entityId, act, 0.9F, 1, t);
            assertEquals(act, tracker.currentAction(entityId, t + 0.5));
            assertTrue(tracker.sample(entityId, t + act.durationTicks * 0.45, pose),
                    "Action " + act + " must produce an active pose mid-clip");
            assertEquals(act, pose.action);
            assertTrue(pose.weight > 0.25F, "Action " + act + " must have visible weight mid-clip");

            if (act == SoccerAnimationState.Action.KICK_SHOOT) {
                assertTrue(pose.rightLegPitch < -0.5F, "Shoot follow-through must drive kicking leg forward");
            } else if (act == SoccerAnimationState.Action.KICK_LOB) {
                assertTrue(pose.rightLegPitch < -0.4F && pose.bodyPitch < 0.0F,
                        "Lob follow-through must scoop leg forward and lean torso back");
            } else if (act == SoccerAnimationState.Action.KICK_PASS) {
                assertTrue(pose.rightLegYaw > 0.1F, "Inside-foot pass must open kicking hip outward");
            } else if (act == SoccerAnimationState.Action.TACKLE_LUNGE) {
                assertTrue(pose.rightLegPitch < -0.5F && pose.leftLegPitch > 0.25F && pose.bodyPitch > 0.15F,
                        "Tackle lunge must extend front leg forward, trail rear leg, and lean torso low");
            } else if (act == SoccerAnimationState.Action.HEADER) {
                assertTrue(pose.hasHeadOverride && pose.headPitch > 0.1F,
                        "Header must drive forward head nod override");
            } else if (act == SoccerAnimationState.Action.GK_DIVE) {
                assertTrue(pose.bodyRoll > 0.35F && pose.rightArmPitch < -0.8F,
                        "Right GK dive must roll body laterally and stretch arms out");
            } else if (act == SoccerAnimationState.Action.CLOSEUP_SHOOT) {
                assertTrue(pose.rightLegPitch < -0.95F && Math.abs(pose.bodyYaw) > 0.25F,
                        "Closeup shoot must drive an exaggerated high kicking swing and torso twist");
            } else if (act == SoccerAnimationState.Action.CLOSEUP_VOLLEY) {
                assertTrue(pose.rightLegPitch < -0.95F && Math.abs(pose.bodyRoll) > 0.30F,
                        "Closeup volley must drive acrobatic lateral tilt and sweeping leg swing");
            } else if (act == SoccerAnimationState.Action.CLOSEUP_HEADER) {
                assertTrue(pose.hasHeadOverride && pose.headPitch > 0.25F && pose.bodyPitch > 0.15F,
                        "Closeup header must drive explosive forward head and upper-body snap");
            }

            // Auto-reset cleanly once durationTicks have elapsed.
            double afterEnd = t + act.durationTicks + 0.5;
            assertFalse(tracker.sample(entityId, afterEnd, pose),
                    "Action " + act + " must auto-reset after duration");
            assertEquals(SoccerAnimationState.Action.NONE, tracker.currentAction(entityId, afterEnd));
            t += 30.0;
        }
    }

    @Test
    void dribbleTapAlternatesLeftAndRightFootAutomatically() {
        SoccerAnimationState.Tracker tracker = new SoccerAnimationState.Tracker();
        SoccerAnimationState.Pose p1 = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose p2 = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose p3 = new SoccerAnimationState.Pose();

        tracker.trigger(7, SoccerAnimationState.Action.DRIBBLE_TAP, 0.8F, 0, 10.0);
        boolean f1 = tracker.isRightFoot(7);
        assertTrue(tracker.sample(7, 14.0, p1));

        tracker.trigger(7, SoccerAnimationState.Action.DRIBBLE_TAP, 0.8F, 0, 20.0);
        boolean f2 = tracker.isRightFoot(7);
        assertTrue(tracker.sample(7, 24.0, p2));

        tracker.trigger(7, SoccerAnimationState.Action.DRIBBLE_TAP, 0.8F, 0, 30.0);
        boolean f3 = tracker.isRightFoot(7);
        assertTrue(tracker.sample(7, 34.0, p3));

        assertTrue(f1, "First auto dribble tap starts on right foot");
        assertFalse(f2, "Second auto dribble tap alternates to left foot");
        assertTrue(f3, "Third auto dribble tap alternates back to right foot");
        assertTrue(p1.rightLegPitch < p1.leftLegPitch, "Right-foot tap must swing right leg forward");
        assertTrue(p2.leftLegPitch < p2.rightLegPitch, "Left-foot tap must swing left leg forward");
    }

    @Test
    void chargeWindupScalesSmoothlyClearsOnKickAndExpiresWhenStale() {
        SoccerAnimationState.Tracker tracker = new SoccerAnimationState.Tracker();
        SoccerAnimationState.Pose low = new SoccerAnimationState.Pose();
        SoccerAnimationState.Pose high = new SoccerAnimationState.Pose();

        tracker.setCharge(99, true, 0.2F, true, 50.0);
        assertEquals(SoccerAnimationState.Action.CHARGE_WINDUP, tracker.currentAction(99, 50.0));
        assertTrue(tracker.sample(99, 50.0, low));

        tracker.setCharge(99, true, 0.95F, true, 55.0);
        assertTrue(tracker.sample(99, 55.0, high));
        assertTrue(high.rightLegPitch > low.rightLegPitch && high.rightLegPitch > 0.8F,
                "Higher charge must pull kicking leg farther back");
        assertTrue(high.rightArmRoll > 0.4F && high.leftArmRoll < -0.4F,
                "Charge windup must spread both arms for balance");

        // Firing shoot kick immediately supersedes charge windup and settles to NONE after clip ends.
        tracker.trigger(99, SoccerAnimationState.Action.KICK_SHOOT, 0.95F, 1, 56.0);
        assertEquals(SoccerAnimationState.Action.KICK_SHOOT, tracker.currentAction(99, 58.0));
        assertEquals(SoccerAnimationState.Action.NONE, tracker.currentAction(99, 80.0));

        // Stale uncancelled charge auto-expires cleanly.
        tracker.setCharge(101, true, 0.5F, true, 100.0);
        assertEquals(SoccerAnimationState.Action.CHARGE_WINDUP, tracker.currentAction(101, 110.0));
        assertEquals(SoccerAnimationState.Action.NONE, tracker.currentAction(101, 130.0));
    }

    @Test
    void playerAndMaidAnimatorsRespectYsmSafetyGuards() throws Exception {
        String playerMixin = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin/PlayerEntityModelMixin.java")),
                StandardCharsets.UTF_8);
        int ysmIdx = playerMixin.indexOf("YsmBridge.hasExplicitYsmModel(player)");
        int soccerIdx = playerMixin.indexOf("SoccerPlayerAnimator.apply(");
        assertTrue(ysmIdx > 0 && soccerIdx > ysmIdx,
                "PlayerEntityModelMixin must guard explicit YSM models before running SoccerPlayerAnimator");

        String maidAnim = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/soccer/client/SoccerMaidClientAnimator.java")),
                StandardCharsets.UTF_8);
        assertTrue(maidAnim.contains("isYsmModel()"), "Maid soccer animator must explicitly skip YSM maids");
    }
}
