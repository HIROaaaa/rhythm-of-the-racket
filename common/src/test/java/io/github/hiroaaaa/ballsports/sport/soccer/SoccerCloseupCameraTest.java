package io.github.hiroaaaa.ballsports.sport.soccer;

import com.google.gson.Gson;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerCloseupCamera;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

public class SoccerCloseupCameraTest {

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    @Test
    void clientSettingsDefaultAndLegacyJsonKeepCloseupEnabled() {
        BallSportsClientSettings.Data fresh = new BallSportsClientSettings.Data();
        assertTrue(fresh.soccerGoalCloseupEnabled, "Soccer goal closeup must default to enabled");

        Gson gson = new Gson();
        // Legacy JSON missing the new field must default cleanly to true.
        BallSportsClientSettings.Data legacy = gson.fromJson("{\"serveMode\":false}", BallSportsClientSettings.Data.class);
        assertNotNull(legacy);
        assertFalse(legacy.serveMode);
        assertTrue(legacy.soccerGoalCloseupEnabled, "Legacy config without closeup field must default to true");

        // Explicit false persists across JSON roundtrip.
        fresh.soccerGoalCloseupEnabled = false;
        String serialized = gson.toJson(fresh);
        BallSportsClientSettings.Data reloaded = gson.fromJson(serialized, BallSportsClientSettings.Data.class);
        assertFalse(reloaded.soccerGoalCloseupEnabled);
    }

    @Test
    void closeupStateLifecycleDurationCapSmoothBlendDeviationCancelAndHardReset() {
        // Duration guarantees a readable [16..24] tick cinema clip (even on close fast shots) and caps at 24.
        assertEquals(16, SoccerCloseupCamera.State.computeDurationTicks(6));
        assertEquals(16, SoccerCloseupCamera.State.computeDurationTicks(10));
        assertEquals(22, SoccerCloseupCamera.State.computeDurationTicks(18));
        assertEquals(24, SoccerCloseupCamera.State.computeDurationTicks(35));

        SoccerCloseupCamera.State st = new SoccerCloseupCamera.State();
        assertFalse(st.isActive());
        st.trigger(10, 20, Soccer.ANIM_CLOSEUP_SHOOT, 26, 22.0, 1.5, 1.0, 24.0, 2.0, 0.5, 100.0);
        assertTrue(st.isActive());
        assertEquals(24, st.durationTicks());

        // Smooth ease-in -> full hold -> ease-out -> automatic reset after duration.
        double bEarly = st.sampleBlend(102.0);
        double bMid = st.sampleBlend(110.0);
        double bLate = st.sampleBlend(122.0);
        assertTrue(bEarly > 0.0 && bEarly < 1.0, "Ease-in blend must ramp smoothly");
        assertEquals(1.0, bMid, 1.0e-6, "Mid-clip must hold full closeup framing");
        assertTrue(bLate > 0.0 && bLate < 1.0, "Ease-out blend must ramp smoothly back");
        assertEquals(0.0, st.sampleBlend(125.0), 1.0e-6);
        assertFalse(st.isActive(), "State must auto-reset once duration expires");

        // Early packet-sync grace window (< 4 ticks) must NEVER falsely cancel on stale pre-kick velocity.
        st.trigger(10, 20, Soccer.ANIM_CLOSEUP_VOLLEY, 20, 22.0, 1.5, 1.0, 24.0, 2.0, 0.0, 200.0);
        assertFalse(st.checkVelocityDeviation(0.0, 0.0, 0.0, 202.0),
                "Early grace ticks must ignore pre-sync zero velocity");
        // Normal flight -> no cancel
        assertFalse(st.checkVelocityDeviation(23.2, 1.5, 0.2, 205.0));
        assertFalse(st.isEarlyExiting());
        // Sudden block/deflection reversing direction -> triggers smooth early exit!
        assertTrue(st.checkVelocityDeviation(-8.0, 2.0, 5.0, 206.0));
        assertTrue(st.isEarlyExiting());
        assertTrue(st.sampleBlend(207.5) > 0.0);
        assertEquals(0.0, st.sampleBlend(212.0), 1.0e-6);
        assertFalse(st.isActive(), "Early exit must finish cleanly and deactivate");

        // Hard reset (ESC / open screen / disconnect / world change) clears immediately!
        st.trigger(10, 20, Soccer.ANIM_CLOSEUP_HEADER, 18, 22.0, 1.5, 0.0, 22.0, 1.0, 0.0, 300.0);
        assertTrue(st.isActive());
        st.reset();
        assertFalse(st.isActive());
        assertEquals(0.0, st.sampleBlend(305.0), 1.0e-6);
    }

    @Test
    void cameraAndFirstPersonMixinsSupportCloseupAndGoalCelebrationAnim() throws Exception {
        String camSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin/CameraMixin.java")),
                StandardCharsets.UTF_8);
        assertTrue(camSrc.contains("SoccerCloseupCamera.computeCameraOverride("),
                "CameraMixin must invoke SoccerCloseupCamera.computeCameraOverride inside @Inject");
        assertFalse(camSrc.contains("@Redirect"), "CameraMixin must never use @Redirect");
        assertFalse(camSrc.contains("@Overwrite"), "CameraMixin must never use @Overwrite");

        String handSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin/HeldItemRendererMixin.java")),
                StandardCharsets.UTF_8);
        assertTrue(handSrc.contains("SoccerCloseupCamera.isActive()"),
                "HeldItemRendererMixin must suppress first-person hand during closeup");
        assertFalse(handSrc.contains("@Redirect"), "HeldItemRendererMixin must never use @Redirect");
        assertFalse(handSrc.contains("@Overwrite"), "HeldItemRendererMixin must never use @Overwrite");

        String ballSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/soccer/entity/SoccerBallEntity.java")),
                StandardCharsets.UTF_8);
        int syncIdx = ballSrc.indexOf("syncEntityFromSim(true);");
        int closeupIdx = ballSrc.indexOf("Soccer.broadcastCloseup(");
        assertTrue(syncIdx > 0 && closeupIdx > syncIdx,
                "SoccerBallEntity must sync post-kick velocity BEFORE broadcasting closeup");

        // Goal celebration skeletal animation (CELEBRATE_CHEER) raises both arms visibly and expires cleanly.
        io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState.Tracker tracker =
                new io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState.Tracker();
        io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState.Pose pose =
                new io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState.Pose();
        tracker.trigger(7, io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState.Action.CELEBRATE_CHEER,
                1.0F, 1, 50.0);
        assertTrue(tracker.sample(7, 65.0, pose));
        assertTrue(pose.rightArmPitch < -1.8F && pose.leftArmPitch < -1.8F,
                "Celebration cheer must raise both arms overhead, got R=" + pose.rightArmPitch + " L=" + pose.leftArmPitch);
        assertFalse(tracker.sample(7, 95.0, pose), "Celebration cheer must expire cleanly after duration");
    }
}
