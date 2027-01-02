package io.github.hiroaaaa.ballsports.compat.maid.client;

import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyAnimationState;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class YsmRigTest {
    // Simulate the public channels used by the optional YSM 2.6.2 (Forge 1.20.1) adapter.
    public static final class Bone262 {
        final String name;
        final float[] channels = {1.2F, .6F, .4F, .2F, .3F, .8F};
        Bone262(String name) { this.name = name; }
        public String OOO0o0OoOoooo0oooOO00oo0() { return name; }
        public Vector3f OoOoO0oo0o0oo0OoOO0OOOo0() { return new Vector3f(.1F, 0, 0); }
        public float Ooo0oOo0oo0ooO0OO0oo000o() { return channels[0]; }
        public float Oooo0O0oo000OoOoO0ooooOo() { return channels[1]; }
        public float Ooo0oooO0oOOo0o0o0oO0O0o() { return channels[2]; }
        public float oo00OO0o0oo00oO0O00ooooo() { return channels[3]; }
        public float o0OoO0O0OoO0oOoOO0oOooO0() { return channels[4]; }
        public float ooOo0O0oooO00OoO0ooOO0O0() { return channels[5]; }
        public void Ooo0oOo0oo0ooO0OO0oo000o(float v) { channels[0] = v; }
        public void Oooo0O0oo000OoOoO0ooooOo(float v) { channels[1] = v; }
        public void Ooo0oooO0oOOo0o0o0oO0O0o(float v) { channels[2] = v; }
        public void oo00OO0o0oo00oO0O00ooooo(float v) { channels[3] = v; }
        public void o0OoO0O0OoO0oOoOO0oOooO0(float v) { channels[4] = v; }
        public void ooOo0O0oooO00OoO0ooOO0O0(float v) { channels[5] = v; }
    }

    public static final class Model262 {
        Bone262 arm = new Bone262("RightArm");
        final Bone262 knee = new Bone262("left_lower_leg"),
                thigh = new Bone262("RightThigh"), shin = new Bone262("RightShin"), hair = new Bone262("Bangs");
        public Model262 o0Oo0oOo0oOoOoooO0oOo00O() { return this; }
        public Map<Integer, Bone262> Ooo0oooO0oOOo0o0o0oO0O0o() {
            return Map.of(1, arm, 2, knee, 3, thigh, 4, hair, 5, shin);
        }
    }

    // Also verify YSM 2.6.5 (Forge 1.20.1) layout compatibility.
    public static final class Bone265 {
        final String name;
        final float[] channels = {1.2F, .6F, .4F, .2F, .3F, .8F};
        Bone265(String name) { this.name = name; }
        public String oOOo0Ooo0oOoo0O0OOOOo0oo() { return name; }
        public Vector3f OO0ooO00OoO00o0OO0OOooO0() { return new Vector3f(.1F, 0, 0); }
        public float Oo0Oo0o00O00Oo0OOoOOoooo() { return channels[0]; }
        public float o0OOooo0o0OO00OoOOOo0o0O() { return channels[1]; }
        public float O00OOOooOoooOoo0o0o0oO0O() { return channels[2]; }
        public float oOOOo0OOO0ooooo0O00OO0o0() { return channels[3]; }
        public float OOOOo0O0oO0OOo0O0O0Oo0O0() { return channels[4]; }
        public float Ooooo0oooO0oooOOOoO0000O() { return channels[5]; }
        public void Oo0Oo0o00O00Oo0OOoOOoooo(float v) { channels[0] = v; }
        public void o0OOooo0o0OO00OoOOOo0o0O(float v) { channels[1] = v; }
        public void O00OOOooOoooOoo0o0o0oO0O(float v) { channels[2] = v; }
        public void oOOOo0OOO0ooooo0O00OO0o0(float v) { channels[3] = v; }
        public void OOOOo0O0oO0OOo0O0O0Oo0O0(float v) { channels[4] = v; }
        public void Ooooo0oooO0oooOOOoO0000O(float v) { channels[5] = v; }
    }

    public static final class Model265 {
        Bone265 arm = new Bone265("RightArm");
        final Bone265 knee = new Bone265("left_lower_leg"),
                thigh = new Bone265("RightThigh"), shin = new Bone265("RightShin");
        public Model265 OOOoOO000000o0o0oOooo0o0() { return this; }
        public Map<Integer, Bone265> O00OOOooOoooOoo0o0o0oO0O() {
            return Map.of(1, arm, 2, knee, 3, thigh, 4, shin);
        }
    }

    @Test void replacesAirbornePoseAndRestoresAllChannelsOnFailure() {
        Model262 m = new Model262();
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

    @Test void supportsYsm265Forge1201LayoutAsWell() throws ReflectiveOperationException {
        Model265 m = new Model265();
        float[] before = m.arm.channels.clone();
        HockeyAnimationState.Pose pose = new HockeyAnimationState.Pose();
        HockeyAnimationState.evaluateCarryPose(new HockeyAnimationState.PuckTrackState(), true, pose);
        try (YsmRig.Frame frame = YsmRig.bind(m)) {
            assertNotNull(frame);
            frame.skate(pose, .5F);
            assertEquals(.1F - pose.rightArmPitch, m.arm.channels[0], .0001F);
        }
        assertArrayEquals(before, m.arm.channels);
    }

    @Test void wardrobeCanReplaceAJointInTheSameModel() throws ReflectiveOperationException {
        Model262 model = new Model262();
        Bone262 old = model.arm;
        try (YsmRig.Frame ignored = YsmRig.bind(model)) {
            assertNotNull(ignored);
        }
        model.arm = new Bone262("RightArm");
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
        Model262 m = new Model262();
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
        Model262 m = new Model262();
        float[] before = m.arm.channels.clone();
        io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose pose =
                new io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose();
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
