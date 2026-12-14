package io.github.hiroaaaa.ballsports.card;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.round;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.rules;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Rule.*;
import static org.junit.jupiter.api.Assertions.*;

class CardVoiceTest {

    private static JsonObject readJsonResource(String path) throws IOException {
        try (InputStream in = CardVoice.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(in, "Missing resource: " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static int findVorbisChannels(byte[] ogg) {
        if (ogg.length < 40 || ogg[0] != 'O' || ogg[1] != 'g' || ogg[2] != 'g' || ogg[3] != 'S') {
            return -1;
        }
        byte[] marker = new byte[]{1, 'v', 'o', 'r', 'b', 'i', 's'};
        for (int i = 0; i <= ogg.length - 16; i++) {
            boolean match = true;
            for (int j = 0; j < marker.length; j++) {
                if (ogg[i + j] != marker[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return ogg[i + 11] & 0xFF;
            }
        }
        return -1;
    }

    @Test
    void allFortyVoiceAssetsExistAreMonoVorbisAndRegisteredInSoundsJsonAndLang() throws IOException {
        assertEquals(40, CardVoice.values().length);
        JsonObject sounds = readJsonResource("assets/ballsports/sounds.json");
        JsonObject zh = readJsonResource("assets/ballsports/lang/zh_cn.json");
        JsonObject en = readJsonResource("assets/ballsports/lang/en_us.json");

        for (CardVoice v : CardVoice.values()) {
            String key = v.soundPath();
            assertTrue(sounds.has(key), "Missing sounds.json entry: " + key);
            JsonObject entry = sounds.getAsJsonObject(key);
            assertEquals(v.translationKey(), entry.get("subtitle").getAsString());
            JsonArray list = entry.getAsJsonArray("sounds");
            assertEquals(1, list.size());
            JsonObject snd = list.get(0).getAsJsonObject();
            assertEquals("ballsports:card/voice/" + v.id(), snd.get("name").getAsString());
            assertFalse(snd.get("stream").getAsBoolean());

            String oggPath = "assets/ballsports/sounds/card/voice/" + v.id() + ".ogg";
            try (InputStream in = CardVoice.class.getClassLoader().getResourceAsStream(oggPath)) {
                assertNotNull(in, "Missing OGG asset: " + oggPath);
                byte[] bytes = readAll(in);
                assertTrue(bytes.length > 2000, "Suspiciously small OGG: " + oggPath);
                assertEquals(1, findVorbisChannels(bytes), "OGG must be mono: " + oggPath);
            }

            assertTrue(zh.has(v.translationKey()) && !zh.get(v.translationKey()).getAsString().isEmpty());
            assertTrue(en.has(v.translationKey()) && !en.get(v.translationKey()).getAsString().isEmpty());
        }
    }

    private static CardVoice step(CardRound r, int seat, CardRound.Action action, int val, boolean[] maids, int... idx) {
        CardVoiceRouter.Context ctx = CardVoiceRouter.Context.capture(r, seat);
        assertTrue(r.act(seat, action, val, idx), "Failed action " + action + " at seat " + seat);
        CardVoiceRouter.Event ev = CardVoiceRouter.onStep(r, ctx, maids);
        return ev == null ? null : ev.voice;
    }

    @Test
    void allFortyVoicesRoutedAcrossAllSixGamesWithPriorityAndCooldown() {
        EnumSet<CardVoice> seen = EnumSet.noneOf(CardVoice.class);
        boolean[] allMaids = {true, true, true, true};
        boolean[] allHumans = {false, false, false, false};

        // 0. All-human table never emits maid voices.
        CardRound humanDdz = round(rules(DOU_DIZHU, 3), 0);
        assertNull(CardVoiceRouter.onStart(humanDdz, allHumans));
        assertNull(step(humanDdz, 0, BID, 1, allHumans));

        // 1. Dou Dizhu: start, bid, pass_bid, straight, plane, bomb, rocket (> last_cards), pass, last_cards, spring (> win)
        LandlordRound ddz = (LandlordRound) round(rules(DOU_DIZHU, 3), 0);
        seen.add(CardVoiceRouter.onStart(ddz, allMaids).voice);
        seen.add(step(ddz, 0, BID, 1, allMaids));
        seen.add(step(ddz, 1, PASS, 0, allMaids));
        seen.add(step(ddz, 2, PASS, 0, allMaids));
        ddz.hands.set(0, new ArrayList<>(Arrays.asList(1, 2, 3, 4, 5, 13, 14, 15, 26, 27, 28, 17, 18, 19, 52, 53)));
        seen.add(step(ddz, 0, PLAY, 0, allMaids, 0, 1, 2, 3, 4)); // straight 34567
        seen.add(step(ddz, 1, PASS, 0, allMaids)); // card_pass
        seen.add(step(ddz, 2, PASS, 0, allMaids)); // clear board -> turn 0 leads
        ddz.hands.set(0, new ArrayList<>(Arrays.asList(5, 18, 31, 6, 19, 32, 8))); // 777888 + 10
        seen.add(step(ddz, 0, PLAY, 0, allMaids, 0, 1, 2, 3, 4, 5)); // plane (leaves 1 card; plane > last_cards)
        ddz.hands.set(1, new ArrayList<>(Arrays.asList(10, 23, 36, 49, 11, 12))); // bomb of Q + 2 extras
        seen.add(step(ddz, 1, PLAY, 0, allMaids, 0, 1, 2, 3)); // bomb
        ddz.hands.set(2, new ArrayList<>(Arrays.asList(52, 53, 9))); // rocket + 1 card left
        CardVoice rocketOverLast = step(ddz, 2, PLAY, 0, allMaids, 0, 1);
        assertEquals(CardVoice.DDZ_ROCKET, rocketOverLast);
        seen.add(rocketOverLast);
        // Force fresh lead for last_cards + spring
        CardRound freshDdz = round(rules(DOU_DIZHU, 3), 0);
        freshDdz.act(0, BID, 3);
        freshDdz.hands.set(0, new ArrayList<>(Arrays.asList(1, 2)));
        assertEquals(CardVoice.DDZ_LAST_CARDS, step(freshDdz, 0, PLAY, 0, allMaids, 0)); // single leaving 1 -> ddz_last_cards
        seen.add(CardVoice.DDZ_LAST_CARDS);
        assertTrue(freshDdz.act(1, PASS, 0));
        assertTrue(freshDdz.act(2, PASS, 0));
        // Spring win
        assertEquals(CardVoice.DDZ_SPRING, step(freshDdz, 0, PLAY, 0, allMaids, 0));
        seen.add(CardVoice.DDZ_SPRING);

        // 2. Eleven Points: hit, stand, bust, five_dragon (> hit)
        DealerRound ep = (DealerRound) round(rules(ELEVEN_POINTS, 3), 0);
        ep.act(1, BET, 1);
        ep.act(2, BET, 1);
        ep.hands.set(1, new ArrayList<>(Arrays.asList(0))); // 2 pts
        ep.deck.add(0);
        seen.add(step(ep, 1, HIT, 0, allMaids)); // ep_hit
        ep.hands.set(1, new ArrayList<>(Arrays.asList(10, 11, 23, 24))); // 4 face cards = 2 pts
        ep.deck.add(36); // 5th face card -> five dragon!
        CardVoice dragon = step(ep, 1, HIT, 0, allMaids);
        assertEquals(CardVoice.EP_FIVE_DRAGON, dragon);
        seen.add(dragon);
        DealerRound epBust = (DealerRound) round(rules(ELEVEN_POINTS, 3), 0);
        epBust.act(1, BET, 1);
        epBust.act(2, BET, 1);
        epBust.hands.set(1, new ArrayList<>(Arrays.asList(7))); // 9 pts
        epBust.deck.add(8); // +10 -> 19 > 11 -> bust while seat 2 still active
        assertEquals(CardVoice.EP_BUST, step(epBust, 1, HIT, 0, allMaids));
        seen.add(CardVoice.EP_BUST);
        // Stand
        DealerRound ep2 = (DealerRound) round(rules(ELEVEN_POINTS, 3), 0);
        ep2.act(1, BET, 1);
        ep2.act(2, BET, 1);
        seen.add(step(ep2, 1, STAND, 0, allMaids));

        // 3. Blackjack: hit, stand, double, split, blackjack, bust, card_win, card_lose, card_draw
        DealerRound bj = (DealerRound) round(rules(BLACKJACK, 3, DOUBLE, INSURANCE), 0);
        bj.act(1, BET, 2);
        bj.deck.set(bj.deck.size() - 1, 2);
        bj.deck.set(bj.deck.size() - 2, 12);
        bj.deck.set(bj.deck.size() - 3, 1);
        bj.deck.set(bj.deck.size() - 4, 3);
        bj.deck.set(bj.deck.size() - 5, 8);
        bj.deck.set(bj.deck.size() - 6, 4);
        CardVoice nat = step(bj, 2, BET, 2, allMaids);
        assertEquals(CardVoice.BJ_BLACKJACK, nat);
        seen.add(nat);
        // Split / hit / double / stand / bust
        DealerRound bj2 = (DealerRound) round(rules(BLACKJACK, 3, DOUBLE), 0);
        bj2.act(1, BET, 2);
        bj2.act(2, BET, 2);
        bj2.hands.set(1, new ArrayList<>(Arrays.asList(3, 16))); // 5+5 split
        bj2.hands.set(2, new ArrayList<>(Arrays.asList(2, 3))); // 4+5=9
        bj2.hands.set(0, new ArrayList<>(Arrays.asList(4, 5)));
        bj2.deck.addAll(Arrays.asList(1, 1, 1, 1, 1));
        seen.add(step(bj2, 1, SPLIT, 0, allMaids));
        seen.add(step(bj2, 1, HIT, 0, allMaids)); // bj_hit
        seen.add(step(bj2, 1, STAND, 0, allMaids)); // bj_stand
        DealerRound bjDouble = (DealerRound) round(rules(BLACKJACK, 3, DOUBLE), 0);
        bjDouble.act(1, BET, 2);
        bjDouble.act(2, BET, 2);
        bjDouble.hands.set(1, new ArrayList<>(Arrays.asList(2, 3))); // 4+5=9
        bjDouble.deck.add(7); // +9 = 18 <= 21 while seat 2 still active
        assertEquals(CardVoice.BJ_DOUBLE, step(bjDouble, 1, DOUBLE_DOWN, 0, allMaids));
        seen.add(CardVoice.BJ_DOUBLE);
        // Bust
        DealerRound bjBust = (DealerRound) round(rules(BLACKJACK, 3, DOUBLE), 0);
        bjBust.act(1, BET, 2);
        bjBust.act(2, BET, 2);
        bjBust.hands.set(1, new ArrayList<>(Arrays.asList(8, 21))); // 10+10=20
        bjBust.deck.add(8); // +10 = 30 -> bust
        assertEquals(CardVoice.BJ_BUST, step(bjBust, 1, HIT, 0, allMaids));
        seen.add(CardVoice.BJ_BUST);

        // General win / lose / draw using human+maid teams
        boolean[] maidSeat1Only = {false, true, false};
        DealerRound winRound = (DealerRound) round(rules(BLACKJACK, 3), 0);
        winRound.act(1, BET, 2);
        winRound.act(2, BET, 2);
        winRound.hands.set(0, new ArrayList<>(Arrays.asList(5, 8))); // 17
        winRound.hands.set(1, new ArrayList<>(Arrays.asList(8, 21))); // 20 > 17
        winRound.hands.set(2, new ArrayList<>(Arrays.asList(4, 5))); // 13
        winRound.turn = 1;
        winRound.act(1, STAND, 0);
        assertEquals(CardVoice.CARD_WIN, step(winRound, 2, STAND, 0, maidSeat1Only));
        seen.add(CardVoice.CARD_WIN);

        DealerRound loseRound = (DealerRound) round(rules(BLACKJACK, 3), 0);
        loseRound.act(1, BET, 2);
        loseRound.act(2, BET, 2);
        loseRound.hands.set(0, new ArrayList<>(Arrays.asList(8, 21))); // 20
        loseRound.hands.set(1, new ArrayList<>(Arrays.asList(5, 8))); // 17 < 20
        loseRound.hands.set(2, new ArrayList<>(Arrays.asList(4, 5)));
        loseRound.turn = 1;
        loseRound.act(1, STAND, 0);
        assertEquals(CardVoice.CARD_LOSE, step(loseRound, 2, STAND, 0, maidSeat1Only));
        seen.add(CardVoice.CARD_LOSE);

        DealerRound drawRound = (DealerRound) round(rules(BLACKJACK, 3), 0);
        drawRound.act(1, BET, 2);
        drawRound.act(2, BET, 2);
        drawRound.hands.set(0, new ArrayList<>(Arrays.asList(8, 21))); // 20
        drawRound.hands.set(1, new ArrayList<>(Arrays.asList(34, 47))); // 20 push
        drawRound.hands.set(2, new ArrayList<>(Arrays.asList(4, 5)));
        drawRound.turn = 1;
        drawRound.act(1, STAND, 0);
        assertEquals(CardVoice.CARD_DRAW, step(drawRound, 2, STAND, 0, maidSeat1Only));
        seen.add(CardVoice.CARD_DRAW);

        // 4. UNO: skip, reverse, draw2, wild, draw4, call, catch
        UnoRound uno = (UnoRound) round(rules(UNO, 3), 0);
        uno.color = 0;
        uno.board.set(0, 1);
        uno.hands.set(0, new ArrayList<>(Arrays.asList(10, 11, 12, 52, 53, 2, 3)));
        seen.add(step(uno, 0, PLAY, 0, allMaids, 0)); // skip
        uno.turn = 0;
        seen.add(step(uno, 0, PLAY, 0, allMaids, 0)); // reverse
        uno.turn = 0;
        seen.add(step(uno, 0, PLAY, 0, allMaids, 0)); // draw2
        uno.price = 0;
        uno.turn = 0;
        seen.add(step(uno, 0, PLAY, 1, allMaids, 0)); // wild
        uno.turn = 0;
        uno.hands.set(0, new ArrayList<>(Arrays.asList(53, 2))); // no color-1 card, 2 cards left
        seen.add(step(uno, 0, SHOUT, 0, allMaids)); // uno_call
        seen.add(step(uno, 0, PLAY, 2, allMaids, 0)); // draw4
        uno.vulnerable = 0;
        seen.add(step(uno, 1, CATCH, 0, allMaids)); // uno_catch

        // 5. Texas Hold'em: check, call, raise, fold, allin, showdown
        PokerRound tx = (PokerRound) round(rules(TEXAS_HOLDEM, 3, BLIND), 0);
        tx.turn = 0;
        tx.street[0] = tx.price;
        seen.add(step(tx, 0, CHECK, 0, allMaids)); // tx_check
        tx.turn = 1;
        tx.street[1] = 0;
        seen.add(step(tx, 1, CALL, 0, allMaids)); // tx_call
        tx.turn = 2;
        seen.add(step(tx, 2, RAISE, tx.min(), allMaids)); // tx_raise
        seen.add(step(tx, 0, FOLD, 0, allMaids)); // tx_fold
        seen.add(step(tx, 1, ALL_IN, 0, allMaids)); // tx_allin
        // Showdown
        PokerRound txShow = (PokerRound) round(rules(TEXAS_HOLDEM, 3, BLIND), 0);
        txShow.phase = CardRound.Phase.RIVER;
        txShow.board.clear();
        txShow.board.addAll(Arrays.asList(0, 1, 2, 3, 4));
        txShow.turn = 0;
        txShow.price = 0;
        Arrays.fill(txShow.street, 0);
        Arrays.fill(txShow.actedAt, 0);
        txShow.actedAt[2] = -1;
        txShow.turn = 2;
        assertEquals(CardVoice.TX_SHOWDOWN, step(txShow, 2, CHECK, 0, allMaids));
        seen.add(CardVoice.TX_SHOWDOWN);

        // 6. Zha Jin Hua: blind, look, compare, leopard (> win/compare)
        ThreeRound zjh = (ThreeRound) round(rules(ZHA_JIN_HUA, 3, DARK), 0);
        seen.add(step(zjh, zjh.actor(), CALL, 0, allMaids)); // zjh_blind
        int nextSeat = zjh.actor();
        seen.add(step(zjh, nextSeat, LOOK, 0, allMaids)); // zjh_look
        zjh.hands.set(zjh.actor(), new ArrayList<>(Arrays.asList(0, 1, 2)));
        zjh.hands.set((zjh.actor() + 1) % 3, new ArrayList<>(Arrays.asList(3, 4, 5)));
        seen.add(step(zjh, zjh.actor(), COMPARE, (zjh.actor() + 1) % 3, allMaids)); // zjh_compare
        // Leopard (2-player showdown reveals the AAA Leopard)
        ThreeRound zjhLeo = (ThreeRound) round(rules(ZHA_JIN_HUA, 2, DARK), 0);
        int s0 = zjhLeo.actor();
        int s1 = (s0 + 1) % 2;
        zjhLeo.hands.set(s0, new ArrayList<>(Arrays.asList(12, 25, 38))); // AAA leopard
        zjhLeo.hands.set(s1, new ArrayList<>(Arrays.asList(0, 1, 5)));
        assertEquals(CardVoice.ZJH_LEOPARD, step(zjhLeo, s0, COMPARE, s1, allMaids));
        seen.add(CardVoice.ZJH_LEOPARD);

        assertEquals(EnumSet.allOf(CardVoice.class), seen,
                "Missing CardVoice coverage: " + EnumSet.complementOf(seen));

        // Cooldown window check (normal >= 28 ticks, high >= 8 ticks).
        CardVoice.Tracker tracker = new CardVoice.Tracker();
        assertTrue(tracker.tryAcquire(CardVoice.EP_HIT, 100));
        assertFalse(tracker.tryAcquire(CardVoice.EP_STAND, 127));
        assertFalse(tracker.tryAcquire(CardVoice.DDZ_ROCKET, 107));
        assertTrue(tracker.tryAcquire(CardVoice.DDZ_ROCKET, 108));
        assertFalse(tracker.tryAcquire(CardVoice.EP_STAND, 135));
        assertTrue(tracker.tryAcquire(CardVoice.EP_STAND, 136));
    }

    @Test
    void inGameSoundWhitelistBlocksTlmVanillaAndAllowsOnlyFortyCardVoices() {
        assertFalse(CardVoice.allowMaidSound(true, "touhou_little_maid", "maid.mode.idle"));
        assertFalse(CardVoice.allowMaidSound(true, "touhou_little_maid", "maid.hurt"));
        assertFalse(CardVoice.allowMaidSound(true, "ballsports", "maid.normal_taunt_1"));
        assertFalse(CardVoice.allowMaidSound(true, "ballsports", "card.voice.nonexistent"));

        for (CardVoice v : CardVoice.values()) {
            assertTrue(CardVoice.allowMaidSound(true, "ballsports", v.soundPath()), v.id());
        }

        // Outside card rounds, TLM native sounds are untouched.
        assertTrue(CardVoice.allowMaidSound(false, "touhou_little_maid", "maid.mode.idle"));
        assertTrue(CardVoice.allowMaidSound(false, "ballsports", "maid.normal_taunt_1"));
    }

    @Test
    void dualChannelSubtitleSplitUiFadeAndRulesPersistence() {
        UUID seatedA = UUID.randomUUID();
        UUID seatedB = UUID.randomUUID();
        UUID specNear = UUID.randomUUID();
        UUID specEdge = UUID.randomUUID();
        UUID specFar = UUID.randomUUID();
        UUID[] owners = {seatedA, null, seatedB, null};
        Map<UUID, Double> dists = new LinkedHashMap<>();
        dists.put(seatedA, 4.0);
        dists.put(seatedB, 9.0);
        dists.put(specNear, 64.0);
        dists.put(specEdge, 400.0); // exactly 20 blocks
        dists.put(specFar, 401.0);

        List<UUID> recipients = CardVoice.selectSpectatorRecipients(dists, owners, 4, CardVoice.HEARING_RADIUS);
        assertEquals(Arrays.asList(specNear, specEdge), recipients);
        assertFalse(recipients.contains(seatedA));
        assertFalse(recipients.contains(seatedB));
        assertFalse(recipients.contains(specFar));

        CardVoiceSubtitle sub = new CardVoiceSubtitle();
        assertFalse(sub.active(100));
        assertTrue(sub.push(1, 2, "WineFox", CardVoice.DDZ_BOMB, 100));
        assertTrue(sub.active(100));
        assertEquals(2, sub.speakerSeat(120));
        assertTrue(sub.alpha(102, 0f) > 0f && sub.alpha(102, 0f) < 1f);
        assertEquals(1f, sub.alpha(120, 0f), 1e-6f);
        assertTrue(sub.alpha(168, 0f) > 0f && sub.alpha(168, 0f) < 1f);
        assertFalse(sub.active(100 + CardVoiceSubtitle.TOTAL_TICKS));
        assertEquals(-1, sub.speakerSeat(100 + CardVoiceSubtitle.TOTAL_TICKS));

        // Stale seq ignored, newer seq replaces smoothly.
        assertFalse(sub.push(1, 0, "Old", CardVoice.CARD_PASS, 180));
        assertTrue(sub.push(2, 3, "SnowFox", CardVoice.UNO_CALL, 180));
        assertEquals(CardVoice.UNO_CALL, sub.voice());
        sub.clear();
        assertFalse(sub.active(180));

        // CardRules voices toggle default true + NBT persistence + legacy default true.
        CardRules rules = new CardRules();
        assertTrue(rules.voices());
        rules.cycle(CardRules.VOICES);
        assertFalse(rules.voices());
        NbtCompound tag = new NbtCompound();
        rules.write(tag);
        CardRules loaded = new CardRules();
        loaded.read(tag);
        assertFalse(loaded.voices());
        loaded.read(new NbtCompound());
        assertTrue(loaded.voices());
    }
}
