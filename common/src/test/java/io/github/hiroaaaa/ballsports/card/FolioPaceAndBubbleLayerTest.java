package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.core.client.MaidDialogueDisplayMode;
import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verification suite for:
 * <ol>
 *   <li>Slower built-in {@code BasicAi} pacing cadence, turn-start thinking pause, strict
 *       anti-burst spacing for same-turn consecutive plays, response-window pass cooldown,
 *       3 speed presets, and headless fast-mode preservation.</li>
 *   <li>Top-layer maid speech bubble Z-ordering (strictly above hand fan, dragged cards, craft
 *       modals, detail overlays, and strictly below virtual cursor), overhead heart-plaque
 *       avoidance, viewport clamping, and 3D ghosting suppression contract.</li>
 * </ol>
 */
public class FolioPaceAndBubbleLayerTest {

    private static FolioTableSession fixture(FolioId[][] seatHands, Card.Ore[][] seatOres) {
        Random rng = new Random(0L);
        GameMode.PAIRS.first(rng);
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
            deck[positions.get(31 - i)] = new Card(500 + i, kind, ore);
        }
        MatchConfig.Trait[] traits = new MatchConfig.Trait[] {
            MatchConfig.Trait.ZOMBIE, MatchConfig.Trait.SKELETON,
            MatchConfig.Trait.WARDEN, MatchConfig.Trait.CREEPER
        };
        MatchConfig cfg = new MatchConfig(Arrays.asList(deck), 4, MatchConfig.Progression.OVERWORLD_ONLY, traits);
        FolioTableSession session = new FolioTableSession();
        session.settings.setAiPace(FolioTableSettings.AiPace.STANDARD);
        session.settings.setLlmEnabled(false);
        session.startWithConfig(0L, cfg, 100L, false);
        return session;
    }

    // ── 1. Built-in BasicAi Pacing & Anti-Burst Tests ────────────────────────

    @Test
    public void sameTurnConsecutivePlaysWaitFullPlayCooldownAndNeverBurst() {
        int first = GameMode.PAIRS.first(new Random(0L));
        FolioId[][] hands = new FolioId[4][4];
        // Give first seat multiple uncontested playable cards so BasicAi makes back-to-back plays in one turn
        hands[first] = new FolioId[] { Card.CHEST, Card.SWORD, Card.PLATE, Card.HORSE };
        for (int s = 0; s < 4; s++) {
            if (s != first) {
                hands[s] = new FolioId[] { Card.BLOCK, Card.BLOCK, Card.BLOCK, Card.BLOCK };
            }
        }
        FolioTableSession session = fixture(hands, null);
        assertEquals(first, session.actorSeat());

        // Turn-start thinking pause at match start = 28 ticks (tick 100 -> 128)
        assertEquals(FolioTableSession.PaceCategory.TURN_START, session.lastPaceCategory());
        assertEquals(128L, session.aiDelayUntilTick());
        for (long t = 101L; t < 128L; t++) {
            assertFalse(session.tick(t, t * 50L, 0b1111, 0, false, null, 10000).changed,
                    "AI must wait full turn-start pause before first play at tick " + t);
        }

        // First card play executes at tick 128 -> must enforce full PLAY_OR_SKILL (52 ticks -> tick 180)
        FolioTableSession.StepOutcome play1 = session.tick(128L, 128L * 50L, 0b1111, 0, false, null, 10000);
        assertTrue(play1.changed);
        assertEquals(first, session.actorSeat(), "Same AI seat should remain active for next card in PLAY");
        assertEquals(FolioTableSession.PaceCategory.PLAY_OR_SKILL, session.lastPaceCategory());
        assertEquals(128L + 52L, session.aiDelayUntilTick(),
                "Consecutive same-turn play must enforce full 52-tick PLAY_OR_SKILL cooldown");

        // Verify zero burst on ticks 129..179 (including same-tick re-invocation at 128!)
        assertFalse(session.tick(128L, 128L * 50L, 0b1111, 0, false, null, 10000).changed,
                "Must never execute two AI actions on the same tick");
        for (long t = 129L; t < 180L; t++) {
            assertFalse(session.tick(t, t * 50L, 0b1111, 0, false, null, 10000).changed,
                    "AI must not fire second card early at tick " + t);
        }

        // Second card executes cleanly at tick 180
        FolioTableSession.StepOutcome play2 = session.tick(180L, 180L * 50L, 0b1111, 0, false, null, 10000);
        assertTrue(play2.changed);
        assertEquals(FolioTableSession.PaceCategory.PLAY_OR_SKILL, session.lastPaceCategory());
        assertEquals(180L + 52L, session.aiDelayUntilTick());
    }

    @Test
    public void turnTransitionEnforcesTurnStartPauseAndResponsePassUsesResponseCooldown() {
        int first = GameMode.PAIRS.first(new Random(0L));
        int foe = first ^ 1; // guaranteed adjacent enemy in 2v2 PAIRS (0<->1, 2<->3)
        int nextSeat = (first + 1) % 4;
        FolioId[][] hands = new FolioId[4][4];
        hands[first] = new FolioId[] { Card.ATTACK, Card.CHEST, Card.BLOCK, Card.BLOCK };
        hands[foe] = new FolioId[] { Card.BLOCK, Card.CHEST, Card.SWORD, Card.PLATE };
        hands[nextSeat] = new FolioId[] { Card.BLOCK, Card.CHEST, Card.SWORD, Card.PLATE };
        FolioTableSession session = fixture(hands, null);
        int aiMask = 0b1111 & ~(1 << first); // first is human, other 3 seats are AI

        // 1. Human attacks adjacent enemy AI -> enters BLOCK response window -> AI must wait RESPONSE (36 ticks)
        Action atk = null;
        PlayerPrivateView pv = session.match().view(first);
        for (Action a : pv.legal()) {
            if (a.kind == Action.Kind.PLAY && a.target == foe) {
                for (Card c : pv.hand) {
                    if (c.instance == a.card && c.is(Card.ATTACK)) {
                        atk = a;
                        break;
                    }
                }
            }
        }
        assertNotNull(atk);
        assertTrue(session.submitHuman(first, atk, 200L, false, aiMask).changed);
        assertEquals(foe, session.actorSeat());
        assertEquals(ResolverStack.Window.BLOCK, session.match().view(foe).window);
        assertEquals(FolioTableSession.PaceCategory.RESPONSE, session.lastPaceCategory());
        assertEquals(236L, session.aiDelayUntilTick(), "AI response window must wait 36 ticks");

        // AI responds at tick 236 -> settling response window must also use RESPONSE (36 ticks)
        assertFalse(session.tick(235L, 235L * 50L, aiMask, 0, false, null, 10000).changed);
        assertTrue(session.tick(236L, 236L * 50L, aiMask, 0, false, null, 10000).changed);
        assertEquals(FolioTableSession.PaceCategory.RESPONSE, session.lastPaceCategory());
        assertEquals(236L + 36L, session.aiDelayUntilTick());

        // 2. Human ends turn (PASS in PLAY) -> turn hands off to AI nextSeat entering fresh PLAY turn
        Action passPlay = null;
        for (Action a : session.match().view(first).legal()) {
            if (a.kind == Action.Kind.PASS) {
                passPlay = a;
                break;
            }
        }
        assertNotNull(passPlay);
        assertTrue(session.submitHuman(first, passPlay, 300L, false, aiMask).changed);
        // Drain human discard if any so nextSeat enters PLAY
        long tick = 300L;
        while (session.actorSeat() == first && session.match().view(first).window == ResolverStack.Window.DISCARD) {
            tick += 5L;
            Action disc = session.match().view(first).legal().get(0);
            assertTrue(session.submitHuman(first, disc, tick, false, aiMask).changed);
        }
        assertEquals(nextSeat, session.actorSeat());
        assertEquals(ResolverStack.Window.PLAY, session.match().view(nextSeat).window);
        assertEquals(FolioTableSession.PaceCategory.TURN_START, session.lastPaceCategory(),
                "Entering a fresh AI PLAY turn must trigger TURN_START thinking pause");
        assertEquals(tick + 28L, session.aiDelayUntilTick(),
                "New AI turn must pause 28 ticks before playing its first card");
        assertFalse(session.tick(tick + 27L, (tick + 27L) * 50L, aiMask, 0, false, null, 10000).changed);
        assertTrue(session.tick(tick + 28L, (tick + 28L) * 50L, aiMask, 0, false, null, 10000).changed);
    }

    @Test
    public void fastHeadlessModeAndDraftBeatRespectConstraints() {
        FolioTableSession draft = new FolioTableSession();
        draft.settings.setAiPace(FolioTableSettings.AiPace.STANDARD);
        draft.start(99L, 500L, false);
        // Seat 0 is human; seats 1..3 are AI. Lock seat 0 well after initial draft delay to verify no tick+0 snap!
        MatchConfig.Trait seat0Pick = draft.draftCandidatesForSeat(0)[0];
        assertTrue(draft.submitDraft(0, seat0Pick, 600L, false, 0b1110).changed);
        assertEquals(626L, draft.aiDelayUntilTick(),
                "Remaining AI seats must wait one clean 26-tick draft beat instead of instant-picking on tick+0");
        assertFalse(draft.tick(625L, 625L * 50L, 0b1110, 0, false, null, 10000).changed);
        assertTrue(draft.tick(626L, 626L * 50L, 0b1110, 0, false, null, 10000).changed);

        // Headless fastMode keeps delays crisp (<= 6 ticks) across all 3 speed presets
        for (FolioTableSettings.AiPace pace : FolioTableSettings.AiPace.values()) {
            draft.settings.setAiPace(pace);
            for (FolioTableSession.PaceCategory cat : FolioTableSession.PaceCategory.values()) {
                int fastDelay = draft.computeAiDelayTicks(cat, true);
                assertTrue(fastDelay >= 1 && fastDelay <= 7,
                        "Fast mode delay out of bounds for " + pace + "/" + cat + ": " + fastDelay);
            }
        }
    }

    // ── 2. Top-Layer Bubble Z-Order, Plaque Avoidance & Anti-Ghosting Tests ──

    @Test
    public void bubbleZLayerStrictlyExceedsAllCardsAndModalsWhileStayingBelowCursor() {
        assertTrue(TabletopBubbleLayout.BUBBLE_TOP_Z > TabletopBubbleLayout.FAN_MAX_Z,
                "Bubble Z must be strictly above hovered hand fan cards");
        assertTrue(TabletopBubbleLayout.BUBBLE_TOP_Z > TabletopBubbleLayout.DRAG_CARD_Z,
                "Bubble Z must be strictly above docked/dragged cards and craft dragged cards");
        assertTrue(TabletopBubbleLayout.BUBBLE_TOP_Z > TabletopBubbleLayout.DETAIL_OVERLAY_Z,
                "Bubble Z must be strictly above detail hover overlays");
        assertTrue(TabletopBubbleLayout.BUBBLE_TOP_Z < TabletopBubbleLayout.CURSOR_Z,
                "Bubble Z must remain below captured virtual cursor");
    }

    @Test
    public void overheadBubbleAvoidsHeartPlaqueAndClampsInsideViewportEdges() {
        int sw = 480;
        int sh = 270;
        int boxW = 160;
        int boxH = 28;
        int topSafe = 34;
        int botSafe = 24;

        // Case 1: Mid-screen maid plaque -> bubble sits cleanly directly above plaque with downward tail
        float plaqueX = 180.0F;
        float plaqueY = 110.0F;
        float plaqueW = 112.0F;
        float plaqueH = 26.0F;
        TabletopBubbleLayout.Placement mid = TabletopBubbleLayout.place(
                sw, sh, boxW, boxH, topSafe, botSafe,
                true, plaqueX, plaqueY, plaqueW, plaqueH, false,
                true, plaqueX + plaqueW * 0.5F, plaqueY);
        assertEquals(TabletopBubbleLayout.BUBBLE_TOP_Z, mid.z);
        assertTrue(mid.drawTail);
        assertTrue(mid.y + mid.height <= plaqueY, "Bubble must sit above plaque without covering hearts");
        assertFalse(TabletopBubbleLayout.overlaps(mid.x, mid.y, mid.width, mid.height,
                plaqueX, plaqueY, plaqueW, plaqueH));
        assertTrue(mid.x >= TabletopBubbleLayout.EDGE_PAD && mid.x + mid.width <= sw - TabletopBubbleLayout.EDGE_PAD);
        assertTrue(mid.tailX >= mid.x && mid.tailX <= mid.x + mid.width);

        // Case 2: Plaque jammed near top header (y = 38) -> shifts beside/below plaque with ZERO overlap
        float highY = 38.0F;
        TabletopBubbleLayout.Placement high = TabletopBubbleLayout.place(
                sw, sh, boxW, boxH, topSafe, botSafe,
                true, 180.0F, highY, plaqueW, plaqueH, false,
                true, 236.0F, highY);
        assertEquals(TabletopBubbleLayout.BUBBLE_TOP_Z, high.z);
        assertFalse(TabletopBubbleLayout.overlaps(high.x, high.y, high.width, high.height,
                180.0F, highY, plaqueW, plaqueH),
                "Top-edge bubble must never overlap maid's overhead red-heart plaque");
        assertTrue(high.x >= TabletopBubbleLayout.EDGE_PAD && high.x + high.width <= sw - TabletopBubbleLayout.EDGE_PAD);
        assertTrue(high.y >= topSafe && high.y + high.height <= sh - botSafe);

        // Case 3: Far-right screen edge maid -> strictly clamped inside right edge
        TabletopBubbleLayout.Placement rightEdge = TabletopBubbleLayout.place(
                sw, sh, boxW, boxH, topSafe, botSafe,
                true, sw - 90.0F, 120.0F, 86.0F, 26.0F, false,
                true, sw - 47.0F, 120.0F);
        assertTrue(rightEdge.x + rightEdge.width <= sw - TabletopBubbleLayout.EDGE_PAD);
        assertTrue(rightEdge.x >= TabletopBubbleLayout.EDGE_PAD);
        assertFalse(TabletopBubbleLayout.overlaps(rightEdge.x, rightEdge.y, rightEdge.width, rightEdge.height,
                sw - 90.0F, 120.0F, 86.0F, 26.0F));

        // Case 4: Poker/Board game (no plaque, visible projected maid head) -> directly above head inside viewport
        TabletopBubbleLayout.Placement headOnly = TabletopBubbleLayout.place(
                sw, sh, boxW, boxH, 22, 42,
                false, 0, 0, 0, 0, false,
                true, 240.0F, 130.0F);
        assertEquals(TabletopBubbleLayout.BUBBLE_TOP_Z, headOnly.z);
        assertTrue(headOnly.drawTail);
        assertTrue(headOnly.y + headOnly.height <= 130);
        assertTrue(headOnly.y >= 22);

        // Case 5: Off-screen speaker fallback -> upper-center safe strip strictly above bottom hand fan
        TabletopBubbleLayout.Placement offScreen = TabletopBubbleLayout.place(
                sw, sh, boxW, boxH, topSafe, botSafe,
                false, 0, 0, 0, 0, false,
                false, 0, 0);
        assertEquals(TabletopBubbleLayout.BUBBLE_TOP_Z, offScreen.z);
        assertFalse(offScreen.drawTail);
        assertTrue(offScreen.y >= topSafe && offScreen.y + offScreen.height <= sh / 2,
                "Off-screen fallback must stay in upper half, strictly clear of bottom hand fan");
    }

    @Test
    public void tabletop3DBubbleSuppressorIsolatesActiveTableMaidsAndRestoresOnClear() {
        try {
            MaidDialogueDisplayMode.clearTabletopBubbleSuppressor();
            assertFalse(MaidDialogueDisplayMode.isTabletop3DBubbleSuppressed(42));

            MaidDialogueDisplayMode.registerTabletopBubbleSuppressor(id -> id == 42 || id == 77);
            assertTrue(MaidDialogueDisplayMode.isTabletop3DBubbleSuppressed(42));
            assertTrue(MaidDialogueDisplayMode.isTabletop3DBubbleSuppressed(77));
            assertFalse(MaidDialogueDisplayMode.isTabletop3DBubbleSuppressed(99),
                    "Unrelated non-table maids must keep normal 3D chat bubbles");
            assertFalse(MaidDialogueDisplayMode.isTabletop3DBubbleSuppressed(-1));

            MaidDialogueDisplayMode.clearTabletopBubbleSuppressor();
            assertFalse(MaidDialogueDisplayMode.isTabletop3DBubbleSuppressed(42),
                    "Normal 3D chat bubbles must immediately resume once tabletop suppression clears");
        } finally {
            MaidDialogueDisplayMode.clearTabletopBubbleSuppressor();
        }
    }

    @Test
    public void fullMultiTurnAiMatchEnforcesEveryMinimumTickIntervalAndNeverLeaksBoardFastFlag() throws Exception {
        // 1. Run a real-time (fastMode = false) 4-AI match for 12+ consecutive steps and assert EVERY
        //    actual tick gap strictly equals its PaceCategory bucket under STANDARD speed.
        MatchConfig cfg = MatchConfig.standard(
                MatchConfig.Trait.ZOMBIE, MatchConfig.Trait.SKELETON,
                MatchConfig.Trait.WARDEN, MatchConfig.Trait.VILLAGER);
        FolioTableSession session = new FolioTableSession();
        session.settings.setAiPace(FolioTableSettings.AiPace.STANDARD);
        session.settings.setLlmEnabled(false);
        session.startWithConfig(2027L, cfg, 1000L, false);

        long lastEventTick = 1000L;
        FolioTableSession.PaceCategory expectedCat = session.lastPaceCategory();
        assertEquals(FolioTableSession.PaceCategory.TURN_START, expectedCat);
        int observedSteps = 0;
        for (long t = 1001L; t <= 2600L && session.active() && observedSteps < 15; t++) {
            FolioTableSession.StepOutcome out = session.tick(t, t * 50L, 0b1111, 0, false, null, 10000);
            if (out.changed) {
                long gap = t - lastEventTick;
                assertEquals(expectedCat.standardTicks, gap,
                        "AI step #" + observedSteps + " violated expected " + expectedCat + " gap");
                lastEventTick = t;
                expectedCat = session.lastPaceCategory();
                observedSteps++;
            }
        }
        assertTrue(observedSteps >= 12, "Expected at least 12 paced AI steps, observed " + observedSteps);

        // 2. Verify CardTableBlockEntity never leaks boardgame fastBoard flag into Spirit Folios calls.
        java.nio.file.Path root = java.nio.file.Files.isDirectory(java.nio.file.Paths.get("common"))
                ? java.nio.file.Paths.get(".") : java.nio.file.Paths.get("..");
        String beSrc = new String(java.nio.file.Files.readAllBytes(
                root.resolve("common/src/main/java/io/github/hiroaaaa/ballsports/card/CardTableBlockEntity.java")),
                java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(beSrc.contains("folios.start(RANDOM.nextLong(),now,fast)"),
                "CardTableBlockEntity must not leak boardgame fast flag into folios.start");
        assertFalse(beSrc.contains("discMask, fast, client"),
                "CardTableBlockEntity must not leak boardgame fast flag into folios.tick");
        assertFalse(beSrc.contains("w.getTime(), table.fast, aiMask"),
                "CardTableBlockEntity must not leak boardgame fast flag into submitDraft/submitHuman");
    }
}
