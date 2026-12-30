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
        assertEquals(2, s.draftChoices());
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
        s.cycleDraftChoices();
        assertEquals(3, s.draftChoices());
        s.cycleDraftChoices();
        assertEquals(4, s.draftChoices());
        s.cycleDraftChoices();
        assertEquals(2, s.draftChoices());
        s.setDraftChoices(3);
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
        assertEquals(3, restored.draftChoices());
        assertFalse(restored.weatherRules());
        assertFalse(restored.xpEnchantRules());
        assertEquals(MatchConfig.Trait.WARDEN, restored.seatTrait(2));
        assertEquals(MatchConfig.Trait.VILLAGER, restored.seatTrait(3));

        // Legacy 9-element encoded settings restore cleanly with default draftChoices=2.
        FolioTableSettings legacyRestored = new FolioTableSettings();
        legacyRestored.restore(java.util.Arrays.copyOf(raw, 9));
        assertEquals(2, legacyRestored.draftChoices());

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
    void draftPhaseDealsDisjointPoolsClipsPrivateCandidatesAndStartsMatch() {
        FolioTableSession session = new FolioTableSession();
        session.settings.setResponseTimeoutSec(15);
        int seq0 = session.stateSeq();
        session.start(2026L, 100L, true);

        assertTrue(session.active());
        assertTrue(session.selecting());
        assertNull(session.match());
        assertEquals(0, session.draftLockedMask());
        assertTrue(session.stateSeq() > seq0);

        // 8-choose-2 strictly disjoint starter pools across all 4 seats.
        Set<MatchConfig.Trait> allOffered = new HashSet<MatchConfig.Trait>();
        MatchConfig.Trait[][] pools = new MatchConfig.Trait[4][2];
        for (int s = 0; s < 4; s++) {
            MatchConfig.Trait[] pool = session.draftCandidatesForSeat(s);
            assertEquals(2, pool.length);
            pools[s] = pool;
            for (MatchConfig.Trait t : pool) {
                assertNotEquals(MatchConfig.Trait.NONE, t);
                assertTrue(allOffered.add(t), "Draft candidate duplicated across seats: " + t);
            }
        }
        assertEquals(8, allOffered.size());

        // PublicView must not reveal any creature trait during SELECTING.
        FolioSyncSnapshot.PublicView pub = FolioSyncSnapshot.PublicView.decode(session.publicSnapshot().encode());
        assertNotNull(pub);
        assertTrue(pub.active);
        assertTrue(pub.selecting);
        assertEquals(0, pub.draftLockedMask);
        for (int s = 0; s < 4; s++) {
            assertEquals(MatchConfig.Trait.NONE, pub.seats[s].trait());
        }

        // PrivateView must clip draft candidates strictly to the viewer's own seat.
        for (int viewer = 0; viewer < 4; viewer++) {
            FolioSyncSnapshot.PrivateView pv = FolioSyncSnapshot.PrivateView.decode(
                    session.privateSnapshotForSeat(viewer).encode());
            assertNotNull(pv);
            assertTrue(pv.selecting);
            assertTrue(pv.needsDraftChoice());
            assertTrue(pv.hasWindow());
            assertEquals(2, pv.draftCandidates.length);
            assertEquals(pools[viewer][0].ordinal(), pv.draftCandidates[0]);
            assertEquals(pools[viewer][1].ordinal(), pv.draftCandidates[1]);
            for (int other = 0; other < 4; other++) {
                if (other == viewer) continue;
                for (int candOrd : pv.draftCandidates) {
                    assertNotEquals(pools[other][0].ordinal(), candOrd);
                    assertNotEquals(pools[other][1].ordinal(), candOrd);
                }
            }
        }

        int aiMask = 0b1110;
        // Reject picking another seat's candidate.
        assertFalse(session.submitDraft(0, pools[1][0], 105L, true, aiMask).changed);
        assertEquals(0, session.draftLockedMask());

        // Human seat 0 locks in its second candidate.
        int seqBeforePick = session.stateSeq();
        FolioTableSession.StepOutcome picked = session.submitDraft(0, pools[0][1], 106L, true, aiMask);
        assertTrue(picked.changed);
        assertEquals(1, session.draftLockedMask());
        assertTrue(session.stateSeq() > seqBeforePick);
        assertFalse(session.privateSnapshotForSeat(0).needsDraftChoice());

        // AI seats auto-pick on tick and transition directly into Round 1 with 4 starting cards (+2 for active seat).
        int seqBeforeAi = session.stateSeq();
        FolioTableSession.StepOutcome aiDone = session.tick(120L, 6000L, aiMask, 0, true, null, 10000);
        assertTrue(aiDone.changed);
        assertFalse(session.selecting());
        assertNotNull(session.match());
        assertTrue(session.stateSeq() > seqBeforeAi);

        FolioSyncSnapshot.PublicView startedPub = session.publicSnapshot();
        assertFalse(startedPub.selecting);
        assertEquals(pools[0][1], startedPub.seats[0].trait());
        for (int s = 0; s < 4; s++) {
            assertNotEquals(MatchConfig.Trait.NONE, startedPub.seats[s].trait());
            int handSize = session.match().view(s).hand.size();
            assertTrue(handSize == 4 || handSize == 6, "Unexpected starting hand size " + handSize + " for seat " + s);
        }

        // Draft timeout auto-picks the human's first candidate.
        FolioTableSession timeoutSession = new FolioTableSession();
        timeoutSession.settings.setResponseTimeoutSec(15);
        timeoutSession.start(9001L, 500L, true);
        MatchConfig.Trait expectedDefault = timeoutSession.draftCandidatesForSeat(0)[0];
        long deadline = timeoutSession.deadlineTick();
        assertEquals(800L, deadline);
        FolioTableSession.StepOutcome out = timeoutSession.tick(deadline, deadline * 50L, 0b1110, 0, true, null, 10000);
        assertTrue(out.changed);
        assertTrue(out.timedOutHuman);
        assertFalse(timeoutSession.selecting());
        assertNotNull(timeoutSession.match());
        assertEquals(expectedDefault, timeoutSession.publicSnapshot().seats[0].trait());
    }

    @Test
    void draftPhaseConfigurableChoicesThreeAndFourPreventCollisionAndDeadlock() {
        for (int choices : new int[] { 3, 4 }) {
            for (long seed = 100L; seed < 120L; seed++) {
                FolioTableSession session = new FolioTableSession();
                session.settings.setDraftChoices(choices);
                session.start(seed, 0L, true);
                assertTrue(session.selecting());
                for (int s = 0; s < 4; s++) {
                    MatchConfig.Trait[] pool = session.draftCandidatesForSeat(s);
                    assertEquals(choices, pool.length);
                    Set<MatchConfig.Trait> distinct = new HashSet<MatchConfig.Trait>();
                    for (MatchConfig.Trait t : pool) {
                        assertNotEquals(MatchConfig.Trait.NONE, t);
                        assertTrue(distinct.add(t), "Seat pool must have distinct traits");
                    }
                }

                // 2 humans (seats 0, 1) + 2 AIs (seats 2, 3): while humans haven't locked, AIs wait so they don't snipe.
                int aiMask = 0b1100;
                assertFalse(session.tick(50L, 2500L, aiMask, 0, true, null, 10000).changed,
                        "For overlapping 3/4 draft pools, AI should wait for connected humans to pick first");

                // Human seat 0 locks its first candidate -> takenMask updates and rejects duplicate lock by seat 1.
                MatchConfig.Trait s0Pick = session.draftCandidatesForSeat(0)[0];
                assertTrue(session.submitDraft(0, s0Pick, 55L, true, aiMask).changed);
                assertNotEquals(0, session.draftTakenMask() & (1 << s0Pick.ordinal()));
                FolioSyncSnapshot.PrivateView pv1 = FolioSyncSnapshot.PrivateView.decode(
                        session.privateSnapshotForSeat(1).encode());
                assertNotNull(pv1);
                assertNotEquals(0, pv1.draftTakenMask & (1 << s0Pick.ordinal()));
                assertFalse(session.submitDraft(1, s0Pick, 56L, true, aiMask).changed,
                        "Seat 1 must not be allowed to lock a creature already taken by Seat 0");

                // Seat 1 picks an untaken candidate (guaranteed to exist via anti-deadlock backfill).
                MatchConfig.Trait s1Pick = null;
                for (MatchConfig.Trait t : session.draftCandidatesForSeat(1)) {
                    if ((session.draftTakenMask() & (1 << t.ordinal())) == 0) {
                        s1Pick = t;
                        break;
                    }
                }
                assertNotNull(s1Pick, "Seat 1 must always have an untaken candidate");
                assertTrue(session.submitDraft(1, s1Pick, 57L, true, aiMask).changed);

                // Now AIs pick and start Round 1 with 4 strictly distinct creatures!
                FolioTableSession.StepOutcome aiDone = session.tick(70L, 3500L, aiMask, 0, true, null, 10000);
                assertTrue(aiDone.changed);
                assertFalse(session.selecting());
                assertNotNull(session.match());
                FolioSyncSnapshot.PublicView pub = session.publicSnapshot();
                Set<MatchConfig.Trait> finalTraits = new HashSet<MatchConfig.Trait>();
                for (int s = 0; s < 4; s++) {
                    assertTrue(finalTraits.add(pub.seats[s].trait()),
                            "Duplicate creature in final match for choices=" + choices + " seed=" + seed);
                }
                assertEquals(4, finalTraits.size());
                assertEquals(s0Pick, pub.seats[0].trait());
                assertEquals(s1Pick, pub.seats[1].trait());
            }
        }
    }

    @Test
    void playAnimClassifierCoversAllCardAndSkillStylesAndSessionEmitsCues() {
        int allAlive = 0b1111;
        // Self-targeted cards
        assertEquals(FolioPlayAnim.Style.SELF_BUFF,
                FolioPlayAnim.classifyCardPlay(1, 0, 0, allAlive, Card.APPLE, Card.Ore.EMERALD).style);
        assertEquals(FolioPlayAnim.Style.SELF_BUFF,
                FolioPlayAnim.classifyCardPlay(2, 0, 0, allAlive, Card.CHEST, Card.Ore.REDSTONE).style);
        assertEquals(FolioPlayAnim.Style.SELF_GEAR,
                FolioPlayAnim.classifyCardPlay(3, 0, 0, allAlive, Card.TOTEM, Card.Ore.AMETHYST).style);
        // Other-targeted attack vs AOE
        FolioPlayAnim.Cue atk = FolioPlayAnim.classifyCardPlay(4, 0, 1, allAlive, Card.ATTACK, Card.Ore.REDSTONE);
        assertEquals(FolioPlayAnim.Style.ATTACK_SINGLE, atk.style);
        assertTrue(atk.isAttack());
        assertEquals(1, atk.targetSeat);
        FolioPlayAnim.Cue tnt = FolioPlayAnim.classifyCardPlay(5, 0, -1, allAlive, Card.TNT, Card.Ore.REDSTONE);
        assertEquals(FolioPlayAnim.Style.ATTACK_AOE, tnt.style);
        assertEquals(0b1110, tnt.targetMask);
        // Other-targeted support / status / utility
        assertEquals(FolioPlayAnim.Style.OTHER_SUPPORT,
                FolioPlayAnim.classifyCardPlay(6, 0, 3, allAlive, Card.HEALING, Card.Ore.EMERALD).style);
        assertEquals(FolioPlayAnim.Style.OTHER_STATUS,
                FolioPlayAnim.classifyCardPlay(7, 0, 1, allAlive, Card.WEB, Card.Ore.LAPIS).style);
        assertEquals(FolioPlayAnim.Style.OTHER_UTILITY,
                FolioPlayAnim.classifyCardPlay(8, 0, 2, allAlive, Card.ROD, Card.Ore.AMETHYST).style);
        // Skills
        assertEquals(FolioPlayAnim.Style.ATTACK_SINGLE,
                FolioPlayAnim.classifySkill(9, 0, 1, allAlive, Action.Kind.SONIC, Card.Ore.LAPIS).style);
        assertEquals(FolioPlayAnim.Style.ATTACK_AOE,
                FolioPlayAnim.classifySkill(10, 0, 1, allAlive, Action.Kind.DETONATE, Card.Ore.REDSTONE).style);
        assertEquals(FolioPlayAnim.Style.OTHER_SUPPORT,
                FolioPlayAnim.classifySkill(11, 0, 3, allAlive, Action.Kind.CRAFT, Card.Ore.EMERALD).style);
        assertEquals(FolioPlayAnim.Style.SELF_BUFF,
                FolioPlayAnim.classifySkill(12, 0, 0, allAlive, Action.Kind.CRAFT, Card.Ore.REDSTONE).style);

        // Live session emits synchronized animCues on actual human card plays (CHEST -> SELF_BUFF, ATTACK -> ATTACK_SINGLE)
        List<Card> deck = new ArrayList<Card>();
        Card.Ore[] ores = Card.Ore.values();
        for (int i = 0; i < 16; i++) deck.add(new Card(40000 + i, Card.CHEST, ores[i % 4]));
        for (int i = 0; i < 16; i++) deck.add(new Card(40100 + i, Card.ATTACK, ores[i % 4]));
        MatchConfig cfg = new MatchConfig(deck, 4, MatchConfig.Progression.STANDARD,
                MatchConfig.Trait.SKELETON, MatchConfig.Trait.SKELETON,
                MatchConfig.Trait.SKELETON, MatchConfig.Trait.SKELETON);
        FolioTableSession session = new FolioTableSession();
        session.startWithConfig(42L, cfg, 0L, true);
        int human = session.actorSeat();
        int aiMask = 0b1111 & ~(1 << human);
        Action playChest = null;
        for (Action a : session.match().view(human).legal()) {
            if (a.kind == Action.Kind.PLAY && a.card < 40100) {
                playChest = a;
                break;
            }
        }
        assertNotNull(playChest);
        FolioTableSession.StepOutcome chestOut = session.submitHuman(human, playChest, 10L, true, aiMask);
        assertFalse(chestOut.animCues.isEmpty());
        assertEquals(FolioPlayAnim.Style.SELF_BUFF, chestOut.animCues.get(0).style);
        assertEquals(human, chestOut.animCues.get(0).actorSeat);
    }

    @Test
    void trivialSinglePassResponseWindowsAutoSkipWithoutBlockingHuman() {
        // Deck with ONLY CHEST, ATTACK, and APPLE (zero MILK, zero BLOCK) so every MILK/BLOCK window is [PASS]-only.
        List<Card> noResponseDeck = new ArrayList<Card>();
        Card.Ore[] ores = Card.Ore.values();
        for (int i = 0; i < 12; i++) {
            noResponseDeck.add(new Card(30000 + i, Card.CHEST, ores[i % 4]));
        }
        for (int i = 0; i < 12; i++) {
            noResponseDeck.add(new Card(30100 + i, Card.ATTACK, ores[i % 4]));
        }
        for (int i = 0; i < 8; i++) {
            noResponseDeck.add(new Card(30200 + i, Card.APPLE, ores[i % 4]));
        }
        // Use traits without passive hit/target response prompts so only MILK / BLOCK windows are exercised.
        MatchConfig cfg = new MatchConfig(noResponseDeck, 4, MatchConfig.Progression.STANDARD,
                MatchConfig.Trait.SKELETON, MatchConfig.Trait.SKELETON,
                MatchConfig.Trait.SKELETON, MatchConfig.Trait.SKELETON);
        FolioTableSession session = new FolioTableSession();
        session.startWithConfig(42L, cfg, 0L, true);

        int human = session.actorSeat();
        int aiMask = 0b1111 & ~(1 << human);
        int target = (human + 1) % 4;
        PlayerPrivateView startView = session.match().view(human);
        assertEquals(ResolverStack.Window.PLAY, startView.window);

        Action playChest = null;
        for (Action a : startView.legal()) {
            if (a.kind == Action.Kind.PLAY) {
                for (Card c : startView.hand) {
                    if (c.instance == a.card && c.is(Card.CHEST)) {
                        playChest = a;
                        break;
                    }
                }
            }
            if (playChest != null) break;
        }
        assertNotNull(playChest, "Active human seat should hold a playable CHEST");
        int handBefore = startView.hand.size();
        int seq0 = session.stateSeq();

        // Playing CHEST must auto-skip all 4 trivial [PASS]-only MILK windows and resolve immediately back to PLAY.
        FolioTableSession.StepOutcome chestOut = session.submitHuman(human, playChest, 10L, true, aiMask);
        assertTrue(chestOut.changed);
        assertEquals(human, session.actorSeat());
        PlayerPrivateView afterChest = session.match().view(human);
        assertEquals(ResolverStack.Window.PLAY, afterChest.window);
        assertEquals(handBefore + 1, afterChest.hand.size(), "CHEST (-1 played +2 drawn) must resolve immediately");
        assertTrue(session.stateSeq() > seq0);

        // Playing ATTACK on target (no BLOCK) must auto-skip target's trivial BLOCK window and deal 1 damage immediately.
        Action playAttack = null;
        for (Action a : afterChest.legal()) {
            if (a.kind == Action.Kind.PLAY && a.target == target) {
                for (Card c : afterChest.hand) {
                    if (c.instance == a.card && c.is(Card.ATTACK)) {
                        playAttack = a;
                        break;
                    }
                }
            }
            if (playAttack != null) break;
        }
        assertNotNull(playAttack, "Active human seat should hold a playable ATTACK targeting adjacent seat");
        int seq1 = session.stateSeq();
        int hpBefore = session.publicSnapshot().seats[target].hp;
        FolioTableSession.StepOutcome atkOut = session.submitHuman(human, playAttack, 20L, true, aiMask);
        assertTrue(atkOut.changed);
        assertEquals(human, session.actorSeat());
        assertEquals(ResolverStack.Window.PLAY, session.match().view(human).window);
        assertEquals(hpBefore - 1, session.publicSnapshot().seats[target].hp, "Unblockable trivial BLOCK window must auto-skip");
        assertTrue(session.stateSeq() > seq1);

        // Conversely, when the human DOES hold a MILK bucket, the MILK response window must NOT be auto-skipped!
        List<Card> milkDeck = new ArrayList<Card>();
        for (int i = 0; i < 16; i++) {
            milkDeck.add(new Card(31000 + i, Card.CHEST, ores[i % 4]));
        }
        for (int i = 0; i < 16; i++) {
            milkDeck.add(new Card(31100 + i, Card.MILK, ores[i % 4]));
        }
        MatchConfig milkCfg = new MatchConfig(milkDeck, 4, MatchConfig.Progression.STANDARD,
                MatchConfig.Trait.SKELETON, MatchConfig.Trait.VILLAGER,
                MatchConfig.Trait.WARDEN, MatchConfig.Trait.WITCH);
        FolioTableSession milkSession = new FolioTableSession();
        milkSession.startWithConfig(7L, milkCfg, 0L, true);
        int milkHuman = milkSession.actorSeat();
        int milkAiMask = 0b1111 & ~(1 << milkHuman);
        PlayerPrivateView mv = milkSession.match().view(milkHuman);
        Action chestWithMilk = null;
        boolean hasMilk = false;
        for (Card c : mv.hand) {
            if (c.is(Card.MILK)) hasMilk = true;
            if (c.is(Card.CHEST) && chestWithMilk == null) {
                for (Action a : mv.legal()) {
                    if (a.kind == Action.Kind.PLAY && a.card == c.instance) {
                        chestWithMilk = a;
                        break;
                    }
                }
            }
        }
        assertTrue(hasMilk && chestWithMilk != null, "Seed 7 should deal both CHEST and MILK to starting seat");
        assertTrue(milkSession.submitHuman(milkHuman, chestWithMilk, 10L, true, milkAiMask).changed);
        assertEquals(milkHuman, milkSession.actorSeat());
        assertEquals(ResolverStack.Window.MILK, milkSession.match().view(milkHuman).window,
                "Non-trivial MILK window (player holds Milk Bucket) must wait for player choice");
        assertTrue(milkSession.match().view(milkHuman).legal().size() >= 2);
    }

    @Test
    void humanTimeoutDisconnectPauseShiftAndDeterministicReplay() {
        FolioTableSession session = new FolioTableSession();
        session.settings.setResponseTimeoutSec(15);
        session.startWithConfig(1337L, MatchConfig.standard(
                MatchConfig.Trait.WARDEN, MatchConfig.Trait.SKELETON,
                MatchConfig.Trait.ZOMBIE, MatchConfig.Trait.VILLAGER), 1000L, true);

        int firstActor = session.actorSeat();
        // Seat firstActor is human; remaining 3 seats are AI.
        int aiMask = 0b1111 & ~(1 << firstActor);
        long initialDeadline = session.deadlineTick();
        assertEquals(1300L, initialDeadline);

        // Pausing shifts deadline forward without timing out.
        session.shiftPause(500L);
        assertEquals(1800L, session.deadlineTick());
        FolioTableSession.StepOutcome beforeDeadline = session.tick(1799L, 1799L * 50L, aiMask, 0, true, null, 10000);
        assertFalse(beforeDeadline.changed);

        // Reaching deadline triggers TIMEOUT auto-delegation for human seat.
        FolioTableSession.StepOutcome timedOut = session.tick(1800L, 1800L * 50L, aiMask, 0, true, null, 10000);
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
                        FolioTableSession.StepOutcome out = session.tick(tick, tick * 50L, aiMask, discMask, true, null, 10000);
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
                session.tick(tick, tick * 50L, aiMask, 0, true, null, 10000);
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
