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
        // Duration must never exceed predictedGoalTicks and must cap at MAX_DURATION_TICKS (22).
        assertEquals(18, SoccerCloseupCamera.State.computeDurationTicks(18));
        assertEquals(22, SoccerCloseupCamera.State.computeDurationTicks(35));
        assertEquals(10, SoccerCloseupCamera.State.computeDurationTicks(10));

        SoccerCloseupCamera.State st = new SoccerCloseupCamera.State();
        assertFalse(st.isActive());
        st.trigger(10, 20, Soccer.ANIM_CLOSEUP_SHOOT, 26, 22.0, 1.5, 1.0, 24.0, 2.0, 0.5, 100.0);
        assertTrue(st.isActive());
        assertEquals(22, st.durationTicks());
        assertTrue(st.durationTicks() <= st.predictedGoalTicks());

        // Smooth ease-in -> full hold -> ease-out -> automatic reset after duration.
        double bEarly = st.sampleBlend(102.0);
        double bMid = st.sampleBlend(110.0);
        double bLate = st.sampleBlend(120.0);
        assertTrue(bEarly > 0.0 && bEarly < 1.0, "Ease-in blend must ramp smoothly");
        assertEquals(1.0, bMid, 1.0e-6, "Mid-clip must hold full closeup framing");
        assertTrue(bLate > 0.0 && bLate < 1.0, "Ease-out blend must ramp smoothly back");
        assertEquals(0.0, st.sampleBlend(123.0), 1.0e-6);
        assertFalse(st.isActive(), "State must auto-reset once duration expires");

        // Mid-flight unexpected deflection (sharp velocity angle reversal) triggers smooth early cancel!
        st.trigger(10, 20, Soccer.ANIM_CLOSEUP_VOLLEY, 20, 22.0, 1.5, 1.0, 24.0, 2.0, 0.0, 200.0);
        // Normal flight -> no cancel
        assertFalse(st.checkVelocityDeviation(23.2, 1.5, 0.2, 204.0));
        assertFalse(st.isEarlyExiting());
        // Sudden block/deflection reversing direction -> triggers early exit!
        assertTrue(st.checkVelocityDeviation(-8.0, 2.0, 5.0, 205.0));
        assertTrue(st.isEarlyExiting());
        assertTrue(st.sampleBlend(206.5) > 0.0);
        assertEquals(0.0, st.sampleBlend(210.0), 1.0e-6);
        assertFalse(st.isActive(), "Early exit must finish cleanly and deactivate");

        // Hard reset (ESC / open screen / disconnect / world change) clears immediately!
        st.trigger(10, 20, Soccer.ANIM_CLOSEUP_HEADER, 18, 22.0, 1.5, 0.0, 22.0, 1.0, 0.0, 300.0);
        assertTrue(st.isActive());
        st.reset();
        assertFalse(st.isActive());
        assertEquals(0.0, st.sampleBlend(305.0), 1.0e-6);
    }

    @Test
    void cameraMixinIntegratesCloseupWithoutRedirectOrOverwrite() throws Exception {
        String src = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/mixin/CameraMixin.java")),
                StandardCharsets.UTF_8);
        assertTrue(src.contains("SoccerCloseupCamera.computeCameraOverride("),
                "CameraMixin must invoke SoccerCloseupCamera.computeCameraOverride inside @Inject");
        assertFalse(src.contains("@Redirect"), "CameraMixin must never use @Redirect");
        assertFalse(src.contains("@Overwrite"), "CameraMixin must never use @Overwrite");
    }
}
