package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyAnimationState;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class YsmRigTest {
    // Simulate only the public channels used by the optional YSM 2.6.5 adapter.
    public static final class Bone {
        final String name;
        final float[] channels = {1.2F, .6F, .4F, .2F, .3F, .8F};
        Bone(String name) { this.name = name; }
        public String OOO0oooOOo00OOooo0OooOOo() { return name; }
        public Vector3f O0OO0O0o00o0o00oOoO0o0oO() { return new Vector3f(.1F, 0, 0); }
        public float oOo0OO0O0o000OO0O000oo0o() { return channels[0]; }
        public float oOoo00O0o0oO0o0oO00OO0O0() { return channels[1]; }
        public float OO000o0ooOooooOOOOO0Ooo0() { return channels[2]; }
        public float OOo0o0000Ooo0o00OO0oOOoO() { return channels[3]; }
        public float Oo0O0OoOo0O0oOoo0000O0oO() { return channels[4]; }
        public float O0o0OoOOooOo0O0OOoo0Oo00() { return channels[5]; }
        public void oOo0OO0O0o000OO0O000oo0o(float v) { channels[0] = v; }
        public void oOoo00O0o0oO0o0oO00OO0O0(float v) { channels[1] = v; }
        public void OO000o0ooOooooOOOOO0Ooo0(float v) { channels[2] = v; }
        public void OOo0o0000Ooo0o00OO0oOOoO(float v) { channels[3] = v; }
        public void Oo0O0OoOo0O0oOoo0000O0oO(float v) { channels[4] = v; }
        public void O0o0OoOOooOo0O0OOoo0Oo00(float v) { channels[5] = v; }
    }

    public static final class Model {
        Bone arm = new Bone("RightArm");
        final Bone knee = new Bone("left_lower_leg"),
                thigh = new Bone("RightThigh"), shin = new Bone("RightShin"), hair = new Bone("Bangs");
        public Model O00OOOo00Oo0OO0000oOo0oo() { return this; }
        public Map<Integer, Bone> OO000o0ooOooooOOOOO0Ooo0() {
            return Map.of(1, arm, 2, knee, 3, thigh, 4, hair, 5, shin);
        }
    }

    @Test void replacesAirbornePoseAndRestoresAllChannelsOnFailure() {
        Model m = new Model();
        float[] before = m.arm.channels.clone();
        HockeyAnimationState.Pose pose = new HockeyAnimationState.Pose();
        HockeyAnimationState.evaluateCarryPose(new HockeyAnimationState.PuckTrackState(), true, pose);
        assertThrows(IllegalStateException.class, () -> {
            try (YsmRig.Frame frame = YsmRig.bind(m)) {
                frame.skate(pose, .7F);
                assertEquals(.1F - pose.rightArmPitch, m.arm.channels[0], .0001F);
                assertNotEquals(before[0], m.knee.channels[0]);
                assertEquals(0, m.knee.channels[4]);
                assertArrayEquals(before, m.hair.channels);
                float grip = m.arm.channels[0];
                HockeyAnimationState tracker = new HockeyAnimationState();
                tracker.trigger(1, HockeyAnimationState.Action.SLAPSHOT_STRIKE, 1, 0);
                assertTrue(tracker.sample(1, 5, pose));
                frame.skate(pose, 0);
                assertNotEquals(grip, m.arm.channels[0]);
                throw new IllegalStateException("cancelled layer");
            }
        });
        assertArrayEquals(before, m.knee.channels);
        assertArrayEquals(before, m.arm.channels);
    }

    @Test void wardrobeCanReplaceAJointInTheSameModel() throws ReflectiveOperationException {
        Model model = new Model();
        Bone old = model.arm;
        try (YsmRig.Frame ignored = YsmRig.bind(model)) {
            assertNotNull(ignored);
        }
        model.arm = new Bone("RightArm");
        model.arm.channels[3] = .71F;
        try (YsmRig.Frame frame = YsmRig.bind(model)) {
            frame.skate(new HockeyAnimationState.Pose(), 0);
            assertEquals(0, model.arm.channels[3]);
            assertEquals(.2F, old.channels[3]);
        }
        assertEquals(.71F, model.arm.channels[3]);
    }

    @Test void customNamesPartialSkeletonAndNestedDraw() throws ReflectiveOperationException {
        assertEquals("rightleg", YsmRig.jointKey("mixamorig:RightUpLeg"));
        assertEquals("rightlowerleg", YsmRig.jointKey("mixamorig:RightLeg"));
        assertEquals("leftarm", YsmRig.jointKey("arm_l"));
        assertNull(YsmRig.jointKey("RightHandLocator"));
        assertNull(YsmRig.bind(new Object()));
        assertNull(YsmRig.bind(null));
        Model m = new Model();
        SoccerAnimationState.Pose pose = new SoccerAnimationState.Pose();
        SoccerAnimationState.evaluatePose(SoccerAnimationState.Action.FLYING_KICK, .52F, 1, true, pose);
        try (YsmRig.Frame outer = YsmRig.bind(m)) {
            outer.kick(pose);
            assertEquals(.1F - pose.rightLegPitch, m.thigh.channels[0], .0001F);
            float[] kicking = m.thigh.channels.clone();
            try (YsmRig.Frame inner = YsmRig.bind(m)) {
                inner.skate(new HockeyAnimationState.Pose(), 1);
            }
            assertArrayEquals(kicking, m.thigh.channels);
        }
        assertEquals(1.2F, m.thigh.channels[0]);
    }

    @Test void seatedCardsAndHammerDoNotEraseMountOrLegPose() throws ReflectiveOperationException {
        Model m = new Model();
        float[] before = m.arm.channels.clone();
        var pose = new io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose();
        try (YsmRig.Frame frame = YsmRig.bind(m)) {
            frame.sit();
            assertEquals(1.58F, m.thigh.channels[0], .0001F);
            assertEquals(-1.36F, m.shin.channels[0], .0001F);
            assertEquals(before[4], m.thigh.channels[4]);
            float[] seated = m.thigh.channels.clone();
            pose.rightArmRotX = -.82F;
            frame.play(pose, null, 0);
            assertEquals(.92F, m.arm.channels[0], .0001F);
            pose.rightArmRotX = -2.4F;
            pose.rightForeArmRotX = -.5F;
            frame.play(pose, null, 0);
            assertEquals(2.725F, m.arm.channels[0], .0001F);
            assertEquals(before[4], m.arm.channels[4]);
            assertArrayEquals(seated, m.thigh.channels);
            assertArrayEquals(before, m.knee.channels);
            assertArrayEquals(before, m.hair.channels);
        }
        assertArrayEquals(before, m.arm.channels);
        assertArrayEquals(before, m.thigh.channels);
        assertArrayEquals(before, m.shin.channels);
    }
}
