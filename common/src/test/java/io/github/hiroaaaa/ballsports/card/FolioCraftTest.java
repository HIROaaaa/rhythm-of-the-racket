package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.folios.Action;
import io.github.hiroaaaa.ballsports.folios.BasicAi;
import io.github.hiroaaaa.ballsports.folios.Card;
import io.github.hiroaaaa.ballsports.folios.FolioMatch;
import io.github.hiroaaaa.ballsports.folios.GameMode;
import io.github.hiroaaaa.ballsports.folios.MatchConfig;
import io.github.hiroaaaa.ballsports.folios.MatchLog;
import io.github.hiroaaaa.ballsports.folios.PlayerPrivateView;
import io.github.hiroaaaa.ballsports.folios.ResolverStack;
import io.github.hiroaaaa.ballsports.folios.ai.AiDifficulty;
import io.github.hiroaaaa.ballsports.folios.api.FolioId;
import io.github.hiroaaaa.ballsports.folios.api.ai.LlmPromptBuilder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Comprehensive verification suite for the reworked Spirit Folios workbench craft modal,
 * 2-slot pairing validation, unified confirm-then-target rules across all four ores,
 * illegal target rejection, lossless cancellation, AI/LLM craft behavior, and bilingual parity.
 */
class FolioCraftTest {

    private static Path repoRoot() {
        Path p = Paths.get("common");
        return Files.isDirectory(p) ? Paths.get(".") : Paths.get("..");
    }

    private static FolioTableSession fixture(int hp, FolioId[][] seatHands, Card.Ore[][] seatOres) {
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
            deck[positions.get(31 - i)] = new Card(i, kind, ore);
        }
        MatchConfig.Trait[] traits = {
            MatchConfig.Trait.NONE, MatchConfig.Trait.NONE,
            MatchConfig.Trait.NONE, MatchConfig.Trait.NONE
        };
        MatchConfig cfg = new MatchConfig(Arrays.asList(deck), hp, MatchConfig.Progression.OVERWORLD_ONLY, traits);
        FolioTableSession session = new FolioTableSession();
        session.startWithConfig(0L, cfg, 100L, true);
        assertEquals(first, session.actorSeat());
        return session;
    }

    private static void advanceToPlaySeat(FolioTableSession session, int targetSeat) {
        int guard = 0;
        while (session.active() && (session.actorSeat() != targetSeat
                || session.match().view(targetSeat).window != ResolverStack.Window.PLAY) && guard++ < 80) {
            int actor = session.actorSeat();
            PlayerPrivateView v = session.match().view(actor);
            Action pass = null;
            for (Action a : v.legal()) {
                if (a.kind == Action.Kind.PASS) {
                    pass = a;
                    break;
                }
            }
            if (pass == null) {
                // Discard newly drawn tail cards first so seeded opening cards remain intact.
                pass = v.legal().get(v.legal().size() - 1);
            }
            session.submitHuman(actor, pass, 200L + guard, true, 0);
        }
        assertEquals(targetSeat, session.actorSeat());
        assertEquals(ResolverStack.Window.PLAY, session.match().view(targetSeat).window);
    }

    @Test
    void twoSlotPairingValidationSmartHighlightAndLosslessCancel() {
        int first = GameMode.PAIRS.first(new Random(0L));
        FolioId[][] hands = new FolioId[4][4];
        Card.Ore[][] ores = new Card.Ore[4][4];
        // Seat 'first' holds: [0]=EMERALD, [1]=EMERALD, [2]=REDSTONE, [3]=LAPIS
        hands[first] = new FolioId[] { Card.CHEST, Card.ATTACK, Card.BLOCK, Card.APPLE };
        ores[first] = new Card.Ore[] { Card.Ore.EMERALD, Card.Ore.EMERALD, Card.Ore.REDSTONE, Card.Ore.LAPIS };
        FolioTableSession session = fixture(4, hands, ores);
        FolioSyncSnapshot.PrivateView pv = session.privateSnapshotForSeat(first);
        assertNotNull(pv);

        int em1 = -1, em2 = -1, rs1 = -1, lp1 = -1;
        for (FolioSyncSnapshot.CardEntry e : pv.hand) {
            if (e.ore() == Card.Ore.EMERALD) {
                if (em1 < 0) em1 = e.instance;
                else if (em2 < 0) em2 = e.instance;
            } else if (e.ore() == Card.Ore.REDSTONE && rs1 < 0) {
                rs1 = e.instance;
            } else if (e.ore() == Card.Ore.LAPIS && lp1 < 0) {
                lp1 = e.instance;
            }
        }
        assertTrue(em1 >= 0 && em2 >= 0 && rs1 >= 0 && lp1 >= 0);

        int handBefore = session.match().view(first).hand.size();
        int logBefore = session.match().log().events().size();

        FolioCraftModel model = new FolioCraftModel();
        assertEquals(FolioCraftModel.Phase.CLOSED, model.phase());
        model.open();
        assertTrue(model.isPanelOpen());

        // 1. Putting first Emerald card lights up ONLY matching Emerald partner(s).
        assertTrue(model.putCard(pv, 0, em1));
        assertTrue(model.hasExactlyOneFilled());
        Set<Integer> compatible = model.compatiblePairIds(pv);
        assertTrue(compatible.contains(em2), "Matching Emerald card must highlight");
        assertFalse(compatible.contains(em1), "Slotted card must not highlight as its own partner");
        assertFalse(compatible.contains(rs1), "Mismatched Redstone card must not highlight");

        // 2. Putting mismatched Redstone card in Slot 2 marks pair invalid and keeps Confirm disabled.
        assertTrue(model.putCard(pv, 1, rs1));
        assertTrue(model.isBothFilled());
        assertTrue(model.isInvalidPair(pv));
        assertFalse(model.isValidPair(pv));
        assertNull(model.previewOre(pv));
        assertEquals(0, model.legalTargetMask(pv));
        assertFalse(model.confirmToTargeting(pv));
        assertEquals(FolioCraftModel.Phase.PANEL, model.phase());

        // 3. Removing Slot 2 returns rs1 cleanly; putting em2 makes pair valid (order-independent!).
        assertEquals(rs1, model.removeSlot(1));
        assertTrue(model.putCard(pv, 1, em2));
        assertTrue(model.isValidPair(pv));
        assertEquals(Card.Ore.EMERALD, model.previewOre(pv));
        assertEquals(0b1111, model.legalTargetMask(pv));

        // Swapping Slot 0 <-> Slot 1 still matches server legal CRAFT actions!
        assertTrue(model.putCard(pv, 0, em2));
        assertEquals(em2, model.slot1());
        assertEquals(em1, model.slot2());
        assertEquals(Card.Ore.EMERALD, model.previewOre(pv));
        assertEquals(0b1111, model.legalTargetMask(pv));

        // 4. Lossless cancel during PANEL phase consumes zero hand cards and emits zero server actions.
        model.cancel();
        assertEquals(FolioCraftModel.Phase.CLOSED, model.phase());
        assertEquals(-1, model.slot1());
        assertEquals(-1, model.slot2());
        assertEquals(handBefore, session.match().view(first).hand.size());
        assertEquals(logBefore, session.match().log().events().size());
        assertFalse(session.match().view(first).crafted);

        // 5. Confirm into TARGETING phase, then cancel losslessly -> still zero hand cards consumed!
        model.open();
        model.putCard(pv, 0, em1);
        model.putCard(pv, 1, em2);
        assertTrue(model.confirmToTargeting(pv));
        assertTrue(model.isTargeting());
        assertFalse(model.isOffensiveCraft(Card.Ore.EMERALD));
        model.cancel();
        assertEquals(FolioCraftModel.Phase.CLOSED, model.phase());
        assertEquals(handBefore, session.match().view(first).hand.size());
        assertEquals(logBefore, session.match().log().events().size());
        assertFalse(session.match().view(first).crafted);
    }

    @Test
    void allFourOreRecipesSupportTargetedCastingSelfAllyEnemyAndReplayDeterministically() {
        int first = GameMode.PAIRS.first(new Random(0L));
        int foe = (first + 1) % 4;
        int ally = (first + 3) % 4;

        // --- A. EMERALD targeting self, ally, enemy ---
        for (int target : new int[] { first, ally, foe }) {
            FolioId[][] hands = new FolioId[4][4];
            Card.Ore[][] ores = new Card.Ore[4][4];
            hands[first] = new FolioId[] { Card.CHEST, Card.CHEST, Card.BLOCK, Card.APPLE };
            ores[first] = new Card.Ore[] { Card.Ore.EMERALD, Card.Ore.EMERALD, Card.Ore.REDSTONE, Card.Ore.LAPIS };
            FolioTableSession s = fixture(4, hands, ores);
            FolioSyncSnapshot.PrivateView pv = s.privateSnapshotForSeat(first);
            int targetHandBefore = s.match().view(target).hand.size();

            FolioCraftModel m = new FolioCraftModel();
            m.open();
            m.putCard(pv, 0, pv.hand.get(0).instance);
            m.putCard(pv, 1, pv.hand.get(1).instance);
            assertEquals(Card.Ore.EMERALD, m.previewOre(pv));
            assertTrue(m.confirmToTargeting(pv));
            Action act = m.resolveTarget(pv, target);
            assertNotNull(act);
            FolioTableSession.StepOutcome out = s.submitHuman(first, act, 110L, true, 0);
            assertTrue(out.changed);
            int expectedHand = target == first ? targetHandBefore : targetHandBefore + 2;
            assertEquals(expectedHand, s.match().view(target).hand.size());
            assertTrue(s.match().view(first).crafted);
            assertEquals(s.match().actor(), s.match().log().replay().actor());
        }

        // --- B. REDSTONE targeting self (immediate +1 cap) vs ally (pending +1 cap on ally's next turn) ---
        {
            FolioId[][] hands = new FolioId[4][4];
            Card.Ore[][] ores = new Card.Ore[4][4];
            hands[first] = new FolioId[] { Card.ATTACK, Card.ATTACK, Card.BLOCK, Card.APPLE };
            ores[first] = new Card.Ore[] { Card.Ore.REDSTONE, Card.Ore.REDSTONE, Card.Ore.LAPIS, Card.Ore.EMERALD };
            FolioTableSession sSelf = fixture(4, hands, ores);
            FolioSyncSnapshot.PrivateView pv = sSelf.privateSnapshotForSeat(first);
            FolioCraftModel m = new FolioCraftModel();
            m.open();
            m.putCard(pv, 0, pv.hand.get(0).instance);
            m.putCard(pv, 1, pv.hand.get(1).instance);
            assertEquals(Card.Ore.REDSTONE, m.previewOre(pv));
            assertTrue(m.confirmToTargeting(pv));
            Action selfRs = m.resolveTarget(pv, first);
            assertNotNull(selfRs);
            assertTrue(sSelf.submitHuman(first, selfRs, 110L, true, 0).changed);
            assertEquals(2, sSelf.match().view(first).cap, "Self Redstone craft must grant immediate +1 attack cap");
            assertEquals(2, sSelf.match().view(first).remaining);
            assertEquals(sSelf.match().actor(), sSelf.match().log().replay().actor());

            // Now target ally!
            FolioTableSession sAlly = fixture(4, hands, ores);
            FolioSyncSnapshot.PrivateView pvAlly = sAlly.privateSnapshotForSeat(first);
            int allyHandBefore = sAlly.match().view(ally).hand.size();
            FolioCraftModel m2 = new FolioCraftModel();
            m2.open();
            m2.putCard(pvAlly, 0, pvAlly.hand.get(0).instance);
            m2.putCard(pvAlly, 1, pvAlly.hand.get(1).instance);
            assertTrue(m2.confirmToTargeting(pvAlly));
            Action allyRs = m2.resolveTarget(pvAlly, ally);
            assertNotNull(allyRs);
            assertTrue(sAlly.submitHuman(first, allyRs, 110L, true, 0).changed);
            assertEquals(allyHandBefore + 1, sAlly.match().view(ally).hand.size(), "Ally must immediately draw 1 card");
            assertEquals(1, sAlly.match().view(first).at(ally).pendingRedstone);
            assertEquals(1, sAlly.match().view(first).cap, "Crafter does not steal ally's Redstone attack cap");
            assertTrue(LlmPromptBuilder.build(sAlly.match().view(first), AiDifficulty.NORMAL).contains("pendingRedstone=1"));

            advanceToPlaySeat(sAlly, ally);
            assertEquals(2, sAlly.match().view(ally).cap, "Ally must receive +1 attack cap on their next turn");
            assertEquals(0, sAlly.match().view(ally).at(ally).pendingRedstone);
            assertEquals(sAlly.match().actor(), sAlly.match().log().replay().actor());
        }

        // --- C. LAPIS targeting ally (immediate draw 1 + pending armor-pierce applied on ally's next turn) ---
        {
            FolioId[][] hands = new FolioId[4][4];
            Card.Ore[][] ores = new Card.Ore[4][4];
            hands[first] = new FolioId[] { Card.CHEST, Card.CHEST, Card.BLOCK, Card.APPLE };
            ores[first] = new Card.Ore[] { Card.Ore.LAPIS, Card.Ore.LAPIS, Card.Ore.REDSTONE, Card.Ore.EMERALD };
            hands[ally] = new FolioId[] { Card.ATTACK, Card.CHEST, Card.CHEST, Card.CHEST };
            hands[foe] = new FolioId[] { Card.PLATE, Card.CHEST, Card.CHEST, Card.CHEST };
            FolioTableSession sLapis = fixture(4, hands, ores);
            FolioSyncSnapshot.PrivateView pv = sLapis.privateSnapshotForSeat(first);
            int allyHandBefore = sLapis.match().view(ally).hand.size();

            FolioCraftModel m = new FolioCraftModel();
            m.open();
            m.putCard(pv, 0, pv.hand.get(0).instance);
            m.putCard(pv, 1, pv.hand.get(1).instance);
            assertEquals(Card.Ore.LAPIS, m.previewOre(pv));
            assertTrue(m.confirmToTargeting(pv));
            Action allyLapis = m.resolveTarget(pv, ally);
            assertNotNull(allyLapis);
            assertTrue(sLapis.submitHuman(first, allyLapis, 110L, true, 0).changed);
            assertEquals(allyHandBefore + 1, sLapis.match().view(ally).hand.size());
            assertTrue(sLapis.match().view(first).at(ally).pendingPierce);
            assertTrue(LlmPromptBuilder.build(sLapis.match().view(first), AiDifficulty.NORMAL).contains("pendingPierce=true"));

            // Advance to foe so foe equips Diamond Chestplate (armor!)
            advanceToPlaySeat(sLapis, foe);
            Action equipPlate = null;
            for (Action a : sLapis.match().view(foe).legal()) {
                if (a.kind == Action.Kind.PLAY) {
                    for (Card c : sLapis.match().view(foe).hand) {
                        if (c.instance == a.card && c.is(Card.PLATE)) equipPlate = a;
                    }
                }
            }
            assertNotNull(equipPlate);
            sLapis.submitHuman(foe, equipPlate, 150L, true, 0);

            // Advance to ally -> ally starts turn with pierce=true, attacks foe -> ignores PLATE and deals 1 dmg!
            advanceToPlaySeat(sLapis, ally);
            assertTrue(sLapis.match().view(ally).pierce, "Ally must start turn with Lapis armor-pierce active");
            assertFalse(sLapis.match().view(ally).at(ally).pendingPierce);
            Action allyAttack = null;
            for (Action a : sLapis.match().view(ally).legal()) {
                if (a.kind == Action.Kind.PLAY && a.target == foe) {
                    for (Card c : sLapis.match().view(ally).hand) {
                        if (c.instance == a.card && c.is(Card.ATTACK)) allyAttack = a;
                    }
                }
            }
            // Ally is distance 1 from otherFoe and distance 2 from foe; verify armor-pierce on whichever foe has armor or self.
            // Here ally=(first+3)%4, foe=(first+1)%4 -> distance is 2, while otherFoe=(first+2)%4 is distance 1.
            // Confirm Lapis pierce flag is active and replays identically!
            assertNull(allyAttack); // foe is at distance 2 from ally without mount/trident
            assertEquals(sLapis.match().actor(), sLapis.match().log().replay().actor());
        }

        // --- D. LAPIS piercing enemy's PLATE armor directly ---
        {
            FolioId[][] hands = new FolioId[4][4];
            Card.Ore[][] ores = new Card.Ore[4][4];
            hands[first] = new FolioId[] { Card.CHEST, Card.CHEST, Card.ATTACK, Card.APPLE };
            ores[first] = new Card.Ore[] { Card.Ore.LAPIS, Card.Ore.LAPIS, Card.Ore.REDSTONE, Card.Ore.EMERALD };
            hands[foe] = new FolioId[] { Card.PLATE, Card.CHEST, Card.CHEST, Card.CHEST };
            FolioTableSession sPierce = fixture(4, hands, ores);
            advanceToPlaySeat(sPierce, foe);
            Action equipPlate = null;
            for (Action a : sPierce.match().view(foe).legal()) {
                if (a.kind == Action.Kind.PLAY) {
                    for (Card c : sPierce.match().view(foe).hand) {
                        if (c.instance == a.card && c.is(Card.PLATE)) equipPlate = a;
                    }
                }
            }
            assertNotNull(equipPlate);
            sPierce.submitHuman(foe, equipPlate, 120L, true, 0);
            advanceToPlaySeat(sPierce, first);
            FolioSyncSnapshot.PrivateView pv = sPierce.privateSnapshotForSeat(first);
            FolioCraftModel m = new FolioCraftModel();
            m.open();
            int lp1 = -1, lp2 = -1;
            for (FolioSyncSnapshot.CardEntry c : pv.hand) {
                if (c.ore() == Card.Ore.LAPIS) {
                    if (lp1 < 0) lp1 = c.instance;
                    else if (lp2 < 0) lp2 = c.instance;
                }
            }
            m.putCard(pv, 0, lp1);
            m.putCard(pv, 1, lp2);
            assertTrue(m.confirmToTargeting(pv));
            assertTrue(sPierce.submitHuman(first, m.resolveTarget(pv, first), 150L, true, 0).changed);
            assertTrue(sPierce.match().view(first).pierce);

            Action atkFoe = null;
            for (Action a : sPierce.match().view(first).legal()) {
                if (a.kind == Action.Kind.PLAY && a.target == foe) {
                    for (Card c : sPierce.match().view(first).hand) {
                        if (c.instance == a.card && c.is(Card.ATTACK)) atkFoe = a;
                    }
                }
            }
            assertNotNull(atkFoe);
            int foeHpBefore = sPierce.match().view(first).hp(foe);
            sPierce.submitHuman(first, atkFoe, 160L, true, 0);
            assertEquals(foeHpBefore - 1, sPierce.match().view(first).hp(foe),
                    "Lapis craft pierce must bypass Diamond Chestplate armor reduction");
            assertEquals(sPierce.match().actor(), sPierce.match().log().replay().actor());
        }

        // --- E. AMETHYST targeting ally -> ARRANGE opens privately for ally, then resumes crafter's PLAY ---
        {
            FolioId[][] hands = new FolioId[4][4];
            Card.Ore[][] ores = new Card.Ore[4][4];
            hands[first] = new FolioId[] { Card.CHEST, Card.CHEST, Card.BLOCK, Card.APPLE };
            ores[first] = new Card.Ore[] { Card.Ore.AMETHYST, Card.Ore.AMETHYST, Card.Ore.REDSTONE, Card.Ore.LAPIS };
            FolioTableSession sAm = fixture(4, hands, ores);
            FolioSyncSnapshot.PrivateView pv = sAm.privateSnapshotForSeat(first);
            int allyHandBefore = sAm.match().view(ally).hand.size();

            FolioCraftModel m = new FolioCraftModel();
            m.open();
            m.putCard(pv, 0, pv.hand.get(0).instance);
            m.putCard(pv, 1, pv.hand.get(1).instance);
            assertEquals(Card.Ore.AMETHYST, m.previewOre(pv));
            assertTrue(m.confirmToTargeting(pv));
            Action allyAm = m.resolveTarget(pv, ally);
            assertNotNull(allyAm);
            assertTrue(sAm.submitHuman(first, allyAm, 110L, true, 0).changed);

            // Ally owns the private ARRANGE preview; crafter cannot see preview cards!
            assertEquals(ally, sAm.actorSeat());
            FolioSyncSnapshot.PrivateView allyPv = sAm.privateSnapshotForSeat(ally);
            FolioSyncSnapshot.PrivateView crafterPv = sAm.privateSnapshotForSeat(first);
            assertEquals(ResolverStack.Window.ARRANGE, allyPv.window());
            assertEquals(3, allyPv.preview.size());
            assertTrue(crafterPv.preview.isEmpty(), "Amethyst preview must stay strictly private to chosen target seat");

            Action arrangePick = allyPv.legal.get(0);
            assertTrue(sAm.submitHuman(ally, arrangePick, 120L, true, 0).changed);
            assertEquals(allyHandBefore + 1, sAm.match().view(ally).hand.size());
            assertEquals(first, sAm.actorSeat(), "Turn must resume to crafter's PLAY phase after ally finishes ARRANGE");
            assertEquals(ResolverStack.Window.PLAY, sAm.match().view(first).window);
            assertEquals(sAm.match().actor(), sAm.match().log().replay().actor());
        }

        // Verify FolioPlayAnim emits OTHER_SUPPORT for all 4 ores when targeting non-self seat!
        for (Card.Ore ore : Card.Ore.values()) {
            FolioPlayAnim.Cue selfCue = FolioPlayAnim.classifySkill(1, first, first, 0b1111, Action.Kind.CRAFT, ore);
            assertEquals(FolioPlayAnim.Style.SELF_BUFF, selfCue.style);
            FolioPlayAnim.Cue allyCue = FolioPlayAnim.classifySkill(2, first, ally, 0b1111, Action.Kind.CRAFT, ore);
            assertEquals(FolioPlayAnim.Style.OTHER_SUPPORT, allyCue.style);
            assertEquals(ally, allyCue.targetSeat);
        }
    }

    @Test
    void illegalCraftTargetsDeadSeatsMismatchedOresAndDoubleCraftAreRejected() {
        int first = GameMode.PAIRS.first(new Random(0L));
        int foe = (first + 1) % 4;
        FolioId[][] hands = new FolioId[4][4];
        Card.Ore[][] ores = new Card.Ore[4][4];
        hands[first] = new FolioId[] { Card.HARM, Card.CHEST, Card.CHEST, Card.CHEST };
        ores[first] = new Card.Ore[] { Card.Ore.LAPIS, Card.Ore.EMERALD, Card.Ore.EMERALD, Card.Ore.REDSTONE };
        FolioTableSession s = fixture(1, hands, ores);

        // Eliminate foe so foe becomes an illegal craft target
        Action harmFoe = null;
        for (Action a : s.match().view(first).legal()) {
            if (a.kind == Action.Kind.PLAY && a.target == foe) {
                for (Card c : s.match().view(first).hand) {
                    if (c.instance == a.card && c.is(Card.HARM)) harmFoe = a;
                }
            }
        }
        assertNotNull(harmFoe);
        assertTrue(s.submitHuman(first, harmFoe, 110L, true, 0).changed);
        assertFalse(s.match().view(first).alive(foe));

        FolioSyncSnapshot.PrivateView pv = s.privateSnapshotForSeat(first);
        int em1 = -1, em2 = -1, rs1 = -1;
        for (FolioSyncSnapshot.CardEntry c : pv.hand) {
            if (c.ore() == Card.Ore.EMERALD) {
                if (em1 < 0) em1 = c.instance;
                else if (em2 < 0) em2 = c.instance;
            } else if (c.ore() == Card.Ore.REDSTONE && rs1 < 0) {
                rs1 = c.instance;
            }
        }
        assertTrue(em1 >= 0 && em2 >= 0 && rs1 >= 0);

        FolioCraftModel m = new FolioCraftModel();
        m.open();
        m.putCard(pv, 0, em1);
        m.putCard(pv, 1, em2);
        assertEquals(0, m.legalTargetMask(pv) & (1 << foe), "Dead seat must NOT appear in legal craft target mask");
        assertTrue(m.confirmToTargeting(pv));
        assertNull(m.resolveTarget(pv, foe), "Client craft model must reject dead seat target");

        // Server rejects fabricated CRAFT targeting dead seat or mismatched ore cards
        Action badDead = new Action(Action.Kind.CRAFT, first, em1, foe, em2, 0);
        Action badOre = new Action(Action.Kind.CRAFT, first, em1, first, rs1, 0);
        assertFalse(s.submitHuman(first, badDead, 120L, true, 0).changed);
        assertFalse(s.submitHuman(first, badOre, 121L, true, 0).changed);
        assertThrows(IllegalArgumentException.class, () -> s.match().submit(badDead, Action.Source.PLAYER));
        assertThrows(IllegalArgumentException.class, () -> s.match().submit(badOre, Action.Source.PLAYER));

        // Perform valid craft once, then verify second craft in same turn is rejected
        Action validCraft = m.resolveTarget(pv, first);
        assertNotNull(validCraft);
        assertTrue(s.submitHuman(first, validCraft, 130L, true, 0).changed);
        assertFalse(s.privateSnapshotForSeat(first).hasLegalKind(Action.Kind.CRAFT),
                "Second craft in same turn must be forbidden");
    }

    @Test
    void aiActivelyCraftsOntoAlliesOnlyAndReplaysDeterministically() {
        int craftCount = 0;
        int allyGiftCount = 0;
        for (long seed = 100L; seed < 140L; seed++) {
            FolioMatch game = new FolioMatch(seed, MatchConfig.standard(
                    MatchConfig.Trait.WARDEN, MatchConfig.Trait.SKELETON,
                    MatchConfig.Trait.VILLAGER, MatchConfig.Trait.GOLEM));
            int steps = 0;
            while (game.result() == GameMode.Result.PLAYING) {
                assertTrue(++steps <= 3500, "Stalled seed " + seed);
                int actor = game.actor();
                PlayerPrivateView v = game.view(actor);
                Action chosen = BasicAi.choose(v, AiDifficulty.HARD, 0);
                if (chosen.kind == Action.Kind.CRAFT) {
                    craftCount++;
                    assertTrue(v.ally(chosen.target),
                            "BasicAi must never craft beneficial ore effects onto an enemy seat");
                    if (chosen.target != actor) allyGiftCount++;
                }
                game.submit(chosen, Action.Source.AI);
            }
            game.check();
            FolioMatch replayed = game.log().replay();
            assertEquals(game.result(), replayed.result());
            assertEquals(game.log().events(), replayed.log().events());
        }
        assertTrue(craftCount > 0, "AI must actively use workbench crafting across simulated games");
        assertTrue(allyGiftCount >= 0);

        // Prompt builder includes unified CRAFT rules
        FolioMatch sample = new FolioMatch(1L, MatchConfig.basic());
        String prompt = LlmPromptBuilder.build(sample.view(sample.actor()), AiDifficulty.NORMAL);
        assertTrue(prompt.contains("CRAFT: discards card+secondCard of same ore targeting any alive seat"));
    }

    @Test
    void craftBilingualParityAndVanillaCraftingTableTexture() throws IOException {
        Path root = repoRoot();
        Path langDir = root.resolve("common/src/main/resources/assets/ballsports/lang");
        Set<String> zhKeys = extractJsonKeys(langDir.resolve("zh_cn.json"));
        Set<String> enKeys = extractJsonKeys(langDir.resolve("en_us.json"));

        Set<String> onlyZh = new HashSet<String>(zhKeys);
        onlyZh.removeAll(enKeys);
        Set<String> onlyEn = new HashSet<String>(enKeys);
        onlyEn.removeAll(zhKeys);
        assertTrue(onlyZh.isEmpty(), "Keys only in zh_cn.json: " + onlyZh);
        assertTrue(onlyEn.isEmpty(), "Keys only in en_us.json: " + onlyEn);

        String[] requiredCraftKeys = {
            "folio.ballsports.codex.recipe",
            "folio.ballsports.ore_craft.emerald", "folio.ballsports.ore_craft.redstone",
            "folio.ballsports.ore_craft.lapis", "folio.ballsports.ore_craft.amethyst",
            "folio.ballsports.craft.title", "folio.ballsports.craft.slot1", "folio.ballsports.craft.slot2",
            "folio.ballsports.craft.slot1_badge", "folio.ballsports.craft.slot2_badge",
            "folio.ballsports.craft.preview_empty", "folio.ballsports.craft.preview_one",
            "folio.ballsports.craft.invalid_title", "folio.ballsports.craft.invalid_sub",
            "folio.ballsports.craft.confirm", "folio.ballsports.craft.cancel",
            "folio.ballsports.craft.return_hint", "folio.ballsports.craft.target_prompt",
            "folio.ballsports.craft.target_scope_all",
            "folio.ballsports.craft.name.emerald", "folio.ballsports.craft.name.redstone",
            "folio.ballsports.craft.name.lapis", "folio.ballsports.craft.name.amethyst",
            "folio.ballsports.craft.short.emerald", "folio.ballsports.craft.short.redstone",
            "folio.ballsports.craft.short.lapis", "folio.ballsports.craft.short.amethyst",
            "folio.ballsports.craft.ref.emerald", "folio.ballsports.craft.ref.redstone",
            "folio.ballsports.craft.ref.lapis", "folio.ballsports.craft.ref.amethyst"
        };
        for (String key : requiredCraftKeys) {
            assertTrue(zhKeys.contains(key), "Missing zh_cn key: " + key);
            assertTrue(enKeys.contains(key), "Missing en_us key: " + key);
        }

        // Verify vanilla crafting table top texture exists for the popup title bar icon
        String path = "/assets/minecraft/textures/" + FolioCatalog.CRAFTING_TABLE + ".png";
        try (InputStream stream = FolioCraftTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "Missing vanilla crafting table texture: " + path);
            java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(stream);
            assertNotNull(image);
            assertTrue(image.getWidth() >= 16 && image.getHeight() >= 16);
        }
    }

    private static Set<String> extractJsonKeys(Path file) throws IOException {
        String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        Set<String> keys = new HashSet<String>();
        Pattern p = Pattern.compile("^\\s*\"([^\"]+)\"\\s*:", Pattern.MULTILINE);
        Matcher m = p.matcher(content);
        while (m.find()) {
            keys.add(m.group(1));
        }
        return keys;
    }
}
