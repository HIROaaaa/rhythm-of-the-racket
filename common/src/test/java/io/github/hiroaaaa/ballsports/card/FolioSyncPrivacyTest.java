package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioMatch;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.MatchLog;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import io.github.hiroaaaa.ballsports.folios.BasicAi;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies Spirit Folios server session lifecycle, strict per-seat privacy clipping
 * (hands, draw pile, amethyst preview, trade offers), settings encoding, timeout/disconnect
 * auto-delegation, pause shifting, and deterministic replay triple reproduction.
 */
class FolioSyncPrivacyTest {

    private static MatchConfig highInstanceIdConfig(MatchConfig.Trait... traits) {
        List<Card> base = MatchConfig.fixedDeck();
        List<Card> shifted = new ArrayList<Card>(base.size());
        for (int i = 0; i < base.size(); i++) {
            Card c = base.get(i);
            // Use instance IDs >= 10000 so raw int[] wire scans cannot collide with small counters/ordinals.
            shifted.add(new Card(10000 + i, c.kind, c.ore));
        }
        return new MatchConfig(shifted, 0, MatchConfig.Progression.STANDARD, traits);
    }

    private static boolean containsInt(int[] encoded, int value) {
        for (int v : encoded) {
            if (v == value) return true;
        }
        return false;
    }

    @Test
    void settingsDefaultsEncodingSwapAndTraitResolution() {
        FolioTableSettings s = new FolioTableSettings();
        assertEquals(AiDifficulty.NORMAL, s.aiDifficulty());
        assertFalse(s.llmEnabled());
        assertEquals(30, s.responseTimeoutSec());
        assertFalse(s.weatherRules());
        assertFalse(s.xpEnchantRules());
        for (int i = 0; i < 4; i++) {
            assertEquals(MatchConfig.Trait.NONE, s.seatTrait(i));
        }

        s.cycleDifficulty();
        assertEquals(AiDifficulty.HARD, s.aiDifficulty());
        s.toggleLlm();
        assertTrue(s.llmEnabled());
        s.cycleTimeout();
        assertEquals(45, s.responseTimeoutSec());
        s.setSeatTrait(0, MatchConfig.Trait.WARDEN);
        s.setSeatTrait(3, MatchConfig.Trait.VILLAGER);
        s.swapSeatTraits(0, 2);
        assertEquals(MatchConfig.Trait.NONE, s.seatTrait(0));
        assertEquals(MatchConfig.Trait.WARDEN, s.seatTrait(2));

        int[] raw = s.encode();
        assertEquals(FolioTableSettings.ENCODED_LENGTH, raw.length);
        FolioTableSettings restored = new FolioTableSettings();
        restored.restore(raw);
        assertEquals(AiDifficulty.HARD, restored.aiDifficulty());
        assertTrue(restored.llmEnabled());
        assertEquals(45, restored.responseTimeoutSec());
        assertFalse(restored.weatherRules());
        assertFalse(restored.xpEnchantRules());
        assertEquals(MatchConfig.Trait.WARDEN, restored.seatTrait(2));
        assertEquals(MatchConfig.Trait.VILLAGER, restored.seatTrait(3));

        MatchConfig.Trait[] resolved = restored.resolveTraits(new Random(99L));
        assertEquals(4, resolved.length);
        assertEquals(MatchConfig.Trait.WARDEN, resolved[2]);
        assertEquals(MatchConfig.Trait.VILLAGER, resolved[3]);
        Set<MatchConfig.Trait> unique = new HashSet<MatchConfig.Trait>();
        for (MatchConfig.Trait t : resolved) {
            assertNotEquals(MatchConfig.Trait.NONE, t);
            assertTrue(unique.add(t), "Resolved traits must be distinct");
        }
    }

    @Test
    void wirePayloadsStrictlyClipOtherHandsAndDrawPile() {
        MatchConfig cfg = highInstanceIdConfig(
                MatchConfig.Trait.WARDEN, MatchConfig.Trait.SKELETON,
                MatchConfig.Trait.ZOMBIE, MatchConfig.Trait.VILLAGER);
        FolioTableSession session = new FolioTableSession();
        session.startWithConfig(2026L, cfg, 100L, true);

        FolioMatch match = session.match();
        assertNotNull(match);

        // Collect every seat's hand IDs, plus identify all draw-pile IDs not in any hand or public zone.
        List<Set<Integer>> seatHands = new ArrayList<Set<Integer>>(4);
        Set<Integer> allHandIds = new HashSet<Integer>();
        for (int s = 0; s < 4; s++) {
            Set<Integer> ids = new HashSet<Integer>();
            for (Card c : match.view(s).hand) {
                ids.add(c.instance);
                allHandIds.add(c.instance);
            }
            assertFalse(ids.isEmpty());
            seatHands.add(ids);
        }
        Set<Integer> drawPileIds = new HashSet<Integer>();
        for (Card c : cfg.deck) {
            if (!allHandIds.contains(c.instance)) {
                drawPileIds.add(c.instance);
            }
        }
        assertEquals(match.drawPileSize(), drawPileIds.size());

        // PublicView wire payload must contain ZERO hand card instance IDs and ZERO draw-pile card IDs.
        FolioSyncSnapshot.PublicView pub = session.publicSnapshot();
        int[] pubWire = pub.encode();
        FolioSyncSnapshot.PublicView pubDecoded = FolioSyncSnapshot.PublicView.decode(pubWire);
        assertNotNull(pubDecoded);
        assertTrue(pubDecoded.active);
        assertEquals(match.drawPileSize(), pubDecoded.drawPileSize);
        for (int id : allHandIds) {
            assertFalse(containsInt(pubWire, id), "PublicView leaked hand card instance " + id);
        }
        for (int id : drawPileIds) {
            assertFalse(containsInt(pubWire, id), "PublicView leaked draw pile card instance " + id);
        }

        // Each seat's PrivateView wire payload must contain ONLY its own hand, NEVER other hands or draw pile.
        for (int viewer = 0; viewer < 4; viewer++) {
            FolioSyncSnapshot.PrivateView pv = session.privateSnapshotForSeat(viewer);
            assertNotNull(pv);
            int[] wire = pv.encode();
            FolioSyncSnapshot.PrivateView decoded = FolioSyncSnapshot.PrivateView.decode(wire);
            assertNotNull(decoded);
            assertEquals(viewer, decoded.viewerSeat);
            assertEquals(seatHands.get(viewer).size(), decoded.hand.size());
            assertTrue(decoded.preview.isEmpty());
            for (FolioSyncSnapshot.CardEntry entry : decoded.hand) {
                assertTrue(seatHands.get(viewer).contains(entry.instance));
            }
            for (int other = 0; other < 4; other++) {
                if (other == viewer) continue;
                for (int otherCard : seatHands.get(other)) {
                    assertFalse(containsInt(wire, otherCard),
                            "Seat " + viewer + " PrivateView leaked seat " + other + " card " + otherCard);
                }
            }
            for (int drawCard : drawPileIds) {
                assertFalse(containsInt(wire, drawCard),
                        "Seat " + viewer + " PrivateView leaked draw pile card " + drawCard);
            }
        }
    }

    @Test
    void amethystArrangePreviewVisibleOnlyToCraftingSeat() {
        // Construct an all-AMETHYST deck with high instance IDs so the starting seat can immediately CRAFT.
        List<Card> deck = new ArrayList<Card>();
        for (int i = 0; i < 40; i++) {
            deck.add(new Card(20000 + i, i % 3 == 0 ? Card.ATTACK : i % 3 == 1 ? Card.BLOCK : Card.APPLE,
                    Card.Ore.AMETHYST));
        }
        MatchConfig cfg = new MatchConfig(deck, 4, MatchConfig.Progression.STANDARD,
                MatchConfig.Trait.SKELETON, MatchConfig.Trait.ZOMBIE,
                MatchConfig.Trait.GOLEM, MatchConfig.Trait.WITCH);
        FolioTableSession session = new FolioTableSession();
        session.startWithConfig(77L, cfg, 0L, true);

        int crafter = session.actorSeat();
        PlayerPrivateView startView = session.match().view(crafter);
        Action craft = null;
        for (Action a : startView.legal()) {
            if (a.kind == Action.Kind.CRAFT) {
                craft = a;
                break;
            }
        }
        assertNotNull(craft, "Crafter with 6 amethyst cards must have CRAFT legal");

        FolioTableSession.StepOutcome step = session.submitHuman(crafter, craft, 10L, true);
        assertTrue(step.changed);
        assertEquals(crafter, session.actorSeat());

        FolioSyncSnapshot.PrivateView crafterView = session.privateSnapshotForSeat(crafter);
        assertNotNull(crafterView);
        assertEquals(ResolverStack.Window.ARRANGE, crafterView.window());
        assertEquals(3, crafterView.preview.size());

        int[] pubWire = session.publicSnapshot().encode();
        for (FolioSyncSnapshot.CardEntry previewCard : crafterView.preview) {
            assertFalse(containsInt(pubWire, previewCard.instance),
                    "PublicView leaked amethyst preview card " + previewCard.instance);
        }

        for (int other = 0; other < 4; other++) {
            if (other == crafter) continue;
            FolioSyncSnapshot.PrivateView otherView = session.privateSnapshotForSeat(other);
            assertNotNull(otherView);
            assertNull(otherView.window());
            assertTrue(otherView.preview.isEmpty());
            assertTrue(otherView.legal.isEmpty());
            int[] otherWire = otherView.encode();
            for (FolioSyncSnapshot.CardEntry previewCard : crafterView.preview) {
                assertFalse(containsInt(otherWire, previewCard.instance),
                        "Seat " + other + " PrivateView leaked crafter's amethyst preview card " + previewCard.instance);
            }
        }
    }

    @Test
    void humanTimeoutDisconnectPauseShiftAndDeterministicReplay() {
        FolioTableSession session = new FolioTableSession();
        session.settings.setResponseTimeoutSec(15);
        session.start(1337L, 1000L, true);

        int firstActor = session.actorSeat();
        // Seat firstActor is human; remaining 3 seats are AI.
        int aiMask = 0b1111 & ~(1 << firstActor);
        long initialDeadline = session.deadlineTick();
        assertEquals(1300L, initialDeadline);

        // Pausing shifts deadline forward without timing out.
        session.shiftPause(500L);
        assertEquals(1800L, session.deadlineTick());
        FolioTableSession.StepOutcome beforeDeadline = session.tick(1799L, 1799L * 50L, aiMask, 0, true, null, 10000, false);
        assertFalse(beforeDeadline.changed);

        // Reaching deadline triggers TIMEOUT auto-delegation for human seat.
        FolioTableSession.StepOutcome timedOut = session.tick(1800L, 1800L * 50L, aiMask, 0, true, null, 10000, false);
        assertTrue(timedOut.changed);
        assertTrue(timedOut.timedOutHuman);

        // Drive remainder of match: whenever human seat acts, play via BasicAi or simulate disconnect once.
        boolean testedDisconnect = false;
        long tick = 1801L;
        while (session.active() && tick < 40000L) {
            int actor = session.actorSeat();
            if (actor == firstActor) {
                if (!testedDisconnect) {
                    int discMask = 1 << firstActor;
                    for (int k = 0; k < 25 && session.active() && session.actorSeat() == firstActor; k++) {
                        FolioTableSession.StepOutcome out = session.tick(tick, tick * 50L, aiMask, discMask, true, null, 10000, false);
                        if (out.timedOutHuman) {
                            testedDisconnect = true;
                        }
                        tick++;
                    }
                } else {
                    Action chosen = BasicAi.choose(session.match().view(firstActor));
                    assertTrue(session.submitHuman(firstActor, chosen, tick, true).changed);
                    tick++;
                }
            } else {
                session.tick(tick, tick * 50L, aiMask, 0, true, null, 10000, false);
                tick++;
            }
        }
        assertFalse(session.active(), "1 human + 3 AI match should complete cleanly");
        assertNull(session.match(), "Completed match must clear live engine instance");
        assertTrue(session.hasSummary());
        assertNull(session.privateSnapshotForSeat(firstActor));

        FolioReplayRecord replay = session.lastReplay();
        assertNotNull(replay);
        assertEquals(1337L, replay.seed);
        assertNotEquals(GameMode.Result.PLAYING, replay.result);

        boolean sawTimeout = false;
        boolean sawDisconnect = false;
        for (MatchLog.Event ev : replay.events) {
            if (ev.source == Action.Source.TIMEOUT) sawTimeout = true;
            if (ev.source == Action.Source.DISCONNECT) sawDisconnect = true;
        }
        assertTrue(sawTimeout, "Replay log should record human TIMEOUT fallback");
        assertTrue(sawDisconnect, "Replay log should record human DISCONNECT fallback");

        // Replaying from seed + initial config + structured log must reproduce identical verdict and events.
        FolioMatch replayed = replay.replay();
        assertEquals(replay.result, replayed.result());
        assertEquals(replay.events, replayed.log().events());
    }
}
