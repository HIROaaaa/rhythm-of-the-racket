package io.github.hiroaaaa.ballsports.core.match;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class MaidNewGamesVoiceTest {

    private static Path resolveResource(String rel) {
        Path direct = Paths.get("src/main/resources", rel);
        if (Files.exists(direct)) {
            return direct;
        }
        return Paths.get("common/src/main/resources", rel);
    }

    private static JsonObject readJson(String rel) throws Exception {
        String text = new String(Files.readAllBytes(resolveResource(rel)), StandardCharsets.UTF_8);
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    public void manifestMatchesEventCountsAndBubbleBounds() {
        MaidNewVoice[] all = MaidNewVoice.values();
        assertEquals(124, all.length, "51 tabletop/volleyball + 22 soccer + 25 hockey + 26 folio");

        Map<String, Integer> counts = new HashMap<String, Integer>();
        for (MaidNewVoice v : all) {
            counts.put(v.group(), counts.getOrDefault(v.group(), 0) + 1);
            assertTrue(v.bubbleTicks() >= MaidNewVoice.MIN_BUBBLE_TICKS
                    && v.bubbleTicks() <= MaidNewVoice.MAX_BUBBLE_TICKS,
                    "Bubble duration out of 50..70 tick range for " + v.id() + ": " + v.bubbleTicks());
            assertSame(v, MaidNewVoice.byId(v.id()));
            assertSame(v, MaidNewVoice.bySoundPath(v.soundPath()));
        }
        assertEquals(13, counts.get("volley"));
        assertEquals(8, counts.get("air"));
        assertEquals(14, counts.get("mono"));
        assertEquals(10, counts.get("party"));
        assertEquals(6, counts.get("spirit"));
        assertEquals(73, counts.get("custom"));
        assertEquals(22, java.util.Arrays.stream(all).filter(v -> v.id().startsWith("soccer_")).count());
        assertEquals(25, java.util.Arrays.stream(all).filter(MaidNewVoice::hockey).count());
        assertEquals(26, java.util.Arrays.stream(all).filter(MaidNewVoice::folio).count());
    }

    @Test
    public void soundsJsonAndOggFilesAreValid() throws Exception {
        JsonObject sounds = readJson("assets/ballsports/sounds.json");
        for (MaidNewVoice v : MaidNewVoice.values()) {
            assertTrue(sounds.has(v.soundPath()), "Missing sounds.json entry: " + v.soundPath());
            JsonObject entry = sounds.getAsJsonObject(v.soundPath());
            assertEquals(v.translationKey(), entry.get("subtitle").getAsString());
            JsonArray arr = entry.getAsJsonArray("sounds");
            assertEquals(1, arr.size(), "Expected single sound file for " + v.soundPath());
            String expectedSound = "ballsports:" + v.group() + "/voice/" + v.id();
            assertEquals(expectedSound, arr.get(0).getAsJsonObject().get("name").getAsString());

            Path ogg = resolveResource(v.oggRelativePath());
            assertTrue(Files.isRegularFile(ogg), "Missing ogg file: " + ogg);
            byte[] bytes = Files.readAllBytes(ogg);
            assertTrue(bytes.length > 2048, "Ogg file too small (" + bytes.length + "): " + ogg);
            assertEquals('O', (char) bytes[0]);
            assertEquals('g', (char) bytes[1]);
            assertEquals('g', (char) bytes[2]);
            assertEquals('S', (char) bytes[3]);
        }
    }

    @Test
    public void zhAndEnBubbleKeysExistWithFullParity() throws Exception {
        JsonObject zh = readJson("assets/ballsports/lang/zh_cn.json");
        JsonObject en = readJson("assets/ballsports/lang/en_us.json");

        Set<String> zhKeys = new HashSet<String>(zh.keySet());
        Set<String> enKeys = new HashSet<String>(en.keySet());
        assertEquals(zhKeys, enKeys, "zh_cn.json and en_us.json keys must match 100%");

        for (MaidNewVoice v : MaidNewVoice.values()) {
            String key = v.translationKey();
            assertTrue(zh.has(key), "Missing zh_cn key: " + key);
            assertTrue(en.has(key), "Missing en_us key: " + key);
            assertFalse(zh.get(key).getAsString().trim().isEmpty(), "Empty zh_cn value: " + key);
            assertFalse(en.get(key).getAsString().trim().isEmpty(), "Empty en_us value: " + key);
        }

        // Verify banned challenge-complete sound never sneaks into sounds.json
        for (Map.Entry<String, JsonElement> e : readJson("assets/ballsports/sounds.json").entrySet()) {
            assertFalse(e.getValue().toString().contains("challenge_complete"),
                    "Banned challenge_complete reference found in " + e.getKey());
        }
    }

    @Test
    public void trackerEnforcesCooldownPriorityAndSilencesVirtualAi() {
        MaidNewVoice.Tracker tracker = new MaidNewVoice.Tracker();
        UUID maid = UUID.randomUUID();

        // Empty-seat virtual AI and non-maid entities must NEVER speak or consume cooldown.
        assertFalse(tracker.canTrigger(100L, true, true, MaidNewVoice.MONO_WIN));
        assertFalse(tracker.tryAcquire(100L, true, true, MaidNewVoice.MONO_WIN));
        assertFalse(tracker.tryAcquireForMaid(maid, 100L, true, true, MaidNewVoice.PARTY_WIN, 20));
        assertFalse(tracker.tryAcquire(100L, false, false, MaidNewVoice.VOLLEY_WIN));
        assertFalse(MaidNewVoice.emit(null, null, MaidNewVoice.AIR_WIN, tracker, true, true));

        // First real maid low/medium line passes immediately (virtual AI did not consume cooldown).
        assertTrue(tracker.tryAcquire(100L, true, false, MaidNewVoice.MONO_BUY));
        // Another normal line blocked within 44-tick cooldown.
        assertFalse(tracker.tryAcquire(143L, true, false, MaidNewVoice.MONO_HOUSE));
        // High-priority event blocked before 16 ticks, allowed at 16 ticks to preempt.
        assertFalse(tracker.tryAcquire(115L, true, false, MaidNewVoice.MONO_BANKRUPT));
        assertTrue(tracker.tryAcquire(116L, true, false, MaidNewVoice.MONO_BANKRUPT));

        // After high-priority event, normal line waits 44 ticks while high line waits 16 ticks.
        assertFalse(tracker.tryAcquire(159L, true, false, MaidNewVoice.MONO_BUY));
        assertFalse(tracker.tryAcquire(131L, true, false, MaidNewVoice.MONO_WIN));
        assertTrue(tracker.tryAcquire(132L, true, false, MaidNewVoice.MONO_WIN));
        assertTrue(tracker.tryAcquire(176L, true, false, MaidNewVoice.MONO_BUY));

        // Verify allowSilent overload stays distinct from virtualAi silencing.
        assertFalse(MaidNewVoice.emit(null, null, MaidNewVoice.SPIRIT_CAST, tracker, true, true, true));
        assertFalse(MaidNewVoice.emit(null, null, MaidNewVoice.SPIRIT_CAST, tracker, false, false, true));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "spirit.voice.spirit_cast")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "volley.voice.volley_serve_1")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "party.voice.party_star")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "mono.voice.mono_buy")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "air.voice.air_takeoff")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "custom.voice.soccer_kickoff_1")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "custom.voice.soccer_goal_1")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "custom.voice.soccer_closeup_2")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "custom.voice.soccer_penalty_save")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "custom.voice.folio_start")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "custom.voice.folio_totem")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "custom.voice.folio_skill_warden")));
        assertTrue(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "custom.voice.folio_win")));
        assertFalse(MaidNewVoice.isWhitelistedSound(new net.minecraft.util.Identifier("ballsports", "maid.win")));
    }
}
