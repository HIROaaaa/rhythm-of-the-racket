package io.github.hiroaaaa.ballsports.moleroulette;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAiPlanner;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleVoice;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class MoleVoiceAndCalibrationTest {

    private static Path resolveRepoFile(String relFromRoot) {
        Path p = Paths.get(relFromRoot);
        if (Files.exists(p)) {
            return p;
        }
        return Paths.get("..").resolve(relFromRoot);
    }

    private static Path resolveResource(String rel) {
        Path direct = Paths.get("src/main/resources", rel);
        if (Files.exists(direct)) {
            return direct;
        }
        return Paths.get("common/src/main/resources", rel);
    }

    private static JsonObject readJson(Path p) throws Exception {
        return JsonParser.parseString(new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static int readVorbisChannelCount(byte[] bytes) {
        // Scan for Ogg Vorbis identification packet header: 0x01 + "vorbis" + 4-byte version + 1-byte channels
        for (int i = 0; i <= bytes.length - 16; i++) {
            if (bytes[i] == 1 && bytes[i + 1] == 'v' && bytes[i + 2] == 'o' && bytes[i + 3] == 'r'
                    && bytes[i + 4] == 'b' && bytes[i + 5] == 'i' && bytes[i + 6] == 's') {
                return bytes[i + 11] & 0xFF;
            }
        }
        return -1;
    }

    @Test
    void allSeventyFiveVoicesRegisteredMonoBilingualAndZeroOrphan() throws Exception {
        MoleVoice[] all = MoleVoice.values();
        assertEquals(75, all.length, "Expected exactly 75 Mole Roulette voices");

        for (MoleVoice.Pool pool : MoleVoice.Pool.values()) {
            assertTrue(pool.entries().length > 0, "Empty MoleVoice.Pool: " + pool);
            assertNotNull(pool.pick(new Random(7)));
        }

        JsonObject sounds = readJson(resolveResource("assets/ballsports/sounds.json"));
        JsonObject zh = readJson(resolveResource("assets/ballsports/lang/zh_cn.json"));
        JsonObject en = readJson(resolveResource("assets/ballsports/lang/en_us.json"));
        assertEquals(zh.keySet(), en.keySet(), "zh_cn.json and en_us.json keys must match 100%");

        for (MoleVoice v : all) {
            assertSame(v, MoleVoice.byId(v.id()));
            assertSame(v, MoleVoice.bySoundPath(v.soundPath()));
            assertTrue(MoleVoice.isWhitelistedSound(net.minecraft.util.Identifier.of("ballsports", v.soundPath())));

            assertTrue(sounds.has(v.soundPath()), "Missing sounds.json entry: " + v.soundPath());
            JsonObject entry = sounds.getAsJsonObject(v.soundPath());
            assertEquals(v.translationKey(), entry.get("subtitle").getAsString());
            JsonArray arr = entry.getAsJsonArray("sounds");
            assertEquals(1, arr.size());
            JsonObject soundObj = arr.get(0).getAsJsonObject();
            assertEquals("ballsports:custom/voice/" + v.id(), soundObj.get("name").getAsString());
            assertTrue(soundObj.get("volume").getAsFloat() <= 0.65F, "Volume > 0.65 for " + v.id());
            assertFalse(soundObj.get("stream").getAsBoolean(), "Expected non-streaming prebuffered voice for " + v.id());

            Path ogg = resolveResource(v.oggRelativePath());
            assertTrue(Files.isRegularFile(ogg), "Missing ogg: " + ogg);
            byte[] bytes = Files.readAllBytes(ogg);
            assertTrue(bytes.length > 4096, "Ogg unexpectedly small: " + ogg);
            assertEquals('O', (char) bytes[0]);
            assertEquals('g', (char) bytes[1]);
            assertEquals('g', (char) bytes[2]);
            assertEquals('S', (char) bytes[3]);
            assertEquals(1, readVorbisChannelCount(bytes), "Voice must be Mono (1 channel) Vorbis: " + v.id());

            assertTrue(zh.has(v.translationKey()), "Missing zh_cn key: " + v.translationKey());
            assertTrue(en.has(v.translationKey()), "Missing en_us key: " + v.translationKey());
            assertFalse(zh.get(v.translationKey()).getAsString().trim().isEmpty());
            assertFalse(en.get(v.translationKey()).getAsString().trim().isEmpty());
        }

        // Verify zero banned sounds across sounds.json
        for (Map.Entry<String, JsonElement> e : sounds.entrySet()) {
            assertFalse(e.getValue().toString().contains("challenge_complete"),
                    "Forbidden challenge_complete in " + e.getKey());
        }

        // Verify zero orphan pools: every single Pool constant is referenced in MoleRouletteBlockEntity.java
        String beSrc = new String(Files.readAllBytes(resolveRepoFile(
                "common/src/main/java/io/github/hiroaaaa/ballsports/moleroulette/MoleRouletteBlockEntity.java")),
                StandardCharsets.UTF_8);
        for (MoleVoice.Pool pool : MoleVoice.Pool.values()) {
            assertTrue(beSrc.contains("MoleVoice.Pool." + pool.name()),
                    "Orphan MoleVoice.Pool not wired in MoleRouletteBlockEntity: " + pool.name());
        }
        assertFalse(beSrc.contains("if (!isKo)"), "KO voices must no longer be suppressed in MoleRouletteBlockEntity");
        assertTrue(beSrc.contains("flight.wall() ? MoleVoice.Pool.FOX_WALL : MoleVoice.Pool.FOX_GROUND"),
                "GROUND_SPLAT must route to FOX_GROUND rather than FOX_WALL");
        assertEquals(76, MoleVoice.MOLE_ITEM_BOARD_2.durationTicks(), "Calibrated mole_item_board_2 duration");
    }

    @Test
    void timelineCoversRealAudioDurationsAndTwoTurnSpinMatchesTangent() {
        // Wine Fox tail pull segmented audio fits completely without truncation
        assertTrue(MoleAnimationTimeline.SPIN - MoleAnimationTimeline.GRAB
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.FOX_TUG), "TUG window too short");
        assertTrue(MoleAnimationTimeline.FLING - MoleAnimationTimeline.SPIN
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.FOX_SPIN), "SPIN window too short");
        assertTrue(MoleAnimationTimeline.PULL_END - MoleAnimationTimeline.FOX_LAND
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.FOX_WALL), "WALL window too short");
        assertTrue(MoleAnimationTimeline.PULL_END - MoleAnimationTimeline.FOX_LAND
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.FOX_GROUND), "GROUND window too short");
        assertTrue(MoleAnimationTimeline.HIT_END >= MoleVoice.maxDurationTicks(MoleVoice.Pool.FOX_SLAM),
                "FOX_SLAM window too short");
        assertTrue(MoleAnimationTimeline.HIT_END - MoleAnimationTimeline.IMPACT
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.ITEM_THORN_HIT), "ITEM_THORN_HIT window too short");

        // Wine Fox tail whip smug -> coil -> strike
        assertTrue(MoleAnimationTimeline.WHIP_COIL - MoleAnimationTimeline.WHIP_EMERGE
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.FOX_WHIP_SMUG), "WHIP_SMUG window too short");
        assertTrue(MoleAnimationTimeline.WHIP_END - MoleAnimationTimeline.WHIP_COIL
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.FOX_WHIP_STRIKE), "WHIP_STRIKE window too short");

        // Regular & heavy hit, kick, bonk, bell trick, decoy, shield, and finale
        assertTrue(MoleAnimationTimeline.HIT_END - MoleAnimationTimeline.IMPACT
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.HIT_TAKEN));
        assertTrue(MoleAnimationTimeline.HIT_END - MoleAnimationTimeline.IMPACT
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.HIT_TAKEN_HEAVY));
        assertTrue(MoleAnimationTimeline.HIT_END - MoleAnimationTimeline.IMPACT
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.HIT_HEAVY));
        assertTrue(MoleAnimationTimeline.HIT_END - MoleAnimationTimeline.IMPACT
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.HIT_LANDED));
        assertTrue(MoleAnimationTimeline.HIT_END - MoleAnimationTimeline.IMPACT
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.ITEM_DECOY));
        assertTrue(MoleAnimationTimeline.HIT_END - MoleAnimationTimeline.IMPACT
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.ITEM_SHIELD));
        assertTrue(MoleAnimationTimeline.KICK_END - MoleAnimationTimeline.KICK_CONTACT
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.COUNTER_KICK));
        assertTrue(MoleAnimationTimeline.KICK_END - MoleAnimationTimeline.KICK_CONTACT
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.ITEM_BELL_TRICK));
        assertTrue(MoleAnimationTimeline.MISS_END - MoleAnimationTimeline.COUNTER
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.COUNTER_BONK));
        assertTrue(MoleAnimationTimeline.MISS_END - MoleAnimationTimeline.COUNTER
                >= MoleVoice.maxDurationTicks(MoleVoice.Pool.ITEM_BELL_TRICK));
        assertTrue(MoleAnimationTimeline.FINALE >= MoleVoice.maxDurationTicks(MoleVoice.Pool.DEFEAT));
        assertTrue(MoleAnimationTimeline.FINALE >= MoleVoice.maxDurationTicks(MoleVoice.Pool.VICTORY));

        // 2250 deg (6.25 turns) equals 90 deg mod 360 so tangent launch direction is invariant
        assertEquals(2250.0F, MoleAnimationTimeline.SPIN_TOTAL_DEGREES, 1e-4F);
        assertEquals(90.0F, MoleAnimationTimeline.SPIN_TOTAL_DEGREES % 360.0F, 1e-4F);
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                float endYaw = MoleRouletteGeometry.spinYaw(hole, yaw, MoleAnimationTimeline.FLING);
                float expected = MoleRouletteGeometry.yawToFaceHole(hole, yaw) + 2250.0F;
                assertEquals(expected, endYaw, 1e-3F);
                double[] tan = MoleRouletteGeometry.spinTangent(hole, yaw);
                assertEquals(1.0, Math.hypot(tan[0], tan[1]), 1e-6);
            }
        }
    }

    @Test
    void nonFoxMaidTriggersBothFlyingKickAndBonkAndItemDelaysCoverCalls() {
        int kicks = 0;
        int bonks = 0;
        for (int seed = 0; seed < 1000; seed++) {
            MoleRouletteEngine e = new MoleRouletteEngine(new Random(seed));
            e.startMatch(MoleGameMode.PVM, 0);
            while (e.getPhase() == MolePhase.SUPPLY) e.tick();
            e.confirmHide(1, 0);
            e.attackHole(0, 1);
            if (e.getResolveVariant() == AnimationVariant.DODGE_TAUNT) kicks++;
            else if (e.getResolveVariant() == AnimationVariant.MAID_BONK) bonks++;
            else fail("Unexpected non-fox counter variant: " + e.getResolveVariant());
        }
        assertEquals(1000, kicks + bonks);
        assertTrue(kicks >= 400 && kicks <= 600, "Expected ~50/50 DODGE_TAUNT, got " + kicks);
        assertTrue(bonks >= 400 && bonks <= 600, "Expected ~50/50 MAID_BONK, got " + bonks);

        // Item post-delays match voiced vs silent anti-leak props
        assertTrue(MoleMaidAiPlanner.itemPostDelay(MoleItemType.MAGNIFYING_GLASS) >= 30);
        assertTrue(MoleMaidAiPlanner.itemPostDelay(MoleItemType.HEALING_CARROT) >= 30);
        assertTrue(MoleMaidAiPlanner.itemPostDelay(MoleItemType.HEAVY_MALLET) >= 30);
        assertTrue(MoleMaidAiPlanner.itemPostDelay(MoleItemType.HOLE_BOARD) >= 28);
        assertTrue(MoleMaidAiPlanner.itemPostDelay(MoleItemType.DECOY_BELL) >= 28);
        assertTrue(MoleMaidAiPlanner.itemPostDelay(MoleItemType.SUBSTITUTE_DOLL) <= 16);
    }

    @Test
    void perMaidPriorityChannelPreemptsLowerWithoutCrossTalk() {
        MaidVoiceRules.Channels<String, String> ch = new MaidVoiceRules.Channels<>();
        Set<String> stopped = new HashSet<>();

        assertTrue(ch.startPriority("maidA", "hide", MoleVoice.LOW, s -> true, stopped::add));
        // Higher priority preempts lower on same maid
        assertTrue(ch.startPriority("maidA", "kick", MoleVoice.HIGH, s -> true, stopped::add));
        assertTrue(stopped.contains("hide") && ch.retired("hide"));
        // Lower priority cannot interrupt active high-priority voice
        assertFalse(ch.startPriority("maidA", "attack", MoleVoice.LOW, s -> true, stopped::add));
        assertFalse(ch.retired("kick"));
        // Another maid is completely independent
        assertTrue(ch.startPriority("maidB", "start", MoleVoice.MEDIUM, s -> true, stopped::add));
        assertFalse(ch.retired("kick"));
        // Critical victory preempts high
        assertTrue(ch.startPriority("maidA", "victory", MoleVoice.CRITICAL, s -> true, stopped::add));
        assertTrue(stopped.contains("kick") && ch.retired("kick"));
        assertFalse(ch.retired("start"));
    }

    @Test
    void moleVoiceSequentialEventsNeverLockUpAndVanillaTlmBlocked() throws Exception {
        // Verify only terminal events hold CRITICAL (4); mid-match fox animations use HIGH (3).
        for (MoleVoice v : MoleVoice.values()) {
            boolean terminal = v.pool() == MoleVoice.Pool.VICTORY
                    || v.pool() == MoleVoice.Pool.DEFEAT
                    || v.pool() == MoleVoice.Pool.FORCE_END;
            if (terminal) {
                assertEquals(MoleVoice.CRITICAL, v.priority(), v.id() + " must be CRITICAL");
            } else {
                assertTrue(v.priority() < MoleVoice.CRITICAL, v.id() + " must not lock out events at CRITICAL");
            }
            assertTrue(MoleVoice.maxDurationMsOfSound(net.minecraft.util.Identifier.of("ballsports", v.soundPath()))
                    >= v.durationTicks() * 50L);
        }

        // Simulate worst-case stuck SoundSystem.isPlaying (always returns true) across a full match sequence.
        MaidVoiceRules.Channels<String, String> ch = new MaidVoiceRules.Channels<>();
        Set<String> stopped = new HashSet<>();
        long t = 10_000L;
        // Vanilla TLM voice never enters channel during active Mole Roulette; even if one leaked prior to match start (priority 0):
        assertTrue(ch.start("maidA", "vanilla_idle_before_match", false, s -> true, stopped::add));
        assertTrue(ch.startPriority("maidA", "mole_start", MoleVoice.MEDIUM, t, 4800L, s -> true, stopped::add));
        assertTrue(stopped.contains("vanilla_idle_before_match"));
        // After clip expires, even lower-priority HIDE plays despite stuck playing predicate.
        t += 4800L;
        assertTrue(ch.startPriority("maidA", "mole_hide", MoleVoice.LOW, t, 4700L, s -> true, stopped::add));
        // Equal or higher priority preempts immediately even mid-clip.
        t += 500L;
        assertTrue(ch.startPriority("maidA", "mole_item_magnifier", MoleVoice.MEDIUM, t, 5600L, s -> true, stopped::add));
        t += 500L;
        assertTrue(ch.startPriority("maidA", "mole_item_board", MoleVoice.MEDIUM, t, 4500L, s -> true, stopped::add));
        t += 500L;
        assertTrue(ch.startPriority("maidA", "mole_hit_landed", MoleVoice.HIGH, t, 3800L, s -> true, stopped::add));
        t += 500L;
        assertTrue(ch.startPriority("maidA", "mole_fox_tug", MoleVoice.HIGH, t, 4150L, s -> true, stopped::add));
        t += 500L;
        assertTrue(ch.startPriority("maidA", "mole_fox_spin", MoleVoice.HIGH, t, 5100L, s -> true, stopped::add));
        t += 500L;
        assertTrue(ch.startPriority("maidA", "mole_fox_wall", MoleVoice.HIGH, t, 6300L, s -> true, stopped::add));
        // Next round after FOX_WALL duration expires -> LOW/MEDIUM voice plays cleanly!
        t += 6300L;
        assertTrue(ch.startPriority("maidA", "mole_attack", MoleVoice.LOW, t, 4300L, s -> true, stopped::add));
        // Terminal VICTORY preempts and blocks stale LOW residue while genuinely playing.
        t += 500L;
        assertTrue(ch.startPriority("maidA", "mole_victory", MoleVoice.CRITICAL, t, 5000L, s -> true, stopped::add));
        assertFalse(ch.startPriority("maidA", "stale_hide", MoleVoice.LOW, t + 1000L, 4000L, s -> true, stopped::add));
        // Rematch clear immediately releases the slot.
        ch.clear("maidA", stopped::add);
        assertTrue(ch.startPriority("maidA", "mole_start_rematch", MoleVoice.MEDIUM, t + 1200L, 4800L, s -> true, stopped::add));

        // Verify source-level dual server+client guards block vanilla TLM voices during Mole Roulette.
        String compatSrc = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/MaidPingPongCompat.java")),
                StandardCharsets.UTF_8);
        assertTrue(compatSrc.contains("isMaidBoundToAnyMachine"), "MaidPlaySoundEvent/prepareVoice must block Mole Roulette maids");

        String mixinSrc = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/mixin/MaidVoiceMixin.java")),
                StandardCharsets.UTF_8);
        assertTrue(mixinSrc.indexOf("isMaidBoundToAnyMachine") < mixinSrc.indexOf("isMaidEligibleForModVoice"),
                "MaidVoiceMixin must block Mole Roulette maids before eligibility shortcut");

        String soundMixinSrc = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/mixin/MaidSoundInstanceMixin.java")),
                StandardCharsets.UTF_8);
        assertTrue(soundMixinSrc.contains("MoleRouletteClient.isTrackedParticipant(maid)"));
        assertTrue(soundMixinSrc.contains("cir.setReturnValue(false);"));

        String clientSrc = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/client/MaidVoiceClient.java")),
                StandardCharsets.UTF_8);
        assertTrue(clientSrc.contains("if (inMoleRound && !moleVoice)"));
        assertFalse(clientSrc.contains("if (inMoleRound && !moleVoice && !(sound instanceof RouletteCry))"));
        assertTrue(clientSrc.contains("MoleVoice.maxDurationMsOfSound(id)"));
    }

    @Test
    void maidBoneAnimHelperResetsCalfAndForearmBonesOnBothRigs() throws Exception {
        String src = new String(Files.readAllBytes(resolveRepoFile(
                "compat-maid/src/main/java/io/github/hiroaaaa/ballsports/compat/maid/client/MaidBoneAnimHelper.java")),
                StandardCharsets.UTF_8);
        assertTrue(src.contains("rightLower, leftLower, rightFoot, leftFoot, legsGroup"));
        assertTrue(src.contains("reaction.torso < -0.5F && reaction.rightLeg < -0.4F"));
    }
}
