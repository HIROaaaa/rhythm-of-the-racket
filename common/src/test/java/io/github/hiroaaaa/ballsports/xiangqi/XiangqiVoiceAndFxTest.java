package io.github.hiroaaaa.ballsports.xiangqi;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiMoveEvent;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPiece;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiPieceType;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiRules;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSide;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoice;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceRouter;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVoiceSubtitle;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class XiangqiVoiceAndFxTest {

    private static Path resRoot() {
        return Paths.get("src/main/resources/assets/ballsports");
    }

    @Test
    void allFourteenVoicesAreRegisteredMonoOggVorbisAndLocalized() throws Exception {
        assertEquals(14, XiangqiVoice.values().length);

        Path soundsFile = resRoot().resolve("sounds.json");
        JsonObject soundsJson = JsonParser.parseString(
                new String(Files.readAllBytes(soundsFile), StandardCharsets.UTF_8)).getAsJsonObject();

        JsonObject zhJson = JsonParser.parseString(
                new String(Files.readAllBytes(resRoot().resolve("lang/zh_cn.json")), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject enJson = JsonParser.parseString(
                new String(Files.readAllBytes(resRoot().resolve("lang/en_us.json")), StandardCharsets.UTF_8)).getAsJsonObject();

        for (XiangqiVoice voice : XiangqiVoice.values()) {
            String key = voice.soundPath();
            assertTrue(soundsJson.has(key), "Missing sounds.json key " + key);
            JsonObject def = soundsJson.getAsJsonObject(key);
            JsonArray arr = def.getAsJsonArray("sounds");
            assertNotNull(arr);
            assertEquals(1, arr.size());
            JsonElement first = arr.get(0);
            assertTrue(first.isJsonObject());
            assertFalse(first.getAsJsonObject().get("stream").getAsBoolean(), "Stream must be false for " + key);

            Path oggPath = resRoot().resolve("sounds/xiangqi/voice/" + voice.id() + ".ogg");
            assertTrue(Files.isRegularFile(oggPath), "Missing OGG file: " + oggPath);
            byte[] bytes = Files.readAllBytes(oggPath);
            assertTrue(bytes.length > 1000, "OGG file too small: " + oggPath);

            // Verify OggS magic + Vorbis identification packet + exact mono channels == 1
            assertEquals('O', (char) bytes[0]);
            assertEquals('g', (char) bytes[1]);
            assertEquals('g', (char) bytes[2]);
            assertEquals('S', (char) bytes[3]);

            byte[] vorbisSig = {0x01, 'v', 'o', 'r', 'b', 'i', 's'};
            int pos = indexOfBytes(bytes, vorbisSig);
            assertTrue(pos >= 28 && pos + 16 < bytes.length, "Missing Vorbis ID header in " + oggPath);
            int channels = bytes[pos + 11] & 0xFF;
            int sampleRate = ByteBuffer.wrap(bytes, pos + 12, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
            assertEquals(1, channels, "OGG must be mono (1 channel): " + oggPath);
            assertTrue(sampleRate >= 24000 && sampleRate <= 48000,
                    "OGG sample rate must be in [24000, 48000] Hz: " + sampleRate + " (" + oggPath + ")");

            assertTrue(zhJson.has(voice.translationKey()), "Missing zh_cn key " + voice.translationKey());
            assertTrue(enJson.has(voice.translationKey()), "Missing en_us key " + voice.translationKey());
            assertFalse(zhJson.get(voice.translationKey()).getAsString().trim().isEmpty());
            assertFalse(enJson.get(voice.translationKey()).getAsString().trim().isEmpty());
        }

        // Also check the resource copy on classpath matches non-zero stream
        try (InputStream in = XiangqiVoiceAndFxTest.class.getResourceAsStream("/assets/ballsports/sounds/xiangqi/voice/xq_start.ogg")) {
            assertNotNull(in);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[1024];
            int n;
            while ((n = in.read(tmp)) >= 0) buf.write(tmp, 0, n);
            assertTrue(buf.size() > 1000);
        }
    }

    private static int indexOfBytes(byte[] haystack, byte[] needle) throws IOException {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    @Test
    void routerCoversAllFourteenVoicesWithPriorityAndCooldowns() {
        EnumSet<XiangqiVoice> seen = EnumSet.noneOf(XiangqiVoice.class);

        // Start
        XiangqiVoiceRouter.Selection sel = XiangqiVoiceRouter.route(
                XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.START, XiangqiSide.RED, null, "start"), true, false);
        assertEquals(XiangqiVoice.XQ_START, sel.voice);
        seen.add(sel.voice);

        // Priority hierarchy on same move: CHECKMATE > CHECK > CANNON > CAPTURE_MAJOR > GOOD_MOVE > CAPTURE
        EnumSet<XiangqiMoveEvent.Type> allTags = EnumSet.of(
                XiangqiMoveEvent.Type.CAPTURE, XiangqiMoveEvent.Type.CAPTURE_MAJOR,
                XiangqiMoveEvent.Type.CANNON_CAPTURE, XiangqiMoveEvent.Type.GOOD_MOVE,
                XiangqiMoveEvent.Type.CHECK, XiangqiMoveEvent.Type.CHECKMATE,
                XiangqiMoveEvent.Type.WIN, XiangqiMoveEvent.Type.LOSE);
        sel = XiangqiVoiceRouter.route(new XiangqiMoveEvent(XiangqiMoveEvent.Type.CHECKMATE, allTags,
                XiangqiSide.RED, XiangqiSide.RED, 1, 2, 1, 9,
                XiangqiPiece.RED_CANNON, XiangqiPiece.BLACK_CHARIOT, true, "checkmate"), true, false);
        assertEquals(XiangqiVoice.XQ_CHECKMATE, sel.voice);
        seen.add(sel.voice);

        // Stalemate win by maid
        sel = XiangqiVoiceRouter.route(new XiangqiMoveEvent(XiangqiMoveEvent.Type.STALEMATE,
                EnumSet.of(XiangqiMoveEvent.Type.STALEMATE, XiangqiMoveEvent.Type.WIN, XiangqiMoveEvent.Type.LOSE),
                XiangqiSide.BLACK, XiangqiSide.BLACK, 0, 8, 0, 7,
                XiangqiPiece.BLACK_CHARIOT, XiangqiPiece.EMPTY, false, "stalemate"), false, true);
        assertEquals(XiangqiVoice.XQ_STALEMATE, sel.voice);
        seen.add(sel.voice);

        // Check by maid vs Checked on maid
        sel = XiangqiVoiceRouter.route(new XiangqiMoveEvent(XiangqiMoveEvent.Type.CHECK,
                EnumSet.of(XiangqiMoveEvent.Type.CHECK, XiangqiMoveEvent.Type.CANNON_CAPTURE),
                XiangqiSide.RED, null, 1, 2, 1, 9,
                XiangqiPiece.RED_CANNON, XiangqiPiece.BLACK_CHARIOT, true, "check"), true, false);
        assertEquals(XiangqiVoice.XQ_CHECK, sel.voice);
        seen.add(sel.voice);

        sel = XiangqiVoiceRouter.route(new XiangqiMoveEvent(XiangqiMoveEvent.Type.CHECK,
                EnumSet.of(XiangqiMoveEvent.Type.CHECK),
                XiangqiSide.RED, null, 0, 5, 4, 5,
                XiangqiPiece.RED_CHARIOT, XiangqiPiece.EMPTY, false, "check"), false, true);
        assertEquals(XiangqiVoice.XQ_CHECKED, sel.voice);
        seen.add(sel.voice);

        // Cannon capture overrides major & ordinary capture
        sel = XiangqiVoiceRouter.route(new XiangqiMoveEvent(XiangqiMoveEvent.Type.CANNON_CAPTURE,
                EnumSet.of(XiangqiMoveEvent.Type.CANNON_CAPTURE, XiangqiMoveEvent.Type.CAPTURE_MAJOR, XiangqiMoveEvent.Type.CAPTURE),
                XiangqiSide.RED, null, 1, 2, 1, 9,
                XiangqiPiece.RED_CANNON, XiangqiPiece.BLACK_CHARIOT, true, "move"), true, false);
        assertEquals(XiangqiVoice.XQ_CANNON, sel.voice);
        seen.add(sel.voice);

        // Major capture overrides good move & ordinary capture
        sel = XiangqiVoiceRouter.route(new XiangqiMoveEvent(XiangqiMoveEvent.Type.CAPTURE_MAJOR,
                EnumSet.of(XiangqiMoveEvent.Type.CAPTURE_MAJOR, XiangqiMoveEvent.Type.CAPTURE, XiangqiMoveEvent.Type.GOOD_MOVE),
                XiangqiSide.RED, null, 0, 0, 0, 9,
                XiangqiPiece.RED_CHARIOT, XiangqiPiece.BLACK_HORSE, true, "move"), true, false);
        assertEquals(XiangqiVoice.XQ_CAPTURE_MAJOR, sel.voice);
        seen.add(sel.voice);

        // Good move overrides ordinary capture
        sel = XiangqiVoiceRouter.route(new XiangqiMoveEvent(XiangqiMoveEvent.Type.MOVE,
                EnumSet.of(XiangqiMoveEvent.Type.MOVE, XiangqiMoveEvent.Type.GOOD_MOVE),
                XiangqiSide.RED, null, 1, 0, 2, 2,
                XiangqiPiece.RED_HORSE, XiangqiPiece.EMPTY, true, "move"), true, false);
        assertEquals(XiangqiVoice.XQ_GOOD_MOVE, sel.voice);
        seen.add(sel.voice);

        // Ordinary minor capture
        sel = XiangqiVoiceRouter.route(new XiangqiMoveEvent(XiangqiMoveEvent.Type.CAPTURE,
                EnumSet.of(XiangqiMoveEvent.Type.CAPTURE),
                XiangqiSide.RED, null, 2, 3, 2, 6,
                XiangqiPiece.RED_SOLDIER, XiangqiPiece.BLACK_SOLDIER, false, "move"), true, false);
        assertEquals(XiangqiVoice.XQ_CAPTURE, sel.voice);
        seen.add(sel.voice);

        // Undo, Draw, Resign, Win, Lose
        seen.add(XiangqiVoiceRouter.route(XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.UNDO, XiangqiSide.RED, null, "undo"), false, true).voice);
        seen.add(XiangqiVoiceRouter.route(XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.DRAW, XiangqiSide.RED, null, "agreed_draw"), false, true).voice);
        seen.add(XiangqiVoiceRouter.route(XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.RESIGN, XiangqiSide.BLACK, XiangqiSide.RED, "resign"), false, true).voice);
        seen.add(XiangqiVoiceRouter.route(XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.RESIGN, XiangqiSide.RED, XiangqiSide.BLACK, "resign"), false, true).voice);
        seen.add(XiangqiVoiceRouter.route(XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.LOSE, XiangqiSide.BLACK, XiangqiSide.RED, "timeout"), false, true).voice);

        assertEquals(14, seen.size(), "All 14 XiangqiVoice enum values must be reachable");

        // All-human match stays silent
        assertNull(XiangqiVoiceRouter.route(
                XiangqiMoveEvent.simple(XiangqiMoveEvent.Type.START, XiangqiSide.RED, null, "start"), false, false));

        // Cooldowns
        XiangqiVoice.Tracker tracker = new XiangqiVoice.Tracker();
        assertTrue(tracker.tryAcquire(XiangqiVoice.XQ_CAPTURE, 100L));
        assertFalse(tracker.tryAcquire(XiangqiVoice.XQ_CHECK, 105L));
        assertTrue(tracker.tryAcquire(XiangqiVoice.XQ_CHECK, 108L));
        assertFalse(tracker.tryAcquire(XiangqiVoice.XQ_CAPTURE, 115L));
        assertTrue(tracker.tryAcquire(XiangqiVoice.XQ_CAPTURE, 136L));
    }

    @Test
    void whitelistBlocksNonXiangqiVoicesAndSpectatorChatExcludesSeatedPlayers() {
        assertFalse(XiangqiVoice.allowMaidSound(true, "touhou_little_maid", "maid.idle"));
        assertFalse(XiangqiVoice.allowMaidSound(true, "ballsports", "maid.normal_win_1"));
        assertFalse(XiangqiVoice.allowMaidSound(true, "ballsports", "card.voice.card_start"));
        for (XiangqiVoice v : XiangqiVoice.values()) {
            assertTrue(XiangqiVoice.allowMaidSound(true, "ballsports", v.soundPath()));
        }
        // Restored after leaving the match
        assertTrue(XiangqiVoice.allowMaidSound(false, "touhou_little_maid", "maid.idle"));

        // Spectator selection
        UUID red = UUID.randomUUID();
        UUID specNear = UUID.randomUUID();
        UUID specFar = UUID.randomUUID();
        Map<UUID, Double> dists = new HashMap<UUID, Double>();
        dists.put(red, 4.0D);
        dists.put(specNear, 12.0D * 12.0D);
        dists.put(specFar, 25.0D * 25.0D);
        UUID[] seated = {red, null};

        List<UUID> recipients = XiangqiVoice.selectSpectatorRecipients(dists, seated, XiangqiVoice.HEARING_RADIUS);
        assertEquals(1, recipients.size());
        assertEquals(specNear, recipients.get(0));

        // Mute clears subtitle cleanly
        XiangqiRules rules = new XiangqiRules();
        XiangqiVoiceSubtitle sub = new XiangqiVoiceSubtitle();
        assertTrue(sub.push(1, 1, "Reimu", XiangqiVoice.XQ_CHECK, 100L));
        assertTrue(sub.active(120L));
        rules.setVoices(false);
        assertFalse(rules.isVoices());
        sub.clear();
        assertFalse(sub.active(120L));
    }
}
