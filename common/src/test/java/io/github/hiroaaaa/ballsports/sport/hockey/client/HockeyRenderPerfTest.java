package io.github.hiroaaaa.ballsports.sport.hockey.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HockeyRenderPerfTest {
    private final HockeyAnimationState state = new HockeyAnimationState();
    private final HockeyAnimationState.Pose pose = new HockeyAnimationState.Pose();

    @Test void lateWorldFramesRemainDistinct() {
        long tick = 1L << 26;
        assertEquals(.25, HockeyAnimationState.sampleTime(tick, .5F)
                - HockeyAnimationState.sampleTime(tick, .25F));
    }

    @Test void repeatedPassDoesNotAdvanceWindup() {
        state.setContinuous(8, HockeyAnimationState.Action.SLAPSHOT_WINDUP, .2F, 2);
        state.setContinuous(8, HockeyAnimationState.Action.SLAPSHOT_WINDUP, 1, 3);
        assertTrue(state.sample(8, 3.25, pose));
        float pitch = pose.rightArmPitch;
        for (int i = 0; i < 10; i++) {
            assertTrue(state.sample(8, 3.25, pose));
            assertEquals(pitch, pose.rightArmPitch);
        }
        state.sample(8, 3.5, pose);
        assertNotEquals(pitch, pose.rightArmPitch);
    }

    @Test void animationPacketsInvalidateSameTimePose() {
        HockeyAnimationState.PuckTrackState t = state.trackStateFor(23);
        t.poseTick = 1;
        state.trigger(23, HockeyAnimationState.Action.CELEB_HOT_STICK, 1, 1);
        assertTrue(Double.isNaN(t.poseTick));
        assertTrue(state.celebrating(23, 52));
        assertFalse(state.celebrating(23, 53));
    }

    @Test void removedActorsCannotTransferPoseToReusedIds() {
        HockeyAnimationState.PuckTrackState t = state.trackStateFor(7);
        state.triggerSlapDemo(7, 12);
        state.clearEntity(7);
        assertNotSame(t, state.trackStateFor(7));
        assertFalse(state.sample(7, 13, pose));
    }

    @Test void offscreenTracksAndEntriesExpireWithoutSampling() {
        HockeyAnimationState.PuckTrackState t = state.trackStateFor(9);
        t.lastSampleTick = 5;
        state.setContinuous(9, HockeyAnimationState.Action.HOCKEY_STOP, 1, 5);
        state.prune(125);
        assertSame(t, state.trackStateFor(9));
        state.prune(126);
        assertNotSame(t, state.trackStateFor(9));
        assertFalse(state.sample(9, 6, pose));
    }

    @Test void outlineSlotsClearOnRemovalAndStop() {
        HockeyClient.Teammates team = new HockeyClient.Teammates();
        java.util.UUID a = new java.util.UUID(1, 2), b = new java.util.UUID(2, 3);
        assertTrue(team.empty());
        team.set(a, b);
        assertTrue(team.contains(new java.util.UUID(1, 2)));
        team.remove(a);
        assertFalse(team.contains(a));
        assertTrue(team.contains(b));
        team.set(null, null);
        assertTrue(team.empty());
        assertFalse(team.contains(b));
    }

    private static String source(String module, String file) throws Exception {
        java.nio.file.Path root = java.nio.file.Paths.get("..", module, "src/main/java/io/github/hiroaaaa/ballsports");
        return new String(java.nio.file.Files.readAllBytes(root.resolve(file + ".java")), java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test void worldOverlaysAreGuardedAndNeverFlushSharedBuffers() throws Exception {
        String helper = source("neoforge", "neoforge/NeoForgeClientPlatformHelper");
        assertTrue(helper.contains("&& !io.github.hiroaaaa.ballsports.core.client.ShadowPass.active()"));
        String animator = source("common", "sport/hockey/client/HockeyPlayerAnimator");
        assertFalse(animator.contains("getEntityVertexConsumers()"));
        assertTrue(animator.contains("VertexConsumerProvider.immediate("));
        assertTrue(animator.contains("track.poseTick == nowTick"));
    }

    @Test void renderDoesNotSearchWorldOrRegistry() throws Exception {
        String client = source("common", "sport/hockey/client/HockeyClient");
        assertFalse(client.contains("LoadedArea.entities("));
        assertTrue(client.contains("LOCAL.remove(entity)"));
        assertTrue(client.contains("HockeyAnimationState.DEFAULT.clearEntity(entity.getId())"));
        String hud = source("common", "core/client/BallSportsHud");
        assertFalse(hud.substring(hud.indexOf("private static void onHudRender")).contains("ScoreboardMatchRegistry.find"));
        String maid = source("compat-maid", "compat/maid/hockey/client/HockeyMaidClientAnimator");
        assertFalse(maid.contains("trackedClientBoards("));
        assertFalse(maid.contains("getMethod("));
        assertTrue(maid.contains("RIGS.get(map)"));
    }

    @Test void clientPredictionReusesEntityScratchAndBoundsImpactSpray() throws Exception {
        String puck = source("common", "sport/hockey/entity/HockeyPuckEntity");
        String client = puck.substring(puck.indexOf("private void tickClient"), puck.indexOf("public void acceptClientMotion"));
        assertFalse(client.contains("new HockeyPhysics."));
        assertTrue(client.contains("tickEvents, physicsScratch"));
        assertTrue(client.contains("trailVisible.test(this)"));
        assertTrue(puck.contains("impactBudget -= 5"));
        assertTrue(puck.contains("impactBudget -= 3"));
    }
}
