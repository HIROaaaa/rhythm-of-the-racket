package io.github.hiroaaaa.ballsports.core.client;

import com.google.gson.Gson;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class MaidVoiceFrequencyAndSettingsTest {

    private static Path resolveRepoFile(String rel) {
        Path p = Paths.get(rel);
        return Files.exists(p) ? p : Paths.get("..").resolve(p);
    }

    @AfterEach
    void cleanup() {
        MaidVoiceFrequency.clearServerState();
    }

    @Test
    void maidVoiceFrequencyPersistsDefaultsAndNormalizesLegacyJson() {
        BallSportsClientSettings.Data fresh = new BallSportsClientSettings.Data();
        assertEquals(50, fresh.maidVoiceFrequency, "Default maid voice frequency must be 50% (Moderate)");

        Gson gson = new Gson();
        // Legacy JSON missing maidVoiceFrequency falls back cleanly to 50%.
        BallSportsClientSettings.Data legacy = gson.fromJson("{\"serveMode\":true}", BallSportsClientSettings.Data.class);
        assertNotNull(legacy);
        assertEquals(50, legacy.maidVoiceFrequency);

        // Explicit 0% persists cleanly across JSON roundtrip.
        fresh.maidVoiceFrequency = 0;
        BallSportsClientSettings.Data reloaded = gson.fromJson(gson.toJson(fresh), BallSportsClientSettings.Data.class);
        assertEquals(0, reloaded.maidVoiceFrequency);

        // Cycling covers all 5 levels cleanly in order.
        assertEquals(25, MaidVoiceFrequency.next(0));
        assertEquals(50, MaidVoiceFrequency.next(25));
        assertEquals(75, MaidVoiceFrequency.next(50));
        assertEquals(100, MaidVoiceFrequency.next(75));
        assertEquals(0, MaidVoiceFrequency.next(100));

        assertEquals(0, MaidVoiceFrequency.normalize(-10));
        assertEquals(25, MaidVoiceFrequency.normalize(20));
        assertEquals(50, MaidVoiceFrequency.normalize(52));
        assertEquals(75, MaidVoiceFrequency.normalize(80));
        assertEquals(100, MaidVoiceFrequency.normalize(150));
    }

    @Test
    void zeroFrequencySilencesEverythingAndNonZeroPrioritizesMilestonesWithCooldownRelaxation() {
        // 0% blocks every priority unconditionally.
        for (int prio : new int[] {
                MaidVoiceFrequency.PRIORITY_LOW,
                MaidVoiceFrequency.PRIORITY_MEDIUM,
                MaidVoiceFrequency.PRIORITY_HIGH
        }) {
            assertEquals(0.0, MaidVoiceFrequency.effectiveProbability(0, prio), 1.0e-9);
            assertFalse(MaidVoiceFrequency.shouldDeliver(0, prio, 10_000L, 20, 0.0));
        }

        // At 50% and 25%, HIGH milestone events have strictly higher pass probability than LOW routine events.
        assertTrue(MaidVoiceFrequency.effectiveProbability(50, MaidVoiceFrequency.PRIORITY_HIGH)
                > MaidVoiceFrequency.effectiveProbability(50, MaidVoiceFrequency.PRIORITY_LOW));
        assertTrue(MaidVoiceFrequency.effectiveProbability(25, MaidVoiceFrequency.PRIORITY_HIGH)
                > MaidVoiceFrequency.effectiveProbability(25, MaidVoiceFrequency.PRIORITY_LOW));

        // Cooldown stretches at lower frequencies for frequent LOW/MEDIUM lines.
        int cd100 = MaidVoiceFrequency.effectiveCooldownTicks(100, MaidVoiceFrequency.PRIORITY_LOW, 40);
        int cd50 = MaidVoiceFrequency.effectiveCooldownTicks(50, MaidVoiceFrequency.PRIORITY_LOW, 40);
        int cd25 = MaidVoiceFrequency.effectiveCooldownTicks(25, MaidVoiceFrequency.PRIORITY_LOW, 40);
        assertEquals(40, cd100);
        assertTrue(cd50 > cd100, "50% should stretch routine cooldown, got " + cd50);
        assertTrue(cd25 > cd50, "25% should stretch routine cooldown further, got " + cd25);

        // Per-player isolation in multiplayer: Player A muted (0%) while Player B gets all (100%).
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        MaidVoiceFrequency.setPlayerFrequency(playerA, 0);
        MaidVoiceFrequency.setPlayerFrequency(playerB, 100);
        assertFalse(MaidVoiceFrequency.acceptForPlayer(playerA, 42, MaidVoiceFrequency.PRIORITY_HIGH, 100L, 16, 0.0));
        assertTrue(MaidVoiceFrequency.acceptForPlayer(playerB, 42, MaidVoiceFrequency.PRIORITY_HIGH, 100L, 16, 0.99));
        // Cooldown enforced immediately on playerB for same maid, cleared on disconnect.
        assertFalse(MaidVoiceFrequency.acceptForPlayer(playerB, 42, MaidVoiceFrequency.PRIORITY_HIGH, 105L, 16, 0.0));
        MaidVoiceFrequency.onPlayerDisconnect(playerB);
        assertEquals(50, MaidVoiceFrequency.getPlayerFrequency(playerB));
    }

    @Test
    void ctrlBracketGlobalSettingsContainZeroSingleSportOptionsAndSoccerHasDedicatedPage() {
        assertEquals(BallSportsSettingsScreen.GENERAL_LABEL_KEYS.length,
                BallSportsSettingsScreen.GENERAL_TIP_KEYS.length);
        Set<String> globalKeys = new HashSet<String>(Arrays.asList(BallSportsSettingsScreen.GENERAL_LABEL_KEYS));
        assertTrue(globalKeys.contains("gui.ballsports.settings.label.maid_voice_frequency"));
        assertTrue(globalKeys.contains("gui.ballsports.settings.label.maid_dialogue_mode"));
        assertTrue(globalKeys.contains("gui.ballsports.settings.label.hide_third_party_hud"));
        assertTrue(globalKeys.contains("gui.ballsports.settings.label.table_culling"));
        assertTrue(globalKeys.contains("gui.ballsports.settings.label.disable_maid_gui"));
        assertTrue(globalKeys.contains("gui.ballsports.settings.label.stamina_hud"));

        // Strictly zero single-sport keys in Global Settings!
        String[] forbiddenSportTokens = new String[] {
                "pingpong", "mahjong", "soccer", "badminton", "volleyball", "billiards", "baseball", "xiangqi", "mole"
        };
        for (String key : BallSportsSettingsScreen.GENERAL_LABEL_KEYS) {
            for (String token : forbiddenSportTokens) {
                assertFalse(key.contains(token),
                        "Global Settings tab must NOT contain single-sport option: " + key);
            }
        }

        // Soccer goal closeup is now registered in SportSettingsRegistry under SportType.SOCCER.
        SportSettingsEntry soccerEntry = SportSettingsRegistry.bySport(SportType.SOCCER);
        assertNotNull(soccerEntry, "SportSettingsRegistry must expose a dedicated SOCCER settings entry");
        boolean foundSoccerCloseup = false;
        for (SportSettingsEntry.ControlDescriptor c : soccerEntry.controls()) {
            if ("gui.ballsports.settings.label.soccer_goal_closeup".equals(c.labelKey)) {
                foundSoccerCloseup = true;
            }
        }
        assertTrue(foundSoccerCloseup, "SOCCER settings page must contain soccer_goal_closeup toggle");

        // PingPong trail & hit particles live in PINGPONG sport settings.
        SportSettingsEntry ppEntry = SportSettingsRegistry.bySport(SportType.PINGPONG);
        assertNotNull(ppEntry);
        boolean foundTrail = false;
        boolean foundParticles = false;
        for (SportSettingsEntry.ControlDescriptor c : ppEntry.controls()) {
            if ("gui.ballsports.settings.label.pingpong_ball_trail".equals(c.labelKey)) foundTrail = true;
            if ("gui.ballsports.settings.label.pingpong_hit_particles".equals(c.labelKey)) foundParticles = true;
        }
        assertTrue(foundTrail && foundParticles, "PingPong settings page must own trail & hit particle toggles");
    }

    @Test
    void modWideMaidRecruitmentStrictlyRequiresBallSportsWorkMode() throws Exception {
        String[] mustCheckSportsTask = new String[] {
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/soccer/SoccerMaidCoordinator.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/billiards/MaidBilliardsCompat.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/mahjong/MaidMahjongCompat.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidPingPongCompat.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/moleroulette/MaidMoleRouletteCompat.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/pingpong/MaidPingPongBehavior.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/badminton/MaidBadmintonBehavior.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/baseball/MaidBaseballBehavior.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/billiards/MaidBilliardsBehavior.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidCardBehavior.java",
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidXiangqiBehavior.java"
        };
        for (String rel : mustCheckSportsTask) {
            String src = new String(Files.readAllBytes(resolveRepoFile(rel)), StandardCharsets.UTF_8);
            assertTrue(src.contains("MaidSportsMovement.hasSportsTask(") || src.contains("MaidBallSportsTask.UID"),
                    rel + " must enforce BallSports work mode");
            assertTrue(src.contains("isTamed()"),
                    rel + " must require tamed maid");
        }

        // Scoreboard must filter wrong-task maids BEFORE binding instead of binding and only warning afterward.
        String sbSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/core/match/ScoreboardBlockEntity.java")),
                StandardCharsets.UTF_8);
        assertTrue(sbSrc.contains("message.ballsports.maid.wrong_task_hint"),
                "Scoreboard must show wrong-task hint when nearby maids are not in BallSports mode");
        assertTrue(sbSrc.contains("skippedWrongTaskMaid"),
                "Scoreboard batchBindHalfCourt must skip maids not in BallSports mode");

        // Mahjong, Whac-A-Mole, Xiangqi, Mole Roulette, and Billiards must surface the unified wrong-task hint.
        String[] hintFiles = new String[] {
                "common/src/main/java/io/github/hiroaaaa/ballsports/mahjong/world/MahjongTableBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/whacamole/WhacAMoleMachineBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/xiangqi/world/XiangqiTableBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/MoleRouletteBlockEntity.java",
                "common/src/main/java/io/github/hiroaaaa/ballsports/sport/billiards/network/BilliardsNetwork.java"
        };
        for (String rel : hintFiles) {
            String src = new String(Files.readAllBytes(resolveRepoFile(rel)), StandardCharsets.UTF_8);
            assertTrue(src.contains("message.ballsports.maid.wrong_task_hint"),
                    rel + " must guide player with wrong_task_hint when nearby maids lack BallSports mode");
        }
    }
}
