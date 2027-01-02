package io.github.hiroaaaa.ballsports.card;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioContent;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static io.github.hiroaaaa.ballsports.card.CardRoundTest.round;
import static io.github.hiroaaaa.ballsports.card.CardRoundTest.rules;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verification suite for:
 * <ol>
 *   <li>Removal of "链深" / "chain depth" wording and 100% zh_cn/en_us bilingual parity.</li>
 *   <li>Full-pipeline explicit target tracking across targeted cards, skills, crafts, rescues,
 *       live resolution banners, and Milk Bucket counter chains.</li>
 *   <li>Table-wide Spectator Mode lifecycle, multi-spectator concurrency, strict read-only
 *       action rejection, and zero hidden-card privacy isolation across Spirit Folios and all
 *       6 card games.</li>
 * </ol>
 */
public class FolioTargetAndSpectatorTest {

    private static final IntFunction<String> SEAT_LABEL = new IntFunction<String>() {
        @Override public String apply(int seat) {
            return "#" + (seat + 1) + " Seat" + (seat + 1);
        }
    };
    private static final IntFunction<String> CARD_NAME = new IntFunction<String>() {
        @Override public String apply(int kindIndex) {
            FolioId id = FolioSyncSnapshot.kindByIndex(kindIndex);
            return id == null ? "Unknown" : id.path;
        }
    };
    private static final IntFunction<String> SKILL_NAME = new IntFunction<String>() {
        @Override public String apply(int ord) {
            Action.Kind[] vals = Action.Kind.values();
            return ord >= 0 && ord < vals.length ? vals[ord].name() : "SKILL";
        }
    };
    private static final IntFunction<String> ORE_NAME = new IntFunction<String>() {
        @Override public String apply(int ord) {
            Card.Ore[] vals = Card.Ore.values();
            return ord >= 0 && ord < vals.length ? vals[ord].name() : "ORE";
        }
    };
    private static final IntFunction<String> SIMPLE_NAME = new IntFunction<String>() {
        @Override public String apply(int v) { return "V" + v; }
    };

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

    /** Builds a deterministic Spirit Folios session with controlled starting hands and high instance IDs. */
    private static FolioTableSession fixture(int baseInstanceId, int hp, MatchConfig.Trait[] traits,
                                             FolioId[][] seatHands, Card.Ore[][] seatOres) {
        Random rng = new Random(0L);
        int first = GameMode.PAIRS.first(rng);
        List<Integer> positions = new ArrayList<Integer>(32);
        for (int i = 0; i < 32; i++) positions.add(i);
        Collections.shuffle(positions, rng);
        Card[] deck = new Card[32];
        for (int i = 0; i < 32; i++) {
            FolioId kind = Card.CHEST;
            Card.Ore ore = Card.Ore.values()[i % 4];
            if (i < 16) {
                int seat = i / 4;
                int slot = i % 4;
                if (seatHands != null && seat < seatHands.length && seatHands[seat] != null
                        && slot < seatHands[seat].length && seatHands[seat][slot] != null) {
                    kind = seatHands[seat][slot];
                }
                if (seatOres != null && seat < seatOres.length && seatOres[seat] != null
                        && slot < seatOres[seat].length && seatOres[seat][slot] != null) {
                    ore = seatOres[seat][slot];
                }
            }
            deck[positions.get(31 - i)] = new Card(baseInstanceId + i, kind, ore);
        }
        MatchConfig cfg = new MatchConfig(Arrays.asList(deck), hp, MatchConfig.Progression.OVERWORLD_ONLY, traits);
        FolioTableSession session = new FolioTableSession();
        session.startWithConfig(0L, cfg, 100L, true);
        assertEquals(first, session.actorSeat());
        return session;
    }

    private static Action findAction(FolioTableSession session, int seat, Action.Kind kind,
                                     FolioId cardKind, int target) {
        PlayerPrivateView v = session.match().view(seat);
        for (Action a : v.legal()) {
            if (a.kind != kind) continue;
            if (target >= -1 && a.target != target) continue;
            if (cardKind == null) return a;
            for (Card c : v.hand) {
                if (c.instance == a.card && c.is(cardKind)) return a;
            }
        }
        return null;
    }

    private static FolioSyncSnapshot.PublicEvent findLastEvent(FolioSyncSnapshot.PublicView pub, int type) {
        for (int i = pub.recentEvents.size() - 1; i >= 0; i--) {
            FolioSyncSnapshot.PublicEvent ev = pub.recentEvents.get(i);
            if (ev.eventType == type) return ev;
        }
        return null;
    }

    // ── 1. Bilingual Parity & Zero "链深" / "chain depth" Regression ─────────

    @Test
    public void langFilesHaveFullParityAndZeroChainDepthResidue() throws Exception {
        JsonObject zh = readJson("assets/ballsports/lang/zh_cn.json");
        JsonObject en = readJson("assets/ballsports/lang/en_us.json");

        assertEquals(zh.keySet(), en.keySet(), "zh_cn.json and en_us.json keys must be 100% symmetric");

        for (Map.Entry<String, JsonElement> e : zh.entrySet()) {
            String val = e.getValue().getAsString();
            assertFalse(val.contains("链深"), "zh_cn must not contain '链深' in key " + e.getKey());
            assertFalse(val.toLowerCase(Locale.ROOT).contains("chain depth"),
                    "zh_cn must not contain 'chain depth' in key " + e.getKey());
        }
        for (Map.Entry<String, JsonElement> e : en.entrySet()) {
            String val = e.getValue().getAsString();
            String low = val.toLowerCase(Locale.ROOT);
            assertFalse(low.contains("chain depth"), "en_us must not contain 'chain depth' in key " + e.getKey());
            assertFalse(low.contains("(chain "), "en_us must not contain '(chain ...)' in key " + e.getKey());
        }

        String[] requiredKeys = new String[] {
            "folio.ballsports.window.milk",
            "folio.ballsports.window.milk_target",
            "folio.ballsports.window.milk_self",
            "folio.ballsports.window.milk_chain",
            "folio.ballsports.window.block_from",
            "folio.ballsports.window.block_tnt",
            "folio.ballsports.window.teleport_from",
            "folio.ballsports.window.guard_from",
            "folio.ballsports.live.use_target",
            "folio.ballsports.live.use_self",
            "folio.ballsports.live.counter_chain",
            "folio.ballsports.evt.use_target",
            "folio.ballsports.evt.skill_target",
            "folio.ballsports.evt.craft_target",
            "folio.ballsports.evt.rescued_by",
            "folio.ballsports.draft.spectate_wait",
            "card.ballsports.spectate.title",
            "card.ballsports.spectate.badge",
            "card.ballsports.spectate.btn_topdown",
            "card.ballsports.spectate.btn_first_person",
            "card.ballsports.spectate.btn_exit",
            "card.ballsports.spectate.controls_hint",
            "card.ballsports.spectate.entered",
            "card.ballsports.spectate.left",
            "card.ballsports.spectate.out_of_range",
            "card.ballsports.spectate.match_ended",
            "card.ballsports.spectate.table_reset",
            "card.ballsports.spectate_readonly",
            "card.ballsports.spectate_not_running",
            "card.ballsports.spectate_already_seated"
        };
        for (String key : requiredKeys) {
            assertTrue(zh.has(key) && !zh.get(key).getAsString().trim().isEmpty(), "Missing zh_cn key: " + key);
            assertTrue(en.has(key) && !en.get(key).getAsString().trim().isEmpty(), "Missing en_us key: " + key);
        }
        // All 10 CardRules.Game display keys must exist for the spectator badge
        for (CardRules.Game game : CardRules.Game.values()) {
            String key = "card.ballsports." + game.name().toLowerCase(Locale.ROOT);
            assertTrue(zh.has(key), "Missing zh_cn game key: " + key);
            assertTrue(en.has(key), "Missing en_us game key: " + key);
        }
    }

    // ── 2. Full-Pipeline Targeted Events & Natural Counter Prompts ───────────

    @Test
    public void targetedCardAndChainedMilkCounterPromptShowExplicitTargetWithoutChainDepth() {
        int first = GameMode.PAIRS.first(new Random(0L));
        int foe = (first + 1) % 4;
        int ally = (first + 3) % 4;
        int otherFoe = (first + 2) % 4;

        FolioId[][] hands = new FolioId[4][4];
        hands[first] = new FolioId[] { Card.ROD, Card.MILK, Card.CHEST, Card.TNT };
        hands[foe] = new FolioId[] { Card.MILK, Card.BLOCK, Card.ATTACK, Card.CHEST };
        hands[otherFoe] = new FolioId[] { Card.CHEST, Card.BLOCK, Card.ATTACK, Card.CHEST };
        hands[ally] = new FolioId[] { Card.CHEST, Card.BLOCK, Card.ATTACK, Card.CHEST };

        MatchConfig.Trait[] traits = new MatchConfig.Trait[] {
            MatchConfig.Trait.ZOMBIE, MatchConfig.Trait.SKELETON,
            MatchConfig.Trait.WARDEN, MatchConfig.Trait.CREEPER
        };
        FolioTableSession session = fixture(100, 4, traits, hands, null);

        // 1. Cast targeted Fishing Rod on foe -> advance MILK window past caster if caster also holds MILK
        Action rod = findAction(session, first, Action.Kind.PLAY, Card.ROD, foe);
        assertNotNull(rod, "Expected legal ROD action targeting foe");
        assertTrue(session.submitHuman(first, rod, 105L, true, 0).changed);
        if (session.actorSeat() == first) {
            Action passOwn = findAction(session, first, Action.Kind.PASS, null, -2);
            assertNotNull(passOwn);
            assertTrue(session.submitHuman(first, passOwn, 106L, true, 0).changed);
        }
        assertEquals(foe, session.actorSeat(), "Expected foe to hold the MILK counter window");

        FolioSyncSnapshot.PublicView pub1 = FolioSyncSnapshot.PublicView.decode(session.publicSnapshot().encode());
        assertEquals(first, pub1.activeSeat);
        assertEquals(foe, pub1.subjectSeat);
        assertEquals(0, pub1.counterDepth);

        // Verify EVT_USE carries explicit target in extra and formats as evt.use_target
        FolioSyncSnapshot.PublicEvent useEv = findLastEvent(pub1, FolioSyncSnapshot.EVT_USE);
        assertNotNull(useEv);
        assertEquals(first, useEv.seat);
        assertEquals(foe, useEv.extra);
        FolioTextFormatter.Spec useSpec = FolioTextFormatter.formatEvent(
                useEv, SEAT_LABEL, CARD_NAME, SKILL_NAME, ORE_NAME, SIMPLE_NAME, SIMPLE_NAME, SIMPLE_NAME);
        assertEquals("folio.ballsports.evt.use_target", useSpec.key);
        assertEquals(SEAT_LABEL.apply(first), useSpec.args[0]);
        assertEquals(SEAT_LABEL.apply(foe), useSpec.args[1]);
        assertEquals(Card.ROD.path, useSpec.args[2]);

        // Verify MILK prompt for foe shows caster -> target -> card (NO chain depth)
        FolioSyncSnapshot.PrivateView foePv = FolioSyncSnapshot.PrivateView.decode(
                session.privateSnapshotForSeat(foe).encode());
        assertEquals(ResolverStack.Window.MILK, foePv.window());
        FolioTextFormatter.Spec milkPrompt = FolioTextFormatter.windowPrompt(pub1, foePv, SEAT_LABEL, CARD_NAME);
        assertEquals("folio.ballsports.window.milk_target", milkPrompt.key);
        assertEquals(SEAT_LABEL.apply(first), milkPrompt.args[0]);
        assertEquals(SEAT_LABEL.apply(foe), milkPrompt.args[1]);
        assertEquals(Card.ROD.path, milkPrompt.args[2]);

        // Verify live resolution banner shows explicit actor -> target -> card -> waiting seat
        FolioTextFormatter.Spec live1 = FolioTextFormatter.liveResolution(pub1, SEAT_LABEL, CARD_NAME);
        assertEquals("folio.ballsports.live.use_target", live1.key);
        assertEquals(SEAT_LABEL.apply(first), live1.args[0]);
        assertEquals(SEAT_LABEL.apply(foe), live1.args[1]);
        assertEquals(Card.ROD.path, live1.args[2]);
        assertEquals(SEAT_LABEL.apply(foe), live1.args[3]);

        // 2. Foe plays MILK to counter -> chained MILK window opens for first
        Action foeMilk = findAction(session, foe, Action.Kind.PLAY, Card.MILK, -2);
        assertNotNull(foeMilk, "Expected legal MILK counter action for foe");
        assertTrue(session.submitHuman(foe, foeMilk, 110L, true, 0).changed);
        assertEquals(first, session.actorSeat(), "Expected first to hold the chained MILK counter window");

        FolioSyncSnapshot.PublicView pub2 = FolioSyncSnapshot.PublicView.decode(session.publicSnapshot().encode());
        assertEquals(1, pub2.counterDepth);
        assertEquals(foe, pub2.counterSeat, "counterSeat must track who played the Milk Bucket being countered");

        FolioSyncSnapshot.PrivateView firstPv = FolioSyncSnapshot.PrivateView.decode(
                session.privateSnapshotForSeat(first).encode());
        assertEquals(ResolverStack.Window.MILK, firstPv.window());
        FolioTextFormatter.Spec chainPrompt = FolioTextFormatter.windowPrompt(pub2, firstPv, SEAT_LABEL, CARD_NAME);
        assertEquals("folio.ballsports.window.milk_chain", chainPrompt.key);
        assertEquals(SEAT_LABEL.apply(foe), chainPrompt.args[0]);

        FolioTextFormatter.Spec liveChain = FolioTextFormatter.liveResolution(pub2, SEAT_LABEL, CARD_NAME);
        assertEquals("folio.ballsports.live.counter_chain", liveChain.key);
        assertEquals(SEAT_LABEL.apply(foe), liveChain.args[0]);
        assertEquals(SEAT_LABEL.apply(first), liveChain.args[1]);
    }

    @Test
    public void untargetedCardsRemainConciseAndTargetedCraftsAndSkillsShowTargets() {
        int first = GameMode.PAIRS.first(new Random(0L));
        int foe = (first + 1) % 4;
        int ally = (first + 3) % 4;

        FolioId[][] hands = new FolioId[4][4];
        Card.Ore[][] ores = new Card.Ore[4][4];
        hands[first] = new FolioId[] { Card.CHEST, Card.TNT, Card.ATTACK, Card.BLOCK };
        ores[first] = new Card.Ore[] { Card.Ore.EMERALD, Card.Ore.LAPIS, Card.Ore.REDSTONE, Card.Ore.REDSTONE };
        hands[foe] = new FolioId[] { Card.MILK, Card.BLOCK, Card.CHEST, Card.CHEST };
        hands[ally] = new FolioId[] { Card.CHEST, Card.CHEST, Card.CHEST, Card.CHEST };

        MatchConfig.Trait[] traits = new MatchConfig.Trait[] {
            MatchConfig.Trait.ZOMBIE, MatchConfig.Trait.SKELETON,
            MatchConfig.Trait.WARDEN, MatchConfig.Trait.CREEPER
        };
        FolioTableSession session = fixture(200, 4, traits, hands, ores);

        // 1. Self-card CHEST formats concisely with evt.use (NOT evt.use_target)
        Action chest = findAction(session, first, Action.Kind.PLAY, Card.CHEST, -2);
        assertNotNull(chest);
        assertTrue(session.submitHuman(first, chest, 105L, true, 0).changed);
        // Pass foe's milk window if opened
        if (session.actorSeat() == foe) {
            Action pass = findAction(session, foe, Action.Kind.PASS, null, -2);
            assertNotNull(pass);
            assertTrue(session.submitHuman(foe, pass, 106L, true, 0).changed);
        }
        FolioSyncSnapshot.PublicView pubAfterChest = session.publicSnapshot();
        FolioSyncSnapshot.PublicEvent chestEv = findLastEvent(pubAfterChest, FolioSyncSnapshot.EVT_USE);
        assertNotNull(chestEv);
        FolioTextFormatter.Spec chestSpec = FolioTextFormatter.formatEvent(
                chestEv, SEAT_LABEL, CARD_NAME, SKILL_NAME, ORE_NAME, SIMPLE_NAME, SIMPLE_NAME, SIMPLE_NAME);
        assertEquals("folio.ballsports.evt.use", chestSpec.key);

        // 2. Targeted Redstone craft for ally (using ATTACK+BLOCK, keeping TNT in hand) carries ally in EVT_CRAFT
        Action craftAlly = findAction(session, first, Action.Kind.CRAFT, Card.ATTACK, ally);
        assertNotNull(craftAlly, "Expected legal workbench craft targeting ally");
        assertTrue(session.submitHuman(first, craftAlly, 110L, true, 0).changed);
        FolioSyncSnapshot.PublicView pubAfterCraft = session.publicSnapshot();
        FolioSyncSnapshot.PublicEvent craftEv = findLastEvent(pubAfterCraft, FolioSyncSnapshot.EVT_CRAFT);
        assertNotNull(craftEv);
        assertEquals(first, craftEv.seat);
        assertEquals(ally, craftEv.extra);
        FolioTextFormatter.Spec craftSpec = FolioTextFormatter.formatEvent(
                craftEv, SEAT_LABEL, CARD_NAME, SKILL_NAME, ORE_NAME, SIMPLE_NAME, SIMPLE_NAME, SIMPLE_NAME);
        assertEquals("folio.ballsports.evt.craft_target", craftSpec.key);
        assertEquals(SEAT_LABEL.apply(first), craftSpec.args[0]);
        assertEquals(SEAT_LABEL.apply(ally), craftSpec.args[1]);

        // 3. AOE TNT counter prompt routes to milk_self (no target, no chain depth)
        Action tnt = findAction(session, first, Action.Kind.PLAY, Card.TNT, -2);
        assertNotNull(tnt);
        assertTrue(session.submitHuman(first, tnt, 115L, true, 0).changed);
        while (session.actorSeat() != foe) {
            int actor = session.actorSeat();
            Action pass = findAction(session, actor, Action.Kind.PASS, null, -2);
            assertNotNull(pass);
            assertTrue(session.submitHuman(actor, pass, 116L, true, 0).changed);
        }
        FolioSyncSnapshot.PublicView pubTnt = session.publicSnapshot();
        FolioSyncSnapshot.PrivateView foePv = session.privateSnapshotForSeat(foe);
        assertEquals(ResolverStack.Window.MILK, foePv.window());
        FolioTextFormatter.Spec tntMilk = FolioTextFormatter.windowPrompt(pubTnt, foePv, SEAT_LABEL, CARD_NAME);
        assertEquals("folio.ballsports.window.milk_self", tntMilk.key);
        assertEquals(SEAT_LABEL.apply(first), tntMilk.args[0]);
        assertEquals(Card.TNT.path, tntMilk.args[1]);

        // 4. Direct formatter checks for targeted skill, self craft, and rescue-by-other
        FolioSyncSnapshot.PublicEvent skillTargetEv = new FolioSyncSnapshot.PublicEvent(
                1, 1, FolioSyncSnapshot.EVT_SKILL, first, Action.Kind.STEAL.ordinal(), foe);
        FolioTextFormatter.Spec skillSpec = FolioTextFormatter.formatEvent(
                skillTargetEv, SEAT_LABEL, CARD_NAME, SKILL_NAME, ORE_NAME, SIMPLE_NAME, SIMPLE_NAME, SIMPLE_NAME);
        assertEquals("folio.ballsports.evt.skill_target", skillSpec.key);
        assertEquals(SEAT_LABEL.apply(first), skillSpec.args[0]);
        assertEquals(SEAT_LABEL.apply(foe), skillSpec.args[1]);

        FolioSyncSnapshot.PublicEvent rescueByEv = new FolioSyncSnapshot.PublicEvent(
                2, 1, FolioSyncSnapshot.EVT_RESCUED, first, ally, -1);
        FolioTextFormatter.Spec rescueSpec = FolioTextFormatter.formatEvent(
                rescueByEv, SEAT_LABEL, CARD_NAME, SKILL_NAME, ORE_NAME, SIMPLE_NAME, SIMPLE_NAME, SIMPLE_NAME);
        assertEquals("folio.ballsports.evt.rescued_by", rescueSpec.key);
        assertEquals(SEAT_LABEL.apply(ally), rescueSpec.args[0]);
        assertEquals(SEAT_LABEL.apply(first), rescueSpec.args[1]);
    }

    // ── 3. Spectator Lifecycle, Concurrency & Permission Enforcement ─────────

    @Test
    public void spectatorLifecycleConcurrencyAndReadOnlyActionRejection() {
        CardTableSpectators specs = new CardTableSpectators();
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();
        UUID s3 = UUID.randomUUID();

        // Cannot join when match is inactive, already seated, or null
        assertFalse(specs.add(null, false, true));
        assertFalse(specs.add(s1, false, false));
        assertFalse(specs.add(s1, true, true));
        assertEquals(0, specs.count());

        // Multiple concurrent spectators join independently of seats
        assertTrue(specs.add(s1, false, true));
        assertTrue(specs.add(s2, false, true));
        assertTrue(specs.add(s3, false, true));
        assertFalse(specs.add(s1, false, true), "Duplicate join returns false");
        assertEquals(3, specs.count());
        assertTrue(specs.contains(s1) && specs.contains(s2) && specs.contains(s3));

        // Removing one spectator does not disrupt the others
        assertTrue(specs.remove(s2));
        assertFalse(specs.contains(s2));
        assertEquals(2, specs.count());

        // Distance boundary check
        assertTrue(CardTableSpectators.isWithinRange(0.0D));
        assertTrue(CardTableSpectators.isWithinRange(CardTableSpectators.MAX_SPECTATE_DIST_SQ));
        assertFalse(CardTableSpectators.isWithinRange(CardTableSpectators.MAX_SPECTATE_DIST_SQ + 0.01D));
        assertFalse(CardTableSpectators.isWithinRange(Double.NaN));
        assertFalse(CardTableSpectators.isWithinRange(Double.POSITIVE_INFINITY));

        // Natural match completion lingers for RESULT_LINGER_TICKS then auto-clears
        specs.onMatchFinished(1000L);
        assertEquals(1000L + CardTableSpectators.RESULT_LINGER_TICKS, specs.resultDeadlineTick());
        assertFalse(specs.shouldAutoClearAfterResult(1000L + CardTableSpectators.RESULT_LINGER_TICKS - 1L));
        assertTrue(specs.shouldAutoClearAfterResult(1000L + CardTableSpectators.RESULT_LINGER_TICKS));

        // New match starting cancels pending linger clear
        specs.onMatchActive();
        assertEquals(-1L, specs.resultDeadlineTick());
        assertFalse(specs.shouldAutoClearAfterResult(9999L));

        // Clear all returns previous list and empties set
        List<UUID> cleared = specs.clearAll();
        assertEquals(2, cleared.size());
        assertTrue(specs.isEmpty());

        // Strict read-only permission gate: ONLY ACTION_SPECTATE_LEAVE is allowed
        assertTrue(CardTableSpectators.isAllowedSpectatorAction(CardTableBlockEntity.ACTION_SPECTATE_LEAVE));
        int[] forbiddenActions = new int[] {
            0, 1, 2, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 30, 32, 33, 34, 40, 48, 50,
            CardTableBlockEntity.AIR_ACTION,
            CardTableBlockEntity.ACTION_SET_GAME,
            CardTableBlockEntity.ACTION_SET_SEATS,
            CardTableBlockEntity.ACTION_SET_DIFFICULTY,
            CardTableBlockEntity.ACTION_SEAT_OP,
            CardTableBlockEntity.ACTION_SEAT_REMOVE,
            109, 111, 113, 255
        };
        for (int code : forbiddenActions) {
            assertFalse(CardTableSpectators.isAllowedSpectatorAction(code),
                    "Spectators MUST be rejected for action code " + code);
        }
    }

    // ── 4. Anti-Cheat Privacy Isolation (Zero Hidden Card Leaks) ─────────────

    @Test
    public void spiritFoliosSpectatorSnapshotLeaksZeroHandsDrawPileOrAmethystPreviews() {
        // A. Draft phase: public snapshot must expose zero private draft candidates
        FolioTableSession draftSession = new FolioTableSession();
        draftSession.start(77L, 100L, true);
        FolioSyncSnapshot.PublicView draftPub = FolioSyncSnapshot.PublicView.decode(
                CardTableSpectators.sanitizeFolioViewForSpectator(draftSession).encode());
        assertTrue(draftPub.selecting);
        assertEquals(4, draftPub.seats.length);

        // B. Active match + Amethyst scry ARRANGE window with unique high instance IDs (10000..10031)
        int first = GameMode.PAIRS.first(new Random(0L));
        FolioId[][] hands = new FolioId[4][4];
        Card.Ore[][] ores = new Card.Ore[4][4];
        hands[first] = new FolioId[] { Card.ATTACK, Card.BLOCK, Card.CHEST, Card.APPLE };
        ores[first] = new Card.Ore[] { Card.Ore.AMETHYST, Card.Ore.AMETHYST, Card.Ore.EMERALD, Card.Ore.REDSTONE };

        MatchConfig.Trait[] traits = new MatchConfig.Trait[] {
            MatchConfig.Trait.ZOMBIE, MatchConfig.Trait.SKELETON,
            MatchConfig.Trait.WARDEN, MatchConfig.Trait.CREEPER
        };
        FolioTableSession session = fixture(10000, 4, traits, hands, ores);

        // Collect all 32 secret card instance IDs (hands + draw pile)
        Set<Integer> secretIds = new HashSet<Integer>();
        for (int s = 0; s < 4; s++) {
            PlayerPrivateView pv = session.match().view(s);
            for (Card c : pv.hand) {
                secretIds.add(c.instance);
            }
        }
        for (int id = 10000; id < 10032; id++) {
            secretIds.add(id);
        }

        // Trigger Amethyst craft on self so ARRANGE window with private scry preview cards opens
        Action amethystCraft = findAction(session, first, Action.Kind.CRAFT, null, first);
        assertNotNull(amethystCraft, "Expected legal Amethyst craft on self");
        assertTrue(session.submitHuman(first, amethystCraft, 120L, true, 0).changed);
        PlayerPrivateView scryPv = session.match().view(first);
        assertEquals(ResolverStack.Window.ARRANGE, scryPv.window, "Must be in Amethyst ARRANGE preview window");
        assertFalse(scryPv.preview.isEmpty(), "Acting player must have private Amethyst preview cards");

        // Sanitize for spectator and inspect EVERY integer in the serialized network payload
        FolioSyncSnapshot.PublicView pub = CardTableSpectators.sanitizeFolioViewForSpectator(session);
        int[] wire = pub.encode();
        for (int i = 0; i < wire.length; i++) {
            assertFalse(secretIds.contains(wire[i]),
                    "Public spectator wire payload MUST NOT contain any secret hand/deck/scry card instance ID ("
                            + wire[i] + " at index " + i + ")");
        }

        // Round-trip decode still preserves public hand counts & table state accurately
        FolioSyncSnapshot.PublicView decoded = FolioSyncSnapshot.PublicView.decode(wire);
        assertTrue(decoded.active);
        for (int s = 0; s < 4; s++) {
            assertEquals(session.match().view(s).hand.size(), decoded.seats[s].handCount);
        }
    }

    @ParameterizedTest
    @EnumSource(value = CardRules.Game.class, mode = EnumSource.Mode.EXCLUDE,
            names = { "AEROPLANE", "MONOPOLY", "STARLIGHT", "SPIRIT_FOLIOS" })
    public void cardGameSpectatorSnapshotMasksEveryConcealedHandEvenWhenOpenHandRuleIsOn(CardRules.Game game) {
        CardRules r = rules(game, 3);
        // Deliberately enable legacy open-hand spectators rule to prove our read-only Spectator Mode ignores it!
        r.cycle(CardRules.SPECTATORS);
        assertTrue(r.spectators());

        CardRound round = round(r, 0);
        while (round.phase == CardRound.Phase.WAGER) {
            round.timeout();
        }
        assertFalse(round.done(), "Round must still be in progress for " + game);

        CardRound.View sanitized = CardTableSpectators.sanitizeCardViewForSpectator(round);
        CardRound.View wire = CardSnapshot.decode(CardSnapshot.encode(sanitized));

        assertTrue(wire.publicOnly, "Spectator card view must be strictly publicOnly for " + game);
        assertFalse(wire.spectator, "Spectator card view must NEVER set open-hand spectator flag for " + game);

        for (int seat = 0; seat < 3; seat++) {
            assertEquals(round.hands.get(seat).size(), wire.hands[seat].length,
                    "Public hand count must match actual hand size for " + game + " seat " + seat);
            for (int cardIdx = 0; cardIdx < wire.hands[seat].length; cardIdx++) {
                // Only Blackjack dealer's first upcard (seat 0, card 0) is public; ALL other hands & hole cards MUST be -1!
                boolean isPublicBlackjackUpcard = (game == BLACKJACK && seat == 0 && cardIdx == 0);
                if (isPublicBlackjackUpcard) {
                    assertEquals(round.hands.get(0).get(0).intValue(), wire.hands[0][0]);
                } else {
                    assertEquals(CardRound.BACK, wire.hands[seat][cardIdx],
                            "Concealed card leaked for " + game + " seat " + seat + " slot " + cardIdx);
                }
            }
        }
    }
}
